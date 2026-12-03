package com.geno1024.aigp.inspire.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/**
 * Reports how an install started by [ApkInstaller] ended.
 *
 * Committing a session does not put a confirmation on screen on every device;
 * the platform may hand the app an intent and wait to be asked. That intent is
 * started here, and the terminal status is published to [InstallStatus].
 */
class InstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ApkInstaller.ACTION) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = intent.confirmation()
            if (confirm == null) {
                InstallStatus.publish(InstallStatus.NO_INSTALLER)
                return
            }
            runCatching {
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure {
                InstallStatus.publish(InstallStatus.NO_INSTALLER)
            }
            return
        }
        InstallStatus.publish(status)
    }

    private fun Intent.confirmation(): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(Intent.EXTRA_INTENT)
        }
}
