package com.vitranslate.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vitranslate.online.Alternative
import com.vitranslate.online.Explanation
import com.vitranslate.online.Meaning

/** What a dish, drink or sign is; for food also its usual ingredients, allergens and diet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExplanationView(info: Explanation, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(info.summary, style = MaterialTheme.typography.bodyMedium)
        if (!info.isFood) return@Column
        if (info.ingredients.isNotEmpty()) {
            Text(
                "Usually made with: " + info.ingredients.joinToString(", "),
                style = MaterialTheme.typography.bodySmall,
                color = LocalContentColor.current.copy(alpha = 0.8f),
            )
        }
        val diet = dietTags(info)
        if (info.allergens.isNotEmpty() || diet.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                info.allergens.forEach { Tag(it.replaceFirstChar(Char::titlecase), warning = true) }
                diet.forEach { (label, good) -> Tag(label, good = good) }
            }
        }
        if (info.allergens.isNotEmpty() || info.contains.isNotEmpty()) {
            Text(
                "As the dish is usually made. With an allergy, check with the staff.",
                style = MaterialTheme.typography.labelSmall,
                color = LocalContentColor.current.copy(alpha = 0.65f),
            )
        }
    }
}

/** Diet facts worth a glance: vegetarian or not, what meat or alcohol is in it, how hot. */
fun dietTags(info: Explanation): List<Pair<String, Boolean?>> = buildList {
    when {
        info.vegan == "yes" -> add("Vegan" to true)
        info.vegetarian == "yes" -> add("Vegetarian" to true)
        info.vegetarian == "no" -> add("Not vegetarian" to false)
    }
    info.contains.forEach { add("Contains " + it to false) }
    when (info.spice) {
        "mild" -> add("Mildly spicy" to null)
        "hot" -> add("Hot and spicy" to null)
    }
}

@Composable
private fun Tag(text: String, warning: Boolean = false, good: Boolean? = null) {
    val colors = MaterialTheme.colorScheme
    val (bg, fg) = when {
        warning -> colors.errorContainer to colors.onErrorContainer
        good == true -> colors.tertiaryContainer to colors.onTertiaryContainer
        else -> colors.surfaceContainerHighest to colors.onSurface
    }
    Row(
        Modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (warning) {
            Icon(Icons.Default.WarningAmber, "Allergen", Modifier.size(14.dp), tint = fg)
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg)
    }
}

fun toneLabel(tone: String): String = when (tone) {
    "formal" -> "Formal"
    "polite" -> "Polite"
    "casual" -> "Casual"
    "rude" -> "Could sound rude"
    else -> "Neutral"
}

/**
 * What a translation really says, for the person who wrote the original: the literal meaning,
 * how it comes across, tips, and other ways to say it (each can be played or copied).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeaningView(
    meaning: Meaning,
    onSpeak: (Alternative) -> Unit,
    onCopy: (Alternative) -> Unit,
    modifier: Modifier = Modifier,
) {
    val faint = LocalContentColor.current.copy(alpha = 0.7f)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text("Literally", style = MaterialTheme.typography.labelMedium, color = faint)
            Text("“${meaning.literal}”", style = MaterialTheme.typography.bodyLarge)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val rude = meaning.tone == "rude"
            Text(
                toneLabel(meaning.tone),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (rude) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (rude) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            if (meaning.toneNote.isNotBlank()) {
                Spacer(Modifier.width(10.dp))
                Text(meaning.toneNote, style = MaterialTheme.typography.bodySmall, color = faint, modifier = Modifier.weight(1f))
            }
        }
        meaning.notes.forEach { note ->
            Row {
                Text("•", style = MaterialTheme.typography.bodyMedium, color = faint)
                Spacer(Modifier.width(8.dp))
                Text(note, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (meaning.alternatives.isNotEmpty()) {
            Text("Other ways to say it", style = MaterialTheme.typography.labelMedium, color = faint, modifier = Modifier.padding(top = 2.dp))
            meaning.alternatives.forEach { alt ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(LocalContentColor.current.copy(alpha = 0.06f))
                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(alt.label.replaceFirstChar(Char::titlecase), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(2.dp))
                        Text(alt.text, style = MaterialTheme.typography.titleMedium)
                        if (alt.meaning.isNotBlank()) Text(alt.meaning, style = MaterialTheme.typography.bodySmall, color = faint)
                    }
                    IconButton(onClick = { onSpeak(alt) }) { Icon(Icons.AutoMirrored.Filled.VolumeUp, "Listen", tint = LocalContentColor.current.copy(alpha = 0.8f)) }
                    IconButton(onClick = { onCopy(alt) }) { Icon(Icons.Default.ContentCopy, "Copy", Modifier.size(20.dp), tint = LocalContentColor.current.copy(alpha = 0.8f)) }
                }
            }
        }
    }
}
