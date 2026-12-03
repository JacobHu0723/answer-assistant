package com.jacob.answerassistant.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast

/**
 * Receives the `PackageInstaller` session status. A pending user action launches the system
 * confirmation; failures surface as a Chinese toast. Success needs no UI: the app is replaced.
 */
class UpdateInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_STATUS) return
        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent
                    ?: return
                confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(confirmation)
            }

            PackageInstaller.STATUS_SUCCESS -> Unit

            else -> Toast.makeText(
                context,
                context.getString(installStatusMessageRes(status)),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS = "com.jacob.answerassistant.action.INSTALL_STATUS"
    }
}
