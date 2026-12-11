package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AccountEntity
import com.example.data.CategoryEntity
import com.example.data.TransferEntity
import com.example.domain.MoneyUtils
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.sheets.TransferForm
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.LocalMoneyColors

private sealed class MoreSheetState {
    data class EditAccount(val account: AccountEntity?) : MoreSheetState()
    data object Transfer : MoreSheetState()
    data class EditCategory(val category: CategoryEntity?) : MoreSheetState()
    data class CategoryLimit(val category: CategoryEntity) : MoreSheetState()
    data object AddRecurring : MoreSheetState()
    data object SetPin : MoreSheetState()
    data object CreateBackup : MoreSheetState()
    data object RestoreBackup : MoreSheetState()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MoreScreen(
    uiState: ExpenseUiState,
    alerts: List<AlertBannerItem>,
    listState: LazyListState,
    onSelectPalette: (String) -> Unit,
    onSelectThemeMode: (String) -> Unit,
    onSaveAccount: (Long?, String, Double) -> Unit,
    onRecordTransfer: (String, String, Double, String) -> Unit,
    onDeleteTransfer: (TransferEntity) -> Unit,
    onSaveCategory: (String?, String, String, String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onSetCategoryBudget: (String, Double) -> Unit,
    onAddRecurring: (String, Double, String, Int) -> Unit,
    onDeleteRecurring: (Long) -> Unit,
    onOpenSmsImport: () -> Unit,
    onPickCsvFile: () -> Unit,
    onExportAllCsv: () -> Unit,
    onOpenPdfReport: (Int, Int) -> Unit,
    onUpdatePin: (String) -> Unit,
    onCreateBackup: (String, (String) -> Unit) -> Unit,
    onShowExportText: (String, String, String, String) -> Unit,
    onRestoreBackup: (String, String, () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var sheet by remember { mutableStateOf<MoreSheetState?>(null) }
    var reportYear by remember(uiState.viewYear) { mutableIntStateOf(uiState.viewYear) }
    var reportMonth by remember(uiState.viewMonth) { mutableIntStateOf(uiState.viewMonth) }

    val backupBannerText = remember(uiState.transactions.size, uiState.prefs.lastBackupAt) {
        val last = uiState.prefs.lastBackupAt
        if (uiState.transactions.isEmpty() && last == 0L) null
        else {
            val days = ((System.currentTimeMillis() - last) / 86_400_000L).toInt()
            when {
                last == 0L -> "You have not backed up yet. Use Encrypted backup or Export CSV below."
                days > 14 -> "Last backup was $days days ago. Use Encrypted backup or Export CSV below."
                else -> null
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (alerts.isNotEmpty()) {
            item(key = "alerts") { Column { alerts.forEach { AlertBanner(it) } } }
        }

        if (backupBannerText != null) {
            item(key = "backup_banner") {
                AlertBanner(AlertBannerItem(backupBannerText, isUrgent = false))
            }
        }

        // Appearance
        item(key = "app_hdr") { SectionHeading("Appearance") }
        item(key = "app_card") {
            MoneyCard {
                Text("Color theme", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppPalettes.forEach { pal ->
                        PillChip(
                            label = pal.displayName,
                            selected = uiState.prefs.paletteKey == pal.key,
                            dotColor = pal.darkAccent,
                            onClick = { onSelectPalette(pal.key) },
                            modifier = Modifier.testTag("palette_${pal.key}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text("Mode", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "Auto", "light" to "Light", "dark" to "Dark").forEach { (key, label) ->
                        PillChip(
                            label = label,
                            selected = uiState.prefs.themeMode == key,
                            onClick = { onSelectThemeMode(key) },
                            modifier = Modifier.testTag("theme_mode_$key")
                        )
                    }
                }
            }
        }

        // Accounts & Wallets
        item(key = "acc_hdr") { SectionHeading("Accounts and wallets") }
        item(key = "acc_card") {
            MoneyCard {
                uiState.accounts.forEach { acc ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(acc.name, style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = { sheet = MoreSheetState.EditAccount(acc) }) {
                            Text(MoneyUtils.formatMoney(acc.balance, uiState.currency), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                uiState.cards.forEach { card ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("💳 ${card.name}", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "owes ${MoneyUtils.formatMoney(card.outstanding, uiState.currency)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { sheet = MoreSheetState.EditAccount(null) }, contentPadding = PaddingValues(0.dp)) {
                        Text("+ Add account", fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { sheet = MoreSheetState.Transfer }, contentPadding = PaddingValues(0.dp)) {
                        Text("Transfer", fontWeight = FontWeight.SemiBold)
                    }
                }
                Text("Tap a balance to set it.", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)

                val recentTr = uiState.transfers.take(4)
                if (recentTr.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Recent transfers", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
                    recentTr.forEach { tr ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    "${uiState.paymentModeName(tr.fromAccount)} → ${uiState.paymentModeName(tr.toAccount)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Surface(shape = CircleShape, color = mc.transfer.copy(alpha = 0.14f)) {
                                    Text(
                                        MoneyUtils.formatMoney(tr.amount, uiState.currency),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = mc.transfer,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            TextButton(onClick = { onDeleteTransfer(tr) }) {
                                Text("Remove", color = mc.mutedText, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        // Categories & Monthly Budgets
        item(key = "cat_hdr") { SectionHeading("Categories and monthly budgets") }
        item(key = "cat_card") {
            MoneyCard {
                uiState.categories.forEach { cat ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${cat.emoji} ${cat.name}", style = MaterialTheme.typography.bodyLarge)
                            TextButton(onClick = { sheet = MoreSheetState.EditCategory(cat) }) {
                                Text("Edit", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        TextButton(onClick = { sheet = MoreSheetState.CategoryLimit(cat) }) {
                            Text(
                                text = if (cat.budgetLimit > 0) MoneyUtils.formatMoney(cat.budgetLimit, uiState.currency) else "Set limit",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                TextButton(
                    onClick = { sheet = MoreSheetState.EditCategory(null) },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.testTag("add_category_button")
                ) {
                    Text("+ Add category", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Recurring Bills
        item(key = "rec_hdr") { SectionHeading("Recurring bills, SIPs, subscriptions") }
        item(key = "rec_card") {
            MoneyCard {
                if (uiState.recurring.isEmpty()) {
                    Text("None yet", style = MaterialTheme.typography.bodyMedium, color = mc.mutedText)
                } else {
                    uiState.recurring.forEach { r ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${r.name} · ${MoneyUtils.formatMoney(r.amount, uiState.currency)} · day ${r.dayOfMonth}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onDeleteRecurring(r.id) }) {
                                Text("Remove", color = mc.mutedText)
                            }
                        }
                    }
                }
                TextButton(
                    onClick = { sheet = MoreSheetState.AddRecurring },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.testTag("add_recurring_button")
                ) {
                    Text("+ Add recurring", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Import and Export
        item(key = "io_hdr") { SectionHeading("Import and export") }
        item(key = "io_card") {
            MoneyCard {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(onClick = onOpenSmsImport, modifier = Modifier.testTag("more_sms_import")) {
                        Text("Paste bank SMS", fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onPickCsvFile, modifier = Modifier.testTag("more_csv_import")) {
                        Text("Import CSV file", fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onExportAllCsv, modifier = Modifier.testTag("more_csv_export")) {
                        Text("Export CSV", fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            if (reportMonth == 0) { reportMonth = 11; reportYear-- } else reportMonth--
                        }) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous report month")
                        }
                        Text(
                            MoneyUtils.monthLongLabel(reportYear, reportMonth),
                            style = MaterialTheme.typography.labelLarge
                        )
                        IconButton(onClick = {
                            if (reportMonth == 11) { reportMonth = 0; reportYear++ } else reportMonth++
                        }) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next report month")
                        }
                    }
                    TextButton(
                        onClick = { onOpenPdfReport(reportYear, reportMonth) },
                        modifier = Modifier.testTag("more_pdf_report")
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF Report", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Privacy
        item(key = "priv_hdr") { SectionHeading("Privacy") }
        item(key = "priv_card") {
            MoneyCard {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(onClick = { sheet = MoreSheetState.SetPin }, modifier = Modifier.testTag("privacy_pin_btn")) {
                        Text(
                            if (uiState.prefs.pinHash.isNullOrEmpty()) "Set PIN lock" else "Change or remove PIN",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(onClick = { sheet = MoreSheetState.CreateBackup }, modifier = Modifier.testTag("privacy_backup_btn")) {
                        Text("Encrypted backup", fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { sheet = MoreSheetState.RestoreBackup }, modifier = Modifier.testTag("privacy_restore_btn")) {
                        Text("Restore backup", fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Data stays on this device. No ads, no tracking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
            }
        }
    }

    if (sheet != null) {
        ModalBottomSheet(
            onDismissRequest = { sheet = null },
            containerColor = mc.cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (val s = sheet!!) {
                    is MoreSheetState.EditAccount -> {
                        var name by remember { mutableStateOf(s.account?.name ?: "") }
                        var bal by remember { mutableStateOf(s.account?.balance?.toString() ?: "0") }
                        var err by remember { mutableStateOf("") }
                        Text(if (s.account != null) "Edit account" else "New account", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(name, { name = it }, "Name", placeholder = "Savings Bank")
                        MoneyTextField(bal, { bal = it }, "Current balance", keyboardType = KeyboardType.Decimal)
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Save", onClick = {
                            if (name.isBlank()) err = "Enter a name."
                            else {
                                onSaveAccount(s.account?.id, name.trim(), bal.toDoubleOrNull() ?: 0.0)
                                sheet = null
                            }
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.Transfer -> {
                        Text("Transfer", style = MaterialTheme.typography.headlineSmall)
                        TransferForm(
                            uiState = uiState,
                            onSave = { f, t, a, d ->
                                onRecordTransfer(f, t, a, d)
                                sheet = null
                            },
                            onDismiss = { sheet = null }
                        )
                    }
                    is MoreSheetState.EditCategory -> {
                        val c = s.category
                        val initialColorIdx = remember(c) {
                            val idx = MoneyUtils.CATEGORY_COLORS.indexOfFirst { it.second.equals(c?.colorHex, ignoreCase = true) }
                            if (idx >= 0) idx else uiState.categories.size % MoneyUtils.CATEGORY_COLORS.size
                        }
                        var name by remember { mutableStateOf(c?.name ?: "") }
                        var emoji by remember { mutableStateOf(c?.emoji ?: "🏷️") }
                        var colorIdx by remember { mutableIntStateOf(initialColorIdx) }
                        var confirmDelete by remember { mutableStateOf(false) }
                        var err by remember { mutableStateOf("") }

                        Text(if (c != null) "Edit category" else "New category", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(name, { name = it }, "Name", placeholder = "Groceries")
                        MoneyTextField(emoji, { emoji = it }, "Emoji", placeholder = "🏷️")
                        MoneyDropdown(
                            label = "Color",
                            selectedLabel = MoneyUtils.CATEGORY_COLORS[colorIdx].first,
                            options = MoneyUtils.CATEGORY_COLORS.map { it.first },
                            onSelect = { colorIdx = it }
                        )
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Save", onClick = {
                            val nm = name.replace(Regex("""["<>]"""), "").trim()
                            when {
                                nm.isEmpty() -> err = "Enter a name."
                                nm.equals("Income", ignoreCase = true) -> err = "That name is reserved."
                                c != null && c.name == "Other" && nm != "Other" -> err = "The Other category keeps its name."
                                uiState.categories.any { it.name != c?.name && it.name.equals(nm, ignoreCase = true) } -> err = "That category already exists."
                                else -> {
                                    onSaveCategory(c?.name, nm, emoji.ifBlank { c?.emoji ?: "🏷️" }, MoneyUtils.CATEGORY_COLORS[colorIdx].second)
                                    sheet = null
                                }
                            }
                        })
                        if (c != null && c.name != "Other") {
                            if (!confirmDelete) {
                                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Delete category", color = mc.danger)
                                }
                            } else {
                                Text("Delete \"${c.name}\"? Its entries move to Other.", color = mc.danger, style = MaterialTheme.typography.bodySmall)
                                Button(
                                    onClick = {
                                        onDeleteCategory(c.name)
                                        sheet = null
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = mc.danger),
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Confirm delete")
                                }
                            }
                        }
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.CategoryLimit -> {
                        var lim by remember { mutableStateOf(if (s.category.budgetLimit > 0) s.category.budgetLimit.toString() else "") }
                        Text("Limit for ${s.category.name}", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(lim, { lim = it }, "Monthly limit (0 clears it)", keyboardType = KeyboardType.Decimal)
                        PrimaryActionButton("Save", onClick = {
                            onSetCategoryBudget(s.category.name, lim.toDoubleOrNull() ?: 0.0)
                            sheet = null
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.AddRecurring -> {
                        val catNames = uiState.categories.map { it.name }
                        var name by remember { mutableStateOf("") }
                        var amt by remember { mutableStateOf("") }
                        var catIdx by remember { mutableIntStateOf(catNames.indexOf("Bills").coerceAtLeast(0)) }
                        var day by remember { mutableStateOf("1") }
                        var err by remember { mutableStateOf("") }

                        Text("Recurring entry", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(name, { name = it }, "Name (e.g. Netflix, SIP)")
                        MoneyTextField(amt, { amt = it }, "Amount", keyboardType = KeyboardType.Decimal)
                        if (catNames.isNotEmpty()) {
                            MoneyDropdown("Category", catNames[catIdx], catNames, { catIdx = it })
                        }
                        MoneyTextField(day, { day = it }, "Day of month (1 to 31)", keyboardType = KeyboardType.Number)
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Save", onClick = {
                            val a = amt.toDoubleOrNull()
                            val d = day.toIntOrNull()
                            when {
                                name.isBlank() || a == null || a <= 0 -> err = "Enter a name and amount."
                                d == null || d !in 1..31 -> err = "Day must be 1 to 31."
                                else -> {
                                    onAddRecurring(name.trim(), a, catNames.getOrElse(catIdx) { "Bills" }, d)
                                    sheet = null
                                }
                            }
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.SetPin -> {
                        var pin by remember { mutableStateOf("") }
                        var err by remember { mutableStateOf("") }
                        Text("PIN lock", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(
                            value = pin,
                            onValueChange = { pin = it.filter(Char::isDigit).take(8); err = "" },
                            label = "New PIN, 4 to 8 digits (empty removes the lock)",
                            keyboardType = KeyboardType.NumberPassword,
                            isPassword = true
                        )
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Save", onClick = {
                            if (pin.isEmpty()) {
                                onUpdatePin("")
                                sheet = null
                            } else if (pin.length !in 4..8) {
                                err = "Use 4 to 8 digits."
                            } else {
                                onUpdatePin(pin)
                                sheet = null
                            }
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.CreateBackup -> {
                        var pass by remember { mutableStateOf("") }
                        var err by remember { mutableStateOf("") }
                        Text("Backup passphrase", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(
                            value = pass,
                            onValueChange = { pass = it; err = "" },
                            label = "Passphrase (you need it to restore)",
                            isPassword = true
                        )
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Create backup", onClick = {
                            if (pass.length < 6) err = "Use at least 6 characters."
                            else {
                                onCreateBackup(pass) { encrypted ->
                                    sheet = null
                                    onShowExportText(
                                        "Encrypted backup. Keep the file somewhere safe.",
                                        encrypted,
                                        "expense-backup-${MoneyUtils.todayYmd()}.txt",
                                        "text/plain"
                                    )
                                }
                            }
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.RestoreBackup -> {
                        var payload by remember { mutableStateOf("") }
                        var pass by remember { mutableStateOf("") }
                        var err by remember { mutableStateOf("") }
                        Text("Restore backup", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(
                            value = payload,
                            onValueChange = { payload = it; err = "" },
                            label = "Backup text (XPM1....)",
                            singleLine = false,
                            minLines = 4
                        )
                        MoneyTextField(
                            value = pass,
                            onValueChange = { pass = it; err = "" },
                            label = "Passphrase",
                            isPassword = true
                        )
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Restore", onClick = {
                            if (payload.isBlank() || pass.isBlank()) err = "Paste backup text and enter passphrase."
                            else onRestoreBackup(payload.trim(), pass) { sheet = null }
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                }
            }
        }
    }
}
