package com.vitranslate.ui.history

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vitranslate.AppContainer
import com.vitranslate.core.Language
import com.vitranslate.core.Side
import com.vitranslate.data.ConversationEntity
import com.vitranslate.data.TranscriptExport
import com.vitranslate.data.UtteranceEntity
import com.vitranslate.ui.containerViewModel
import com.vitranslate.ui.theme.LocalSpeakers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class TranscriptViewModel(private val c: AppContainer, private val id: Long) : ViewModel() {
    val conversation = MutableStateFlow<ConversationEntity?>(null)
    val utterances = c.transcripts.utterances(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch { conversation.value = c.transcripts.conversation(id) }
    }

    fun play(text: String, language: Language) {
        viewModelScope.launch { c.voices.speak(text, language) }
    }

    fun exportText(): String? = conversation.value?.let { TranscriptExport.toText(it, utterances.value) }

    fun delete(then: () -> Unit) {
        viewModelScope.launch {
            c.transcripts.delete(id)
            then()
        }
    }

    override fun onCleared() = c.speaker.stop()
}

@Composable
fun TranscriptScreen(id: Long, onBack: () -> Unit) {
    val vm = containerViewModel(key = "transcript-$id") { TranscriptViewModel(it, id) }
    val lines by vm.utterances.collectAsStateWithLifecycle()
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }

    TranscriptContent(
        conversation = conversation,
        lines = lines,
        onBack = onBack,
        onPlay = vm::play,
        onShare = {
            vm.exportText()?.let { text ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, "Export transcript"))
            }
        },
        onDelete = { confirmDelete = true },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this conversation?") },
            text = { Text("The transcript is removed from this phone.") },
            confirmButton = { TextButton(onClick = { vm.delete(onBack) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscriptContent(
    conversation: ConversationEntity?,
    lines: List<UtteranceEntity>,
    onBack: () -> Unit,
    onPlay: (String, Language) -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    com.vitranslate.ui.theme.Backdrop {
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Transcript", style = MaterialTheme.typography.titleLarge)
                        conversation?.let { c ->
                            Text(
                                "${Language.fromCode(c.nearLanguage).englishName} ⇄ ${Language.fromCode(c.farLanguage).englishName} · " +
                                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(c.startedAt)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = onShare) { Icon(Icons.Default.IosShare, "Export as text") }
                    IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Delete") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(lines, key = { it.id }) { u -> TranscriptBubble(u, onPlay) }
        }
    }
    }
}

@Composable
private fun TranscriptBubble(u: UtteranceEntity, play: (String, Language) -> Unit) {
    val side = if (u.side == "NEAR") Side.NEAR else Side.FAR
    val colors = LocalSpeakers.current.of(side)
    val src = Language.fromCode(u.sourceLanguage)
    val dst = Language.fromCode(u.targetLanguage)
    val mine = side == Side.NEAR
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 22.dp, topEnd = 22.dp,
                bottomStart = if (mine) 22.dp else 6.dp, bottomEnd = if (mine) 6.dp else 22.dp,
            ),
            color = colors.bubble,
            contentColor = colors.onBubble,
            modifier = Modifier.widthIn(max = 340.dp),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 8.dp)) {
                Text(
                    if (mine) "Me" else "Them",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent,
                )
                LineRow(u.sourceText, src, play, MaterialTheme.typography.bodyLarge)
                HorizontalDivider(color = colors.onBubble.copy(alpha = 0.12f), modifier = Modifier.padding(end = 12.dp))
                Spacer(Modifier.height(2.dp))
                LineRow(u.translatedText, dst, play, MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun LineRow(text: String, language: Language, play: (String, Language) -> Unit, style: TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = style, modifier = Modifier.weight(1f, fill = false))
        IconButton(onClick = { play(text, language) }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, "Play in ${language.englishName}", modifier = Modifier.size(18.dp))
        }
    }
}
