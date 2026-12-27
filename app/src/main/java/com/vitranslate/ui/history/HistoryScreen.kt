package com.vitranslate.ui.history

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.vitranslate.data.ScanEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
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
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.vitranslate.ui.theme.glass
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
    val query = MutableStateFlow("")

    /** All conversations, or those matching the search in their text or languages. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val conversations = query.flatMapLatest { q ->
        val all = c.transcripts.conversations()
        if (q.isBlank()) all else combine(all, c.transcripts.search(q.trim())) { list, ids ->
            val hits = ids.toSet()
            list.filter { it.id in hits || matchesLanguage(it, q.trim()) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Pictures kept from the camera, matching the search in their text. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val scans = query.flatMapLatest { q -> if (q.isBlank()) c.scans.all() else c.scans.search(q.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val transcripts = c.transcripts

    suspend fun exportAll(): String = transcripts.exportAll()
}

@Composable
/** [onBack] null: shown as a tab of the home, without its own back arrow. */
fun HistoryScreen(onOpen: (Long) -> Unit, onOpenScan: (Long) -> Unit, onBack: (() -> Unit)?) {
    val vm = containerViewModel { HistoryViewModel(it) }
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val scans by vm.scans.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // As a tab it sits on the home's backdrop; opened on its own it brings one.
    val content = @Composable {
        HistoryContent(conversations, onOpen, onBack, scans = scans, onOpenScan = onOpenScan, query = query, onQuery = { vm.query.value = it }, onExportAll = {
            scope.launch {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.exportAll())
                context.startActivity(Intent.createChooser(send, "Export all conversations"))
            }
        })
    }
    if (onBack == null) content() else com.vitranslate.ui.theme.Backdrop { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryContent(
    conversations: List<ConversationSummary>?,
    onOpen: (Long) -> Unit,
    onBack: (() -> Unit)?,
    now: Long = System.currentTimeMillis(),
    onExportAll: () -> Unit = {},
    query: String = "",
    onQuery: (String) -> Unit = {},
    scans: List<ScanEntity> = emptyList(),
    onOpenScan: (Long) -> Unit = {},
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // As a tab the home already keeps clear of the status and navigation bars.
    val insets = if (onBack == null) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentWindowInsets = insets,
        topBar = {
            com.vitranslate.ui.components.TitleBar(
                title = { Text("History") },
                navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                windowInsets = if (onBack == null) WindowInsets(0) else TopAppBarDefaults.windowInsets,
                actions = {
                    if (!conversations.isNullOrEmpty()) {
                        IconButton(onClick = onExportAll) { Icon(Icons.Default.IosShare, "Export all conversations") }
                    }
                },
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    scrolledContainerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                ),
            )
        },
    ) { padding ->
        val list = conversations
        if (list != null && list.isEmpty() && scans.isEmpty() && query.isBlank()) {
            EmptyHistory(Modifier.fillMaxSize().padding(padding))
            return@Scaffold
        }
        val groups = list.orEmpty().groupBy { dayLabel(it.startedAt, now) }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "search") { SearchField(query, onQuery) }
            if (scans.isNotEmpty()) {
                item(key = "scans") { ScanRow(scans, onOpenScan) }
            }
            if (list != null && list.isEmpty() && (query.isNotBlank() || scans.isEmpty())) {
                item(key = "none") {
                    Text(
                        "No conversations mention “$query”.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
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

/** Pictures kept from the camera, newest first, as a row of thumbnails. */
@Composable
private fun ScanRow(scans: List<ScanEntity>, onOpen: (Long) -> Unit) {
    Column {
        Text(
            "From the camera",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 8.dp),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(scans, key = { it.id }) { scan ->
                Surface(
                    onClick = { onOpen(scan.id) },
                    shape = MaterialTheme.shapes.large,
                    color = androidx.compose.ui.graphics.Color.Transparent,
                    modifier = Modifier.width(150.dp).glass(MaterialTheme.shapes.large),
                ) {
                    Column {
                        val thumb by produceState<ImageBitmap?>(null, scan.imagePath) {
                            value = withContext(Dispatchers.IO) {
                                runCatching {
                                    BitmapFactory.decodeFile(scan.imagePath, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
                                }.getOrNull()
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(110.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                            thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                                ?: Icon(Icons.Default.PhotoCamera, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Center))
                        }
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(scan.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(scan.createdAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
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
            "Transcripts and pictures you keep from the camera are saved here, on this phone only.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 40.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text("Search history") },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Close, "Clear search") }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SummaryCard(c: ConversationSummary, onClick: () -> Unit) {
    val near = Language.fromCode(c.nearLanguage)
    val far = Language.fromCode(c.farLanguage)
    val speakers = LocalSpeakers.current
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.fillMaxWidth().glass(MaterialTheme.shapes.large),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LanguageTag(near, speakers.near.bubble, speakers.near.onBubble)
                Text("⇄", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LanguageTag(far, speakers.far.bubble, speakers.far.onBubble)
                Spacer(Modifier.weight(1f))
                Text(
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(c.startedAt)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                c.firstLine ?: "",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    summaryMeta(c),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (c.anyOnline) {
                    Icon(
                        Icons.Default.Cloud,
                        "Some lines translated online",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LanguageTag(language: Language, bg: Color, fg: Color) {
    Text(
        language.nativeName,
        style = MaterialTheme.typography.labelLarge,
        color = fg,
        modifier = Modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

internal fun summaryMeta(c: ConversationSummary): String {
    val minutes = c.lastAt?.let { ((it - c.startedAt) / 60_000).toInt() } ?: 0
    val length = if (minutes < 1) "under a minute" else "$minutes min"
    return "$length · ${c.utteranceCount} ${if (c.utteranceCount == 1) "line" else "lines"}"
}

internal fun matchesLanguage(c: ConversationSummary, query: String): Boolean =
    listOf(c.nearLanguage, c.farLanguage).map(Language::fromCode).any {
        it.englishName.contains(query, ignoreCase = true) || it.nativeName.contains(query, ignoreCase = true)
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
