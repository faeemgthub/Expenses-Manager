package com.example.vault.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.MoneyUtils
import com.example.ui.components.DatePickerField
import com.example.ui.components.FintechCard
import com.example.ui.theme.LocalMoneyColors
import com.example.vault.data.*

/** Context describing which Vault record a nominee belongs to. */
data class NomineeTargetContext(
    val recordType: String, // VaultNomineeRecordType.*
    val recordId: Long,
    val memberId: Long,
    val recordTitle: String,
    val recordSubtitle: String,
    val sourceInsurance: VaultInsurance? = null
)

private val NOMINEE_RELATIONSHIPS = listOf(
    "Spouse", "Son", "Daughter", "Mother", "Father", "Sibling", "Legal Heir", "Trust", "Other"
)

/**
 * Full-featured Material 3 bottom sheet for Adding or Editing a Nominee linked to any
 * Bank Account, Investment, Insurance Policy, or Property/Asset in Family Legacy Vault.
 *
 * Enforces DD-MM-YYYY date selection via Material 3 DatePickerField, multi-nominee allocation
 * sum <= 100% validation (with warning when < 100%), minor guardian validation, and confirmed delete.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultNomineeEditorSheet(
    target: NomineeTargetContext,
    existing: VaultNominee?,
    existingForRecord: List<VaultNominee>,
    savedNominees: List<SavedNomineeProfile> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (VaultNominee) -> Unit,
    onDelete: ((VaultNominee) -> Unit)? = null
) {
    val mc = LocalMoneyColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val otherActiveSum = remember(existingForRecord, existing) {
        existingForRecord
            .filter { it.id != (existing?.id ?: -1L) && it.status != VaultNomineeStatus.NOT_APPLICABLE }
            .sumOf { it.allocationPercent.coerceAtLeast(0.0) }
    }
    val remainingPct = remember(otherActiveSum) {
        MoneyUtils.round2((100.0 - otherActiveSum).coerceIn(0.0, 100.0))
    }

    val autoFillNominee = remember(existing, existingForRecord, savedNominees) {
        if (existing == null) {
            val alreadyOnRecord = existingForRecord
                .filter { it.status != VaultNomineeStatus.NOT_APPLICABLE }
                .map { it.fullName }
                .toSet()
            VaultNomineeMemory.defaultAutoFill(savedNominees, excludeNames = alreadyOnRecord)
        } else null
    }

    var status by remember(existing) {
        mutableStateOf(existing?.status ?: VaultNomineeStatus.RECORDED)
    }
    var fullName by remember(existing, autoFillNominee) {
        mutableStateOf(existing?.fullName ?: autoFillNominee?.fullName.orEmpty())
    }
    var relationship by remember(existing, autoFillNominee) {
        mutableStateOf(
            existing?.relationship?.ifBlank { "Spouse" }
                ?: autoFillNominee?.relationship?.ifBlank { "Spouse" }
                ?: "Spouse"
        )
    }
    var dateOfBirth by remember(existing, autoFillNominee) {
        mutableStateOf(existing?.dateOfBirth ?: autoFillNominee?.dateOfBirth.orEmpty())
    }
    var contact by remember(existing, autoFillNominee) {
        mutableStateOf(existing?.contact ?: autoFillNominee?.contact.orEmpty())
    }
    var address by remember(existing, autoFillNominee) {
        mutableStateOf(existing?.address ?: autoFillNominee?.address.orEmpty())
    }
    var allocationStr by remember(existing, remainingPct) {
        val defaultPct = existing?.allocationPercent ?: if (remainingPct > 0.0) remainingPct else 100.0
        mutableStateOf(
            if (defaultPct % 1.0 == 0.0) defaultPct.toInt().toString() else defaultPct.toString()
        )
    }
    var isMinor by remember(existing, autoFillNominee) {
        mutableStateOf(existing?.isMinor ?: autoFillNominee?.isMinor ?: false)
    }
    var guardianName by remember(existing, autoFillNominee) {
        mutableStateOf(existing?.guardianName ?: autoFillNominee?.guardianName.orEmpty())
    }
    var guardianRelationship by remember(existing, autoFillNominee) {
        mutableStateOf(existing?.guardianRelationship ?: autoFillNominee?.guardianRelationship.orEmpty())
    }
    var guardianContact by remember(existing, autoFillNominee) {
        mutableStateOf(existing?.guardianContact ?: autoFillNominee?.guardianContact.orEmpty())
    }
    var verifiedDate by remember(existing, autoFillNominee) {
        mutableStateOf(existing?.verifiedDate ?: autoFillNominee?.verifiedDate.orEmpty())
    }
    var notes by remember(existing) { mutableStateOf(existing?.notes.orEmpty()) }
    var nomineeAutoFilled by remember(existing, autoFillNominee) { mutableStateOf(autoFillNominee != null) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val parsedAlloc = MoneyUtils.parseDecimalInput(allocationStr) ?: 0.0
    val liveValidation = remember(
        status, fullName, relationship, dateOfBirth, verifiedDate, parsedAlloc,
        isMinor, guardianName, guardianRelationship, existingForRecord, existing
    ) {
        VaultNomineeValidator.validate(
            candidate = VaultNominee(
                id = existing?.id ?: 0L,
                recordType = target.recordType,
                recordId = target.recordId,
                memberId = target.memberId,
                fullName = fullName,
                relationship = relationship,
                dateOfBirth = dateOfBirth,
                contact = contact,
                address = address,
                allocationPercent = parsedAlloc,
                isMinor = isMinor,
                guardianName = guardianName,
                guardianRelationship = guardianRelationship,
                guardianContact = guardianContact,
                notes = notes,
                status = status,
                verifiedDate = verifiedDate
            ),
            existingForRecord = existingForRecord
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = mc.cardBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (existing == null) "Add Nominee" else "Edit Nominee",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${target.recordTitle} · ${VaultNomineeRecordType.label(target.recordType)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = mc.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            // Allocation summary strip if multiple nominees are being managed
            if (otherActiveSum > 0.0 && status != VaultNomineeStatus.NOT_APPLICABLE) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Other nominees: ${otherActiveSum.toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Remaining: ${remainingPct.toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (remainingPct <= 0.0) mc.danger else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Nominee Status Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Nomination Status", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VaultNomineeStatus.EDITABLE.forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = {
                                status = st
                                validationError = null
                            },
                            label = { Text(VaultNomineeStatus.label(st), maxLines = 1) }
                        )
                    }
                }
            }

            if (status == VaultNomineeStatus.NOT_APPLICABLE) {
                VaultLegalNoticeCard(
                    title = "Not Applicable",
                    body = "Marking this record as Not Applicable removes the Missing Nominee warning and records your explanation for family members."
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Reason (e.g. Joint Either-or-Survivor / Corporate group policy)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    minLines = 2
                )
            } else {
                VaultSavedNomineePicker(
                    profiles = savedNominees,
                    selectedName = fullName,
                    wasAutoFilled = nomineeAutoFilled,
                    onSelectProfile = { profile ->
                        fullName = profile.fullName
                        if (profile.relationship.isNotBlank()) relationship = profile.relationship
                        dateOfBirth = profile.dateOfBirth
                        contact = profile.contact
                        address = profile.address
                        isMinor = profile.isMinor
                        guardianName = profile.guardianName
                        guardianRelationship = profile.guardianRelationship
                        guardianContact = profile.guardianContact
                        if (profile.verifiedDate.isNotBlank()) verifiedDate = profile.verifiedDate
                        nomineeAutoFilled = false
                        validationError = null
                    },
                    onClear = {
                        fullName = ""
                        relationship = "Spouse"
                        dateOfBirth = ""
                        contact = ""
                        address = ""
                        isMinor = false
                        guardianName = ""
                        guardianRelationship = ""
                        guardianContact = ""
                        verifiedDate = ""
                        nomineeAutoFilled = false
                        validationError = null
                    }
                )
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it; nomineeAutoFilled = false; validationError = null },
                    label = { Text("Nominee Full Name *") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nominee_full_name_input")
                )

                // Relationship Quick Chips + Custom Input
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Relationship *", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        NOMINEE_RELATIONSHIPS.forEach { rel ->
                            FilterChip(
                                selected = relationship.equals(rel, ignoreCase = true),
                                onClick = { relationship = rel; validationError = null },
                                label = { Text(rel) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = relationship,
                        onValueChange = { relationship = it; validationError = null },
                        label = { Text("Relationship (customisable)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Allocation % + DOB
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    OutlinedTextField(
                        value = allocationStr,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isDigit() || it == '.' }
                            if (clean.count { it == '.' } <= 1) {
                                allocationStr = clean
                                validationError = null
                            }
                        },
                        label = { Text("Allocation % *") },
                        suffix = { Text("%") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(0.45f)
                            .testTag("nominee_allocation_input")
                    )
                    DatePickerField(
                        label = "Date of Birth",
                        dateYmd = dateOfBirth,
                        onDateSelected = { dateOfBirth = it; validationError = null },
                        maxDateYmd = MoneyUtils.todayYmd(),
                        placeholder = "DD-MM-YYYY",
                        modifier = Modifier.weight(0.55f)
                    )
                }

                OutlinedTextField(
                    value = contact,
                    onValueChange = { contact = it },
                    label = { Text("Contact Phone / Email (encrypted)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address (encrypted, optional)") },
                    shape = RoundedCornerShape(14.dp),
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                // Minor Nominee Toggle & Guardian Details
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = mc.surfacePill,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Nominee is a Minor",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Add appointee / guardian details required by institutions",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText
                                )
                            }
                            Switch(
                                checked = isMinor,
                                onCheckedChange = { isMinor = it; validationError = null },
                                modifier = Modifier.testTag("nominee_minor_switch")
                            )
                        }
                        if (isMinor) {
                            OutlinedTextField(
                                value = guardianName,
                                onValueChange = { guardianName = it; validationError = null },
                                label = { Text("Guardian / Appointee Full Name *") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = guardianRelationship,
                                onValueChange = { guardianRelationship = it; validationError = null },
                                label = { Text("Guardian Relationship to Minor *") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = guardianContact,
                                onValueChange = { guardianContact = it },
                                label = { Text("Guardian Contact Phone / Email (encrypted)") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Nominee Verified Date (DD-MM-YYYY DatePickerField)
                DatePickerField(
                    label = "Nomination Verified Date",
                    dateYmd = verifiedDate,
                    onDateSelected = { verifiedDate = it; validationError = null },
                    maxDateYmd = MoneyUtils.todayYmd(),
                    placeholder = "Select verification date (DD-MM-YYYY)"
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (encrypted, optional)") },
                    shape = RoundedCornerShape(14.dp),
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Live warning if total allocation < 100%
            if (liveValidation.isValid && liveValidation.warningMessage != null && status != VaultNomineeStatus.NOT_APPLICABLE) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = mc.warning.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, mc.warning.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = mc.warning, modifier = Modifier.size(18.dp))
                        Text(
                            text = liveValidation.warningMessage,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Error message
            val errToShow = validationError ?: if (!liveValidation.isValid && fullName.isNotBlank()) liveValidation.errorMessage else null
            if (!errToShow.isNullOrBlank()) {
                Text(
                    text = errToShow,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.danger,
                    fontWeight = FontWeight.Medium
                )
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (existing != null && onDelete != null) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = mc.danger),
                        border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("nominee_delete_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete nominee", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Delete")
                    }
                }
                Button(
                    onClick = {
                        val candidate = VaultNominee(
                            id = existing?.id ?: 0L,
                            recordType = target.recordType,
                            recordId = target.recordId,
                            memberId = target.memberId,
                            fullName = if (status == VaultNomineeStatus.NOT_APPLICABLE) "Not Applicable" else fullName.trim(),
                            relationship = if (status == VaultNomineeStatus.NOT_APPLICABLE) "" else relationship.trim(),
                            dateOfBirth = if (status == VaultNomineeStatus.NOT_APPLICABLE) "" else dateOfBirth.trim(),
                            contact = if (status == VaultNomineeStatus.NOT_APPLICABLE) "" else contact.trim(),
                            address = if (status == VaultNomineeStatus.NOT_APPLICABLE) "" else address.trim(),
                            allocationPercent = if (status == VaultNomineeStatus.NOT_APPLICABLE) 0.0 else parsedAlloc,
                            isMinor = if (status == VaultNomineeStatus.NOT_APPLICABLE) false else isMinor,
                            guardianName = if (isMinor && status != VaultNomineeStatus.NOT_APPLICABLE) guardianName.trim() else "",
                            guardianRelationship = if (isMinor && status != VaultNomineeStatus.NOT_APPLICABLE) guardianRelationship.trim() else "",
                            guardianContact = if (isMinor && status != VaultNomineeStatus.NOT_APPLICABLE) guardianContact.trim() else "",
                            notes = notes.trim(),
                            status = status,
                            verifiedDate = if (status == VaultNomineeStatus.NOT_APPLICABLE) "" else verifiedDate.trim(),
                            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis()
                        )
                        val check = VaultNomineeValidator.validate(candidate, existingForRecord)
                        if (!check.isValid) {
                            validationError = check.errorMessage ?: "Please check nominee fields."
                        } else {
                            onSave(candidate)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("nominee_save_btn")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (existing == null) "Save Nominee" else "Update Nominee",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showDeleteConfirm && existing != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = mc.danger) },
            title = { Text("Delete Nominee?") },
            text = {
                Text(
                    "Remove ${existing.fullName} from ${target.recordTitle}? This will update your Nominee Tracker and Family Financial Readiness Score immediately."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(existing)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = mc.danger)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Full view & management sheet showing ALL nominees linked to a specific record
 * with direct "+ Add Nominee", "Edit", "Delete (with confirmation)", and "Mark Not Applicable" controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultRecordNomineesSheet(
    target: NomineeTargetContext,
    nominees: List<VaultNominee>,
    legacyNomineeName: String,
    legacyNomineeRelationship: String,
    legacyNomineeContact: String,
    legacyVerifiedDate: String,
    onDismiss: () -> Unit,
    onAddNominee: () -> Unit,
    onEditNominee: (VaultNominee) -> Unit,
    onDeleteNominee: (VaultNominee) -> Unit,
    onMarkNotApplicable: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var deleteCandidate by remember { mutableStateOf<VaultNominee?>(null) }

    val activeNominees = nominees.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE }
    val isMarkedNa = nominees.any { it.status == VaultNomineeStatus.NOT_APPLICABLE }
    val totalAlloc = MoneyUtils.round2(activeNominees.sumOf { it.allocationPercent.coerceAtLeast(0.0) })

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = mc.cardBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Nominees",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${target.recordTitle} · ${target.recordSubtitle}",
                        style = MaterialTheme.typography.labelMedium,
                        color = mc.mutedText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            if (activeNominees.isNotEmpty()) {
                val allocColor = when {
                    totalAlloc in 99.99..100.01 -> mc.income
                    totalAlloc > 100.01 -> mc.danger
                    else -> mc.warning
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = allocColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, allocColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${activeNominees.size} Nominee${if (activeNominees.size == 1) "" else "s"} Allocated",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${totalAlloc.toInt()}% / 100%",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = allocColor
                        )
                    }
                }
            }

            if (isMarkedNa) {
                FintechCard(contentPadding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Marked as Not Applicable", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            val note = nominees.firstOrNull { it.status == VaultNomineeStatus.NOT_APPLICABLE }?.notes.orEmpty()
                            if (note.isNotBlank()) {
                                Text(note, style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                            }
                        }
                        val naRecord = nominees.firstOrNull { it.status == VaultNomineeStatus.NOT_APPLICABLE }
                        if (naRecord != null) {
                            TextButton(onClick = { deleteCandidate = naRecord }) {
                                Text("Clear", color = mc.danger)
                            }
                        }
                    }
                }
            } else if (activeNominees.isEmpty() && legacyNomineeName.isNotBlank()) {
                FintechCard(contentPadding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "$legacyNomineeName${if (legacyNomineeRelationship.isNotBlank()) " ($legacyNomineeRelationship)" else ""}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (legacyNomineeContact.isNotBlank()) {
                            Text("Contact: $legacyNomineeContact", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                        }
                        if (legacyVerifiedDate.isNotBlank()) {
                            Text(
                                "Verified: ${MoneyUtils.formatDisplayDate(legacyVerifiedDate)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }
                        Text(
                            text = "Tap + Add Nominee below to upgrade to full nominee details (allocation %, DOB, guardian, address).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            } else if (activeNominees.isEmpty()) {
                FintechCard(contentPadding = 16.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "No Nominee Recorded Yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = mc.danger
                        )
                        Text(
                            text = "Add one or more nominees with relationship, allocation percentage, DOB, and verification date.",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                }
            } else {
                activeNominees.forEach { n ->
                    val stColor = when (n.status) {
                        VaultNomineeStatus.RECORDED -> mc.income
                        VaultNomineeStatus.VERIFICATION_REQUIRED -> mc.warning
                        VaultNomineeStatus.INCOMPLETE -> mc.danger
                        else -> MaterialTheme.colorScheme.primary
                    }
                    FintechCard(contentPadding = 14.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${n.fullName} · ${n.allocationPercent.toInt()}%",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = buildString {
                                            append(n.relationship.ifBlank { "Relationship not set" })
                                            if (n.isMinor) append(" · Minor")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = mc.mutedText
                                    )
                                }
                                Surface(shape = CircleShape, color = stColor.copy(alpha = 0.16f)) {
                                    Text(
                                        text = VaultNomineeStatus.label(n.status),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = stColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (n.dateOfBirth.isNotBlank()) {
                                Text(
                                    text = "DOB: ${MoneyUtils.formatDisplayDate(n.dateOfBirth)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText
                                )
                            }
                            if (n.contact.isNotBlank()) {
                                Text("Contact: ${n.contact}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            }
                            if (n.address.isNotBlank()) {
                                Text("Address: ${n.address}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            }
                            if (n.isMinor) {
                                Text(
                                    text = "Guardian: ${n.guardianName} (${n.guardianRelationship})${if (n.guardianContact.isNotBlank()) " · ${n.guardianContact}" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Text(
                                text = "Verified: ${if (n.verifiedDate.isNotBlank()) MoneyUtils.formatDisplayDate(n.verifiedDate) else "Not yet verified"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                            if (n.notes.isNotBlank()) {
                                Text("Notes: ${n.notes}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onEditNominee(n) },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit nominee", modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Edit", style = MaterialTheme.typography.labelMedium)
                                }
                                TextButton(
                                    onClick = { deleteCandidate = n },
                                    colors = ButtonDefaults.textButtonColors(contentColor = mc.danger),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete nominee", modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Delete", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

            // Primary actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAddNominee,
                    enabled = totalAlloc < 99.99 || isMarkedNa,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("record_nominees_add_btn")
                ) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = "Add nominee", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("+ Add Nominee", fontWeight = FontWeight.Bold)
                }
                if (activeNominees.isEmpty() && !isMarkedNa) {
                    OutlinedButton(
                        onClick = onMarkNotApplicable,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Mark N/A")
                    }
                }
            }
        }
    }

    val pendingDelete = deleteCandidate
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = mc.danger) },
            title = { Text("Delete Nominee?") },
            text = { Text("Remove ${pendingDelete.fullName} from ${target.recordTitle}?") },
            confirmButton = {
                Button(
                    onClick = {
                        deleteCandidate = null
                        onDeleteNominee(pendingDelete)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = mc.danger)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            }
        )
    }
}
