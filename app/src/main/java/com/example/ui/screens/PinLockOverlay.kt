package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.BiometricAuthHelper
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.LocalMoneyColors
import kotlinx.coroutines.delay

@Composable
fun PinLockOverlay(
    errorText: String,
    biometricEnabled: Boolean = false,
    lockoutUntilMs: Long = 0L,
    onUnlock: (String) -> Unit,
    onBiometricSuccess: () -> Unit = {},
    onResetPin: () -> Unit = {}
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var bioMessage by remember { mutableStateOf("") }
    var showResetDialog by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val remainingLockoutSeconds = ((lockoutUntilMs - nowMs + 999L) / 1000L).coerceAtLeast(0L)
    val isLockedOut = remainingLockoutSeconds > 0L

    LaunchedEffect(lockoutUntilMs) {
        while (System.currentTimeMillis() < lockoutUntilMs) {
            nowMs = System.currentTimeMillis()
            delay(500L)
        }
        nowMs = System.currentTimeMillis()
    }

    val biometricHardwareReady = remember {
        BiometricAuthHelper.isBiometricAvailable(context)
    }
    val canUseBiometric = biometricEnabled && biometricHardwareReady

    fun triggerBiometric(onAuthenticated: () -> Unit = onBiometricSuccess) {
        bioMessage = ""
        BiometricAuthHelper.authenticate(
            context = context,
            title = "Unlock Expense Manager",
            subtitle = "Authenticate with your fingerprint or face",
            onSuccess = onAuthenticated,
            onError = { msg -> bioMessage = msg }
        )
    }

    LaunchedEffect(canUseBiometric) {
        if (canUseBiometric) {
            triggerBiometric()
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "Locked",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Enter PIN",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(18.dp))
            TextField(
                value = pin,
                onValueChange = { if (!isLockedOut) pin = it.filter(Char::isDigit).take(8) },
                enabled = !isLockedOut,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                textStyle = LocalTextStyle.current.copy(
                    textAlign = TextAlign.Center,
                    fontSize = 22.sp,
                    letterSpacing = 6.sp
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = {
                    if (!isLockedOut) {
                        onUnlock(pin)
                        pin = ""
                    }
                }),
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = mc.surfacePill,
                    unfocusedContainerColor = mc.surfacePill,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier
                    .widthIn(max = 260.dp)
                    .fillMaxWidth()
                    .testTag("pin_lock_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            val statusMessage = when {
                isLockedOut -> "Too many failed attempts. Try again in ${remainingLockoutSeconds}s."
                errorText.isNotBlank() -> errorText
                else -> bioMessage
            }
            Text(
                text = statusMessage,
                color = mc.danger,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.heightIn(min = 20.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            PrimaryActionButton(
                text = if (isLockedOut) "Locked (${remainingLockoutSeconds}s)" else "Unlock",
                enabled = !isLockedOut,
                onClick = {
                    onUnlock(pin)
                    pin = ""
                },
                modifier = Modifier
                    .widthIn(max = 260.dp)
                    .testTag("pin_unlock_button")
            )
            if (canUseBiometric) {
                Spacer(modifier = Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = { triggerBiometric() },
                    shape = CircleShape,
                    modifier = Modifier
                        .widthIn(max = 260.dp)
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("pin_biometric_button")
                ) {
                    Icon(Icons.Rounded.Fingerprint, contentDescription = "Unlock with biometrics", modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Use Biometrics", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            TextButton(
                onClick = { showResetDialog = true },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("pin_forgot_button")
            ) {
                Icon(Icons.Rounded.LockReset, contentDescription = "Forgot PIN", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Forgot PIN? Reset safely")
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            icon = { Icon(Icons.Rounded.LockReset, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Reset App PIN") },
            text = {
                Text(
                    if (biometricHardwareReady) {
                        "Verify your device biometrics to clear the app PIN. All transactions, accounts, and Family Vault records remain completely intact."
                    } else {
                        "Resetting the app PIN clears the lock screen so you are never permanently locked out. All transactions, accounts, and Family Vault records remain intact."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetDialog = false
                        if (biometricHardwareReady) {
                            triggerBiometric(onAuthenticated = onResetPin)
                        } else {
                            onResetPin()
                        }
                    },
                    modifier = Modifier.testTag("pin_reset_confirm_button")
                ) {
                    Text(if (biometricHardwareReady) "Verify & Reset PIN" else "Reset PIN")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun ExportTextSheetContent(
    title: String,
    text: String,
    onSaveFile: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onClose: () -> Unit
) {
    val mc = LocalMoneyColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        TextField(
            value = text,
            onValueChange = {},
            readOnly = true,
            minLines = 5,
            maxLines = 8,
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = mc.surfacePill,
                unfocusedContainerColor = mc.surfacePill,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            modifier = Modifier.fillMaxWidth()
        )
        PrimaryActionButton(text = "Download / Save file", onClick = onSaveFile)
        OutlinedButton(
            onClick = onShare,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text("Share")
        }
        OutlinedButton(
            onClick = onCopy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text("Copy text")
        }
        TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text("Close", color = mc.mutedText)
        }
    }
}
