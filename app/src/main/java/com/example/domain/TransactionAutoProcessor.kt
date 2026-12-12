package com.example.domain

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.*
import com.example.widget.TodaySpendWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/**
 * Background transaction detection & auto-logging engine shared by SMS BroadcastReceiver,
 * NotificationListenerService, and on-demand SMS inbox scanner.
 * Processes, categorizes, matches credit cards/accounts, deduplicates, persists to Room,
 * updates Home Screen Widgets, triggers Drive Auto-Sync, and posts an instant review alert—
 * all without needing the app open.
 */
object TransactionAutoProcessor {
    const val CHANNEL_AUTO_TX = "auto_detected_transactions"
    const val EXTRA_EDIT_TX_ID = "com.example.EXTRA_EDIT_TX_ID"
    private val processMutex = Mutex()

    private val IGNORE_PATTERNS = Regex(
        """\b(otp|one[\s-]*time[\s-]*password|verification\s*code|security\s*code|login\s*code|do\s*not\s*share|cvv|mpin|pre-?approved|apply\s*now|cashback\s*up\s*to|flat\s*\d+%\s*off|limited\s*period\s*offer|loan\s*offer|credit\s*limit\s*increase|win\s*rs|self[\s-]*transfer|own\s*account|transferred\s+to\s+own|between\s+own\s+accounts|auto[\s-]*sweep)\b""",
        RegexOption.IGNORE_CASE
    )

