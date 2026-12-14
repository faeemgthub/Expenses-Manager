package com.example.vault.pdf

import android.graphics.*
import com.example.domain.MoneyUtils
import com.example.vault.data.*
import com.example.vault.domain.ReadinessCheckStatus
import com.example.vault.pdf.VaultDossierDataBuilder.NOT_APPLICABLE
import com.example.vault.pdf.VaultDossierDataBuilder.NOT_PROVIDED
import com.example.vault.pdf.VaultDossierDataBuilder.NOT_VERIFIED
import com.example.vault.pdf.VaultDossierDataBuilder.formatBalanceWithHonestSource
import com.example.vault.pdf.VaultDossierDataBuilder.formatCurrency
import com.example.vault.pdf.VaultDossierDataBuilder.fullValueOrNotProvided
import com.example.vault.pdf.VaultDossierDataBuilder.safeFormatDate
import kotlin.math.roundToInt

/**
 * Renders the Cover Page, Table of Contents, Executive Financial Dashboard & Charts,
 * Family Financial Readiness Score, Family Member Profiles, Bank Accounts & Lockers,
 * Fixed/Recurring Deposits + Maturity Calendar, and Investments & Retirement sections.
 */
internal object VaultPdfFinancialSections {

    fun formatNomineeSummary(
        dossier: VaultDossierData,
        recordType: String,
        recordId: Long,
        legacyName: String,
        legacyRel: String = "",
        legacyContact: String = "",
        legacyVerifiedDate: String = ""
    ): String {
        val recs = dossier.nomineesByRecord[recordType to recordId].orEmpty()
        val eff = VaultNomineeValidator.deriveEffectiveStatus(recs, legacyName)
        if (eff == VaultNomineeStatus.NOT_APPLICABLE) return NOT_APPLICABLE
        val active = recs.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE && it.fullName.isNotBlank() }
        if (active.isNotEmpty()) {
            return active.joinToString("\n") { n ->
                val rel = if (n.relationship.isNotBlank()) " (${n.relationship})" else ""
                val share = " · ${VaultDossierDataBuilder.formatPercent(n.allocationPercent, 0)}"
                val dob = if (n.dateOfBirth.isNotBlank()) " · DOB ${safeFormatDate(n.dateOfBirth)}" else ""
                val contact = if (n.contact.isNotBlank()) " · Contact: ${n.contact}" else ""
                val minor = if (n.isMinor) " · Minor Guardian: ${fullValueOrNotProvided(n.guardianName)} (${fullValueOrNotProvided(n.guardianRelationship)})${if (n.guardianContact.isNotBlank()) " ${n.guardianContact}" else ""}" else ""
                val ver = if (n.verifiedDate.isNotBlank()) " · Verified ${safeFormatDate(n.verifiedDate)}" else " · $NOT_VERIFIED"
                "${n.fullName}$rel$share$dob$contact$minor$ver"
            }
        }
        if (legacyName.isNotBlank()) {
            val rel = if (legacyRel.isNotBlank()) " ($legacyRel)" else ""
            val ct = if (legacyContact.isNotBlank()) " · Contact: $legacyContact" else ""
            val ver = if (legacyVerifiedDate.isNotBlank()) " · Verified ${safeFormatDate(legacyVerifiedDate)}" else " · $NOT_VERIFIED"
            return "$legacyName$rel$ct$ver"
        }
        return "Nominee missing"
    }

    fun docLocationLabel(dossier: VaultDossierData, docId: Long?, fallback: String = ""): String {
        val doc = docId?.let { dossier.documentById[it] }
        if (doc != null) {
            val loc = doc.physicalLocation.ifBlank { "Encrypted Vault Copy (${doc.originalFileName.ifBlank { doc.title }})" }
            return "${doc.title} — $loc"
        }
        return fallback.trim().ifBlank { NOT_PROVIDED }
    }

    // =========================================================================
    // 1. PREMIUM COVER PAGE (Deep Navy + Copper/Bronze Wealth-Management Aesthetic)
    // =========================================================================
    fun drawCoverPage(w: VaultPdfWriter, d: VaultDossierData, knownTotalPages: Int) {
        val c = w.startPage(drawRunningHeader = false)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        // Deep Navy executive cover masthead
        fill.color = VaultPdfPalette.NAVY_DEEP
        c.drawRect(0f, 0f, VaultPdfWriter.PAGE_W.toFloat(), 290f, fill)
        // Subtle geometric bronze corner accent band
        fill.color = VaultPdfPalette.NAVY
        c.drawRect(0f, 215f, VaultPdfWriter.PAGE_W.toFloat(), 290f, fill)
        fill.color = VaultPdfPalette.BRONZE
        c.drawRect(0f, 290f, VaultPdfWriter.PAGE_W.toFloat(), 295.5f, fill)

        // Brand emblem bar
        fill.color = VaultPdfPalette.BRONZE
        c.drawRect(VaultPdfWriter.MARGIN_X, 52f, VaultPdfWriter.MARGIN_X + 36f, 55.5f, fill)
        w.drawSingleLine(c, "FAMILY LEGACY VAULT", VaultPdfWriter.MARGIN_X, 74f, 11.5f, true, VaultPdfPalette.BRONZE_LIGHT_TEXT)

        // Main Title (wrapped cleanly if long)
        val titleLines = w.wrapLines(d.reportTitle, 24f, true, VaultPdfWriter.CONTENT_W)
        var ty = 108f
        titleLines.take(2).forEach { ln ->
            w.drawSingleLine(c, ln, VaultPdfWriter.MARGIN_X, ty, 24f, true, Color.WHITE)
            ty += 29f
        }

        // Professional subtitle
        val subLines = w.wrapLines(
            "Your family's financial information, important records and emergency instructions — organised in one secure place.",
            10.2f,
            false,
            VaultPdfWriter.CONTENT_W
        )
        var sy = ty + 6f
        subLines.forEach { ln ->
            w.drawSingleLine(c, ln, VaultPdfWriter.MARGIN_X, sy, 10.2f, false, Color.parseColor("#CBD6E3"))
            sy += 14.5f
        }

        // Cover Metadata Grid inside lower navy band
        val metaTop = 228f
        val col2X = VaultPdfWriter.MARGIN_X + 270f
        w.drawSingleLine(c, "FAMILY NAME", VaultPdfWriter.MARGIN_X, metaTop, 7.2f, true, VaultPdfPalette.BRONZE_LIGHT_TEXT)
        w.drawSingleLine(c, d.familyName, VaultPdfWriter.MARGIN_X, metaTop + 14f, 10.5f, true, Color.WHITE, maxWidth = 250f)

        w.drawSingleLine(c, "PREPARED FOR", col2X, metaTop, 7.2f, true, VaultPdfPalette.BRONZE_LIGHT_TEXT)
        w.drawSingleLine(c, d.preparedFor, col2X, metaTop + 14f, 10.5f, true, Color.WHITE, maxWidth = 250f)

        w.drawSingleLine(c, "REPORT GENERATION DATE", VaultPdfWriter.MARGIN_X, metaTop + 34f, 7.2f, true, VaultPdfPalette.BRONZE_LIGHT_TEXT)
        w.drawSingleLine(c, d.reportDateDisplay, VaultPdfWriter.MARGIN_X, metaTop + 48f, 10f, true, Color.WHITE)

        w.drawSingleLine(c, "VERSION & MEMBERS", col2X, metaTop + 34f, 7.2f, true, VaultPdfPalette.BRONZE_LIGHT_TEXT)
        w.drawSingleLine(
            c,
            "${d.reportVersion}  |  ${d.metrics.totalFamilyMembers} Member${if (d.metrics.totalFamilyMembers == 1) "" else "s"}",
            col2X,
            metaTop + 48f,
            9.5f,
            true,
            Color.WHITE,
            maxWidth = 250f
        )

        // Confidentiality Classification Pill
        w.y = 314f
        fill.color = VaultPdfPalette.RED_SOFT
        c.drawRoundRect(RectF(VaultPdfWriter.MARGIN_X, w.y, VaultPdfWriter.PAGE_W - VaultPdfWriter.MARGIN_X, w.y + 26f), 5f, 5f, fill)
        stroke.color = VaultPdfPalette.RED
        stroke.strokeWidth = 0.7f
        c.drawRoundRect(RectF(VaultPdfWriter.MARGIN_X, w.y, VaultPdfWriter.PAGE_W - VaultPdfWriter.MARGIN_X, w.y + 26f), 5f, 5f, stroke)
        w.drawSingleLine(c, d.confidentialityLabel, VaultPdfWriter.PAGE_W / 2f, w.y + 16.5f, 8.2f, true, VaultPdfPalette.RED, Paint.Align.CENTER)
        w.y += 40f

        // Cover Financial & Preparedness Snapshot
        w.drawSingleLine(c, "DOSSIER AT A GLANCE", VaultPdfWriter.MARGIN_X, w.y, 9.2f, true, VaultPdfPalette.BRONZE)
        w.y += 10f
        val cur = d.currency
        val m = d.metrics
        val coverCards = listOf(
            PdfKpiCard(
                "Total Recorded Assets",
                if (m.hasBankRecords || m.hasInvestmentRecords || m.hasPhysicalAssetRecords) formatCurrency(m.totalRecordedAssets, cur) else "Not recorded",
                "Financial ${formatCurrency(m.financialAssetsTotal, cur)} | Physical ${formatCurrency(m.physicalAssetsTotal, cur)}",
                VaultPdfPalette.NAVY
            ),
            PdfKpiCard(
                "Total Outstanding Liabilities",
                if (m.hasLiabilityRecords) formatCurrency(m.totalLiabilities, cur) else "Not recorded",
                "Monthly EMI: ${formatCurrency(m.totalMonthlyEmi, cur)} (${d.liabilities.size} record(s))",
                if (m.totalLiabilities > 0.0) VaultPdfPalette.RED else VaultPdfPalette.NAVY
            ),
            PdfKpiCard(
                "Net Recorded Financial Position",
                formatCurrency(m.netRecordedPosition, cur),
                "Recorded assets minus recorded liabilities",
                if (m.netRecordedPosition >= 0.0) VaultPdfPalette.GREEN else VaultPdfPalette.RED
            ),
            PdfKpiCard(
                "Family Readiness Score",
                "${d.readiness.overallScore} / 100",
                d.readiness.classification.label,
                VaultPdfPalette.classificationColor(d.readiness.classification)
            ),
            PdfKpiCard(
                "Life Insurance Cover",
                if (d.termInsurances.isNotEmpty() || d.wholeLifeInsurances.isNotEmpty()) formatCurrency(m.lifeCoverTotal, cur) else "Not recorded",
                "Kept separate from asset valuation",
                VaultPdfPalette.NAVY
            ),
            PdfKpiCard(
                "Health Insurance Cover",
                if (d.healthInsurances.isNotEmpty()) formatCurrency(m.healthCoverTotal, cur) else "Not recorded",
                "${d.healthInsurances.size} health policy(s) recorded",
                VaultPdfPalette.TEAL
            )
        )
        w.drawKpiGrid(coverCards, columns = 2, cardHeight = 60f)

        // Security & Full-Detail Notice on Cover
        w.y = maxOf(w.y + 8f, 616f)
        w.drawCalloutBanner(
            title = "CONFIDENTIALITY, ENCRYPTION & DATA INTEGRITY NOTICE",
            body = "This dossier contains complete, unmasked personal and financial identifiers stored in the Family Legacy Vault to assist authorised family members during emergencies or estate administration. " +
                "It is protected with mandatory AES-256 PDF password encryption (${PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL}). " +
                "No banking passwords, ATM/UPI PINs, CVVs, OTPs, or backup passphrases are included in this document. " +
                "Values marked as estimates are user-entered approximations and should be confirmed against official institution statements. " +
                "Nominee listings do not establish legal ownership over legal heirs, and this dossier is not a legally valid Will.",
            bgColor = VaultPdfPalette.BRONZE_SOFT,
            accentColor = VaultPdfPalette.BRONZE
        )

        w.drawSingleLine(
            c,
            "Generated privately on-device · Family Legacy Vault · Full Unmasked Dossier",
            VaultPdfWriter.MARGIN_X,
            814f,
            7.6f,
            false,
            VaultPdfPalette.TEXT_MUTED
        )
        val totalStr = if (knownTotalPages > 0) "Total Pages: $knownTotalPages" else ""
        w.drawSingleLine(c, totalStr, VaultPdfWriter.PAGE_W - VaultPdfWriter.MARGIN_X, 814f, 7.8f, true, VaultPdfPalette.NAVY, Paint.Align.RIGHT)
    }

    // =========================================================================
    // TABLE OF CONTENTS PAGE (Two-Pass Exact Page Numbers)
    // =========================================================================
    fun drawTableOfContents(w: VaultPdfWriter, tocEntries: List<PdfTocEntry>?) {
        val c = w.startPage(true)
        w.drawSingleLine(c, "TABLE OF CONTENTS", VaultPdfWriter.MARGIN_X, w.y + 8f, 15f, true, VaultPdfPalette.NAVY)
        w.y += 22f
        w.drawSingleLine(
            c,
            "Complete indexed guide to every section included in this Family Financial & Legacy Dossier.",
            VaultPdfWriter.MARGIN_X,
            w.y,
            8.4f,
            false,
            VaultPdfPalette.TEXT_MUTED
        )
        w.y += 18f
        val list = tocEntries ?: List(22) { PdfTocEntry("${it + 1}.", "Section", 0) }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        list.forEachIndexed { idx, entry ->
            if (w.y + 18f > VaultPdfWriter.BODY_BOTTOM) w.startPage(true)
            val cc = w.canvas
            if (idx % 2 == 0) {
                fill.color = VaultPdfPalette.BG_STRIPE
                cc.drawRect(VaultPdfWriter.MARGIN_X, w.y - 11f, VaultPdfWriter.PAGE_W - VaultPdfWriter.MARGIN_X, w.y + 5f, fill)
            }
            w.drawSingleLine(cc, "${entry.number}  ${entry.title}", VaultPdfWriter.MARGIN_X + 8f, w.y, 8.8f, true, VaultPdfPalette.TEXT_DARK, maxWidth = VaultPdfWriter.CONTENT_W - 76f)
            val pText = if (entry.pageNumber > 0) "Page ${entry.pageNumber}" else "..."
            w.drawSingleLine(cc, pText, VaultPdfWriter.PAGE_W - VaultPdfWriter.MARGIN_X - 8f, w.y, 8.6f, true, VaultPdfPalette.BRONZE, Paint.Align.RIGHT)
            w.y += 17.5f
        }
    }

    // =========================================================================
    // 2. EXECUTIVE FINANCIAL DASHBOARD (All 17 KPI Cards + 6 Vector Charts)
    // =========================================================================
    fun drawExecutiveDashboard(w: VaultPdfWriter, d: VaultDossierData, secNum: String, includeCharts: Boolean) {
        w.drawSectionHeader(
            secNum,
            "Executive Financial Dashboard",
            "Consolidated snapshot calculated directly from Family Legacy Vault records. Insurance cover is strictly separated from asset valuation."
        )
        val m = d.metrics
        val cur = d.currency
        fun moneyOrNotRecorded(value: Double, hasRecords: Boolean): String =
            if (!hasRecords) "Not recorded" else formatCurrency(value, cur)

        val cards = listOf(
            PdfKpiCard("1. Recorded Financial Assets", moneyOrNotRecorded(m.financialAssetsTotal, m.hasBankRecords || m.hasInvestmentRecords), "Banks + Deposits + Investments"),
            PdfKpiCard("2. Recorded Physical Assets", moneyOrNotRecorded(m.physicalAssetsTotal, m.hasPhysicalAssetRecords), "${d.summary.physicalAssetCount} property / vehicle / gold record(s)"),
            PdfKpiCard("3. Outstanding Liabilities", moneyOrNotRecorded(m.totalLiabilities, m.hasLiabilityRecords), "${d.summary.liabilityCount} active loan / card record(s)", if (m.totalLiabilities > 0) VaultPdfPalette.RED else VaultPdfPalette.NAVY),
            PdfKpiCard("4. Net Recorded Position", formatCurrency(m.netRecordedPosition, cur), "Recorded Assets minus Liabilities", if (m.netRecordedPosition >= 0) VaultPdfPalette.GREEN else VaultPdfPalette.RED),
            PdfKpiCard("5. Total Life Insurance Cover", moneyOrNotRecorded(m.lifeCoverTotal, d.termInsurances.isNotEmpty() || d.wholeLifeInsurances.isNotEmpty()), "Term ${formatCurrency(m.termLifeCover, cur)} | Whole ${formatCurrency(m.wholeLifeCover, cur)}"),
            PdfKpiCard("6. Total Health Insurance Cover", moneyOrNotRecorded(m.healthCoverTotal, d.healthInsurances.isNotEmpty()), "${d.healthInsurances.size} health policy(s)", VaultPdfPalette.TEAL),
            PdfKpiCard("7. Other Insurance Cover", moneyOrNotRecorded(MoneyUtils.addMoney(MoneyUtils.addMoney(m.accidentCoverTotal, m.motorCoverTotal), MoneyUtils.addMoney(m.homeInsuranceCoverTotal, m.otherCoverTotal)), d.accidentInsurances.isNotEmpty() || d.motorInsurances.isNotEmpty() || d.homeInsurances.isNotEmpty() || d.otherInsurances.isNotEmpty()), "Accident, Motor, Home & Other"),
            PdfKpiCard("8. Total Investments", moneyOrNotRecorded(m.totalInvestments, m.hasInvestmentRecords), "${d.summary.investmentCount} investment record(s)"),
            PdfKpiCard("9. Total Retirement Corpus", moneyOrNotRecorded(m.totalRetirementCorpus, d.summary.retirementAccountCount > 0), "${d.summary.retirementAccountCount} EPF / NPS / PPF account(s)"),
            PdfKpiCard("10. Monthly EMI Obligations", moneyOrNotRecorded(m.totalMonthlyEmi, m.hasLiabilityRecords), "Combined recorded loan EMIs"),
            PdfKpiCard("11. Total Family Members", "${m.totalFamilyMembers}", "Recorded family profiles"),
            PdfKpiCard("12. Total Bank Accounts", "${m.totalBankAccounts}", "${d.bankAccounts.size} Bank/Locker | ${d.deposits.size} FD/RD"),
            PdfKpiCard("13. Total Insurance Policies", "${m.totalPolicies}", "Annual prem: ${formatCurrency(m.annualPremiumCommitment, cur)}"),
            PdfKpiCard("14. Total Nominees Recorded", "${m.totalNomineesRecorded}", "Dedicated & record nominees"),
            PdfKpiCard("15. Missing Nominee Count", "${m.missingNomineeCount}", if (m.missingNomineeCount > 0) "Action required" else "All tracked items covered", if (m.missingNomineeCount > 0) VaultPdfPalette.RED else VaultPdfPalette.GREEN),
            PdfKpiCard("16. Missing Document Count", "${m.missingDocumentCount}", "Key identity/legal docs missing", if (m.missingDocumentCount > 0) VaultPdfPalette.AMBER else VaultPdfPalette.GREEN),
            PdfKpiCard("17. Records Needing Verification", "${m.recordsRequiringVerification}", "Verified: ${formatCurrency(m.verifiedAssetsTotal, cur)}", if (m.recordsRequiringVerification > 0) VaultPdfPalette.AMBER else VaultPdfPalette.GREEN)
        )
        w.drawKpiGrid(cards, columns = 3, cardHeight = 52f)

        // Explicit Net Recorded Financial Position & Valuation Clarity Banner
        w.drawCalloutBanner(
            title = "NET RECORDED FINANCIAL POSITION & VALUATION METHODOLOGY",
            body = "Formula: Net Recorded Financial Position = Total Recorded Assets (${formatCurrency(m.totalRecordedAssets, cur)}) - Total Recorded Liabilities (${formatCurrency(m.totalLiabilities, cur)}) = ${formatCurrency(m.netRecordedPosition, cur)}.\n" +
                "Important: This calculation includes ONLY assets and liabilities recorded in the Family Legacy Vault (Verified values: ${formatCurrency(m.verifiedAssetsTotal, cur)}; Estimated values: ${formatCurrency(m.estimatedAssetsTotal, cur)}). It is NOT necessarily the family's complete net worth. " +
                "Insurance sum assured is kept strictly separate from asset valuation and is NEVER added to recorded assets. Unrecorded categories are shown as 'Not recorded', never as misleading zero values.",
            bgColor = VaultPdfPalette.NAVY_SOFT,
            accentColor = VaultPdfPalette.NAVY
        )

        if (includeCharts) {
            w.drawSubSectionTitle("Financial Visualisations")
            w.drawAssetsVsLiabilitiesChart(m.totalRecordedAssets, m.totalLiabilities, m.netRecordedPosition, cur)
            w.drawHorizontalBarChart(
                "Category-Wise Asset Allocation",
                "Distribution across Bank & Deposits, Investments & Retirement, and Property & Physical Assets",
                d.assetAllocationChart
            )
            w.drawHorizontalBarChart(
                "Investment Allocation",
                "Breakdown across Mutual Funds, Demat & Shares, EPF, NPS, PPF, and Other Investments",
                d.investmentAllocationChart
            )
            w.drawHorizontalBarChart(
                "Insurance Coverage (Shown Separately by Protection Type)",
                "Life cover, health cover, and general insurance are never combined into a single misleading figure",
                d.insuranceCoverageChart,
                showPercentOfTotal = false
            )
            w.drawHorizontalBarChart(
                "Loan & Liability Distribution",
                "Outstanding principal across active loans and credit obligations",
                d.loanDistributionChart
            )
        }
    }

    // =========================================================================
    // 3. FAMILY FINANCIAL READINESS SCORE & CRITICAL ALERTS (Part 4)
    // =========================================================================
    fun drawReadinessSection(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        val r = d.readiness
        w.drawSectionHeader(
            secNum,
            "Family Financial Readiness Score & Critical Alerts",
            "Reconciled identically with the in-app Readiness Scoring Engine (Scope: ${r.scopeLabel} · Denominator: ${r.effectiveDenominator}/100)."
        )
        w.drawReadinessGaugeCard(r)

        // Category-wise score table
        w.drawSubSectionTitle("Category-Wise Readiness Breakdown")
        w.drawTable(
            headers = listOf("Category", "Weight", "Earned Score", "Completion", "Missing / Outdated", "Status"),
            colWeights = listOf(1.8f, 0.65f, 0.85f, 0.75f, 1.0f, 1.0f),
            rows = r.categories.map { cat ->
                if (cat.isNotApplicable) {
                    listOf(cat.category.title, "${cat.maxWeightPoints} pts", NOT_APPLICABLE, NOT_APPLICABLE, "Excluded", "Not applicable")
                } else {
                    val status = when {
                        cat.completionPct >= 90 -> "Completed"
                        cat.missingItemsCount > 0 -> "Incomplete"
                        cat.outdatedItemsCount > 0 -> "Outdated"
                        else -> "Requires verification"
                    }
                    listOf(
                        cat.category.title,
                        "${cat.maxWeightPoints} pts",
                        "${cat.earnedWeightPoints.roundToInt()} / ${cat.maxWeightPoints}",
                        "${cat.completionPct}%",
                        "Missing: ${cat.missingItemsCount} · Outdated: ${cat.outdatedItemsCount}",
                        status
                    )
                }
            },
            statusColIndex = 5
        )

        // Critical Warnings
        if (r.criticalGaps.isNotEmpty()) {
            w.drawSubSectionTitle("Critical Warnings (${r.criticalGaps.size})")
            w.drawTable(
                headers = listOf("Critical Warning", "Why It Matters", "Affected Records"),
                colWeights = listOf(1.4f, 1.9f, 1.4f),
                rows = r.criticalGaps.map { g ->
                    listOf(
                        g.title,
                        listOf(g.detail, g.legalClarification).filter { it.isNotBlank() }.joinToString("\n"),
                        g.affectedRecords.ifBlank { "Family-Wide" }
                    )
                }
            )
        }

        // Completed vs Missing requirements summary
        val allChecks = r.categories.filter { !it.isNotApplicable }.flatMap { it.checks }
        val completed = allChecks.filter { it.status == ReadinessCheckStatus.COMPLETED }
        val missing = allChecks.filter { it.status != ReadinessCheckStatus.COMPLETED }

        if (completed.isNotEmpty()) {
            w.drawSubSectionTitle("Completed Requirements (${completed.size})")
            w.drawParagraph(
                completed.joinToString("  |  ") { "[OK] ${it.name}" },
                size = 7.9f,
                color = VaultPdfPalette.GREEN
            )
        }

        if (missing.isNotEmpty()) {
            w.drawSubSectionTitle("Missing Information & Recommended Actions (${missing.size})")
            w.drawTable(
                headers = listOf("Area", "Requirement", "Current State", "Recommended Action"),
                colWeights = listOf(1.0f, 1.5f, 1.0f, 1.8f),
                rows = missing.map { chk ->
                    listOf(
                        chk.category.shortTitle,
                        chk.name,
                        chk.relatedRecord.ifBlank { chk.status.name },
                        chk.actionRequired.ifBlank { "Update and verify record in Family Legacy Vault" }
                    )
                },
                statusColIndex = 2
            )
        }
    }

    // =========================================================================
    // 4. COMPLETE FAMILY MEMBER PROFILES (Part 5 — Full Unmasked Identifiers)
    // =========================================================================
    fun drawMemberProfiles(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Complete Family Member Profiles",
            "Full stored personal details, unmasked identity numbers, residential addresses, guardian notes, and financial relationship summary."
        )
        if (d.members.isEmpty()) {
            w.drawCompactEmptySection(
                "No family member profiles added.",
                "Add each family member's full legal name, DOB, mobile, email, address, Aadhaar, PAN, and Passport details in Family Vault."
            )
            return
        }
        d.members.forEach { row ->
            val m = row.member
            val fields = listOf(
                "Full Legal Name" to fullValueOrNotProvided(m.fullName),
                "Relationship" to fullValueOrNotProvided(m.relationship),
                "Date of Birth (DD-MM-YYYY)" to row.dobDisplay,
                "Age as of Report Date" to row.ageLabel,
                "Full Mobile Number" to fullValueOrNotProvided(m.mobile),
                "Complete Email Address" to fullValueOrNotProvided(m.email),
                "Complete Residential Address" to fullValueOrNotProvided(m.address),
                "Emergency Contact" to fullValueOrNotProvided(m.emergencyContact),
                "Full Aadhaar Number" to row.ids.aadhaar,
                "Full PAN Number" to row.ids.pan,
                "Passport Details" to row.ids.passport,
                "Other Identification Details" to row.ids.otherIds,
                "Minor / Guardian Information" to row.guardianInfo,
                "Consent & Verification" to "${if (m.consentConfirmed) "Consent confirmed" else "Consent pending"} · ${row.verificationLabel}",
                "Associated Bank Accounts (${row.bankCount})" to row.bankSummary,
                "Associated Insurance Policies (${row.insuranceCount})" to row.insuranceSummary,
                "Associated Investments (${row.investmentCount})" to row.investmentSummary,
                "Nominee & Beneficiary Summary" to row.nomineeRolesSummary,
                "Important Notes" to fullValueOrNotProvided(m.notes)
            )
            w.drawDetailCard(
                title = "${m.fullName} (${m.relationship})",
                subtitleRight = if (row.isMinor) "Minor · Age ${row.ageLabel}" else "Age: ${row.ageLabel}",
                fields = fields
            )
        }
    }

    // =========================================================================
    // 5. COMPLETE BANK ACCOUNTS & LOCKERS DIRECTORY (Part 6)
    // =========================================================================
    fun drawBankAccountsAndLockers(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Complete Bank Accounts & Lockers Directory",
            "Full unmasked account numbers, IFSC codes, branch contacts, lockers, nominees, and verified-vs-estimated balance status."
        )
        if (d.bankAccounts.isEmpty()) {
            w.drawCompactEmptySection(
                "No bank accounts or lockers added.",
                "Record savings, salary, current, joint accounts, and bank lockers with full account number, IFSC, branch, and nominee details."
            )
            return
        }
        d.bankAccounts.forEach { b ->
            val isLocker = b.accountType.contains("Locker", ignoreCase = true)
            val (balDisplay, balSource) = if (isLocker) {
                NOT_APPLICABLE to "Physical bank locker"
            } else {
                formatBalanceWithHonestSource(b.approxBalance, b.verificationStatus, b.linkedExpenseAccountId != null, d.currency)
            }
            val fullAcc = fullValueOrNotProvided(b.accountNumber, b.maskedAccountNumber)
            val fields = listOf(
                "Bank Name" to fullValueOrNotProvided(b.bankName),
                "Branch Name" to fullValueOrNotProvided(b.branch),
                "Account Holder" to fullValueOrNotProvided(b.accountHolder, d.memberName(b.memberId)),
                "Joint Account Holder(s)" to fullValueOrNotProvided(b.jointHolder, NOT_APPLICABLE),
                "Account / Locker Type" to fullValueOrNotProvided(b.accountType),
                (if (isLocker) "Locker Number" else "Full Account Number") to fullAcc,
                "Full IFSC Code" to fullValueOrNotProvided(b.ifsc, if (isLocker) NOT_APPLICABLE else NOT_PROVIDED),
                "Branch Contact / Portal" to listOf(b.branchContact, b.internetBankingUrl).filter { it.isNotBlank() }.joinToString(" | ").ifBlank { NOT_PROVIDED },
                "Current Balance" to balDisplay,
                "Balance Source & Verification" to "$balSource · ${VaultDossierDataBuilder.verificationDisplayLabel(b.verificationStatus, b.lastVerifiedAt)}",
                (if (isLocker) "Locker Nominee Details" else "Nominee Details") to formatNomineeSummary(d, VaultNomineeRecordType.BANK, b.id, b.nomineeName, b.nomineeRelationship, b.nomineeContact, b.nomineeVerifiedDate),
                "Relevant Document Location" to docLocationLabel(d, b.documentId),
                "Additional Notes" to fullValueOrNotProvided(b.notes)
            )
            w.drawDetailCard(
                title = "${b.bankName} — ${b.accountType}",
                subtitleRight = "Holder: ${b.accountHolder.ifBlank { d.memberName(b.memberId) }}",
                fields = fields
            )
        }
    }

    // =========================================================================
    // 6. FIXED DEPOSITS & RECURRING DEPOSITS + MATURITY CALENDAR (Part 7)
    // =========================================================================
    fun drawDepositsAndMaturityCalendar(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Fixed Deposits & Recurring Deposits",
            "Complete FD/RD deposit numbers, holders, current balances, maturity dates, nominees, and upcoming maturity calendar."
        )
        if (d.deposits.isEmpty()) {
            w.drawCompactEmptySection(
                "No Fixed or Recurring Deposits added.",
                "Add FDs and RDs with deposit number, principal/current value, maturity date, linked bank, and nominee details."
            )
        } else {
            d.deposits.forEach { dep ->
                val effectiveVal = if (dep.approxBalance > 0.0) dep.approxBalance else dep.investmentAmount
                val (balDisplay, balSource) = formatBalanceWithHonestSource(effectiveVal, dep.verificationStatus, dep.linkedExpenseAccountId != null, d.currency)
                val invDisplay = if (dep.investmentAmount > 0.0) VaultDossierDataBuilder.formatCurrency(dep.investmentAmount, d.currency) else NOT_PROVIDED
                val matDisplay = if (dep.maturityAmount > 0.0) VaultDossierDataBuilder.formatCurrency(dep.maturityAmount, d.currency) else NOT_PROVIDED
                val fields = listOf(
                    "Bank / Institution" to fullValueOrNotProvided(dep.bankName),
                    "Branch" to fullValueOrNotProvided(dep.branch),
                    "Account Holder" to fullValueOrNotProvided(dep.accountHolder, d.memberName(dep.memberId)),
                    "Joint Holder" to fullValueOrNotProvided(dep.jointHolder, NOT_APPLICABLE),
                    "Full Deposit / Account Number" to fullValueOrNotProvided(dep.accountNumber, dep.maskedAccountNumber),
                    "IFSC Code" to fullValueOrNotProvided(dep.ifsc),
                    "Investment / Principal Amount" to invDisplay,
                    "Maturity Amount" to matDisplay,
                    "Current / Recorded Value" to balDisplay,
                    "Balance Source" to balSource,
                    "Maturity Date (DD-MM-YYYY)" to safeFormatDate(dep.maturityDate),
                    "Verification Date" to VaultDossierDataBuilder.verificationDisplayLabel(dep.verificationStatus, dep.lastVerifiedAt),
                    "Nominee Details" to formatNomineeSummary(d, VaultNomineeRecordType.BANK, dep.id, dep.nomineeName, dep.nomineeRelationship, dep.nomineeContact, dep.nomineeVerifiedDate),
                    "Document Location" to docLocationLabel(d, dep.documentId),
                    "Branch Contact & Notes" to listOf(dep.branchContact, dep.notes).filter { it.isNotBlank() }.joinToString(" | ").ifBlank { NOT_PROVIDED }
                )
                w.drawDetailCard(
                    title = "${dep.bankName} — ${dep.accountType}",
                    subtitleRight = "Matures: ${safeFormatDate(dep.maturityDate)}",
                    fields = fields
                )
            }
        }

        if (d.depositMaturityCalendar.isNotEmpty()) {
            w.drawSubSectionTitle("Upcoming Deposit & Investment Maturity Calendar", "${d.depositMaturityCalendar.size} dated item(s)")
            w.drawTable(
                headers = listOf("Maturity Date", "Type", "Institution & Reference", "Holder", "Recorded Value", "Status"),
                colWeights = listOf(0.95f, 0.85f, 1.7f, 0.95f, 0.95f, 1.0f),
                rows = d.depositMaturityCalendar.map { ev ->
                    listOf(ev.eventDateDisplay, ev.category, ev.title, ev.holder, ev.amountDisplay, ev.statusLabel)
                },
                statusColIndex = 5
            )
        }
    }

    // =========================================================================
    // 7-11. INVESTMENTS & RETIREMENT ASSETS (Part 8: MF, Demat, EPF, NPS, PPF, Other)
    // =========================================================================
    fun drawInvestmentCategorySection(
        w: VaultPdfWriter,
        d: VaultDossierData,
        secNum: String,
        title: String,
        subtitle: String,
        primaryIdLabel: String,
        secondaryIdLabel: String,
        records: List<VaultInvestment>,
        emptySuggestion: String
    ) {
        w.drawSectionHeader(secNum, title, subtitle)
        if (records.isEmpty()) {
            w.drawCompactEmptySection("No $title records added.", emptySuggestion)
            return
        }
        records.forEach { inv ->
            val (valDisplay, valSource) = formatBalanceWithHonestSource(inv.approxValue, inv.verificationStatus, false, d.currency)
            val fields = listOf(
                "Institution / AMC / CRA / Employer" to fullValueOrNotProvided(inv.institutionName),
                "Scheme / Portfolio / Plan" to fullValueOrNotProvided(inv.schemeOrPortfolioName),
                primaryIdLabel to fullValueOrNotProvided(inv.accountOrFolio, inv.maskedAccountOrFolio),
                secondaryIdLabel to fullValueOrNotProvided(inv.secondaryId),
                "Holder" to fullValueOrNotProvided(inv.holderName, d.memberName(inv.memberId)),
                "Joint Holder" to fullValueOrNotProvided(inv.jointHolder, NOT_APPLICABLE),
                "Recorded Current Value / Corpus" to valDisplay,
                "Valuation Source" to valSource,
                "Latest Statement / Contribution Date" to safeFormatDate(inv.statementDate),
                "Maturity Date (where applicable)" to safeFormatDate(inv.maturityDate, NOT_APPLICABLE),
                "Nominee Details" to formatNomineeSummary(d, VaultNomineeRecordType.INVESTMENT, inv.id, inv.nomineeName, inv.nomineeRelationship, inv.nomineeContact, inv.nomineeVerifiedDate),
                "Support / Registered Contact" to fullValueOrNotProvided(inv.supportContact),
                "Document Location" to docLocationLabel(d, inv.documentId),
                "Verification & Notes" to "${VaultDossierDataBuilder.verificationDisplayLabel(inv.verificationStatus, inv.lastVerifiedAt)}${if (inv.notes.isNotBlank()) " · ${inv.notes}" else ""}"
            )
            w.drawDetailCard(
                title = "${inv.institutionName}${if (inv.schemeOrPortfolioName.isNotBlank()) " — ${inv.schemeOrPortfolioName}" else ""}",
                subtitleRight = "${inv.category} · ${inv.holderName.ifBlank { d.memberName(inv.memberId) }}",
                fields = fields
            )
        }
    }
}
