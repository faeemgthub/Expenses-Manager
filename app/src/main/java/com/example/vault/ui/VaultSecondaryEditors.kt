package com.example.vault.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.MoneyUtils
import com.example.ui.components.DatePickerField
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.LocalMoneyColors
import com.example.vault.data.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultAssetEditorSheet(
    existing: VaultAsset?,
    members: List<VaultMember>,
    defaultMemberId: Long,
    savedNominees: List<SavedNomineeProfile> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (VaultAsset) -> Unit
) {
    val mc = LocalMoneyColors.current
    val autoFillNominee = remember(existing, savedNominees) {
        if (existing == null) VaultNomineeMemory.defaultAutoFill(savedNominees) else null
    }
    var memberId by remember { mutableStateOf(existing?.memberId ?: defaultMemberId) }
    var assetType by remember { mutableStateOf(existing?.assetType ?: "Residential Property") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var ownerName by remember { mutableStateOf(existing?.ownerName ?: "") }
    var jointOwner by remember { mutableStateOf(existing?.jointOwner ?: "") }
    var purchaseDate by remember { mutableStateOf(existing?.purchaseDate ?: "") }
    var approxValueText by remember { mutableStateOf(existing?.approxValue?.takeIf { it > 0 }?.toString() ?: "") }
    var docRef by remember { mutableStateOf(existing?.documentRef ?: "") }
    var storageLoc by remember { mutableStateOf(existing?.storageLocation ?: "") }
    var nomineeName by remember { mutableStateOf(existing?.nomineeName ?: autoFillNominee?.fullName.orEmpty()) }
    var nomineeRel by remember { mutableStateOf(existing?.nomineeRelationship ?: autoFillNominee?.relationship.orEmpty()) }
    var nomineeVerified by remember { mutableStateOf(existing?.nomineeVerifiedDate ?: autoFillNominee?.verifiedDate.orEmpty()) }
    var nomineeAutoFilled by remember { mutableStateOf(autoFillNominee != null) }
    var successionNotes by remember { mutableStateOf(existing?.successionNotes ?: "") }
    var contact by remember { mutableStateOf(existing?.importantContact ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var status by remember { mutableStateOf(existing?.verificationStatus ?: VaultVerificationStatus.ESTIMATE) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = mc.cardBackground) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(if (existing == null) "Add Property / Asset" else "Edit Asset", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            VaultMemberPickerRow(members, memberId, { memberId = it })
            VaultChipSelector("Asset Type", VaultConstants.ASSET_TYPES, assetType) { assetType = it }
            VaultFormField(description, { description = it; errorMsg = null }, "Asset Description *", placeholder = "e.g., 3BHK Flat, Honda City, 120g Gold")
            VaultFormField(ownerName, { ownerName = it }, "Owner Name")
            VaultFormField(jointOwner, { jointOwner = it }, "Joint Owner (Optional)")
            DatePickerField(
                label = "Purchase Date",
                dateYmd = purchaseDate,
                onDateSelected = { purchaseDate = it },
                maxDateYmd = MoneyUtils.todayYmd(),
                placeholder = "Select date (DD-MM-YYYY)"
            )
            VaultFormField(approxValueText, { approxValueText = it }, "Approximate Value", keyboardType = KeyboardType.Decimal)
            VaultFormField(docRef, { docRef = it }, "Registry / Document Reference")
            VaultFormField(storageLoc, { storageLoc = it }, "Physical Storage Location", placeholder = "e.g., Home Safe / Bank Locker #42")
            VaultSavedNomineePicker(
                profiles = savedNominees,
                selectedName = nomineeName,
                wasAutoFilled = nomineeAutoFilled,
                onSelectProfile = { profile ->
                    nomineeName = profile.fullName
                    nomineeRel = profile.relationship
                    if (profile.verifiedDate.isNotBlank()) nomineeVerified = profile.verifiedDate
                    nomineeAutoFilled = false
                },
                onClear = {
                    nomineeName = ""
                    nomineeRel = ""
                    nomineeVerified = ""
                    nomineeAutoFilled = false
                }
            )
            VaultFormField(nomineeName, { nomineeName = it; nomineeAutoFilled = false }, "Nominee (if applicable)")
            VaultFormField(nomineeRel, { nomineeRel = it; nomineeAutoFilled = false }, "Nominee Relationship")
            DatePickerField(
                label = "Nomination Verified Date",
                dateYmd = nomineeVerified,
                onDateSelected = { nomineeVerified = it; nomineeAutoFilled = false },
                maxDateYmd = MoneyUtils.todayYmd(),
                placeholder = "Select date (DD-MM-YYYY)"
            )
            VaultFormField(successionNotes, { successionNotes = it }, "Succession / Will Notes", singleLine = false, minLines = 2)
            VaultFormField(contact, { contact = it }, "Important Contact (Society / Dealer / Lawyer)")
            VaultFormField(notes, { notes = it }, "Additional Notes", singleLine = false, minLines = 2)
            VaultVerificationSelector(status) { status = it }
            if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = mc.danger, style = MaterialTheme.typography.labelMedium)
            PrimaryActionButton(
                text = "Save Asset",
                onClick = {
                    if (description.isBlank()) { errorMsg = "Enter asset description"; return@PrimaryActionButton }
                    onSave(
                        VaultAsset(
                            id = existing?.id ?: 0L,
                            memberId = memberId,
                            assetType = assetType,
                            description = description,
                            ownerName = ownerName,
                            jointOwner = jointOwner,
                            purchaseDate = purchaseDate,
                            approxValue = MoneyUtils.parseDecimalInput(approxValueText) ?: 0.0,
                            documentRef = docRef,
                            storageLocation = storageLoc,
                            nomineeName = nomineeName,
                            nomineeRelationship = nomineeRel,
                            nomineeVerifiedDate = nomineeVerified,
                            successionNotes = successionNotes,
                            importantContact = contact,
                            notes = notes,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                            lastVerifiedAt = System.currentTimeMillis(),
                            verificationStatus = status
                        )
                    )
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultLiabilityEditorSheet(
    existing: VaultLiability?,
    members: List<VaultMember>,
    defaultMemberId: Long,
    onDismiss: () -> Unit,
    onSave: (VaultLiability) -> Unit
) {
    val mc = LocalMoneyColors.current
    var memberId by remember { mutableStateOf(existing?.memberId ?: defaultMemberId) }
    var type by remember { mutableStateOf(existing?.liabilityType ?: "Home Loan") }
    var lender by remember { mutableStateOf(existing?.lender ?: "") }
    var holder by remember { mutableStateOf(existing?.loanHolder ?: "") }
    var accountRef by remember { mutableStateOf(existing?.accountRef ?: "") }
    var outstandingText by remember { mutableStateOf(existing?.outstandingPrincipal?.takeIf { it > 0 }?.toString() ?: "") }
    var emiText by remember { mutableStateOf(existing?.emi?.takeIf { it > 0 }?.toString() ?: "") }
    var rateText by remember { mutableStateOf(existing?.interestRate?.takeIf { it > 0 }?.toString() ?: "") }
    var nextDue by remember { mutableStateOf(existing?.nextDueDate ?: "") }
    var maturity by remember { mutableStateOf(existing?.maturityDate ?: "") }
    var coBorrower by remember { mutableStateOf(existing?.coBorrower ?: "") }
    var guarantor by remember { mutableStateOf(existing?.guarantor ?: "") }
    var lenderContact by remember { mutableStateOf(existing?.lenderContact ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var status by remember { mutableStateOf(existing?.verificationStatus ?: VaultVerificationStatus.ESTIMATE) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = mc.cardBackground) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (existing == null || existing.isFromExpenseManager) "Save Loan / Liability Details" else "Edit Liability",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            VaultMemberPickerRow(members, memberId, { memberId = it })
            VaultChipSelector("Liability Type", VaultConstants.LIABILITY_TYPES, type) { type = it }
            VaultFormField(lender, { lender = it; errorMsg = null }, "Lender / Bank *", placeholder = "e.g., SBI Home Loan, HDFC")
            VaultFormField(holder, { holder = it }, "Loan Holder")
            VaultFormField(accountRef, { accountRef = it }, "Loan Account Number / Reference (Encrypted)")
            VaultFormField(outstandingText, { outstandingText = it }, "Outstanding Principal", keyboardType = KeyboardType.Decimal)
            VaultFormField(emiText, { emiText = it }, "Monthly EMI", keyboardType = KeyboardType.Decimal)
            VaultFormField(rateText, { rateText = it }, "Interest Rate (% p.a.)", keyboardType = KeyboardType.Decimal)
            DatePickerField(
                label = "Next Due Date",
                dateYmd = nextDue,
                onDateSelected = { nextDue = it },
                placeholder = "Select due date (DD-MM-YYYY)"
            )
            DatePickerField(
                label = "Loan Maturity Date",
                dateYmd = maturity,
                onDateSelected = { maturity = it },
                placeholder = "Select maturity date (DD-MM-YYYY)"
            )
            VaultFormField(coBorrower, { coBorrower = it }, "Co-Borrower (Optional)")
            VaultFormField(guarantor, { guarantor = it }, "Guarantor (Optional)")
            VaultFormField(lenderContact, { lenderContact = it }, "Lender Contact / RM")
            VaultFormField(notes, { notes = it }, "Notes (e.g., linked home loan insurance)", singleLine = false, minLines = 2)
            VaultVerificationSelector(status) { status = it }
            if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = mc.danger, style = MaterialTheme.typography.labelMedium)
            PrimaryActionButton(
                text = "Save Liability",
                onClick = {
                    if (lender.isBlank()) { errorMsg = "Enter lender name"; return@PrimaryActionButton }
                    onSave(
                        VaultLiability(
                            id = if (existing?.isFromExpenseManager == true) 0L else (existing?.id ?: 0L),
                            memberId = memberId,
                            linkedExpenseLoanId = existing?.linkedExpenseLoanId,
                            linkedExpenseCardId = existing?.linkedExpenseCardId,
                            liabilityType = type,
                            lender = lender,
                            loanHolder = holder,
                            accountRef = accountRef,
                            outstandingPrincipal = MoneyUtils.parseDecimalInput(outstandingText) ?: 0.0,
                            emi = MoneyUtils.parseDecimalInput(emiText) ?: 0.0,
                            interestRate = MoneyUtils.parseDecimalInput(rateText) ?: 0.0,
                            nextDueDate = nextDue,
                            maturityDate = maturity,
                            coBorrower = coBorrower,
                            guarantor = guarantor,
                            lenderContact = lenderContact,
                            notes = notes,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                            lastVerifiedAt = System.currentTimeMillis(),
                            verificationStatus = status
                        )
                    )
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultDocumentEditorSheet(
    existing: VaultDocument?,
    members: List<VaultMember>,
    defaultMemberId: Long,
    onDismiss: () -> Unit,
    onSave: (VaultDocument, Uri?, String?, String?) -> Unit
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    var memberId by remember { mutableStateOf(existing?.memberId ?: defaultMemberId) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var category by remember { mutableStateOf(existing?.category ?: "Insurance Policy") }
    var physicalLoc by remember { mutableStateOf(existing?.physicalLocation ?: "") }
    var expiry by remember { mutableStateOf(existing?.expiryDate ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var status by remember { mutableStateOf(existing?.verificationStatus ?: VaultVerificationStatus.VERIFIED) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedFileName by remember { mutableStateOf(existing?.originalFileName ?: "") }
    var pickedMime by remember { mutableStateOf(existing?.mimeType ?: "application/pdf") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Zero-permission SAF OpenDocument for PDF & Image attachments
    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pickedUri = uri
            pickedMime = context.contentResolver.getType(uri) ?: "application/pdf"
            var resolvedName = "vault-document"
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) resolvedName = c.getString(0) ?: resolvedName
                }
            }
            pickedFileName = resolvedName
            if (title.isBlank()) title = resolvedName.substringBeforeLast('.')
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = mc.cardBackground) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(if (existing == null) "Add Important Document" else "Edit Document", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            VaultMemberPickerRow(members, memberId, { memberId = it }, allowFamilyWide = true)
            VaultChipSelector("Document Category", VaultConstants.DOCUMENT_CATEGORIES, category) { category = it }

            OutlinedButton(
                onClick = { docPicker.launch(arrayOf("application/pdf", "image/*")) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.AttachFile, contentDescription = "Attach document file", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    when {
                        pickedUri != null -> "Selected: $pickedFileName (Encrypted on save)"
                        !existing?.internalFileName.isNullOrBlank() -> "Replace Encrypted File (${existing?.originalFileName})"
                        else -> "Attach PDF or Image (Optional · Encrypted)"
                    }
                )
            }

            VaultFormField(title, { title = it; errorMsg = null }, "Document Name *", placeholder = "e.g., Term Policy Schedule, House Sale Deed")
            VaultFormField(physicalLoc, { physicalLoc = it }, "Physical Original Storage Location", placeholder = "e.g., Bedroom Locker · Blue File")
            DatePickerField(
                label = "Expiry / Renewal Date (Optional)",
                dateYmd = expiry,
                onDateSelected = { expiry = it },
                placeholder = "Select date (DD-MM-YYYY)"
            )
            VaultFormField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
            VaultVerificationSelector(status) { status = it }
            if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = mc.danger, style = MaterialTheme.typography.labelMedium)
            PrimaryActionButton(
                text = "Save to Encrypted Vault",
                onClick = {
                    if (title.isBlank()) { errorMsg = "Enter document title"; return@PrimaryActionButton }
                    onSave(
                        VaultDocument(
                            id = existing?.id ?: 0L,
                            memberId = memberId.takeIf { it > 0L },
                            title = title,
                            category = category,
                            internalFileName = existing?.internalFileName ?: "",
                            originalFileName = pickedFileName,
                            mimeType = pickedMime,
                            fileSizeBytes = existing?.fileSizeBytes ?: 0L,
                            physicalLocation = physicalLoc,
                            expiryDate = expiry,
                            notes = notes,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                            lastVerifiedAt = System.currentTimeMillis(),
                            verificationStatus = status
                        ),
                        pickedUri,
                        pickedFileName,
                        pickedMime
                    )
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultContactEditorSheet(
    existing: VaultContact?,
    onDismiss: () -> Unit,
    onSave: (VaultContact) -> Unit
) {
    val mc = LocalMoneyColors.current
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var role by remember { mutableStateOf(existing?.roleCategory ?: "Trusted Family") }
    var org by remember { mutableStateOf(existing?.organization ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var email by remember { mutableStateOf(existing?.email ?: "") }
    var website by remember { mutableStateOf(existing?.website ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = mc.cardBackground) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(if (existing == null) "Add Emergency Contact" else "Edit Contact", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            VaultChipSelector("Contact Role", VaultConstants.CONTACT_ROLES, role) { role = it }
            VaultFormField(name, { name = it; errorMsg = null }, "Contact Name *")
            VaultFormField(org, { org = it }, "Institution / Firm (Optional)")
            VaultFormField(phone, { phone = it }, "Phone Number", keyboardType = KeyboardType.Phone)
            VaultFormField(email, { email = it }, "Email Address", keyboardType = KeyboardType.Email)
            VaultFormField(website, { website = it }, "Website / Claim Portal (Optional)")
            VaultFormField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
            if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = mc.danger, style = MaterialTheme.typography.labelMedium)
            PrimaryActionButton(
                text = "Save Contact",
                onClick = {
                    if (name.isBlank()) { errorMsg = "Enter contact name"; return@PrimaryActionButton }
                    onSave(
                        VaultContact(
                            id = existing?.id ?: 0L,
                            name = name,
                            roleCategory = role,
                            organization = org,
                            phone = phone,
                            email = email,
                            website = website,
                            notes = notes,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                            lastVerifiedAt = System.currentTimeMillis()
                        )
                    )
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultInstructionEditorSheet(
    existing: VaultInstruction?,
    defaultChecklist: Boolean,
    onDismiss: () -> Unit,
    onSave: (VaultInstruction) -> Unit
) {
    val mc = LocalMoneyColors.current
    var category by remember { mutableStateOf(existing?.category ?: if (defaultChecklist) "Emergency Checklist" else "Physical Documents") }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var content by remember { mutableStateOf(existing?.content ?: "") }
    var isChecklist by remember { mutableStateOf(existing?.isChecklistItem ?: defaultChecklist) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = mc.cardBackground) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (existing == null) (if (isChecklist) "Add Checklist Item" else "Add Emergency Instruction") else "Edit Instruction",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            VaultChipSelector("Topic", VaultConstants.INSTRUCTION_CATEGORIES, category) { category = it }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = isChecklist, onCheckedChange = { isChecklist = it })
                Text("Actionable Checklist Item", style = MaterialTheme.typography.bodyMedium)
            }
            VaultFormField(title, { title = it; errorMsg = null }, "Title *", placeholder = "e.g., Where the Will & Property Papers Are Kept")
            VaultFormField(content, { content = it }, "Detailed Guidance", singleLine = false, minLines = 4)
            if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = mc.danger, style = MaterialTheme.typography.labelMedium)
            PrimaryActionButton(
                text = "Save Instruction",
                onClick = {
                    if (title.isBlank()) { errorMsg = "Enter title"; return@PrimaryActionButton }
                    onSave(
                        VaultInstruction(
                            id = existing?.id ?: 0L,
                            category = category,
                            title = title,
                            content = content,
                            isChecklistItem = isChecklist,
                            isCompleted = existing?.isCompleted ?: false,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                            lastVerifiedAt = System.currentTimeMillis()
                        )
                    )
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultTrustedContactEditorSheet(
    existing: VaultTrustedContact?,
    onDismiss: () -> Unit,
    onSave: (VaultTrustedContact) -> Unit
) {
    val mc = LocalMoneyColors.current
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var relationship by remember { mutableStateOf(existing?.relationship ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var email by remember { mutableStateOf(existing?.email ?: "") }
    var verificationReq by remember {
        mutableStateOf(existing?.verificationRequirement ?: "In-person vault owner unlock & identity check")
    }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var scopes by remember {
        mutableStateOf(existing?.permittedScopes ?: setOf("OVERVIEW", "INSURANCE", "CONTACTS", "INSTRUCTIONS"))
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = mc.cardBackground) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(if (existing == null) "Add Trusted Contact" else "Edit Trusted Contact", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            VaultFormField(name, { name = it; errorMsg = null }, "Full Name *")
            VaultFormField(relationship, { relationship = it }, "Relationship", placeholder = "e.g., Spouse, Sibling, Executor")
            VaultFormField(phone, { phone = it }, "Phone Number", keyboardType = KeyboardType.Phone)
            VaultFormField(email, { email = it }, "Email Address", keyboardType = KeyboardType.Email)
            VaultFormField(verificationReq, { verificationReq = it }, "Required Verification Procedure")

            Text("Permitted Information Scopes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            VaultConstants.TRUSTED_SCOPES.forEach { (key, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = key in scopes,
                        onCheckedChange = { checked ->
                            scopes = if (checked) scopes + key else scopes - key
                        }
                    )
                    Text(label, style = MaterialTheme.typography.bodySmall)
                }
            }
            VaultFormField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
            if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = mc.danger, style = MaterialTheme.typography.labelMedium)
            PrimaryActionButton(
                text = "Save Trusted Contact",
                onClick = {
                    if (name.isBlank()) { errorMsg = "Enter trusted contact name"; return@PrimaryActionButton }
                    onSave(
                        VaultTrustedContact(
                            id = existing?.id ?: 0L,
                            name = name,
                            relationship = relationship,
                            phone = phone,
                            email = email,
                            permittedScopes = scopes.ifEmpty { setOf("OVERVIEW") },
                            verificationRequirement = verificationReq,
                            isRevoked = false,
                            grantedAt = existing?.grantedAt ?: System.currentTimeMillis(),
                            revokedAt = null,
                            notes = notes
                        )
                    )
                    onDismiss()
                }
            )
        }
    }
}
