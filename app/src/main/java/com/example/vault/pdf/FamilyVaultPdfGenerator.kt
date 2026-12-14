package com.example.vault.pdf

import android.content.Context
import com.example.vault.security.VaultSecurityManager
import com.example.vault.ui.VaultUiState
import java.io.File
import java.io.OutputStream
import java.util.UUID

data class GeneratedPdfResult(
    val file: File,
    val fileName: String,
    val displayLocation: String,
    val reportTitle: String,
    val encryptionSpec: String = PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL
)

/**
 * Institutional wealth-management PDF dossier generator for the Family Legacy Vault.
 *
 * Architecture:
 * - [VaultDossierDataBuilder]: Single-source-of-truth financial calculations, full unmasked identifiers,
 *   strict DD-MM-YYYY date validation, and Indian 2-decimal currency formatting.
 * - [VaultPdfWriter]: Deep Navy + Copper/Bronze typography, Unicode-safe sans-serif font (₹ & Hindi),
 *   auto-paginating non-splitting tables/cards, vector charts, and two-pass TOC & "Page X of Y" footers.
 * - [VaultPdfFinancialSections] & [VaultPdfLegacySections]: Modular rendering of all 24 dossier sections.
 * - [PdfPasswordEncryptor]: Mandatory ISO 32000-2 V=5 R=6 (AES-256) password encryption without exception.
 *
 * Security guarantees:
 * - Never generates or writes an unencrypted Family Vault PDF.
 * - Encrypts in memory before writing a single byte to disk or stream.
 * - Never logs, persists, or prints the user's PDF password.
 */
object FamilyVaultPdfGenerator {

    fun suggestedFileName(config: VaultPdfConfig): String {
        val slug = config.reportType.name.lowercase().replace('_', '-')
        val safeDate = VaultDossierDataBuilder.validatedYmdOrNull(config.reportDateYmd)
            ?: com.example.domain.MoneyUtils.todayYmd()
        return "Family-Legacy-Vault-$slug-$safeDate.pdf"
    }

    fun generateToTempFile(
        context: Context,
        state: VaultUiState,
        config: VaultPdfConfig
    ): File = generateEncryptedFileWithMetadata(context, state, config).file

    fun generateEncryptedFileWithMetadata(
        context: Context,
        state: VaultUiState,
        config: VaultPdfConfig
    ): GeneratedPdfResult {
        val encryptedBytes = generatePdfBytes(context, state, config)
        val slug = config.reportType.name.lowercase().replace('_', '-')
        val safeDate = VaultDossierDataBuilder.validatedYmdOrNull(config.reportDateYmd)
            ?: com.example.domain.MoneyUtils.todayYmd()
        val fileName = "Family-Legacy-Vault-$slug-$safeDate-${UUID.randomUUID().toString().take(4)}.pdf"
        val file = VaultSecurityManager.resolveConfinedFile(
            VaultSecurityManager.tempExportDir(context),
            fileName
        )
        try {
            file.writeBytes(encryptedBytes)
        } catch (t: Throwable) {
            VaultSecurityManager.secureDeleteFile(file)
            throw t
        }
        return GeneratedPdfResult(
            file = file,
            fileName = fileName,
            displayLocation = "App Secure Export Cache / $fileName",
            reportTitle = config.resolvedTitle,
            encryptionSpec = PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL
        )
    }

    fun writeToStream(
        context: Context,
        state: VaultUiState,
        config: VaultPdfConfig,
        output: OutputStream
    ) {
        val encryptedBytes = generatePdfBytes(context, state, config)
        output.write(encryptedBytes)
        output.flush()
    }

