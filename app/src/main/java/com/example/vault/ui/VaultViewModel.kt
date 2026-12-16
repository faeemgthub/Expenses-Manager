package com.example.vault.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccountEntity
import com.example.data.AppPreferences
import com.example.data.AssetEntity
import com.example.data.CreditCardEntity
import com.example.data.ExpenseDatabase
import com.example.data.InsuranceEntity
import com.example.data.IouEntity
import com.example.data.LoanEntity
import com.example.data.PreferencesRepository
import com.example.data.SavingsGoalEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.NetWorthBreakdown
import com.example.domain.SecurityUtils
import com.example.vault.data.*
import com.example.vault.domain.FamilyReadinessAssessment
import com.example.vault.domain.ReadinessCategoryKey
import com.example.vault.domain.ReadinessChecklistItem
import com.example.vault.domain.ReadinessHistoryDelta
import com.example.vault.domain.ReadinessScoringEngine
import com.example.vault.domain.ReviewIntervalConfig
import com.example.vault.domain.VaultDashboardSummary
import com.example.vault.domain.VaultSummaryCalculator
import com.example.vault.security.VaultSecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class VaultSection(val title: String) {
    DASHBOARD("Overview"),
    READINESS("Readiness"),
    MEMBERS("Family"),
    BANKS("Banks"),
    INVESTMENTS("Investments"),
    INSURANCE("Insurance"),
    ASSETS("Assets"),
    LIABILITIES("Liabilities"),
    DOCUMENTS("Documents"),
    NOMINEES("Nominees"),
    CONTACTS("Contacts"),
    INSTRUCTIONS("Emergency"),
    SECURITY("Access & Audit")
}

data class VaultUiState(
    val isPasscodeConfigured: Boolean = false,
    val isUnlocked: Boolean = false,
    val vaultBiometricEnabled: Boolean = false,
    val vaultFailedAttempts: Int = 0,
    val vaultLockoutUntilMs: Long = 0L,
    val vaultPasscodeError: String = "",
    val isAppPinConfigured: Boolean = false,
    val autoLockMinutes: Int = 3,
    val selectedSection: VaultSection = VaultSection.DASHBOARD,
    val selectedMemberId: Long? = null, // null = Family-Wide View
    val searchQuery: String = "",
    val revealSensitiveIds: Boolean = false,
    val currency: String = "₹",
    val hideBalances: Boolean = false,
    val customInvestmentCategories: List<String> = emptyList(),
    val members: List<VaultMember> = emptyList(),
    val bankAccounts: List<VaultBankAccount> = emptyList(),
    val investments: List<VaultInvestment> = emptyList(),
    val insurances: List<VaultInsurance> = emptyList(),
    val assets: List<VaultAsset> = emptyList(),
    val liabilities: List<VaultLiability> = emptyList(),
    val documents: List<VaultDocument> = emptyList(),
    val contacts: List<VaultContact> = emptyList(),
    val instructions: List<VaultInstruction> = emptyList(),
    val trustedContacts: List<VaultTrustedContact> = emptyList(),
    val nominees: List<VaultNominee> = emptyList(),
    val savedNomineeProfiles: List<SavedNomineeProfile> = emptyList(),
    val auditLogs: List<VaultAuditLog> = emptyList(),
    val expenseAccounts: List<AccountEntity> = emptyList(),
    val expenseLoans: List<LoanEntity> = emptyList(),
    val expenseCards: List<CreditCardEntity> = emptyList(),
    val expenseInsurances: List<InsuranceEntity> = emptyList(),
    val summary: VaultDashboardSummary = VaultSummaryCalculator.computeSummary(
        emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()
    ),
    val readiness: FamilyReadinessAssessment = ReadinessScoringEngine.evaluate(
        emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
        emptyList(), emptyList(), emptyList(), emptyList(), emptyList()
    ),
    val readinessSnapshots: List<VaultReadinessSnapshotEntity> = emptyList(),
    val readinessDelta: ReadinessHistoryDelta? = null,
    val reviewIntervals: ReviewIntervalConfig = ReviewIntervalConfig(),
    val unifiedNetWorth: NetWorthBreakdown = NetWorthBreakdown.EMPTY,
    val decryptionHealth: VaultDecryptionHealth = VaultDecryptionHealth()
) {
    val allInvestmentCategories: List<String>
        get() = (VaultConstants.DEFAULT_INVESTMENT_CATEGORIES + customInvestmentCategories).distinct()
}

class VaultViewModel(application: Application) : AndroidViewModel(application) {
    private val db = ExpenseDatabase.getInstance(application)
    private val vaultRepo = VaultRepository(db.vaultDao(), db)
    private val expenseDao = db.expenseDao()
    private val prefsRepo = PreferencesRepository(application)

    private val _isUnlocked = MutableStateFlow(false)
    private val _selectedSection = MutableStateFlow(VaultSection.DASHBOARD)
    private val _selectedMemberId = MutableStateFlow<Long?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _revealSensitiveIds = MutableStateFlow(false)
    private val _vaultPasscodeError = MutableStateFlow("")
    private var lastInteractionAt: Long = System.currentTimeMillis()
    private var backgroundedAt: Long = 0L

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private data class CoreRecordsBundle(
        val members: List<VaultMember>,
        val banks: List<VaultBankAccount>,
        val investments: List<VaultInvestment>,
        val insurances: List<VaultInsurance>,
        val assets: List<VaultAsset>
    )

