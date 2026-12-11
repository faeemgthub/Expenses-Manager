package com.example.domain

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class InstallSessionEvent(
    val status: Int,
    val statusName: String,
    val rawMessage: String,
    val friendlyMessage: String
)

/**
 * Receives Android PackageInstaller session results so the in-app updater can prompt user
 * confirmation and report the exact failure reason (signature mismatch, downgrade, OEM block, etc.)
 * instead of a generic "App not installed" dialog.
 */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val rawMsg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(confirmIntent)
                    } catch (e: Exception) {
                        emitEvent(
                            InstallSessionEvent(
                                status = PackageInstaller.STATUS_FAILURE,
                                statusName = "LAUNCH_FAILED",
                                rawMessage = e.localizedMessage ?: "Could not open installer prompt",
                                friendlyMessage = "Android could not launch the update confirmation dialog."
                            )
                        )
                    }
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                emitEvent(
                    InstallSessionEvent(
                        status = status,
                        statusName = "STATUS_SUCCESS",
                        rawMessage = rawMsg,
                        friendlyMessage = "Update installed successfully!"
                    )
                )
            }

            else -> {
                val (name, friendly) = explainStatus(status, rawMsg)
                emitEvent(
                    InstallSessionEvent(
                        status = status,
                        statusName = name,
                        rawMessage = rawMsg,
                        friendlyMessage = friendly
                    )
                )
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.example.ACTION_IN_APP_UPDATE_RESULT"

        private val _installEvents = MutableSharedFlow<InstallSessionEvent>(extraBufferCapacity = 4)
        val installEvents: SharedFlow<InstallSessionEvent> = _installEvents.asSharedFlow()

        private fun emitEvent(event: InstallSessionEvent) {
            _installEvents.tryEmit(event)
        }

        private fun explainStatus(status: Int, rawMsg: String): Pair<String, String> {
            val upper = rawMsg.uppercase()
            return when {
                upper.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE") ||
                    upper.contains("SIGNATURES DO NOT MATCH") ||
                    status == PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                    "STATUS_FAILURE_CONFLICT" to
                        "Signing key mismatch: the installed build was signed with a different key than this APK. Sync to Google Drive, uninstall the old build ONCE, then install this APK so all future updates work in-place."
                }
                upper.contains("VERSION_DOWNGRADE") -> {
                    "INSTALL_FAILED_VERSION_DOWNGRADE" to
                        "Version downgrade blocked: the installed app has a higher version code than this APK."
                }
                status == PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                    "STATUS_FAILURE_BLOCKED" to
                        "Blocked by your phone's security installer (e.g. OnePlus StdSP Core or Play Protect). On OnePlus: Settings → Apps → App Management → ⋮ Show system → StdSP Core → Uninstall updates/Disable, or try 'Open with System Installer' below."
                }
                status == PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    "STATUS_FAILURE_ABORTED" to
                        "Installation was cancelled before completing."
                }
                status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                    "STATUS_FAILURE_INCOMPATIBLE" to
                        "This APK is marked incompatible with the existing app or device."
                }
                status == PackageInstaller.STATUS_FAILURE_INVALID -> {
                    "STATUS_FAILURE_INVALID" to
                        "The downloaded APK was incomplete or corrupted. Tap Retry to download it again."
                }
                status == PackageInstaller.STATUS_FAILURE_STORAGE -> {
                    "STATUS_FAILURE_STORAGE" to
                        "Not enough free storage space to install the update."
                }
                else -> {
                    "STATUS_FAILURE($status)" to
                        "Installation failed${if (rawMsg.isNotBlank()) ": $rawMsg" else ""}. Try 'Open with System Installer' below."
                }
            }
        }
    }
}
