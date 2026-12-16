package com.example.vault.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.MoneyUtils
import com.example.ui.components.AdaptiveMoneyText
import com.example.ui.components.FintechCard
import com.example.ui.components.FintechHairlineDivider
import com.example.ui.components.FintechSectionHeader
import com.example.ui.components.FintechSettingsRow
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import com.example.vault.data.*
import com.example.vault.security.VaultSecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface VaultEditorState {
    data class Member(val existing: VaultMember?) : VaultEditorState
    data class Bank(val existing: VaultBankAccount?) : VaultEditorState
    data class Investment(val existing: VaultInvestment?) : VaultEditorState
    data class Insurance(val existing: VaultInsurance?) : VaultEditorState
    data class Asset(val existing: VaultAsset?) : VaultEditorState
    data class Liability(val existing: VaultLiability?) : VaultEditorState
    data class Document(val existing: VaultDocument?) : VaultEditorState
    data class Contact(val existing: VaultContact?) : VaultEditorState
    data class Instruction(val existing: VaultInstruction?, val defaultChecklist: Boolean) : VaultEditorState
    data class TrustedContact(val existing: VaultTrustedContact?) : VaultEditorState
}

@Composable
fun FamilyVaultScreen(
    vaultViewModel: VaultViewModel,
    listState: LazyListState,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val state by vaultViewModel.uiState.collectAsStateWithLifecycle()
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Check inactivity auto-lock whenever screen enters composition
    LaunchedEffect(Unit) {
        vaultViewModel.checkInactivityLock()
    }

    var pendingBackupPayload by remember { mutableStateOf<String?>(null) }
    var pendingRestorePayload by remember { mutableStateOf<String?>(null) }
    var restoreReport by remember { mutableStateOf<VaultRestoreReport?>(null) }
    var recoveryBackupDialogOpen by remember { mutableStateOf(false) }

    val pickRestoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (!text.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        pendingRestorePayload = text
                        if (state.isUnlocked) {
                            recoveryBackupDialogOpen = true
                        } else {
                            recoveryBackupDialogOpen = true
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    vaultViewModel.showToast("Could not read backup file: ${e.message}")
                }
            }
        }
    }

    if (!state.isUnlocked) {
        VaultLockGate(
            isPasscodeConfigured = state.isPasscodeConfigured,
            vaultBiometricEnabled = state.vaultBiometricEnabled,
            lockoutUntilMs = state.vaultLockoutUntilMs,
            lockError = state.vaultPasscodeError,
            hasAppPin = state.isAppPinConfigured,
            onSetupPasscode = vaultViewModel::setupVaultPasscode,
            onUnlockPasscode = vaultViewModel::unlockWithPasscode,
            onUnlockBiometricSuccess = vaultViewModel::unlockWithBiometricSuccess,
            onClearError = vaultViewModel::clearPasscodeError,
            onRecoverWithAppPin = vaultViewModel::recoverVaultWithAppPin,
            onOpenBackupRecovery = {
                pickRestoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onBack = onBack,
            modifier = modifier
        )

        if (recoveryBackupDialogOpen && pendingRestorePayload != null) {
            var passphrase by remember { mutableStateOf("") }
            var newPasscode by remember { mutableStateOf("") }
            var confirmPasscode by remember { mutableStateOf("") }
            var preview by remember { mutableStateOf<VaultBackupPreview?>(null) }
            var recoveryErr by remember { mutableStateOf<String?>(null) }
            AlertDialog(
                onDismissRequest = {
                    recoveryBackupDialogOpen = false
                    pendingRestorePayload = null
                },
                icon = { Icon(Icons.Rounded.Restore, contentDescription = null, tint = mc.warning) },
                title = { Text(if (preview == null) "Verify Backup for Recovery" else "Set New Vault Passcode & Restore") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val p = preview
                        if (p == null) {
                            Text(
                                "Enter your encrypted Family Vault backup passphrase to verify integrity before recovering.",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                            OutlinedTextField(
                                value = passphrase,
                                onValueChange = { passphrase = it; recoveryErr = null },
                                label = { Text("Backup Passphrase") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Text(
                                "Verified (${p.memberCount} members, ${p.bankCount} banks, ${p.documentCount} documents). Set a new Vault Passcode to unlock and restore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                            OutlinedTextField(
                                value = newPasscode,
                                onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) { newPasscode = it; recoveryErr = null } },
                                label = { Text("New Vault Passcode (4–8 digits)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = confirmPasscode,
                                onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) { confirmPasscode = it; recoveryErr = null } },
                                label = { Text("Confirm Passcode") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (recoveryErr != null) {
                            Text(recoveryErr!!, style = MaterialTheme.typography.labelSmall, color = mc.danger)
                        }
                    }
                },
                confirmButton = {
                    if (preview == null) {
                        Button(
                            enabled = passphrase.isNotBlank(),
                            onClick = {
                                val payload = pendingRestorePayload ?: return@Button
                                vaultViewModel.previewEncryptedVaultBackup(
                                    payload = payload,
                                    passphrase = passphrase,
                                    onPreviewReady = { preview = it; recoveryErr = null },
                                    onError = { recoveryErr = it }
                                )
                            }
                        ) { Text("Verify Backup") }
                    } else {
                        Button(onClick = {
                            when {
                                newPasscode.length !in 4..8 -> recoveryErr = "Enter 4 to 8 digits"
                                newPasscode != confirmPasscode -> recoveryErr = "Passcodes do not match"
                                else -> {
                                    val payload = pendingRestorePayload ?: return@Button
                                    vaultViewModel.recoverVaultFromBackup(
                                        payload = payload,
                                        passphrase = passphrase,
                                        newPasscode = newPasscode,
                                        onDone = { rep ->
                                            recoveryBackupDialogOpen = false
                                            pendingRestorePayload = null
                                            restoreReport = rep
                                        },
                                        onError = { recoveryErr = it }
                                    )
                                }
                            }
                        }) { Text("Restore & Unlock") }
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        recoveryBackupDialogOpen = false
                        pendingRestorePayload = null
                    }) { Text("Cancel") }
                }
            )
        }
        return
    }

    // Back gesture returns from any sub-section to Vault Executive Dashboard
    BackHandler(enabled = state.selectedSection != VaultSection.DASHBOARD) {
        vaultViewModel.selectSection(VaultSection.DASHBOARD)
    }

    var activeEditor by remember { mutableStateOf<VaultEditorState?>(null) }
    var manageNomineesTarget by remember { mutableStateOf<NomineeTargetContext?>(null) }
    var editNomineeRequest by remember { mutableStateOf<Pair<NomineeTargetContext, VaultNominee?>?>(null) }
    var showPdfExportSheet by remember { mutableStateOf(false) }
    var showChangePasscodeDialog by remember { mutableStateOf(false) }
    var showBackupExportDialog by remember { mutableStateOf(false) }
    var showBackupRestoreDialog by remember { mutableStateOf(recoveryBackupDialogOpen && pendingRestorePayload != null) }
    var trustedPreviewTarget by remember { mutableStateOf<VaultTrustedContact?>(null) }

    LaunchedEffect(recoveryBackupDialogOpen, pendingRestorePayload, state.isUnlocked) {
        if (state.isUnlocked && recoveryBackupDialogOpen && pendingRestorePayload != null) {
            recoveryBackupDialogOpen = false
            showBackupRestoreDialog = true
        }
    }

    fun nomineeTargetFromItem(item: com.example.vault.domain.NomineeTrackerItem): NomineeTargetContext {
        val srcIns = if (item.recordCategoryKey == VaultNomineeRecordType.INSURANCE) {
            state.insurances.firstOrNull { it.id == item.recordId }
        } else null
        return NomineeTargetContext(
            recordType = item.recordCategoryKey,
            recordId = item.recordId,
            memberId = item.memberId,
            recordTitle = item.recordTitle,
            recordSubtitle = "${item.recordType} · ${item.memberName}",
            sourceInsurance = srcIns
        )
    }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val payload = pendingBackupPayload
        pendingBackupPayload = null
        if (uri != null && payload != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    }
                    withContext(Dispatchers.Main) {
                        vaultViewModel.showToast("Encrypted Family Vault backup saved")
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        vaultViewModel.showToast("Could not write backup: ${e.message}")
                    }
                }
            }
        }
    }

    val defaultMemberId = remember(state.selectedMemberId, state.members) {
        state.selectedMemberId ?: state.members.firstOrNull()?.id ?: 0L
    }

    val vaultBottomClearance = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 132.dp
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = vaultBottomClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ============================================================
        // TOP EXECUTIVE BAR
        // ============================================================
        item(key = "vault_top_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (onBack != null) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier.testTag("vault_back_btn")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back to More",
                                        tint = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }
                            Icon(
                                Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "FAMILY VAULT",
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = OutfitDisplay,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Everything your family needs to know, securely organised for the future.",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = { vaultViewModel.toggleRevealSensitiveIds() },
                            modifier = Modifier.testTag("vault_toggle_mask")
                        ) {
                            Icon(
                                if (state.revealSensitiveIds) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (state.revealSensitiveIds) "Mask account numbers" else "Reveal account numbers",
                                tint = if (state.revealSensitiveIds) mc.warning else mc.mutedText
                            )
                        }
                        IconButton(
                            onClick = {
                                vaultViewModel.touchActivity()
                                showPdfExportSheet = true
                            },
                            modifier = Modifier.testTag("vault_open_pdf_top")
                        ) {
                            Icon(
                                Icons.Rounded.PictureAsPdf,
                                contentDescription = "Generate PDF report",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { vaultViewModel.lockVault("Locked manually by owner") },
                            modifier = Modifier.testTag("vault_lock_now")
                        ) {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = "Lock Family Vault",
                                tint = mc.mutedText
                            )
                        }
                    }
                }

                // Family-wide vs Individual Member Filter
                VaultMemberFilterStrip(
                    members = state.members,
                    selectedMemberId = state.selectedMemberId,
                    onSelectMember = vaultViewModel::selectMemberFilter,
                    onAddMember = { activeEditor = VaultEditorState.Member(null) }
                )

                // Section Switcher Pills
                VaultSectionNavStrip(
                    selected = state.selectedSection,
                    onSelect = vaultViewModel::selectSection
                )

                // Search bar on data sections
                if (
                    state.selectedSection != VaultSection.DASHBOARD &&
                    state.selectedSection != VaultSection.READINESS &&
                    state.selectedSection != VaultSection.NOMINEES &&
                    state.selectedSection != VaultSection.SECURITY
                ) {
                    VaultSearchBar(
                        query = state.searchQuery,
                        onQueryChange = vaultViewModel::setSearchQuery
                    )
                }
                // Non-destructive Keystore Decryption Recovery Banner (if Keystore key changed/unavailable)
                if (state.decryptionHealth.failedFieldCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = mc.danger.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_decryption_recovery_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, tint = mc.danger)
                                Text(
                                    "Keystore Recovery Needed (${state.decryptionHealth.failedFieldCount} field(s))",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = mc.danger
                                )
                            }
                            Text(
                                state.decryptionHealth.lastErrorReason
                                    ?: "Some encrypted Family Vault fields could not be unlocked with this device's Keystore. Original encrypted records have been preserved safely without overwriting.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            OutlinedButton(
                                onClick = { pickRestoreLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.testTag("vault_recovery_restore_button")
                            ) {
                                Icon(Icons.Rounded.Restore, contentDescription = "Restore encrypted vault backup", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Restore Encrypted Vault Backup")
                            }
                        }
                    }
                }
            }
        }

        // ============================================================
        // ACTIVE SECTION BODY
        // ============================================================
        item(key = "vault_section_body_${state.selectedSection.name}") {
            when (state.selectedSection) {
                VaultSection.DASHBOARD -> VaultExecutiveDashboard(
                    state = state,
                    onNavigateSection = vaultViewModel::selectSection,
                    onOpenPdfGenerator = { showPdfExportSheet = true },
                    onQuickAddMember = { activeEditor = VaultEditorState.Member(null) }
                )
                VaultSection.READINESS -> {
                    LaunchedEffect(state.readiness.scopeKey, state.readiness.overallScore) {
                        vaultViewModel.captureReadinessSnapshot(manual = false)
                    }
                    VaultReadinessSection(
                        state = state,
                        onSelectMemberFilter = vaultViewModel::selectMemberFilter,
                        onNavigateSection = vaultViewModel::selectSection,
                        onSetCategoryNotApplicable = vaultViewModel::setCategoryNotApplicable,
                        onToggleChecklistItem = vaultViewModel::toggleReadinessChecklistItem,
                        onSaveSnapshot = { vaultViewModel.captureReadinessSnapshot(manual = true) },
                        onSaveReviewIntervals = vaultViewModel::saveReadinessReviewIntervals,
                        onExportReadinessAudit = vaultViewModel::recordReadinessPdfExportAudit,
                        onShowToast = vaultViewModel::showToast
                    )
                }
                VaultSection.MEMBERS -> VaultMembersSection(
                    state = state,
                    onAddMember = { activeEditor = VaultEditorState.Member(null) },
                    onEditMember = { activeEditor = VaultEditorState.Member(it) },
                    onDeleteMember = vaultViewModel::deleteMember,
                    onFilterByMember = { id ->
                        vaultViewModel.selectMemberFilter(id)
                        vaultViewModel.selectSection(VaultSection.DASHBOARD)
                    }
                )
                VaultSection.BANKS -> VaultBanksSection(
                    state = state,
                    onAddBank = { activeEditor = VaultEditorState.Bank(null) },
                    onEditBank = { activeEditor = VaultEditorState.Bank(it) },
                    onDeleteBank = vaultViewModel::deleteBankAccount,
                    onManageNominees = { b ->
                        manageNomineesTarget = NomineeTargetContext(
                            recordType = VaultNomineeRecordType.BANK,
                            recordId = b.id,
                            memberId = b.memberId,
                            recordTitle = "${b.bankName} · ${b.accountType}",
                            recordSubtitle = b.accountHolder.ifBlank { "Bank Account" }
                        )
                    }
                )
                VaultSection.INVESTMENTS -> VaultInvestmentsSection(
                    state = state,
                    onAddInvestment = { activeEditor = VaultEditorState.Investment(null) },
                    onEditInvestment = { activeEditor = VaultEditorState.Investment(it) },
                    onDeleteInvestment = vaultViewModel::deleteInvestment,
                    onManageNominees = { inv ->
                        manageNomineesTarget = NomineeTargetContext(
                            recordType = VaultNomineeRecordType.INVESTMENT,
                            recordId = inv.id,
                            memberId = inv.memberId,
                            recordTitle = inv.institutionName,
                            recordSubtitle = inv.category
                        )
                    }
                )
                VaultSection.INSURANCE -> VaultInsuranceSection(
                    state = state,
                    onAddInsurance = { activeEditor = VaultEditorState.Insurance(null) },
                    onEditInsurance = { activeEditor = VaultEditorState.Insurance(it) },
                    onDeleteInsurance = vaultViewModel::deleteInsurance,
                    onManageNominees = { ins ->
                        manageNomineesTarget = NomineeTargetContext(
                            recordType = VaultNomineeRecordType.INSURANCE,
                            recordId = ins.id,
                            memberId = ins.memberId,
                            recordTitle = "${ins.insurer} · ${ins.section}",
                            recordSubtitle = ins.planType.ifBlank { ins.section },
                            sourceInsurance = ins
                        )
                    }
                )
                VaultSection.ASSETS -> VaultAssetsSection(
                    state = state,
                    onAddAsset = { activeEditor = VaultEditorState.Asset(null) },
                    onEditAsset = { activeEditor = VaultEditorState.Asset(it) },
                    onDeleteAsset = vaultViewModel::deleteAsset,
                    onManageNominees = { a ->
                        manageNomineesTarget = NomineeTargetContext(
                            recordType = VaultNomineeRecordType.ASSET,
                            recordId = a.id,
                            memberId = a.memberId,
                            recordTitle = a.description,
                            recordSubtitle = a.assetType
                        )
                    }
                )
                VaultSection.LIABILITIES -> VaultLiabilitiesSection(
                    state = state,
                    onAddLiability = { activeEditor = VaultEditorState.Liability(null) },
                    onEditLiability = { activeEditor = VaultEditorState.Liability(it) },
                    onDeleteLiability = vaultViewModel::deleteLiability
                )
                VaultSection.DOCUMENTS -> VaultDocumentsSection(
                    state = state,
                    onAddDocument = { activeEditor = VaultEditorState.Document(null) },
                    onEditDocument = { activeEditor = VaultEditorState.Document(it) },
                    onDeleteDocument = vaultViewModel::deleteDocument,
                    onOpenDocument = { doc ->
                        vaultViewModel.prepareDocumentForViewing(doc) { tempFile, mime ->
                            try {
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    tempFile
                                )
                                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, mime.ifBlank { "application/pdf" })
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(viewIntent, "Open ${doc.title}"))
                            } catch (e: Exception) {
                                vaultViewModel.showToast("No viewer app found for this document")
                            }
                        }
                    }
                )
                VaultSection.NOMINEES -> VaultNomineesSection(
                    state = state,
                    onAddNominee = { item ->
                        editNomineeRequest = nomineeTargetFromItem(item) to null
                    },
                    onManageNominees = { item ->
                        manageNomineesTarget = nomineeTargetFromItem(item)
                    },
                    onEditNominee = { item, nominee ->
                        editNomineeRequest = nomineeTargetFromItem(item) to nominee
                    },
                    onDeleteNominee = vaultViewModel::deleteNominee,
                    onMarkNotApplicable = { item ->
                        val target = nomineeTargetFromItem(item)
                        vaultViewModel.markRecordNomineeNotApplicable(
                            recordType = target.recordType,
                            recordId = target.recordId,
                            memberId = target.memberId,
                            sourceInsurance = target.sourceInsurance
                        )
                    }
                )
                VaultSection.CONTACTS -> VaultContactsSection(
                    state = state,
                    onAddContact = { activeEditor = VaultEditorState.Contact(null) },
                    onEditContact = { activeEditor = VaultEditorState.Contact(it) },
                    onDeleteContact = vaultViewModel::deleteContact
                )
                VaultSection.INSTRUCTIONS -> VaultInstructionsSection(
                    state = state,
                    onAddInstruction = { isChecklist ->
                        activeEditor = VaultEditorState.Instruction(null, isChecklist)
                    },
                    onEditInstruction = {
                        activeEditor = VaultEditorState.Instruction(it, it.isChecklistItem)
                    },
                    onToggleChecklist = vaultViewModel::toggleChecklistItem,
                    onDeleteInstruction = vaultViewModel::deleteInstruction
                )
                VaultSection.SECURITY -> VaultSecurityAccessSection(
                    state = state,
                    onAddTrustedContact = { activeEditor = VaultEditorState.TrustedContact(null) },
                    onEditTrustedContact = { activeEditor = VaultEditorState.TrustedContact(it) },
                    onRevokeTrustedContact = vaultViewModel::revokeTrustedContact,
                    onDeleteTrustedContact = vaultViewModel::deleteTrustedContact,
                    onVerifiedTrustedPreview = { tc ->
                        vaultViewModel.recordTrustedAccessView(tc)
                        trustedPreviewTarget = tc
                    },
                    onToggleBiometric = vaultViewModel::setVaultBiometricEnabled,
                    onChangeAutoLockMinutes = vaultViewModel::setVaultAutoLockMinutes,
                    onChangePasscode = { showChangePasscodeDialog = true },
                    onExportEncryptedBackup = { showBackupExportDialog = true },
                    onRestoreEncryptedBackup = {
                        pickRestoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onWipeTempFiles = vaultViewModel::wipeTempExportsNow
                )
            }
        }
    }

    // ============================================================
    // EDITOR BOTTOM SHEETS
    // ============================================================
    when (val editor = activeEditor) {
        is VaultEditorState.Member -> VaultMemberEditorSheet(
            existing = editor.existing,
            onDismiss = { activeEditor = null },
            onSave = { member, uri ->
                vaultViewModel.saveMember(member, uri)
                activeEditor = null
            }
        )
        is VaultEditorState.Bank -> VaultBankAccountEditorSheet(
            existing = editor.existing,
            members = state.members,
            expenseAccounts = state.expenseAccounts,
            defaultMemberId = defaultMemberId,
            savedNominees = state.savedNomineeProfiles,
            currency = state.currency,
            onDismiss = { activeEditor = null },
            onSave = { acc ->
                vaultViewModel.saveBankAccount(acc)
                activeEditor = null
            }
        )
        is VaultEditorState.Investment -> VaultInvestmentEditorSheet(
            existing = editor.existing,
            members = state.members,
            allCategories = state.allInvestmentCategories,
            defaultMemberId = defaultMemberId,
            savedNominees = state.savedNomineeProfiles,
            onDismiss = { activeEditor = null },
            onSave = { inv, isCustom ->
                vaultViewModel.saveInvestment(inv, isCustom)
                activeEditor = null
            }
        )
        is VaultEditorState.Insurance -> VaultInsuranceEditorSheet(
            existing = editor.existing,
            members = state.members,
            defaultMemberId = defaultMemberId,
            savedNominees = state.savedNomineeProfiles,
            onDismiss = { activeEditor = null },
            onSave = { ins ->
                vaultViewModel.saveInsurance(ins)
                activeEditor = null
            }
        )
        is VaultEditorState.Asset -> VaultAssetEditorSheet(
            existing = editor.existing,
            members = state.members,
            defaultMemberId = defaultMemberId,
            savedNominees = state.savedNomineeProfiles,
            onDismiss = { activeEditor = null },
            onSave = { asset ->
                vaultViewModel.saveAsset(asset)
                activeEditor = null
            }
        )
        is VaultEditorState.Liability -> VaultLiabilityEditorSheet(
            existing = editor.existing,
            members = state.members,
            defaultMemberId = defaultMemberId,
            onDismiss = { activeEditor = null },
            onSave = { liab ->
                vaultViewModel.saveLiability(liab)
                activeEditor = null
            }
        )
        is VaultEditorState.Document -> VaultDocumentEditorSheet(
            existing = editor.existing,
            members = state.members,
            defaultMemberId = defaultMemberId,
            onDismiss = { activeEditor = null },
            onSave = { doc, uri, origName, mime ->
                vaultViewModel.saveDocumentWithUri(doc, uri, origName, mime)
                activeEditor = null
            }
        )
        is VaultEditorState.Contact -> VaultContactEditorSheet(
            existing = editor.existing,
            onDismiss = { activeEditor = null },
            onSave = { c ->
                vaultViewModel.saveContact(c)
                activeEditor = null
            }
        )
        is VaultEditorState.Instruction -> VaultInstructionEditorSheet(
            existing = editor.existing,
            defaultChecklist = editor.defaultChecklist,
            onDismiss = { activeEditor = null },
            onSave = { instr ->
                vaultViewModel.saveInstruction(instr)
                activeEditor = null
            }
        )
        is VaultEditorState.TrustedContact -> VaultTrustedContactEditorSheet(
            existing = editor.existing,
            onDismiss = { activeEditor = null },
            onSave = { tc ->
                vaultViewModel.saveTrustedContact(tc)
                activeEditor = null
            }
        )
        null -> Unit
    }

    // Nominee View/Management Sheet (shows all nominees linked to a record)
    val activeManageTarget = manageNomineesTarget
    if (activeManageTarget != null && editNomineeRequest == null) {
        val recordNominees = state.nominees.filter {
            it.recordType == activeManageTarget.recordType && it.recordId == activeManageTarget.recordId
        }
        val legacyInfo = when (activeManageTarget.recordType) {
            VaultNomineeRecordType.BANK -> state.bankAccounts.firstOrNull { it.id == activeManageTarget.recordId }?.let {
                listOf(it.nomineeName, it.nomineeRelationship, it.nomineeContact, it.nomineeVerifiedDate)
            }
            VaultNomineeRecordType.INVESTMENT -> state.investments.firstOrNull { it.id == activeManageTarget.recordId }?.let {
                listOf(it.nomineeName, it.nomineeRelationship, it.nomineeContact, it.nomineeVerifiedDate)
            }
            VaultNomineeRecordType.INSURANCE -> state.insurances.firstOrNull { it.id == activeManageTarget.recordId }?.let {
                listOf(it.nomineeName, it.nomineeRelationship, "", it.nomineeVerifiedDate)
            }
            VaultNomineeRecordType.ASSET -> state.assets.firstOrNull { it.id == activeManageTarget.recordId }?.let {
                listOf(it.nomineeName, it.nomineeRelationship, "", it.nomineeVerifiedDate)
            }
            else -> null
        } ?: listOf("", "", "", "")

        VaultRecordNomineesSheet(
            target = activeManageTarget,
            nominees = recordNominees,
            legacyNomineeName = legacyInfo[0],
            legacyNomineeRelationship = legacyInfo[1],
            legacyNomineeContact = legacyInfo[2],
            legacyVerifiedDate = legacyInfo[3],
            onDismiss = { manageNomineesTarget = null },
            onAddNominee = { editNomineeRequest = activeManageTarget to null },
            onEditNominee = { existingNominee -> editNomineeRequest = activeManageTarget to existingNominee },
            onDeleteNominee = vaultViewModel::deleteNominee,
            onMarkNotApplicable = {
                vaultViewModel.markRecordNomineeNotApplicable(
                    recordType = activeManageTarget.recordType,
                    recordId = activeManageTarget.recordId,
                    memberId = activeManageTarget.memberId,
                    sourceInsurance = activeManageTarget.sourceInsurance
                )
                if (activeManageTarget.recordId < 0L) {
                    manageNomineesTarget = null
                }
            }
        )
    }

    // Add / Edit Single Nominee Sheet
    val activeEditNominee = editNomineeRequest
    if (activeEditNominee != null) {
        val (target, existingNominee) = activeEditNominee
        val recordNominees = state.nominees.filter {
            it.recordType == target.recordType && it.recordId == target.recordId
        }
        VaultNomineeEditorSheet(
            target = target,
            existing = existingNominee,
            existingForRecord = recordNominees,
            savedNominees = state.savedNomineeProfiles,
            onDismiss = { editNomineeRequest = null },
            onSave = { saved ->
                vaultViewModel.saveNominee(
                    nominee = saved,
                    sourceInsurance = target.sourceInsurance,
                    onSaved = {
                        editNomineeRequest = null
                        if (target.recordId < 0L) {
                            manageNomineesTarget = null
                        }
                    }
                )
            },
            onDelete = existingNominee?.let { ex ->
                {
                    vaultViewModel.deleteNominee(ex)
                    editNomineeRequest = null
                }
            }
        )
    }

    // PDF Export Bottom Sheet
    if (showPdfExportSheet) {
        VaultPdfExportSheet(
            state = state,
            onDismiss = { showPdfExportSheet = false },
            onExportedAudit = vaultViewModel::recordPdfExportAudit,
            onShowToast = vaultViewModel::showToast
        )
    }

    // Change Vault Passcode Dialog (verifies current passcode before updating)
    if (showChangePasscodeDialog) {
        var currentPasscode by remember { mutableStateOf("") }
        var newPasscode by remember { mutableStateOf("") }
        var confirmPasscode by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showChangePasscodeDialog = false },
            title = { Text("Change Vault Passcode") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Verify your current Vault Passcode, then set a new 4 to 8 digit passcode for Family Legacy Vault.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    OutlinedTextField(
                        value = currentPasscode,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) { currentPasscode = it; err = null } },
                        label = { Text("Current Vault Passcode") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("vault_change_current_pin_input")
                    )
                    OutlinedTextField(
                        value = newPasscode,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) { newPasscode = it; err = null } },
                        label = { Text("New Passcode (4–8 digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("vault_change_new_pin_input")
                    )
                    OutlinedTextField(
                        value = confirmPasscode,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) { confirmPasscode = it; err = null } },
                        label = { Text("Confirm Passcode") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("vault_change_confirm_pin_input")
                    )
                    if (err != null) {
                        Text(err!!, style = MaterialTheme.typography.labelSmall, color = mc.danger)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    when {
                        currentPasscode.length !in 4..8 -> err = "Enter your current passcode"
                        newPasscode.length !in 4..8 -> err = "Enter 4 to 8 digits"
                        newPasscode != confirmPasscode -> err = "Passcodes do not match"
                        else -> {
                            vaultViewModel.changeVaultPasscode(currentPasscode, newPasscode) { ok, msg ->
                                if (ok) {
                                    showChangePasscodeDialog = false
                                } else {
                                    err = msg ?: "Current Vault Passcode is incorrect"
                                }
                            }
                        }
                    }
                }) { Text("Update") }
            },
            dismissButton = {
                TextButton(onClick = { showChangePasscodeDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Encrypted Vault Migration Bundle Export Dialog (v2 — includes all records & attachments)
    if (showBackupExportDialog) {
        var passphrase by remember { mutableStateOf("") }
        var confirmPhrase by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showBackupExportDialog = false },
            icon = { Icon(Icons.Rounded.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Encrypted Vault Migration Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Creates an integrity-verified AES-256-GCM migration bundle containing all Family Vault records, nominees, relationships, and encrypted document attachments. Safe for transferring to a new device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it; err = null },
                        label = { Text("Backup Passphrase (min ${VaultSecurityManager.MIN_BACKUP_PASSPHRASE_LENGTH} chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("vault_backup_passphrase_input")
                    )
                    OutlinedTextField(
                        value = confirmPhrase,
                        onValueChange = { confirmPhrase = it; err = null },
                        label = { Text("Confirm Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("vault_backup_confirm_input")
                    )
                    if (err != null) {
                        Text(err!!, style = MaterialTheme.typography.labelSmall, color = mc.danger)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            passphrase.length < VaultSecurityManager.MIN_BACKUP_PASSPHRASE_LENGTH ->
                                err = "Use at least ${VaultSecurityManager.MIN_BACKUP_PASSPHRASE_LENGTH} characters"
                            passphrase != confirmPhrase -> err = "Passphrases do not match"
                            else -> {
                                vaultViewModel.exportEncryptedVaultBackup(passphrase) { payload ->
                                    pendingBackupPayload = payload
                                    showBackupExportDialog = false
                                    saveBackupLauncher.launch("FamilyLegacyVault-${MoneyUtils.todayYmd()}.vaultbak.json")
                                }
                            }
                        }
                    },
                    modifier = Modifier.testTag("vault_backup_encrypt_save_button")
                ) { Text("Encrypt & Verify") }
            },
            dismissButton = {
                TextButton(onClick = { showBackupExportDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Encrypted Vault Migration Bundle Restore Dialog (2-step: Verify & Preview -> Confirm & Restore)
    if (showBackupRestoreDialog && pendingRestorePayload != null) {
        var passphrase by remember { mutableStateOf("") }
        var preview by remember { mutableStateOf<VaultBackupPreview?>(null) }
        var previewError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = {
                showBackupRestoreDialog = false
                pendingRestorePayload = null
            },
            icon = { Icon(Icons.Rounded.Restore, contentDescription = null, tint = mc.warning) },
            title = { Text(if (preview == null) "Verify Encrypted Backup" else "Confirm Vault Restore") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val p = preview
                    if (p == null) {
                        Text(
                            "Enter the passphrase used when creating this Family Vault backup to verify its integrity and preview its contents before restoring.",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it; previewError = null },
                            label = { Text("Backup Passphrase") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("vault_restore_passphrase_input")
                        )
                        if (previewError != null) {
                            Text(previewError!!, style = MaterialTheme.typography.labelSmall, color = mc.danger)
                        }
                    } else {
                        Text(
                            "Integrity verified (${p.schema}, DB v${p.dbVersion}). All records and attachments will be re-encrypted with this device's Keystore. Expense Manager transactions remain untouched.",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                        Text(
                            buildString {
                                append("• Family Members: ${p.memberCount}\n")
                                append("• Banks: ${p.bankCount}  ·  Investments: ${p.investmentCount}\n")
                                append("• Insurance: ${p.insuranceCount}  ·  Assets: ${p.assetCount}  ·  Liabilities: ${p.liabilityCount}\n")
                                append("• Nominees: ${p.nomineeCount}  ·  Contacts: ${p.contactCount}\n")
                                append("• Documents: ${p.documentCount}  ·  Bundled Attachments: ${p.attachmentCount}")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        if (p.compatibilityWarning != null) {
                            Text(p.compatibilityWarning, style = MaterialTheme.typography.labelSmall, color = mc.warning)
                        }
                        if (p.missingAttachmentsInBundle.isNotEmpty()) {
                            Text(
                                "Note: ${p.missingAttachmentsInBundle.size} document attachment(s) are not included in this backup file.",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.warning
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (preview == null) {
                    Button(
                        enabled = passphrase.isNotBlank(),
                        onClick = {
                            val payload = pendingRestorePayload ?: return@Button
                            vaultViewModel.previewEncryptedVaultBackup(
                                payload = payload,
                                passphrase = passphrase,
                                onPreviewReady = { preview = it; previewError = null },
                                onError = { previewError = it }
                            )
                        },
                        modifier = Modifier.testTag("vault_restore_verify_button")
                    ) { Text("Verify & Preview") }
                } else {
                    Button(
                        onClick = {
                            val payload = pendingRestorePayload ?: return@Button
                            vaultViewModel.restoreEncryptedVaultBackup(payload, passphrase) { report ->
                                showBackupRestoreDialog = false
                                pendingRestorePayload = null
                                restoreReport = report
                            }
                        },
                        modifier = Modifier.testTag("vault_restore_confirm_button")
                    ) { Text("Confirm & Restore") }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showBackupRestoreDialog = false
                    pendingRestorePayload = null
                }) { Text("Cancel") }
            }
        )
    }

    // Post-Restore Success & Integrity Report Dialog
    val completedReport = restoreReport
    if (completedReport != null) {
        AlertDialog(
            onDismissRequest = { restoreReport = null },
            icon = { Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = mc.income) },
            title = { Text("Vault Restore Complete") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(completedReport.summaryText, style = MaterialTheme.typography.bodySmall)
                    Text(
                        buildString {
                            append("• Members: ${completedReport.memberCount}  ·  Banks: ${completedReport.bankCount}\n")
                            append("• Investments: ${completedReport.investmentCount}  ·  Insurance: ${completedReport.insuranceCount}\n")
                            append("• Assets: ${completedReport.assetCount}  ·  Liabilities: ${completedReport.liabilityCount}\n")
                            append("• Documents: ${completedReport.documentCount}  ·  Nominees: ${completedReport.nomineeCount}\n")
                            append("• Attachments restored: ${completedReport.attachmentsRestored}/${completedReport.attachmentsExpected}\n")
                            append("• Re-encrypted with current device Keystore: Yes")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    if (completedReport.missingAttachments.isNotEmpty()) {
                        Text(
                            "Missing attachments: ${completedReport.missingAttachments.joinToString()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.warning
                        )
                    }
                    if (completedReport.corruptedAttachments.isNotEmpty()) {
                        Text(
                            "Corrupted attachments skipped: ${completedReport.corruptedAttachments.joinToString()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.danger
                        )
                    }
                    if (completedReport.orphanedReferences.isNotEmpty()) {
                        Text(
                            "Relationship notices (${completedReport.orphanedReferences.size}): ${completedReport.orphanedReferences.take(3).joinToString("; ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.warning
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { restoreReport = null },
                    modifier = Modifier.testTag("vault_restore_report_done_button")
                ) { Text("Done") }
            }
        )
    }

    // Trusted Contact Verified Scope Preview Modal
    val previewTarget = trustedPreviewTarget
    if (previewTarget != null) {
        AlertDialog(
            onDismissRequest = { trustedPreviewTarget = null },
            icon = { Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Verified View — ${previewTarget.name}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Permitted scopes for ${previewTarget.name} (${previewTarget.relationship}). Logged to security audit trail.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    Text(
                        "Verification Rule: ${previewTarget.verificationRequirement}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
                    if (previewTarget.permittedScopes.contains("OVERVIEW")) {
                        Text(
                            "Recorded Assets: ${MoneyUtils.formatCompactMoney(state.summary.totalFinancialAssets, state.currency)} · Liabilities: ${MoneyUtils.formatCompactMoney(state.summary.totalLiabilities, state.currency)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (previewTarget.permittedScopes.contains("BANKS")) {
                        Text("Banks & Deposits: ${state.summary.bankAccountCount} accounts", style = MaterialTheme.typography.bodySmall)
                    }
                    if (previewTarget.permittedScopes.contains("INVESTMENTS")) {
                        Text("Investments & Retirement: ${state.summary.investmentCount} holdings (${MoneyUtils.formatCompactMoney(state.summary.totalInvestments, state.currency)})", style = MaterialTheme.typography.bodySmall)
                    }
                    if (previewTarget.permittedScopes.contains("INSURANCE")) {
                        Text("Insurance Policies: ${state.summary.insurancePolicyCount} policies (${MoneyUtils.formatCompactMoney(state.summary.totalInsuranceCoverage, state.currency)} cover)", style = MaterialTheme.typography.bodySmall)
                    }
                    if (previewTarget.permittedScopes.contains("ASSETS")) {
                        Text("Property & Physical Assets: ${state.summary.physicalAssetCount} items", style = MaterialTheme.typography.bodySmall)
                    }
                    if (previewTarget.permittedScopes.contains("LIABILITIES")) {
                        Text("Loans & Liabilities: ${state.summary.liabilityCount} items", style = MaterialTheme.typography.bodySmall)
                    }
                    if (previewTarget.permittedScopes.contains("DOCUMENTS")) {
                        Text("Stored Documents: ${state.summary.documentCount} files/references", style = MaterialTheme.typography.bodySmall)
                    }
                    if (previewTarget.permittedScopes.contains("CONTACTS")) {
                        Text("Emergency Contacts: ${state.summary.contactCount} contacts", style = MaterialTheme.typography.bodySmall)
                    }
                    if (previewTarget.permittedScopes.contains("INSTRUCTIONS")) {
                        Text("Emergency Notes & Checklist: ${state.instructions.size} items", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    trustedPreviewTarget = null
                    showPdfExportSheet = true
                }) { Text("Generate Scoped PDF") }
            },
            dismissButton = {
                TextButton(onClick = { trustedPreviewTarget = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun VaultExecutiveDashboard(
    state: VaultUiState,
    onNavigateSection: (VaultSection) -> Unit,
    onOpenPdfGenerator: () -> Unit,
    onQuickAddMember: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val s = state.summary
    val masked = state.hideBalances
    fun amt(v: Double): String = if (masked) "${state.currency}•••••" else MoneyUtils.formatCompactMoney(v, state.currency)
    val scopedInsurances = remember(state.insurances, state.selectedMemberId) {
        val mId = state.selectedMemberId
        if (mId == null) state.insurances else state.insurances.filter { it.memberId == mId }
    }
    val lifeCover = remember(scopedInsurances) {
        scopedInsurances.filter {
            val sec = it.section.lowercase()
            sec.contains("life") || sec.contains("term")
        }.sumOf { it.sumAssured }
    }
    val healthCover = remember(scopedInsurances) {
        scopedInsurances.filter {
            val sec = it.section.lowercase()
            sec.contains("health") || sec.contains("medic") || sec.contains("critical")
        }.sumOf { it.sumAssured }
    }
    val isFamilyWide = state.selectedMemberId == null
    val displayAssets = if (isFamilyWide) state.unifiedNetWorth.totalAssets else s.totalFinancialAssets
    val displayLiabilities = if (isFamilyWide) state.unifiedNetWorth.totalLiabilities else s.totalLiabilities
    val hasAssetRecords = s.bankAccountCount > 0 || s.investmentCount > 0 || state.assets.isNotEmpty() || displayAssets > 0.0
    val netEstate = if (isFamilyWide) state.unifiedNetWorth.netWorth else MoneyUtils.subMoney(s.totalFinancialAssets, s.totalLiabilities)
    val verifiedFraction = if (s.totalFinancialAssets > 0.0) {
        (s.verifiedAssetsTotal / s.totalFinancialAssets).toFloat().coerceIn(0f, 1f)
    } else 0f

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // ============================================================
        // 1. HERO ESTATE & ASSETS SUMMARY CARD
        // ============================================================
        Surface(
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
            color = mc.cardBackground,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                mc.cardBackground
                            )
                        )
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val scopeLabel = state.selectedMemberId?.let { id ->
                            state.members.firstOrNull { it.id == id }?.let { "${it.fullName} (${it.relationship})" }
                        } ?: "Family-Wide Portfolio"
                        Text(
                            text = scopeLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        if (hasAssetRecords) {
                            AdaptiveMoneyText(
                                amount = displayAssets,
                                currency = state.currency,
                                hideBalances = masked,
                                style = MoneyTextStyles.kpiAmount.copy(
                                    fontFamily = OutfitDisplay,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                forceCompact = true,
                                labelForDialog = "Total Recorded Assets"
                            )
                        } else {
                            Text(
                                text = "Not recorded",
                                style = MoneyTextStyles.kpiAmount.copy(
                                    fontFamily = OutfitDisplay,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = mc.mutedText,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = if (hasAssetRecords) "Total Recorded Financial & Physical Assets" else "Add bank accounts, investments, or assets to track estate",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (!hasAssetRecords && displayLiabilities == 0.0) mc.surfacePill
                        else if (netEstate >= 0.0) mc.income.copy(alpha = 0.14f) else mc.danger.copy(alpha = 0.14f)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text("NET WORTH", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = mc.mutedText)
                            if (!hasAssetRecords && displayLiabilities == 0.0) {
                                Text(
                                    text = "Not recorded",
                                    style = MoneyTextStyles.kpiAmount.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                    color = mc.mutedText
                                )
                            } else {
                                AdaptiveMoneyText(
                                    amount = netEstate,
                                    currency = state.currency,
                                    hideBalances = masked,
                                    style = MoneyTextStyles.kpiAmount.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                    color = if (netEstate >= 0.0) mc.income else mc.danger,
                                    forceCompact = true,
                                    labelForDialog = "Family Net Worth"
                                )
                            }
                        }
                    }
                }

                // Verified vs Manual Estimate Split Bar
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { verifiedFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(CircleShape),
                        color = mc.income,
                        trackColor = mc.warning.copy(alpha = 0.35f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(mc.income))
                            Text(
                                "Verified: ${amt(s.verifiedAssetsTotal)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.income,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(mc.warning))
                            Text(
                                "Manual Est.: ${amt(s.estimatedAssetsTotal)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.warning,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.55f))

                // 2x2 Financial Pillars (flat hairline-divided grid — no cards nested inside cards)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeroMetricPill(
                        label = "Life Cover",
                        value = if (lifeCover > 0.0) amt(lifeCover) else "Not recorded",
                        accent = if (lifeCover > 0.0) mc.income else mc.mutedText,
                        onClick = { onNavigateSection(VaultSection.INSURANCE) },
                        modifier = Modifier.weight(1f)
                    )
                    VerticalDivider(
                        modifier = Modifier.fillMaxHeight().padding(vertical = 4.dp),
                        thickness = 0.75.dp,
                        color = mc.dividerLine.copy(alpha = 0.55f)
                    )
                    HeroMetricPill(
                        label = "Health Cover",
                        value = if (healthCover > 0.0) amt(healthCover) else "Not recorded",
                        accent = if (healthCover > 0.0) MaterialTheme.colorScheme.primary else mc.mutedText,
                        onClick = { onNavigateSection(VaultSection.INSURANCE) },
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.55f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeroMetricPill(
                        label = "Investments",
                        value = if (s.investmentCount > 0 || s.totalInvestments > 0.0) amt(s.totalInvestments) else "Not recorded",
                        accent = if (s.investmentCount > 0 || s.totalInvestments > 0.0) MaterialTheme.colorScheme.primary else mc.mutedText,
                        onClick = { onNavigateSection(VaultSection.INVESTMENTS) },
                        modifier = Modifier.weight(1f)
                    )
                    VerticalDivider(
                        modifier = Modifier.fillMaxHeight().padding(vertical = 4.dp),
                        thickness = 0.75.dp,
                        color = mc.dividerLine.copy(alpha = 0.55f)
                    )
                    HeroMetricPill(
                        label = "Liabilities",
                        value = if (s.liabilityCount > 0 || s.totalLiabilities > 0.0) amt(s.totalLiabilities) else "None",
                        accent = if (s.totalLiabilities > 0.0) mc.danger else mc.income,
                        onClick = { onNavigateSection(VaultSection.LIABILITIES) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // ============================================================
        // 1B. FAMILY FINANCIAL READINESS SCORE SUMMARY CARD
        // ============================================================
        val readiness = state.readiness
        val readinessAccent = readinessColor(readiness.classification)
        FintechCard(
            contentPadding = 16.dp,
            cornerRadius = 20.dp,
            borderColor = readinessAccent.copy(alpha = 0.35f),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigateSection(VaultSection.READINESS) }
                .testTag("vault_dashboard_readiness_card")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = readinessAccent.copy(alpha = 0.16f),
                    border = BorderStroke(2.dp, readinessAccent),
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "${readiness.overallScore}",
                            style = MoneyTextStyles.kpiAmount.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                            color = readinessAccent
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Family Financial Readiness",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${readiness.classification.label} · ${readiness.completedChecks} done, ${readiness.criticalIssuesCount} critical gap(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = readinessAccent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Measures record completeness & preparedness only — tap for scorecard",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Open Readiness Score", tint = readinessAccent)
            }
        }

        // ============================================================
        // 2. FLAGSHIP PDF REPORT CTA
        // ============================================================
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenPdfGenerator)
                .testTag("vault_dashboard_generate_pdf")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)
                ) {
                    Icon(
                        Icons.Rounded.PictureAsPdf,
                        contentDescription = "Generate family financial PDF report",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(9.dp).size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Generate Family Financial PDF Report",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Text(
                        "4 report templates · Full unmasked identifiers · Mandatory AES-256 password",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                    )
                }
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary
                )
            }
        }

        // ============================================================
        // 3. GOVERNANCE & ACTION ALERTS (Nominees, Renewals, Verification)
        // ============================================================
        if (s.missingNomineeCount > 0 || s.recordsNeedingVerificationCount > 0 || s.upcomingRenewals.isNotEmpty() || s.memberCount == 0) {
            FintechCard(contentPadding = 14.dp, cornerRadius = 20.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FintechSectionHeader(
                        title = "Readiness & Alerts",
                        subtitle = "Keep family records verified and nominees up to date"
                    )
                    if (s.memberCount == 0) {
                        DashboardAlertRow(
                            icon = Icons.Rounded.PersonAdd,
                            accent = MaterialTheme.colorScheme.primary,
                            title = "Create your first Family Member profile",
                            subtitle = "Link accounts, policies & investments to each family member",
                            onClick = onQuickAddMember
                        )
                    }
                    if (s.missingNomineeCount > 0 || s.outdatedNomineeCount > 0) {
                        DashboardAlertRow(
                            icon = Icons.Rounded.PeopleOutline,
                            accent = mc.danger,
                            title = "${s.missingNomineeCount} missing nominee(s)" +
                                if (s.outdatedNomineeCount > 0) " · ${s.outdatedNomineeCount} outdated" else "",
                            subtitle = "Review Nominee Tracker to avoid claim delays",
                            onClick = { onNavigateSection(VaultSection.NOMINEES) }
                        )
                    }
                    if (s.recordsNeedingVerificationCount > 0) {
                        DashboardAlertRow(
                            icon = Icons.Rounded.FactCheck,
                            accent = mc.warning,
                            title = "${s.recordsNeedingVerificationCount} record(s) need verification",
                            subtitle = "Confirm balances or policy details against official statements",
                            onClick = { onNavigateSection(VaultSection.BANKS) }
                        )
                    }
                    s.upcomingRenewals.take(3).forEach { alert ->
                        DashboardAlertRow(
                            icon = Icons.Rounded.EventAvailable,
                            accent = if (alert.isUrgent) mc.danger else mc.warning,
                            title = alert.title,
                            subtitle = "${alert.subtitle} · ${MoneyUtils.formatDisplayDate(alert.dateYmd)}",
                            onClick = {
                                val target = when (alert.category) {
                                    "RENEWAL" -> VaultSection.INSURANCE
                                    "MATURITY" -> VaultSection.BANKS
                                    "EXPIRY" -> VaultSection.DOCUMENTS
                                    else -> VaultSection.DASHBOARD
                                }
                                onNavigateSection(target)
                            }
                        )
                    }
                }
            }
        }

        // ============================================================
        // 4. KEY RECORD DIRECTORY (FULL-WIDTH ROWS — ZERO TRUNCATION)
        // ============================================================
        FintechSectionHeader(
            title = "Family Records Directory",
            subtitle = "Tap any category to view or update encrypted records"
        )
        val tiles = listOf(
            VaultModuleTile("Family Profiles", "${s.memberCount} members", Icons.Rounded.Groups, MaterialTheme.colorScheme.primary, VaultSection.MEMBERS),
            VaultModuleTile("Banks & Deposits", "${s.bankAccountCount} accounts", Icons.Rounded.AccountBalance, mc.income, VaultSection.BANKS),
            VaultModuleTile("Investments & Retirement", "${s.investmentCount} (${s.retirementAccountCount} ret.)", Icons.Rounded.ShowChart, MaterialTheme.colorScheme.primary, VaultSection.INVESTMENTS),
            VaultModuleTile("Insurance Policies", "${s.insurancePolicyCount} policies", Icons.Rounded.HealthAndSafety, mc.income, VaultSection.INSURANCE),
            VaultModuleTile("Property & Physical Assets", "${s.physicalAssetCount} assets", Icons.Rounded.HomeWork, mc.warning, VaultSection.ASSETS),
            VaultModuleTile("Liabilities & Loans", "${s.liabilityCount} active", Icons.Rounded.CreditScore, mc.danger, VaultSection.LIABILITIES),
            VaultModuleTile("Document Vault", "${s.documentCount} files", Icons.Rounded.FolderSpecial, MaterialTheme.colorScheme.primary, VaultSection.DOCUMENTS),
            VaultModuleTile("Nominee Audit", "${s.missingNomineeCount} missing", Icons.Rounded.FactCheck, if (s.missingNomineeCount > 0) mc.danger else mc.income, VaultSection.NOMINEES),
            VaultModuleTile("Emergency Contacts", "${s.contactCount} contacts", Icons.Rounded.ContactPhone, mc.income, VaultSection.CONTACTS),
            VaultModuleTile("Emergency Instructions", "${state.instructions.size} items", Icons.Rounded.Checklist, mc.warning, VaultSection.INSTRUCTIONS),
            VaultModuleTile("Access & Security Audit", "${state.trustedContacts.count { !it.isRevoked }} trusted", Icons.Rounded.Shield, MaterialTheme.colorScheme.primary, VaultSection.SECURITY)
        )
        FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp) {
            tiles.forEachIndexed { idx, tile ->
                if (idx > 0) FintechHairlineDivider(horizontalInset = 16.dp)
                FintechSettingsRow(
                    icon = tile.icon,
                    iconTint = tile.accent,
                    title = tile.title,
                    subtitle = tile.subtitle,
                    titleMaxLines = 2,
                    subtitleMaxLines = 1,
                    showChevron = true,
                    onClick = { onNavigateSection(tile.section) },
                    modifier = Modifier.testTag("vault_tile_${tile.section.name.lowercase()}")
                )
            }
        }

        // Security & Privacy Pledge Card
        VaultLegalNoticeCard(
            title = "Local-First Encrypted Family Vault",
            body = "All Family Legacy Vault records and documents remain strictly on this device, protected by Android Keystore AES-256-GCM encryption and your separate Vault Passcode. Never store ATM PINs, UPI PINs, OTPs, CVVs, or banking passwords.",
            icon = Icons.Rounded.EnhancedEncryption
        )
    }
}

private data class VaultModuleTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val section: VaultSection
)

@Composable
private fun HeroMetricPill(
    label: String,
    value: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = mc.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            value,
            style = MoneyTextStyles.kpiAmount.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DashboardAlertRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val mc = LocalMoneyColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(
            thickness = 0.75.dp,
            color = mc.dividerLine.copy(alpha = 0.55f)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = 52.dp)
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = "Open $title", tint = mc.mutedText, modifier = Modifier.size(18.dp))
        }
    }
}
