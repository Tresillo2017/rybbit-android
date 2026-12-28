package app.rybbitclient.core.update

import app.rybbitclient.core.network.HttpClientFactory
import app.rybbitclient.core.storage.AppPreferences
import app.rybbitclient.core.storage.InMemoryKeyValueStore
import app.rybbitclient.testsupport.USER_AGENT
import app.rybbitclient.testsupport.respondJson
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdaterTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val apkBytes = "not really an apk".toByteArray()
    private val goodDigest = "sha256:" + MessageDigest.getInstance("SHA-256").digest(apkBytes)
        .joinToString("") { "%02x".format(it) }

    private class FakeInstaller(var rejection: String? = null) : ApkInstaller {
        val installed = mutableListOf<File>()
        override fun reject(apk: File) = rejection
        override fun install(apk: File): Boolean = installed.add(apk)
    }

    private fun releaseJson(tag: String, digest: String = goodDigest, draft: Boolean = false, asset: String = "app.apk") =
        """{"tag_name":"$tag","draft":$draft,"prerelease":true,"body":"notes","assets":[{"name":"$asset",
           "browser_download_url":"https://github.com/dl/$tag","size":${apkBytes.size},"digest":"$digest"}]}"""

    private var requests = 0

    private fun TestScope.updater(
        releases: String,
        installer: ApkInstaller = FakeInstaller(),
        status: HttpStatusCode = HttpStatusCode.OK,
        preferences: AppPreferences = AppPreferences(InMemoryKeyValueStore()),
    ): AppUpdater {
        val engine = MockEngine { request ->
            requests++
            if (request.url.host == "api.github.com") respondJson(releases, status) else respond(apkBytes, status)
        }
        return AppUpdater(
            client = HttpClientFactory(USER_AGENT, engine).create(),
            preferences = preferences,
            installer = installer,
            currentVersion = "0.2.1",
            downloadDir = folder.root.resolve("updates"),
            enabled = true,
            scope = backgroundScope,
            io = UnconfinedTestDispatcher(testScheduler),
            clock = { 1_000_000_000L },
        )
    }

    // Ktor runs the mock engine on real threads, so wait in real time rather than on the virtual clock.
    private suspend inline fun <reified T : UpdateState> AppUpdater.await(): T =
        withContext(Dispatchers.Default) { withTimeout(5_000) { state.first { it is T } as T } }

    private suspend fun awaitUntil(condition: suspend () -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (!condition()) delay(10) } }

    @Test
    fun `picks the highest newer release that has an apk`() {
        fun release(tag: String, draft: Boolean = false, asset: String = "a.apk") =
            GitHubRelease(tag, draft, assets = listOf(GitHubAsset(asset, "u")))

        val releases = listOf(
            release("v0.2.1"), release("v0.9.0"), release("v0.10.0"), release("v1.0.0", draft = true),
            release("v2.0.0", asset = "notes.txt"), release("nightly"),
        )

        assertEquals("0.10.0", selectUpdate(releases, "0.2.1")?.version)
        assertNull(selectUpdate(releases, "0.10.0"))
        assertNull(selectUpdate(releases, "0.10"))
    }

    @Test
    fun `check then download verifies and installs`() = runTest(UnconfinedTestDispatcher()) {
        val installer = FakeInstaller()
        val updater = updater("[${releaseJson("v0.3.0")}]", installer)

        updater.checkNow()
        assertEquals("0.3.0", updater.await<UpdateState.Available>().update.version)
        assertTrue(updater.prompt.value)

        updater.download()
        val ready = updater.await<UpdateState.Ready>()

        assertTrue(ready.apk.readBytes().contentEquals(apkBytes))
        awaitUntil { installer.installed.isNotEmpty() }
        assertEquals(listOf(ready.apk), installer.installed)
    }

    @Test
    fun `a checksum mismatch never reaches the installer`() = runTest(UnconfinedTestDispatcher()) {
        val installer = FakeInstaller()
        val updater = updater("[${releaseJson("v0.3.0", digest = "sha256:00")}]", installer)
        updater.checkNow()
        updater.await<UpdateState.Available>()

        updater.download()
        updater.await<UpdateState.Failed>()

        assertTrue(installer.installed.isEmpty())
    }

    @Test
    fun `a rejected package is deleted and not installed`() = runTest(UnconfinedTestDispatcher()) {
        val installer = FakeInstaller(rejection = "different app")
        val updater = updater("[${releaseJson("v0.3.0")}]", installer)
        updater.checkNow()
        updater.await<UpdateState.Available>()

        updater.download()

        assertEquals("different app", updater.await<UpdateState.Failed>().message)
        assertTrue(installer.installed.isEmpty())
        assertTrue(folder.root.resolve("updates").listFiles().isNullOrEmpty())
    }

    @Test
    fun `a failed manual check says so`() = runTest(UnconfinedTestDispatcher()) {
        val updater = updater("{}", status = HttpStatusCode.Forbidden)

        updater.checkNow()

        assertNull(updater.await<UpdateState.Failed>().update)
    }

    @Test
    fun `the launch check runs once a day and respects the switch`() = runTest(UnconfinedTestDispatcher()) {
        val preferences = AppPreferences(InMemoryKeyValueStore())
        val updater = updater("[]", preferences = preferences)

        preferences.setAutoUpdateCheck(false)
        updater.checkIfDue()
        assertEquals(0, requests)

        preferences.setAutoUpdateCheck(true)
        updater.checkIfDue()
        updater.await<UpdateState.UpToDate>()
        updater.checkIfDue()

        assertEquals(1, requests)
    }

    @Test
    fun `a found update is offered again after a restart unless it was dismissed`() = runTest(UnconfinedTestDispatcher()) {
        val preferences = AppPreferences(InMemoryKeyValueStore())
        val updater = updater("[${releaseJson("v0.3.0")}]", preferences = preferences)
        updater.checkIfDue()
        updater.await<UpdateState.Available>()
        assertNull(preferences.lastUpdateCheck())

        updater.dismiss()

        awaitUntil { preferences.lastUpdateCheck() != null }
        assertEquals(1_000_000_000L, preferences.lastUpdateCheck())
    }

    @Test
    fun `Later during a download keeps the installer closed`() = runTest(UnconfinedTestDispatcher()) {
        val installer = FakeInstaller()
        val updater = updater("[${releaseJson("v0.3.0")}]", installer)
        updater.checkNow()
        updater.await<UpdateState.Available>()

        updater.download()
        updater.dismiss()
        updater.await<UpdateState.Ready>()

        assertTrue(installer.installed.isEmpty())
    }
}
