package com.example.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.archive.ComicLinkProposal
import com.example.data.archive.MatchStatus
import com.example.data.local.ComicBookEntity
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog

private enum class LinkPreviewFilter {
    ALL,
    MATCHED,
    ATTENTION
}

@Composable
fun LinkMatchingPreviewDialog(
    proposals: List<ComicLinkProposal>,
    availableBooks: List<ComicBookEntity>,
    showCreateGuideOption: Boolean = false,
    initialCreateGuide: Boolean = true,
    confirmButtonLabel: String? = null,
    headerNote: String? = null,
    onBack: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (matchesByIssueId: Map<String, String>, createGuide: Boolean) -> Unit
) {
    val booksByUri = remember(availableBooks) { availableBooks.associateBy { it.documentUri } }
    val assignedMatches = remember(proposals) {
        val map = mutableStateMapOf<String, String>()
        proposals.forEach { p ->
            p.matchedBookUri?.let { uri -> map[p.remoteIssue.externalIssueId] = uri }
        }
        map
    }
    val enabledByIssueId = remember(proposals) {
        val map = mutableStateMapOf<String, Boolean>()
        proposals.forEach { p ->
            map[p.remoteIssue.externalIssueId] = p.matchedBookUri != null
        }
        map
    }
    var createGuide by remember { mutableStateOf(initialCreateGuide) }
    var activeFilter by remember { mutableStateOf(LinkPreviewFilter.ALL) }

    val activeMatchesCount = proposals.count { p ->
        val id = p.remoteIssue.externalIssueId
        enabledByIssueId[id] == true && !assignedMatches[id].isNullOrBlank()
    }
    val ambiguousCount = proposals.count { p ->
        val id = p.remoteIssue.externalIssueId
        p.status == MatchStatus.AMBIGUOUS && (enabledByIssueId[id] != true || assignedMatches[id].isNullOrBlank())
    }
    val unmatchedCount = (proposals.size - activeMatchesCount - ambiguousCount).coerceAtLeast(0)
    val attentionCount = proposals.size - activeMatchesCount

    val filteredProposals = remember(proposals, activeFilter, enabledByIssueId.toMap(), assignedMatches.toMap()) {
        when (activeFilter) {
            LinkPreviewFilter.ALL -> proposals
            LinkPreviewFilter.MATCHED -> proposals.filter { p ->
                val id = p.remoteIssue.externalIssueId
                enabledByIssueId[id] == true && !assignedMatches[id].isNullOrBlank()
            }
            LinkPreviewFilter.ATTENTION -> proposals.filter { p ->
                val id = p.remoteIssue.externalIssueId
                !(enabledByIssueId[id] == true && !assignedMatches[id].isNullOrBlank())
            }
        }
    }

    val multiWarningEntries = remember(proposals) {
        proposals.mapNotNull { p ->
            when {
                !p.multiNumberFileName.isNullOrBlank() -> p.multiNumberFileName to p.remoteIssue.issueNumber
                !p.multiNumberWarning.isNullOrBlank() -> p.multiNumberWarning to null
                else -> null
            }
        }.distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.link_preview_header),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(
                        R.string.link_preview_counts,
                        activeMatchesCount,
                        ambiguousCount,
                        unmatchedCount
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("link_preview_summary_text")
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!headerNote.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = headerNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                if (multiWarningEntries.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("link_preview_multi_warning")
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.link_preview_multi_header),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                multiWarningEntries.forEach { (primary, issueNum) ->
                                    Text(
                                        text = if (issueNum != null) {
                                            stringResource(R.string.link_preview_multi_warning_fmt, primary, issueNum)
                                        } else {
                                            primary
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }
                }

                if (proposals.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = activeFilter == LinkPreviewFilter.ALL,
                            onClick = { activeFilter = LinkPreviewFilter.ALL },
                            label = { Text(stringResource(R.string.link_filter_all, proposals.size)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("link_preview_filter_all")
                        )
                        FilterChip(
                            selected = activeFilter == LinkPreviewFilter.MATCHED,
                            onClick = { activeFilter = LinkPreviewFilter.MATCHED },
                            label = { Text(stringResource(R.string.link_filter_matched, activeMatchesCount)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("link_preview_filter_matched")
                        )
                        FilterChip(
                            selected = activeFilter == LinkPreviewFilter.ATTENTION,
                            onClick = { activeFilter = LinkPreviewFilter.ATTENTION },
                            label = { Text(stringResource(R.string.link_filter_attention, attentionCount)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("link_preview_filter_attention")
                        )
                    }
                }

                if (showCreateGuideOption) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { createGuide = !createGuide }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = createGuide,
                            onCheckedChange = { createGuide = it },
                            modifier = Modifier.testTag("preview_create_guide_checkbox")
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.link_preview_create_guide_checkbox),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                if (filteredProposals.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.link_preview_empty_filter),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("link_preview_empty_filter")
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(
                            items = filteredProposals,
                            key = { idx, p -> "${p.remoteIssue.externalIssueId}:$idx" }
                        ) { _, proposal ->
                            val issueId = proposal.remoteIssue.externalIssueId
                            val currentAssignedUri = assignedMatches[issueId]
                            val currentAssignedBook = currentAssignedUri?.let { booksByUri[it] }
                            val isChecked = enabledByIssueId[issueId] == true && currentAssignedBook != null

                            val otherAssignedLabelByUri = remember(
                                proposal.remoteIssue.externalIssueId,
                                proposals,
                                enabledByIssueId.toMap(),
                                assignedMatches.toMap()
                            ) {
                                val map = HashMap<String, String>()
                                proposals.forEach { other ->
                                    val otherId = other.remoteIssue.externalIssueId
                                    if (otherId != issueId && enabledByIssueId[otherId] == true) {
                                        val otherUri = assignedMatches[otherId]
                                        if (!otherUri.isNullOrBlank() && otherUri !in map) {
                                            map[otherUri] = other.remoteIssue.issueNumber.ifBlank { other.remoteIssue.displayTitle }
                                        }
                                    }
                                }
                                map
                            }

                            PreviewProposalRow(
                                proposal = proposal,
                                isChecked = isChecked,
                                assignedBook = currentAssignedBook,
                                availableBooks = availableBooks,
                                otherAssignedIssueByUri = otherAssignedLabelByUri,
                                onToggleChecked = { checked ->
                                    if (checked) {
                                        val fallbackUri = currentAssignedUri
                                            ?: proposal.candidateBookUris.firstOrNull()
                                            ?: availableBooks.firstOrNull()?.documentUri
                                        if (fallbackUri != null) {
                                            assignedMatches[issueId] = fallbackUri
                                            enabledByIssueId[issueId] = true
                                        }
                                    } else {
                                        enabledByIssueId[issueId] = false
                                    }
                                },
                                onSelectBook = { selectedUri ->
                                    if (selectedUri != null) {
                                        assignedMatches[issueId] = selectedUri
                                        enabledByIssueId[issueId] = true
                                    } else {
                                        assignedMatches.remove(issueId)
                                        enabledByIssueId[issueId] = false
                                    }
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val confirmed = HashMap<String, String>()
                    for (p in proposals) {
                        val id = p.remoteIssue.externalIssueId
                        val uri = assignedMatches[id]
                        if (enabledByIssueId[id] == true && !uri.isNullOrBlank()) {
                            confirmed[id] = uri
                        }
                    }
                    onConfirm(confirmed, createGuide)
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("link_preview_confirm_button")
            ) {
                Text(confirmButtonLabel ?: stringResource(R.string.link_preview_confirm_action))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onBack != null) {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("link_preview_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_back))
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("link_preview_cancel_button")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
private fun PreviewProposalRow(
    proposal: ComicLinkProposal,
    isChecked: Boolean,
    assignedBook: ComicBookEntity?,
    availableBooks: List<ComicBookEntity>,
    otherAssignedIssueByUri: Map<String, String>,
    onToggleChecked: (Boolean) -> Unit,
    onSelectBook: (String?) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var dropdownOpen by remember { mutableStateOf(false) }

    val statusBadgeColor = when {
        isChecked && assignedBook != null -> colorScheme.primaryContainer
        proposal.status == MatchStatus.AMBIGUOUS -> colorScheme.tertiaryContainer
        else -> colorScheme.surfaceVariant
    }
    val statusTextColor = when {
        isChecked && assignedBook != null -> colorScheme.onPrimaryContainer
        proposal.status == MatchStatus.AMBIGUOUS -> colorScheme.onTertiaryContainer
        else -> colorScheme.onSurfaceVariant
    }
    val statusLabel = when {
        isChecked && assignedBook != null -> stringResource(R.string.link_status_matched)
        proposal.status == MatchStatus.AMBIGUOUS -> stringResource(R.string.link_status_ambiguous)
        else -> stringResource(R.string.link_status_unmatched)
    }

    val sortedCandidates = remember(availableBooks, proposal.candidateBookUris, otherAssignedIssueByUri) {
        val candidateSet = proposal.candidateBookUris.toSet()
        availableBooks.sortedWith(
            compareByDescending<ComicBookEntity> { it.documentUri in candidateSet }
                .thenBy { it.documentUri in otherAssignedIssueByUri }
        )
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Checkbox(
                    checked = isChecked,
                    onCheckedChange = onToggleChecked,
                    modifier = Modifier.testTag("proposal_checkbox_${proposal.remoteIssue.externalIssueId}")
                )
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (proposal.remoteIssue.issueNumber.isNotBlank()) {
                        Text(
                            text = "#${proposal.remoteIssue.issueNumber}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                    }
                    Text(
                        text = proposal.remoteIssue.displayTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = statusBadgeColor,
                    modifier = Modifier.padding(start = 4.dp)
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusTextColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    onClick = { dropdownOpen = true },
                    shape = RoundedCornerShape(6.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("proposal_dropdown_${proposal.remoteIssue.externalIssueId}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isChecked && assignedBook != null) {
                                assignedBook.fileName
                            } else if (proposal.status == MatchStatus.AMBIGUOUS && assignedBook == null) {
                                stringResource(R.string.link_choose_candidates, proposal.candidateBookUris.size)
                            } else {
                                stringResource(R.string.link_no_file_assigned)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isChecked && assignedBook != null) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Outlined.ArrowDropDown,
                            contentDescription = stringResource(R.string.cd_choose_file),
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                }

                DropdownMenu(
                    expanded = dropdownOpen,
                    onDismissRequest = { dropdownOpen = false },
                    modifier = Modifier.heightIn(max = 280.dp)
                ) {
                    ProvideAppLocale {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.link_none_option), style = MaterialTheme.typography.bodySmall) },
                            onClick = {
                                onSelectBook(null)
                                dropdownOpen = false
                            }
                        )
                        sortedCandidates.forEach { candidateBook ->
                            val isSelected = isChecked && candidateBook.documentUri == assignedBook?.documentUri
                            val otherIssue = otherAssignedIssueByUri[candidateBook.documentUri]
                            DropdownMenuItem(
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = candidateBook.fileName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (otherIssue != null) {
                                            Text(
                                                text = stringResource(R.string.link_file_already_assigned_other, otherIssue),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colorScheme.tertiary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                },
                                trailingIcon = if (isSelected) {
                                    { Icon(Icons.Outlined.Check, null, tint = colorScheme.primary) }
                                } else null,
                                onClick = {
                                    onSelectBook(candidateBook.documentUri)
                                    dropdownOpen = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

