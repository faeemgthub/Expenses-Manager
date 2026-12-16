package com.example.vault.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.BiometricAuthHelper
import com.example.domain.MoneyUtils
import com.example.ui.components.FintechCard
import com.example.ui.components.FintechSectionHeader
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.vault.data.*
import com.example.vault.domain.NomineeTrackerItem
import com.example.vault.domain.VaultSummaryCalculator
import com.example.vault.security.VaultSecurityManager

@Composable
fun VaultAssetsSection(
    state: VaultUiState,
    onAddAsset: () -> Unit,
    onEditAsset: (VaultAsset) -> Unit,
    onDeleteAsset: (VaultAsset) -> Unit,
    onManageNominees: (VaultAsset) -> Unit
) {
    val memberMap = remember(state.members) { state.members.associateBy { it.id } }
    val assetNomineesByRecord = remember(state.nominees) {
        state.nominees.filter { it.recordType == VaultNomineeRecordType.ASSET }.groupBy { it.recordId }
    }
    var typeFilter by remember { mutableStateOf("All") }
    val q = state.searchQuery.trim().lowercase()

    val base = if (state.selectedMemberId == null) state.assets
    else state.assets.filter { it.memberId == state.selectedMemberId }

    val filtered = base.filter { a ->
        (typeFilter == "All" || a.assetType == typeFilter) &&
            (q.isEmpty() || a.description.lowercase().contains(q) || a.assetType.lowercase().contains(q) ||
                a.storageLocation.lowercase().contains(q))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FintechSectionHeader(
            title = "Property & Physical Assets",
            subtitle = "Total: ${MoneyUtils.displayMoney(state.summary.totalPhysicalAssets, state.currency, state.hideBalances)}",
            actionLabel = "+ Add",
            onAction = onAddAsset
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (listOf("All") + VaultConstants.ASSET_TYPES).forEach { t ->
                FilterChip(selected = typeFilter == t, onClick = { typeFilter = t }, label = { Text(t, maxLines = 1) })
            }
        }
        if (filtered.isEmpty()) {
            VaultEmptyState(
                icon = Icons.Rounded.HomeWork,
                title = "No Properties or Assets Recorded",
                subtitle = "Record Residential/Commercial Properties, Land/Plots, Vehicles, Gold & Jewellery, and Physical Valuables with deed locations.",
                actionLabel = "Add Asset",
                onAction = onAddAsset
            )
        } else {
            filtered.forEach { a ->
                val owner = a.ownerName.ifBlank { memberMap[a.memberId]?.fullName ?: "Family" }
                val recNominees = assetNomineesByRecord[a.id].orEmpty()
                val activeNominees = recNominees.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE }
                val effectiveNomStatus = VaultNomineeValidator.deriveEffectiveStatus(recNominees, a.nomineeName)
                val nomineeSummary = when {
                    effectiveNomStatus == VaultNomineeStatus.NOT_APPLICABLE -> "Not Applicable"
                    activeNominees.isNotEmpty() -> activeNominees.joinToString(", ") { n ->
                        val rel = if (n.relationship.isNotBlank()) " (${n.relationship})" else ""
                        "${n.fullName}$rel · ${n.allocationPercent.toInt()}%"
                    }
                    a.nomineeName.isNotBlank() -> "${a.nomineeName}${if (a.nomineeRelationship.isNotBlank()) " (${a.nomineeRelationship})" else ""}"
                    else -> "Missing — tap + Add Nominee"
                }

                VaultExpandableRecordCard(
                    icon = Icons.Rounded.HomeWork,
                    accent = MaterialTheme.colorScheme.primary,
                    title = a.description,
                    subtitle = "${a.assetType} · $owner",
                    primaryValue = MoneyUtils.displayMoney(a.approxValue, state.currency, state.hideBalances),
                    verificationStatus = a.verificationStatus,
                    lastVerifiedAt = a.lastVerifiedAt,
                    missingNominee = effectiveNomStatus == VaultNomineeStatus.MISSING,
                    details = listOf(
                        "Owner" to owner,
                        "Joint Owner" to a.jointOwner,
                        "Purchase Date" to MoneyUtils.formatDisplayDate(a.purchaseDate),
                        "Document Reference" to a.documentRef,
                        "Storage Location" to a.storageLocation,
                        "Nominee" to nomineeSummary,
                        "Nominee Verified" to MoneyUtils.formatDisplayDate(a.nomineeVerifiedDate),
                        "Succession Notes" to a.successionNotes,
                        "Important Contact" to a.importantContact,
                        "Notes" to a.notes
                    ),
                    onEdit = { onEditAsset(a) },
                    onDelete = { onDeleteAsset(a) },
                    extraActions = {
                        VaultNomineeQuickActionButton(
                            isMissing = effectiveNomStatus == VaultNomineeStatus.MISSING,
                            nomineeCount = activeNominees.size,
                            isNotApplicable = effectiveNomStatus == VaultNomineeStatus.NOT_APPLICABLE,
                            onClick = { onManageNominees(a) },
                            testTag = "vault_asset_nominees_btn_${a.id}"
                        )
                    },
                    modifier = Modifier.testTag("vault_asset_card_${a.id}")
                )
            }
        }
    }
}

