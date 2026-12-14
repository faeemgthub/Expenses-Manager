package com.example.vault.ui

import android.content.Intent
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
import com.example.vault.pdf.VaultPdfCategory
import com.example.vault.pdf.VaultPdfConfig
import com.example.vault.pdf.VaultReportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PdfExportAction { SAVE_DEVICE, SHARE }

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

    var reportType by remember { mutableStateOf(VaultReportType.COMPLETE_FAMILY) }
    var selectedMemberIds by remember {
        mutableStateOf(
            if (state.selectedMemberId != null) setOf(state.selectedMemberId) else emptySet()
        )
    }
    var includedCategories by remember { mutableStateOf(VaultPdfCategory.entries.toSet()) }
    var maskAccountNumbers by remember { mutableStateOf(true) }
    var includePersonalIdentifiers by remember { mutableStateOf(false) }
    var includeDocumentReferences by remember { mutableStateOf(true) }
    var includeLastVerifiedDates by remember { mutableStateOf(true) }
    var includeConfidentialityNotice by remember { mutableStateOf(true) }
    var reportDateYmd by remember { mutableStateOf(MoneyUtils.todayYmd()) }
    var pdfPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }
    var pendingConfirmAction by remember { mutableStateOf<PdfExportAction?>(null) }

    fun currentConfig(): VaultPdfConfig = VaultPdfConfig(
        reportType = reportType,
        selectedMemberIds = selectedMemberIds,
        includedCategories = includedCategories,
        maskAccountNumbers = maskAccountNumbers,
        includePersonalIdentifiers = includePersonalIdentifiers,
        includeDocumentReferences = includeDocumentReferences,
        includeLastVerifiedDates = includeLastVerifiedDates,
        includeConfidentialityNotice = includeConfidentialityNotice,
        reportDateYmd = reportDateYmd.ifBlank { MoneyUtils.todayYmd() },
        pdfPassword = pdfPassword.trim()
    )

    val savePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val cfg = currentConfig()
        isGenerating = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        FamilyVaultPdfGenerator.writeToStream(context, state, cfg, out)
                    } ?: throw IllegalStateException("Could not open destination file")
                }
                onExportedAudit(
                    cfg.reportType.title,
                    cfg.pdfPassword.isNotBlank(),
                    cfg.maskAccountNumbers
                )
                onShowToast(
                    if (cfg.pdfPassword.isNotBlank()) "Password-protected PDF saved"
                    else "Family Financial PDF saved"
                )
                onDismiss()
            } catch (e: Exception) {
                onShowToast("PDF save failed: ${e.message}")
            } finally {
                isGenerating = false
            }
        }
    }

    fun executeConfirmedAction(action: PdfExportAction) {
        val cfg = currentConfig()
        val slug = cfg.reportType.name.lowercase().replace('_', '-')
        when (action) {
            PdfExportAction.SAVE_DEVICE -> {
                savePdfLauncher.launch("Family-Legacy-Vault-$slug-${cfg.reportDateYmd}.pdf")
            }
            PdfExportAction.SHARE -> {
                isGenerating = true
                scope.launch {
                    try {
                        val file = withContext(Dispatchers.IO) {
                            FamilyVaultPdfGenerator.generateToTempFile(context, state, cfg)
                        }
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )
                        onExportedAudit(
                            cfg.reportType.title,
                            cfg.pdfPassword.isNotBlank(),
                            cfg.maskAccountNumbers
                        )
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, "Family Legacy Vault — ${cfg.reportType.title}")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share ${cfg.reportType.title}"))
                        onDismiss()
                    } catch (e: Exception) {
                        onShowToast("PDF share failed: ${e.message}")
                    } finally {
                        isGenerating = false
                    }
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isGenerating) onDismiss() },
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
                        text = "Family Legacy PDF Report",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Institutional A4 dossier with cover page & table of contents",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
            }

            // Report Type Selector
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
                            .clickable { reportType = type }
                            .testTag("pdf_type_${type.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(selected = selected, onClick = { reportType = type })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(type.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(type.subtitle, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            }
                        }
                    }
                }
            }

            // Family Member Filter
            if (state.members.isNotEmpty()) {
                Text(
                    "2. Family Members Included",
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
                                        selectedMemberIds = if (reportType == VaultReportType.INDIVIDUAL_MEMBER) {
                                            setOf(member.id)
                                        } else if (isSelected) {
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

            // Category Inclusion (for Complete Family / Individual)
            if (reportType == VaultReportType.COMPLETE_FAMILY || reportType == VaultReportType.INDIVIDUAL_MEMBER) {
                Text(
                    "3. Sections Included",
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

            // Privacy & Formatting Toggles
            Text(
                "4. Privacy & Report Formatting",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            FintechCard(contentPadding = 12.dp, cornerRadius = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PdfToggleRow(
                        title = "Mask Account & Policy Numbers",
                        subtitle = "Shows last 4 digits (e.g., XXXX 4821) — recommended",
                        checked = maskAccountNumbers,
                        onCheckedChange = { maskAccountNumbers = it }
                    )
                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f))
                    PdfToggleRow(
                        title = "Include Personal ID References",
                        subtitle = "Includes masked/stored PAN, Passport, Aadhaar references",
                        checked = includePersonalIdentifiers,
                        onCheckedChange = { includePersonalIdentifiers = it }
                    )
                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f))
                    PdfToggleRow(
                        title = "Include Document Directory",
                        subtitle = "Lists physical file locations & encrypted vault references",
                        checked = includeDocumentReferences,
                        onCheckedChange = { includeDocumentReferences = it }
                    )
                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f))
                    PdfToggleRow(
                        title = "Show Last Verified Dates",
                        subtitle = "Distinguishes Verified vs. Manual Estimate per record",
                        checked = includeLastVerifiedDates,
                        onCheckedChange = { includeLastVerifiedDates = it }
                    )
                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f))
                    PdfToggleRow(
                        title = "Confidentiality & Legal Notices",
                        subtitle = "Adds family confidentiality header & nomination/Will disclaimer",
                        checked = includeConfidentialityNotice,
                        onCheckedChange = { includeConfidentialityNotice = it }
                    )
                }
            }

            DatePickerField(
                label = "Report Date",
                dateYmd = reportDateYmd,
                onDateSelected = { reportDateYmd = it },
                placeholder = "Select report date (DD-MM-YYYY)"
            )

            // Optional PDF Password Protection
            OutlinedTextField(
                value = pdfPassword,
                onValueChange = { pdfPassword = it },
                label = { Text("Optional PDF Password (Recommended for Sharing)") },
                placeholder = { Text("Leave blank for standard PDF") },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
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
            if (pdfPassword.isNotBlank()) {
                VaultLegalNoticeCard(
                    title = "128-bit PDF Password Protection Active",
                    body = "Anyone opening this PDF will be prompted for this password. Always share the password through a separate channel (e.g., phone call or sealed envelope), never in the same message as the PDF.",
                    icon = Icons.Rounded.EnhancedEncryption
                )
            }

            if (isGenerating) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Generating institutional PDF dossier…", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { pendingConfirmAction = PdfExportAction.SAVE_DEVICE },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("pdf_save_device_button")
                    ) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save PDF", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { pendingConfirmAction = PdfExportAction.SHARE },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("pdf_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share PDF", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Mandatory Explicit Export Confirmation Dialog
    val confirmAction = pendingConfirmAction
    if (confirmAction != null) {
        val hasPwd = pdfPassword.trim().isNotBlank()
        AlertDialog(
            onDismissRequest = { pendingConfirmAction = null },
            icon = {
                Icon(
                    if (hasPwd) Icons.Rounded.VerifiedUser else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = if (hasPwd) mc.income else mc.warning
                )
            },
            title = { Text("Confirm Confidential Export") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "You are about to ${if (confirmAction == PdfExportAction.SAVE_DEVICE) "save" else "share"} '${reportType.title}' containing private family financial records."
                    )
                    Text(
                        buildString {
                            append("• Account numbers: ${if (maskAccountNumbers) "Masked (last 4 digits)" else "FULL NUMBERS REVEALED"}\n")
                            append("• Personal IDs: ${if (includePersonalIdentifiers) "Included" else "Hidden"}\n")
                            append("• PDF Password: ${if (hasPwd) "Enabled (128-bit encrypted)" else "None (unencrypted PDF)"}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    Text(
                        "All exported files leave the app's encrypted vault storage. Only share with authorised family members.",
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
                    Text(if (confirmAction == PdfExportAction.SAVE_DEVICE) "Confirm & Save" else "Confirm & Share")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }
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
