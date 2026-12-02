package com.geno1024.aigp.inspire.update

import android.app.Activity
import android.app.Application
import android.content.pm.PackageInstaller
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.geno1024.aigp.inspire.R
import com.geno1024.aigp.inspire.core.update.Updater
import com.geno1024.aigp.inspire.core.update.UpdateChannel
import com.geno1024.aigp.inspire.core.update.UpdateRelease
import com.geno1024.aigp.inspire.core.update.UpdateSource
import com.geno1024.aigp.inspire.data.SettingsRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UpdateUiState(
    val channel: UpdateChannel = UpdateChannel.Canary,
    val source: UpdateSource = Updater.SOURCES.first(),
    val available: UpdateRelease? = null,
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
    val downloaded: File? = null,
    val upToDate: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

/**
 * Checks for a newer build and fetches it.
 *
 * The installed version is read from the package manager rather than kept in a
 * copy of our own, so it cannot drift from what is actually running. A check is
 * single-flight: a second tap while one is running is a no-op.
 */
class UpdateViewModel(application: Application) : AndroidViewModel(application) {

    private val app = getApplication<Application>()
    private val settings = SettingsRepository(app)

    private val state = MutableStateFlow(UpdateUiState())
    val uiState: StateFlow<UpdateUiState> = state.asStateFlow()

    private var lastCheckedAt = 0L

    private companion object {
        /** Long enough to catch a new build, short enough not to nag. */
        const val REVISIT_AFTER_MILLIS = 30 * 60 * 1000L
    }

    init {
        viewModelScope.launch {
            InstallStatus.events.collect { status ->
                state.update { it.copy(message = installMessage(status)) }
            }
        }
        // Read the saved choices once before the first check, so a device set to
        // the stable channel never briefly checks the canary feed.
        viewModelScope.launch {
            val savedChannel = settings.updateChannel.first()
            val savedSource = settings.updateSource.first()
            state.update {
                it.copy(
                    channel = UpdateChannel.from(savedChannel),
                    source = Updater.source(savedSource),
                )
            }
            check()
        }
    }

    /** Re-checks when the last one was long enough ago to have missed something. */
    fun recheckIfStale(nowMillis: Long = System.currentTimeMillis()) {
        // The initial check already runs once the saved channel has been read.
        if (lastCheckedAt == 0L) return
        if (nowMillis - lastCheckedAt >= REVISIT_AFTER_MILLIS) check()
    }

    fun check() {
        if (state.value.checking || state.value.downloading) return
        lastCheckedAt = System.currentTimeMillis()
        state.update { it.copy(checking = true, error = null, message = null) }
        viewModelScope.launch {
            try {
                val releases = Updater.fetchReleases()
                val channel = state.value.channel
                val installed = installedVersion()
                val current = Updater.parseVersion(installed)
                if (current == null) {
                    state.update {
                        it.copy(
                            checking = false,
                            available = null,
                            upToDate = false,
                            downloaded = null,
                            error = app.getString(
                                R.string.update_version_unknown,
                                installed.ifBlank { app.getString(R.string.update_unknown_version) },
                            ),
                        )
                    }
                    return@launch
                }
                val onChannel = Updater.onChannel(releases, channel)
                if (onChannel.isEmpty()) {
                    state.update {
                        it.copy(
                            checking = false,
                            available = null,
                            upToDate = false,
                            downloaded = null,
                            message = app.getString(R.string.update_no_releases),
                        )
                    }
                    return@launch
                }
                if (onChannel.all { it.version == null }) {
                    state.update {
                        it.copy(
                            checking = false,
                            available = null,
                            upToDate = false,
                            downloaded = null,
                            error = app.getString(R.string.update_remote_version_unknown),
                        )
                    }
                    return@launch
                }

                val found = Updater.newer(current, releases, channel)
                val dismissed = settings.dismissedVersion.first()
                val previous = state.value.available
                // A second check for the same build must not throw away a finished
                // download; a different build invalidates it.
                val keepDownload = found != null && previous?.tag == found.tag
                state.update {
                    it.copy(
                        checking = false,
                        available = found,
                        upToDate = found == null,
                        downloaded = if (keepDownload) it.downloaded else null,
                        downloadedBytes = if (keepDownload) it.downloadedBytes else 0,
                        totalBytes = if (keepDownload) it.totalBytes else (found?.apkSize ?: 0L),
                        message = when {
                            found == null -> app.getString(R.string.update_up_to_date)
                            found.version?.toString() == dismissed ->
                                app.getString(R.string.update_available, found.name)
                            else -> app.getString(R.string.update_found, found.name)
                        },
                    )
                }
            } catch (e: Throwable) {
                state.update {
                    it.copy(
                        checking = false,
                        upToDate = false,
                        error = app.getString(
                            R.string.update_check_failed,
                            e.message ?: app.getString(R.string.update_unknown_reason),
                        ),
                    )
                }
            }
        }
    }

    fun setChannel(channel: UpdateChannel) {
        if (state.value.channel == channel) return
        // A running download belongs to the old channel's release; switching
        // now would leave its result attached to a build the user left behind.
        if (state.value.downloading) return
        state.update {
            it.copy(
                channel = channel,
                available = null,
                downloaded = null,
                downloadedBytes = 0,
                totalBytes = 0,
                upToDate = false,
                error = null,
                message = null,
            )
        }
        viewModelScope.launch { settings.setUpdateChannel(channel.id) }
        check()
    }

    fun setSource(source: UpdateSource) {
        if (state.value.source.id == source.id) return
        state.update { it.copy(source = source) }
        viewModelScope.launch { settings.setUpdateSource(source.id) }
    }

    fun download() {
        if (state.value.downloading || state.value.checking) return
        val release = state.value.available ?: return
        val target = File(File(app.cacheDir, "update"), release.apkName)
        val source = state.value.source
        state.update {
            it.copy(
                downloading = true,
                error = null,
                message = null,
                downloaded = null,
                downloadedBytes = 0,
                totalBytes = release.apkSize,
            )
        }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Updater.download(
                        source.downloadUrl(Updater.OWNER, Updater.REPO, release),
                        target,
                    ) { done, total ->
                        // The header length is unknown until the first bytes land;
                        // the feed's size is the better number while that is true.
                        val size = if (total > 0) total else release.apkSize
                        state.update { it.copy(downloadedBytes = done, totalBytes = size) }
                    }
                }
                // The feed's asset size is the only end-to-end length check we have.
                if (release.apkSize > 0 && target.length() != release.apkSize) {
                    target.delete()
                    error("size mismatch: expected ${release.apkSize} bytes, got ${target.length()}")
                }
                state.update {
                    it.copy(
                        downloading = false,
                        downloaded = target,
                        message = app.getString(R.string.update_downloaded, target.name),
                    )
                }
            } catch (e: Throwable) {
                target.delete()
                state.update {
                    it.copy(
                        downloading = false,
                        downloaded = null,
                        error = app.getString(
                            R.string.update_download_failed,
                            e.message ?: app.getString(R.string.update_unknown_reason),
                        ),
                    )
                }
            }
        }
    }

    fun install(activity: Activity) {
        val apk = state.value.downloaded ?: return
        if (!ApkInstaller.canInstallPackages(activity)) {
            state.update {
                it.copy(message = app.getString(R.string.update_install_permission_needed))
            }
            runCatching { ApkInstaller.openInstallPermission(activity) }
            return
        }
        viewModelScope.launch {
            runCatching { ApkInstaller.install(activity, apk) }
                .onSuccess {
                    state.update {
                        it.copy(message = app.getString(R.string.update_install_started))
                    }
                }
                .onFailure { failure ->
                    state.update {
                        it.copy(
                            error = app.getString(
                                R.string.update_install_not_started,
                                failure.message
                                    ?: app.getString(R.string.update_unknown_reason),
                            ),
                        )
                    }
                }
        }
    }

    /**
     * Marks the offered build as seen, so a later check does not announce it
     * again. The card stays, because dismissing the notice is not refusing the
     * build; it can still be downloaded and installed from here.
     */
    fun dismiss() {
        val version = state.value.available?.version?.toString()
        state.update { it.copy(message = app.getString(R.string.update_dismissed)) }
        viewModelScope.launch {
            if (version != null) settings.setDismissedVersion(version)
        }
    }

    fun clearError() {
        state.update { it.copy(error = null) }
    }

    /** Called when the composed screen has no Activity to hand to the installer. */
    fun installFailedNoActivity() {
        state.update { it.copy(error = app.getString(R.string.update_install_no_activity)) }
    }

    private fun installedVersion(): String = runCatching {
        @Suppress("DEPRECATION")
        app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    private fun installMessage(status: Int): String = when (status) {
        PackageInstaller.STATUS_SUCCESS -> app.getString(R.string.update_install_success)
        PackageInstaller.STATUS_FAILURE_ABORTED -> app.getString(R.string.update_install_canceled)
        PackageInstaller.STATUS_FAILURE_CONFLICT -> app.getString(R.string.update_install_conflict)
        PackageInstaller.STATUS_FAILURE_INVALID -> app.getString(R.string.update_install_invalid)
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> app.getString(R.string.update_install_incompatible)
        PackageInstaller.STATUS_FAILURE_STORAGE -> app.getString(R.string.update_install_no_space)
        PackageInstaller.STATUS_FAILURE_TIMEOUT -> app.getString(R.string.update_install_timeout)
        PackageInstaller.STATUS_FAILURE_BLOCKED -> app.getString(R.string.update_install_blocked)
        else -> app.getString(R.string.update_install_failed, status)
    }
}