    private data class SecondaryRecordsBundle(
        val liabilities: List<VaultLiability>,
        val documents: List<VaultDocument>,
        val contacts: List<VaultContact>,
        val instructions: List<VaultInstruction>,
        val trusted: List<VaultTrustedContact>,
        val audits: List<VaultAuditLog>,
        val snapshots: List<VaultReadinessSnapshotEntity> = emptyList(),
        val naEntries: List<VaultReadinessNaEntity> = emptyList(),
        val nominees: List<VaultNominee> = emptyList()
    )

    private data class ExpenseDataBundle(
        val accounts: List<AccountEntity>,
        val loans: List<LoanEntity>,
        val cards: List<CreditCardEntity>,
        val insurances: List<InsuranceEntity>,
        val prefs: AppPreferences,
        val goals: List<SavingsGoalEntity> = emptyList(),
        val ious: List<IouEntity> = emptyList(),
        val assets: List<AssetEntity> = emptyList()
    )

    private data class UiControlBundle(
        val unlocked: Boolean,
        val section: VaultSection,
        val memberId: Long?,
        val query: String,
        val revealIds: Boolean
    )

    private val coreFlow = combine(
        vaultRepo.membersFlow,
        vaultRepo.bankAccountsFlow,
        vaultRepo.investmentsFlow,
        vaultRepo.insurancesFlow,
        vaultRepo.assetsFlow
    ) { m, b, inv, ins, a -> CoreRecordsBundle(m, b, inv, ins, a) }

    private val secondaryFlow = combine(
        vaultRepo.liabilitiesFlow,
        vaultRepo.documentsFlow,
        vaultRepo.contactsFlow,
        vaultRepo.instructionsFlow,
        vaultRepo.trustedContactsFlow
    ) { l, d, c, i, t -> SecondaryRecordsBundle(l, d, c, i, t, emptyList()) }
        .combine(vaultRepo.auditLogsFlow) { bundle, logs -> bundle.copy(audits = logs) }
        .combine(vaultRepo.readinessSnapshotsFlow) { bundle, snaps -> bundle.copy(snapshots = snaps) }
        .combine(vaultRepo.readinessNaFlow) { bundle, na -> bundle.copy(naEntries = na) }
        .combine(vaultRepo.nomineesFlow) { bundle, noms -> bundle.copy(nominees = noms) }

    private val expenseFlow = combine(
        expenseDao.observeAccounts(),
        expenseDao.observeLoans(),
        expenseDao.observeCards(),
        expenseDao.observeInsurances(),
        prefsRepo.preferencesFlow
    ) { acc, loans, cards, ins, prefs -> ExpenseDataBundle(acc, loans, cards, ins, prefs) }
        .combine(expenseDao.observeGoals()) { bundle, goals -> bundle.copy(goals = goals) }
        .combine(expenseDao.observeIous()) { bundle, ious -> bundle.copy(ious = ious) }
        .combine(expenseDao.observeAssets()) { bundle, ast -> bundle.copy(assets = ast) }

    private val controlFlow = combine(
        _isUnlocked,
        _selectedSection,
        _selectedMemberId,
        _searchQuery,
        _revealSensitiveIds
    ) { u, s, m, q, r -> UiControlBundle(u, s, m, q, r) }

