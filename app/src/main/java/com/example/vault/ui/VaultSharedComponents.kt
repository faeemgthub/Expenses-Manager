package com.example.vault.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.FintechCard
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import com.example.vault.data.SavedNomineeProfile
import com.example.vault.data.VaultMember
import com.example.vault.data.VaultVerificationStatus
import com.example.vault.domain.VaultSummaryCalculator

@Composable
fun VaultVerificationBadge(
    status: String,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val (bg, fg, icon) = when (status) {
        VaultVerificationStatus.VERIFIED -> Triple(mc.income.copy(alpha = 0.16f), mc.income, Icons.Rounded.Verified)
        VaultVerificationStatus.NEEDS_REVIEW -> Triple(mc.danger.copy(alpha = 0.16f), mc.danger, Icons.Rounded.ErrorOutline)
        else -> Triple(mc.warning.copy(alpha = 0.16f), mc.warning, Icons.Rounded.EditNote)
    }
    Surface(
        shape = CircleShape,
        color = bg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
            Text(
                text = VaultVerificationStatus.label(status),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
fun VaultMemberFilterStrip(
    members: List<VaultMember>,
    selectedMemberId: Long?,
    onSelectMember: (Long?) -> Unit,
    onAddMember: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterChip(
            selected = selectedMemberId == null,
            onClick = { onSelectMember(null) },
            label = { Text("All Family (${members.size})", maxLines = 1) },
            leadingIcon = { Icon(Icons.Rounded.Groups, contentDescription = "All family members", modifier = Modifier.size(16.dp)) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                selectedLabelColor = MaterialTheme.colorScheme.primary,
                selectedLeadingIconColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier.testTag("vault_filter_all_family")
        )
        members.forEach { member ->
            val selected = selectedMemberId == member.id
            FilterChip(
                selected = selected,
                onClick = { onSelectMember(member.id) },
                label = { Text("${member.fullName.substringBefore(" ")} · ${member.relationship}", maxLines = 1) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    selectedLabelColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("vault_filter_member_${member.id}")
            )
        }
        AssistChip(
            onClick = onAddMember,
            label = { Text("+ Member") },
            leadingIcon = { Icon(Icons.Rounded.PersonAdd, contentDescription = "Add family member", modifier = Modifier.size(16.dp)) },
            border = BorderStroke(1.dp, mc.dividerLine),
            modifier = Modifier.testTag("vault_quick_add_member")
        )
    }
}

@Composable
fun VaultSectionNavStrip(
    selected: VaultSection,
    onSelect: (VaultSection) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        VaultSection.entries.forEach { section ->
            val isSelected = selected == section
            Surface(
                shape = CircleShape,
                color = if (isSelected) MaterialTheme.colorScheme.primary else mc.surfacePill,
                border = if (isSelected) null else BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.7f)),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onSelect(section) }
                    .testTag("vault_section_${section.name.lowercase()}")
            ) {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
fun VaultSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "Search institution, policy, nominee, member…",
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodySmall, color = mc.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = mc.mutedText, modifier = Modifier.size(19.dp)) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = mc.mutedText, modifier = Modifier.size(18.dp))
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = mc.dividerLine.copy(alpha = 0.8f),
            focusedContainerColor = mc.cardBackground,
            unfocusedContainerColor = mc.cardBackground
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("vault_search_input")
    )
}

@Composable
fun VaultLegalNoticeCard(
    title: String,
    body: String,
    icon: ImageVector = Icons.Rounded.Info,
    isWarning: Boolean = false,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val accent = if (isWarning) mc.warning else MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.32f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp).padding(top = 1.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = accent)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f), lineHeight = 17.sp)
            }
        }
    }
}