    /**
     * Generates a genuine AES-256 (ISO 32000-2 V=5, R=6) encrypted PDF byte array.
     * Throws [IllegalArgumentException] if a valid password is not provided — there is no bypass.
     */
    fun generatePdfBytes(
        @Suppress("UNUSED_PARAMETER") context: Context,
        state: VaultUiState,
        config: VaultPdfConfig
    ): ByteArray {
        val cleanPwd = config.pdfPassword.trim()
        require(cleanPwd.length >= PdfPasswordEncryptor.MIN_PASSWORD_LENGTH) {
            "Mandatory PDF password protection requires at least ${PdfPasswordEncryptor.MIN_PASSWORD_LENGTH} characters."
        }

        val dossier = VaultDossierDataBuilder.build(state, config)

        // Pass 1: Measure exact section page numbers and total page count for TOC & "Page X of Y"
        val pass1 = renderDocument(dossier, tocEntries = null, knownTotalPages = 0)
        // Pass 2: Render final document with accurate TOC page numbers and "Page X of Y" footers
        val pass2 = renderDocument(
            d = dossier,
            tocEntries = pass1.toc,
            knownTotalPages = pass1.totalPages
        )

        val plainBytes = pass2.bytes
        return try {
            PdfPasswordEncryptor.encryptPdf(
                plainPdfBytes = plainBytes,
                userPassword = cleanPwd,
                ownerPassword = cleanPwd
            )
        } finally {
            plainBytes.fill(0)
        }
    }

    private data class RenderPassResult(
        val bytes: ByteArray,
        val toc: List<PdfTocEntry>,
        val totalPages: Int
    )

