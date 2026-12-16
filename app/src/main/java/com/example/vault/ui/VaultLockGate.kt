package com.example.vault.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.BiometricAuthHelper
import com.example.ui.components.FintechCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.OutfitDisplay

/**
 * Dedicated authentication gate for Family Legacy Vault.
 * Requires a separate Vault Passcode (PBKDF2-HMAC-SHA256) and optional Biometric authentication
 * independent from the main Expense Manager lock.
 */
@Composable
fun VaultLockGate(
    isPasscodeConfigured: Boolean,
    vaultBiometricEnabled: Boolean,
    lockoutUntilMs: Long = 0L,
    lockError: String = "",
    hasAppPin: Boolean = false,
    onSetupPasscode: (String, Boolean) -> Unit,
    onUnlockPasscode: (String, (Boolean) -> Unit) -> Unit,
    onUnlockBiometricSuccess: () -> Unit,
    onClearError: () -> Unit = {},
    onRecoverWithAppPin: (String, String, (Boolean, String?) -> Unit) -> Unit = { _, _, cb -> cb(false, "Unavailable") },
    onOpenBackupRecovery: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    val biometricAvailable = remember { BiometricAuthHelper.isBiometricAvailable(context) }

    var pinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var enableBio by remember(biometricAvailable) { mutableStateOf(biometricAvailable) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showForgotDialog by remember { mutableStateOf(false) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val isLockedOut = lockoutUntilMs > nowMs
    val remainingCooldownSec = if (isLockedOut) ((lockoutUntilMs - nowMs + 999L) / 1000L).coerceAtLeast(1L) else 0L

    LaunchedEffect(lockoutUntilMs) {
        if (lockoutUntilMs > System.currentTimeMillis()) {
            while (System.currentTimeMillis() < lockoutUntilMs) {
                nowMs = System.currentTimeMillis()
                kotlinx.coroutines.delay(1000L)
            }
            nowMs = System.currentTimeMillis()
        }
    }

    val effectiveError = when {
        isLockedOut -> "Too many attempts. Try again in ${remainingCooldownSec}s."
        !localError.isNullOrBlank() -> localError
        lockError.isNotBlank() -> lockError
        else -> null
    }

    // Auto-trigger biometric prompt once when vault is locked & biometric enabled
    LaunchedEffect(isPasscodeConfigured, vaultBiometricEnabled) {
        if (isPasscodeConfigured && vaultBiometricEnabled && biometricAvailable) {
            BiometricAuthHelper.authenticate(
                context = context,
                title = "Unlock Family Legacy Vault",
                subtitle = "Verify your identity to access private family records",
                onSuccess = onUnlockBiometricSuccess,
                onError = { /* Keep passcode entry visible */ }
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .widthIn(max = 520.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        if (onBack != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                TextButton(onClick = onBack, modifier = Modifier.testTag("vault_lock_back_btn")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Back")
                }
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Executive Copper Shield Emblem
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            mc.heroPrimary.copy(alpha = 0.92f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.VerifiedUser,
                contentDescription = "Family Legacy Vault security shield",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(38.dp)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "FAMILY LEGACY VAULT",
                style = MaterialTheme.typography.labelLarge.copy(
                    letterSpacing = 1.8.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isPasscodeConfigured) "Vault is Locked" else "Secure Your Family Vault",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFamily = OutfitDisplay,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Everything your family needs to know, securely organised for the future.",
                style = MaterialTheme.typography.bodyMedium,
                color = mc.mutedText,
                textAlign = TextAlign.Center
            )
        }

        if (!isPasscodeConfigured) {
            // First-Time Setup Card
            FintechCard(contentPadding = 20.dp) {
                Text(
                    text = "Create Dedicated Vault Passcode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Uses a separate passcode from Expense Manager with AES-256-GCM encryption via Android Keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        if (it.length <= 8 && it.all(Char::isDigit)) {
                            pinInput = it
                            localError = null
                        }
                    },
                    label = { Text("Vault Passcode (4–8 digits)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_setup_pin_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = confirmPinInput,
                    onValueChange = {
                        if (it.length <= 8 && it.all(Char::isDigit)) {
                            confirmPinInput = it
                            localError = null
                        }
                    },
                    label = { Text("Confirm Vault Passcode") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_setup_confirm_pin_input")
                )

                if (biometricAvailable) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable Biometric Unlock",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Use fingerprint or face unlock alongside your passcode",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }
                        Switch(
                            checked = enableBio,
                            onCheckedChange = { enableBio = it },
                            modifier = Modifier.testTag("vault_setup_biometric_switch")
                        )
                    }
                }

                AnimatedVisibility(visible = !effectiveError.isNullOrBlank()) {
                    Text(
                        text = effectiveError.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = mc.danger,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                PrimaryActionButton(
                    text = "Activate Family Legacy Vault",
                    onClick = {
                        when {
                            pinInput.length < 4 -> localError = "Passcode must be at least 4 digits"
                            pinInput != confirmPinInput -> localError = "Passcodes do not match"
                            else -> onSetupPasscode(pinInput, enableBio && biometricAvailable)
                        }
                    },
                    modifier = Modifier.testTag("vault_activate_button")
                )
            }
        } else {
            // Returning Unlock Card
            FintechCard(contentPadding = 20.dp) {
                Text(
                    text = "Enter Vault Passcode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        if (it.length <= 8 && it.all(Char::isDigit)) {
                            pinInput = it
                            localError = null
                            if (lockError.isNotBlank()) onClearError()
                        }
                    },
                    label = { Text("Vault Passcode") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_unlock_pin_input")
                )

                AnimatedVisibility(visible = !effectiveError.isNullOrBlank()) {
                    Text(
                        text = effectiveError.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = mc.danger,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                PrimaryActionButton(
                    text = if (isLockedOut) "Locked (${remainingCooldownSec}s)" else "Unlock Vault",
                    enabled = !isLockedOut,
                    onClick = {
                        if (pinInput.length < 4) {
                            localError = "Enter your Vault Passcode"
                        } else {
                            onUnlockPasscode(pinInput) { ok ->
                                if (!ok) {
                                    pinInput = ""
                                }
                            }
                        }
                    },
                    modifier = Modifier.testTag("vault_unlock_button")
                )

                if (vaultBiometricEnabled && biometricAvailable) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            BiometricAuthHelper.authenticate(
                                context = context,
                                title = "Unlock Family Legacy Vault",
                                subtitle = "Verify your identity to open private family records",
                                onSuccess = onUnlockBiometricSuccess,
                                onError = { localError = it }
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, mc.dividerLine),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("vault_biometric_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = "Unlock with Biometrics",
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unlock with Biometrics", fontWeight = FontWeight.SemiBold)
                    }
                }

                if (hasAppPin || onOpenBackupRecovery != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { showForgotDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("vault_forgot_passcode_button")
                    ) {
                        Text("Forgot Passcode / Recover Vault", color = mc.mutedText)
                    }
                }
            }
        }

        if (showForgotDialog) {
            var appPinInput by remember { mutableStateOf("") }
            var newVaultPin by remember { mutableStateOf("") }
            var confirmVaultPin by remember { mutableStateOf("") }
            var recoveryErr by remember { mutableStateOf<String?>(null) }

            AlertDialog(
                onDismissRequest = { showForgotDialog = false },
                icon = { Icon(Icons.Rounded.LockReset, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = { Text("Recover Family Vault Access") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            if (hasAppPin) {
                                "Verify your main Expense Manager App PIN to set a new Vault Passcode without affecting any saved records or Keystore keys."
                            } else {
                                "Restore access safely using your passphrase-protected Family Vault backup bundle."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                        if (hasAppPin) {
                            OutlinedTextField(
                                value = appPinInput,
                                onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) { appPinInput = it; recoveryErr = null } },
                                label = { Text("Main App PIN") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("vault_recovery_app_pin_input")
                            )
                            OutlinedTextField(
                                value = newVaultPin,
                                onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) { newVaultPin = it; recoveryErr = null } },
                                label = { Text("New Vault Passcode (4–8 digits)") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("vault_recovery_new_pin_input")
                            )
                            OutlinedTextField(
                                value = confirmVaultPin,
                                onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) { confirmVaultPin = it; recoveryErr = null } },
                                label = { Text("Confirm New Vault Passcode") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("vault_recovery_confirm_pin_input")
                            )
                        }
                        if (recoveryErr != null) {
                            Text(recoveryErr!!, style = MaterialTheme.typography.labelSmall, color = mc.danger)
                        }
                        if (onOpenBackupRecovery != null) {
                            OutlinedButton(
                                onClick = {
                                    showForgotDialog = false
                                    onOpenBackupRecovery()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("vault_recovery_from_backup_btn")
                            ) {
                                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Restore Encrypted Backup File")
                            }
                        }
                    }
                },
                confirmButton = {
                    if (hasAppPin) {
                        Button(
                            onClick = {
                                when {
                                    appPinInput.length < 4 -> recoveryErr = "Enter your App PIN"
                                    newVaultPin.length !in 4..8 -> recoveryErr = "New passcode must be 4 to 8 digits"
                                    newVaultPin != confirmVaultPin -> recoveryErr = "New passcodes do not match"
                                    else -> onRecoverWithAppPin(appPinInput, newVaultPin) { ok, err ->
                                        if (ok) {
                                            showForgotDialog = false
                                        } else {
                                            recoveryErr = err ?: "Verification failed"
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.testTag("vault_recovery_reset_pin_btn")
                        ) { Text("Verify & Reset") }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showForgotDialog = false }) { Text("Cancel") }
                }
            )
        }

        // Security Standards Guarantee Strip
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = mc.surfacePill.copy(alpha = 0.7f),
            border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VaultSecurityGuaranteeRow(
                    Icons.Rounded.EnhancedEncryption,
                    "AES-256-GCM encryption via Android Keystore — stays privately on your device"
                )
                VaultSecurityGuaranteeRow(
                    Icons.Rounded.NoEncryptionGmailerrorred,
                    "Never stores ATM PINs, UPI PINs, CVVs, OTPs, or banking login passwords"
                )
                VaultSecurityGuaranteeRow(
                    Icons.Rounded.Timer,
                    "Automatic session locking, audit logging & secure temp-file wiping"
                )
            }
        }
        Spacer(modifier = Modifier.height(80.dp))
    }
}

@Composable
private fun VaultSecurityGuaranteeRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    val mc = LocalMoneyColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = mc.mutedText,
            lineHeight = 16.sp
        )
    }
}
