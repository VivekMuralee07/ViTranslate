package com.vitranslate.ui.text

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.vitranslate.ui.containerViewModel

/** The Text page, wired to the phone: speech input, the clipboard and sharing. */
@Composable
fun TextTranslatePage(
    modifier: Modifier = Modifier,
    onConversation: (() -> Unit)? = null,
    onCamera: (() -> Unit)? = null,
    onPhrases: (() -> Unit)? = null,
) {
    val vm = containerViewModel { TextTranslateViewModel(it) }
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
    var showing by remember { mutableStateOf(false) }

    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!heard.isNullOrBlank()) vm.onWholeInput(heard)
    }

    val actions = TextActions(
        onInput = vm::onInput,
        onClear = vm::clear,
        onSwap = vm::swap,
        onFrom = vm::setFrom,
        onTo = vm::setTo,
        onMic = {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, state.from.ttsLocale.toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak in ${state.from.englishName}")
            try {
                listen.launch(intent)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "This phone has no speech input. Try Conversation instead.", Toast.LENGTH_LONG).show()
            }
        },
        onPaste = {
            val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
            if (text.isNullOrBlank()) Toast.makeText(context, "Nothing to paste", Toast.LENGTH_SHORT).show() else vm.onWholeInput(text)
        },
        onSpeak = vm::speak,
        onCopy = {
            state.translated?.let {
                clipboard.setPrimaryClip(ClipData.newPlainText("Translation", it))
                vm.used()
            }
        },
        onShare = {
            state.translated?.let {
                vm.used()
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, it), null))
            }
        },
        onSave = vm::save,
        onShow = {
            vm.used()
            showing = true
        },
        onRetry = vm::retry,
        onRecent = vm::useRecent,
        onRemoveRecent = vm::removeRecent,
        onClearRecent = vm::clearRecent,
        onExplain = vm::explain,
        onCloseMeaning = vm::closeMeaning,
        onCopyText = { text ->
            clipboard.setPrimaryClip(ClipData.newPlainText("Translation", text))
            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
        },
        onConversation = onConversation,
        onCamera = onCamera,
        onPhrases = onPhrases,
    )
    TextTranslateContent(state, actions, modifier)
    val translated = state.translated
    if (showing && translated != null) {
        FullScreenTranslation(translated, state.to, onSpeak = { vm.speak(translated, state.to) }, onDismiss = { showing = false })
    }
}
