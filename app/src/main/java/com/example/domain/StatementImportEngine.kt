package com.example.domain

import com.example.data.CategoryRuleEntity
import com.example.data.ImportProfileEntity
import com.example.data.TransactionEntity
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.Inflater
import kotlin.math.abs

enum class StatementSourceType(val code: String, val label: String) {
    CSV("CSV", "CSV"),
    PDF("PDF", "PDF")
}

enum class PdfExtractionStatus {
    OK,
    SCANNED_IMAGE_ONLY,
    ENCRYPTED,
    UNREADABLE
}

data class PdfExtractionResult(
    val status: PdfExtractionStatus,
    val text: String = "",
    val imageObjectCount: Int = 0,
    val streamCount: Int = 0,
    val message: String = ""
)

data class ColumnMappingConfig(
    val dateColIndex: Int = 0,
    val descColIndex: Int = 1,
    val debitColIndex: Int = -1,
    val creditColIndex: Int = -1,
    val amountColIndex: Int = 2,
    val typeColIndex: Int = -1,
    val hasHeaderRow: Boolean = true,
    val delimiter: String = ","
) {
    fun toProfileEntity(
        id: Long = 0L,
        name: String,
        accountKey: String
    ): ImportProfileEntity = ImportProfileEntity(
        id = id,
        name = name.trim().ifBlank { "Bank Profile" },
        accountKey = accountKey,
        dateColIndex = dateColIndex,
        descColIndex = descColIndex,
        debitColIndex = debitColIndex,
        creditColIndex = creditColIndex,
        amountColIndex = amountColIndex,
        typeColIndex = typeColIndex,
        hasHeaderRow = hasHeaderRow,
        delimiter = delimiter,
        updatedAt = System.currentTimeMillis()
    )

    companion object {
        fun fromProfile(profile: ImportProfileEntity): ColumnMappingConfig = ColumnMappingConfig(
            dateColIndex = profile.dateColIndex,
            descColIndex = profile.descColIndex,
            debitColIndex = profile.debitColIndex,
            creditColIndex = profile.creditColIndex,
            amountColIndex = profile.amountColIndex,
            typeColIndex = profile.typeColIndex,
            hasHeaderRow = profile.hasHeaderRow,
            delimiter = profile.delimiter.ifBlank { "," }
        )
    }
}

data class StatementRowCandidate(
    val rowKey: String,
    val dateYmd: String,
    val description: String,
    val amount: Double,
    val isIncome: Boolean,
    val category: String,
    val suggestedKind: TransactionKind,
    val ref: String? = null,
    val isDuplicate: Boolean = false,
    val duplicateReason: String = "",
    val isInternalTransfer: Boolean = false,
    val isUncertain: Boolean = false,
    val ruleMatched: Boolean = false,
    val selected: Boolean = !isDuplicate
)

/**
 * Deterministic on-device Statement Import engine:
 * - Delimited CSV parser with custom Column-Mapping Wizard + bank profile persistence
 * - Pure-Kotlin PDF content-stream text extractor (/FlateDecode + uncompressed)
 * - Scanned/image-only & encrypted PDF detection with Receipt OCR guidance
 * - Duplicate flagging, internal-transfer detection, CategoryRule + whole-word/phrase classification,
 *   and automatic `needs-review` tagging for uncertain entries.
 */
