package com.geno1024.aigp.inspire.update

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Hands a downloaded build to the platform installer.
 *
 * An app cannot replace itself, so this goes through [PackageInstaller]: the
 * APK is streamed into a session on a background thread, and [InstallReceiver]
 * reports how it ended, including the confirmation the platform defers on some
 * devices.
 *
 * If a session cannot be started, the build is opened through a scoped
 * [FileProvider] grant instead, which is the route older OEM installers know.
 */
object ApkInstaller {

    const val ACTION = "com.geno1024.aigp.inspire.INSTALL_RESULT"
    const val APK_MIME = "application/vnd.android.package-archive"

    fun canInstallPackages(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    /** The one setting that allows installs, opened rather than described. */
    fun openInstallPermission(context: Context) {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri(),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /**
     * Throws when neither a package installer session nor the provider route
     * could be started. Committing a session is asynchronous; its outcome
     * arrives at [InstallReceiver].
     */
    suspend fun install(context: Context, apk: File) {
        val failure = withContext(Dispatchers.IO) {
            runCatching { sessionInstall(context, apk) }.exceptionOrNull()
        }
        if (failure == null) return
        // The APK is still in the cache, so the provider route is the second try.
        openWithProvider(context, apk)
    }

    private fun sessionInstall(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL,
        ).apply {
            // Name the app explicitly; the session then knows it is replacing us
            // instead of having to infer the package from the APK alone.
            setAppPackageName(context.packageName)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite(apk.name, 0, apk.length()).use { output ->
                apk.inputStream().use { input -> input.copyTo(output) }
                session.fsync(output)
            }
            session.commit(resultIntent(context).intentSender)
        }
    }

    private fun resultIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(ACTION).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

    private fun openWithProvider(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(view)
        } catch (_: ActivityNotFoundException) {
            // Some OEMs only advertise the legacy action.
            @Suppress("DEPRECATION")
            context.startActivity(
                Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    setDataAndType(uri, APK_MIME)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }
    }
}
