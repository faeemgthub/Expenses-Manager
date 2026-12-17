package com.example.vault.data

import com.example.domain.IdGenerator
import com.example.vault.security.VaultSecurityManager
import java.io.File

private typealias JSONObject = VaultJsonObject
private typealias JSONArray = VaultJsonArray

/**
 * Snapshot preview returned before mutating any database tables during Family Vault restoration.
 */
data class VaultBackupPreview(
    val schema: String,
    val dbVersion: Int,
    val exportedAt: Long,
    val checksumVerified: Boolean,
    val isLegacyFormat: Boolean,
    val memberCount: Int,
    val bankCount: Int,
    val investmentCount: Int,
    val insuranceCount: Int,
    val assetCount: Int,
    val liabilityCount: Int,
    val documentCount: Int,
    val attachmentCount: Int,
    val contactCount: Int,
    val instructionCount: Int,
    val trustedContactCount: Int,
    val nomineeCount: Int,
    val missingAttachmentsInBundle: List<String> = emptyList(),
    val compatibilityWarning: String? = null
) {
    val totalRecords: Int
        get() = memberCount + bankCount + investmentCount + insuranceCount + assetCount +
            liabilityCount + documentCount + contactCount + instructionCount + trustedContactCount + nomineeCount
}

/**
 * Structured outcome of restoring a Family Vault Migration Bundle on the same or a new device.
 */
data class VaultRestoreReport(
    val schema: String,
    val dbVersion: Int,
    val restoredAt: Long,
    val totalRecordsRestored: Int,
    val memberCount: Int,
    val bankCount: Int,
    val investmentCount: Int,
    val insuranceCount: Int,
    val assetCount: Int,
    val liabilityCount: Int,
    val documentCount: Int,
    val nomineeCount: Int,
    val attachmentsExpected: Int,
    val attachmentsRestored: Int,
    val missingAttachments: List<String> = emptyList(),
    val corruptedAttachments: List<String> = emptyList(),
    val orphanedReferences: List<String> = emptyList(),
    val reEncryptedWithCurrentKeystore: Boolean = true
) {
    val hasWarnings: Boolean
        get() = missingAttachments.isNotEmpty() || corruptedAttachments.isNotEmpty() || orphanedReferences.isNotEmpty()

    val summaryText: String
        get() = buildString {
            append("Restored $totalRecordsRestored vault records")
            if (attachmentsExpected > 0) {
                append(" and $attachmentsRestored/$attachmentsExpected encrypted attachment(s)")
            }
            append(" (re-encrypted with this device's Keystore).")
            if (missingAttachments.isNotEmpty()) {
                append(" Missing attachments: ${missingAttachments.size}.")
            }
            if (corruptedAttachments.isNotEmpty()) {
                append(" Corrupted attachments skipped: ${corruptedAttachments.size}.")
            }
            if (orphanedReferences.isNotEmpty()) {
                append(" Relationship warnings: ${orphanedReferences.size}.")
            }
        }
}

data class VaultBackupAttachmentPayload(
    val internalFileName: String,
    val originalFileName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val sha256: String,
    val plainBytes: ByteArray
)

data class VaultBackupSnapshot(
    val members: List<VaultMember>,
    val banks: List<VaultBankAccount>,
    val investments: List<VaultInvestment>,
    val insurances: List<VaultInsurance>,
    val assets: List<VaultAsset>,
    val liabilities: List<VaultLiability>,
    val documents: List<VaultDocument>,
    val contacts: List<VaultContact>,
    val instructions: List<VaultInstruction>,
    val trustedContacts: List<VaultTrustedContact>,
    val nominees: List<VaultNominee>,
    val attachments: List<VaultBackupAttachmentPayload> = emptyList(),
    val missingAttachmentsAtExport: List<String> = emptyList()
)

data class DecodedVaultBackupBundle(
    val preview: VaultBackupPreview,
    val dataRoot: VaultJsonObject,
    val attachmentsByInternalName: Map<String, VaultJsonObject>
)

/**
 * Pure-Kotlin v2 Family Vault Migration Bundle encoder/verifier/decoder.
 *
 * Security & migration properties:
 * - Bundles all 11 Vault record collections, relationships (`memberId`, `documentId`, `recordType`/`recordId`,
 *   linked expense IDs), encryption/migration metadata, AND actual document attachment bytes.
 * - Computes a SHA-256 manifest digest over the canonical data payload before AES-256-GCM encryption.
 * - Verifies bundle integrity immediately upon creation and again before restoration.
 * - Backward-compatible with legacy `family_legacy_vault_v1` backups.
 * - Never exports or relies on hardware Android Keystore key material from the source device.
 */