    val uiState: StateFlow<VaultUiState> = combine(
        coreFlow,
        secondaryFlow,
        expenseFlow,
        controlFlow,
        combine(vaultRepo.decryptionHealthFlow, _vaultPasscodeError) { dh, err -> dh to err }
    ) { core, sec, exp, ctrl, decPair ->
        val decHealth = decPair.first
        val passcodeErr = decPair.second
        val defaultMemberId = core.members.firstOrNull { it.relationship == "Self" }?.id
            ?: core.members.firstOrNull()?.id ?: 0L

        val resolvedBanks = VaultSummaryCalculator.resolveBankAccounts(core.banks, exp.accounts)
        val mergedInsurances = VaultSummaryCalculator.mergeInsurances(core.insurances, exp.insurances, defaultMemberId)
        val mergedLiabilities = VaultSummaryCalculator.mergeLiabilities(sec.liabilities, exp.loans, exp.cards, defaultMemberId)

        val summary = VaultSummaryCalculator.computeSummary(
            members = core.members,
            bankAccounts = resolvedBanks,
            investments = core.investments,
            insurances = mergedInsurances,
            assets = core.assets,
            liabilities = mergedLiabilities,
            documents = sec.documents,
            contacts = sec.contacts,
            selectedMemberId = ctrl.memberId,
            lastVaultReportAt = exp.prefs.lastVaultReportAt,
            nominees = sec.nominees
        )

        val reviewIntervals = ReviewIntervalConfig(
            bankMonths = exp.prefs.bankReviewMonths,
            investmentMonths = exp.prefs.investmentReviewMonths,
            insuranceMonths = exp.prefs.insuranceReviewMonths,
            nomineeMonths = exp.prefs.nomineeReviewMonths,
            propertyMonths = exp.prefs.propertyReviewMonths,
            contactMonths = exp.prefs.contactReviewMonths
        )
        val naByScope: Map<String, Map<String, String>> = sec.naEntries
            .groupBy { it.scopeKey }
            .mapValues { (_, list) -> list.associate { it.categoryKey to it.reason } }

        val readiness = ReadinessScoringEngine.evaluate(
            members = core.members,
            bankAccounts = resolvedBanks,
            investments = core.investments,
            insurances = mergedInsurances,
            assets = core.assets,
            liabilities = mergedLiabilities,
            documents = sec.documents,
            contacts = sec.contacts,
            instructions = sec.instructions,
            trustedContacts = sec.trusted,
            selectedMemberId = ctrl.memberId,
            confirmedNaByScope = naByScope,
            confirmedChecklistKeys = exp.prefs.readinessChecklistKeys,
            lastVaultReportAt = exp.prefs.lastVaultReportAt,
            reviewIntervals = reviewIntervals,
            nominees = sec.nominees
        )
        val scopeSnapshots = sec.snapshots.filter { it.scopeKey == readiness.scopeKey }
        val previousSnapshot = scopeSnapshots.firstOrNull { it.dateYmd != readiness.assessedDateYmd }
            ?: scopeSnapshots.drop(1).firstOrNull()
        val readinessDelta = previousSnapshot?.let {
            ReadinessScoringEngine.compareWithSnapshot(readiness, it)
        }

        val unifiedNw = FinancialAnalyticsEngine.computeNetWorth(
            accounts = exp.accounts,
            goals = exp.goals,
            ious = exp.ious,
            loans = exp.loans,
            cards = exp.cards,
            vaultBanks = core.banks,
            vaultInvestments = core.investments,
            vaultAssets = core.assets,
            vaultLiabilities = sec.liabilities,
            assets = exp.assets
        )

        VaultUiState(
            isPasscodeConfigured = !exp.prefs.vaultPasscodeHash.isNullOrBlank(),
            isUnlocked = ctrl.unlocked,
            vaultBiometricEnabled = exp.prefs.vaultBiometricEnabled,
            vaultFailedAttempts = exp.prefs.vaultFailedAttempts,
            vaultLockoutUntilMs = exp.prefs.vaultLockoutUntilMs,
            vaultPasscodeError = passcodeErr,
            isAppPinConfigured = !exp.prefs.pinHash.isNullOrBlank(),
            autoLockMinutes = exp.prefs.vaultAutoLockMinutes,
            selectedSection = ctrl.section,
            selectedMemberId = ctrl.memberId,
            searchQuery = ctrl.query,
            revealSensitiveIds = ctrl.revealIds,
            currency = exp.prefs.currency,
            hideBalances = exp.prefs.hideBalances,
            customInvestmentCategories = exp.prefs.customInvestmentCategories,
            members = core.members,
            bankAccounts = resolvedBanks,
            investments = core.investments,
            insurances = mergedInsurances,
            assets = core.assets,
            liabilities = mergedLiabilities,
            documents = sec.documents,
            contacts = sec.contacts,
            instructions = sec.instructions,
            trustedContacts = sec.trusted,
            nominees = sec.nominees,
            savedNomineeProfiles = VaultNomineeMemory.collectSavedProfiles(
                nominees = sec.nominees,
                bankAccounts = resolvedBanks,
                investments = core.investments,
                insurances = mergedInsurances,
                assets = core.assets,
                members = core.members
            ),
            auditLogs = sec.audits,
            expenseAccounts = exp.accounts,
            expenseLoans = exp.loans,
            expenseCards = exp.cards,
            expenseInsurances = exp.insurances,
            summary = summary,
            readiness = readiness,
            readinessSnapshots = scopeSnapshots,
            readinessDelta = readinessDelta,
            reviewIntervals = reviewIntervals,
            unifiedNetWorth = unifiedNw,
            decryptionHealth = decHealth
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VaultUiState()
    )

    fun showToast(msg: String) {
        _toastEvents.tryEmit(msg)
    }

    fun touchActivity() {
        lastInteractionAt = System.currentTimeMillis()
    }

    fun checkInactivityLock() {
        if (!_isUnlocked.value) return
        val timeoutMin = uiState.value.autoLockMinutes
        val elapsedMs = System.currentTimeMillis() - lastInteractionAt
        if (timeoutMin > 0 && elapsedMs > timeoutMin * 60_000L) {
            lockVault("Auto-locked after $timeoutMin min inactivity")
        }
    }

    fun onAppBackgrounded() {
        backgroundedAt = System.currentTimeMillis()
        if (_isUnlocked.value && uiState.value.autoLockMinutes == 0) {
            lockVault("Auto-locked when leaving app")
        }
        viewModelScope.launch(Dispatchers.IO) {
            VaultSecurityManager.wipeAllTempExports(getApplication())
        }
    }

    fun onAppForegrounded() {
        if (_isUnlocked.value && backgroundedAt > 0L) {
            val timeoutMs = uiState.value.autoLockMinutes * 60_000L
            if (timeoutMs == 0L || (System.currentTimeMillis() - backgroundedAt) >= timeoutMs) {
                lockVault("Session locked automatically")
            }
        }
        backgroundedAt = 0L
    }

    fun clearPasscodeError() {
        _vaultPasscodeError.value = ""
    }

    fun setupVaultPasscode(passcode: String, enableBiometric: Boolean) {
        if (passcode.length !in 4..8 || !passcode.all { it.isDigit() }) {
            showToast("Enter a 4 to 8 digit Vault Passcode")
            return
        }
        viewModelScope.launch {
            val (hash, salt) = withContext(Dispatchers.Default) {
                VaultSecurityManager.createVaultPasscodeHash(passcode)
            }
            prefsRepo.setVaultPasscode(hash, salt)
            prefsRepo.setVaultBiometricEnabled(enableBiometric)
            _vaultPasscodeError.value = ""
            _isUnlocked.value = true
            lastInteractionAt = System.currentTimeMillis()
            vaultRepo.logAudit("UNLOCK_SUCCESS", "Family Legacy Vault passcode configured and unlocked")
            showToast("Family Legacy Vault secured")
        }
    }

    fun changeVaultPasscode(
        currentPasscode: String,
        newPasscode: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        if (newPasscode.length !in 4..8 || !newPasscode.all { it.isDigit() }) {
            onResult(false, "Enter 4 to 8 digits for the new passcode")
            return
        }
        viewModelScope.launch {
            val snap = prefsRepo.getSnapshot()
            val curHash = snap.vaultPasscodeHash.orEmpty()
            val curSalt = snap.vaultPasscodeSalt.orEmpty()
            val verified = withContext(Dispatchers.Default) {
                VaultSecurityManager.verifyVaultPasscode(currentPasscode, curHash, curSalt)
            }
            if (!verified) {
                vaultRepo.logAudit("PASSCODE_CHANGE_FAILED", "Current Vault Passcode verification failed")
                onResult(false, "Current Vault Passcode is incorrect")
                return@launch
            }
            val (hash, salt) = withContext(Dispatchers.Default) {
                VaultSecurityManager.createVaultPasscodeHash(newPasscode)
            }
            prefsRepo.setVaultPasscode(hash, salt)
            vaultRepo.logAudit("PASSCODE_CHANGED", "Family Legacy Vault passcode updated")
            showToast("Vault Passcode updated")
            onResult(true, null)
        }
    }

    fun unlockWithPasscode(passcode: String, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val snap = prefsRepo.getSnapshot()
            val now = System.currentTimeMillis()
            if (snap.vaultLockoutUntilMs > now) {
                val remainingSec = ((snap.vaultLockoutUntilMs - now + 999L) / 1000L).coerceAtLeast(1L)
                _vaultPasscodeError.value = "Too many attempts. Try again in ${remainingSec}s."
                onResult(false)
                return@launch
            }
            val ok = withContext(Dispatchers.Default) {
                VaultSecurityManager.verifyVaultPasscode(
                    passcode,
                    snap.vaultPasscodeHash.orEmpty(),
                    snap.vaultPasscodeSalt.orEmpty()
                )
            }
            if (ok) {
                _vaultPasscodeError.value = ""
                _isUnlocked.value = true
                lastInteractionAt = now
                if (snap.vaultFailedAttempts > 0 || snap.vaultLockoutUntilMs > 0L) {
                    prefsRepo.setVaultLockoutState(0, 0L)
                }
                vaultRepo.logAudit("UNLOCK_SUCCESS", "Unlocked with Vault Passcode")
            } else {
                val nextFailures = snap.vaultFailedAttempts + 1
                val lockoutMs = SecurityUtils.computePinLockoutDurationMs(nextFailures)
                val lockoutUntil = if (lockoutMs > 0L) now + lockoutMs else 0L
                prefsRepo.setVaultLockoutState(nextFailures, lockoutUntil)
                _vaultPasscodeError.value = if (lockoutMs > 0L) {
                    val secs = lockoutMs / 1000L
                    "Incorrect passcode. Locked for ${secs}s after $nextFailures failed attempts."
                } else {
                    val left = (5 - nextFailures).coerceAtLeast(1)
                    "Incorrect Vault Passcode ($left attempt${if (left == 1) "" else "s"} before cooldown)"
                }
                vaultRepo.logAudit("UNLOCK_FAILED", "Incorrect Vault Passcode attempt #$nextFailures")
            }
            onResult(ok)
        }
    }

