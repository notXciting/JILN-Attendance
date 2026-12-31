package ph.jiln.attendance.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.HelpTopics
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.SearchCatalog
import ph.jiln.attendance.data.SearchCategory
import ph.jiln.attendance.data.SearchEngine
import ph.jiln.attendance.data.SearchResult
import ph.jiln.attendance.report.ReportKind

/**
 * Global search over members, gatherings, reports, settings and help. The
 * ranking lives in [SearchEngine] (pure, unit-tested); this screen only sends
 * the chosen result back to the navigator.
 */
@Composable
fun GlobalSearchScreen(
    viewModel: AppViewModel,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onResult: (SearchResult) -> Unit
) {
    val people by viewModel.members.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val searchSettings by viewModel.settings.collectAsState()
    val privacyMode = searchSettings?.privacyMode == true
    val reportEntries = remember {
        ReportKind.entries.map {
            SearchCatalog.ReportKindEntry(it.name, it.title, it.description)
        }
    }
    val results = remember(query, people, gatherings, privacyMode) {
        SearchEngine.search(
            query = query,
            members = people,
            gatherings = gatherings,
            reports = reportEntries,
            helpTopics = HelpTopics.all,
            limit = 40,
            maskPhones = privacyMode
        )
    }
    val personByUuid = remember(people) { people.associateBy { it.uuid } }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            JilnTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                placeholder = "Search members, Sundays, reports…",
                leadingIcon = Icons.Filled.Search,
                singleLine = true,
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                } else null
            )
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.Close, contentDescription = "Close search")
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
                query.isBlank() -> EmptyState(
                    title = "Search everything",
                    message = "Type a name, phone number, Sunday, report or setting. " +
                        "Initials work too — “ar” finds Ana Reyes.",
                    icon = Icons.Filled.Search
                )
                results.isEmpty() -> EmptyState(
                    title = "No matches",
                    message = "Nothing matches “${query.trim()}”. Try a shorter word or a phone number.",
                    icon = Icons.Filled.Search
                )
                else -> {
                    results.forEach { result ->
                        SearchResultRow(
                            result = result,
                            person = if (result.category == SearchCategory.MEMBER) {
                                personByUuid[result.actionKey.removePrefix("member:")]
                            } else null,
                            onClick = { onResult(result) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    result: SearchResult,
    person: Person?,
    onClick: () -> Unit
) {
    JilnCard(padding = 12.dp, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (person != null) {
                MemberAvatar(person, sizeDp = 42)
            } else {
                val categoryLabel = when (result.category) {
                    SearchCategory.MEMBER -> "M"
                    SearchCategory.GATHERING -> "G"
                    SearchCategory.REPORT -> "R"
                    SearchCategory.SETTING -> "S"
                    SearchCategory.HELP -> "H"
                }
                Box(
                    modifier = Modifier.size(42.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = categoryLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = result.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = result.category.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/**
 * Built-in help: every [HelpTopics] entry, expandable in place. When
 * [focusTopicId] is set, that topic is expanded and the list opens at it.
 */
@Composable
fun HelpScreen(
    focusTopicId: String? = null,
    onBack: () -> Unit
) {
    val topics = HelpTopics.all
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = "Help", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Short guides for every part of the app. Everything works offline.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            for (topic in topics) {
                HelpTopicCard(topic = topic, expanded = topic.id == focusTopicId)
            }
        }
    }
}

@Composable
private fun HelpTopicCard(
    topic: ph.jiln.attendance.data.HelpTopic,
    expanded: Boolean
) {
    var open by remember(topic.id) { mutableStateOf(expanded) }
    JilnCard(padding = 14.dp, onClick = { open = !open }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = topic.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = topic.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (open) "Hide" else "Read",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = topic.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
