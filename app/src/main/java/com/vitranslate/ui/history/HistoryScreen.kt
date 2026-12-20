package com.vitranslate.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vitranslate.AppContainer
import com.vitranslate.core.Language
import com.vitranslate.data.ConversationSummary
import com.vitranslate.ui.containerViewModel
import com.vitranslate.ui.theme.LocalSpeakers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

class HistoryViewModel(c: AppContainer) : ViewModel() {
    val conversations = c.transcripts.conversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val transcripts = c.transcripts

    suspend fun exportAll(): String = transcripts.exportAll()
}

@Composable
fun HistoryScreen(onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val vm = containerViewModel { HistoryViewModel(it) }
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    HistoryContent(conversations, onOpen, onBack, onExportAll = {
        scope.launch {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.exportAll())
            context.startActivity(Intent.createChooser(send, "Export all conversations"))
        }
    })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryContent(
    conversations: List<ConversationSummary>?,
    onOpen: (Long) -> Unit,
    onBack: () -> Unit,
    now: Long = System.currentTimeMillis(),
    onExportAll: () -> Unit = {},
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTopAppBar(
                title = { Text("Conversations") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (!conversations.isNullOrEmpty()) {
                        IconButton(onClick = onExportAll) { Icon(Icons.Default.IosShare, "Export all conversations") }
                    }
                },
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        val list = conversations
        if (list != null && list.isEmpty()) {
            EmptyHistory(Modifier.fillMaxSize().padding(padding))
            return@Scaffold
        }
        val groups = list.orEmpty().groupBy { dayLabel(it.startedAt, now) }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            groups.forEach { (label, items) ->
                item(key = "h-$label") {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp),
                    )
                }
                items(items, key = { it.id }) { c -> SummaryCard(c, onClick = { onOpen(c.id) }) }
            }
        }
    }
}

@Composable
private fun EmptyHistory(modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Forum, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.size(16.dp))
        Text("No conversations yet", style = MaterialTheme.typography.titleLarge)
        Text(
            "Transcripts are saved here, on this phone only.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 40.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun SummaryCard(c: ConversationSummary, onClick: () -> Unit) {
    val near = Language.fromCode(c.nearLanguage)
    val far = Language.fromCode(c.farLanguage)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PairBadge(near, far)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    c.firstLine ?: "",
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(c.startedAt))} · " +
                        "${near.englishName} ⇄ ${far.englishName} · ${c.utteranceCount} lines",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Two overlapping discs with the language codes, in each speaker's colour. */
@Composable
private fun PairBadge(near: Language, far: Language) {
    val speakers = LocalSpeakers.current
    Box(Modifier.size(width = 68.dp, height = 40.dp)) {
        CodeDisc(far, speakers.far.bubble, speakers.far.onBubble, Modifier.align(Alignment.CenterEnd))
        CodeDisc(near, speakers.near.bubble, speakers.near.onBubble, Modifier.align(Alignment.CenterStart))
    }
}

@Composable
private fun CodeDisc(language: Language, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Box(
        modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(2.dp)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Text(language.code.substringBefore('-').uppercase(), style = MaterialTheme.typography.labelMedium, color = fg)
    }
}

private fun dayLabel(time: Long, now: Long): String {
    fun dayIndex(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.let {
        it.get(Calendar.YEAR) * 400 + it.get(Calendar.DAY_OF_YEAR)
    }
    return when (dayIndex(now) - dayIndex(time)) {
        0 -> "Today"
        1 -> "Yesterday"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))
    }
}