    fun unlockWithBiometricSuccess() {
        viewModelScope.launch {
            _vaultPasscodeError.value = ""
            _isUnlocked.value = true
            lastInteractionAt = System.currentTimeMillis()
            prefsRepo.setVaultLockoutState(0, 0L)
            vaultRepo.logAudit("UNLOCK_SUCCESS", "Unlocked with biometric authentication")
        }
    }

    /**
     * Non-destructive Vault Passcode recovery using the user's verified main App PIN.
     * Preserves all stored Vault records and Keystore ciphertext without deleting data.
     */
    fun recoverVaultWithAppPin(
        appPin: String,
        newPasscode: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        if (newPasscode.length !in 4..8 || !newPasscode.all { it.isDigit() }) {
            onResult(false, "New Vault Passcode must be 4 to 8 digits")
            return
        }
        viewModelScope.launch {
            val snap = prefsRepo.getSnapshot()
            val expectedPinHash = snap.pinHash
            if (expectedPinHash.isNullOrBlank()) {
                onResult(false, "Main App PIN is not set. Use Encrypted Backup Restore instead.")
                return@launch
            }
            val now = System.currentTimeMillis()
            if (snap.pinLockoutUntilMs > now) {
                val rem = ((snap.pinLockoutUntilMs - now + 999L) / 1000L).coerceAtLeast(1L)
                onResult(false, "App PIN cooldown active. Try again in ${rem}s.")
                return@launch
            }
            val verification = withContext(Dispatchers.Default) {
                SecurityUtils.verifyPin(appPin, expectedPinHash)
            }
            if (!verification.matched) {
                val nextFailures = snap.pinFailedAttempts + 1
                val lockoutMs = SecurityUtils.computePinLockoutDurationMs(nextFailures)
                val lockoutUntil = if (lockoutMs > 0L) now + lockoutMs else 0L
                prefsRepo.setPinLockoutState(nextFailures, lockoutUntil)
                vaultRepo.logAudit("PASSCODE_RECOVERY_FAILED", "App PIN check failed during Vault recovery")
                onResult(false, "Incorrect App PIN")
                return@launch
            }
            prefsRepo.setPinLockoutState(0, 0L)
            if (verification.needsMigration) {
                prefsRepo.setPinHash(SecurityUtils.hashPin(appPin))
            }
            val (hash, salt) = withContext(Dispatchers.Default) {
                VaultSecurityManager.createVaultPasscodeHash(newPasscode)
            }
            prefsRepo.setVaultPasscode(hash, salt)
            _vaultPasscodeError.value = ""
            _isUnlocked.value = true
            lastInteractionAt = now
            vaultRepo.logAudit("PASSCODE_RECOVERED", "Vault Passcode reset after App PIN verification")
            showToast("Vault Passcode updated & unlocked")
            onResult(true, null)
        }
    }