    private fun renderDocument(
        d: VaultDossierData,
        tocEntries: List<PdfTocEntry>?,
        knownTotalPages: Int
    ): RenderPassResult {
        val cfg = d.config
        val w = VaultPdfWriter(
            headerTitle = d.reportTitle,
            reportDateDisplay = d.reportDateDisplay,
            knownTotalPages = knownTotalPages
        )

        var secIndex = 0
        fun nextSec(): String {
            secIndex += 1
            return secIndex.toString().padStart(2, '0')
        }

        val cats = cfg.includedCategories
        fun includeCustom(cat: VaultPdfCategory): Boolean = cats.contains(cat)

        fun renderInvestmentSections() {
            VaultPdfFinancialSections.drawInvestmentCategorySection(
                w = w,
                d = d,
                secNum = nextSec(),
                title = "Mutual Funds",
                subtitle = "Full folio numbers, AMC & scheme names, valuation source, nominees, and support details.",
                primaryIdLabel = "Full Folio Number",
                secondaryIdLabel = "Platform / Registrar / Advisor",
                records = d.mutualFunds,
                emptySuggestion = "Record AMC name, full folio number, scheme name, approximate value, and registered nominee."
            )
            VaultPdfFinancialSections.drawInvestmentCategorySection(
                w = w,
                d = d,
                secNum = nextSec(),
                title = "Demat & Shares",
                subtitle = "Full BO ID / Demat account numbers, DP ID, broker details, holdings reference, and nominees.",
                primaryIdLabel = "Full Demat Account / BO ID",
                secondaryIdLabel = "DP ID / Client ID",
                records = d.dematShares,
                emptySuggestion = "Record broker, depository (CDSL/NSDL), full BO ID / DP ID, client ID, and nominee."
            )
            VaultPdfFinancialSections.drawInvestmentCategorySection(
                w = w,
                d = d,
                secNum = nextSec(),
                title = "EPF (Employees' Provident Fund)",
                subtitle = "Full UAN, EPF member ID, employer linkage, latest balance date, and e-nomination status.",
                primaryIdLabel = "Full UAN Number",
                secondaryIdLabel = "EPF Member ID / Employer",
                records = d.epfAccounts,
                emptySuggestion = "Record full 12-digit UAN, EPF Member ID, employer name, balance date, and EPFO e-nomination."
            )
            VaultPdfFinancialSections.drawInvestmentCategorySection(
                w = w,
                d = d,
                secNum = nextSec(),
                title = "NPS (National Pension System)",
                subtitle = "Full PRAN number, CRA details, Tier I / Tier II reference, valuation, and nominees.",
                primaryIdLabel = "Full PRAN Number",
                secondaryIdLabel = "CRA / Tier I & II Details",
                records = d.npsAccounts,
                emptySuggestion = "Record full 12-digit PRAN, CRA (Protean/KFintech/CAMS), Tier I/II details, and nominees."
            )
            VaultPdfFinancialSections.drawInvestmentCategorySection(
                w = w,
                d = d,
                secNum = nextSec(),
                title = "PPF (Public Provident Fund)",
                subtitle = "Full PPF account number, bank/post office branch, maturity date, and registered nominee.",
                primaryIdLabel = "Full PPF Account Number",
                secondaryIdLabel = "Bank / Post Office Branch",
                records = d.ppfAccounts,
                emptySuggestion = "Record bank or post office name, full PPF account number, maturity date, and nominee."
            )
            if (d.otherInvestments.isNotEmpty()) {
                VaultPdfFinancialSections.drawInvestmentCategorySection(
                    w = w,
                    d = d,
                    secNum = nextSec(),
                    title = "Other Investments & Retirement Assets",
                    subtitle = "Bonds, Sovereign Gold Bonds, REITs, ESOPs, Sukanya Samriddhi, and other holdings.",
                    primaryIdLabel = "Full Account / Certificate / Folio Number",
                    secondaryIdLabel = "Secondary ID / Reference",
                    records = d.otherInvestments,
                    emptySuggestion = "Record institution, full certificate or account number, value, and nominee."
                )
            }
        }

        // 1. Executive Cover Page (all report types)
        VaultPdfFinancialSections.drawCoverPage(w, d, knownTotalPages)

        when (cfg.reportType) {
            VaultReportType.COMPLETE_DOSSIER -> {
                if (cfg.includeTableOfContents) {
                    VaultPdfFinancialSections.drawTableOfContents(w, tocEntries)
                }
                w.startPage(drawRunningHeader = true)
                VaultPdfFinancialSections.drawExecutiveDashboard(w, d, nextSec(), includeCharts = cfg.includeCharts)
                VaultPdfFinancialSections.drawReadinessSection(w, d, nextSec())
                VaultPdfFinancialSections.drawMemberProfiles(w, d, nextSec())
                VaultPdfFinancialSections.drawBankAccountsAndLockers(w, d, nextSec())
                VaultPdfFinancialSections.drawDepositsAndMaturityCalendar(w, d, nextSec())
                renderInvestmentSections()
                VaultPdfLegacySections.drawInsurancePortfolio(w, d, nextSec())
                VaultPdfLegacySections.drawPropertyAssets(w, d, nextSec())
                VaultPdfLegacySections.drawPhysicalAssets(w, d, nextSec())
                VaultPdfLegacySections.drawLoansAndLiabilities(w, d, nextSec())
                VaultPdfLegacySections.drawNomineeDirectory(w, d, nextSec())
                VaultPdfLegacySections.drawDocumentDirectory(w, d, nextSec())
                VaultPdfLegacySections.drawEmergencyContacts(w, d, nextSec())
                VaultPdfLegacySections.drawEmergencyActionGuide(w, d, nextSec())
                VaultPdfLegacySections.drawInstructionsAndWill(w, d, nextSec())
                if (cfg.includeVerificationHistory) {
                    VaultPdfLegacySections.drawVerificationHistory(w, d, nextSec())
                }
                VaultPdfLegacySections.drawAnnualActionPlan(w, d, nextSec())
                VaultPdfLegacySections.drawBackupSecurityAndDisclaimers(w, d, nextSec())
            }

            VaultReportType.EMERGENCY_QUICK_REFERENCE -> {
                if (cfg.includeTableOfContents) {
                    VaultPdfFinancialSections.drawTableOfContents(w, tocEntries)
                }
                w.startPage(drawRunningHeader = true)
                VaultPdfLegacySections.drawEmergencyContacts(w, d, nextSec())
                VaultPdfFinancialSections.drawMemberProfiles(w, d, nextSec())
                VaultPdfLegacySections.drawInsurancePortfolio(w, d, nextSec())
                VaultPdfFinancialSections.drawBankAccountsAndLockers(w, d, nextSec())
                VaultPdfLegacySections.drawLoansAndLiabilities(w, d, nextSec())
                VaultPdfLegacySections.drawNomineeDirectory(w, d, nextSec())
                VaultPdfLegacySections.drawDocumentDirectory(w, d, nextSec())
                VaultPdfLegacySections.drawEmergencyActionGuide(w, d, nextSec())
                VaultPdfLegacySections.drawInstructionsAndWill(w, d, nextSec())
                VaultPdfLegacySections.drawBackupSecurityAndDisclaimers(w, d, nextSec())
            }

            VaultReportType.FINANCIAL_SUMMARY -> {
                if (cfg.includeTableOfContents) {
                    VaultPdfFinancialSections.drawTableOfContents(w, tocEntries)
                }
                w.startPage(drawRunningHeader = true)
                VaultPdfFinancialSections.drawExecutiveDashboard(w, d, nextSec(), includeCharts = cfg.includeCharts)
                VaultPdfFinancialSections.drawReadinessSection(w, d, nextSec())
                VaultPdfFinancialSections.drawBankAccountsAndLockers(w, d, nextSec())
                VaultPdfFinancialSections.drawDepositsAndMaturityCalendar(w, d, nextSec())
                renderInvestmentSections()
                VaultPdfLegacySections.drawInsurancePortfolio(w, d, nextSec())
                VaultPdfLegacySections.drawPropertyAssets(w, d, nextSec())
                VaultPdfLegacySections.drawPhysicalAssets(w, d, nextSec())
                VaultPdfLegacySections.drawLoansAndLiabilities(w, d, nextSec())
                if (cfg.includeVerificationHistory) {
                    VaultPdfLegacySections.drawVerificationHistory(w, d, nextSec())
                }
                VaultPdfLegacySections.drawBackupSecurityAndDisclaimers(w, d, nextSec())
            }

            VaultReportType.CUSTOM_REPORT -> {
                if (cfg.includeTableOfContents) {
                    VaultPdfFinancialSections.drawTableOfContents(w, tocEntries)
                }
                w.startPage(drawRunningHeader = true)
                if (includeCustom(VaultPdfCategory.DASHBOARD)) {
                    VaultPdfFinancialSections.drawExecutiveDashboard(w, d, nextSec(), includeCharts = cfg.includeCharts)
                }
                if (includeCustom(VaultPdfCategory.READINESS)) {
                    VaultPdfFinancialSections.drawReadinessSection(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.PERSONAL)) {
                    VaultPdfFinancialSections.drawMemberProfiles(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.BANKS)) {
                    VaultPdfFinancialSections.drawBankAccountsAndLockers(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.DEPOSITS)) {
                    VaultPdfFinancialSections.drawDepositsAndMaturityCalendar(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.INVESTMENTS)) {
                    renderInvestmentSections()
                }
                if (includeCustom(VaultPdfCategory.INSURANCE)) {
                    VaultPdfLegacySections.drawInsurancePortfolio(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.ASSETS)) {
                    VaultPdfLegacySections.drawPropertyAssets(w, d, nextSec())
                    VaultPdfLegacySections.drawPhysicalAssets(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.LIABILITIES)) {
                    VaultPdfLegacySections.drawLoansAndLiabilities(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.NOMINEES)) {
                    VaultPdfLegacySections.drawNomineeDirectory(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.DOCUMENTS)) {
                    VaultPdfLegacySections.drawDocumentDirectory(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.CONTACTS)) {
                    VaultPdfLegacySections.drawEmergencyContacts(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.EMERGENCY_GUIDE)) {
                    VaultPdfLegacySections.drawEmergencyActionGuide(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.INSTRUCTIONS_WILL)) {
                    VaultPdfLegacySections.drawInstructionsAndWill(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.VERIFICATION_HISTORY) && cfg.includeVerificationHistory) {
                    VaultPdfLegacySections.drawVerificationHistory(w, d, nextSec())
                }
                if (includeCustom(VaultPdfCategory.ACTION_PLAN)) {
                    VaultPdfLegacySections.drawAnnualActionPlan(w, d, nextSec())
                }
                // Always close with Backup, Security & Legal Disclaimers
                VaultPdfLegacySections.drawBackupSecurityAndDisclaimers(w, d, nextSec())
            }
        }

        val total = w.pageNum
        val tocSnapshot = w.recordedToc.toList()
        val bytes = w.finishToBytes()
        return RenderPassResult(bytes = bytes, toc = tocSnapshot, totalPages = total)
    }
}
