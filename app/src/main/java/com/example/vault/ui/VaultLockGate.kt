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
    onSetupPasscode: (String, Boolean) -> Unit,
    onUnlockPasscode: (String, (Boolean) -> Unit) -> Unit,
    onUnlockBiometricSuccess: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    val biometricAvailable = remember { BiometricAuthHelper.isBiometricAvailable(context) }

    var pinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var enableBio by remember(biometricAvailable) { mutableStateOf(biometricAvailable) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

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
                            errorMsg = null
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
                            errorMsg = null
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

                AnimatedVisibility(visible = !errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg.orEmpty(),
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
                            pinInput.length < 4 -> errorMsg = "Passcode must be at least 4 digits"
                            pinInput != confirmPinInput -> errorMsg = "Passcodes do not match"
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
                            errorMsg = null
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

                AnimatedVisibility(visible = !errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = mc.danger,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                PrimaryActionButton(
                    text = "Unlock Vault",
                    onClick = {
                        if (pinInput.length < 4) {
                            errorMsg = "Enter your Vault Passcode"
                        } else {
                            onUnlockPasscode(pinInput) { ok ->
                                if (!ok) {
                                    errorMsg = "Incorrect Vault Passcode"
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
                                onError = { errorMsg = it }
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
            }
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
