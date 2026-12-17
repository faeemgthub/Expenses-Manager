package com.example.ui.sheets

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ImportProfileEntity
import com.example.domain.ColumnMappingConfig
import com.example.domain.MoneyUtils
import com.example.domain.PdfExtractionResult
import com.example.domain.PdfExtractionStatus
import com.example.domain.StatementImportEngine
import com.example.domain.StatementRowCandidate
import com.example.domain.StatementSourceType
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.LocalMoneyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets

private data class LoadedStatementFile(
    val fileName: String,
    val sourceType: StatementSourceType,
    val rawText: String = "",
    val pdfResult: PdfExtractionResult? = null
)

@Composable
fun StatementImportWizardContent(
    uiState: ExpenseUiState,
    onSaveImportProfile: (ImportProfileEntity) -> Unit,
    onDeleteImportProfile: (Long) -> Unit,
    onCommitImportBatch: (
        candidates: List<StatementRowCandidate>,
        accountKey: String,
        profileName: String,
        sourceType: String,
        fileName: String,
        applyToAccountBalance: Boolean,
        onDone: () -> Unit
    ) -> Unit,
    onUndoImportBatch: (Long) -> Unit,
    onScanReceipt: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val mc = LocalMoneyColors.current
    val scope = rememberCoroutineScope()

    val validCats = remember(uiState.categories) { uiState.categories.map { it.name }.toSet() }
    val accOpts = uiState.accountOptions()

    var loadedFile by remember { mutableStateOf<LoadedStatementFile?>(null) }
    var loadError by remember { mutableStateOf("") }
    var isLoadingFile by remember { mutableStateOf(false) }

    var selectedProfileId by remember { mutableStateOf<Long?>(null) }
    var mapping by remember { mutableStateOf(ColumnMappingConfig()) }
    var profileNameInput by remember { mutableStateOf("") }
    var targetAccountKey by remember(accOpts) { mutableStateOf(accOpts.firstOrNull()?.key ?: "") }
    var applyBalanceImpact by remember { mutableStateOf(false) }

    var candidates by remember { mutableStateOf<List<StatementRowCandidate>>(emptyList()) }
    var showColumnMapper by remember { mutableStateOf(false) }
    var pickingCategoryRowKey by remember { mutableStateOf<String?>(null) }
    var armedUndoBatchId by remember { mutableStateOf<Long?>(null) }

    fun recomputeCsvCandidates(text: String, cfg: ColumnMappingConfig) {
        candidates = StatementImportEngine.parseCsvWithMapping(
            rawText = text,
            mapping = cfg,
            rules = uiState.rules,
            existingTransactions = uiState.transactions,
            validCategories = validCats
        )
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isLoadingFile = true
        loadError = ""
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val displayName = runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull() ?: (uri.lastPathSegment ?: "statement")

                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure<LoadedStatementFile>(IllegalStateException("Unable to read file"))

                val headerStr = String(bytes.copyOf(bytes.size.coerceAtMost(8)), StandardCharsets.ISO_8859_1)
                val isPdf = headerStr.startsWith("%PDF-") || displayName.endsWith(".pdf", ignoreCase = true)

                if (isPdf) {
                    val pdfRes = StatementImportEngine.extractPdfTextOnDevice(bytes)
                    Result.success(
                        LoadedStatementFile(
                            fileName = displayName,
                            sourceType = StatementSourceType.PDF,
                            rawText = pdfRes.text,
                            pdfResult = pdfRes
                        )
                    )
                } else {
                    val rawCsv = bytes.toString(Charsets.UTF_8)
                    Result.success(
                        LoadedStatementFile(
                            fileName = displayName,
                            sourceType = StatementSourceType.CSV,
                            rawText = rawCsv
                        )
                    )
                }
            }
            isLoadingFile = false
            loaded.onSuccess { file ->
                loadedFile = file
                if (file.sourceType == StatementSourceType.PDF) {
                    showColumnMapper = false
                    val pdfRes = file.pdfResult
                    candidates = if (pdfRes?.status == PdfExtractionStatus.OK) {
                        StatementImportEngine.parseExtractedPdfText(
                            rawText = pdfRes.text,
                            rules = uiState.rules,
                            existingTransactions = uiState.transactions,
                            validCategories = validCats
                        )
                    } else emptyList()
                } else {
                    val delim = StatementImportEngine.detectDelimiter(file.rawText)
                    val rows = StatementImportEngine.splitDelimitedRows(file.rawText, delim)
                    val savedProfile = uiState.importProfiles.firstOrNull { it.id == selectedProfileId }
                    val detected = if (savedProfile != null) {
                        ColumnMappingConfig.fromProfile(savedProfile)
                    } else {
                        StatementImportEngine.autoDetectColumnMapping(rows, delim)
                    }
                    mapping = detected
                    showColumnMapper = true
                    recomputeCsvCandidates(file.rawText, detected)
                }
            }.onFailure { err ->
                loadError = err.message ?: "Failed to read file"
            }
        }
    }

    Text("Statement Import Wizard", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text(
        text = "Import CSV or on-device PDF bank statements with column mapping, duplicate & transfer checks, and batch undo.",
        style = MaterialTheme.typography.bodySmall,
        color = mc.mutedText
    )

    // Saved bank profiles strip
    if (uiState.importProfiles.isNotEmpty()) {
        Text("Saved Bank Profiles", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            uiState.importProfiles.forEach { prof ->
                val selected = selectedProfileId == prof.id
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else mc.surfacePill,
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else mc.dividerLine
                    ),
                    modifier = Modifier.clickable {
                        selectedProfileId = if (selected) null else prof.id
                        if (!selected) {
                            mapping = ColumnMappingConfig.fromProfile(prof)
                            if (prof.accountKey.isNotBlank()) targetAccountKey = prof.accountKey
                            profileNameInput = prof.name
                            loadedFile?.takeIf { it.sourceType == StatementSourceType.CSV }?.let {
                                recomputeCsvCandidates(it.rawText, mapping)
                            }
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(prof.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        IconButton(
                            onClick = { onDeleteImportProfile(prof.id) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Delete profile ${prof.name}", modifier = Modifier.size(14.dp), tint = mc.mutedText)
                        }
                    }
                }
            }
        }
    }

    Button(
        onClick = {
            filePicker.launch(arrayOf("text/csv", "text/comma-separated-values", "application/pdf", "text/plain", "*/*"))
        },
        shape = CircleShape,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("pick_statement_file_btn")
    ) {
        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = loadedFile?.let { "Change File (${it.fileName})" } ?: "Select CSV or PDF Statement",
            fontWeight = FontWeight.Bold
        )
    }

    if (isLoadingFile) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("Inspecting statement on-device...", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
        }
    }
    if (loadError.isNotEmpty()) {
        Text(loadError, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }

    val activeFile = loadedFile
    if (activeFile != null) {
        // Handle scanned / image-only / encrypted PDFs gracefully
        val pdfRes = activeFile.pdfResult
        if (activeFile.sourceType == StatementSourceType.PDF && pdfRes != null && pdfRes.status != PdfExtractionStatus.OK) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = mc.warning.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, mc.warning.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = mc.warning)
                        Text(
                            text = if (pdfRes.status == PdfExtractionStatus.SCANNED_IMAGE_ONLY) "Scanned / Image-Only PDF Detected"
                            else "PDF Could Not Be Parsed",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(pdfRes.message, style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                    if (pdfRes.status == PdfExtractionStatus.SCANNED_IMAGE_ONLY) {
                        FilledTonalButton(
                            onClick = { onDismiss(); onScanReceipt() },
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Use Receipt OCR Instead", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Column mapping wizard for CSV statements
        if (activeFile.sourceType == StatementSourceType.CSV) {
            val rawRows = remember(activeFile.rawText, mapping.delimiter) {
                StatementImportEngine.splitDelimitedRows(activeFile.rawText, mapping.delimiter)
            }
            val headerLabels = remember(rawRows, mapping.hasHeaderRow) {
                val first = rawRows.firstOrNull().orEmpty()
                first.mapIndexed { idx, txt ->
                    val lbl = if (mapping.hasHeaderRow && txt.isNotBlank()) txt.take(18) else "Col ${idx + 1}"
                    idx to lbl
                }
            }

            FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showColumnMapper = !showColumnMapper },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Column Mapping Wizard", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Date: Col ${mapping.dateColIndex + 1} · Desc: Col ${mapping.descColIndex + 1} · Delimiter '${if (mapping.delimiter == "\t") "TAB" else mapping.delimiter}'",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }
                        Icon(
                            imageVector = if (showColumnMapper) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle column mapper"
                        )
                    }

                    if (showColumnMapper && headerLabels.isNotEmpty()) {
                        // Sample preview of first 2 rows
                        rawRows.take(3).forEachIndexed { rIdx, cols ->
                            Text(
                                text = "${if (rIdx == 0 && mapping.hasHeaderRow) "Header" else "Row $rIdx"}: ${cols.take(5).joinToString(" | ").take(72)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Delimiter & Header row toggle
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf("," to "Comma ,", ";" to "Semi ;", "\t" to "Tab", "|" to "Pipe |").forEach { (d, lbl) ->
                                PillChip(
                                    label = lbl,
                                    selected = mapping.delimiter == d,
                                    onClick = {
                                        val next = mapping.copy(delimiter = d)
                                        mapping = next
                                        recomputeCsvCandidates(activeFile.rawText, next)
                                    }
                                )
                            }
                            PillChip(
                                label = if (mapping.hasHeaderRow) "Has header" else "No header",
                                selected = mapping.hasHeaderRow,
                                onClick = {
                                    val next = mapping.copy(hasHeaderRow = !mapping.hasHeaderRow)
                                    mapping = next
                                    recomputeCsvCandidates(activeFile.rawText, next)
                                }
                            )
                        }

                        ColumnSelectorRow("Date Column", headerLabels, mapping.dateColIndex, allowNone = false) { idx ->
                            val next = mapping.copy(dateColIndex = idx)
                            mapping = next
                            recomputeCsvCandidates(activeFile.rawText, next)
                        }
                        ColumnSelectorRow("Description Column", headerLabels, mapping.descColIndex, allowNone = false) { idx ->
                            val next = mapping.copy(descColIndex = idx)
                            mapping = next
                            recomputeCsvCandidates(activeFile.rawText, next)
                        }
                        ColumnSelectorRow("Debit / Withdrawal Col", headerLabels, mapping.debitColIndex, allowNone = true) { idx ->
                            val next = mapping.copy(debitColIndex = idx)
                            mapping = next
                            recomputeCsvCandidates(activeFile.rawText, next)
                        }
                        ColumnSelectorRow("Credit / Deposit Col", headerLabels, mapping.creditColIndex, allowNone = true) { idx ->
                            val next = mapping.copy(creditColIndex = idx)
                            mapping = next
                            recomputeCsvCandidates(activeFile.rawText, next)
                        }
                        ColumnSelectorRow("Single Amount Col", headerLabels, mapping.amountColIndex, allowNone = true) { idx ->
                            val next = mapping.copy(amountColIndex = idx)
                            mapping = next
                            recomputeCsvCandidates(activeFile.rawText, next)
                        }

                        // Save bank profile
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MoneyTextField(
                                value = profileNameInput,
                                onValueChange = { profileNameInput = it },
                                label = "Save profile as (e.g. HDFC Savings)",
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = {
                                    if (profileNameInput.isNotBlank()) {
                                        onSaveImportProfile(
                                            mapping.toProfileEntity(
                                                id = selectedProfileId ?: 0L,
                                                name = profileNameInput,
                                                accountKey = targetAccountKey
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Save")
                            }
                        }
                    }
                }
            }
        }

        // Target Account & Balance Update toggle
        if (candidates.isNotEmpty()) {
            FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Target Account / Card", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PillChip(label = "Unspecified", selected = targetAccountKey.isEmpty(), onClick = { targetAccountKey = "" })
                        accOpts.forEach { opt ->
                            PillChip(label = opt.label, selected = targetAccountKey == opt.key, onClick = { targetAccountKey = opt.key })
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Adjust account balance on import", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Turn off when importing historical rows for an already-reconciled account.",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                        }
                        Switch(checked = applyBalanceImpact, onCheckedChange = { applyBalanceImpact = it })
                    }
                }
            }

            // Preview summary banner
            val selectedCount = candidates.count { it.selected }
            val dupCount = candidates.count { it.isDuplicate }
            val transferCount = candidates.count { it.isInternalTransfer }
            val reviewCount = candidates.count { it.isUncertain && it.selected }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Preview: $selectedCount of ${candidates.size} selected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$dupCount duplicate(s) skipped · $transferCount internal transfer(s) · $reviewCount marked needs-review",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
            }

            // Interactive row preview list
            candidates.forEach { row ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = if (row.selected) mc.surfacePill else mc.surfacePill.copy(alpha = 0.45f),
                    border = BorderStroke(
                        1.dp,
                        when {
                            row.isDuplicate -> mc.warning.copy(alpha = 0.4f)
                            row.selected -> mc.dividerLine
                            else -> mc.dividerLine.copy(alpha = 0.3f)
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Checkbox(
                                checked = row.selected,
                                onCheckedChange = { checked ->
                                    candidates = candidates.map { if (it.rowKey == row.rowKey) it.copy(selected = checked) else it }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = row.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${MoneyUtils.formatDisplayDate(row.dateYmd)} · ${row.category}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText
                                )
                            }
                            Text(
                                text = (if (row.isIncome) "+" else "-") + MoneyUtils.formatMoney(row.amount, uiState.currency),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (row.isIncome) mc.income else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PillChip(
                                label = "Cat: ${row.category}",
                                selected = false,
                                onClick = {
                                    pickingCategoryRowKey = if (pickingCategoryRowKey == row.rowKey) null else row.rowKey
                                }
                            )
                            if (row.isDuplicate) {
                                Surface(shape = CircleShape, color = mc.warning.copy(alpha = 0.16f)) {
                                    Text(
                                        text = "Duplicate",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.warning,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            if (row.isInternalTransfer) {
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)) {
                                    Text(
                                        text = "Transfer",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            PillChip(
                                label = if (row.isUncertain) "Needs review" else "Verified",
                                selected = row.isUncertain,
                                onClick = {
                                    candidates = candidates.map {
                                        if (it.rowKey == row.rowKey) it.copy(isUncertain = !it.isUncertain) else it
                                    }
                                }
                            )
                        }

                        if (pickingCategoryRowKey == row.rowKey && !row.isIncome) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                uiState.categories.filter { !it.name.equals("Income", true) }.forEach { cat ->
                                    PillChip(
                                        label = "${cat.emoji} ${cat.name}",
                                        selected = row.category == cat.name,
                                        onClick = {
                                            candidates = candidates.map {
                                                if (it.rowKey == row.rowKey) {
                                                    it.copy(category = cat.name, isUncertain = false)
                                                } else it
                                            }
                                            pickingCategoryRowKey = null
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val profName = uiState.importProfiles.firstOrNull { it.id == selectedProfileId }?.name
                        ?: profileNameInput.ifBlank { activeFile.sourceType.label }
                    onCommitImportBatch(
                        candidates,
                        targetAccountKey,
                        profName,
                        activeFile.sourceType.code,
                        activeFile.fileName,
                        applyBalanceImpact
                    ) {
                        loadedFile = null
                        candidates = emptyList()
                    }
                },
                enabled = selectedCount > 0,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("commit_statement_import_btn")
            ) {
                Text("Import $selectedCount Transactions", fontWeight = FontWeight.Bold)
            }
        }
    }

    // Recent Import Batches with One-Tap Undo Whole Batch
    if (uiState.importBatches.isNotEmpty()) {
        HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
        Text("Recent Import Batches", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        uiState.importBatches.take(8).forEach { batch ->
            val armed = armedUndoBatchId == batch.id
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = mc.surfacePill
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${batch.fileName} (${batch.sourceType})",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${batch.rowCount} rows · ${MoneyUtils.formatMoney(batch.totalAmount, uiState.currency)}${if (batch.appliedToAccountBalance) " · Balance synced" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                    TextButton(
                        onClick = {
                            if (armed) {
                                onUndoImportBatch(batch.id)
                                armedUndoBatchId = null
                            } else {
                                armedUndoBatchId = batch.id
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("undo_import_batch_${batch.id}")
                    ) {
                        Text(
                            text = if (armed) "Confirm Undo" else "Undo Batch",
                            color = if (armed) mc.danger else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnSelectorRow(
    title: String,
    options: List<Pair<Int, String>>,
    selectedIdx: Int,
    allowNone: Boolean,
    onSelect: (Int) -> Unit
) {
    val mc = LocalMoneyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (allowNone) {
                PillChip(label = "None", selected = selectedIdx < 0, onClick = { onSelect(-1) })
            }
            options.forEach { (idx, label) ->
                PillChip(
                    label = "${idx + 1}: $label",
                    selected = selectedIdx == idx,
                    onClick = { onSelect(idx) }
                )
            }
        }
    }
}
