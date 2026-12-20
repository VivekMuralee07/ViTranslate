package com.vitranslate.update

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vitranslate.BuildConfig
import com.vitranslate.ViTranslateApp
import com.vitranslate.core.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val manifest: UpdateManifest) : UpdateState
    data class Downloading(val manifest: UpdateManifest, val fraction: Float) : UpdateState
    /** Downloaded, but Android needs "Install unknown apps" allowed for ViTranslate first. */
    data class NeedsPermission(val manifest: UpdateManifest) : UpdateState
    data class Installing(val versionName: String) : UpdateState
    data class AwaitingConfirmation(val versionName: String) : UpdateState
    data class Failed(val reason: String) : UpdateState
}

/**
 * Self-updates outside the Play Store: reads the latest release's update.json from
 * GitHub, downloads the APK, checks its SHA-256 and installs it with PackageInstaller.
 * Android also checks that the new APK is signed with the same key as the installed app.
 */
class UpdateManager(
    private val context: Context,
    private val settings: AppSettings,
    private val manifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL,
    private val installedVersionCode: Int = BuildConfig.VERSION_CODE,
    private val downloader: UpdateDownloader = UpdateDownloader(),
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private val mutex = Mutex()
    private val dir = File(context.filesDir, "updates")

    val enabled get() = manifestUrl.isNotBlank()

    /** Returns the newer release, if there is one. */
    suspend fun check(): UpdateManifest? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        _state.value = UpdateState.Checking
        try {
            val m = downloader.fetchManifest(manifestUrl)
            if (m.isNewerThan(installedVersionCode)) {
                _state.value = UpdateState.Available(m)
                m
            } else {
                _state.value = UpdateState.UpToDate
                dir.deleteRecursively()
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Update check failed", e)
            _state.value = UpdateState.Failed("Could not check for updates: ${e.message}")
            null
        }
    }

    suspend fun downloadAndInstall(manifest: UpdateManifest) = mutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                _state.value = UpdateState.Downloading(manifest, 0f)
                val apk = downloader.downloadApk(manifest, dir) { f ->
                    _state.value = UpdateState.Downloading(manifest, f)
                }
                installIfAllowed(manifest, apk)
            } catch (e: Exception) {
                Log.w(TAG, "Update download failed", e)
                _state.value = UpdateState.Failed(e.message ?: "Update download failed")
            }
        }
    }

    /** Call after the user allows "Install unknown apps"; installs the already-downloaded APK. */
    suspend fun resumeInstall() {
        val m = (_state.value as? UpdateState.NeedsPermission)?.manifest ?: return
        downloadAndInstall(m) // the verified file is reused, not downloaded again
    }

    private fun installIfAllowed(manifest: UpdateManifest, apk: File) {
        if (!UpdateInstaller.canInstall(context)) {
            _state.value = UpdateState.NeedsPermission(manifest)
            return
        }
        _state.value = UpdateState.Installing(manifest.versionName)
        UpdateInstaller.install(context, apk, manifest.versionName)
    }

    fun onAwaitingConfirmation(version: String) {
        _state.value = UpdateState.AwaitingConfirmation(version)
    }

    fun onInstalled() {
        _state.value = UpdateState.UpToDate
    }

    fun onFailed(reason: String) {
        _state.value = UpdateState.Failed(reason)
    }

    /** Background checks twice a day; with auto-update on, downloads happen on Wi-Fi. */
    fun schedule() {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val auto = settings.current.autoUpdate
        val request = PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (auto) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build()
            )
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    companion object {
        private const val TAG = "UpdateManager"
        private const val WORK = "app-update"
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as ViTranslateApp).container
        val manifest = c.updates.check() ?: return Result.success()
        if (c.settings.current.autoUpdate) c.updates.downloadAndInstall(manifest)
        return Result.success()
    }
}
