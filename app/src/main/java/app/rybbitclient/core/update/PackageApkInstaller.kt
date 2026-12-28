package app.rybbitclient.core.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import app.rybbitclient.RybbitApp
import java.io.File

/** Installs through a [PackageInstaller] session; the system asks the user to confirm. */
class PackageApkInstaller(private val context: Context) : ApkInstaller {

    override fun reject(apk: File): String? {
        val manager = context.packageManager
        val incoming = manager.getPackageArchiveInfo(apk.path, 0)
            ?: return "The downloaded file isn't a valid app package."
        if (incoming.packageName != context.packageName) return "The downloaded file is a different app."
        val installed = manager.getPackageInfo(context.packageName, 0)
        if (PackageInfoCompat.getLongVersionCode(incoming) < PackageInfoCompat.getLongVersionCode(installed)) {
            return "The downloaded version is older than the installed one."
        }
        return null
    }

    override fun install(apk: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return false
        }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) params.setInstallReason(PackageManager.INSTALL_REASON_USER)
        // A blocked or ignored confirmation leaves its session behind, and the system caps how many an app may hold.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val sessionId = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                // Mutable because the installer adds the status extras; explicit so nothing else can receive it.
                val status = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    Intent(context, InstallStatusReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(status.intentSender)
                committed = true
            }
        } finally {
            if (!committed) installer.abandonSession(sessionId)
        }
        return true
    }
}

/** Receives the installer's progress. Not exported: only the PendingIntent above reaches it. */
class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as RybbitApp).container.appUpdater
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            // The process is replaced on success; a cancel leaves the APK ready to install again.
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> updater.installFailed("This release doesn't support this device.")
            PackageInstaller.STATUS_FAILURE_CONFLICT ->
                updater.installFailed(
                    "This release can't replace the installed app, usually because it was signed with a different key.",
                )
            PackageInstaller.STATUS_FAILURE_STORAGE -> updater.installFailed("Not enough storage to install the update.")
            else -> updater.installFailed("The install failed. Try again.")
        }
    }
}