    /**
     * Non-destructive recovery from the lock gate using a passphrase-protected Family Vault backup.
     * Restores records, re-encrypts with this device's Keystore, and sets a fresh Vault Passcode.
     */
    fun recoverVaultFromBackup(
        payload: String,
        passphrase: String,
        newPasscode: String,
        onDone: (VaultRestoreReport) -> Unit,
        onError: (String) -> Unit
    ) {
        if (newPasscode.length !in 4..8 || !newPasscode.all { it.isDigit() }) {
            onError("New Vault Passcode must be 4 to 8 digits")
            return
        }
        viewModelScope.launch {
            try {
                val docsDir = VaultSecurityManager.secureDocsDir(getApplication())
                val report = withContext(Dispatchers.IO) {
                    vaultRepo.restoreEncryptedBackup(payload, passphrase, docsDir)
                }
                val (hash, salt) = withContext(Dispatchers.Default) {
                    VaultSecurityManager.createVaultPasscodeHash(newPasscode)
                }
                prefsRepo.setVaultPasscode(hash, salt)
                _vaultPasscodeError.value = ""
                _isUnlocked.value = true
                lastInteractionAt = System.currentTimeMillis()
                vaultRepo.logAudit("BACKUP_RECOVERY_UNLOCK", "Recovered Vault from encrypted backup (${report.totalRecordsRestored} records)")
                showToast("Vault restored & secured with new passcode")
                onDone(report)
            } catch (e: Exception) {
                onError(e.message ?: "Could not recover from backup")
            }
        }
    }

    fun lockVault(reason: String = "Locked by owner") {
        _isUnlocked.value = false
        _revealSensitiveIds.value = false
        viewModelScope.launch(Dispatchers.IO) {
            val wiped = VaultSecurityManager.wipeAllTempExports(getApplication())
            vaultRepo.logAudit("LOCKED", if (wiped > 0) "$reason ($wiped temp files wiped)" else reason)
        }
    }