@Composable
fun VaultLiabilitiesSection(
    state: VaultUiState,
    onAddLiability: () -> Unit,
    onEditLiability: (VaultLiability) -> Unit,
    onDeleteLiability: (VaultLiability) -> Unit
) {
    val mc = LocalMoneyColors.current
    val memberMap = remember(state.members) { state.members.associateBy { it.id } }
    val q = state.searchQuery.trim().lowercase()

    val base = if (state.selectedMemberId == null) state.liabilities
    else state.liabilities.filter { it.memberId == state.selectedMemberId }

    val filtered = base.filter { l ->
        q.isEmpty() || l.lender.lowercase().contains(q) || l.liabilityType.lowercase().contains(q) ||
            l.loanHolder.lowercase().contains(q)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FintechSectionHeader(
            title = "Loans & Liabilities",
            subtitle = "Outstanding: ${MoneyUtils.displayMoney(state.summary.totalLiabilities, state.currency, state.hideBalances)}",
            actionLabel = "+ Add",
            onAction = onAddLiability
        )
        VaultLegalNoticeCard(
            title = "Synced with Expense Manager",
            body = "Active loans and credit cards from Expense Manager are automatically shown here without duplicating totals. Tap Edit on any synced record to enrich it with co-borrower, guarantor, and lender details."
        )
        if (filtered.isEmpty()) {
            VaultEmptyState(
                icon = Icons.Rounded.AccountBalanceWallet,
                title = "No Active Liabilities",
                subtitle = "Add Home, Personal, Vehicle, Education Loans, or Credit Card liabilities so your family knows every obligation and lender contact.",
                actionLabel = "Add Liability",
                onAction = onAddLiability
            )
        } else {
            filtered.forEach { l ->
                val ref = if (state.revealSensitiveIds && l.accountRef.isNotBlank()) l.accountRef
                else l.maskedAccountRef.ifBlank { VaultSecurityManager.maskSensitiveNumber(l.accountRef) }
                val holder = l.loanHolder.ifBlank { memberMap[l.memberId]?.fullName ?: "Family" }
                VaultExpandableRecordCard(
                    icon = Icons.Rounded.CreditScore,
                    accent = mc.danger,
                    title = "${l.lender} · ${l.liabilityType}",
                    subtitle = "$holder${if (l.emi > 0.0) " · EMI ${MoneyUtils.displayMoney(l.emi, state.currency, state.hideBalances)}/mo" else ""}",
                    primaryValue = MoneyUtils.displayMoney(l.outstandingPrincipal, state.currency, state.hideBalances),
                    verificationStatus = l.verificationStatus,
                    lastVerifiedAt = l.lastVerifiedAt,
                    badgeLabel = if (l.isFromExpenseManager) "From Expense Manager" else null,
                    details = listOf(
                        "Account Reference" to ref,
                        "Loan Holder" to holder,
                        "Outstanding Principal" to MoneyUtils.displayMoney(l.outstandingPrincipal, state.currency, state.hideBalances),
                        "Monthly EMI" to if (l.emi > 0.0) MoneyUtils.displayMoney(l.emi, state.currency, state.hideBalances) else "",
                        "Interest Rate" to if (l.interestRate > 0.0) "${l.interestRate}% p.a." else "",
                        "Next Due Date" to MoneyUtils.formatDisplayDate(l.nextDueDate),
                        "Maturity Date" to MoneyUtils.formatDisplayDate(l.maturityDate),
                        "Co-Borrower" to l.coBorrower,
                        "Guarantor" to l.guarantor,
                        "Lender Contact" to l.lenderContact,
                        "Notes" to l.notes
                    ),
                    onEdit = { onEditLiability(l) },
                    onDelete = if (l.isFromExpenseManager) null else { { onDeleteLiability(l) } },
                    modifier = Modifier.testTag("vault_liability_card_${l.id}")
                )
            }
        }
    }
}

