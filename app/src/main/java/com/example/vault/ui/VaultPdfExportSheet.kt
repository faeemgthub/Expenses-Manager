package com.example.vault.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.domain.MoneyUtils
import com.example.ui.components.DatePickerField
import com.example.ui.components.FintechCard
import com.example.ui.theme.LocalMoneyColors
import com.example.vault.pdf.FamilyVaultPdfGenerator
import com.example.vault.pdf.PdfPasswordEncryptor
import com.example.vault.pdf.PdfPasswordStrength
import com.example.vault.pdf.PdfPasswordValidation
import com.example.vault.pdf.VaultDossierDataBuilder
import com.example.vault.pdf.VaultPdfCategory
import com.example.vault.pdf.VaultPdfConfig
import com.example.vault.pdf.VaultReportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PdfExportAction { SAVE_DEVICE, SHARE }

internal data class PdfExportSuccessInfo(
    val reportName: String,
    val fileName: String,
    val fileLocation: String,
    val encryptionSpec: String,
    val shareUri: Uri?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultPdfExportSheet(
    state: VaultUiState,
    onDismiss: () -> Unit,
    onExportedAudit: (reportTitle: String, passwordProtected: Boolean, masked: Boolean) -> Unit,
    onShowToast: (String) -> Unit
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var reportType by remember { mutableStateOf(VaultReportType.COMPLETE_DOSSIER) }
    var reportTitle by remember { mutableStateOf(VaultReportType.COMPLETE_DOSSIER.title) }
    var familyName by remember { mutableStateOf(VaultDossierDataBuilder.deriveDefaultFamilyName(state.members)) }
    var selectedMemberIds by remember {
        mutableStateOf(
            if (state.selectedMemberId != null) setOf(state.selectedMemberId) else emptySet()
        )
    }
    var includedCategories by remember { mutableStateOf(VaultPdfCategory.entries.toSet()) }
    var includeTableOfContents by remember { mutableStateOf(true) }
    var includeCharts by remember { mutableStateOf(true) }
    var includeVerificationHistory by remember { mutableStateOf(true) }
    var reportDateYmd by remember { mutableStateOf(MoneyUtils.todayYmd()) }

    // Mandatory password setup fields (never logged, always cleared after generation)
    var pdfPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var passwordTouched by remember { mutableStateOf(false) }

    var isGenerating by remember { mutableStateOf(false) }
    var pendingConfirmAction by remember { mutableStateOf<PdfExportAction?>(null) }
    var successInfo by remember { mutableStateOf<PdfExportSuccessInfo?>(null) }

    val passwordValidation = remember(pdfPassword, confirmPassword) {
        PdfPasswordEncryptor.validatePassword(pdfPassword, confirmPassword)
    }

    fun clearPasswordFields() {
        pdfPassword = ""
        confirmPassword = ""
        showPassword = false
        showConfirmPassword = false
        passwordTouched = false
    }

    fun currentConfig(): VaultPdfConfig = VaultPdfConfig(
        reportType = reportType,
        reportTitle = reportTitle.trim(),
        familyName = familyName.trim(),
        selectedMemberIds = selectedMemberIds,
        includedCategories = includedCategories,
        includeTableOfContents = includeTableOfContents,
        includeCharts = includeCharts,
        includeVerificationHistory = includeVerificationHistory,
        reportDateYmd = reportDateYmd.ifBlank { MoneyUtils.todayYmd() },
        pdfPassword = pdfPassword.trim()
    )

    val savePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val cfg = currentConfig()
        val check = PdfPasswordEncryptor.validatePassword(pdfPassword, confirmPassword)
        if (!check.isValid) {
            passwordTouched = true
            onShowToast(check.errorMessage ?: "A valid password is required.")
            return@rememberLauncherForActivityResult
        }
        isGenerating = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        FamilyVaultPdfGenerator.writeToStream(context, state, cfg, out)
                    } ?: throw IllegalStateException("Could not open destination file")
                }
                onExportedAudit(cfg.resolvedTitle, true, false)
                val suggestedName = FamilyVaultPdfGenerator.suggestedFileName(cfg)
                successInfo = PdfExportSuccessInfo(
                    reportName = cfg.resolvedTitle,
                    fileName = suggestedName,
                    fileLocation = uri.lastPathSegment?.ifBlank { "Selected Device Folder" } ?: "Selected Device Folder",
                    encryptionSpec = PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL,
                    shareUri = uri
                )
            } catch (e: Exception) {
                onShowToast("PDF save failed: ${e.message}")
            } finally {
                clearPasswordFields()
                isGenerating = false
            }
        }
    }

    fun executeConfirmedAction(action: PdfExportAction) {
        val check = PdfPasswordEncryptor.validatePassword(pdfPassword, confirmPassword)
        if (!check.isValid) {
            passwordTouched = true
            onShowToast(check.errorMessage ?: "A valid password is required.")
            return
        }
        val cfg = currentConfig()
        when (action) {
            PdfExportAction.SAVE_DEVICE -> {
                savePdfLauncher.launch(FamilyVaultPdfGenerator.suggestedFileName(cfg))
            }
            PdfExportAction.SHARE -> {
                isGenerating = true
                scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            FamilyVaultPdfGenerator.generateEncryptedFileWithMetadata(context, state, cfg)
                        }
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            result.file
                        )
                        onExportedAudit(cfg.resolvedTitle, true, false)
                        successInfo = PdfExportSuccessInfo(
                            reportName = result.reportTitle,
                            fileName = result.fileName,
                            fileLocation = result.displayLocation,
                            encryptionSpec = result.encryptionSpec,
                            shareUri = uri
                        )
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, "Family Legacy Vault — ${result.reportTitle}")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Encrypted ${result.reportTitle}"))
                    } catch (e: Exception) {
                        onShowToast("PDF export failed: ${e.message}")
                    } finally {
                        clearPasswordFields()
                        isGenerating = false
                    }
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (!isGenerating) {
                clearPasswordFields()
                onDismiss()
            }
        },
        containerColor = mc.cardBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                ) {
                    Icon(
                        Icons.Rounded.PictureAsPdf,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(10.dp).size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = "Family Legacy Dossier PDF",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Executive wealth-management dossier · Mandatory AES-256 protection",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
            }

            // Full Unmasked Information Notice
            VaultLegalNoticeCard(
                title = "Full Unmasked Family Dossier",
                body = "This PDF displays complete, unmasked personal and financial identifiers (bank account numbers, IFSC, Aadhaar, PAN, Passport, policy numbers, UAN, PRAN, loan & nominee details) so authorised family members can act immediately without missing information. Mandatory AES-256 password encryption is enforced on every file.",
                icon = Icons.Rounded.VerifiedUser
            )

            // 1. Report Type Selector (4 types)
            Text(
                "1. Report Type",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VaultReportType.entries.forEach { type ->
                    val selected = reportType == type
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else mc.surfacePill,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else mc.dividerLine.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val prevDefault = reportType.title
                                reportType = type
                                if (reportTitle.isBlank() || reportTitle == prevDefault) {
                                    reportTitle = type.title
                                }
                            }
                            .testTag("pdf_type_${type.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    val prevDefault = reportType.title
                                    reportType = type
                                    if (reportTitle.isBlank() || reportTitle == prevDefault) {
                                        reportTitle = type.title
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(type.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(type.subtitle, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            }
                        }
                    }
                }
            }

            // 2. Dossier Details
            Text(
                "2. Dossier Cover & Date",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedTextField(
                value = reportTitle,
                onValueChange = { reportTitle = it },
                label = { Text("Report Title") },
                placeholder = { Text(reportType.title) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("pdf_report_title_input")
            )
            OutlinedTextField(
                value = familyName,
                onValueChange = { familyName = it },
                label = { Text("Family Name (Cover Page)") },
                placeholder = { Text("e.g., Sharma Family") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("pdf_family_name_input")
            )
            DatePickerField(
                label = "Report Date (DD-MM-YYYY)",
                dateYmd = reportDateYmd,
                onDateSelected = { reportDateYmd = it },
                placeholder = "Select report date (DD-MM-YYYY)"
            )

            // 3. Family Member Filter
            if (state.members.isNotEmpty()) {
                Text(
                    "3. Family Members Included",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedMemberIds.isEmpty(),
                        onClick = { selectedMemberIds = emptySet() },
                        label = { Text("All Members (${state.members.size})") },
                        modifier = Modifier.testTag("pdf_members_all")
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.members.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { member ->
                                val isSelected = selectedMemberIds.contains(member.id)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        selectedMemberIds = if (isSelected) {
                                            selectedMemberIds - member.id
                                        } else {
                                            selectedMemberIds + member.id
                                        }
                                    },
                                    label = { Text("${member.fullName.substringBefore(" ")} (${member.relationship})", maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // 4. Custom Section Picker (for Custom Report)
            if (reportType == VaultReportType.CUSTOM_REPORT) {
                Text(
                    "4. Custom Sections Included",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    VaultPdfCategory.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { cat ->
                                val checked = includedCategories.contains(cat)
                                FilterChip(
                                    selected = checked,
                                    onClick = {
                                        includedCategories = if (checked && includedCategories.size > 1) {
                                            includedCategories - cat
                                        } else {
                                            includedCategories + cat
                                        }
                                    },
                                    label = { Text(cat.label, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // 5. Dossier Options
            Text(
                "Report Options",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            FintechCard(contentPadding = 12.dp, cornerRadius = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PdfToggleRow(
                        title = "Include Table of Contents",
                        subtitle = "Two-pass exact section & page directory",
                        checked = includeTableOfContents,
                        onCheckedChange = { includeTableOfContents = it }
                    )
                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f))
                    PdfToggleRow(
                        title = "Include Visual Financial Charts",
                        subtitle = "Assets vs Liabilities, Allocation, Insurance, Loan & Readiness visuals",
                        checked = includeCharts,
                        onCheckedChange = { includeCharts = it }
                    )
                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f))
                    PdfToggleRow(
                        title = "Include Verification History",
                        subtitle = "Last updated, last verified date, method & verification source per record",
                        checked = includeVerificationHistory,
                        onCheckedChange = { includeVerificationHistory = it }
                    )
                }
            }

            // 6. Mandatory AES-256 PDF Password Setup (NO BYPASS)
            MandatoryPdfPasswordCard(
                password = pdfPassword,
                confirmPassword = confirmPassword,
                showPassword = showPassword,
                showConfirmPassword = showConfirmPassword,
                validation = passwordValidation,
                showErrors = passwordTouched || confirmPassword.isNotEmpty() || pdfPassword.isNotEmpty(),
                onPasswordChange = {
                    pdfPassword = it
                    passwordTouched = true
                },
                onConfirmPasswordChange = {
                    confirmPassword = it
                    passwordTouched = true
                },
                onToggleShowPassword = { showPassword = !showPassword },
                onToggleShowConfirmPassword = { showConfirmPassword = !showConfirmPassword }
            )

            // Action Buttons (gated on valid password — no unencrypted bypass)
            if (isGenerating) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Generating AES-256 encrypted PDF dossier…", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            passwordTouched = true
                            if (passwordValidation.isValid) {
                                pendingConfirmAction = PdfExportAction.SAVE_DEVICE
                            } else {
                                onShowToast(passwordValidation.errorMessage ?: "Set and confirm a valid PDF password.")
                            }
                        },
                        enabled = passwordValidation.isValid,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("pdf_save_device_button")
                    ) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = "Save encrypted PDF", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save PDF", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            passwordTouched = true
                            if (passwordValidation.isValid) {
                                pendingConfirmAction = PdfExportAction.SHARE
                            } else {
                                onShowToast(passwordValidation.errorMessage ?: "Set and confirm a valid PDF password.")
                            }
                        },
                        enabled = passwordValidation.isValid,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("pdf_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share encrypted PDF", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share PDF", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Explicit Export Confirmation Dialog (never displays password)
    val confirmAction = pendingConfirmAction
    if (confirmAction != null) {
        AlertDialog(
            onDismissRequest = { pendingConfirmAction = null },
            icon = {
                Icon(
                    Icons.Rounded.EnhancedEncryption,
                    contentDescription = null,
                    tint = mc.income
                )
            },
            title = { Text("Confirm Encrypted PDF Export") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "You are about to ${if (confirmAction == PdfExportAction.SAVE_DEVICE) "save" else "share"} '${reportTitle.trim().ifBlank { reportType.title }}' containing full unmasked family financial records."
                    )
                    Text(
                        buildString {
                            append("• PDF Encryption: Mandatory ${PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL}\n")
                            append("• Personal & Account Identifiers: Full unmasked details\n")
                            append("• Password Protection: Active (required to open PDF)")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    Text(
                        "Always share the PDF password through a separate channel (e.g., voice call or in person) — never in the same message as the PDF.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmAction = null
                        executeConfirmedAction(confirmAction)
                    },
                    modifier = Modifier.testTag("pdf_confirm_export_button")
                ) {
                    Text(if (confirmAction == PdfExportAction.SAVE_DEVICE) "Encrypt & Save" else "Encrypt & Share")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Post-Generation Success Confirmation Dialog (never displays password)
    val generated = successInfo
    if (generated != null) {
        EncryptedPdfSuccessDialog(
            info = generated,
            onShareAgain = generated.shareUri?.let { uri ->
                {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "Family Legacy Vault — ${generated.reportName}")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share Encrypted PDF"))
                }
            },
            onDismiss = {
                successInfo = null
                onDismiss()
            }
        )
    }
}

/**
 * Shared mandatory AES-256 PDF Password Setup UI used across ALL Family Legacy Vault PDF exports
 * (Complete Dossier, Emergency Quick Reference, Financial Summary, Custom Report, and Readiness Report).
 */
@Composable
internal fun MandatoryPdfPasswordCard(
    password: String,
    confirmPassword: String,
    showPassword: Boolean,
    showConfirmPassword: Boolean,
    validation: PdfPasswordValidation,
    showErrors: Boolean,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onToggleShowPassword: () -> Unit,
    onToggleShowConfirmPassword: () -> Unit
) {
    val mc = LocalMoneyColors.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Mandatory Security Message Banner
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "SECURE FAMILY VAULT PDF",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "This report contains confidential family, personal and financial information. It is protected with a password. You will need this password to open the PDF.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Password Input
        OutlinedTextField(
            value = password,
            onValueChange = onPasswordChange,
            label = { Text("Enter PDF Password (Required) *") },
            placeholder = { Text("Minimum ${PdfPasswordEncryptor.MIN_PASSWORD_LENGTH} chars (${PdfPasswordEncryptor.RECOMMENDED_PASSWORD_LENGTH}+ recommended)") },
            singleLine = true,
            isError = showErrors && password.trim().length < PdfPasswordEncryptor.MIN_PASSWORD_LENGTH,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = onToggleShowPassword) {
                    Icon(
                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showPassword) "Hide password" else "Show password"
                    )
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pdf_password_input")
        )

        // Password Strength Guidance Bar
        val strength = validation.strength
        val strengthFraction = when (strength) {
            PdfPasswordStrength.EMPTY -> 0f
            PdfPasswordStrength.WEAK -> 0.25f
            PdfPasswordStrength.FAIR -> 0.50f
            PdfPasswordStrength.GOOD -> 0.75f
            PdfPasswordStrength.STRONG -> 1.0f
        }
        val strengthColor = when (strength) {
            PdfPasswordStrength.EMPTY -> mc.mutedText
            PdfPasswordStrength.WEAK -> mc.danger
            PdfPasswordStrength.FAIR -> mc.warning
            PdfPasswordStrength.GOOD -> Color(0xFF0F766E)
            PdfPasswordStrength.STRONG -> mc.income
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Password Strength: ${strength.label}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = strengthColor
                )
                Text(
                    PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL,
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText
                )
            }
            LinearProgressIndicator(
                progress = { strengthFraction },
                color = strengthColor,
                trackColor = mc.dividerLine.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth().height(6.dp)
            )
            Text(
                strength.guidance,
                style = MaterialTheme.typography.labelSmall,
                color = mc.mutedText
            )
        }

        // Confirm Password Input
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = onConfirmPasswordChange,
            label = { Text("Confirm PDF Password *") },
            placeholder = { Text("Re-enter password to confirm") },
            singleLine = true,
            isError = showErrors && (confirmPassword.isEmpty() || password != confirmPassword),
            visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = onToggleShowConfirmPassword) {
                    Icon(
                        if (showConfirmPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showConfirmPassword) "Hide confirm password" else "Show confirm password"
                    )
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pdf_confirm_password_input")
        )

        // Validation Status Message
        if (showErrors && validation.errorMessage != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = mc.danger,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = validation.errorMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = mc.danger,
                    modifier = Modifier.testTag("pdf_password_error_text")
                )
            }
        } else if (validation.isValid) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = mc.income,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Passwords match · AES-256 PDF encryption ready",
                    style = MaterialTheme.typography.labelMedium,
                    color = mc.income,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Password Recovery Notice
        VaultLegalNoticeCard(
            title = "Password Recovery Notice",
            body = "If you forget the PDF password, it cannot be recovered from the encrypted PDF file. You can always open Family Legacy Vault in this app and generate a new encrypted PDF with a fresh password.",
            icon = Icons.Rounded.Info
        )
    }
}

/**
 * Post-Generation Success Confirmation Dialog.
 * Shows report name, file location, AES-256 encryption confirmation, and Share option.
 * Security invariant: NEVER displays the PDF password.
 */
@Composable
internal fun EncryptedPdfSuccessDialog(
    info: PdfExportSuccessInfo,
    onShareAgain: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = mc.income,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                "PDF Successfully Generated",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = mc.income.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = mc.income,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "Password protection enabled (AES-256)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = mc.income
                        )
                    }
                }
                Text(
                    "Report Name: ${info.reportName}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "File Name: ${info.fileName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
                Text(
                    "File Location: ${info.fileLocation}",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
                Text(
                    "Encryption: ${info.encryptionSpec}",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
                Text(
                    "Remember: You will need your password to open this PDF. For security, the password is not displayed here. Share the password separately from the PDF file.",
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onShareAgain != null) {
                    OutlinedButton(onClick = onShareAgain) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share encrypted PDF", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("pdf_success_done_button")
                ) {
                    Text("Done")
                }
            }
        }
    )
}

@Composable
private fun PdfToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val mc = LocalMoneyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