    private val AMOUNT_REGEX = Regex(
        """(?:rs\.?|inr|₹|\$|usd|€|eur|£|gbp)\s*([\d,]+(?:\.\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val DEBIT_REGEX = Regex(
        """\b(debited|spent|paid|sent|withdrawn|purchase|purchased|txn|charged|deducted|payment\s+of|you\s+paid|paid\s+to|debited\s+by|dr\.?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val CREDIT_REGEX = Regex(
        """\b(credited|received|deposited|refund|refunded|salary|cr\.?|received\s+from|credited\s+by|cashback\s+credited)\b""",
        RegexOption.IGNORE_CASE
    )
    private val CARD_LAST4_REGEX = Regex(
        """(?:card|xx+|x{2,4}|\*{2,4}|ending(?:\s*(?:with|in))?|a/c\s*(?:no\.?)?\s*[x*]*)\s*[-:#]?\s*(\d{4})\b""",
        RegexOption.IGNORE_CASE
    )
    private val CARD_KEYWORD_REGEX = Regex(
        """\b(credit\s*card|cc\b|visa|mastercard|rupay\s*credit|amex)\b""",
        RegexOption.IGNORE_CASE
    )
    private val MERCHANT_REGEX = Regex(
        """(?:\bto\b|\bat\b|\bfrom\b|\bvia\b|info[:-]?|vpa[:-]?|merchant[:-]?)\s+([A-Za-z0-9][A-Za-z0-9 &._@/-]{1,32})""",
        RegexOption.IGNORE_CASE
    )
    private val TRIM_TAIL_REGEX = Regex(
        """\s+(on|ref|upi|avl|bal|avail|is|via|using|through|from|for\s+upi|not\s+you|call|if\s+not)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val REF_REGEX = Regex(
        """(?:upi\s*ref(?:erence)?(?:\s*no)?|ref(?:erence)?\s*no\.?|rrn|utr|txnid|ref)\s*[:.#-]?\s*([A-Za-z0-9]{6,24})""",
        RegexOption.IGNORE_CASE
    )

    fun parseMessage(
        rawText: String,
        rules: List<CategoryRuleEntity>,
        cards: List<CreditCardEntity>,
        accounts: List<AccountEntity>,
        sourceTag: String,
        sourceLabel: String,
        fallbackDateYmd: String = MoneyUtils.todayYmd()
    ): TransactionEntity? {
        val text = rawText.replace('\n', ' ').replace(Regex("""\s+"""), " ").trim()
        if (text.length < 10 || text.length > 1200) return null
        if (IGNORE_PATTERNS.containsMatchIn(text)) return null

        val amtMatch = AMOUNT_REGEX.find(text) ?: return null
        val isDebit = DEBIT_REGEX.containsMatchIn(text)
        val isCredit = CREDIT_REGEX.containsMatchIn(text) && !isDebit
        if (!isDebit && !isCredit) return null

        val amount = amtMatch.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        if (amount <= 0.0 || amount > 100_000_000.0) return null

        // Match credit card by last 4 digits or credit card keyword; else default to primary bank account
        val matchedCard = findMatchingCard(text, cards)
        val paymentMode = when {
            matchedCard != null && !isCredit -> "c:${matchedCard.id}"
            accounts.isNotEmpty() -> "a:${accounts.first().id}"
            else -> "a:1"
        }

        val merchant = MERCHANT_REGEX.find(text)?.groupValues?.get(1)
            ?.replace(TRIM_TAIL_REGEX, "")
            ?.trim(' ', '.', ',', '-', ':')
            ?.take(36)
            ?.ifBlank { null }
            ?: sourceLabel.ifBlank { if (isCredit) "Auto Credit" else "Auto Expense" }

        val ref = REF_REGEX.find(text)?.groupValues?.get(1)
        val parsedDate = MoneyUtils.parseSmsDate(text).ifBlank { fallbackDateYmd }
        val category = if (isCredit) "Income" else MoneyUtils.guessCategory("$merchant $text", rules)
        val tags = buildList {
            add("auto")
            add(sourceTag)
            if (matchedCard != null) add("card:${matchedCard.id}")
        }.joinToString(",")

        return TransactionEntity(
            id = System.currentTimeMillis(),
            amount = MoneyUtils.round2(amount),
            category = category,
            isIncome = isCredit,
            note = merchant,
            tags = tags,
            date = parsedDate,
            paymentMode = paymentMode,
            ref = ref
        )
    }

    private fun findMatchingCard(text: String, cards: List<CreditCardEntity>): CreditCardEntity? {
        if (cards.isEmpty()) return null
        val matches = CARD_LAST4_REGEX.findAll(text).map { it.groupValues[1] }.toList()
        for (last4 in matches) {
            cards.firstOrNull { it.last4.isNotBlank() && it.last4.trim() == last4 }?.let { return it }
        }
        if (CARD_KEYWORD_REGEX.containsMatchIn(text)) {
            val lower = text.lowercase(Locale.US)
            cards.firstOrNull { lower.contains(it.name.lowercase(Locale.US)) }?.let { return it }
            return cards.first()
        }
        return null
    }

    /**
     * Processes a single incoming SMS or Notification payload completely in the background.
     * Returns the saved TransactionEntity if logged, or null if ignored/duplicate.
     */
    suspend fun processIncomingMessage(
        context: Context,
        rawText: String,
        sourceTag: String,
        sourceLabel: String
    ): TransactionEntity? = withContext(Dispatchers.IO) {
        processMutex.withLock {
            val appCtx = context.applicationContext
            val db = ExpenseDatabase.getInstance(appCtx)
            val dao = db.expenseDao()
            val prefsRepo = PreferencesRepository(appCtx)
            val repo = ExpenseRepository(dao, prefsRepo)

            repo.initializeAndRunRecurring()
            val prefs = prefsRepo.getSnapshot()
            if (sourceTag == "sms" && !prefs.autoSmsDetect) return@withLock null
            if (sourceTag == "notif" && !prefs.autoNotifDetect) return@withLock null

            val rules = dao.getAllRules()
            val cards = dao.getAllCards()
            val accounts = dao.getAllAccounts()

            val parsed = parseMessage(
                rawText = rawText,
                rules = rules,
                cards = cards,
                accounts = accounts,
                sourceTag = sourceTag,
                sourceLabel = sourceLabel
            ) ?: return@withLock null

            // Deduplicate against existing ref OR same (amount, isIncome, date) logged within last 3 minutes
            val existing = dao.getAllTransactions()
            val nowMs = System.currentTimeMillis()
            val isDuplicate = existing.any { tx ->
                (!parsed.ref.isNullOrBlank() && tx.ref == parsed.ref) ||
                    (tx.date == parsed.date &&
                        tx.isIncome == parsed.isIncome &&
                        abs(tx.amount - parsed.amount) < 0.01 &&
                        abs(nowMs - tx.id) < 180_000L)
            }
            if (isDuplicate) return@withLock null

            val toSave = parsed.copy(id = nowMs)
            repo.saveTransaction(toSave, null)
            repo.incrementAutoDetectedCount(1)

            // Immediately refresh Home Screen Widgets
            TodaySpendWidgetProvider.updateAllWidgets(appCtx)

            // Sync to Google Drive silently in background if linked & auto-sync enabled
            if (prefs.autoDriveSync && prefs.driveSyncUri.isNotBlank()) {
                try {
                    val json = repo.exportBackupJson()
                    val res = GoogleDriveSyncManager.writeBackupToUri(
                        appCtx,
                        Uri.parse(prefs.driveSyncUri),
                        json
                    )
                    if (res.isSuccess) {
                        repo.markDriveSyncNow()
                    }
                } catch (_: Exception) {
                    // Best-effort background sync
                }
            }

            // Post non-intrusive review notification
            postAutoDetectedNotification(appCtx, toSave, prefs.currency, sourceTag)
            toSave
        }
    }

    data class ScannedSmsCandidate(
        val id: Long,
        val tx: TransactionEntity,
        val sender: String,
        val rawSnippet: String
    )

    /**
     * Scans recent SMS messages from the device inbox (requires READ_SMS permission) and returns
     * candidate bank/UPI transactions for explicit user confirmation — never auto-saving or
     * auto-deducting from current account balances.
     */
    suspend fun findRecentSmsCandidates(
        context: Context,
        daysBack: Int = 7
    ): List<ScannedSmsCandidate> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val hasRead = ContextCompat.checkSelfPermission(appCtx, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        if (!hasRead) return@withContext emptyList()

        processMutex.withLock {
            val db = ExpenseDatabase.getInstance(appCtx)
            val dao = db.expenseDao()
            val prefsRepo = PreferencesRepository(appCtx)
            val repo = ExpenseRepository(dao, prefsRepo)
            repo.initializeAndRunRecurring()

            val rules = dao.getAllRules()
            val cards = dao.getAllCards()
            val accounts = dao.getAllAccounts()
            val existing = dao.getAllTransactions().toMutableList()

            val cutoffMs = System.currentTimeMillis() - (daysBack.toLong() * 86_400_000L)
            val candidates = mutableListOf<ScannedSmsCandidate>()
            var seq = 0L

            try {
                appCtx.contentResolver.query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                    "${Telephony.Sms.DATE} >= ?",
                    arrayOf(cutoffMs.toString()),
                    "${Telephony.Sms.DATE} DESC"
                )?.use { cursor ->
                    val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                    val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
                    val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                    var scanned = 0
                    while (cursor.moveToNext() && scanned < 250) {
                        scanned++
                        val sender = if (addrIdx >= 0) cursor.getString(addrIdx).orEmpty() else ""
                        val body = if (bodyIdx >= 0) cursor.getString(bodyIdx).orEmpty() else ""
                        val dateMs = if (dateIdx >= 0) cursor.getLong(dateIdx) else System.currentTimeMillis()
                        if (body.isBlank()) continue

                        val cal = java.util.Calendar.getInstance().apply { timeInMillis = dateMs }
                        val smsYmd = MoneyUtils.formatYmd(
                            cal.get(java.util.Calendar.YEAR),
                            cal.get(java.util.Calendar.MONTH),
                            cal.get(java.util.Calendar.DAY_OF_MONTH)
                        )
                        val parsed = parseMessage(
                            rawText = body,
                            rules = rules,
                            cards = cards,
                            accounts = accounts,
                            sourceTag = "sms",
                            sourceLabel = sender.take(18).ifBlank { "Bank SMS" },
                            fallbackDateYmd = smsYmd
                        ) ?: continue

                        val isDup = existing.any { tx ->
                            (!parsed.ref.isNullOrBlank() && tx.ref == parsed.ref) ||
                                (tx.date == parsed.date &&
                                    tx.isIncome == parsed.isIncome &&
                                    abs(tx.amount - parsed.amount) < 0.01 &&
                                    tx.note.equals(parsed.note, ignoreCase = true))
                        }
                        if (isDup) continue

                        val candidateId = System.currentTimeMillis() + (seq++)
                        val finalTx = parsed.copy(id = candidateId)
                        existing.add(finalTx)
                        candidates.add(
                            ScannedSmsCandidate(
                                id = candidateId,
                                tx = finalTx,
                                sender = sender.ifBlank { "Bank SMS" },
                                rawSnippet = body.replace(Regex("""\s+"""), " ").trim().take(160)
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                // Provider unavailable or permission revoked
            }

            candidates
        }
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_AUTO_TX,
                "Auto-Detected Transactions",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Confirms expenses and income automatically logged from SMS or bank notifications."
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun postAutoDetectedNotification(
        context: Context,
        tx: TransactionEntity,
        currency: String,
        sourceTag: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        ensureNotificationChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_EDIT_TX_ID, tx.id)
        }
        val pi = PendingIntent.getActivity(
            context,
            (tx.id % Int.MAX_VALUE).toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val sign = if (tx.isIncome) "+" else "-"
        val sourceText = if (sourceTag == "sms") "SMS" else "Notification"
        val title = "Auto-logged $sign${MoneyUtils.formatMoney(tx.amount, currency)} · ${tx.category}"
        val body = "${tx.note} (detected via $sourceText). Tap to review or edit."

        val notif = NotificationCompat.Builder(context, CHANNEL_AUTO_TX)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify((tx.id % 100_000L).toInt() + 8000, notif)
        } catch (_: SecurityException) {
            // Permission revoked
        }
    }
}