@Composable
fun VaultDocumentsSection(
    state: VaultUiState,
    onAddDocument: () -> Unit,
    onEditDocument: (VaultDocument) -> Unit,
    onDeleteDocument: (VaultDocument) -> Unit,
    onOpenDocument: (VaultDocument) -> Unit
) {
    val mc = LocalMoneyColors.current
    val memberMap = remember(state.members) { state.members.associateBy { it.id } }
    var catFilter by remember { mutableStateOf("All") }
    val q = state.searchQuery.trim().lowercase()

    val base = if (state.selectedMemberId == null) state.documents
    else state.documents.filter { it.memberId == null || it.memberId == state.selectedMemberId }

    val filtered = base.filter { d ->
        (catFilter == "All" || d.category == catFilter) &&
            (q.isEmpty() || d.title.lowercase().contains(q) || d.category.lowercase().contains(q) ||
                d.physicalLocation.lowercase().contains(q))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FintechSectionHeader(
            title = "Important Document Vault",
            subtitle = "${filtered.size} document(s) · AES-256-GCM encrypted on-device",
            actionLabel = "+ Attach",
            onAction = onAddDocument
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (listOf("All") + VaultConstants.DOCUMENT_CATEGORIES).forEach { c ->
                FilterChip(selected = catFilter == c, onClick = { catFilter = c }, label = { Text(c, maxLines = 1) })
            }
        }
        if (filtered.isEmpty()) {
            VaultEmptyState(
                icon = Icons.Rounded.FolderSpecial,
                title = "Your Encrypted Document Vault",
                subtitle = "Attach PDF or image copies of Aadhaar, PAN, Passport, Property Registry, Will, Insurance Policies, and Statements — or index where physical originals are kept.",
                actionLabel = "Attach Document",
                onAction = onAddDocument
            )
        } else {
            filtered.forEach { doc ->
                val memberName = doc.memberId?.let { memberMap[it]?.fullName } ?: "Family-Wide"
                val hasFile = doc.internalFileName.isNotBlank()
                val sizeLabel = if (doc.fileSizeBytes > 0L) {
                    val kb = (doc.fileSizeBytes / 1024L).coerceAtLeast(1L)
                    if (kb >= 1024L) "${"%.1f".format(kb / 1024.0)} MB" else "$kb KB"
                } else ""

                VaultExpandableRecordCard(
                    icon = if (doc.mimeType.contains("pdf", true)) Icons.Rounded.PictureAsPdf else Icons.Rounded.Description,
                    accent = if (hasFile) mc.income else MaterialTheme.colorScheme.primary,
                    title = doc.title,
                    subtitle = "${doc.category} · $memberName${if (sizeLabel.isNotBlank()) " · $sizeLabel" else ""}",
                    primaryValue = "",
                    verificationStatus = doc.verificationStatus,
                    lastVerifiedAt = doc.lastVerifiedAt,
                    badgeLabel = if (hasFile) "Encrypted File" else "Physical Ref",
                    details = listOf(
                        "Category" to doc.category,
                        "Family Member" to memberName,
                        "Digital Attachment" to if (hasFile) "${doc.originalFileName} ($sizeLabel)" else "No digital file attached",
                        "Physical Storage Location" to doc.physicalLocation,
                        "Expiry / Renewal Date" to MoneyUtils.formatDisplayDate(doc.expiryDate),
                        "Notes" to doc.notes
                    ),
                    onEdit = { onEditDocument(doc) },
                    onDelete = { onDeleteDocument(doc) },
                    extraActions = {
                        if (hasFile) {
                            Button(
                                onClick = { onOpenDocument(doc) },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = "View encrypted document", modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Open", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    },
                    modifier = Modifier.testTag("vault_doc_card_${doc.id}")
                )
            }
        }
    }
}

@Composable
fun VaultNomineesSection(
    state: VaultUiState,
    onAddNominee: (NomineeTrackerItem) -> Unit,
    onManageNominees: (NomineeTrackerItem) -> Unit,
    onEditNominee: (NomineeTrackerItem, VaultNominee) -> Unit,
    onDeleteNominee: (VaultNominee) -> Unit,
    onMarkNotApplicable: (NomineeTrackerItem) -> Unit
) {
    val mc = LocalMoneyColors.current
    var filter by remember { mutableStateOf("ALL") } // ALL, MISSING, VERIFIED
    var pendingDelete by remember { mutableStateOf<Pair<NomineeTrackerItem, VaultNominee>?>(null) }

    val items = state.summary.nomineeItems.filter { item ->
        when (filter) {
            "MISSING" -> item.nomineeStatus == VaultNomineeStatus.MISSING ||
                item.nomineeStatus == VaultNomineeStatus.INCOMPLETE ||
                item.nomineeStatus == VaultNomineeStatus.VERIFICATION_REQUIRED ||
                item.isOutdated
            "VERIFIED" -> (item.hasNominee && !item.isOutdated && item.nomineeStatus == VaultNomineeStatus.RECORDED) ||
                item.nomineeStatus == VaultNomineeStatus.NOT_APPLICABLE
            else -> true
        }
    }

    val needsAttentionCount = state.summary.nomineeItems.count { item ->
        item.nomineeStatus == VaultNomineeStatus.MISSING ||
            item.nomineeStatus == VaultNomineeStatus.INCOMPLETE ||
            item.nomineeStatus == VaultNomineeStatus.VERIFICATION_REQUIRED ||
            item.isOutdated
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FintechSectionHeader(
            title = "Nominee & Beneficiary Tracker",
            subtitle = "${state.summary.missingNomineeCount} missing · ${state.summary.outdatedNomineeCount} review due"
        )
        VaultLegalNoticeCard(
            title = "Nominee vs. Legal Ownership",
            body = "A nominee is a custodian authorised by an institution to receive funds for settlement. Nomination does NOT automatically transfer legal ownership over legal heirs under succession law or a valid Will. Joint holders, beneficiaries, and legal heirs are tracked distinctly.",
            icon = Icons.Rounded.Gavel,
            isWarning = true
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filter == "ALL",
                onClick = { filter = "ALL" },
                label = { Text("All (${state.summary.nomineeItems.size})") }
            )
            FilterChip(
                selected = filter == "MISSING",
                onClick = { filter = "MISSING" },
                label = { Text("Needs Attention ($needsAttentionCount)") }
            )
            FilterChip(
                selected = filter == "VERIFIED",
                onClick = { filter = "VERIFIED" },
                label = { Text("Updated") }
            )
        }

        if (items.isEmpty()) {
            FintechCard(contentPadding = 20.dp) {
                Text(
                    text = if (state.summary.nomineeItems.isEmpty()) "Add Bank Accounts, Investments, Insurance, or Assets to manage nominations here."
                    else "All nominations in this filter are up to date.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = mc.mutedText
                )
            }
        } else {
            items.forEach { n ->
                val isNa = n.nomineeStatus == VaultNomineeStatus.NOT_APPLICABLE
                val activeNominees = n.nominees.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE }
                val badgeColor = when {
                    isNa -> mc.mutedText
                    n.nomineeStatus == VaultNomineeStatus.MISSING -> mc.danger
                    n.nomineeStatus == VaultNomineeStatus.INCOMPLETE -> mc.danger
                    n.nomineeStatus == VaultNomineeStatus.VERIFICATION_REQUIRED || n.isOutdated -> mc.warning
                    else -> mc.income
                }
                val badgeText = when {
                    isNa -> "Not Applicable"
                    n.nomineeStatus == VaultNomineeStatus.MISSING -> "Missing"
                    n.nomineeStatus == VaultNomineeStatus.INCOMPLETE -> "Incomplete"
                    n.nomineeStatus == VaultNomineeStatus.VERIFICATION_REQUIRED || n.isOutdated -> "Review Due"
                    else -> "Recorded"
                }

                FintechCard(
                    contentPadding = 16.dp,
                    borderColor = if (n.nomineeStatus == VaultNomineeStatus.MISSING) mc.danger.copy(alpha = 0.35f) else mc.dividerLine.copy(alpha = 0.5f),
                    modifier = Modifier.testTag("nominee_tracker_card_${n.recordCategoryKey}_${n.recordId}")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(n.recordTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("${n.recordType} · ${n.memberName}", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                            }
                            Surface(shape = CircleShape, color = badgeColor.copy(alpha = 0.16f)) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (activeNominees.isNotEmpty()) {
                            // Dedicated multi-nominee breakdown
                            if (n.totalAllocationPercent < 99.99) {
                                Text(
                                    text = "Total allocation: ${n.totalAllocationPercent.toInt()}% of 100% — remaining ${(100.0 - n.totalAllocationPercent).toInt()}% unallocated",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.warning,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            activeNominees.forEach { nom ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = mc.surfacePill,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "${nom.fullName} · ${nom.allocationPercent.toInt()}%",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = buildString {
                                                    append(nom.relationship.ifBlank { "Nominee" })
                                                    if (nom.dateOfBirth.isNotBlank()) {
                                                        append(" · DOB ${MoneyUtils.formatDisplayDate(nom.dateOfBirth)}")
                                                    }
                                                    if (nom.isMinor) append(" · Minor")
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = mc.mutedText
                                            )
                                            if (nom.isMinor && nom.guardianName.isNotBlank()) {
                                                Text(
                                                    text = "Guardian: ${nom.guardianName} (${nom.guardianRelationship})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            if (nom.contact.isNotBlank()) {
                                                Text(
                                                    text = "Contact: ${nom.contact}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = mc.mutedText
                                                )
                                            }
                                        }
                                        Row {
                                            IconButton(
                                                onClick = { onEditNominee(n, nom) },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Edit,
                                                    contentDescription = "Edit nominee ${nom.fullName}",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { pendingDelete = n to nom },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Delete nominee ${nom.fullName}",
                                                    tint = mc.danger,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (!isNa && n.hasNominee) {
                            Text(
                                text = "Nominee: ${n.nomineeName}${if (n.nomineeRelationship.isNotBlank()) " (${n.nomineeRelationship})" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (n.nomineeContact.isNotBlank()) {
                                Text("Nominee Contact: ${n.nomineeContact}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            }
                        } else if (isNa) {
                            val naNote = n.nominees.firstOrNull { it.status == VaultNomineeStatus.NOT_APPLICABLE }?.notes.orEmpty()
                            Text(
                                text = if (naNote.isNotBlank()) "Not Applicable · $naNote" else "Marked as Not Applicable",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                        }

                        if (n.jointHolder.isNotBlank()) {
                            Text("Joint Holder: ${n.jointHolder}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                        }
                        if (n.beneficiaryDetails.isNotBlank()) {
                            Text("Beneficiary / Succession: ${n.beneficiaryDetails}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                        }
                        if (!isNa) {
                            Text(
                                text = "Nomination Verified: ${if (n.nomineeVerifiedDate.isNotBlank()) MoneyUtils.formatDisplayDate(n.nomineeVerifiedDate) else "Not yet verified"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }

                        // Direct CRUD Actions on Every Card
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (n.nomineeStatus == VaultNomineeStatus.MISSING) {
                                Button(
                                    onClick = { onAddNominee(n) },
                                    colors = ButtonDefaults.buttonColors(containerColor = mc.danger),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Rounded.PersonAdd, contentDescription = "Add nominee", modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("+ Add Nominee", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { onMarkNotApplicable(n) },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Text("Mark N/A", style = MaterialTheme.typography.labelMedium)
                                }
                            } else {
                                if (!isNa && n.totalAllocationPercent < 99.99) {
                                    Button(
                                        onClick = { onAddNominee(n) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Icon(Icons.Rounded.PersonAdd, contentDescription = "Add nominee", modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("+ Add Nominee", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onManageNominees(n) },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Rounded.ManageAccounts, contentDescription = "Manage nominees", modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("View / Manage", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val delPair = pendingDelete
    if (delPair != null) {
        val (item, nom) = delPair
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = mc.danger) },
            title = { Text("Delete Nominee?") },
            text = {
                Text("Remove ${nom.fullName} from ${item.recordTitle}? Your Nominee Tracker and Readiness Score will update automatically.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDelete = null
                        onDeleteNominee(nom)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = mc.danger)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun VaultContactsSection(
    state: VaultUiState,
    onAddContact: () -> Unit,
    onEditContact: (VaultContact) -> Unit,
    onDeleteContact: (VaultContact) -> Unit
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    var roleFilter by remember { mutableStateOf("All") }
    val q = state.searchQuery.trim().lowercase()

    val filtered = state.contacts.filter { c ->
        (roleFilter == "All" || c.roleCategory == roleFilter) &&
            (q.isEmpty() || c.name.lowercase().contains(q) || c.organization.lowercase().contains(q) || c.roleCategory.lowercase().contains(q))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FintechSectionHeader(
            title = "Family Emergency Contacts",
            subtitle = "Bankers, Claim Helplines, CA, Lawyer, Adviser & Trusted Family",
            actionLabel = "+ Add",
            onAction = onAddContact
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (listOf("All") + VaultConstants.CONTACT_ROLES).forEach { r ->
                FilterChip(selected = roleFilter == r, onClick = { roleFilter = r }, label = { Text(r, maxLines = 1) })
            }
        }
        if (filtered.isEmpty()) {
            VaultEmptyState(
                icon = Icons.Rounded.ContactPhone,
                title = "Add Key Emergency Contacts",
                subtitle = "Keep Bank RMs, Insurance Claim Helplines, CA, Lawyer, Employer HR, and Trusted Family contacts ready for one-tap calling.",
                actionLabel = "Add Contact",
                onAction = onAddContact
            )
        } else {
            filtered.forEach { ct ->
                val safeUrl = VaultSecurityManager.sanitizeWebUrl(ct.website)
                VaultExpandableRecordCard(
                    icon = Icons.Rounded.ContactPhone,
                    accent = MaterialTheme.colorScheme.primary,
                    title = ct.name,
                    subtitle = "${ct.roleCategory}${if (ct.organization.isNotBlank()) " · ${ct.organization}" else ""}",
                    primaryValue = "",
                    verificationStatus = ct.verificationStatus,
                    lastVerifiedAt = ct.lastVerifiedAt,
                    details = listOf(
                        "Phone" to ct.phone,
                        "Email" to ct.email,
                        "Website" to ct.website,
                        "Notes" to ct.notes
                    ),
                    onEdit = { onEditContact(ct) },
                    onDelete = { onDeleteContact(ct) },
                    extraActions = {
                        if (ct.phone.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    val digits = ct.phone.filter { it.isDigit() || it == '+' }
                                    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))) }
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Icon(Icons.Rounded.Phone, contentDescription = "Call", modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Call", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (ct.email.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${ct.email}"))) }
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Icon(Icons.Rounded.Email, contentDescription = "Email", modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Email", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (safeUrl != null) {
                            OutlinedButton(
                                onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl))) }
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Icon(Icons.Rounded.Public, contentDescription = "Website", modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun VaultInstructionsSection(
    state: VaultUiState,
    onAddInstruction: (Boolean) -> Unit,
    onEditInstruction: (VaultInstruction) -> Unit,
    onToggleChecklist: (VaultInstruction) -> Unit,
    onDeleteInstruction: (VaultInstruction) -> Unit
) {
    val mc = LocalMoneyColors.current
    val guides = state.instructions.filter { !it.isChecklistItem }
    val checklist = state.instructions.filter { it.isChecklistItem }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FintechSectionHeader(
            title = "Family Emergency Instructions",
            subtitle = "Clear step-by-step guidance for authorised family members",
            actionLabel = "+ Note",
            onAction = { onAddInstruction(false) }
        )
        VaultLegalNoticeCard(
            title = "Informational Guidance Only",
            body = "Instructions written here help your family locate documents and contact institutions. They do not constitute legal advice and are NOT a substitute for a legally valid Will.",
            icon = Icons.Rounded.Gavel,
            isWarning = true
        )

        if (guides.isEmpty()) {
            VaultEmptyState(
                icon = Icons.Rounded.MenuBook,
                title = "Write Your Family Guide",
                subtitle = "Document where physical files and your Will are stored, which insurers & banks to notify first, and recurring household bills that must continue.",
                actionLabel = "Add Instruction",
                onAction = { onAddInstruction(false) }
            )
        } else {
            guides.forEach { item ->
                VaultExpandableRecordCard(
                    icon = Icons.Rounded.MenuBook,
                    accent = MaterialTheme.colorScheme.primary,
                    title = item.title,
                    subtitle = "${item.category} · ${item.content.take(90)}",
                    primaryValue = "",
                    verificationStatus = item.verificationStatus,
                    lastVerifiedAt = item.lastVerifiedAt,
                    details = listOf(
                        "Topic" to item.category,
                        "Instructions" to item.content
                    ),
                    onEdit = { onEditInstruction(item) },
                    onDelete = { onDeleteInstruction(item) }
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        FintechSectionHeader(
            title = "Editable Emergency Checklist",
            subtitle = "${checklist.count { it.isCompleted }} of ${checklist.size} prepared",
            actionLabel = "+ Task",
            onAction = { onAddInstruction(true) }
        )
        if (checklist.isEmpty()) {
            FintechCard(contentPadding = 16.dp) {
                Text(
                    text = "Add actionable checklist tasks (e.g., \"Confirm Will location with spouse\", \"Notify HDFC Life claim desk\", \"Review home loan EMI auto-debit\").",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
            }
        } else {
            checklist.forEach { task ->
                FintechCard(contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(checked = task.isCompleted, onCheckedChange = { onToggleChecklist(task) })
                        Column(modifier = Modifier.weight(1f).clickable { onEditInstruction(task) }) {
                            Text(
                                text = task.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                            )
                            if (task.content.isNotBlank()) {
                                Text(task.content, style = MaterialTheme.typography.labelSmall, color = mc.mutedText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        IconButton(onClick = { onDeleteInstruction(task) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete task", tint = mc.mutedText, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VaultSecurityAccessSection(
    state: VaultUiState,
    onAddTrustedContact: () -> Unit,
    onEditTrustedContact: (VaultTrustedContact) -> Unit,
    onRevokeTrustedContact: (VaultTrustedContact) -> Unit,
    onDeleteTrustedContact: (VaultTrustedContact) -> Unit,
    onVerifiedTrustedPreview: (VaultTrustedContact) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onChangeAutoLockMinutes: (Int) -> Unit,
    onChangePasscode: () -> Unit,
    onExportEncryptedBackup: () -> Unit,
    onRestoreEncryptedBackup: () -> Unit,
    onWipeTempFiles: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    val biometricAvailable = remember { BiometricAuthHelper.isBiometricAvailable(context) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FintechSectionHeader(
            title = "Trusted Emergency Contacts",
            subtitle = "Controlled, owner-verified sharing — never automatic",
            actionLabel = "+ Add",
            onAction = onAddTrustedContact
        )
        VaultLegalNoticeCard(
            title = "Strict Safeguard Policy",
            body = "Confidential records are NEVER released automatically based on inactivity or an unverified report. Any trusted-contact view or PDF export requires explicit vault authentication and is logged below.",
            icon = Icons.Rounded.VerifiedUser
        )

        if (state.trustedContacts.isEmpty()) {
            VaultEmptyState(
                icon = Icons.Rounded.HowToReg,
                title = "No Trusted Contacts Yet",
                subtitle = "Designate a spouse, parent, or executor, choose which sections they may access, and revoke permission at any time.",
                actionLabel = "Add Trusted Contact",
                onAction = onAddTrustedContact
            )
        } else {
            state.trustedContacts.forEach { tc ->
                FintechCard(contentPadding = 16.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(tc.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("${tc.relationship} · ${tc.phone.ifBlank { tc.email }}", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (tc.isRevoked) mc.danger.copy(alpha = 0.16f) else mc.income.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (tc.isRevoked) "Revoked" else "Active",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (tc.isRevoked) mc.danger else mc.income,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Permitted scopes: ${tc.permittedScopes.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                    )
                    Text(
                        text = "Verification: ${tc.verificationRequirement}",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!tc.isRevoked) {
                            OutlinedButton(
                                onClick = { onVerifiedTrustedPreview(tc) },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Text("Log Preview", style = MaterialTheme.typography.labelMedium)
                            }
                            TextButton(
                                onClick = { onRevokeTrustedContact(tc) },
                                colors = ButtonDefaults.textButtonColors(contentColor = mc.danger),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Text("Revoke", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        TextButton(
                            onClick = { onEditTrustedContact(tc) },
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Text("Edit", style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(
                            onClick = { onDeleteTrustedContact(tc) },
                            colors = ButtonDefaults.textButtonColors(contentColor = mc.mutedText),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Text("Remove", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Vault Security Controls
        FintechSectionHeader(title = "Vault Security & Encrypted Backup")
        FintechCard(contentPadding = 16.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (biometricAvailable) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric Vault Unlock", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Require fingerprint/face alongside Vault Passcode", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                        }
                        Switch(checked = state.vaultBiometricEnabled, onCheckedChange = onToggleBiometric)
                    }
                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Automatic Session Lock", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(0 to "Immediate", 1 to "1 min", 3 to "3 min", 5 to "5 min", 10 to "10 min").forEach { (mins, lbl) ->
                            FilterChip(
                                selected = state.autoLockMinutes == mins,
                                onClick = { onChangeAutoLockMinutes(mins) },
                                label = { Text(lbl) }
                            )
                        }
                    }
                }

                HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onChangePasscode,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Change Passcode", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = onWipeTempFiles,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Wipe Temp Files", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onExportEncryptedBackup,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Encrypted Backup", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onRestoreEncryptedBackup,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Restore Backup", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Security Audit Log
        FintechSectionHeader(
            title = "Vault Audit Log",
            subtitle = "Latest ${state.auditLogs.size} security & record events"
        )
        FintechCard(contentPadding = 14.dp) {
            if (state.auditLogs.isEmpty()) {
                Text("No audit events recorded yet.", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.auditLogs.take(25).forEachIndexed { idx, log ->
                        if (idx > 0) HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.4f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(log.summary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text("${log.action} · ${log.actor}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            }
                            Text(
                                text = MoneyUtils.formatTimestampDmyTime(log.timestamp),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = mc.mutedText
                            )
                        }
                    }
                }
            }
        }
    }
}
