package com.vitranslate.ui.history

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vitranslate.AppContainer
import com.vitranslate.core.Language
import com.vitranslate.data.ConversationEntity
import com.vitranslate.data.TranscriptExport
import com.vitranslate.data.UtteranceEntity
import com.vitranslate.ui.containerViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TranscriptViewModel(private val c: AppContainer, private val id: Long) : ViewModel() {
    val conversation = MutableStateFlow<ConversationEntity?>(null)
    val utterances = c.transcripts.utterances(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch { conversation.value = c.transcripts.conversation(id) }
    }

    fun play(text: String, language: Language) {
        viewModelScope.launch { c.speaker.speak(text, language) }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscriptScreen(id: Long, onBack: () -> Unit) {
    val vm = containerViewModel(key = "transcript-$id") { TranscriptViewModel(it, id) }
    val lines by vm.utterances.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Transcript") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = {
                        val text = vm.exportText() ?: return@IconButton
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        context.startActivity(Intent.createChooser(send, "Export transcript"))
                    }) { Icon(Icons.Default.Share, "Export as text") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(lines, key = { it.id }) { u -> UtteranceCard(u, vm::play) }
        }
    }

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

@Composable
private fun UtteranceCard(u: UtteranceEntity, play: (String, Language) -> Unit) {
    val src = Language.fromCode(u.sourceLanguage)
    val dst = Language.fromCode(u.targetLanguage)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(if (u.side == "NEAR") "Me" else "Them", style = MaterialTheme.typography.labelMedium)
            LineRow(u.sourceText, src, play, MaterialTheme.typography.bodyLarge)
            LineRow(u.translatedText, dst, play, MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LineRow(
    text: String,
    language: Language,
    play: (String, Language) -> Unit,
    style: androidx.compose.ui.text.TextStyle,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = style, modifier = Modifier.weight(1f))
        IconButton(onClick = { play(text, language) }) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, "Play in ${language.englishName}")
        }
    }
}