    fun setVaultBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setVaultBiometricEnabled(enabled)
            vaultRepo.logAudit("SECURITY_SETTING", "Vault biometric unlock ${if (enabled) "enabled" else "disabled"}")
            showToast(if (enabled) "Vault biometric unlock enabled" else "Vault biometric unlock disabled")
        }
    }

    fun setVaultAutoLockMinutes(minutes: Int) {
        viewModelScope.launch {
            prefsRepo.setVaultAutoLockMinutes(minutes)
            showToast(if (minutes == 0) "Vault locks immediately in background" else "Auto-lock set to $minutes min")
        }
    }

    fun selectSection(section: VaultSection) {
        touchActivity()
        _selectedSection.value = section
    }

    fun selectMemberFilter(memberId: Long?) {
        touchActivity()
        _selectedMemberId.value = memberId
    }

    fun setSearchQuery(query: String) {
        touchActivity()
        _searchQuery.value = query
    }

    fun toggleRevealSensitiveIds() {
        touchActivity()
        _revealSensitiveIds.value = !_revealSensitiveIds.value
    }

    // ---- CRUD with Prohibited-Secret Screening ----

    fun saveMember(member: VaultMember, photoUri: Uri? = null) {
        VaultSecurityManager.detectProhibitedSecret(member.notes, member.idRefs, member.emergencyContact)?.let {
            showToast(it)
            return
        }
        viewModelScope.launch {
            var photoFile = member.photoFileName
            if (photoUri != null) {
                try {
                    val (internalName, _) = withContext(Dispatchers.IO) {
                        VaultSecurityManager.importEncryptedAttachment(getApplication(), photoUri)
                    }
                    if (photoFile.isNotBlank() && photoFile != internalName) {
                        withContext(Dispatchers.IO) {
                            VaultSecurityManager.secureDeleteStoredAttachment(getApplication(), photoFile)
                        }
                    }
                    photoFile = internalName
                } catch (e: Exception) {
                    showToast("Photo could not be saved: ${e.message}")
                }
            }
            vaultRepo.saveMember(member.copy(photoFileName = photoFile))
            showToast("Saved ${member.fullName}")
        }
    }

    fun deleteMember(member: VaultMember) {
        viewModelScope.launch {
            if (member.photoFileName.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    VaultSecurityManager.secureDeleteStoredAttachment(getApplication(), member.photoFileName)
                }
            }
            vaultRepo.deleteMember(member.id, member.fullName)
            if (_selectedMemberId.value == member.id) _selectedMemberId.value = null
            showToast("Removed ${member.fullName}")
        }
    }

    fun saveBankAccount(account: VaultBankAccount) {
        VaultSecurityManager.detectProhibitedSecret(account.notes, account.accountNumber, account.branchContact)?.let {
            showToast(it)
            return
        }
        viewModelScope.launch {
            vaultRepo.saveBankAccount(account)
            showToast("Saved ${account.bankName}")
        }
    }

    fun deleteBankAccount(account: VaultBankAccount) {
        viewModelScope.launch {
            vaultRepo.deleteBankAccount(account.id, "${account.bankName} (${account.accountType})")
            showToast("Deleted ${account.bankName}")
        }
    }

    fun saveInvestment(investment: VaultInvestment, isCustomCategory: Boolean = false) {
        VaultSecurityManager.detectProhibitedSecret(investment.notes, investment.accountOrFolio, investment.secondaryId)?.let {
            showToast(it)
            return
        }
        viewModelScope.launch {
            if (isCustomCategory && investment.category.isNotBlank()) {
                prefsRepo.addCustomInvestmentCategory(investment.category)
            }
            vaultRepo.saveInvestment(investment)
            showToast("Saved ${investment.institutionName}")
        }
    }

    fun deleteInvestment(investment: VaultInvestment) {
        viewModelScope.launch {
            vaultRepo.deleteInvestment(investment.id, "${investment.institutionName} (${investment.category})")
            showToast("Deleted ${investment.institutionName}")
        }
    }

    fun saveInsurance(insurance: VaultInsurance) {
        VaultSecurityManager.detectProhibitedSecret(insurance.notes, insurance.policyNumber)?.let {
            showToast(it)
            return
        }
        viewModelScope.launch {
            val clean = if (insurance.id < 0L) insurance.copy(id = 0L, isFromExpenseManager = false) else insurance
            vaultRepo.saveInsurance(clean)
            showToast("Saved ${insurance.insurer} policy")
        }
    }

    fun deleteInsurance(insurance: VaultInsurance) {
        if (insurance.isFromExpenseManager) {
            showToast("Synced from Expense Manager — edit or delete in Accounts tab")
            return
        }
        viewModelScope.launch {
            vaultRepo.deleteInsurance(insurance.id, "${insurance.insurer} (${insurance.section})")
            showToast("Deleted ${insurance.insurer} policy")
        }
    }

    fun saveAsset(asset: VaultAsset) {
        VaultSecurityManager.detectProhibitedSecret(asset.notes, asset.successionNotes, asset.storageLocation)?.let {
            showToast(it)
            return
        }
        viewModelScope.launch {
            vaultRepo.saveAsset(asset)
            showToast("Saved ${asset.description}")
        }
    }

    fun deleteAsset(asset: VaultAsset) {
        viewModelScope.launch {
            vaultRepo.deleteAsset(asset.id, asset.description)
            showToast("Deleted ${asset.description}")
        }
    }

    fun saveLiability(liability: VaultLiability) {
        VaultSecurityManager.detectProhibitedSecret(liability.notes, liability.accountRef)?.let {
            showToast(it)
            return
        }
        viewModelScope.launch {
            val clean = if (liability.id < 0L) liability.copy(id = 0L, isFromExpenseManager = false) else liability
            vaultRepo.saveLiability(clean)
            showToast("Saved ${liability.lender}")
        }
    }

    fun deleteLiability(liability: VaultLiability) {
        if (liability.isFromExpenseManager) {
            showToast("Synced from Expense Manager — manage in Accounts tab")
            return
        }
        viewModelScope.launch {
            vaultRepo.deleteLiability(liability.id, "${liability.lender} (${liability.liabilityType})")
            showToast("Deleted ${liability.lender}")
        }
    }

    fun saveDocumentWithUri(
        doc: VaultDocument,
        fileUri: Uri?,
        originalName: String?,
        mimeType: String?
    ) {
        VaultSecurityManager.detectProhibitedSecret(doc.notes, doc.physicalLocation)?.let {
            showToast(it)
            return
        }
        viewModelScope.launch {
            var internalFile = doc.internalFileName
            var fileSize = doc.fileSizeBytes
            var origName = doc.originalFileName
            var resolvedMime = doc.mimeType
            if (fileUri != null) {
                try {
                    val (stored, size) = withContext(Dispatchers.IO) {
                        VaultSecurityManager.importEncryptedAttachment(getApplication(), fileUri)
                    }
                    if (internalFile.isNotBlank() && internalFile != stored) {
                        withContext(Dispatchers.IO) {
                            VaultSecurityManager.secureDeleteStoredAttachment(getApplication(), internalFile)
                        }
                    }
                    internalFile = stored
                    fileSize = size
                    origName = originalName?.takeIf { it.isNotBlank() } ?: "attachment"
                    resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/pdf"
                } catch (e: Exception) {
                    showToast("Attachment failed: ${e.message}")
                    return@launch
                }
            }
            vaultRepo.saveDocument(
                doc.copy(
                    internalFileName = internalFile,
                    originalFileName = origName,
                    mimeType = resolvedMime,
                    fileSizeBytes = fileSize
                )
            )
            showToast("Document saved securely")
        }
    }

    fun deleteDocument(doc: VaultDocument) {
        viewModelScope.launch {
            if (doc.internalFileName.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    VaultSecurityManager.secureDeleteStoredAttachment(getApplication(), doc.internalFileName)
                }
            }
            vaultRepo.deleteDocument(doc.id, doc.title)
            showToast("Document securely deleted")
        }
    }

    fun prepareDocumentForViewing(doc: VaultDocument, onReady: (File, String) -> Unit) {
        if (doc.internalFileName.isBlank()) {
            showToast("No digital file attached (physical location reference only)")
            return
        }
        viewModelScope.launch {
            try {
                val ext = when {
                    doc.mimeType.contains("pdf", ignoreCase = true) -> "pdf"
                    doc.mimeType.contains("png", ignoreCase = true) -> "png"
                    doc.mimeType.contains("webp", ignoreCase = true) -> "webp"
                    doc.mimeType.contains("image", ignoreCase = true) -> "jpg"
                    else -> doc.originalFileName.substringAfterLast('.', "pdf")
                }
                val tempFile = withContext(Dispatchers.IO) {
                    VaultSecurityManager.decryptAttachmentToTempFile(getApplication(), doc.internalFileName, ext)
                }
                vaultRepo.logAudit("DOCUMENT_VIEWED", "Opened encrypted document: ${doc.title}")
                onReady(tempFile, doc.mimeType)
            } catch (e: Exception) {
                showToast("Could not decrypt document: ${e.message}")
            }
        }
    }

    fun saveContact(contact: VaultContact) {
        VaultSecurityManager.detectProhibitedSecret(contact.notes)?.let {
            showToast(it)
            return
        }
        viewModelScope.launch {
            vaultRepo.saveContact(contact)
            showToast("Saved contact ${contact.name}")
        }
    }

    fun deleteContact(contact: VaultContact) {
        viewModelScope.launch {
            vaultRepo.deleteContact(contact.id, contact.name)
            showToast("Deleted contact ${contact.name}")
        }
    }

    fun saveInstruction(instruction: VaultInstruction) {
        VaultSecurityManager.detectProhibitedSecret(instruction.content, instruction.title)?.let {
            showToast(it)
            return
        }
        viewModelScope.launch {
            vaultRepo.saveInstruction(instruction)
            showToast("Saved emergency instruction")
        }
    }

    fun toggleChecklistItem(item: VaultInstruction) {
        viewModelScope.launch {
            vaultRepo.saveInstruction(item.copy(isCompleted = !item.isCompleted))
        }
    }

    fun deleteInstruction(instruction: VaultInstruction) {
        viewModelScope.launch {
            vaultRepo.deleteInstruction(instruction.id, instruction.title)
            showToast("Removed instruction")
        }
    }

    fun saveTrustedContact(tc: VaultTrustedContact) {
        viewModelScope.launch {
            vaultRepo.saveTrustedContact(tc)
            showToast(if (tc.isRevoked) "Revoked access for ${tc.name}" else "Saved trusted contact ${tc.name}")
        }
    }

    fun revokeTrustedContact(tc: VaultTrustedContact) {
        viewModelScope.launch {
            vaultRepo.saveTrustedContact(tc.copy(isRevoked = true, revokedAt = System.currentTimeMillis()))
            showToast("Access revoked for ${tc.name}")
        }
    }

    fun deleteTrustedContact(tc: VaultTrustedContact) {
        viewModelScope.launch {
            vaultRepo.deleteTrustedContact(tc.id, tc.name)
            showToast("Removed trusted contact ${tc.name}")
        }
    }

    fun recordTrustedAccessView(tc: VaultTrustedContact) {
        viewModelScope.launch {
            vaultRepo.logAudit(
                action = "TRUSTED_VIEW",
                actor = "Owner + ${tc.name}",
                summary = "Verified emergency preview for ${tc.name} (${tc.permittedScopes.size} scopes)"
            )
        }
    }

    fun recordPdfExportAudit(reportTitle: String, passwordProtected: Boolean, masked: Boolean) {
        viewModelScope.launch {
            prefsRepo.markVaultReportExportedNow()
            val secLabel = buildString {
                append(if (passwordProtected) "Password-protected" else "Standard")
                append(if (masked) ", masked IDs" else ", full IDs revealed")
            }
            vaultRepo.logAudit("EXPORT_PDF", "Generated $reportTitle ($secLabel)")
        }
    }

    fun wipeTempExportsNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val count = VaultSecurityManager.wipeAllTempExports(getApplication())
            vaultRepo.logAudit("TEMP_FILES_WIPED", "Securely wiped $count temporary exported file(s)")
            withContext(Dispatchers.Main) {
                showToast("Securely wiped $count temporary file(s)")
            }
        }
    }

    fun exportEncryptedVaultBackup(passphrase: String, onReady: (String) -> Unit) {
        if (passphrase.length < VaultSecurityManager.MIN_BACKUP_PASSPHRASE_LENGTH) {
            showToast("Passphrase must be at least ${VaultSecurityManager.MIN_BACKUP_PASSPHRASE_LENGTH} characters")
            return
        }
        viewModelScope.launch {
            try {
                val docsDir = VaultSecurityManager.secureDocsDir(getApplication())
                val payload = withContext(Dispatchers.IO) {
                    vaultRepo.exportEncryptedBackup(passphrase, docsDir)
                }
                onReady(payload)
            } catch (e: Exception) {
                showToast("Backup failed: ${e.message}")
            }
        }
    }

    fun previewEncryptedVaultBackup(
        payload: String,
        passphrase: String,
        onPreviewReady: (VaultBackupPreview) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val preview = withContext(Dispatchers.IO) {
                    vaultRepo.previewEncryptedBackup(payload, passphrase)
                }
                onPreviewReady(preview)
            } catch (e: Exception) {
                onError("Could not decrypt or verify backup — check your passphrase and file integrity.")
            }
        }
    }

    fun restoreEncryptedVaultBackup(
        payload: String,
        passphrase: String,
        onDone: (VaultRestoreReport) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val docsDir = VaultSecurityManager.secureDocsDir(getApplication())
                val report = withContext(Dispatchers.IO) {
                    vaultRepo.restoreEncryptedBackup(payload, passphrase, docsDir)
                }
                showToast("Family Legacy Vault restored (${report.totalRecordsRestored} records)")
                onDone(report)
            } catch (e: Exception) {
                showToast("Restore failed: ${e.message ?: "check passphrase & file"}")
            }
        }
    }

    // ---- Family Financial Readiness Score Actions ----

    fun captureReadinessSnapshot(manual: Boolean = true) {
        touchActivity()
        viewModelScope.launch {
            val current = uiState.value.readiness
            val existing = uiState.value.readinessSnapshots
            val latest = existing.firstOrNull()
            // Avoid duplicate automated snapshots on the same day with identical score
            if (!manual && latest != null && latest.dateYmd == current.assessedDateYmd && latest.overallScore == current.overallScore) {
                return@launch
            }
            val prevForComparison = existing.firstOrNull { it.dateYmd != current.assessedDateYmd } ?: latest
            val snapshot = ReadinessScoringEngine.buildSnapshotEntity(current, prevForComparison)
            vaultRepo.saveReadinessSnapshot(snapshot)
            if (manual) {
                vaultRepo.logAudit(
                    "READINESS_SNAPSHOT",
                    "Saved readiness snapshot: ${current.overallScore}/100 (${current.scopeLabel})"
                )
                showToast("Readiness snapshot saved (${current.overallScore}/100)")
            }
        }
    }

    fun setCategoryNotApplicable(
        category: ReadinessCategoryKey,
        notApplicable: Boolean,
        reason: String = ""
    ) {
        touchActivity()
        val scopeKey = uiState.value.readiness.scopeKey
        viewModelScope.launch {
            vaultRepo.setCategoryNotApplicable(scopeKey, category.name, notApplicable, reason)
            showToast(
                if (notApplicable) "${category.shortTitle} marked Not Applicable"
                else "${category.shortTitle} restored to Readiness Score"
            )
        }
    }

    fun toggleReadinessChecklistItem(item: ReadinessChecklistItem) {
        touchActivity()
        if (!item.hasSupportingEvidence) {
            showToast("Add supporting records first: ${item.evidenceSummary}")
            return
        }
        if (!item.requiresManualConfirmation) {
            showToast("Automatically verified from your stored records")
            return
        }
        viewModelScope.launch {
            val next = !item.isCompleted
            prefsRepo.toggleReadinessChecklistKey(item.key, next)
            vaultRepo.logAudit(
                "READINESS_CHECKLIST",
                "${if (next) "Completed" else "Unchecked"} readiness checklist item: ${item.label}"
            )
        }
    }

    fun saveReadinessReviewIntervals(config: ReviewIntervalConfig) {
        touchActivity()
        viewModelScope.launch {
            prefsRepo.setReadinessReviewIntervals(
                bankMonths = config.bankMonths,
                investmentMonths = config.investmentMonths,
                insuranceMonths = config.insuranceMonths,
                nomineeMonths = config.nomineeMonths,
                propertyMonths = config.propertyMonths,
                contactMonths = config.contactMonths
            )
            vaultRepo.logAudit("READINESS_INTERVALS", "Updated readiness review intervals")
            showToast("Review intervals updated")
        }
    }

    fun recordReadinessPdfExportAudit(passwordProtected: Boolean, masked: Boolean) {
        viewModelScope.launch {
            val score = uiState.value.readiness.overallScore
            val secLabel = buildString {
                append(if (passwordProtected) "Password-protected" else "Standard")
                append(if (masked) ", masked" else ", full details")
            }
            vaultRepo.logAudit(
                "EXPORT_READINESS_PDF",
                "Generated Family Readiness Report (Score $score/100 · $secLabel)"
            )
        }
    }

    // ---- Dedicated Family Legacy Vault Nominee Management ----

    fun saveNominee(
        nominee: VaultNominee,
        sourceInsurance: VaultInsurance? = null,
        onSaved: () -> Unit = {}
    ) {
        touchActivity()
        VaultSecurityManager.detectProhibitedSecret(
            nominee.notes, nominee.contact, nominee.address, nominee.guardianContact
        )?.let {
            showToast(it)
            return
        }
        viewModelScope.launch {
            // If attaching a nominee to a synced Expense Manager insurance (negative temporary ID),
            // persist it cleanly in vault_insurances first so the nominee links to a real Vault record ID.
            var resolvedRecordId = nominee.recordId
            if (nominee.recordType == VaultNomineeRecordType.INSURANCE && resolvedRecordId < 0L) {
                val baseIns = sourceInsurance
                    ?: uiState.value.insurances.firstOrNull { it.id == resolvedRecordId }
                if (baseIns != null) {
                    resolvedRecordId = vaultRepo.saveInsuranceReturningId(
                        baseIns.copy(id = 0L, isFromExpenseManager = false)
                    )
                }
            }
            val candidate = nominee.copy(recordId = resolvedRecordId)
            val existingForRecord = vaultRepo.getNomineesForRecord(candidate.recordType, candidate.recordId)
            val validation = VaultNomineeValidator.validate(candidate, existingForRecord)
            if (!validation.isValid) {
                showToast(validation.errorMessage ?: "Invalid nominee details")
                return@launch
            }
            vaultRepo.saveNominee(candidate)
            val msg = when {
                candidate.status == VaultNomineeStatus.NOT_APPLICABLE -> "Nomination marked as Not Applicable"
                validation.warningMessage != null -> "Saved ${candidate.fullName} · ${validation.warningMessage}"
                else -> "Saved nominee ${candidate.fullName}"
            }
            showToast(msg)
            onSaved()
        }
    }

    fun deleteNominee(nominee: VaultNominee) {
        touchActivity()
        viewModelScope.launch {
            vaultRepo.deleteNominee(nominee)
            showToast("Removed nominee ${nominee.fullName.ifBlank { "entry" }}")
        }
    }

    fun markRecordNomineeNotApplicable(
        recordType: String,
        recordId: Long,
        memberId: Long,
        reason: String = "",
        sourceInsurance: VaultInsurance? = null
    ) {
        touchActivity()
        viewModelScope.launch {
            var resolvedRecordId = recordId
            if (recordType == VaultNomineeRecordType.INSURANCE && resolvedRecordId < 0L) {
                val baseIns = sourceInsurance
                    ?: uiState.value.insurances.firstOrNull { it.id == resolvedRecordId }
                if (baseIns != null) {
                    resolvedRecordId = vaultRepo.saveInsuranceReturningId(
                        baseIns.copy(id = 0L, isFromExpenseManager = false)
                    )
                }
            }
            vaultRepo.markRecordNomineeNotApplicable(recordType, resolvedRecordId, memberId, reason)
            showToast("Marked nomination as Not Applicable")
        }
    }
}
