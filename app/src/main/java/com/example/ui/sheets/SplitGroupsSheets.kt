package com.example.ui.sheets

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SplitExpenseEntity
import com.example.data.SplitGroupEntity
import com.example.domain.ComputedSplitShare
import com.example.domain.MoneyUtils
import com.example.domain.SplitGroupEngine
import com.example.domain.SplitGroupType
import com.example.domain.SplitLineItem
import com.example.domain.SplitMode
import com.example.domain.SuggestedSettlementTransfer
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import kotlin.math.abs

@Composable
fun EditSplitGroupSheetContent(
    existing: SplitGroupEntity?,
    onSave: (Long?, String, String, List<String>) -> Unit,
    onDeleteGroup: ((Long) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var groupType by remember(existing) {
        mutableStateOf(SplitGroupType.fromCode(existing?.groupType))
    }
    var members by remember(existing) {
        mutableStateOf(
            if (existing != null) SplitGroupEngine.parseMembersCsv(existing.membersCsv, existing.selfMemberName)
            else listOf("Me")
        )
    }
    var newMemberText by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var armedDelete by remember { mutableStateOf(false) }

    Text(
        text = if (existing == null) "New Split Group" else "Edit Split Group",
        style = MaterialTheme.typography.headlineSmall
    )
    Text(
        text = "Share trip or household expenses — your share counts toward your budget while friends' shares stay excluded.",
        style = MaterialTheme.typography.bodySmall,
        color = mc.mutedText
    )

    MoneyTextField(
        value = name,
        onValueChange = { name = it; err = "" },
        label = "Group name",
        placeholder = "e.g. Goa Trip 2026, Flat 4B"
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SplitGroupType.entries.forEach { t ->
            PillChip(
                label = t.label,
                selected = groupType == t,
                onClick = { groupType = t }
            )
        }
    }

    Text(
        text = "Members",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        members.forEach { member ->
            val isSelf = member.equals("Me", ignoreCase = true)
            Surface(
                shape = CircleShape,
                color = if (isSelf) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else mc.surfacePill,
                border = BorderStroke(1.dp, mc.dividerLine)
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = if (isSelf) 12.dp else 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = member,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    if (!isSelf) {
                        IconButton(
                            onClick = { members = members.filterNot { it == member } },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove $member",
                                modifier = Modifier.size(16.dp),
                                tint = mc.mutedText
                            )
                        }
                    }
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.weight(1f)) {
            MoneyTextField(
                value = newMemberText,
                onValueChange = { newMemberText = it; err = "" },
                label = "Add person",
                placeholder = "Name (e.g. Asha)"
            )
        }
        FilledTonalButton(
            onClick = {
                val trimmed = newMemberText.trim().replace(",", "")
                if (trimmed.isNotEmpty() && members.none { it.equals(trimmed, ignoreCase = true) }) {
                    members = members + trimmed
                    newMemberText = ""
                }
            },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("split_group_add_member_btn")
        ) {
            Text("+ Add", fontWeight = FontWeight.Bold)
        }
    }

    if (err.isNotEmpty()) {
        Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }

    PrimaryActionButton(
        text = if (existing == null) "Create Group" else "Save Changes",
        onClick = {
            if (name.isBlank()) {
                err = "Enter a group name."
            } else if (members.size < 2) {
                err = "Add at least one other person to split expenses with."
            } else {
                onSave(existing?.id, name.trim(), groupType.code, members)
            }
        },
        modifier = Modifier.testTag("split_group_save_btn")
    )

    if (existing != null && onDeleteGroup != null) {
        TextButton(
            onClick = {
                if (armedDelete) onDeleteGroup(existing.id) else armedDelete = true
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Text(
                text = if (armedDelete) "Tap again to delete group & linked entries" else "Delete Group",
                color = mc.danger,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    TextButton(
        onClick = onDismiss,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        Text("Cancel", color = mc.mutedText)
    }
}

@Composable
fun SplitGroupDetailSheetContent(
    group: SplitGroupEntity,
    uiState: ExpenseUiState,
    onAddExpense: (
        group: SplitGroupEntity,
        title: String,
        totalAmount: Double,
        category: String,
        dateYmd: String,
        paidByMember: String,
        splitMode: SplitMode,
        shares: List<ComputedSplitShare>,
        accountKey: String
    ) -> Unit,
    onRecordSettlement: (
        group: SplitGroupEntity,
        fromMember: String,
        toMember: String,
        amount: Double,
        dateYmd: String,
        accountKey: String
    ) -> Unit,
    onDeleteExpense: (SplitExpenseEntity) -> Unit,
    onEditGroup: () -> Unit,
    onExportPdf: () -> Unit,
    onClose: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val summary = remember(group, uiState.splitExpenses, uiState.splitShares) {
        SplitGroupEngine.summarizeGroup(group, uiState.splitExpenses, uiState.splitShares)
    }
    val groupExpenses = remember(group.id, uiState.splitExpenses) {
        uiState.splitExpenses.filter { it.groupId == group.id }
            .sortedWith(compareByDescending<SplitExpenseEntity> { it.dateYmd }.thenByDescending { it.id })
    }
    val sharesByExp = remember(group.id, uiState.splitShares) {
        uiState.splitShares.filter { it.groupId == group.id }.groupBy { it.expenseId }
    }

    var showAddForm by remember { mutableStateOf(false) }
    var settlingTransfer by remember { mutableStateOf<SuggestedSettlementTransfer?>(null) }

    // Header
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.name,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${SplitGroupType.fromCode(group.groupType).label} · ${summary.members.size} members",
                style = MaterialTheme.typography.bodySmall,
                color = mc.mutedText
            )
        }
        IconButton(
            onClick = onEditGroup,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(Icons.Rounded.Edit, contentDescription = "Edit split group")
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(Icons.Rounded.Close, contentDescription = "Close")
        }
    }

    // Group Accounting Overview Card
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = mc.surfacePill,
        border = BorderStroke(1.dp, mc.dividerLine)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Total group spend", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                    Text(
                        text = MoneyUtils.displayMoney(summary.totalGroupSpend, uiState.currency, uiState.hideBalances),
                        style = MoneyTextStyles.rowAmount.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Your balance", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                    val netText = when {
                        summary.myNetBalance > 0.005 -> "Owed ${MoneyUtils.displayMoney(summary.myNetBalance, uiState.currency, uiState.hideBalances)}"
                        summary.myNetBalance < -0.005 -> "Owe ${MoneyUtils.displayMoney(-summary.myNetBalance, uiState.currency, uiState.hideBalances)}"
                        else -> "Settled"
                    }
                    Text(
                        text = netText,
                        style = MoneyTextStyles.rowAmount.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                        color = when {
                            summary.myNetBalance > 0.005 -> mc.income
                            summary.myNetBalance < -0.005 -> mc.danger
                            else -> mc.mutedText
                        }
                    )
                }
            }
            HorizontalDivider(color = mc.dividerLine)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "My spending share: ${MoneyUtils.displayMoney(summary.myTotalConsumptionShare, uiState.currency, uiState.hideBalances)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Friends (excl.): ${MoneyUtils.displayMoney(summary.friendsShareTotal, uiState.currency, uiState.hideBalances)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = mc.mutedText
                )
            }
        }
    }

    // Action Row: + Add Expense / Export Settlement PDF
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = { showAddForm = !showAddForm; settlingTransfer = null },
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("split_add_expense_toggle_btn"),
            shape = CircleShape
        ) {
            Icon(
                imageVector = if (showAddForm) Icons.Rounded.Close else Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (showAddForm) "Hide Form" else "Add Expense", fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = onExportPdf,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("split_export_pdf_btn"),
            shape = CircleShape
        ) {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Settlement PDF", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    if (showAddForm) {
        AddSplitExpenseInlineCard(
            group = group,
            members = summary.members,
            uiState = uiState,
            onSave = { title, total, cat, dateYmd, paidBy, mode, shares, accKey ->
                onAddExpense(group, title, total, cat, dateYmd, paidBy, mode, shares, accKey)
                showAddForm = false
            }
        )
    }

    // Minimum Settle-Up Plan
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "SETTLE UP (${summary.suggestedTransfers.size} ${if (summary.suggestedTransfers.size == 1) "transfer" else "transfers"})",
            style = MoneyTextStyles.sectionOverline,
            color = mc.mutedText
        )
        if (summary.suggestedTransfers.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = mc.income.copy(alpha = 0.12f)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = mc.income, modifier = Modifier.size(18.dp))
                    Text("All settled up in ${group.name}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = mc.income)
                }
            }
        } else {
            summary.suggestedTransfers.forEachIndexed { idx, transfer ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("split_transfer_row_$idx"),
                    shape = RoundedCornerShape(16.dp),
                    color = mc.surfacePill,
                    border = BorderStroke(1.dp, mc.dividerLine)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${transfer.fromMember} -> ${transfer.toMember}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = MoneyUtils.displayMoney(transfer.amount, uiState.currency, uiState.hideBalances),
                                style = MoneyTextStyles.rowAmount,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        FilledTonalButton(
                            onClick = { settlingTransfer = transfer },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("split_settle_up_btn_$idx")
                        ) {
                            Text("Settle Up", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    settlingTransfer?.let { transfer ->
        SettleUpConfirmCard(
            group = group,
            transfer = transfer,
            uiState = uiState,
            onConfirm = { amt, dateYmd, accKey ->
                onRecordSettlement(group, transfer.fromMember, transfer.toMember, amt, dateYmd, accKey)
                settlingTransfer = null
            },
            onCancel = { settlingTransfer = null }
        )
    }

    // Member Balances
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("MEMBER BALANCES", style = MoneyTextStyles.sectionOverline, color = mc.mutedText)
        summary.memberBalances.forEach { mb ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(mb.memberName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Paid ${MoneyUtils.displayMoney(mb.totalPaid, uiState.currency, uiState.hideBalances)} · Share ${MoneyUtils.displayMoney(mb.fairShare, uiState.currency, uiState.hideBalances)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = mc.mutedText
                    )
                }
                Text(
                    text = when {
                        mb.netBalance > 0.005 -> "+${MoneyUtils.displayMoney(mb.netBalance, uiState.currency, uiState.hideBalances)}"
                        mb.netBalance < -0.005 -> "-${MoneyUtils.displayMoney(-mb.netBalance, uiState.currency, uiState.hideBalances)}"
                        else -> "Settled"
                    },
                    style = MoneyTextStyles.rowAmount,
                    color = when {
                        mb.netBalance > 0.005 -> mc.income
                        mb.netBalance < -0.005 -> mc.danger
                        else -> mc.mutedText
                    }
                )
            }
        }
    }

    // Expenses & Settlements History
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("ENTRIES (${groupExpenses.size})", style = MoneyTextStyles.sectionOverline, color = mc.mutedText)
        if (groupExpenses.isEmpty()) {
            Text(
                text = "No shared expenses added yet. Tap Add Expense to get started.",
                style = MaterialTheme.typography.bodySmall,
                color = mc.mutedText
            )
        } else {
            groupExpenses.forEach { exp ->
                val isSettlement = exp.splitMode.equals(SplitMode.SETTLEMENT.code, ignoreCase = true)
                val expShares = sharesByExp[exp.id].orEmpty()
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = mc.surfacePill
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = exp.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isSettlement) {
                                    "${MoneyUtils.formatDisplayDate(exp.dateYmd)} · Settlement"
                                } else {
                                    "${MoneyUtils.formatDisplayDate(exp.dateYmd)} · Paid by ${exp.paidByMember} · ${SplitMode.fromCode(exp.splitMode).label}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                            if (!isSettlement && expShares.isNotEmpty()) {
                                Text(
                                    text = expShares.joinToString(" · ") { "${it.memberName}: ${MoneyUtils.displayMoney(it.shareAmount, uiState.currency, uiState.hideBalances)}" },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = mc.mutedText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = MoneyUtils.displayMoney(exp.totalAmount, uiState.currency, uiState.hideBalances),
                            style = MoneyTextStyles.rowAmount,
                            color = if (isSettlement) mc.income else MaterialTheme.colorScheme.onSurface
                        )
                        IconButton(
                            onClick = { onDeleteExpense(exp) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete ${exp.title}",
                                tint = mc.danger,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettleUpConfirmCard(
    group: SplitGroupEntity,
    transfer: SuggestedSettlementTransfer,
    uiState: ExpenseUiState,
    onConfirm: (Double, String, String) -> Unit,
    onCancel: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val selfName = group.selfMemberName.trim().ifBlank { "Me" }
    val involvesSelf = transfer.fromMember.equals(selfName, ignoreCase = true) ||
        transfer.toMember.equals(selfName, ignoreCase = true)
    val bankOpts = uiState.bankAccountOptionsOnly()

    var amtText by remember(transfer) { mutableStateOf(transfer.amount.toString()) }
    var dateYmd by remember { mutableStateOf(MoneyUtils.todayYmd()) }
    var selectedAccount by remember(transfer) {
        mutableStateOf(if (involvesSelf) (bankOpts.firstOrNull()?.key ?: "") else "")
    }
    var err by remember { mutableStateOf("") }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Settle ${transfer.fromMember} -> ${transfer.toMember}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            MoneyTextField(
                value = amtText,
                onValueChange = { amtText = it; err = "" },
                label = "Settlement amount",
                keyboardType = KeyboardType.Decimal
            )
            DatePickerField(
                label = "Settlement date",
                dateYmd = dateYmd,
                onDateSelected = { dateYmd = it }
            )
            if (involvesSelf) {
                Text(
                    text = if (transfer.toMember.equals(selfName, ignoreCase = true)) {
                        "Deposit reimbursement into:"
                    } else {
                        "Pay settlement from:"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PillChip(
                        label = "Track only",
                        selected = selectedAccount.isEmpty(),
                        onClick = { selectedAccount = "" }
                    )
                    bankOpts.forEach { opt ->
                        PillChip(
                            label = opt.label,
                            selected = selectedAccount == opt.key,
                            onClick = { selectedAccount = opt.key }
                        )
                    }
                }
            }
            if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val v = MoneyUtils.parseDecimalInput(amtText)
                        if (v == null || v <= 0.0) err = "Enter a valid positive amount"
                        else onConfirm(v, dateYmd, selectedAccount)
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("split_settle_confirm_btn")
                ) {
                    Text("Confirm", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun AddSplitExpenseInlineCard(
    group: SplitGroupEntity,
    members: List<String>,
    uiState: ExpenseUiState,
    onSave: (
        title: String,
        totalAmount: Double,
        category: String,
        dateYmd: String,
        paidByMember: String,
        splitMode: SplitMode,
        shares: List<ComputedSplitShare>,
        accountKey: String
    ) -> Unit
) {
    val mc = LocalMoneyColors.current
    val selfName = group.selfMemberName.trim().ifBlank { "Me" }
    val allAccOpts = uiState.accountOptions()

    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(uiState.categories.firstOrNull { !it.name.equals("Income", true) }?.name ?: "Food") }
    var dateYmd by remember { mutableStateOf(MoneyUtils.todayYmd()) }
    var paidBy by remember { mutableStateOf(selfName) }
    var accountKey by remember { mutableStateOf(allAccOpts.firstOrNull()?.key ?: "") }
    var splitMode by remember { mutableStateOf(SplitMode.EQUAL) }

    var equalParticipants by remember(members) { mutableStateOf(members) }
    val pctInputs = remember(members) {
        mutableStateMapOf<String, String>().apply {
            val even = if (members.isNotEmpty()) MoneyUtils.round2(100.0 / members.size) else 100.0
            members.forEachIndexed { idx, m ->
                this[m] = if (idx == 0 && members.isNotEmpty()) {
                    MoneyUtils.round2(100.0 - even * (members.size - 1)).toString()
                } else even.toString()
            }
        }
    }
    val exactInputs = remember(members) {
        mutableStateMapOf<String, String>().apply { members.forEach { this[it] = "" } }
    }
    var itemRows by remember(members) {
        mutableStateOf(listOf(Triple("", "", members)))
    }
    var err by remember { mutableStateOf("") }

    val parsedAmount = MoneyUtils.parseDecimalInput(amountText)?.coerceAtLeast(0.0) ?: 0.0

    val previewSharesResult: Result<List<ComputedSplitShare>> = remember(
        splitMode, parsedAmount, equalParticipants, pctInputs.toMap(), exactInputs.toMap(), itemRows, paidBy
    ) {
        when (splitMode) {
            SplitMode.EQUAL -> {
                if (parsedAmount <= 0.005 || equalParticipants.isEmpty()) {
                    Result.failure(IllegalArgumentException("Enter amount & select members"))
                } else {
                    Result.success(SplitGroupEngine.computeEqualSplit(parsedAmount, equalParticipants, paidBy))
                }
            }
            SplitMode.PERCENT -> SplitGroupEngine.computePercentSplit(
                parsedAmount,
                members.associateWith { m -> MoneyUtils.parseDecimalInput(pctInputs[m].orEmpty()) ?: 0.0 }
            )
            SplitMode.EXACT -> SplitGroupEngine.computeExactSplit(
                parsedAmount,
                members.associateWith { m -> MoneyUtils.parseDecimalInput(exactInputs[m].orEmpty()) ?: 0.0 }
            )
            SplitMode.ITEMIZED -> {
                val items = itemRows.mapNotNull { (lbl, amtStr, sharedBy) ->
                    val amt = MoneyUtils.parseDecimalInput(amtStr) ?: 0.0
                    if (amt > 0.005 && sharedBy.isNotEmpty()) SplitLineItem(lbl.ifBlank { "Item" }, amt, sharedBy) else null
                }
                SplitGroupEngine.computeItemizedSplit(items)
            }
            SplitMode.SETTLEMENT -> Result.failure(IllegalArgumentException("Invalid"))
        }
    }

    val effectiveTotal = if (splitMode == SplitMode.ITEMIZED) {
        MoneyUtils.round2(previewSharesResult.getOrNull()?.sumOf { it.shareAmount } ?: 0.0)
    } else parsedAmount

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = mc.cardBackground,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Add Split Expense", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            MoneyTextField(
                value = title,
                onValueChange = { title = it; err = "" },
                label = "Description",
                placeholder = "e.g. Beach shack dinner, Hotel, WiFi bill"
            )
            if (splitMode != SplitMode.ITEMIZED) {
                MoneyTextField(
                    value = amountText,
                    onValueChange = { amountText = it; err = "" },
                    label = "Total amount",
                    keyboardType = KeyboardType.Decimal
                )
            }
            DatePickerField(
                label = "Expense date",
                dateYmd = dateYmd,
                onDateSelected = { dateYmd = it }
            )

            // Category chips
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                uiState.categories.filter { !it.name.equals("Income", true) }.forEach { cat ->
                    PillChip(
                        label = "${cat.emoji} ${cat.name}",
                        selected = category == cat.name,
                        onClick = { category = cat.name }
                    )
                }
            }

            // Paid by
            Text("Paid by", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                members.forEach { m ->
                    PillChip(
                        label = m,
                        selected = paidBy.equals(m, ignoreCase = true),
                        onClick = { paidBy = m }
                    )
                }
            }

            if (paidBy.equals(selfName, ignoreCase = true)) {
                Text("Paid from account / card", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PillChip(
                        label = "Track only",
                        selected = accountKey.isEmpty(),
                        onClick = { accountKey = "" }
                    )
                    allAccOpts.forEach { opt ->
                        PillChip(
                            label = opt.label,
                            selected = accountKey == opt.key,
                            onClick = { accountKey = opt.key }
                        )
                    }
                }
            }

            // Split mode selector
            Text("Split method", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(SplitMode.EQUAL, SplitMode.PERCENT, SplitMode.EXACT, SplitMode.ITEMIZED).forEach { mode ->
                    PillChip(
                        label = mode.label,
                        selected = splitMode == mode,
                        onClick = { splitMode = mode; err = "" }
                    )
                }
            }

            when (splitMode) {
                SplitMode.EQUAL -> {
                    Text("Include members:", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        members.forEach { m ->
                            val included = equalParticipants.any { it.equals(m, ignoreCase = true) }
                            PillChip(
                                label = if (included) "✓ $m" else m,
                                selected = included,
                                onClick = {
                                    equalParticipants = if (included && equalParticipants.size > 1) {
                                        equalParticipants.filterNot { it.equals(m, ignoreCase = true) }
                                    } else if (!included) {
                                        equalParticipants + m
                                    } else equalParticipants
                                }
                            )
                        }
                    }
                }
                SplitMode.PERCENT -> {
                    members.forEach { m ->
                        MoneyTextField(
                            value = pctInputs[m].orEmpty(),
                            onValueChange = { pctInputs[m] = it; err = "" },
                            label = "$m (%)",
                            keyboardType = KeyboardType.Decimal
                        )
                    }
                }
                SplitMode.EXACT -> {
                    members.forEach { m ->
                        MoneyTextField(
                            value = exactInputs[m].orEmpty(),
                            onValueChange = { exactInputs[m] = it; err = "" },
                            label = "$m amount",
                            keyboardType = KeyboardType.Decimal
                        )
                    }
                }
                SplitMode.ITEMIZED -> {
                    itemRows.forEachIndexed { idx, (lbl, amtStr, shared) ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = mc.surfacePill
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(modifier = Modifier.weight(1.3f)) {
                                        MoneyTextField(
                                            value = lbl,
                                            onValueChange = { v ->
                                                itemRows = itemRows.toMutableList().also { it[idx] = Triple(v, amtStr, shared) }
                                            },
                                            label = "Item ${idx + 1}",
                                            placeholder = "Pizza"
                                        )
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        MoneyTextField(
                                            value = amtStr,
                                            onValueChange = { v ->
                                                itemRows = itemRows.toMutableList().also { it[idx] = Triple(lbl, v, shared) }
                                            },
                                            label = "Cost",
                                            keyboardType = KeyboardType.Decimal
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    members.forEach { m ->
                                        val checked = shared.any { it.equals(m, ignoreCase = true) }
                                        PillChip(
                                            label = if (checked) "✓ $m" else m,
                                            selected = checked,
                                            onClick = {
                                                val next = if (checked && shared.size > 1) {
                                                    shared.filterNot { it.equals(m, ignoreCase = true) }
                                                } else if (!checked) shared + m else shared
                                                itemRows = itemRows.toMutableList().also { it[idx] = Triple(lbl, amtStr, next) }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    TextButton(
                        onClick = { itemRows = itemRows + Triple("", "", members) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("+ Add another item", fontWeight = FontWeight.Bold)
                    }
                }
                SplitMode.SETTLEMENT -> Unit
            }

            // Live accounting preview
            val computed = previewSharesResult.getOrNull()
            if (computed != null && effectiveTotal > 0.0) {
                val myShare = computed.filter { it.memberName.equals(selfName, ignoreCase = true) }.sumOf { it.shareAmount }
                val othersShare = MoneyUtils.subMoney(effectiveTotal, myShare).coerceAtLeast(0.0)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                ) {
                    Text(
                        text = if (paidBy.equals(selfName, ignoreCase = true) && accountKey.isNotBlank()) {
                            "My spending: ${MoneyUtils.formatMoney(myShare, uiState.currency)} · Friends' share (reimbursement): ${MoneyUtils.formatMoney(othersShare, uiState.currency)}"
                        } else {
                            "Your share: ${MoneyUtils.formatMoney(myShare, uiState.currency)} · Others: ${MoneyUtils.formatMoney(othersShare, uiState.currency)}"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else if (err.isNotEmpty() || (parsedAmount > 0.0 && previewSharesResult.isFailure)) {
                val msg = err.ifEmpty { previewSharesResult.exceptionOrNull()?.message.orEmpty() }
                if (msg.isNotEmpty()) Text(msg, color = mc.danger, style = MaterialTheme.typography.bodySmall)
            }

            PrimaryActionButton(
                text = "Save Split Expense",
                onClick = {
                    val shares = previewSharesResult.getOrElse {
                        err = it.message ?: "Check split inputs"
                        return@PrimaryActionButton
                    }
                    val cleanTotal = if (splitMode == SplitMode.ITEMIZED) effectiveTotal else parsedAmount
                    if (cleanTotal <= 0.005) {
                        err = "Enter a positive amount."
                        return@PrimaryActionButton
                    }
                    onSave(
                        title.trim().ifBlank { category },
                        cleanTotal,
                        category,
                        dateYmd,
                        paidBy,
                        splitMode,
                        shares,
                        if (paidBy.equals(selfName, ignoreCase = true)) accountKey else ""
                    )
                },
                modifier = Modifier.testTag("split_save_expense_btn")
            )
        }
    }
}