object StatementImportEngine {

    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12
    )

    private val INTERNAL_TRANSFER_REGEX = Regex(
        """\b(self\s*transfer|own\s*account|internal\s*transfer|atm\s*cash|atm\s*wdl|cash\s*withdrawal|credit\s*card\s*(bill|payment)|card\s*bill|imps\s*to\s*self|neft\s*to\s*self|sweep\s*in|sweep\s*out)\b""",
        RegexOption.IGNORE_CASE
    )

    fun detectDelimiter(rawText: String): String {
        val sample = rawText.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
        val candidates = listOf(",", ";", "\t", "|")
        return candidates.maxByOrNull { delim -> sample.count { ch -> ch.toString() == delim } }
            ?.takeIf { sample.contains(it) } ?: ","
    }

    fun splitDelimitedRows(rawText: String, delimiter: String = ","): List<List<String>> {
        val sep = delimiter.firstOrNull() ?: ','
        val lines = rawText.split(Regex("""\r?\n""")).filter { it.trim().isNotEmpty() }
        return lines.map { line ->
            val cols = mutableListOf<String>()
            val sb = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (c == '"') {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                } else if (c == sep && !inQuotes) {
                    cols.add(sb.toString().trim())
                    sb.clear()
                } else {
                    sb.append(c)
                }
                i++
            }
            cols.add(sb.toString().trim())
            cols
        }
    }

    fun autoDetectColumnMapping(rows: List<List<String>>, delimiter: String = ","): ColumnMappingConfig {
        if (rows.isEmpty()) return ColumnMappingConfig(delimiter = delimiter)
        val firstRowLower = rows.first().map { it.lowercase(Locale.US).trim() }

        fun findCol(re: Regex): Int = firstRowLower.indexOfFirst { re.containsMatchIn(it) }

        val dateIdx = findCol(Regex("""\bdate\b|txn\s*dt|value\s*dt|posted"""))
        val descIdx = findCol(Regex("""desc|narr|particular|detail|remark|note|merchant|memo"""))
        val debitIdx = findCol(Regex("""debit|withdraw|dr\b|outflow"""))
        val creditIdx = findCol(Regex("""credit|deposit|cr\b|inflow"""))
        val amountIdx = findCol(Regex("""^amount$|amt|txn\s*amt|transaction\s*amount"""))
        val typeIdx = findCol(Regex("""\btype\b|cr/?dr|dr/?cr"""))

        val looksLikeHeader = dateIdx >= 0 || descIdx >= 0 || debitIdx >= 0 || creditIdx >= 0 || amountIdx >= 0
        if (looksLikeHeader) {
            return ColumnMappingConfig(
                dateColIndex = if (dateIdx >= 0) dateIdx else 0,
                descColIndex = if (descIdx >= 0) descIdx else (if (dateIdx == 0) 1 else 0),
                debitColIndex = debitIdx,
                creditColIndex = creditIdx,
                amountColIndex = if (amountIdx >= 0) amountIdx else -1,
                typeColIndex = typeIdx,
                hasHeaderRow = true,
                delimiter = delimiter
            )
        }

        // Fallback heuristics when file has no header row
        val sample = rows.first()
        val guessedDate = sample.indexOfFirst { parseStatementDateYmd(it) != null }.takeIf { it >= 0 } ?: 0
        val guessedAmt = sample.indexOfLast { parseMoneyCell(it) != null }.takeIf { it >= 0 } ?: (sample.lastIndex.coerceAtLeast(0))
        val guessedDesc = sample.indices.firstOrNull { it != guessedDate && it != guessedAmt } ?: guessedDate
        return ColumnMappingConfig(
            dateColIndex = guessedDate,
            descColIndex = guessedDesc,
            debitColIndex = -1,
            creditColIndex = -1,
            amountColIndex = guessedAmt,
            typeColIndex = -1,
            hasHeaderRow = false,
            delimiter = delimiter
        )
    }

    fun parseStatementDateYmd(raw: String?): String? {
        val clean = raw?.trim()?.replace(Regex("""\s+"""), " ").orEmpty()
        if (clean.isBlank()) return null

        // YYYY-MM-DD or YYYY/MM/DD
        Regex("""^(\d{4})[-/](\d{1,2})[-/](\d{1,2})(?:\b|T|\s).*""").find(clean)?.let { m ->
            val y = m.groupValues[1].toIntOrNull() ?: return null
            val mo = m.groupValues[2].toIntOrNull() ?: return null
            val d = m.groupValues[3].toIntOrNull() ?: return null
            return validYmd(y, mo, d)
        }

        // DD/MM/YYYY or DD-MM-YYYY or DD.MM.YY
        Regex("""^(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{2,4})(?:\s.*)?$""").find(clean)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return null
            val mo = m.groupValues[2].toIntOrNull() ?: return null
            var y = m.groupValues[3].toIntOrNull() ?: return null
            if (y < 100) y += 2000
            return validYmd(y, mo, d)
        }

        // DD MMM YYYY or DD-MMM-YYYY or DD-MMM-YY (e.g., 14 Apr 2026 / 14-Apr-26)
        Regex("""^(\d{1,2})[\s/\-]([A-Za-z]{3,4})[\s/\-](\d{2,4})$""").find(clean)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return null
            val mo = MONTHS[m.groupValues[2].lowercase(Locale.US)] ?: return null
            var y = m.groupValues[3].toIntOrNull() ?: return null
            if (y < 100) y += 2000
            return validYmd(y, mo, d)
        }
        return null
    }

    private fun validYmd(year: Int, month: Int, day: Int): String? {
        if (year !in 1990..2100 || month !in 1..12) return null
        val maxD = MoneyUtils.daysInMonthExact(year, month)
        if (day !in 1..maxD) return null
        return MoneyUtils.formatYmd(year, month - 1, day)
    }

    fun parseMoneyCell(raw: String?): Double? {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return null
        val negParen = text.startsWith("(") && text.endsWith(")")
        val stripped = text
            .replace("₹", "")
            .replace("$", "")
            .replace(",", "")
            .replace(Regex("""(?i)\b(INR|USD|CR|DR)\b"""), "")
            .replace("(", "")
            .replace(")", "")
            .trim()
        val parsed = stripped.toDoubleOrNull() ?: return null
        val signed = if (negParen && parsed > 0) -parsed else parsed
        return MoneyUtils.round2(signed)
    }

    fun parseCsvWithMapping(
        rawText: String,
        mapping: ColumnMappingConfig,
        rules: List<CategoryRuleEntity>,
        existingTransactions: List<TransactionEntity>,
        validCategories: Set<String>
    ): List<StatementRowCandidate> {
        val rows = splitDelimitedRows(rawText, mapping.delimiter)
        val dataRows = if (mapping.hasHeaderRow && rows.size > 1) rows.drop(1) else rows
        val rawParsed = mutableListOf<RawStatementLine>()

        dataRows.forEachIndexed { idx, cols ->
            val dateYmd = parseStatementDateYmd(cols.getOrNull(mapping.dateColIndex)) ?: return@forEachIndexed
            val desc = cols.getOrNull(mapping.descColIndex)?.trim().orEmpty().ifBlank { "Bank entry" }

            val debit = if (mapping.debitColIndex >= 0) parseMoneyCell(cols.getOrNull(mapping.debitColIndex)) ?: 0.0 else 0.0
            val credit = if (mapping.creditColIndex >= 0) parseMoneyCell(cols.getOrNull(mapping.creditColIndex)) ?: 0.0 else 0.0
            val amtCell = if (mapping.amountColIndex >= 0) parseMoneyCell(cols.getOrNull(mapping.amountColIndex)) else null
            val typeCell = if (mapping.typeColIndex >= 0) cols.getOrNull(mapping.typeColIndex)?.trim().orEmpty().lowercase(Locale.US) else ""

            var amt = 0.0
            var isIncome = false
            var directionUncertain = false

            when {
                abs(debit) > 0.005 && abs(credit) <= 0.005 -> {
                    amt = abs(debit)
                    isIncome = false
                }
                abs(credit) > 0.005 && abs(debit) <= 0.005 -> {
                    amt = abs(credit)
                    isIncome = true
                }
                amtCell != null && abs(amtCell) > 0.005 -> {
                    amt = abs(amtCell)
                    when {
                        typeCell.contains("cr") || typeCell.contains("credit") || typeCell.contains("dep") -> isIncome = true
                        typeCell.contains("dr") || typeCell.contains("debit") || typeCell.contains("wdr") -> isIncome = false
                        amtCell < 0 -> isIncome = false
                        cols.getOrNull(mapping.amountColIndex)?.contains("+", ignoreCase = true) == true -> isIncome = true
                        cols.getOrNull(mapping.amountColIndex)?.contains("CR", ignoreCase = true) == true -> isIncome = true
                        cols.getOrNull(mapping.amountColIndex)?.contains("DR", ignoreCase = true) == true -> isIncome = false
                        else -> {
                            // Positive amount without Dr/Cr column is ambiguous on many bank exports
                            isIncome = false
                            directionUncertain = true
                        }
                    }
                }
            }

            if (amt > 0.005) {
                rawParsed.add(
                    RawStatementLine(
                        rowKey = "csv_${idx}_${dateYmd}_${MoneyUtils.round2(amt)}",
                        dateYmd = dateYmd,
                        description = desc.take(80),
                        amount = MoneyUtils.round2(amt),
                        isIncome = isIncome,
                        directionUncertain = directionUncertain
                    )
                )
            }
        }
        return evaluateStatementCandidates(rawParsed, rules, existingTransactions, validCategories)
    }

    // =========================================================================
    // ON-DEVICE PURE-KOTLIN PDF TEXT STREAM EXTRACTOR + SCANNED PDF DETECTOR
    // =========================================================================

    fun extractPdfTextOnDevice(pdfBytes: ByteArray): PdfExtractionResult {
        if (pdfBytes.size < 8) {
            return PdfExtractionResult(
                status = PdfExtractionStatus.UNREADABLE,
                message = "File is too small or not a valid PDF."
            )
        }
        val latin = String(pdfBytes, StandardCharsets.ISO_8859_1)
        if (!latin.startsWith("%PDF-")) {
            return PdfExtractionResult(
                status = PdfExtractionStatus.UNREADABLE,
                message = "Selected file is not a valid PDF."
            )
        }
        if (Regex("""/Encrypt\b""").containsMatchIn(latin)) {
            return PdfExtractionResult(
                status = PdfExtractionStatus.ENCRYPTED,
                message = "This PDF is password-protected. Export an unlocked PDF or CSV from your bank portal."
            )
        }

        val imageObjCount = Regex("""/Subtype\s*/Image\b""").findAll(latin).count()
        val extractedBuilder = StringBuilder()
        var streamCount = 0

        var cursor = 0
        while (cursor < pdfBytes.size) {
            val streamMarker = findBytes(pdfBytes, "stream", cursor)
            if (streamMarker < 0) break
            var dataStart = streamMarker + 6
            if (dataStart < pdfBytes.size && pdfBytes[dataStart] == '\r'.code.toByte()) dataStart++
            if (dataStart < pdfBytes.size && pdfBytes[dataStart] == '\n'.code.toByte()) dataStart++

            val endStreamMarker = findBytes(pdfBytes, "endstream", dataStart)
            if (endStreamMarker < 0) break
            streamCount++

            // Look back at enclosing dictionary for /FlateDecode and skip embedded /Image streams
            val dictWindowStart = (streamMarker - 400).coerceAtLeast(0)
            val dictText = String(pdfBytes, dictWindowStart, streamMarker - dictWindowStart, StandardCharsets.ISO_8859_1)
            val isImageStream = dictText.contains("/Subtype /Image") || dictText.contains("/Subtype/Image")

            if (!isImageStream && endStreamMarker > dataStart) {
                var dataEnd = endStreamMarker
                while (dataEnd > dataStart && (pdfBytes[dataEnd - 1] == '\n'.code.toByte() || pdfBytes[dataEnd - 1] == '\r'.code.toByte())) {
                    dataEnd--
                }
                val rawSlice = pdfBytes.copyOfRange(dataStart, dataEnd)
                val decodedBytes = if (dictText.contains("/FlateDecode")) {
                    inflateBestEffort(rawSlice)
                } else {
                    rawSlice
                }
                if (decodedBytes != null && decodedBytes.isNotEmpty()) {
                    val content = String(decodedBytes, StandardCharsets.ISO_8859_1)
                    if (content.contains("BT") && (content.contains("Tj") || content.contains("TJ"))) {
                        val txt = extractTextOperators(content)
                        if (txt.isNotBlank()) {
                            extractedBuilder.append(txt).append('\n')
                        }
                    }
                }
            }
            cursor = endStreamMarker + 9
        }

        val extracted = extractedBuilder.toString().trim()
        val meaningfulLines = extracted.lineSequence()
            .map { it.trim() }
            .filter { line -> line.any { it.isLetterOrDigit() } && line.length >= 4 }
            .toList()

        if (meaningfulLines.isEmpty()) {
            return if (imageObjCount > 0 || streamCount > 0) {
                PdfExtractionResult(
                    status = PdfExtractionStatus.SCANNED_IMAGE_ONLY,
                    text = extracted,
                    imageObjectCount = imageObjCount,
                    streamCount = streamCount,
                    message = "This PDF looks like a scanned or image-only document ($imageObjCount image object(s)). Use Receipt OCR for photo/image scans or import a text CSV statement."
                )
            } else {
                PdfExtractionResult(
                    status = PdfExtractionStatus.UNREADABLE,
                    text = extracted,
                    streamCount = streamCount,
                    message = "No extractable statement text was found in this PDF. Try a CSV export from your bank."
                )
            }
        }

        return PdfExtractionResult(
            status = PdfExtractionStatus.OK,
            text = extracted,
            imageObjectCount = imageObjCount,
            streamCount = streamCount,
            message = "Extracted ${meaningfulLines.size} line(s) on-device."
        )
    }

    fun parseExtractedPdfText(
        rawText: String,
        rules: List<CategoryRuleEntity>,
        existingTransactions: List<TransactionEntity>,
        validCategories: Set<String>
    ): List<StatementRowCandidate> {
        val lines = rawText.split(Regex("""\r?\n""")).map { it.trim() }.filter { it.isNotEmpty() }
        val datePrefixRe = Regex("""^(\d{1,2}[/\-.]\d{1,2}[/\-.]\d{2,4}|\d{4}-\d{2}-\d{2}|\d{1,2}[\s/\-][A-Za-z]{3,4}[\s/\-]\d{2,4})\s+(.+)$""")
        val amountTokenRe = Regex("""([+-]?\s*(?:₹|INR)?\s*\d{1,3}(?:,\d{2,3})*(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)\s*(Cr|Dr|CR|DR)?$""")
        val inlineAmountsRe = Regex("""\b(\d{1,3}(?:,\d{2,3})*\.\d{2}|\d+\.\d{2})\b""")

        val parsed = mutableListOf<RawStatementLine>()
        lines.forEachIndexed { idx, line ->
            val dm = datePrefixRe.find(line) ?: return@forEachIndexed
            val dateYmd = parseStatementDateYmd(dm.groupValues[1]) ?: return@forEachIndexed
            val rest = dm.groupValues[2].trim()

            // Try matching trailing numbers (often Debit/Credit/Balance or Amount + Cr/Dr)
            val decimalTokens = inlineAmountsRe.findAll(rest).toList()
            var amt = 0.0
            var isIncome = false
            var uncertain = false
            var desc = rest

            if (decimalTokens.isNotEmpty()) {
                // Common Indian bank statement PDFs show: <desc> <amt> [Cr/Dr] [running balance]
                // If >= 2 decimal numbers and last looks like running balance (or when explicit Cr/Dr follows first), pick carefully
                val hasExplicitCr = Regex("""\bCR\b""", RegexOption.IGNORE_CASE).containsMatchIn(rest)
                val hasExplicitDr = Regex("""\bDR\b""", RegexOption.IGNORE_CASE).containsMatchIn(rest)
                val picked = if (decimalTokens.size >= 2) decimalTokens[decimalTokens.size - 2] else decimalTokens.last()
                amt = parseMoneyCell(picked.value)?.let { abs(it) } ?: 0.0
                desc = rest.substring(0, picked.range.first).trim()
                when {
                    hasExplicitCr && !hasExplicitDr -> isIncome = true
                    hasExplicitDr && !hasExplicitCr -> isIncome = false
                    Regex("""\b(salary|interest\s*cr|refund|cashback|credit|deposit)\b""", RegexOption.IGNORE_CASE).containsMatchIn(desc) -> {
                        isIncome = true
                        uncertain = true
                    }
                    else -> {
                        isIncome = false
                        uncertain = !hasExplicitDr && decimalTokens.size >= 2
                    }
                }
            } else {
                val am = amountTokenRe.find(rest) ?: return@forEachIndexed
                amt = parseMoneyCell(am.groupValues[1])?.let { abs(it) } ?: 0.0
                val crDr = am.groupValues[2].lowercase(Locale.US)
                isIncome = crDr == "cr"
                uncertain = crDr.isBlank()
                desc = rest.substring(0, am.range.first).trim()
            }

            if (amt > 0.005) {
                parsed.add(
                    RawStatementLine(
                        rowKey = "pdf_${idx}_${dateYmd}_${MoneyUtils.round2(amt)}",
                        dateYmd = dateYmd,
                        description = desc.ifBlank { "Statement entry" }.take(80),
                        amount = MoneyUtils.round2(amt),
                        isIncome = isIncome,
                        directionUncertain = uncertain
                    )
                )
            }
        }
        return evaluateStatementCandidates(parsed, rules, existingTransactions, validCategories)
    }

    private data class RawStatementLine(
        val rowKey: String,
        val dateYmd: String,
        val description: String,
        val amount: Double,
        val isIncome: Boolean,
        val directionUncertain: Boolean
    )

    private fun evaluateStatementCandidates(
        rawRows: List<RawStatementLine>,
        rules: List<CategoryRuleEntity>,
        existingTransactions: List<TransactionEntity>,
        validCategories: Set<String>
    ): List<StatementRowCandidate> {
        val seenInBatch = mutableSetOf<String>()
        return rawRows.map { raw ->
            val normNote = normalizeNoteForDup(raw.description)
            val dupExisting = existingTransactions.firstOrNull { tx ->
                tx.date == raw.dateYmd &&
                    abs(tx.amount - raw.amount) < 0.01 &&
                    tx.isIncome == raw.isIncome &&
                    (normalizeNoteForDup(tx.note) == normNote ||
                        normalizeNoteForDup(tx.note).contains(normNote.take(12)) ||
                        normNote.contains(normalizeNoteForDup(tx.note).take(12)))
            }
            val batchKey = "${raw.dateYmd}|${MoneyUtils.round2(raw.amount)}|${raw.isIncome}|$normNote"
            val dupBatch = !seenInBatch.add(batchKey)

            val duplicateReason = when {
                dupExisting != null -> "Matches existing ledger entry (${dupExisting.note.take(24)})"
                dupBatch -> "Duplicate row inside this statement"
                else -> ""
            }
            val isDup = duplicateReason.isNotEmpty()

            val isTransfer = INTERNAL_TRANSFER_REGEX.containsMatchIn(raw.description)
            val probeTx = TransactionEntity(
                id = 0L,
                amount = raw.amount,
                category = "Other",
                isIncome = raw.isIncome,
                note = raw.description,
                tags = "",
                date = raw.dateYmd,
                paymentMode = ""
            )
            val classifiedKind = FinancialAnalyticsEngine.classifyTransaction(probeTx)
            val suggestedKind = when {
                isTransfer && classifiedKind == TransactionKind.CONSUMPTION_EXPENSE -> TransactionKind.INTERNAL_TRANSFER
                else -> classifiedKind
            }

            val ruleHit = rules.firstOrNull { r ->
                r.keyword.isNotBlank() && raw.description.contains(r.keyword.trim(), ignoreCase = true)
            }
            val guessedCat = when {
                raw.isIncome -> "Income"
                ruleHit != null && ruleHit.categoryName in validCategories -> ruleHit.categoryName
                else -> {
                    val g = MoneyUtils.guessCategory(raw.description, rules)
                    if (g in validCategories) g else "Other"
                }
            }

            val uncertain = raw.directionUncertain ||
                (!raw.isIncome && guessedCat == "Other" && ruleHit == null &&
                    suggestedKind == TransactionKind.CONSUMPTION_EXPENSE && !isTransfer)

            StatementRowCandidate(
                rowKey = raw.rowKey,
                dateYmd = raw.dateYmd,
                description = raw.description,
                amount = raw.amount,
                isIncome = raw.isIncome,
                category = guessedCat,
                suggestedKind = suggestedKind,
                isDuplicate = isDup,
                duplicateReason = duplicateReason,
                isInternalTransfer = isTransfer || suggestedKind == TransactionKind.INTERNAL_TRANSFER,
                isUncertain = uncertain,
                ruleMatched = ruleHit != null,
                selected = !isDup
            )
        }
    }

    fun buildTransactionsForImport(
        candidates: List<StatementRowCandidate>,
        accountKey: String,
        batchId: Long
    ): List<TransactionEntity> {
        val now = System.currentTimeMillis()
        return candidates
            .filter { it.selected && it.amount > 0.005 }
            .map { c ->
                val tagParts = mutableListOf("import", "batch:$batchId")
                if (c.isInternalTransfer) tagParts.add("transfer")
                if (c.isUncertain) tagParts.add("needs-review")
                TransactionEntity(
                    id = IdGenerator.nextId(),
                    amount = MoneyUtils.round2(c.amount),
                    category = if (c.isIncome) "Income" else c.category.ifBlank { "Other" },
                    isIncome = c.isIncome,
                    note = c.description.take(80),
                    tags = tagParts.joinToString(","),
                    date = c.dateYmd,
                    paymentMode = accountKey,
                    ref = c.ref,
                    txKind = when {
                        c.suggestedKind == TransactionKind.INTERNAL_TRANSFER -> TransactionKind.INTERNAL_TRANSFER.name
                        c.suggestedKind == TransactionKind.CREDIT_CARD_PAYMENT -> TransactionKind.CREDIT_CARD_PAYMENT.name
                        c.suggestedKind == TransactionKind.INVESTMENT_CONTRIBUTION -> TransactionKind.INVESTMENT_CONTRIBUTION.name
                        c.suggestedKind == TransactionKind.INSURANCE_PREMIUM -> TransactionKind.INSURANCE_PREMIUM.name
                        else -> ""
                    },
                    createdAt = now,
                    updatedAt = now,
                    importBatchId = batchId
                )
            }
    }

    private fun normalizeNoteForDup(note: String): String =
        note.lowercase(Locale.US).replace(Regex("""[^a-z0-9]"""), "")

    private fun findBytes(haystack: ByteArray, needle: String, fromIndex: Int): Int {
        val target = needle.toByteArray(StandardCharsets.ISO_8859_1)
        if (target.isEmpty() || fromIndex > haystack.size - target.size) return -1
        outer@ for (i in fromIndex..(haystack.size - target.size)) {
            for (j in target.indices) {
                if (haystack[i + j] != target[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun inflateBestEffort(compressed: ByteArray): ByteArray? = runCatching {
        val inflater = Inflater()
        inflater.setInput(compressed)
        val out = ByteArrayOutputStream(compressed.size * 2)
        val buf = ByteArray(2048)
        while (!inflater.finished()) {
            val count = inflater.inflate(buf)
            if (count == 0) {
                if (inflater.needsInput() || inflater.needsDictionary()) break
            } else {
                out.write(buf, 0, count)
            }
        }
        inflater.end()
        out.toByteArray()
    }.getOrNull()

    private fun extractTextOperators(content: String): String {
        val sb = StringBuilder()
        var i = 0
        val n = content.length
        while (i < n) {
            val ch = content[i]
            when {
                ch == '(' -> {
                    val end = readPdfLiteralString(content, i + 1, sb)
                    i = end
                }
                ch == '<' && i + 1 < n && content[i + 1] != '<' -> {
                    val close = content.indexOf('>', i + 1)
                    if (close > i) {
                        val hex = content.substring(i + 1, close).replace(Regex("""\s+"""), "")
                        sb.append(decodePdfHexString(hex))
                        i = close + 1
                    } else {
                        i++
                    }
                }
                ch == 'T' && i + 1 < n -> {
                    val next = content[i + 1]
                    if ((next == 'd' || next == 'D' || next == '*') &&
                        (i + 2 >= n || !content[i + 2].isLetter())
                    ) {
                        if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                        i += 2
                    } else if (next == 'j' && (i + 2 >= n || !content[i + 2].isLetter())) {
                        if (sb.isNotEmpty() && sb.last() != '\n' && sb.last() != ' ') sb.append(' ')
                        i += 2
                    } else if (next == 'J' && (i + 2 >= n || !content[i + 2].isLetter())) {
                        if (sb.isNotEmpty() && sb.last() != '\n' && sb.last() != ' ') sb.append(' ')
                        i += 2
                    } else {
                        i++
                    }
                }
                ch == 'E' && i + 1 < n && content[i + 1] == 'T' &&
                    (i + 2 >= n || content[i + 2].isWhitespace()) -> {
                    if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                    i += 2
                }
                else -> i++
            }
        }
        return sb.toString()
            .replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\n{2,}"""), "\n")
            .trim()
    }

    private fun readPdfLiteralString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        var depth = 1
        while (i < src.length && depth > 0) {
            val c = src[i]
            when {
                c == '\\' && i + 1 < src.length -> {
                    val esc = src[i + 1]
                    when (esc) {
                        'n' -> { out.append('\n'); i += 2 }
                        'r' -> { out.append(' '); i += 2 }
                        't' -> { out.append(' '); i += 2 }
                        '(', ')', '\\' -> { out.append(esc); i += 2 }
                        in '0'..'7' -> {
                            var octEnd = i + 2
                            while (octEnd < src.length && octEnd < i + 4 && src[octEnd] in '0'..'7') octEnd++
                            val code = src.substring(i + 1, octEnd).toIntOrNull(8) ?: 32
                            if (code in 32..126) out.append(code.toChar())
                            i = octEnd
                        }
                        else -> { out.append(esc); i += 2 }
                    }
                }
                c == '(' -> {
                    depth++
                    out.append('(')
                    i++
                }
                c == ')' -> {
                    depth--
                    if (depth > 0) out.append(')')
                    i++
                }
                else -> {
                    if (c.code in 32..126) out.append(c)
                    i++
                }
            }
        }
        return i
    }

    private fun decodePdfHexString(hex: String): String {
        if (hex.length < 2) return ""
        val padded = if (hex.length % 2 != 0) "${hex}0" else hex
        val bytes = ByteArray(padded.length / 2) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        } else {
            String(bytes, StandardCharsets.ISO_8859_1)
        }
    }
}
