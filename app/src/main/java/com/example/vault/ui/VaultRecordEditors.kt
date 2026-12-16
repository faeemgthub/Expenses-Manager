package com.example.vault.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AccountEntity
import com.example.domain.MoneyUtils
import com.example.ui.components.DatePickerField
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.LocalMoneyColors
import com.example.vault.data.*
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultMemberEditorSheet(
    existing: VaultMember?,
    onDismiss: () -> Unit,
    onSave: (VaultMember, Uri?) -> Unit
) {
    val mc = LocalMoneyColors.current
    var fullName by remember { mutableStateOf(existing?.fullName ?: "") }
    var relationship by remember { mutableStateOf(existing?.relationship ?: "Self") }
    var dob by remember { mutableStateOf(existing?.dateOfBirth ?: "") }
    var mobile by remember { mutableStateOf(existing?.mobile ?: "") }
    var email by remember { mutableStateOf(existing?.email ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var emergencyContact by remember { mutableStateOf(existing?.emergencyContact ?: "") }
    var idRefs by remember { mutableStateOf(existing?.idRefs ?: "") }
    var consentConfirmed by remember { mutableStateOf(existing?.consentConfirmed ?: (relationship == "Self")) }
    var consentNote by remember { mutableStateOf(existing?.consentNote ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var verificationStatus by remember { mutableStateOf(existing?.verificationStatus ?: VaultVerificationStatus.VERIFIED) }
    var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pickedPhotoUri = uri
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
            Text(
                text = if (existing == null) "Add Family Member" else "Edit Family Member",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            OutlinedButton(
                onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.AddAPhoto, contentDescription = "Attach profile photograph", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    when {
                        pickedPhotoUri != null -> "New photo selected (will be encrypted)"
                        !existing?.photoFileName.isNullOrBlank() -> "Replace encrypted profile photo"
                        else -> "Attach Profile Photograph (Optional)"
                    }
                )
            }

            VaultFormField(fullName, { fullName = it; errorMsg = null }, "Full Name *")
            VaultChipSelector("Relationship", VaultConstants.RELATIONSHIPS, relationship) {
                relationship = it
                if (it == "Self") consentConfirmed = true
            }
            DatePickerField(
                label = "Date of Birth",
                dateYmd = dob,
                onDateSelected = { dob = it },
                maxDateYmd = MoneyUtils.todayYmd(),
                placeholder = "Select DOB (DD-MM-YYYY)"
            )
            VaultFormField(mobile, { mobile = it }, "Mobile Number", keyboardType = KeyboardType.Phone)
            VaultFormField(email, { email = it }, "Email Address", keyboardType = KeyboardType.Email)
            VaultFormField(address, { address = it }, "Residential Address", singleLine = false, minLines = 2)
            VaultFormField(emergencyContact, { emergencyContact = it }, "Emergency Contact (Name & Phone)")
            VaultFormField(idRefs, { idRefs = it }, "Identity Document References", placeholder = "e.g., PAN ••••1234A, Passport ref")
            VaultFormField(notes, { notes = it }, "Important Notes", singleLine = false, minLines = 2)

            if (relationship != "Self") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = mc.warning.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, mc.warning.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = consentConfirmed, onCheckedChange = { consentConfirmed = it; errorMsg = null })
                            Text(
                                "I confirm I have appropriate consent / authorisation to record this family member's financial details.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        VaultFormField(consentNote, { consentNote = it }, "Authorisation Note (Optional)", placeholder = "e.g., Spouse joint family planning")
                    }
                }
            }

            VaultVerificationSelector(verificationStatus) { verificationStatus = it }

            if (!errorMsg.isNullOrBlank()) {
                Text(errorMsg!!, color = mc.danger, style = MaterialTheme.typography.labelMedium)
            }

            PrimaryActionButton(
                text = "Save Family Profile",
                onClick = {
                    when {
                        fullName.isBlank() -> errorMsg = "Enter full name"
                        relationship != "Self" && !consentConfirmed -> errorMsg = "Please confirm consent before adding another family member"
                        else -> {
                            onSave(
                                VaultMember(
                                    id = existing?.id ?: 0L,
                                    fullName = fullName,
                                    relationship = relationship,
                                    dateOfBirth = dob,
                                    mobile = mobile,
                                    email = email,
                                    address = address,
                                    emergencyContact = emergencyContact,
                                    idRefs = idRefs,
                                    photoFileName = existing?.photoFileName ?: "",
                                    consentConfirmed = consentConfirmed,
                                    consentNote = consentNote,
                                    notes = notes,
                                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                                    lastVerifiedAt = System.currentTimeMillis(),
                                    verificationStatus = verificationStatus
                                ),
                                pickedPhotoUri
                            )
                            onDismiss()
                        }
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultBankAccountEditorSheet(
    existing: VaultBankAccount?,
    members: List<VaultMember>,
    expenseAccounts: List<AccountEntity>,
    defaultMemberId: Long,
    savedNominees: List<SavedNomineeProfile> = emptyList(),
    currency: String = "₹",
    onDismiss: () -> Unit,
    onSave: (VaultBankAccount) -> Unit
) {
    val mc = LocalMoneyColors.current
    val autoFillNominee = remember(existing, savedNominees) {
        if (existing == null) VaultNomineeMemory.defaultAutoFill(savedNominees) else null
    }
    var memberId by remember { mutableStateOf(existing?.memberId ?: defaultMemberId) }
    var linkedExpAccId by remember { mutableStateOf(existing?.linkedExpenseAccountId) }
    var bankName by remember { mutableStateOf(existing?.bankName ?: "") }
    var branch by remember { mutableStateOf(existing?.branch ?: "") }
    var holder by remember { mutableStateOf(existing?.accountHolder ?: "") }
    var accountType by remember { mutableStateOf(existing?.accountType ?: "Savings Account") }
    var accountNumber by remember { mutableStateOf(existing?.accountNumber ?: "") }
    var ifsc by remember { mutableStateOf(existing?.ifsc ?: "") }
    var jointHolder by remember { mutableStateOf(existing?.jointHolder ?: "") }
    var nomineeName by remember { mutableStateOf(existing?.nomineeName ?: autoFillNominee?.fullName.orEmpty()) }
    var nomineeRel by remember { mutableStateOf(existing?.nomineeRelationship ?: autoFillNominee?.relationship.orEmpty()) }
    var nomineeContact by remember { mutableStateOf(existing?.nomineeContact ?: autoFillNominee?.contact.orEmpty()) }
    var nomineeVerified by remember { mutableStateOf(existing?.nomineeVerifiedDate ?: autoFillNominee?.verifiedDate.orEmpty()) }
    var nomineeAutoFilled by remember { mutableStateOf(autoFillNominee != null) }
    var webUrl by remember { mutableStateOf(existing?.internetBankingUrl ?: "") }
    var branchContact by remember { mutableStateOf(existing?.branchContact ?: "") }
    var balanceText by remember { mutableStateOf(existing?.approxBalance?.takeIf { it > 0 }?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var investmentAmountText by remember { mutableStateOf(existing?.investmentAmount?.takeIf { it > 0 }?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var maturityAmountText by remember { mutableStateOf(existing?.maturityAmount?.takeIf { it > 0 }?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var maturityDate by remember { mutableStateOf(existing?.maturityDate ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var status by remember { mutableStateOf(existing?.verificationStatus ?: VaultVerificationStatus.ESTIMATE) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val isDeposit = accountType.contains("Deposit", ignoreCase = true)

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
                text = if (existing == null) "Add Bank Account / Deposit" else "Edit Bank Record",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            VaultLegalNoticeCard(
                title = "Never Store Credentials",
                body = "Do not enter net-banking passwords, ATM PINs, UPI PINs, OTPs, or CVVs."
            )

            VaultMemberPickerRow(members, memberId, { memberId = it })
            VaultChipSelector("Account Type", VaultConstants.BANK_ACCOUNT_TYPES, accountType) { accountType = it }

            if (expenseAccounts.isNotEmpty() && !isDeposit) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Sync Balance with Expense Manager Account (Optional)", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = linkedExpAccId == null, onClick = { linkedExpAccId = null }, label = { Text("Manual") })
                        expenseAccounts.forEach { acc ->
                            FilterChip(
                                selected = linkedExpAccId == acc.id,
                                onClick = {
                                    linkedExpAccId = acc.id
                                    if (bankName.isBlank()) bankName = acc.name
                                    balanceText = acc.balance.toString()
                                },
                                label = { Text(acc.name) }
                            )
                        }
                    }
                }
            }

            VaultFormField(bankName, { bankName = it; errorMsg = null }, "Bank Name *", placeholder = "e.g., HDFC Bank, SBI")
            VaultFormField(branch, { branch = it }, "Branch Name / City")
            VaultFormField(holder, { holder = it }, "Account Holder Name")
            VaultFormField(accountNumber, { accountNumber = it }, "Account / FD / Locker Number (Encrypted at rest)")
            VaultFormField(ifsc, { ifsc = it.uppercase() }, "IFSC Code", placeholder = "e.g., HDFC0000123")
            VaultFormField(jointHolder, { jointHolder = it }, "Joint Account Holder (Optional)")

            if (isDeposit) {
                HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
                Text(
                    text = if (accountType.contains("Fixed", ignoreCase = true)) "Fixed Deposit Amounts & Maturity" else "Recurring Deposit Amounts & Maturity",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                VaultFormField(
                    value = investmentAmountText,
                    onValueChange = { raw ->
                        val clean = raw.filter { it.isDigit() || it == '.' }
                        if (clean.count { it == '.' } <= 1) {
                            investmentAmountText = clean
                            errorMsg = null
                        }
                    },
                    label = "Investment / Principal Amount ($currency)",
                    placeholder = "e.g., 500000",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.testTag("vault_fd_investment_amount")
                )
                VaultFormField(
                    value = maturityAmountText,
                    onValueChange = { raw ->
                        val clean = raw.filter { it.isDigit() || it == '.' }
                        if (clean.count { it == '.' } <= 1) {
                            maturityAmountText = clean
                            errorMsg = null
                        }
                    },
                    label = "Maturity Amount ($currency)",
                    placeholder = "e.g., 575000",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.testTag("vault_fd_maturity_amount")
                )
                val parsedInv = MoneyUtils.parseDecimalInput(investmentAmountText) ?: 0.0
                val parsedMat = MoneyUtils.parseDecimalInput(maturityAmountText) ?: 0.0
                if (parsedInv > 0.0 && parsedMat > parsedInv) {
                    val gain = MoneyUtils.subMoney(parsedMat, parsedInv)
                    val pct = (gain / parsedInv) * 100.0
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = mc.income.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, mc.income.copy(alpha = 0.30f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Expected Interest Gain",
                                style = MaterialTheme.typography.labelMedium,
                                color = mc.income,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "+${MoneyUtils.formatMoney(gain, currency)} (${String.format(Locale.US, "%.1f%%", pct)})",
                                style = MaterialTheme.typography.labelMedium,
                                color = mc.income,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                DatePickerField(
                    label = "FD / RD Maturity Date",
                    dateYmd = maturityDate,
                    onDateSelected = { maturityDate = it },
                    placeholder = "Select date (DD-MM-YYYY)"
                )
                VaultFormField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = "Current Value (Optional — defaults to Investment Amount)",
                    keyboardType = KeyboardType.Decimal
                )
            } else {
                VaultFormField(balanceText, { balanceText = it }, "Approximate Current Balance", keyboardType = KeyboardType.Decimal)
            }

            HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
            Text("Nominee Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            VaultSavedNomineePicker(
                profiles = savedNominees,
                selectedName = nomineeName,
                wasAutoFilled = nomineeAutoFilled,
                onSelectProfile = { profile ->
                    nomineeName = profile.fullName
                    nomineeRel = profile.relationship
                    nomineeContact = profile.contact
                    if (profile.verifiedDate.isNotBlank()) nomineeVerified = profile.verifiedDate
                    nomineeAutoFilled = false
                },
                onClear = {
                    nomineeName = ""
                    nomineeRel = ""
                    nomineeContact = ""
                    nomineeVerified = ""
                    nomineeAutoFilled = false
                }
            )
            VaultFormField(nomineeName, { nomineeName = it; nomineeAutoFilled = false }, "Nominee Name")
            VaultFormField(nomineeRel, { nomineeRel = it; nomineeAutoFilled = false }, "Nominee Relationship")
            VaultFormField(nomineeContact, { nomineeContact = it; nomineeAutoFilled = false }, "Nominee Contact", keyboardType = KeyboardType.Phone)
            DatePickerField(
                label = "Nomination Last Verified Date",
                dateYmd = nomineeVerified,
                onDateSelected = { nomineeVerified = it; nomineeAutoFilled = false },
                maxDateYmd = MoneyUtils.todayYmd(),
                placeholder = "Select date (DD-MM-YYYY)"
            )

            HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
            VaultFormField(webUrl, { webUrl = it }, "Internet Banking Website", placeholder = "https://...")
            VaultFormField(branchContact, { branchContact = it }, "Branch / RM Contact")
            VaultFormField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
            VaultVerificationSelector(status) { status = it }

            if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = mc.danger, style = MaterialTheme.typography.labelMedium)

            PrimaryActionButton(
                text = "Save Bank Record",
                onClick = {
                    if (bankName.isBlank()) {
                        errorMsg = "Enter bank name"
                        return@PrimaryActionButton
                    }
                    val invAmt = if (isDeposit) (MoneyUtils.parseDecimalInput(investmentAmountText) ?: 0.0).coerceAtLeast(0.0) else 0.0
                    val matAmt = if (isDeposit) (MoneyUtils.parseDecimalInput(maturityAmountText) ?: 0.0).coerceAtLeast(0.0) else 0.0
                    val enteredBalance = MoneyUtils.parseDecimalInput(balanceText)
                    val resolvedBalance = when {
                        enteredBalance != null && enteredBalance > 0.0 -> enteredBalance
                        isDeposit && invAmt > 0.0 -> invAmt
                        else -> enteredBalance ?: 0.0
                    }
                    onSave(
                        VaultBankAccount(
                            id = existing?.id ?: 0L,
                            memberId = memberId,
                            linkedExpenseAccountId = if (isDeposit) null else linkedExpAccId,
                            bankName = bankName,
                            branch = branch,
                            accountHolder = holder,
                            accountType = accountType,
                            accountNumber = accountNumber,
                            ifsc = ifsc,
                            jointHolder = jointHolder,
                            nomineeName = nomineeName,
                            nomineeRelationship = nomineeRel,
                            nomineeContact = nomineeContact,
                            nomineeVerifiedDate = nomineeVerified,
                            internetBankingUrl = webUrl,
                            branchContact = branchContact,
                            approxBalance = resolvedBalance,
                            investmentAmount = invAmt,
                            maturityAmount = matAmt,
                            maturityDate = maturityDate,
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
fun VaultInvestmentEditorSheet(
    existing: VaultInvestment?,
    members: List<VaultMember>,
    allCategories: List<String>,
    defaultMemberId: Long,
    savedNominees: List<SavedNomineeProfile> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (VaultInvestment, Boolean) -> Unit
) {
    val mc = LocalMoneyColors.current
    val autoFillNominee = remember(existing, savedNominees) {
        if (existing == null) VaultNomineeMemory.defaultAutoFill(savedNominees) else null
    }
    var memberId by remember { mutableStateOf(existing?.memberId ?: defaultMemberId) }
    var category by remember { mutableStateOf(existing?.category ?: "Mutual Funds") }
    var customCategory by remember { mutableStateOf("") }
    var useCustomCat by remember { mutableStateOf(false) }
    var institution by remember { mutableStateOf(existing?.institutionName ?: "") }
    var scheme by remember { mutableStateOf(existing?.schemeOrPortfolioName ?: "") }
    var accountOrFolio by remember { mutableStateOf(existing?.accountOrFolio ?: "") }
    var secondaryId by remember { mutableStateOf(existing?.secondaryId ?: "") }
    var holder by remember { mutableStateOf(existing?.holderName ?: "") }
    var jointHolder by remember { mutableStateOf(existing?.jointHolder ?: "") }
    var nomineeName by remember { mutableStateOf(existing?.nomineeName ?: autoFillNominee?.fullName.orEmpty()) }
    var nomineeRel by remember { mutableStateOf(existing?.nomineeRelationship ?: autoFillNominee?.relationship.orEmpty()) }
    var nomineeContact by remember { mutableStateOf(existing?.nomineeContact ?: autoFillNominee?.contact.orEmpty()) }
    var nomineeVerified by remember { mutableStateOf(existing?.nomineeVerifiedDate ?: autoFillNominee?.verifiedDate.orEmpty()) }
    var nomineeAutoFilled by remember { mutableStateOf(autoFillNominee != null) }
    var valueText by remember { mutableStateOf(existing?.approxValue?.takeIf { it > 0 }?.toString() ?: "") }
    var statementDate by remember { mutableStateOf(existing?.statementDate ?: "") }
    var maturityDate by remember { mutableStateOf(existing?.maturityDate ?: "") }
    var supportContact by remember { mutableStateOf(existing?.supportContact ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var status by remember { mutableStateOf(existing?.verificationStatus ?: VaultVerificationStatus.ESTIMATE) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val activeCat = if (useCustomCat && customCategory.isNotBlank()) customCategory.trim() else category
    val (instLabel, schemeLabel, idLabel, secLabel) = when (activeCat) {
        "Mutual Funds" -> listOf("AMC Name *", "Scheme Name", "Folio Number", "Registrar / Platform (CAMS/KFintech)")
        "Demat & Shares" -> listOf("Depository Participant / Broker *", "Portfolio Summary", "Demat Account Number (BO ID)", "Client ID")
        "EPF" -> listOf("Employer Name *", "EPFO Office / Trust", "UAN", "Member ID")
        "NPS" -> listOf("CRA (NSDL / KFintech / CAMS) *", "Tier I / II Scheme Details", "PRAN", "POP Details")
        "PPF" -> listOf("Bank / Post Office *", "Branch", "PPF Account Number", "IFSC / Ref")
        else -> listOf("Institution / Issuer *", "Scheme / Holding Details", "Account / Certificate Number", "Secondary Reference")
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
            Text(
                text = if (existing == null) "Add Investment / Retirement" else "Edit Investment",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            VaultMemberPickerRow(members, memberId, { memberId = it })
            VaultChipSelector("Category", allCategories + "+ Custom", if (useCustomCat) "+ Custom" else category) {
                if (it == "+ Custom") {
                    useCustomCat = true
                } else {
                    useCustomCat = false
                    category = it
                }
            }
            if (useCustomCat) {
                VaultFormField(customCategory, { customCategory = it }, "Custom Investment Category *", placeholder = "e.g., Sukanya Samriddhi, REITs")
            }

            VaultFormField(institution, { institution = it; errorMsg = null }, instLabel)
            VaultFormField(scheme, { scheme = it }, schemeLabel)
            VaultFormField(accountOrFolio, { accountOrFolio = it }, "$idLabel (Encrypted)")
            VaultFormField(secondaryId, { secondaryId = it }, secLabel)
            VaultFormField(holder, { holder = it }, "Holder Name")
            VaultFormField(jointHolder, { jointHolder = it }, "Joint Holder (Optional)")
            VaultFormField(valueText, { valueText = it }, "Approximate Value / Corpus", keyboardType = KeyboardType.Decimal)
            DatePickerField(
                label = "Latest Statement Date",
                dateYmd = statementDate,
                onDateSelected = { statementDate = it },
                maxDateYmd = MoneyUtils.todayYmd(),
                placeholder = "Select date (DD-MM-YYYY)"
            )
            DatePickerField(
                label = "Maturity Date (PPF / Bonds / SGB)",
                dateYmd = maturityDate,
                onDateSelected = { maturityDate = it },
                placeholder = "Select date (DD-MM-YYYY)"
            )

            HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
            Text("Nominee & Support", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            VaultSavedNomineePicker(
                profiles = savedNominees,
                selectedName = nomineeName,
                wasAutoFilled = nomineeAutoFilled,
                onSelectProfile = { profile ->
                    nomineeName = profile.fullName
                    nomineeRel = profile.relationship
                    nomineeContact = profile.contact
                    if (profile.verifiedDate.isNotBlank()) nomineeVerified = profile.verifiedDate
                    nomineeAutoFilled = false
                },
                onClear = {
                    nomineeName = ""
                    nomineeRel = ""
                    nomineeContact = ""
                    nomineeVerified = ""
                    nomineeAutoFilled = false
                }
            )
            VaultFormField(nomineeName, { nomineeName = it; nomineeAutoFilled = false }, "Nominee Name")
            VaultFormField(nomineeRel, { nomineeRel = it; nomineeAutoFilled = false }, "Nominee Relationship")
            VaultFormField(nomineeContact, { nomineeContact = it; nomineeAutoFilled = false }, "Nominee Contact")
            DatePickerField(
                label = "Nomination Verified Date",
                dateYmd = nomineeVerified,
                onDateSelected = { nomineeVerified = it; nomineeAutoFilled = false },
                maxDateYmd = MoneyUtils.todayYmd(),
                placeholder = "Select date (DD-MM-YYYY)"
            )
            VaultFormField(supportContact, { supportContact = it }, if (activeCat == "EPF") "Employer HR Contact" else "Support / Broker Contact")
            VaultFormField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
            VaultVerificationSelector(status) { status = it }

            if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = mc.danger, style = MaterialTheme.typography.labelMedium)

            PrimaryActionButton(
                text = "Save Investment",
                onClick = {
                    if (institution.isBlank()) {
                        errorMsg = "Enter institution / AMC / employer name"
                        return@PrimaryActionButton
                    }
                    if (useCustomCat && customCategory.isBlank()) {
                        errorMsg = "Enter custom category name"
                        return@PrimaryActionButton
                    }
                    onSave(
                        VaultInvestment(
                            id = existing?.id ?: 0L,
                            memberId = memberId,
                            category = activeCat,
                            institutionName = institution,
                            schemeOrPortfolioName = scheme,
                            accountOrFolio = accountOrFolio,
                            secondaryId = secondaryId,
                            holderName = holder,
                            jointHolder = jointHolder,
                            nomineeName = nomineeName,
                            nomineeRelationship = nomineeRel,
                            nomineeContact = nomineeContact,
                            nomineeVerifiedDate = nomineeVerified,
                            approxValue = MoneyUtils.parseDecimalInput(valueText) ?: 0.0,
                            statementDate = statementDate,
                            maturityDate = maturityDate,
                            supportContact = supportContact,
                            notes = notes,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                            lastVerifiedAt = System.currentTimeMillis(),
                            verificationStatus = status
                        ),
                        useCustomCat
                    )
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultInsuranceEditorSheet(
    existing: VaultInsurance?,
    members: List<VaultMember>,
    defaultMemberId: Long,
    savedNominees: List<SavedNomineeProfile> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (VaultInsurance) -> Unit
) {
    val mc = LocalMoneyColors.current
    val autoFillNominee = remember(existing, savedNominees) {
        if (existing == null || (existing.isFromExpenseManager && existing.nomineeName.isBlank())) {
            VaultNomineeMemory.defaultAutoFill(savedNominees)
        } else null
    }
    var memberId by remember { mutableStateOf(existing?.memberId ?: defaultMemberId) }
    var section by remember { mutableStateOf(existing?.section ?: "Term Life") }
    var insurer by remember { mutableStateOf(existing?.insurer ?: "") }
    var policyNumber by remember { mutableStateOf(existing?.policyNumber ?: "") }
    var policyholder by remember { mutableStateOf(existing?.policyholder ?: "") }
    var lifeAssured by remember { mutableStateOf(existing?.lifeAssuredOrMembers ?: "") }
    var planType by remember { mutableStateOf(existing?.planType ?: if (section == "Health") "Family Floater" else "Individual") }
    var sumAssuredText by remember { mutableStateOf(existing?.sumAssured?.takeIf { it > 0 }?.toString() ?: "") }
    var commencement by remember { mutableStateOf(existing?.commencementDate ?: "") }
    var premiumText by remember { mutableStateOf(existing?.premiumAmount?.takeIf { it > 0 }?.toString() ?: "") }
    var frequency by remember { mutableStateOf(existing?.premiumFrequency ?: "Yearly") }
    var nextDue by remember { mutableStateOf(existing?.nextPremiumDueDate ?: "") }
    var expiry by remember { mutableStateOf(existing?.policyExpiryDate ?: "") }
    var nomineeName by remember { mutableStateOf(existing?.nomineeName?.ifBlank { null } ?: autoFillNominee?.fullName.orEmpty()) }
    var nomineeRel by remember { mutableStateOf(existing?.nomineeRelationship?.ifBlank { null } ?: autoFillNominee?.relationship.orEmpty()) }
    var nomineeContact by remember { mutableStateOf(existing?.nomineeContact?.ifBlank { null } ?: autoFillNominee?.contact.orEmpty()) }
    var nomineeVerified by remember { mutableStateOf(existing?.nomineeVerifiedDate?.ifBlank { null } ?: autoFillNominee?.verifiedDate.orEmpty()) }
    var nomineeAutoFilled by remember { mutableStateOf(autoFillNominee != null) }
    var beneficiary by remember { mutableStateOf(existing?.beneficiaryDetails ?: "") }
    var tpa by remember { mutableStateOf(existing?.cashlessNetworkOrTpa ?: "") }
    var agentContact by remember { mutableStateOf(existing?.agentContact ?: "") }
    var claimHelpline by remember { mutableStateOf(existing?.claimHelpline ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var status by remember { mutableStateOf(existing?.verificationStatus ?: VaultVerificationStatus.VERIFIED) }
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
                text = if (existing == null || existing.isFromExpenseManager) "Save Vault Insurance Policy" else "Edit Insurance Policy",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            VaultMemberPickerRow(members, memberId, { memberId = it })
            VaultChipSelector("Insurance Category", VaultConstants.INSURANCE_SECTIONS, section) { section = it }
            VaultFormField(insurer, { insurer = it; errorMsg = null }, "Insurer Name *", placeholder = "e.g., HDFC Life, LIC, Star Health")
            VaultFormField(policyNumber, { policyNumber = it }, "Policy Number (Encrypted)")
            VaultFormField(policyholder, { policyholder = it }, "Policyholder Name")
            VaultFormField(
                lifeAssured,
                { lifeAssured = it },
                if (section == "Health") "Covered Family Members" else "Life / Asset Assured"
            )
            if (section == "Health") {
                VaultChipSelector("Coverage Plan", listOf("Individual", "Family Floater", "Super Top-Up"), planType) { planType = it }
            }
            VaultFormField(sumAssuredText, { sumAssuredText = it }, if (section == "Health") "Sum Insured" else "Sum Assured", keyboardType = KeyboardType.Decimal)
            VaultFormField(premiumText, { premiumText = it }, "Premium Amount", keyboardType = KeyboardType.Decimal)
            VaultChipSelector("Premium Frequency", listOf("Yearly", "Half-Yearly", "Quarterly", "Monthly", "Single Pay"), frequency) { frequency = it }
            DatePickerField(
                label = "Policy Commencement Date",
                dateYmd = commencement,
                onDateSelected = { commencement = it },
                placeholder = "Select date (DD-MM-YYYY)"
            )
            DatePickerField(
                label = "Next Premium / Renewal Date",
                dateYmd = nextDue,
                onDateSelected = { nextDue = it },
                placeholder = "Select date (DD-MM-YYYY)"
            )
            DatePickerField(
                label = "Policy Expiry / Maturity Date",
                dateYmd = expiry,
                onDateSelected = { expiry = it },
                placeholder = "Select date (DD-MM-YYYY)"
            )

            HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))
            Text("Nominee & Claim Assistance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            VaultSavedNomineePicker(
                profiles = savedNominees,
                selectedName = nomineeName,
                wasAutoFilled = nomineeAutoFilled,
                onSelectProfile = { profile ->
                    nomineeName = profile.fullName
                    nomineeRel = profile.relationship
                    nomineeContact = profile.contact
                    if (profile.verifiedDate.isNotBlank()) nomineeVerified = profile.verifiedDate
                    nomineeAutoFilled = false
                },
                onClear = {
                    nomineeName = ""
                    nomineeRel = ""
                    nomineeContact = ""
                    nomineeVerified = ""
                    nomineeAutoFilled = false
                }
            )
            VaultFormField(nomineeName, { nomineeName = it; nomineeAutoFilled = false }, "Nominee Name")
            VaultFormField(nomineeRel, { nomineeRel = it; nomineeAutoFilled = false }, "Nominee Relationship")
            VaultFormField(nomineeContact, { nomineeContact = it; nomineeAutoFilled = false }, "Nominee Contact")
            DatePickerField(
                label = "Nominee Verified Date",
                dateYmd = nomineeVerified,
                onDateSelected = { nomineeVerified = it; nomineeAutoFilled = false },
                maxDateYmd = MoneyUtils.todayYmd(),
                placeholder = "Select date (DD-MM-YYYY)"
            )
            VaultFormField(beneficiary, { beneficiary = it }, "Beneficiary / MWP Act Details (Optional)")
            if (section == "Health") {
                VaultFormField(tpa, { tpa = it }, "TPA & Cashless Network Information")
            }
            VaultFormField(agentContact, { agentContact = it }, "Agent / Broker Contact")
            VaultFormField(claimHelpline, { claimHelpline = it }, "Claim Helpline Number / Email")
            VaultFormField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
            VaultVerificationSelector(status) { status = it }

            if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = mc.danger, style = MaterialTheme.typography.labelMedium)

            PrimaryActionButton(
                text = "Save Insurance Policy",
                onClick = {
                    if (insurer.isBlank()) {
                        errorMsg = "Enter insurer name"
                        return@PrimaryActionButton
                    }
                    onSave(
                        VaultInsurance(
                            id = if (existing?.isFromExpenseManager == true) 0L else (existing?.id ?: 0L),
                            memberId = memberId,
                            linkedExpenseInsuranceId = existing?.linkedExpenseInsuranceId,
                            section = section,
                            insurer = insurer,
                            policyNumber = policyNumber,
                            policyholder = policyholder,
                            lifeAssuredOrMembers = lifeAssured,
                            planType = planType,
                            sumAssured = MoneyUtils.parseDecimalInput(sumAssuredText) ?: 0.0,
                            commencementDate = commencement,
                            premiumAmount = MoneyUtils.parseDecimalInput(premiumText) ?: 0.0,
                            premiumFrequency = frequency,
                            nextPremiumDueDate = nextDue,
                            policyExpiryDate = expiry,
                            nomineeName = nomineeName,
                            nomineeRelationship = nomineeRel,
                            nomineeContact = nomineeContact,
                            nomineeVerifiedDate = nomineeVerified,
                            beneficiaryDetails = beneficiary,
                            cashlessNetworkOrTpa = tpa,
                            agentContact = agentContact,
                            claimHelpline = claimHelpline,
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
