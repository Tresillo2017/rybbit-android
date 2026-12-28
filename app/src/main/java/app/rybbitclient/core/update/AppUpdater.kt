package app.rybbitclient.core.update

import app.rybbitclient.core.network.RybbitJson
import app.rybbitclient.core.storage.AppPreferences
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val update: AppUpdate) : UpdateState

    /** [progress] is 0..1, or null while the size is unknown. */
    data class Downloading(val update: AppUpdate, val progress: Float?) : UpdateState

    /** Downloaded and verified; the system installer can be opened (again). */
    data class Ready(val update: AppUpdate, val apk: File) : UpdateState

    /** [update] is null when the check itself failed. */
    data class Failed(val message: String, val update: AppUpdate? = null) : UpdateState
}

/** The Android side of installing, kept behind an interface so the updater runs in plain JVM tests. */
interface ApkInstaller {
    /** Why [apk] must not be installed over this app, or null when it may. */
    fun reject(apk: File): String?

    /** Hands [apk] to the system installer. Returns false if the user first has to allow installs from this app. */
    fun install(apk: File): Boolean
}

/**
 * Finds, downloads and installs newer releases from GitHub. [client] must carry no Rybbit credential.
 * Android itself refuses an APK signed with a different key than the installed app.
 */
class AppUpdater(
    private val client: HttpClient,
    private val preferences: AppPreferences,
    private val installer: ApkInstaller,
    private val currentVersion: String,
    private val downloadDir: File,
    /** False in debug builds, whose signature never matches a release APK. */
    val enabled: Boolean,
    private val scope: CoroutineScope,
    private val io: CoroutineContext = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = mutableState.asStateFlow()

    private val mutablePrompt = MutableStateFlow(false)

    /** Whether the update dialog should be on screen. */
    val prompt: StateFlow<Boolean> = mutablePrompt.asStateFlow()

    fun dismiss() {
        mutablePrompt.value = false
    }

    /** The launch check: at most once a day, and silent unless there is something to install. */
    suspend fun checkIfDue() {
        if (!enabled || !preferences.current().autoUpdateCheck) return
        val last = preferences.lastUpdateCheck()
        if (last != null && clock() - last in 0 until CHECK_INTERVAL_MILLIS) return
        check(manual = false)
    }

    /** The "Check for updates" row: reopens the dialog if an update is already known, otherwise asks GitHub. */
    fun checkNow() {
        when (mutableState.value) {
            is UpdateState.Available, is UpdateState.Downloading, is UpdateState.Ready -> mutablePrompt.value = true
            else -> scope.launch { check(manual = true) }
        }
    }

    private suspend fun check(manual: Boolean) {
        val before = mutableState.value
        if (before !is UpdateState.Idle && before !is UpdateState.UpToDate && before !is UpdateState.Failed) return
        if (!mutableState.compareAndSet(before, UpdateState.Checking)) return
        mutableState.value = try {
            val response = client.get(RELEASES_URL)
            if (!response.status.isSuccess()) throw IOException("GitHub answered ${response.status.value}")
            val releases = RybbitJson.json.decodeFromString<List<GitHubRelease>>(response.bodyAsText())
            preferences.setLastUpdateCheck(clock())
            val update = selectUpdate(releases, currentVersion)
            if (update == null) UpdateState.UpToDate else UpdateState.Available(update).also { mutablePrompt.value = true }
        } catch (failure: IOException) {
            checkFailed(manual)
        } catch (failure: HttpRequestTimeoutException) {
            checkFailed(manual)
        } catch (failure: SerializationException) {
            checkFailed(manual)
        }
    }

    // A failed background check stays quiet: being offline at launch is not news.
    private fun checkFailed(manual: Boolean): UpdateState =
        if (manual) UpdateState.Failed("Couldn't check for updates. Check your connection and try again.") else UpdateState.Idle

    /** Downloads the known update, verifies it and opens the installer. Also the retry after a failure. */
    fun download() {
        val update = when (val current = mutableState.value) {
            is UpdateState.Available -> current.update
            is UpdateState.Failed -> current.update ?: return
            else -> return
        }
        if (!mutableState.compareAndSet(mutableState.value, UpdateState.Downloading(update, null))) return
        scope.launch { fetchAndInstall(update) }
    }

    private suspend fun fetchAndInstall(update: AppUpdate) {
        val apk = try {
            withContext(io) { fetch(update) }
        } catch (failure: IOException) {
            return fail("The download failed. Check your connection and try again.", update)
        }
        val problem = installer.reject(apk)
        if (problem != null) {
            apk.delete()
            return fail(problem, update)
        }
        mutableState.value = UpdateState.Ready(update, apk)
        install()
    }

    private suspend fun fetch(update: AppUpdate): File {
        downloadDir.deleteRecursively()
        if (!downloadDir.mkdirs()) throw IOException("Cannot create $downloadDir")
        val target = File(downloadDir, "update.apk")
        val sha256 = MessageDigest.getInstance("SHA-256")
        client.prepareGet(update.apk.url) {
            // A large download over a slow link may take minutes; the socket timeout still catches a stall.
            timeout { requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS }
        }.execute { response ->
            if (!response.status.isSuccess()) throw IOException("Download answered ${response.status.value}")
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(BUFFER_BYTES)
            var received = 0L
            target.outputStream().use { out ->
                while (true) {
                    val read = channel.readAvailable(buffer, 0, buffer.size)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    sha256.update(buffer, 0, read)
                    received += read
                    if (update.apk.size > 0) {
                        mutableState.value = UpdateState.Downloading(update, (received.toFloat() / update.apk.size).coerceAtMost(1f))
                    }
                }
            }
        }
        val actual = "sha256:" + sha256.digest().joinToString("") { "%02x".format(it) }
        if (update.apk.digest != null && !update.apk.digest.equals(actual, ignoreCase = true)) {
            target.delete()
            throw IOException("Checksum mismatch")
        }
        return target
    }

    fun install() {
        val ready = mutableState.value as? UpdateState.Ready ?: return
        try {
            installer.install(ready.apk)
        } catch (failure: IOException) {
            fail("Couldn't start the installer. Try again.", ready.update)
        } catch (failure: SecurityException) {
            fail("Android blocked the install. Allow installs from this app and try again.", ready.update)
        }
    }

    /** Reported by the system installer after [install]. */
    fun installFailed(message: String) {
        val ready = mutableState.value as? UpdateState.Ready ?: return
        fail(message, ready.update)
        mutablePrompt.value = true
    }

    private fun fail(message: String, update: AppUpdate) {
        mutableState.value = UpdateState.Failed(message, update)
    }

    companion object {
        const val RELEASES_URL = "https://api.github.com/repos/Tresillo2017/rybbit-android/releases?per_page=20"
        const val CHECK_INTERVAL_MILLIS = 24L * 60 * 60 * 1000
        private const val BUFFER_BYTES = 64 * 1024
    }
}