object VaultBackupCodec {
    const val CURRENT_SCHEMA = "family_legacy_vault_v2"
    const val LEGACY_SCHEMA = "family_legacy_vault_v1"
    const val CURRENT_DB_VERSION = 13

    /**
     * Serializes a complete [VaultBackupSnapshot] (including decrypted attachment bytes inside
     * the passphrase-encrypted envelope), attaches a SHA-256 manifest, encrypts with PBKDF2 + AES-256-GCM,
     * and self-verifies the encrypted payload before returning it.
     */
    fun encodeAndVerify(
        snapshot: VaultBackupSnapshot,
        passphrase: String,
        dbVersion: Int = CURRENT_DB_VERSION
    ): String {
        val exportedAt = System.currentTimeMillis()
        val dataObj = JSONObject().apply {
            put("members", JSONArray().apply {
                snapshot.members.forEach { m ->
                    put(JSONObject().apply {
                        put("id", m.id); put("fullName", m.fullName); put("relationship", m.relationship)
                        put("dob", m.dateOfBirth); put("mobile", m.mobile); put("email", m.email)
                        put("address", m.address); put("emergencyContact", m.emergencyContact)
                        put("idRefs", m.idRefs); put("photoFileName", m.photoFileName)
                        put("consentConfirmed", m.consentConfirmed)
                        put("consentNote", m.consentNote); put("notes", m.notes)
                        put("createdAt", m.createdAt); put("updatedAt", m.updatedAt)
                        put("lastVerifiedAt", m.lastVerifiedAt); put("verificationStatus", m.verificationStatus)
                    })
                }
            })
            put("banks", JSONArray().apply {
                snapshot.banks.forEach { b ->
                    put(JSONObject().apply {
                        put("id", b.id); put("memberId", b.memberId)
                        put("linkedExpenseAccountId", b.linkedExpenseAccountId ?: JSONObject.NULL)
                        put("documentId", b.documentId ?: JSONObject.NULL)
                        put("bankName", b.bankName); put("branch", b.branch); put("accountHolder", b.accountHolder)
                        put("accountType", b.accountType); put("accountNumber", b.accountNumber)
                        put("maskedAccountNumber", b.maskedAccountNumber); put("ifsc", b.ifsc)
                        put("jointHolder", b.jointHolder); put("nomineeName", b.nomineeName)
                        put("nomineeRelationship", b.nomineeRelationship); put("nomineeContact", b.nomineeContact)
                        put("nomineeVerifiedDate", b.nomineeVerifiedDate); put("internetBankingUrl", b.internetBankingUrl)
                        put("branchContact", b.branchContact); put("approxBalance", b.approxBalance)
                        put("investmentAmount", b.investmentAmount); put("maturityAmount", b.maturityAmount)
                        put("maturityDate", b.maturityDate); put("notes", b.notes)
                        put("createdAt", b.createdAt); put("updatedAt", b.updatedAt)
                        put("lastVerifiedAt", b.lastVerifiedAt); put("verificationStatus", b.verificationStatus)
                    })
                }
            })
            put("investments", JSONArray().apply {
                snapshot.investments.forEach { inv ->
                    put(JSONObject().apply {
                        put("id", inv.id); put("memberId", inv.memberId)
                        put("documentId", inv.documentId ?: JSONObject.NULL)
                        put("category", inv.category)
                        put("institutionName", inv.institutionName); put("scheme", inv.schemeOrPortfolioName)
                        put("accountOrFolio", inv.accountOrFolio); put("secondaryId", inv.secondaryId)
                        put("holderName", inv.holderName); put("jointHolder", inv.jointHolder)
                        put("nomineeName", inv.nomineeName); put("nomineeRelationship", inv.nomineeRelationship)
                        put("nomineeContact", inv.nomineeContact); put("nomineeVerifiedDate", inv.nomineeVerifiedDate)
                        put("approxValue", inv.approxValue); put("statementDate", inv.statementDate)
                        put("maturityDate", inv.maturityDate); put("supportContact", inv.supportContact)
                        put("notes", inv.notes); put("createdAt", inv.createdAt); put("updatedAt", inv.updatedAt)
                        put("lastVerifiedAt", inv.lastVerifiedAt); put("verificationStatus", inv.verificationStatus)
                    })
                }
            })
            put("insurances", JSONArray().apply {
                snapshot.insurances.forEach { ins ->
                    put(JSONObject().apply {
                        put("id", ins.id); put("memberId", ins.memberId)
                        put("linkedExpenseInsuranceId", ins.linkedExpenseInsuranceId ?: JSONObject.NULL)
                        put("documentId", ins.documentId ?: JSONObject.NULL)
                        put("section", ins.section); put("insurer", ins.insurer)
                        put("policyNumber", ins.policyNumber); put("policyholder", ins.policyholder)
                        put("lifeAssuredOrMembers", ins.lifeAssuredOrMembers); put("planType", ins.planType)
                        put("sumAssured", ins.sumAssured); put("commencementDate", ins.commencementDate)
                        put("premiumAmount", ins.premiumAmount); put("premiumFrequency", ins.premiumFrequency)
                        put("nextPremiumDueDate", ins.nextPremiumDueDate); put("policyExpiryDate", ins.policyExpiryDate)
                        put("nomineeName", ins.nomineeName); put("nomineeRelationship", ins.nomineeRelationship)
                        put("nomineeContact", ins.nomineeContact); put("nomineeVerifiedDate", ins.nomineeVerifiedDate)
                        put("beneficiaryDetails", ins.beneficiaryDetails); put("cashlessNetworkOrTpa", ins.cashlessNetworkOrTpa)
                        put("agentContact", ins.agentContact); put("claimHelpline", ins.claimHelpline)
                        put("notes", ins.notes); put("createdAt", ins.createdAt); put("updatedAt", ins.updatedAt)
                        put("lastVerifiedAt", ins.lastVerifiedAt); put("verificationStatus", ins.verificationStatus)
                    })
                }
            })
            put("assets", JSONArray().apply {
                snapshot.assets.forEach { a ->
                    put(JSONObject().apply {
                        put("id", a.id); put("memberId", a.memberId)
                        put("documentId", a.documentId ?: JSONObject.NULL)
                        put("assetType", a.assetType)
                        put("description", a.description); put("ownerName", a.ownerName); put("jointOwner", a.jointOwner)
                        put("purchaseDate", a.purchaseDate); put("approxValue", a.approxValue)
                        put("documentRef", a.documentRef); put("storageLocation", a.storageLocation)
                        put("nomineeName", a.nomineeName); put("nomineeRelationship", a.nomineeRelationship)
                        put("nomineeVerifiedDate", a.nomineeVerifiedDate); put("successionNotes", a.successionNotes)
                        put("importantContact", a.importantContact); put("notes", a.notes)
                        put("createdAt", a.createdAt); put("updatedAt", a.updatedAt)
                        put("lastVerifiedAt", a.lastVerifiedAt); put("verificationStatus", a.verificationStatus)
                    })
                }
            })
            put("liabilities", JSONArray().apply {
                snapshot.liabilities.forEach { l ->
                    put(JSONObject().apply {
                        put("id", l.id); put("memberId", l.memberId)
                        put("linkedExpenseLoanId", l.linkedExpenseLoanId ?: JSONObject.NULL)
                        put("linkedExpenseCardId", l.linkedExpenseCardId ?: JSONObject.NULL)
                        put("documentId", l.documentId ?: JSONObject.NULL)
                        put("liabilityType", l.liabilityType); put("lender", l.lender); put("loanHolder", l.loanHolder)
                        put("accountRef", l.accountRef); put("outstandingPrincipal", l.outstandingPrincipal)
                        put("emi", l.emi); put("interestRate", l.interestRate)
                        put("nextDueDate", l.nextDueDate); put("maturityDate", l.maturityDate)
                        put("coBorrower", l.coBorrower); put("guarantor", l.guarantor)
                        put("lenderContact", l.lenderContact); put("notes", l.notes)
                        put("createdAt", l.createdAt); put("updatedAt", l.updatedAt)
                        put("lastVerifiedAt", l.lastVerifiedAt); put("verificationStatus", l.verificationStatus)
                    })
                }
            })
            put("contacts", JSONArray().apply {
                snapshot.contacts.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id); put("memberId", c.memberId ?: JSONObject.NULL)
                        put("name", c.name); put("roleCategory", c.roleCategory); put("organization", c.organization)
                        put("phone", c.phone); put("email", c.email); put("website", c.website); put("notes", c.notes)
                        put("createdAt", c.createdAt); put("updatedAt", c.updatedAt)
                        put("lastVerifiedAt", c.lastVerifiedAt); put("verificationStatus", c.verificationStatus)
                    })
                }
            })
            put("instructions", JSONArray().apply {
                snapshot.instructions.forEach { ins ->
                    put(JSONObject().apply {
                        put("id", ins.id); put("category", ins.category); put("title", ins.title)
                        put("content", ins.content); put("isChecklistItem", ins.isChecklistItem)
                        put("isCompleted", ins.isCompleted); put("sortOrder", ins.sortOrder)
                        put("createdAt", ins.createdAt); put("updatedAt", ins.updatedAt)
                        put("lastVerifiedAt", ins.lastVerifiedAt); put("verificationStatus", ins.verificationStatus)
                    })
                }
            })
            put("trustedContacts", JSONArray().apply {
                snapshot.trustedContacts.forEach { tc ->
                    put(JSONObject().apply {
                        put("id", tc.id); put("name", tc.name); put("relationship", tc.relationship)
                        put("phone", tc.phone); put("email", tc.email)
                        put("permittedScopes", tc.permittedScopes.joinToString(","))
                        put("verificationRequirement", tc.verificationRequirement)
                        put("isRevoked", tc.isRevoked); put("grantedAt", tc.grantedAt)
                        put("revokedAt", tc.revokedAt ?: JSONObject.NULL); put("notes", tc.notes)
                    })
                }
            })
            put("documents", JSONArray().apply {
                snapshot.documents.forEach { d ->
                    put(JSONObject().apply {
                        put("id", d.id); put("memberId", d.memberId ?: JSONObject.NULL)
                        put("title", d.title); put("category", d.category)
                        put("internalFileName", d.internalFileName); put("originalFileName", d.originalFileName)
                        put("mimeType", d.mimeType); put("fileSizeBytes", d.fileSizeBytes)
                        put("physicalLocation", d.physicalLocation); put("expiryDate", d.expiryDate)
                        put("notes", d.notes); put("createdAt", d.createdAt); put("updatedAt", d.updatedAt)
                        put("lastVerifiedAt", d.lastVerifiedAt); put("verificationStatus", d.verificationStatus)
                    })
                }
            })
            put("nominees", JSONArray().apply {
                snapshot.nominees.forEach { n ->
                    put(JSONObject().apply {
                        put("id", n.id); put("recordType", n.recordType); put("recordId", n.recordId)
                        put("memberId", n.memberId); put("fullName", n.fullName); put("relationship", n.relationship)
                        put("dateOfBirth", n.dateOfBirth); put("contact", n.contact); put("address", n.address)
                        put("allocationPercent", n.allocationPercent); put("isMinor", n.isMinor)
                        put("guardianName", n.guardianName); put("guardianRelationship", n.guardianRelationship)
                        put("guardianContact", n.guardianContact); put("notes", n.notes)
                        put("status", n.status); put("verifiedDate", n.verifiedDate)
                        put("createdAt", n.createdAt); put("updatedAt", n.updatedAt)
                    })
                }
            })
            put("attachments", JSONArray().apply {
                snapshot.attachments.forEach { att ->
                    put(JSONObject().apply {
                        put("internalFileName", att.internalFileName)
                        put("originalFileName", att.originalFileName)
                        put("mimeType", att.mimeType)
                        put("fileSizeBytes", att.fileSizeBytes)
                        put("sha256", att.sha256)
                        put("dataB64", VaultSecurityManager.encodeB64(att.plainBytes))
                    })
                }
            })
        }

        val dataJsonString = dataObj.toString()
        val dataSha256 = VaultSecurityManager.sha256Hex(dataJsonString.toByteArray(Charsets.UTF_8))

        val manifestObj = JSONObject().apply {
            put("schema", CURRENT_SCHEMA)
            put("dbVersion", dbVersion)
            put("exportedAt", exportedAt)
            put("encryptionSpec", "PBKDF2-HMAC-SHA256-150000+AES-256-GCM")
            put("fieldCipherVersion", VaultSecurityManager.FIELD_PREFIX_V2)
            put("payloadSha256", dataSha256)
            put("recordCounts", JSONObject().apply {
                put("members", snapshot.members.size)
                put("banks", snapshot.banks.size)
                put("investments", snapshot.investments.size)
                put("insurances", snapshot.insurances.size)
                put("assets", snapshot.assets.size)
                put("liabilities", snapshot.liabilities.size)
                put("documents", snapshot.documents.size)
                put("attachments", snapshot.attachments.size)
                put("contacts", snapshot.contacts.size)
                put("instructions", snapshot.instructions.size)
                put("trustedContacts", snapshot.trustedContacts.size)
                put("nominees", snapshot.nominees.size)
            })
            if (snapshot.missingAttachmentsAtExport.isNotEmpty()) {
                put("missingAttachmentsAtExport", JSONArray(snapshot.missingAttachmentsAtExport))
            }
        }

        val envelope = JSONObject().apply {
            put("schema", CURRENT_SCHEMA)
            put("exportedAt", exportedAt)
            put("manifest", manifestObj)
            put("dataJson", dataJsonString)
        }

        val encrypted = VaultSecurityManager.encryptVaultBackup(envelope.toString(), passphrase)
        // Mandatory post-export integrity verification: decrypt and validate manifest digest before returning
        val verified = decodeAndVerify(encrypted, passphrase)
        check(verified.preview.checksumVerified) {
            "Encrypted Family Vault backup failed post-export integrity verification."
        }
        return encrypted
    }

    /**
     * Decrypts, validates schema/manifest/SHA-256 digest, checks DB version compatibility,
     * and detects any missing attachment payloads WITHOUT modifying database or filesystem state.
     */
    fun decodeAndVerify(encryptedPayload: String, passphrase: String): DecodedVaultBackupBundle {
        val plainJson = VaultSecurityManager.decryptVaultBackup(encryptedPayload, passphrase)
        val root = JSONObject(plainJson)
        val schema = root.optString("schema")

        val isLegacy: Boolean
        val dbVersion: Int
        val exportedAt: Long
        val checksumVerified: Boolean
        val dataRoot: JSONObject

        when (schema) {
            CURRENT_SCHEMA -> {
                isLegacy = false
                val manifest = root.optJSONObject("manifest")
                    ?: throw IllegalArgumentException("Incomplete Family Vault backup: missing manifest.")
                val dataJsonStr = root.optString("dataJson", "")
                require(dataJsonStr.isNotBlank()) {
                    "Incomplete Family Vault backup: missing payload data."
                }
                val expectedSha = manifest.optString("payloadSha256", "")
                require(expectedSha.length == 64) {
                    "Incomplete Family Vault backup: missing integrity checksum."
                }
                val actualSha = VaultSecurityManager.sha256Hex(dataJsonStr.toByteArray(Charsets.UTF_8))
                require(actualSha.equals(expectedSha, ignoreCase = true)) {
                    "Family Vault backup integrity check failed (SHA-256 mismatch)."
                }
                checksumVerified = true
                dbVersion = manifest.optInt("dbVersion", CURRENT_DB_VERSION)
                exportedAt = manifest.optLong("exportedAt", root.optLong("exportedAt", 0L))
                dataRoot = JSONObject(dataJsonStr)
                // Validate required collections exist in v2 backup
                val requiredKeys = listOf("members", "banks", "investments", "insurances", "assets", "liabilities", "documents")
                for (k in requiredKeys) {
                    require(dataRoot.has(k) && dataRoot.optJSONArray(k) != null) {
                        "Incomplete Family Vault backup: missing '$k' collection."
                    }
                }
            }
            LEGACY_SCHEMA -> {
                isLegacy = true
                dbVersion = root.optInt("dbVersion", 7)
                exportedAt = root.optLong("exportedAt", 0L)
                checksumVerified = true // Authenticated via AES-GCM tag in FLVB1 envelope
                dataRoot = root
            }
            else -> throw IllegalArgumentException("Unsupported Family Vault backup schema: '$schema'")
        }

        val attachmentsMap = linkedMapOf<String, JSONObject>()
        dataRoot.optJSONArray("attachments")?.let { attArr ->
            for (i in 0 until attArr.length()) {
                val obj = attArr.optJSONObject(i) ?: continue
                val key = obj.optString("internalFileName").trim()
                if (key.isNotEmpty()) attachmentsMap[key] = obj
            }
        }

        val missingInBundle = mutableListOf<String>()
        dataRoot.optJSONArray("documents")?.let { docsArr ->
            for (i in 0 until docsArr.length()) {
                val doc = docsArr.optJSONObject(i) ?: continue
                val internal = doc.optString("internalFileName").trim()
                if (internal.isNotEmpty() && !attachmentsMap.containsKey(internal)) {
                    val label = doc.optString("originalFileName").ifBlank { doc.optString("title").ifBlank { internal } }
                    missingInBundle.add(label)
                }
            }
        }

        val compatWarning = when {
            dbVersion > CURRENT_DB_VERSION ->
                "Backup was created by a newer database version (v$dbVersion > v$CURRENT_DB_VERSION). Some newer fields may be ignored."
            isLegacy && missingInBundle.isNotEmpty() ->
                "Legacy v1 backup contains metadata only (${missingInBundle.size} attachment file(s) were not bundled)."
            else -> null
        }

        val preview = VaultBackupPreview(
            schema = schema,
            dbVersion = dbVersion,
            exportedAt = exportedAt,
            checksumVerified = checksumVerified,
            isLegacyFormat = isLegacy,
            memberCount = dataRoot.optJSONArray("members")?.length() ?: 0,
            bankCount = dataRoot.optJSONArray("banks")?.length() ?: 0,
            investmentCount = dataRoot.optJSONArray("investments")?.length() ?: 0,
            insuranceCount = dataRoot.optJSONArray("insurances")?.length() ?: 0,
            assetCount = dataRoot.optJSONArray("assets")?.length() ?: 0,
            liabilityCount = dataRoot.optJSONArray("liabilities")?.length() ?: 0,
            documentCount = dataRoot.optJSONArray("documents")?.length() ?: 0,
            attachmentCount = attachmentsMap.size,
            contactCount = dataRoot.optJSONArray("contacts")?.length() ?: 0,
            instructionCount = dataRoot.optJSONArray("instructions")?.length() ?: 0,
            trustedContactCount = dataRoot.optJSONArray("trustedContacts")?.length() ?: 0,
            nomineeCount = dataRoot.optJSONArray("nominees")?.length() ?: 0,
            missingAttachmentsInBundle = missingInBundle,
            compatibilityWarning = compatWarning
        )

        return DecodedVaultBackupBundle(
            preview = preview,
            dataRoot = dataRoot,
            attachmentsByInternalName = attachmentsMap
        )
    }

    /**
     * Restores attachment bytes from [decoded] into [secureDocsDir], verifying per-file SHA-256
     * and re-encrypting every file using the destination device's Keystore.
     */
    fun restoreAttachmentsToDir(
        decoded: DecodedVaultBackupBundle,
        secureDocsDir: File
    ): Triple<Int, List<String>, List<String>> {
        var restoredCount = 0
        val missing = mutableListOf<String>()
        val corrupted = mutableListOf<String>()

        val docsArr = decoded.dataRoot.optJSONArray("documents") ?: JSONArray()
        val restoredInternalNames = mutableSetOf<String>()

        for (i in 0 until docsArr.length()) {
            val doc = docsArr.optJSONObject(i) ?: continue
            val internal = doc.optString("internalFileName").trim()
            if (internal.isEmpty()) continue
            val label = doc.optString("originalFileName").ifBlank { doc.optString("title").ifBlank { internal } }
            val attObj = decoded.attachmentsByInternalName[internal]
            if (attObj == null) {
                missing.add(label)
                continue
            }
            val b64 = attObj.optString("dataB64", "")
            val expectedSha = attObj.optString("sha256", "")
            if (b64.isBlank()) {
                corrupted.add("$label (empty attachment bytes)")
                continue
            }
            val plainBytes = try {
                VaultSecurityManager.decodeB64(b64)
            } catch (_: Exception) {
                corrupted.add("$label (invalid Base64)")
                continue
            }
            if (expectedSha.isNotBlank()) {
                val actualSha = VaultSecurityManager.sha256Hex(plainBytes)
                if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                    corrupted.add("$label (SHA-256 mismatch)")
                    continue
                }
            }
            if (restoredInternalNames.add(internal)) {
                VaultSecurityManager.writeEncryptedAttachmentBytes(secureDocsDir, internal, plainBytes)
                restoredCount++
            }
            plainBytes.fill(0)
        }
        return Triple(restoredCount, missing, corrupted)
    }

    /** Advances [IdGenerator] past all restored record IDs so future creations never collide. */
    fun advanceIdWatermark(dataRoot: VaultJsonObject) {
        val tables = listOf(
            "members", "banks", "investments", "insurances", "assets",
            "liabilities", "documents", "contacts", "instructions", "trustedContacts", "nominees"
        )
        for (table in tables) {
            val arr = dataRoot.optJSONArray(table) ?: continue
            for (i in 0 until arr.length()) {
                val id = arr.optJSONObject(i)?.optLong("id", 0L) ?: 0L
                if (id > 0L) IdGenerator.ensureAtLeast(id)
            }
        }
    }
}
