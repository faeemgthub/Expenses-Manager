package com.example.vault.pdf

import com.example.domain.MoneyUtils
import com.example.vault.data.*
import com.example.vault.pdf.VaultDossierDataBuilder.NOT_APPLICABLE
import com.example.vault.pdf.VaultDossierDataBuilder.NOT_PROVIDED
import com.example.vault.pdf.VaultDossierDataBuilder.NOT_VERIFIED
import com.example.vault.pdf.VaultDossierDataBuilder.formatCurrency
import com.example.vault.pdf.VaultDossierDataBuilder.formatPercent
import com.example.vault.pdf.VaultDossierDataBuilder.fullValueOrNotProvided
import com.example.vault.pdf.VaultDossierDataBuilder.safeFormatDate

/**
 * Renders Insurance Portfolio (separated categories + dashboard + renewal calendar + claim guide),
 * Property & Physical Assets, Loans & Liabilities + Loan Dashboard, Nominee & Beneficiary Directory,
 * Important Document Directory, Emergency Contacts, Emergency Action Guide, Family Instructions & Will,
 * Financial Verification History, Annual Verification & Action Plan, and Backup/Security/Disclaimers.
 */
internal object VaultPdfLegacySections {

    // =========================================================================
    // 12. COMPLETE INSURANCE PORTFOLIO (Part 9)
    // =========================================================================
    fun drawInsurancePortfolio(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Complete Insurance Portfolio",
            "Full unmasked policy numbers, separated life/health/general covers, renewal calendar, and recorded claim assistance guide."
        )
        val m = d.metrics
        val cur = d.currency

        // Insurance Dashboard (life & health strictly separated)
        w.drawSubSectionTitle("Insurance Coverage Dashboard")
        val dashCards = listOf(
            PdfKpiCard("Total Life Cover", if (d.termInsurances.isNotEmpty() || d.wholeLifeInsurances.isNotEmpty()) formatCurrency(m.lifeCoverTotal, cur) else "Not recorded", "Term + Whole/Endowment"),
            PdfKpiCard("Total Health Cover", if (d.healthInsurances.isNotEmpty()) formatCurrency(m.healthCoverTotal, cur) else "Not recorded", "${d.healthInsurances.size} policy(s)", VaultPdfPalette.TEAL),
            PdfKpiCard("Personal Accident Cover", if (d.accidentInsurances.isNotEmpty()) formatCurrency(m.accidentCoverTotal, cur) else "Not recorded", "${d.accidentInsurances.size} policy(s)"),
            PdfKpiCard("Motor Insurance Cover", if (d.motorInsurances.isNotEmpty()) formatCurrency(m.motorCoverTotal, cur) else "Not recorded", "${d.motorInsurances.size} policy(s)"),
            PdfKpiCard("Home & Other Cover", if (d.homeInsurances.isNotEmpty() || d.otherInsurances.isNotEmpty()) formatCurrency(MoneyUtils.addMoney(m.homeInsuranceCoverTotal, m.otherCoverTotal), cur) else "Not recorded", "${d.homeInsurances.size + d.otherInsurances.size} policy(s)"),
            PdfKpiCard("Annual / Monthly Premium", formatCurrency(m.annualPremiumCommitment, cur), "Monthly equiv: ${formatCurrency(m.monthlyEquivalentPremium, cur)}")
        )
        w.drawKpiGrid(dashCards, columns = 3, cardHeight = 50f)

        if (d.allInsurances.isEmpty()) {
            w.drawCompactEmptySection(
                "No insurance policies added.",
                "Add Term Life, Whole Life, Health, Personal Accident, Motor, and Home policies with full policy number, nominee, and claim helpline."
            )
            return
        }

        val groups = listOf(
            "1. Term Life Insurance" to d.termInsurances,
            "2. Whole Life & Endowment Policies" to d.wholeLifeInsurances,
            "3. Health Insurance" to d.healthInsurances,
            "4. Personal Accident Insurance" to d.accidentInsurances,
            "5. Motor / Vehicle Insurance" to d.motorInsurances,
            "6. Home Insurance" to d.homeInsurances,
            "7. Other Insurance Policies" to d.otherInsurances
        )

