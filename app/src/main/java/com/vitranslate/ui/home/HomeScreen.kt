package com.vitranslate.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawBehind
import com.vitranslate.ui.theme.Backdrop
import com.vitranslate.ui.theme.LocalGlass
import com.vitranslate.ui.theme.glass
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** The home's tabs. Conversation and Camera open full screen; Text and History live here. */
enum class HomeTab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    TEXT("Text", Icons.Outlined.TextFields, Icons.Default.TextFields),
    CONVERSATION("Conversation", Icons.Outlined.Forum, Icons.Default.Forum),
    CAMERA("Camera", Icons.Outlined.CameraAlt, Icons.Default.CameraAlt),
    HISTORY("History", Icons.Outlined.History, Icons.Default.History),
}

/**
 * The home: a menu and the app's name at the top, the chosen tab in the middle and a rounded
 * bar of tabs at the bottom. [text] and [history] are the two tabs drawn in place.
 */
@Composable
fun HomeContent(
    tab: HomeTab,
    onTab: (HomeTab) -> Unit,
    onPhrases: () -> Unit,
    onSettings: () -> Unit,
    text: @Composable (Modifier) -> Unit,
    history: @Composable (Modifier) -> Unit,
) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)) {
                Wordmark(Modifier.padding(start = 28.dp, top = 28.dp, bottom = 4.dp))
                Text(
                    "Talk, type and point your camera, on your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 28.dp, end = 28.dp, bottom = 16.dp),
                )
                HorizontalDivider(Modifier.padding(horizontal = 28.dp))
                Spacer(Modifier.height(8.dp))
                val item = @Composable { label: String, icon: ImageVector, go: () -> Unit ->
                    NavigationDrawerItem(
                        label = { Text(label) },
                        icon = { Icon(icon, null) },
                        selected = false,
                        onClick = { scope.launch { drawer.close() }; go() },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                item("Phrase cards", Icons.AutoMirrored.Filled.Chat, onPhrases)
                item("History", Icons.Default.History) { onTab(HomeTab.HISTORY) }
                item("Settings", Icons.Default.Settings, onSettings)
            }
        },
    ) {
        Backdrop {
            if (com.vitranslate.ui.components.isLandscape()) {
                // On its side the tabs move to a rail on the left, so the page keeps its height.
                Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().displayCutoutPadding()) {
                    TabRail(tab, onTab, onMenu = { scope.launch { drawer.open() } }, Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp))
                    Column(Modifier.weight(1f)) {
                        TopBar(onMenu = null, onSettings = onSettings)
                        AnimatedContent(
                            targetState = tab,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            modifier = Modifier.weight(1f),
                            label = "tab",
                        ) { t ->
                            when (t) {
                                HomeTab.HISTORY -> history(Modifier.fillMaxSize())
                                else -> text(Modifier.fillMaxSize())
                            }
                        }
                    }
                }
                return@Backdrop
            }
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                TopBar(onMenu = { scope.launch { drawer.open() } }, onSettings = onSettings)
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    modifier = Modifier.weight(1f),
                    label = "tab",
                ) { t ->
                    when (t) {
                        HomeTab.HISTORY -> history(Modifier.fillMaxSize())
                        else -> text(Modifier.fillMaxSize())
                    }
                }
                TabBar(tab, onTab, Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp))
            }
        }
    }
}

@Composable
private fun TopBar(onMenu: (() -> Unit)?, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (onMenu == null) 2.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onMenu != null) IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "Menu") } else Spacer(Modifier.size(48.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Wordmark() }
        IconButton(onClick = onSettings) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Settings, "Settings", tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

/** "Vi" in the brand blue, "Translate" quieter beside it. */
@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)) { append("Vi") }
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Normal)) { append("Translate") }
        },
        style = MaterialTheme.typography.headlineSmall,
        modifier = modifier,
    )
}

@Composable
private fun TabRail(tab: HomeTab, onTab: (HomeTab) -> Unit, onMenu: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxHeight()
            .width(84.dp)
            .glass(RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "Menu") }
        HomeTab.entries.forEach { t ->
            val selected = t == tab
            val glow by animateFloatAsState(if (selected) 1f else 0f, label = "railGlow")
            val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            val accent = LocalGlass.current.accent
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .drawBehind { if (glow > 0f) drawRect(accent, alpha = glow) }
                    .semantics {
                        this.selected = selected
                        role = Role.Tab
                    }
                    .clickable(onClickLabel = t.label) { onTab(t) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(if (selected) t.selectedIcon else t.icon, null, tint = fg)
                Text(t.label, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
            }
        }
    }
}

@Composable
private fun TabBar(tab: HomeTab, onTab: (HomeTab) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(32.dp))
            .clip(RoundedCornerShape(32.dp))
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        HomeTab.entries.forEach { t ->
            val selected = t == tab
            val glow by animateFloatAsState(if (selected) 1f else 0f, label = "tabGlow")
            val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            val accent = LocalGlass.current.accent
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(26.dp))
                    .drawBehind { if (glow > 0f) drawRect(accent, alpha = glow) }
                    .semantics {
                        this.selected = selected
                        role = Role.Tab
                    }
                    .clickable(onClickLabel = t.label) { onTab(t) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(if (selected) t.selectedIcon else t.icon, null, tint = fg)
                Spacer(Modifier.height(2.dp))
                Text(t.label, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
            }
        }
    }
}
