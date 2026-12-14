package com.example.vault.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.MoneyUtils
import com.example.ui.components.FintechSectionHeader
import com.example.ui.theme.LocalMoneyColors
import com.example.vault.data.*
import com.example.vault.security.VaultSecurityManager

@Composable
fun VaultMembersSection(
    state: VaultUiState,
    onAddMember: () -> Unit,
    onEditMember: (VaultMember) -> Unit,
    onDeleteMember: (VaultMember) -> Unit,
    onFilterByMember: (Long) -> Unit
) {
    val mc = LocalMoneyColors.current
    val q = state.searchQuery.trim().lowercase()
    val filtered = state.members.filter { m ->
        q.isEmpty() || m.fullName.lowercase().contains(q) || m.relationship.lowercase().contains(q)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FintechSectionHeader(
            title = "Family Member Profiles",
            subtitle = "${state.members.size} profile(s) · link every financial record to its holder",
            actionLabel = "+ Add",
            onAction = onAddMember
        )
        VaultLegalNoticeCard(
            title = "Consent & Authorisation",
            body = "Confirm you have explicit consent before entering another adult family member's personal financial details."
        )
        if (filtered.isEmpty()) {
            VaultEmptyState(
                icon = Icons.Rounded.Groups,
                title = "Add Your Family Profiles",
                subtitle = "Start with your own profile (Self), then add spouse, parents, or dependents so every bank, investment, policy, and document is cleanly organised.",
                actionLabel = "Add Family Member",
                onAction = onAddMember
            )
        } else {
            filtered.forEach { m ->
                val linkedCount = state.bankAccounts.count { it.memberId == m.id } +
                    state.investments.count { it.memberId == m.id } +
                    state.insurances.count { it.memberId == m.id } +
                    state.assets.count { it.memberId == m.id } +
                    state.liabilities.count { it.memberId == m.id }

                val idDisplay = if (m.idRefs.isBlank()) "" else if (state.revealSensitiveIds) m.idRefs else "Encrypted (tap Show IDs)"
                VaultExpandableRecordCard(
                    icon = Icons.Rounded.Person,
                    accent = MaterialTheme.colorScheme.primary,
                    title = m.fullName,
                    subtitle = "${m.relationship}${if (m.dateOfBirth.isNotBlank()) " · DOB ${MoneyUtils.formatDisplayDate(m.dateOfBirth)}" else ""} · $linkedCount record(s)",
                    primaryValue = "",
                    verificationStatus = m.verificationStatus,
                    lastVerifiedAt = m.lastVerifiedAt,
                    badgeLabel = if (m.relationship != "Self" && m.consentConfirmed) "Consent Recorded" else null,
                    details = listOf(
                        "Mobile" to m.mobile,
                        "Email" to m.email,
                        "Address" to m.address,
                        "Emergency Contact" to m.emergencyContact,
                        "ID References" to idDisplay,
                        "Photo" to if (m.photoFileName.isNotBlank()) "Encrypted photo attached" else "",
                        "Consent Note" to m.consentNote,
                        "Notes" to m.notes
                    ),
                    onEdit = { onEditMember(m) },
                    onDelete = { onDeleteMember(m) },
                    extraActions = {
                        OutlinedButton(
                            onClick = { onFilterByMember(m.id) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Text("View Records", style = MaterialTheme.typography.labelMedium)
                        }
                    },
                    modifier = Modifier.testTag("vault_member_card_${m.id}")
                )
            }
        }
    }
}

@Composable
fun VaultBanksSection(
    state: VaultUiState,
    onAddBank: () -> Unit,
    onEditBank: (VaultBankAccount) -> Unit,
    onDeleteBank: (VaultBankAccount) -> Unit,
    onManageNominees: (VaultBankAccount) -> Unit
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    val memberMap = remember(state.members) { state.members.associateBy { it.id } }
    val bankNomineesByRecord = remember(state.nominees) {
        state.nominees.filter { it.recordType == VaultNomineeRecordType.BANK }.groupBy { it.recordId }
    }
    var typeFilter by remember { mutableStateOf("All") }
    val q = state.searchQuery.trim().lowercase()

    val base = if (state.selectedMemberId == null) state.bankAccounts
    else state.bankAccounts.filter { it.memberId == state.selectedMemberId }

    val filtered = base.filter { b ->
        (typeFilter == "All" || b.accountType == typeFilter) &&
            (q.isEmpty() || b.bankName.lowercase().contains(q) || b.branch.lowercase().contains(q) ||
                b.nomineeName.lowercase().contains(q) || b.accountHolder.lowercase().contains(q))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FintechSectionHeader(
            title = "Bank Accounts, Deposits & Lockers",
            subtitle = "Total: ${MoneyUtils.displayMoney(state.summary.totalBankDeposits, state.currency, state.hideBalances)}",
            actionLabel = "+ Add",
            onAction = onAddBank
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (listOf("All") + VaultConstants.BANK_ACCOUNT_TYPES).forEach { t ->
                FilterChip(
                    selected = typeFilter == t,
                    onClick = { typeFilter = t },
                    label = { Text(t, maxLines = 1) }
                )
            }
        }

        if (filtered.isEmpty()) {
            VaultEmptyState(
                icon = Icons.Rounded.AccountBalance,
                title = "No Bank Records Yet",
                subtitle = "Record Savings, Salary, Current accounts, Fixed/Recurring Deposits, Joint Accounts, and Bank Lockers with nominee & IFSC details.",
                actionLabel = "Add Bank Account",
                onAction = onAddBank
            )
        } else {
            filtered.forEach { b ->
                val accNo = if (state.revealSensitiveIds && b.accountNumber.isNotBlank()) b.accountNumber
                else b.maskedAccountNumber.ifBlank { VaultSecurityManager.maskSensitiveNumber(b.accountNumber) }
                val holder = b.accountHolder.ifBlank { memberMap[b.memberId]?.fullName ?: "Family" }
                val safeUrl = VaultSecurityManager.sanitizeWebUrl(b.internetBankingUrl)
                val recNominees = bankNomineesByRecord[b.id].orEmpty()
                val activeNominees = recNominees.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE }
                val effectiveNomStatus = VaultNomineeValidator.deriveEffectiveStatus(recNominees, b.nomineeName)
                val nomineeSummary = when {
                    effectiveNomStatus == VaultNomineeStatus.NOT_APPLICABLE -> "Not Applicable"
                    activeNominees.isNotEmpty() -> activeNominees.joinToString(", ") { n ->
                        val rel = if (n.relationship.isNotBlank()) " (${n.relationship})" else ""
                        "${n.fullName}$rel · ${n.allocationPercent.toInt()}%"
                    }
                    b.nomineeName.isNotBlank() -> "${b.nomineeName}${if (b.nomineeRelationship.isNotBlank()) " (${b.nomineeRelationship})" else ""}"
                    else -> "Missing — tap + Add Nominee"
                }

                val isDeposit = b.accountType.contains("Deposit", ignoreCase = true)
                val effectiveDisplayVal = when {
                    b.approxBalance > 0.0 -> b.approxBalance
                    b.investmentAmount > 0.0 -> b.investmentAmount
                    else -> 0.0
                }
                val depositSubtitlePart = if (isDeposit && b.maturityAmount > 0.0) {
                    " · Matures ${MoneyUtils.displayMoney(b.maturityAmount, state.currency, state.hideBalances, compact = true)}"
                } else ""
                val expectedGainStr = if (isDeposit && b.investmentAmount > 0.0 && b.maturityAmount > b.investmentAmount) {
                    "+${MoneyUtils.displayMoney(MoneyUtils.subMoney(b.maturityAmount, b.investmentAmount), state.currency, state.hideBalances)}"
                } else ""

                VaultExpandableRecordCard(
                    icon = Icons.Rounded.AccountBalance,
                    accent = MaterialTheme.colorScheme.primary,
                    title = "${b.bankName} · ${b.accountType}",
                    subtitle = "$holder${if (accNo.isNotBlank()) " · $accNo" else ""}${if (b.branch.isNotBlank()) " · ${b.branch}" else ""}$depositSubtitlePart",
                    primaryValue = MoneyUtils.displayMoney(effectiveDisplayVal, state.currency, state.hideBalances),
                    verificationStatus = b.verificationStatus,
                    lastVerifiedAt = b.lastVerifiedAt,
                    missingNominee = effectiveNomStatus == VaultNomineeStatus.MISSING,
                    badgeLabel = if (b.linkedExpenseAccountId != null) "Live Synced" else null,
                    details = listOf(
                        "Account Holder" to holder,
                        "Account Number" to accNo,
                        "IFSC Code" to b.ifsc,
                        "Branch" to b.branch,
                        "Joint Holder" to b.jointHolder,
                        "Investment Amount" to if (isDeposit && b.investmentAmount > 0.0) MoneyUtils.displayMoney(b.investmentAmount, state.currency, state.hideBalances) else "",
                        "Maturity Amount" to if (isDeposit && b.maturityAmount > 0.0) MoneyUtils.displayMoney(b.maturityAmount, state.currency, state.hideBalances) else "",
                        "Expected Interest Gain" to expectedGainStr,
                        "Maturity Date" to MoneyUtils.formatDisplayDate(b.maturityDate),
                        "Nominee" to nomineeSummary,
                        "Nominee Contact" to b.nomineeContact,
                        "Nominee Verified" to MoneyUtils.formatDisplayDate(b.nomineeVerifiedDate),
                        "Branch Contact" to b.branchContact,
                        "Net Banking Portal" to b.internetBankingUrl,
                        "Notes" to b.notes
                    ),
                    onEdit = { onEditBank(b) },
                    onDelete = { onDeleteBank(b) },
                    extraActions = {
                        VaultNomineeQuickActionButton(
                            isMissing = effectiveNomStatus == VaultNomineeStatus.MISSING,
                            nomineeCount = activeNominees.size,
                            isNotApplicable = effectiveNomStatus == VaultNomineeStatus.NOT_APPLICABLE,
                            onClick = { onManageNominees(b) },
                            testTag = "vault_bank_nominees_btn_${b.id}"
                        )
                        if (safeUrl != null) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Icon(Icons.Rounded.Public, contentDescription = "Open bank portal", modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Portal", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    },
                    modifier = Modifier.testTag("vault_bank_card_${b.id}")
                )
            }
        }
    }
}

@Composable
fun VaultInvestmentsSection(
    state: VaultUiState,
    onAddInvestment: () -> Unit,
    onEditInvestment: (VaultInvestment) -> Unit,
    onDeleteInvestment: (VaultInvestment) -> Unit,
    onManageNominees: (VaultInvestment) -> Unit
) {
    val mc = LocalMoneyColors.current
    val memberMap = remember(state.members) { state.members.associateBy { it.id } }
    val invNomineesByRecord = remember(state.nominees) {
        state.nominees.filter { it.recordType == VaultNomineeRecordType.INVESTMENT }.groupBy { it.recordId }
    }
    var catFilter by remember { mutableStateOf("All") }
    val q = state.searchQuery.trim().lowercase()

    val base = if (state.selectedMemberId == null) state.investments
    else state.investments.filter { it.memberId == state.selectedMemberId }

    val filtered = base.filter { inv ->
        (catFilter == "All" || inv.category == catFilter) &&
            (q.isEmpty() || inv.institutionName.lowercase().contains(q) ||
                inv.schemeOrPortfolioName.lowercase().contains(q) || inv.category.lowercase().contains(q) ||
                inv.nomineeName.lowercase().contains(q))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FintechSectionHeader(
            title = "Investments & Retirement",
            subtitle = "Total: ${MoneyUtils.displayMoney(state.summary.totalInvestments, state.currency, state.hideBalances)} · ${state.summary.retirementAccountCount} retirement",
            actionLabel = "+ Add",
            onAction = onAddInvestment
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (listOf("All") + state.allInvestmentCategories).forEach { cat ->
                FilterChip(
                    selected = catFilter == cat,
                    onClick = { catFilter = cat },
                    label = { Text(cat, maxLines = 1) }
                )
            }
        }

        if (filtered.isEmpty()) {
            VaultEmptyState(
                icon = Icons.Rounded.TrendingUp,
                title = "No Investments Recorded",
                subtitle = "Organise Mutual Funds, Demat & Shares, EPF, NPS, PPF, Sovereign Gold Bonds, ETFs, and Gold with folio/UAN/PRAN and nominee tracking.",
                actionLabel = "Add Investment",
                onAction = onAddInvestment
            )
        } else {
            filtered.forEach { inv ->
                val ref = if (state.revealSensitiveIds && inv.accountOrFolio.isNotBlank()) inv.accountOrFolio
                else inv.maskedAccountOrFolio.ifBlank { VaultSecurityManager.maskSensitiveNumber(inv.accountOrFolio) }
                val secId = if (inv.secondaryId.isBlank()) "" else if (state.revealSensitiveIds) inv.secondaryId else VaultSecurityManager.maskSensitiveNumber(inv.secondaryId)
                val holder = inv.holderName.ifBlank { memberMap[inv.memberId]?.fullName ?: "Family" }
                val recNominees = invNomineesByRecord[inv.id].orEmpty()
                val activeNominees = recNominees.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE }
                val effectiveNomStatus = VaultNomineeValidator.deriveEffectiveStatus(recNominees, inv.nomineeName)
                val nomineeSummary = when {
                    effectiveNomStatus == VaultNomineeStatus.NOT_APPLICABLE -> "Not Applicable"
                    activeNominees.isNotEmpty() -> activeNominees.joinToString(", ") { n ->
                        val rel = if (n.relationship.isNotBlank()) " (${n.relationship})" else ""
                        "${n.fullName}$rel · ${n.allocationPercent.toInt()}%"
                    }
                    inv.nomineeName.isNotBlank() -> "${inv.nomineeName}${if (inv.nomineeRelationship.isNotBlank()) " (${inv.nomineeRelationship})" else ""}"
                    else -> "Missing — tap + Add Nominee"
                }

                val (idLabel, secLabel) = when (inv.category) {
                    "Mutual Funds" -> "Folio Number" to "Reference"
                    "Demat & Shares" -> "Demat A/C No." to "Client ID"
                    "EPF" -> "UAN" to "Member ID"
                    "NPS" -> "PRAN" to "POP Details"
                    "PPF" -> "PPF Account No." to "Branch / PO"
                    else -> "Account / Ref" to "Secondary ID"
                }

                VaultExpandableRecordCard(
                    icon = Icons.Rounded.TrendingUp,
                    accent = mc.income,
                    title = "${inv.institutionName}${if (inv.schemeOrPortfolioName.isNotBlank()) " · ${inv.schemeOrPortfolioName}" else ""}",
                    subtitle = "${inv.category} · $holder${if (ref.isNotBlank()) " · $ref" else ""}",
                    primaryValue = MoneyUtils.displayMoney(inv.approxValue, state.currency, state.hideBalances),
                    verificationStatus = inv.verificationStatus,
                    lastVerifiedAt = inv.lastVerifiedAt,
                    missingNominee = effectiveNomStatus == VaultNomineeStatus.MISSING,
                    details = listOf(
                        "Category" to inv.category,
                        "Holder" to holder,
                        "Joint Holder" to inv.jointHolder,
                        idLabel to ref,
                        secLabel to secId,
                        "Nominee" to nomineeSummary,
                        "Nominee Contact" to inv.nomineeContact,
                        "Nominee Verified" to MoneyUtils.formatDisplayDate(inv.nomineeVerifiedDate),
                        "Statement Date" to MoneyUtils.formatDisplayDate(inv.statementDate),
                        "Maturity Date" to MoneyUtils.formatDisplayDate(inv.maturityDate),
                        "Support / HR Contact" to inv.supportContact,
                        "Notes" to inv.notes
                    ),
                    onEdit = { onEditInvestment(inv) },
                    onDelete = { onDeleteInvestment(inv) },
                    extraActions = {
                        VaultNomineeQuickActionButton(
                            isMissing = effectiveNomStatus == VaultNomineeStatus.MISSING,
                            nomineeCount = activeNominees.size,
                            isNotApplicable = effectiveNomStatus == VaultNomineeStatus.NOT_APPLICABLE,
                            onClick = { onManageNominees(inv) },
                            testTag = "vault_inv_nominees_btn_${inv.id}"
                        )
                    },
                    modifier = Modifier.testTag("vault_inv_card_${inv.id}")
                )
            }
        }
    }
}

@Composable
fun VaultInsuranceSection(
    state: VaultUiState,
    onAddInsurance: () -> Unit,
    onEditInsurance: (VaultInsurance) -> Unit,
    onDeleteInsurance: (VaultInsurance) -> Unit,
    onManageNominees: (VaultInsurance) -> Unit
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    val memberMap = remember(state.members) { state.members.associateBy { it.id } }
    val insNomineesByRecord = remember(state.nominees) {
        state.nominees.filter { it.recordType == VaultNomineeRecordType.INSURANCE }.groupBy { it.recordId }
    }
    var sectionFilter by remember { mutableStateOf("All") }
    val q = state.searchQuery.trim().lowercase()

    val base = if (state.selectedMemberId == null) state.insurances
    else state.insurances.filter { it.memberId == state.selectedMemberId }

    val filtered = base.filter { ins ->
        (sectionFilter == "All" || ins.section == sectionFilter) &&
            (q.isEmpty() || ins.insurer.lowercase().contains(q) || ins.section.lowercase().contains(q) ||
                ins.nomineeName.lowercase().contains(q) || ins.lifeAssuredOrMembers.lowercase().contains(q))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FintechSectionHeader(
            title = "Insurance Policies",
            subtitle = "Total Cover: ${MoneyUtils.displayMoney(state.summary.totalInsuranceCoverage, state.currency, state.hideBalances, compact = true)}",
            actionLabel = "+ Add",
            onAction = onAddInsurance
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (listOf("All") + VaultConstants.INSURANCE_SECTIONS).forEach { s ->
                FilterChip(
                    selected = sectionFilter == s,
                    onClick = { sectionFilter = s },
                    label = { Text(s, maxLines = 1) }
                )
            }
        }

        if (filtered.isEmpty()) {
            VaultEmptyState(
                icon = Icons.Rounded.HealthAndSafety,
                title = "No Insurance Policies Recorded",
                subtitle = "Keep Term Life, Health (Individual/Family Floater), Vehicle, Home, and Accident policies with claim helplines, TPA, and nominees.",
                actionLabel = "Add Insurance Policy",
                onAction = onAddInsurance
            )
        } else {
            filtered.forEach { ins ->
                val polNo = if (state.revealSensitiveIds && ins.policyNumber.isNotBlank()) ins.policyNumber
                else ins.maskedPolicyNumber.ifBlank { VaultSecurityManager.maskSensitiveNumber(ins.policyNumber) }
                val holder = ins.policyholder.ifBlank { memberMap[ins.memberId]?.fullName ?: "Family" }
                val recNominees = insNomineesByRecord[ins.id].orEmpty()
                val activeNominees = recNominees.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE }
                val effectiveNomStatus = VaultNomineeValidator.deriveEffectiveStatus(recNominees, ins.nomineeName)
                val nomineeSummary = when {
                    effectiveNomStatus == VaultNomineeStatus.NOT_APPLICABLE -> "Not Applicable"
                    activeNominees.isNotEmpty() -> activeNominees.joinToString(", ") { n ->
                        val rel = if (n.relationship.isNotBlank()) " (${n.relationship})" else ""
                        "${n.fullName}$rel · ${n.allocationPercent.toInt()}%"
                    }
                    ins.nomineeName.isNotBlank() -> "${ins.nomineeName}${if (ins.nomineeRelationship.isNotBlank()) " (${ins.nomineeRelationship})" else ""}"
                    else -> "Missing — tap + Add Nominee"
                }

                VaultExpandableRecordCard(
                    icon = if (ins.section == "Health") Icons.Rounded.MedicalServices else Icons.Rounded.HealthAndSafety,
                    accent = if (ins.section == "Health") mc.income else MaterialTheme.colorScheme.primary,
                    title = "${ins.insurer} · ${ins.section}",
                    subtitle = "${ins.planType}${if (polNo.isNotBlank()) " · $polNo" else ""} · Premium ${MoneyUtils.displayMoney(ins.premiumAmount, state.currency, state.hideBalances)}/${ins.premiumFrequency}",
                    primaryValue = MoneyUtils.displayMoney(ins.sumAssured, state.currency, state.hideBalances, compact = true),
                    verificationStatus = ins.verificationStatus,
                    lastVerifiedAt = ins.lastVerifiedAt,
                    missingNominee = effectiveNomStatus == VaultNomineeStatus.MISSING,
                    badgeLabel = if (ins.isFromExpenseManager) "From Expense Manager" else null,
                    details = listOf(
                        "Policyholder" to holder,
                        "Life Assured / Members" to ins.lifeAssuredOrMembers,
                        "Policy Number" to polNo,
                        "Sum Assured" to MoneyUtils.displayMoney(ins.sumAssured, state.currency, state.hideBalances),
                        "Premium" to "${MoneyUtils.displayMoney(ins.premiumAmount, state.currency, state.hideBalances)} (${ins.premiumFrequency})",
                        "Commencement" to MoneyUtils.formatDisplayDate(ins.commencementDate),
                        "Next Due / Renewal" to MoneyUtils.formatDisplayDate(ins.nextPremiumDueDate),
                        "Policy Expiry" to MoneyUtils.formatDisplayDate(ins.policyExpiryDate),
                        "Nominee" to nomineeSummary,
                        "Nominee Verified" to MoneyUtils.formatDisplayDate(ins.nomineeVerifiedDate),
                        "Beneficiary Details" to ins.beneficiaryDetails,
                        "Cashless Network / TPA" to ins.cashlessNetworkOrTpa,
                        "Agent Contact" to ins.agentContact,
                        "Claim Helpline" to ins.claimHelpline,
                        "Notes" to ins.notes
                    ),
                    onEdit = { onEditInsurance(ins) },
                    onDelete = if (ins.isFromExpenseManager) null else { { onDeleteInsurance(ins) } },
                    extraActions = {
                        VaultNomineeQuickActionButton(
                            isMissing = effectiveNomStatus == VaultNomineeStatus.MISSING,
                            nomineeCount = activeNominees.size,
                            isNotApplicable = effectiveNomStatus == VaultNomineeStatus.NOT_APPLICABLE,
                            onClick = { onManageNominees(ins) },
                            testTag = "vault_ins_nominees_btn_${ins.id}"
                        )
                        if (ins.claimHelpline.any(Char::isDigit)) {
                            OutlinedButton(
                                onClick = {
                                    val digits = ins.claimHelpline.filter { it.isDigit() || it == '+' }
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Icon(Icons.Rounded.Phone, contentDescription = "Call claim helpline", modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Helpline", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    },
                    modifier = Modifier.testTag("vault_ins_card_${ins.id}")
                )
            }
        }
    }
}

@Composable
internal fun VaultNomineeQuickActionButton(
    isMissing: Boolean,
    nomineeCount: Int,
    isNotApplicable: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val mc = LocalMoneyColors.current
    if (isMissing) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = mc.danger),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier
                .heightIn(min = 40.dp)
                .testTag(testTag)
        ) {
            Icon(Icons.Rounded.PersonAdd, contentDescription = "Add nominee", modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("+ Add Nominee", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier
                .heightIn(min = 40.dp)
                .testTag(testTag)
        ) {
            Icon(Icons.Rounded.People, contentDescription = "Manage nominees", modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            val label = when {
                isNotApplicable -> "Nominee N/A"
                nomineeCount > 0 -> "Nominees ($nomineeCount)"
                else -> "Nominees"
            }
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}