        groups.forEach { (groupTitle, list) ->
            if (list.isEmpty()) return@forEach
            w.drawSubSectionTitle(groupTitle, "${list.size} policy(s)")
            list.forEach { ins ->
                val fullPol = fullValueOrNotProvided(ins.policyNumber, ins.maskedPolicyNumber)
                val fields = listOf(
                    "Insurer" to fullValueOrNotProvided(ins.insurer),
                    "Policy / Plan Name" to "${fullValueOrNotProvided(ins.section)} · ${fullValueOrNotProvided(ins.planType)}",
                    "Full Policy Number" to fullPol,
                    "Policyholder" to fullValueOrNotProvided(ins.policyholder, d.memberName(ins.memberId)),
                    "Life Assured / Insured Members" to fullValueOrNotProvided(ins.lifeAssuredOrMembers),
                    "Sum Assured / Coverage Amount" to if (ins.sumAssured > 0.0) formatCurrency(ins.sumAssured, cur) else NOT_PROVIDED,
                    "Premium Amount & Frequency" to if (ins.premiumAmount > 0.0) "${formatCurrency(ins.premiumAmount, cur)} / ${ins.premiumFrequency}" else NOT_PROVIDED,
                    "Policy Commencement Date" to safeFormatDate(ins.commencementDate),
                    "Next Premium Due Date" to safeFormatDate(ins.nextPremiumDueDate),
                    "Policy Expiry / Maturity Date" to safeFormatDate(ins.policyExpiryDate),
                    "Nominee & Allocation Details" to VaultPdfFinancialSections.formatNomineeSummary(
                        d, VaultNomineeRecordType.INSURANCE, ins.id, ins.nomineeName, ins.nomineeRelationship, ins.nomineeContact, ins.nomineeVerifiedDate
                    ),
                    "Beneficiary / Appointee Notes" to fullValueOrNotProvided(ins.beneficiaryDetails, NOT_APPLICABLE),
                    "Claim Helpline" to fullValueOrNotProvided(ins.claimHelpline),
                    "TPA / Cashless Network" to fullValueOrNotProvided(ins.cashlessNetworkOrTpa),
                    "Agent / Customer Care Contact" to fullValueOrNotProvided(ins.agentContact),
                    "Policy Document Location" to VaultPdfFinancialSections.docLocationLabel(d, ins.documentId),
                    "Last Verification & Notes" to "${VaultDossierDataBuilder.verificationDisplayLabel(ins.verificationStatus, ins.lastVerifiedAt)}${if (ins.notes.isNotBlank()) " · ${ins.notes}" else ""}"
                )
                w.drawDetailCard(
                    title = "${ins.insurer} — ${ins.section} (${formatCurrency(ins.sumAssured, cur)})",
                    subtitleRight = "Policy: $fullPol",
                    fields = fields,
                    accentColor = if (ins.section.equals("Health", true)) VaultPdfPalette.TEAL else VaultPdfPalette.NAVY
                )
            }
        }

        // Insurance Renewal & Expiry Calendar
        if (d.insuranceRenewalCalendar.isNotEmpty()) {
            w.drawSubSectionTitle("Insurance Renewal & Expiry Calendar", "${d.insuranceRenewalCalendar.size} scheduled event(s)")
            w.drawTable(
                headers = listOf("Date (DD-MM-YYYY)", "Event Type", "Insurer & Full Policy #", "Policyholder", "Amount / Cover", "Status"),
                colWeights = listOf(0.95f, 0.85f, 1.75f, 0.95f, 1.0f, 1.0f),
                rows = d.insuranceRenewalCalendar.map { ev ->
                    listOf(ev.eventDateDisplay, ev.category, ev.title, ev.holder, ev.amountDisplay, ev.statusLabel)
                },
                statusColIndex = 5
            )
        }

