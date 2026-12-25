package com.vitranslate.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vitranslate.ui.camera.CameraTranslateScreen
import com.vitranslate.ui.camera.ScanScreen
import com.vitranslate.ui.conversation.ConversationScreen
import com.vitranslate.ui.history.HistoryScreen
import com.vitranslate.ui.history.TranscriptScreen
import com.vitranslate.ui.phrases.PhrasesScreen
import com.vitranslate.ui.settings.SettingsScreen
import com.vitranslate.ui.setup.SetupScreen

object Routes {
    const val SETUP = "setup"
    const val CONVERSATION = "conversation"
    const val HISTORY = "history"
    const val TRANSCRIPT = "transcript/{id}"
    const val SETTINGS = "settings"
    const val PHRASES = "phrases"
    const val CAMERA = "camera"
    const val SCAN = "scan/{id}"
    fun transcript(id: Long) = "transcript/$id"
    fun scan(id: Long) = "scan/$id"
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    // Every route into a conversation passes through setup, which forwards at once
    // when the packs for the chosen languages and models are on the phone.
    val toConversation = {
        nav.navigate(Routes.CONVERSATION) { popUpTo(Routes.SETUP) { inclusive = true } }
    }
    val toSetup = {
        nav.navigate(Routes.SETUP) { popUpTo(0) { inclusive = true } }
    }
    // A picture shared from another app opens the camera page, which translates it. It needs no
    // speech packs, so it doesn't wait for setup.
    val container = appContainer()
    val shared by container.sharedImage.collectAsState()
    LaunchedEffect(shared) {
        if (shared != null && nav.currentDestination?.route != Routes.CAMERA) nav.navigate(Routes.CAMERA) { launchSingleTop = true }
    }
    NavHost(navController = nav, startDestination = Routes.SETUP) {
        composable(Routes.SETUP) {
            val container = appContainer()
            SetupScreen(
                onReady = toConversation,
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onLanguage = { side, language ->
                    container.settings.update { it.copy(pair = it.pair.with(side, language)) }
                    toSetup()
                },
            )
        }
        composable(Routes.CONVERSATION) {
            val container = appContainer()
            ConversationScreen(
                onHistory = { nav.navigate(Routes.HISTORY) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onPhrases = { nav.navigate(Routes.PHRASES) },
                onCamera = { nav.navigate(Routes.CAMERA) },
                onNeedPacks = toSetup,
                // A new language may need its packs, so it also goes through setup, which
                // forwards at once when they are already on the phone.
                onLanguage = { side, language ->
                    container.settings.update { it.copy(pair = it.pair.with(side, language)) }
                    toSetup()
                },
            )
        }
        composable(Routes.HISTORY) {
            HistoryScreen(
                onOpen = { nav.navigate(Routes.transcript(it)) },
                onOpenScan = { nav.navigate(Routes.scan(it)) },
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SCAN, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            ScanScreen(id = it.arguments!!.getLong("id"), onBack = { nav.popBackStack() })
        }
        composable(Routes.TRANSCRIPT, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            TranscriptScreen(id = it.arguments!!.getLong("id"), onBack = { nav.popBackStack() })
        }
        composable(Routes.PHRASES) {
            PhrasesScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.CAMERA) {
            CameraTranslateScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onDone = toSetup)
        }
    }
}
