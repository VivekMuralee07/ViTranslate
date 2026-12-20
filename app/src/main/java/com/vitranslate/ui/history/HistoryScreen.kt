package com.vitranslate.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vitranslate.AppContainer
import com.vitranslate.core.Language
import com.vitranslate.data.ConversationSummary
import com.vitranslate.ui.containerViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.text.DateFormat
import java.util.Date

class HistoryViewModel(c: AppContainer) : ViewModel() {
    val conversations = c.transcripts.conversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val vm = containerViewModel { HistoryViewModel(it) }
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Conversations") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        val list = conversations
        if (list != null && list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("No conversations yet")
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(list.orEmpty(), key = { it.id }) { c ->
                    SummaryRow(c, onClick = { onOpen(c.id) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(c: ConversationSummary, onClick: () -> Unit) {
    val near = Language.fromCode(c.nearLanguage)
    val far = Language.fromCode(c.farLanguage)
    ListItem(
        headlineContent = { Text(c.firstLine ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        overlineContent = {
            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(c.startedAt)))
        },
        supportingContent = { Text("${near.englishName} ↔ ${far.englishName} · ${c.utteranceCount} lines") },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