@Composable
fun VaultEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    FintechCard(contentPadding = 24.dp, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = OutfitDisplay, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = mc.mutedText,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = actionLabel, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(actionLabel, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun VaultExpandableRecordCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    primaryValue: String,
    verificationStatus: String,
    lastVerifiedAt: Long,
    missingNominee: Boolean = false,
    badgeLabel: String? = null,
    details: List<Pair<String, String>>,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    extraActions: (@Composable RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var expanded by remember { mutableStateOf(false) }

    FintechCard(
        contentPadding = 16.dp,
        modifier = modifier.clickable { expanded = !expanded }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (primaryValue.isNotBlank()) {
                    Text(
                        text = primaryValue,
                        style = MoneyTextStyles.rowAmount.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = mc.mutedText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VaultVerificationBadge(status = verificationStatus)
            if (missingNominee) {
                Surface(shape = CircleShape, color = mc.danger.copy(alpha = 0.14f)) {
                    Text(
                        text = "Missing Nominee",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = mc.danger,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            if (!badgeLabel.isNullOrBlank()) {
                Surface(shape = CircleShape, color = mc.surfacePill) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.6f))
                Spacer(modifier = Modifier.height(2.dp))
                details.filter { it.second.isNotBlank() }.forEach { (k, v) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = k,
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText,
                            modifier = Modifier.weight(0.42f)
                        )
                        Text(
                            text = v,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(0.58f)
                        )
                    }
                }
                Text(
                    text = "Last verified: ${VaultSummaryCalculator.formatDateTimestamp(lastVerifiedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    extraActions?.invoke(this)
                    if (onEdit != null) {
                        OutlinedButton(
                            onClick = onEdit,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (onDelete != null) {
                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(contentColor = mc.danger),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Delete", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VaultFormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    minLines: Int = 1,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = if (placeholder.isNotBlank()) { { Text(placeholder) } } else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        singleLine = singleLine,
        minLines = minLines,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun VaultChipSelector(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    val mc = LocalMoneyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = mc.mutedText)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { opt ->
                FilterChip(
                    selected = opt == selected,
                    onClick = { onSelect(opt) },
                    label = { Text(opt, maxLines = 1) }
                )
            }
        }
    }
}

@Composable
fun VaultMemberPickerRow(
    members: List<VaultMember>,
    selectedMemberId: Long,
    onSelect: (Long) -> Unit,
    allowFamilyWide: Boolean = false
) {
    val mc = LocalMoneyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Linked Family Member", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = mc.mutedText)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (allowFamilyWide) {
                FilterChip(
                    selected = selectedMemberId == 0L,
                    onClick = { onSelect(0L) },
                    label = { Text("Family-Wide") }
                )
            }
            if (members.isEmpty() && !allowFamilyWide) {
                FilterChip(
                    selected = true,
                    onClick = {},
                    label = { Text("Primary Family Profile (Add in Family tab)") }
                )
            } else {
                members.forEach { m ->
                    FilterChip(
                        selected = m.id == selectedMemberId,
                        onClick = { onSelect(m.id) },
                        label = { Text("${m.fullName} (${m.relationship})") }
                    )
                }
            }
        }
    }
}

@Composable
fun VaultVerificationSelector(
    selectedStatus: String,
    onSelectStatus: (String) -> Unit
) {
    val mc = LocalMoneyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Data Verification Status", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = mc.mutedText)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            VaultVerificationStatus.ALL.forEach { st ->
                FilterChip(
                    selected = st == selectedStatus,
                    onClick = { onSelectStatus(st) },
                    label = {
                        Text(
                            when (st) {
                                VaultVerificationStatus.VERIFIED -> "Verified"
                                VaultVerificationStatus.NEEDS_REVIEW -> "Review"
                                else -> "Estimate"
                            },
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Reusable quick-pick strip showing automatically remembered nominees from previously saved
 * Vault records (and family member profiles) so users don't have to re-type nominee details
 * for every bank account, FD, investment, insurance policy, or asset.
 */
@Composable
fun VaultSavedNomineePicker(
    profiles: List<SavedNomineeProfile>,
    selectedName: String,
    wasAutoFilled: Boolean,
    onSelectProfile: (SavedNomineeProfile) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (profiles.isEmpty()) return
    val mc = LocalMoneyColors.current
    val normalizedSelected = selectedName.trim().lowercase().replace(Regex("\\s+"), " ")

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("vault_saved_nominee_picker")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (wasAutoFilled) "Nominee Auto-Filled from Memory" else "Saved Nominees (Tap to Fill)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selectedName.isNotBlank()) {
                    TextButton(
                        onClick = onClear,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 36.dp)
                            .testTag("vault_nominee_memory_clear_btn")
                    ) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = mc.mutedText
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                profiles.forEachIndexed { idx, profile ->
                    val isSelected = normalizedSelected.isNotEmpty() && profile.normalizedKey == normalizedSelected
                    val chipText = buildString {
                        append(profile.fullName)
                        if (profile.relationship.isNotBlank()) {
                            append(" · ")
                            append(profile.relationship)
                        }
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectProfile(profile) },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Rounded.Check, contentDescription = "Selected ${profile.fullName}", modifier = Modifier.size(15.dp)) }
                        } else {
                            {
                                Icon(
                                    imageVector = if (profile.fromPastNominee) Icons.Rounded.History else Icons.Rounded.Person,
                                    contentDescription = "Select ${profile.fullName}",
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        },
                        label = { Text(chipText, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("vault_saved_nominee_chip_$idx")
                    )
                }
            }
        }
    }
}