        // Claim Assistance Guide (strictly recorded details only — never invented)
        w.drawSubSectionTitle("Claim Assistance Guide (Recorded Contacts Only)")
        w.drawTable(
            headers = listOf("Insurer & Type", "Full Policy Reference", "Claim Helpline", "TPA / Cashless Network", "Agent / Support", "Policy Document Location"),
            colWeights = listOf(1.1f, 1.15f, 1.05f, 1.05f, 1.05f, 1.15f),
            rows = d.allInsurances.map { ins ->
                listOf(
                    "${ins.insurer}\n${ins.section}",
                    fullValueOrNotProvided(ins.policyNumber, ins.maskedPolicyNumber),
                    fullValueOrNotProvided(ins.claimHelpline),
                    fullValueOrNotProvided(ins.cashlessNetworkOrTpa),
                    fullValueOrNotProvided(ins.agentContact),
                    VaultPdfFinancialSections.docLocationLabel(d, ins.documentId)
                )
            }
        )
    }

    // =========================================================================
    // 13-14. PROPERTY & PHYSICAL ASSETS (Part 10)
    // =========================================================================
    fun drawPropertyAssets(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Real Estate & Property Assets",
            "Property identification, ownership, purchase & valuation dates, registry/document storage, and succession notes."
        )
        if (d.realEstateAssets.isEmpty()) {
            w.drawCompactEmptySection(
                "No real estate or property records added.",
                "Record residential, commercial, or land assets with address, ownership, purchase date, registry reference, and document location."
            )
            return
        }
        d.realEstateAssets.forEach { a ->
            val (valDisplay, valSource) = VaultDossierDataBuilder.formatBalanceWithHonestSource(a.approxValue, a.verificationStatus, false, d.currency)
            val fields = listOf(
                "Property Type" to fullValueOrNotProvided(a.assetType),
                "Property Description & Address" to fullValueOrNotProvided(a.description),
                "Owner Name" to fullValueOrNotProvided(a.ownerName, d.memberName(a.memberId)),
                "Joint Owner(s)" to fullValueOrNotProvided(a.jointOwner, NOT_APPLICABLE),
                "Purchase Date (DD-MM-YYYY)" to safeFormatDate(a.purchaseDate),
                "Current Estimated Value" to valDisplay,
                "Valuation Source" to valSource,
                "Property Registration / Deed Ref" to fullValueOrNotProvided(a.documentRef),
                "Property Document Storage Location" to VaultPdfFinancialSections.docLocationLabel(d, a.documentId, a.storageLocation),
                "Nominee / Succession Notes" to listOf(
                    VaultPdfFinancialSections.formatNomineeSummary(d, VaultNomineeRecordType.ASSET, a.id, a.nomineeName, a.nomineeRelationship, "", a.nomineeVerifiedDate),
                    a.successionNotes
                ).filter { it.isNotBlank() }.joinToString("\n"),
                "Important Contact (Society / Lawyer / Agent)" to fullValueOrNotProvided(a.importantContact),
                "Legal & Additional Notes" to fullValueOrNotProvided(a.notes)
            )
            w.drawDetailCard(
                title = "${a.assetType} — ${a.description.take(48)}",
                subtitleRight = "Owner: ${a.ownerName.ifBlank { d.memberName(a.memberId) }}",
                fields = fields
            )
        }
    }

    fun drawPhysicalAssets(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Physical Assets (Vehicles, Gold & Valuables)",
            "Vehicles, gold/jewellery, and physical valuables with storage location, ownership, and supporting documents."
        )
        val combined = d.vehicleAssets + d.goldAndValuablesAssets + d.otherPhysicalAssets
        if (combined.isEmpty()) {
            w.drawCompactEmptySection(
                "No vehicles, gold, or physical valuables added.",
                "Record vehicles (registration, RC location, insurance/loan links) and gold/valuables (weight, purity, locker/storage location)."
            )
            return
        }
        if (d.vehicleAssets.isNotEmpty()) {
            w.drawSubSectionTitle("Vehicles (${d.vehicleAssets.size})")
            drawPhysicalAssetCards(w, d, d.vehicleAssets)
        }
        if (d.goldAndValuablesAssets.isNotEmpty()) {
            w.drawSubSectionTitle("Gold & Valuables (${d.goldAndValuablesAssets.size})")
            drawPhysicalAssetCards(w, d, d.goldAndValuablesAssets)
        }
        if (d.otherPhysicalAssets.isNotEmpty()) {
            w.drawSubSectionTitle("Other Physical Assets (${d.otherPhysicalAssets.size})")
            drawPhysicalAssetCards(w, d, d.otherPhysicalAssets)
        }
    }

    private fun drawPhysicalAssetCards(w: VaultPdfWriter, d: VaultDossierData, list: List<VaultAsset>) {
        list.forEach { a ->
            val (valDisplay, valSource) = VaultDossierDataBuilder.formatBalanceWithHonestSource(a.approxValue, a.verificationStatus, false, d.currency)
            val fields = listOf(
                "Asset Category" to fullValueOrNotProvided(a.assetType),
                "Item Description / Make & Model" to fullValueOrNotProvided(a.description),
                "Owner" to fullValueOrNotProvided(a.ownerName, d.memberName(a.memberId)),
                "Joint Owner" to fullValueOrNotProvided(a.jointOwner, NOT_APPLICABLE),
                "Purchase Date (DD-MM-YYYY)" to safeFormatDate(a.purchaseDate),
                "Estimated Value" to "$valDisplay ($valSource)",
                "Registration / Supporting Document Ref" to fullValueOrNotProvided(a.documentRef),
                "Storage / RC Document Location" to VaultPdfFinancialSections.docLocationLabel(d, a.documentId, a.storageLocation),
                "Nominee / Succession Notes" to listOf(
                    VaultPdfFinancialSections.formatNomineeSummary(d, VaultNomineeRecordType.ASSET, a.id, a.nomineeName, a.nomineeRelationship, "", a.nomineeVerifiedDate),
                    a.successionNotes
                ).filter { it.isNotBlank() }.joinToString("\n"),
                "Notes & Contacts" to listOf(a.importantContact, a.notes).filter { it.isNotBlank() }.joinToString(" | ").ifBlank { NOT_PROVIDED }
            )
            w.drawDetailCard(
                title = "${a.assetType} — ${a.description.take(48)}",
                subtitleRight = "Value: ${formatCurrency(a.approxValue, d.currency)}",
                fields = fields
            )
        }
    }

    // =========================================================================
    // 15. COMPLETE LOAN & LIABILITY STATEMENT + LOAN DASHBOARD (Part 11)
    // =========================================================================
    fun drawLoansAndLiabilities(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Complete Loan & Liability Statement",
            "Full unmasked loan account numbers, co-borrowers, guarantors, EMI schedules, and closure contacts. Non-duplicated against Expense Manager."
        )
        val cur = d.currency
        w.drawSubSectionTitle("Loan & Liability Dashboard")
        val loanCards = listOf(
            PdfKpiCard("Total Outstanding Liabilities", if (d.liabilities.isNotEmpty()) formatCurrency(d.metrics.totalLiabilities, cur) else "Not recorded", "${d.liabilities.size} active obligation(s)", if (d.metrics.totalLiabilities > 0) VaultPdfPalette.RED else VaultPdfPalette.NAVY),
            PdfKpiCard("Total Monthly EMI", if (d.liabilities.isNotEmpty()) formatCurrency(d.metrics.totalMonthlyEmi, cur) else "Not recorded", "Monthly recurring debt service"),
            PdfKpiCard("Next Scheduled Maturity", d.liabilities.mapNotNull { VaultDossierDataBuilder.validatedYmdOrNull(it.maturityDate) }.minOrNull()?.let { MoneyUtils.formatDisplayDate(it) } ?: NOT_PROVIDED, "Earliest recorded loan closure")
        )
        w.drawKpiGrid(loanCards, columns = 3, cardHeight = 48f)

        if (d.liabilities.isEmpty()) {
            w.drawCompactEmptySection(
                "No loans or liabilities added.",
                "Record home loans, vehicle loans, personal loans, education loans, and credit card balances with full account reference and lender contact."
            )
            return
        }

        d.liabilities.forEach { l ->
            val fullRef = fullValueOrNotProvided(l.accountRef, l.maskedAccountRef)
            val fields = listOf(
                "Lender" to fullValueOrNotProvided(l.lender),
                "Loan / Liability Type" to fullValueOrNotProvided(l.liabilityType),
                "Full Loan / Card Account Number" to fullRef,
                "Borrower" to fullValueOrNotProvided(l.loanHolder, d.memberName(l.memberId)),
                "Co-Borrower" to fullValueOrNotProvided(l.coBorrower, NOT_APPLICABLE),
                "Guarantor" to fullValueOrNotProvided(l.guarantor, NOT_APPLICABLE),
                "Current Outstanding Principal" to formatCurrency(l.outstandingPrincipal, cur),
                "Interest Rate" to if (l.interestRate > 0.0) formatPercent(l.interestRate, 2) else NOT_PROVIDED,
                "Monthly EMI Amount" to if (l.emi > 0.0) formatCurrency(l.emi, cur) else NOT_APPLICABLE,
                "Next EMI Due Date" to safeFormatDate(l.nextDueDate),
                "Maturity / Closure Date" to safeFormatDate(l.maturityDate),
                "Lender / Closure Contact" to fullValueOrNotProvided(l.lenderContact),
                "Supporting Document Location" to VaultPdfFinancialSections.docLocationLabel(d, l.documentId),
                "Verification & Collateral / Insurance Notes" to "${VaultDossierDataBuilder.verificationDisplayLabel(l.verificationStatus, l.lastVerifiedAt)}${if (l.notes.isNotBlank()) " · ${l.notes}" else ""}"
            )
            w.drawDetailCard(
                title = "${l.lender} — ${l.liabilityType}",
                subtitleRight = "Outstanding: ${formatCurrency(l.outstandingPrincipal, cur)}",
                fields = fields,
                accentColor = VaultPdfPalette.RED
            )
        }
    }

    // =========================================================================
    // 16. NOMINEE & BENEFICIARY DIRECTORY + ACTION REQUIRED LIST (Part 12)
    // =========================================================================
    fun drawNomineeDirectory(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Nominee & Beneficiary Directory",
            "Complete nominee allocations, DOB, contact details, minor guardians, verification dates, and required nominee actions."
        )
        w.drawCalloutBanner(
            title = "LEGAL NOTE ON NOMINATION VS. SUCCESSION",
            body = "A manually entered nominee record in this dossier does NOT confirm institutional registration — always verify directly with the respective bank, AMC, depository, EPFO, CRA, or insurer. " +
                "Under applicable succession law, a nominee typically acts as a custodian authorised to receive proceeds for settlement; nomination and legal succession (ownership under a valid Will or succession law) are not necessarily the same.",
            bgColor = VaultPdfPalette.AMBER_SOFT,
            accentColor = VaultPdfPalette.AMBER
        )

        val rows = d.summary.nomineeItems.map { item ->
            val active = item.nominees.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE && it.fullName.isNotBlank() }
            val nomDetails = when {
                item.nomineeStatus == VaultNomineeStatus.NOT_APPLICABLE -> NOT_APPLICABLE
                active.isNotEmpty() -> active.joinToString("\n") { n ->
                    val rel = if (n.relationship.isNotBlank()) " (${n.relationship})" else ""
                    val pct = " · ${formatPercent(n.allocationPercent, 0)}"
                    val dob = if (n.dateOfBirth.isNotBlank()) " · DOB ${safeFormatDate(n.dateOfBirth)}" else ""
                    val ct = if (n.contact.isNotBlank()) "\nContact: ${n.contact}" else ""
                    val addr = if (n.address.isNotBlank()) "\nAddr: ${n.address}" else ""
                    val gdn = if (n.isMinor) "\nMinor Guardian: ${fullValueOrNotProvided(n.guardianName)} (${fullValueOrNotProvided(n.guardianRelationship)}) ${n.guardianContact}".trim() else ""
                    "${n.fullName}$rel$pct$dob$ct$addr$gdn"
                }
                item.hasNominee -> buildString {
                    append(item.nomineeName)
                    if (item.nomineeRelationship.isNotBlank()) append(" (${item.nomineeRelationship})")
                    append(" · 100%")
                    if (item.nomineeContact.isNotBlank()) append("\nContact: ${item.nomineeContact}")
                }
                else -> "Nominee missing"
            }
            val jointBen = listOfNotNull(
                item.jointHolder.takeIf { it.isNotBlank() }?.let { "Joint: $it" },
                item.beneficiaryDetails.takeIf { it.isNotBlank() }?.let { "Beneficiary: $it" }
            ).joinToString("\n").ifBlank { NOT_APPLICABLE }

            val statusLabel = when (item.nomineeStatus) {
                VaultNomineeStatus.RECORDED -> "Nominee recorded"
                VaultNomineeStatus.MISSING -> "Nominee missing"
                VaultNomineeStatus.INCOMPLETE -> "Information incomplete"
                VaultNomineeStatus.VERIFICATION_REQUIRED -> "Verification required"
                VaultNomineeStatus.NOT_APPLICABLE -> NOT_APPLICABLE
                else -> VaultNomineeStatus.label(item.nomineeStatus)
            }
            val verDate = if (item.nomineeStatus == VaultNomineeStatus.NOT_APPLICABLE) NOT_APPLICABLE
            else safeFormatDate(item.nomineeVerifiedDate, NOT_VERIFIED)

            listOf(
                "${item.institution.ifBlank { item.recordTitle }}\n${item.recordType}",
                item.memberName,
                nomDetails,
                jointBen,
                "$statusLabel\nVerified: $verDate"
            )
        }

        w.drawTable(
            headers = listOf("Institution & Type", "Holder", "Full Nominee, DOB, Contact & Share", "Joint / Beneficiary", "Status & Verified"),
            colWeights = listOf(1.3f, 0.85f, 1.95f, 0.95f, 1.05f),
            rows = rows,
            statusColIndex = 4,
            emptyMessage = "No nominee-tracked accounts or policies added.",
            emptySuggestion = "Once banks, investments, insurance policies, or properties are recorded, track nominees and allocations here."
        )

        if (d.missingNomineeActions.isNotEmpty()) {
            val actionBody = d.missingNomineeActions.mapIndexed { idx, act -> "${idx + 1}. $act" }.joinToString("\n")
            w.drawCalloutBanner(
                title = "ACTION REQUIRED — MISSING OR UNVERIFIED NOMINEES (${d.missingNomineeActions.size})",
                body = actionBody,
                bgColor = VaultPdfPalette.RED_SOFT,
                accentColor = VaultPdfPalette.RED
            )
        }
    }

    // =========================================================================
    // 17. IMPORTANT DOCUMENT DIRECTORY (Part 13)
    // =========================================================================
    fun drawDocumentDirectory(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Important Document Directory",
            "Identifies where authorised family members can locate physical originals and encrypted digital copies without exposing private file contents."
        )
        val totalDocs = d.documentsByGroup.values.sumOf { it.size }
        if (totalDocs == 0) {
            w.drawCompactEmptySection(
                "No important documents indexed.",
                "Index storage locations for Aadhaar, PAN, Passport, Birth/Marriage Certificates, Property Registry, Policies, and Will."
            )
            return
        }
        d.documentsByGroup.forEach { (groupName, docs) ->
            if (docs.isEmpty()) return@forEach
            w.drawSubSectionTitle(groupName, "${docs.size} document(s)")
            w.drawTable(
                headers = listOf("Document Name & Category", "Owner", "Physical Storage Location", "Digital File Reference", "Expiry Date", "Availability & Verified"),
                colWeights = listOf(1.35f, 0.85f, 1.35f, 1.05f, 0.8f, 1.0f),
                rows = docs.map { doc ->
                    val digitalRef = if (doc.internalFileName.isNotBlank()) {
                        "Encrypted in Vault (${doc.originalFileName.ifBlank { doc.mimeType }})"
                    } else "Physical reference only"
                    val availability = when {
                        doc.internalFileName.isNotBlank() && doc.physicalLocation.isNotBlank() -> "Physical + Digital"
                        doc.internalFileName.isNotBlank() -> "Digital Copy Stored"
                        doc.physicalLocation.isNotBlank() -> "Physical Indexed"
                        else -> "Location Missing"
                    }
                    listOf(
                        "${doc.title}\n${doc.category}${if (doc.notes.isNotBlank()) " · ${doc.notes}" else ""}",
                        d.memberName(doc.memberId),
                        fullValueOrNotProvided(doc.physicalLocation),
                        digitalRef,
                        safeFormatDate(doc.expiryDate, NOT_APPLICABLE),
                        "$availability\n${VaultDossierDataBuilder.verificationDisplayLabel(doc.verificationStatus, doc.lastVerifiedAt)}"
                    )
                },
                statusColIndex = 5
            )
        }
    }

    // =========================================================================
    // 18. FAMILY & PROFESSIONAL EMERGENCY CONTACT DIRECTORY (Part 14)
    // =========================================================================
    fun drawEmergencyContacts(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Family & Professional Emergency Contact Directory",
            "Complete unmasked mobile numbers, email addresses, organisations, and authorised trusted contacts."
        )
        val combinedRows = buildList {
            d.contacts.forEach { ct ->
                add(
                    listOf(
                        fullValueOrNotProvided(ct.name),
                        fullValueOrNotProvided(ct.roleCategory),
                        fullValueOrNotProvided(ct.organization),
                        listOfNotNull(
                            ct.phone.takeIf { it.isNotBlank() }?.let { "Mobile: $it" },
                            ct.email.takeIf { it.isNotBlank() }?.let { "Email: $it" },
                            ct.website.takeIf { it.isNotBlank() }?.let { "Web: $it" }
                        ).joinToString("\n").ifBlank { NOT_PROVIDED },
                        fullValueOrNotProvided(ct.notes)
                    )
                )
            }
            d.trustedContacts.filter { !it.isRevoked }.forEach { tc ->
                add(
                    listOf(
                        "${tc.name}\n(Trusted Contact)",
                        tc.relationship.ifBlank { "Authorised Family Contact" },
                        "Scope: ${tc.permittedScopes.joinToString(", ")}",
                        listOfNotNull(
                            tc.phone.takeIf { it.isNotBlank() }?.let { "Mobile: $it" },
                            tc.email.takeIf { it.isNotBlank() }?.let { "Email: $it" }
                        ).joinToString("\n").ifBlank { NOT_PROVIDED },
                        "Verify via: ${tc.verificationRequirement}${if (tc.notes.isNotBlank()) "\n${tc.notes}" else ""}"
                    )
                )
            }
        }
        w.drawTable(
            headers = listOf("Full Name", "Relationship / Role", "Organisation / Scope", "Full Mobile & Email", "Additional Instructions"),
            colWeights = listOf(1.15f, 1.0f, 1.15f, 1.55f, 1.25f),
            rows = combinedRows,
            emptyMessage = "No emergency or professional contacts added.",
            emptySuggestion = "Add trusted relatives, employer HR, insurance agent, bank RM, CA, lawyer, financial adviser, and doctor contacts."
        )
    }

    // =========================================================================
    // 19. FAMILY EMERGENCY ACTION GUIDE (Part 15 — 13 Actionable Steps)
    // =========================================================================
    fun drawEmergencyActionGuide(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Family Emergency Action Guide",
            "Practical step-by-step guide if the primary family financial record holder becomes unavailable. Contains NO passwords, PINs, CVVs, or OTPs."
        )
        val topContacts = d.contacts.take(3).joinToString("; ") { "${it.name} (${it.roleCategory}: ${it.phone.ifBlank { it.email.ifBlank { NOT_PROVIDED } }})" }
            .ifBlank { "Refer to Emergency Contact Directory section." }
        val willDoc = d.documentsByGroup["Legal Documents"].orEmpty()
            .firstOrNull { it.category.contains("Will", true) || it.title.contains("Will", true) }
        val willInstruction = d.instructions.firstOrNull { it.category.contains("Will", true) || it.title.contains("Will", true) }
        val willLocation = willDoc?.physicalLocation?.ifBlank { willDoc.title }
            ?: willInstruction?.content?.ifBlank { null }
            ?: "Not recorded — verify with family lawyer or home safe"

        val steps = listOf(
            "1. Immediate family contacts" to "Notify primary family members and trusted contacts immediately: $topContacts",
            "2. Locate the Family Legacy Vault" to "This dossier was generated from the Family Legacy Vault module in the Expense Manager app on the record holder's device.",
            "3. Access the authorised encrypted backup" to "Encrypted Vault backups are protected with a separate backup passphrase (never printed here). Follow stored recovery instructions with a trusted contact.",
            "4. Find bank & locker information" to "Review Section 'Complete Bank Accounts & Lockers Directory' (${d.bankAccounts.size} account(s) & ${d.deposits.size} deposit(s)) for full account numbers, IFSCs, branches, and nominees.",
            "5. Find insurance policies" to "Review Section 'Complete Insurance Portfolio' (${d.allInsurances.size} policy(s)) for full policy numbers, sum assured, and document locations.",
            "6. Contact insurers for claims" to "Use the 'Claim Assistance Guide' table for recorded claim helplines, TPAs, and agent contacts. Request official claim checklists directly from each insurer.",
            "7. Locate loan & EMI records" to "Review Section 'Complete Loan & Liability Statement' (${d.liabilities.size} obligation(s)) for lender contacts, co-borrowers, and any loan-protection insurance.",
            "8. Find property & physical asset documents" to "Review Sections 'Real Estate & Property Assets' and 'Physical Assets' (${d.realEstateAssets.size + d.vehicleAssets.size + d.goldAndValuablesAssets.size + d.otherPhysicalAssets.size} record(s)) for registry, RC, and locker storage details.",
            "9. Contact legal & financial professionals" to "Reach out to recorded Chartered Accountant, Lawyer, Financial Adviser, and Employer HR listed in the Emergency Contact Directory.",
            "10. Locate the Will (if executed)" to "Recorded Will location / note: $willLocation",
            "11. Identify active liabilities & stop penalties" to "Verify monthly EMI obligations (${formatCurrency(d.metrics.totalMonthlyEmi, d.currency)}/month) and active credit cards so accounts do not incur late fees or default.",
            "12. Review recurring family commitments" to "Check utility bills, insurance renewal calendar (${d.insuranceRenewalCalendar.size} scheduled item(s)), rent/maintenance, and school/medical obligations.",
            "13. Locate important digital & physical documents" to "Use Section 'Important Document Directory' (${d.documentsByGroup.values.sumOf { it.size }} indexed document(s)) to retrieve originals and encrypted Vault copies."
        )
        w.drawTable(
            headers = listOf("Emergency Step", "Actionable Guidance for Authorised Family Members"),
            colWeights = listOf(1.65f, 3.45f),
            rows = steps.map { listOf(it.first, it.second) }
        )

        val checklist = d.instructions.filter { it.isChecklistItem }
        if (checklist.isNotEmpty()) {
            w.drawSubSectionTitle("Owner's Emergency Action Checklist (${checklist.size})")
            w.drawTable(
                headers = listOf("Status", "Checklist Item", "Details"),
                colWeights = listOf(0.75f, 1.55f, 2.7f),
                rows = checklist.map { item ->
                    listOf(if (item.isCompleted) "Completed" else "Pending", item.title, fullValueOrNotProvided(item.content))
                },
                statusColIndex = 0
            )
        }
    }

    // =========================================================================
    // 20. FAMILY INSTRUCTIONS & WILL INFORMATION (Part 16)
    // =========================================================================
    fun drawInstructionsAndWill(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Family Instructions & Will Information",
            "Personal wishes, document storage guidance, guardianship notes, trusted contact instructions, and recorded Will status."
        )
        w.drawCalloutBanner(
            title = "IMPORTANT LEGAL DISCLAIMER — NOT A LEGALLY VALID WILL",
            body = "The instructions, wishes, and Will location notes recorded in this section are strictly informational guidance for family reference. " +
                "This information is NOT itself a legally valid Will unless a separate formal Will has been properly executed and witnessed in accordance with applicable succession law.",
            bgColor = VaultPdfPalette.AMBER_SOFT,
            accentColor = VaultPdfPalette.AMBER
        )

        val willDoc = d.documentsByGroup["Legal Documents"].orEmpty()
            .firstOrNull { it.category.contains("Will", true) || it.title.contains("Will", true) }
        val willIns = d.instructions.filter { it.category.contains("Will", true) || it.title.contains("Will", true) }
        val lawyer = d.contacts.firstOrNull { it.roleCategory.contains("Lawyer", true) }
        val willFields = listOf(
            "Will Existence Status" to if (willDoc != null || willIns.isNotEmpty()) "Will reference recorded in Vault" else "Not recorded in Vault",
            "Will Storage Location" to (willDoc?.physicalLocation?.ifBlank { null } ?: willIns.firstOrNull()?.content?.ifBlank { null } ?: NOT_PROVIDED),
            "Recorded Legal Adviser" to (lawyer?.let { "${it.name}${if (it.phone.isNotBlank()) " · ${it.phone}" else ""}${if (it.email.isNotBlank()) " · ${it.email}" else ""}" } ?: NOT_PROVIDED),
            "Trusted Contacts Authorised" to (d.trustedContacts.filter { !it.isRevoked }.joinToString(", ") { "${it.name} (${it.relationship})" }.ifBlank { NOT_PROVIDED })
        )
        w.drawDetailCard(
            title = "Will & Legal Governance Summary",
            subtitleRight = "Informational reference only",
            fields = willFields
        )

        val nonChecklist = d.instructions.filter { !it.isChecklistItem }
        w.drawTable(
            headers = listOf("Topic / Category", "Title", "Detailed Instructions & Wishes"),
            colWeights = listOf(1.15f, 1.35f, 2.8f),
            rows = nonChecklist.map { ins -> listOf(ins.category, ins.title, fullValueOrNotProvided(ins.content)) },
            emptyMessage = "No personal or family instructions written yet.",
            emptySuggestion = "Add document storage guidance, Will location, guardianship wishes, and recurring family responsibilities in Emergency Instructions."
        )
    }

    // =========================================================================
    // 21. FINANCIAL VERIFICATION HISTORY (Part 18)
    // =========================================================================
    fun drawVerificationHistory(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Financial Verification History",
            "Honest provenance of every major record — distinguishes manual entries, user confirmations, and document-reviewed records without claiming external institutional verification."
        )
        w.drawTable(
            headers = listOf("Record Type", "Institution / Record", "Owner", "Updated", "Verified", "Method & Source", "Status"),
            colWeights = listOf(1.0f, 1.2f, 0.8f, 0.72f, 0.72f, 1.45f, 0.85f),
            rows = d.verificationHistory.map { row ->
                listOf(
                    row.recordType,
                    row.institution,
                    row.owner,
                    row.lastUpdatedDisplay,
                    row.lastVerifiedDisplay,
                    "${row.verificationMethod}\n(${row.verificationSource})",
                    row.verificationStatus
                )
            },
            statusColIndex = 6,
            emptyMessage = "No records available for verification audit yet.",
            emptySuggestion = "Add and verify financial records against institution statements to maintain an up-to-date audit trail."
        )
    }

    // =========================================================================
    // 22. ANNUAL VERIFICATION & ACTION PLAN (Part 17)
    // =========================================================================
    fun drawAnnualActionPlan(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Annual Verification & Action Plan",
            "Prioritised family maintenance checklist covering balances, renewals, nominees, documents, contacts, and encrypted backups."
        )
        w.drawTable(
            headers = listOf("Verification Item", "Status", "Priority", "Responsible", "Recommended Action", "Due / Last Verified"),
            colWeights = listOf(1.15f, 0.85f, 0.65f, 0.85f, 1.75f, 0.95f),
            rows = d.annualActionPlan.map { row ->
                listOf(
                    row.item,
                    row.currentStatus,
                    row.priority,
                    row.responsibleMember,
                    row.recommendedAction,
                    "Due: ${row.dueDateDisplay}\nVer: ${row.lastVerifiedDisplay}"
                )
            },
            statusColIndex = 1
        )
    }

    // =========================================================================
    // 23-24. BACKUP & SECURITY INFORMATION + LEGAL DISCLAIMERS (Part 19)
    // =========================================================================
    fun drawBackupSecurityAndDisclaimers(w: VaultPdfWriter, d: VaultDossierData, secNum: String) {
        w.drawSectionHeader(
            secNum,
            "Backup, Security Information & Legal Disclaimers",
            "Vault backup status, PDF encryption standard, and important legal disclosures. No passwords or encryption keys are ever printed."
        )
        w.drawDetailCard(
            title = "Vault Encryption & Backup Governance",
            subtitleRight = PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL,
            fields = listOf(
                "Last Encrypted Backup Date" to d.lastBackupDateDisplay,
                "Backup Status" to d.lastBackupStatus,
                "On-Device Database Encryption" to "Android Keystore AES-256-GCM (local device storage only)",
                "Exported PDF Encryption" to "Mandatory ${PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL} open-password encryption",
                "Backup Password / Keys Included?" to "NEVER — Passwords, PINs, CVVs, OTPs, and keys are strictly excluded from all PDFs",
                "Instructions for Authorised Family" to "Store this encrypted PDF separately from its open password. If the PDF password is lost, generate a fresh encrypted PDF from the Family Legacy Vault database."
            )
        )

        w.drawCalloutBanner(
            title = "LEGAL & FINANCIAL DISCLAIMERS",
            body = "1. Informational Record Only: This Family Financial & Legacy Dossier is a private organisational record compiled from user-entered data and is not financial, tax, investment, or legal advice.\n" +
                "2. Verification Required: Financial balances, valuations, interest rates, and policy coverages marked as estimates must be independently confirmed with the respective financial institutions.\n" +
                "3. Nomination vs. Legal Succession: Nominees recorded herein are informational; nomination does not override applicable succession law or a validly executed Will.\n" +
                "4. Not a Valid Will: Nothing in this PDF constitutes a legally binding Will or Power of Attorney unless executed independently according to law.\n" +
                "5. Confidentiality: This file contains unmasked personal and financial identifiers protected by AES-256 PDF password encryption. Share only with authorised family members and communicate the open password via a separate secure channel.",
            bgColor = VaultPdfPalette.NAVY_SOFT,
            accentColor = VaultPdfPalette.NAVY
        )
    }
}
