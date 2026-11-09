package com.f3tch.sources.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.getSystemService
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.database.dao.InAppAuditDao
import com.f3tch.core.database.entity.InAppAuditEntity
import com.f3tch.core.datastore.F3tchSettings
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.SourceId
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Indexes text from allowlisted third-party apps.
 *
 * ### The permission this uses, and the obligations that come with it
 *
 * An accessibility service can read the contents of every window on the
 * device. That is far more power than a search index needs, and the only
 * reason to use it is that Android offers no narrower API for "let me find
 * that message again". So the design is built around giving back as much of
 * that power as possible:
 *
 *  1. **Off by default.** Three independent switches must all be on — the
 *     feature toggle, the source toggle, and at least one allowlisted package
 *     (see [F3tchSettings.inAppIndexingActive]). A fresh install with the
 *     service enabled still indexes nothing.
 *  2. **Allowlist, not blocklist.** Events from a package the user has not
 *     named are discarded in the first few lines of
 *     [onAccessibilityEvent], before any node is touched.
 *  3. **Never reads input.** Editable and password subtrees are not entered
 *     (see [ScreenTextExtractor]), so text being typed is never read.
 *     Credentials, codes and account numbers are dropped by
 *     [ContentRedactor].
 *  4. **On-device only.** Documents go into local AppSearch. This module has
 *     no network dependency at all, which is a structural guarantee rather
 *     than a promise: there is no code path from here to a socket.
 *  5. **Expires automatically.** Every document carries a TTL from the user's
 *     battery profile.
 *  6. **Auditable.** Every pass writes a row to [InAppAuditDao] — package,
 *     time, nodes visited, documents kept, fields dropped — and the privacy
 *     screen shows it.
 *
 * ### Battery
 *
 * Accessibility events arrive at a punishing rate; a scrolling list emits
 * `TYPE_WINDOW_CONTENT_CHANGED` continuously. Three throttles apply, cheapest
 * first: the framework's own `notificationTimeout` (declared in the service
 * XML), a per-package cooldown here, and a screen-off/locked gate. Only after
 * all three does any traversal happen.
 */
@AndroidEntryPoint
class F3tchAccessibilityService : AccessibilityService() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var indexWriter: IndexWriter
    @Inject lateinit var contentSource: InAppContentSource
    @Inject lateinit var auditDao: InAppAuditDao
    @Inject lateinit var time: TimeSource

    private val job = SupervisorJob()
    private val scope = CoroutineScope(job)
    private val extractor = ScreenTextExtractor()

    @Volatile
    private var settings: F3tchSettings = F3tchSettings.Defaults

    /** Last capture per package, for the cooldown. */
    private val lastCaptureAt = HashMap<String, Long>()

    private var powerManager: PowerManager? = null
    private var keyguardManager: KeyguardManager? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        bound = this
        powerManager = getSystemService()
        keyguardManager = getSystemService()

        // Narrow the subscription at runtime as well as in XML: if the user
        // has allowlisted nothing, ask the framework for nothing.
        serviceInfo = serviceInfo?.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = FRAMEWORK_THROTTLE_MS
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }

        scope.launch {
            settingsRepository.settings.collect { current ->
                settings = current
                applyPackageFilter(current)
            }
        }
        F3tchLog.i(TAG, "accessibility service connected")
    }

    /**
     * Tells the framework which packages to send events for.
     *
     * This is the single most effective battery and privacy control available:
     * events for non-allowlisted apps are never dispatched to this process at
     * all, so there is no IPC, no wake-up and no opportunity to read them.
     */
    private fun applyPackageFilter(current: F3tchSettings) {
        val info = serviceInfo ?: return
        serviceInfo = info.apply {
            packageNames = if (current.inAppIndexingActive) {
                current.inAppAllowlist.toTypedArray()
            } else {
                // An empty array means "no packages", not "all packages" —
                // null is the value that means all, so this must not be null.
                emptyArray()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val current = settings
        if (!current.inAppIndexingActive) return

        val packageName = event?.packageName?.toString() ?: return
        if (packageName !in current.inAppAllowlist) return
        if (packageName == this.packageName) return

        // Nothing on a locked or dark screen is content the user is reading.
        if (powerManager?.isInteractive != true) return
        if (keyguardManager?.isKeyguardLocked == true) return

        val now = time.nowMillis()
        val last = lastCaptureAt[packageName] ?: 0L
        if (now - last < PACKAGE_COOLDOWN_MS) return
        lastCaptureAt[packageName] = now

        val windowTitle = event.text?.firstOrNull()?.toString()

        // rootInActiveWindow must be read on this thread, but the traversal and
        // the index write are pushed off it immediately after.
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        val extraction = try {
            extractor.extract(root)
        } finally {
            @Suppress("DEPRECATION")
            runCatching { root.recycle() }
        }

        if (extraction.lines.isEmpty()) {
            recordAudit(packageName, now, extraction.nodesVisited, 0, extraction.fieldsRedacted)
            return
        }

        val ttl = TimeUnit.HOURS.toMillis(current.batteryProfile.inAppRetentionHours)
        val appLabel = runCatching {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(packageName, 0),
            ).toString()
        }.getOrNull()

        scope.launch {
            val document = contentSource.buildDocument(
                packageName = packageName,
                appLabel = appLabel,
                windowTitle = windowTitle,
                lines = extraction.lines,
                ttlMillis = ttl,
            )
            val written = if (document == null) {
                0
            } else {
                runCatching { indexWriter.write(SourceId.IN_APP_CONTENT, listOf(document)) }
                    .onFailure { F3tchLog.w(TAG, "in-app index write failed", it) }
                    .getOrDefault(0)
            }
            recordAudit(packageName, now, extraction.nodesVisited, written, extraction.fieldsRedacted)
        }
    }

    private fun recordAudit(
        packageName: String,
        atMillis: Long,
        nodesVisited: Int,
        documentsIndexed: Int,
        fieldsRedacted: Int,
    ) {
        scope.launch {
            runCatching {
                auditDao.insert(
                    InAppAuditEntity(
                        packageName = packageName,
                        atMillis = atMillis,
                        nodesVisited = nodesVisited,
                        documentsIndexed = documentsIndexed,
                        fieldsRedacted = fieldsRedacted,
                    ),
                )
            }.onFailure { F3tchLog.w(TAG, "audit write failed", it) }
        }
    }

    override fun onInterrupt() {
        // Nothing to interrupt: this service produces no feedback.
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        bound = null
        F3tchLog.i(TAG, "accessibility service unbound")
        scope.cancel()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (job.isActive) scope.cancel()
        super.onDestroy()
    }

    companion object {
        /**
         * Handle to the bound service, for the quick-action tile.
         *
         * `performGlobalAction` is a method on the running service and simply
         * does not exist otherwise, and the UI layer holds no reference to
         * it. Cleared on unbind so a tile cannot call into a service Android
         * has already torn down.
         */
        @Volatile
        private var bound: F3tchAccessibilityService? = null

        val isBound: Boolean get() = bound != null

        fun takeScreenshot(): Boolean = global(GLOBAL_ACTION_TAKE_SCREENSHOT)

        fun showRecents(): Boolean = global(GLOBAL_ACTION_RECENTS)

        fun showNotifications(): Boolean = global(GLOBAL_ACTION_NOTIFICATIONS)

        fun back(): Boolean = global(GLOBAL_ACTION_BACK)

        fun home(): Boolean = global(GLOBAL_ACTION_HOME)

        fun showQuickSettings(): Boolean = global(GLOBAL_ACTION_QUICK_SETTINGS)

        fun showPowerDialog(): Boolean = global(GLOBAL_ACTION_POWER_DIALOG)

        fun playPause(): Boolean = global(GLOBAL_ACTION_MEDIA_PLAY_PAUSE)

        fun splitScreen(): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                @Suppress("DEPRECATION")
                global(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            } else {
                false
            }

        fun lockScreen(): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                global(GLOBAL_ACTION_LOCK_SCREEN)
            } else {
                false
            }

        /**
         * Global actions only exist while Android has the service bound, and
         * an unsupported one returns false rather than throwing — but an OEM
         * build that has removed it can throw, so the call is guarded.
         */
        private fun global(action: Int): Boolean {
            val service = bound ?: return false
            return runCatching { service.performGlobalAction(action) }
                .onFailure { F3tchLog.w(TAG, "global action $action failed", it) }
                .getOrDefault(false)
        }

        const val TAG = "F3tchA11y"

        /**
         * Framework-level coalescing. The single most important battery knob
         * here: it drops duplicate content-changed events before they are ever
         * dispatched to this process.
         */
        const val FRAMEWORK_THROTTLE_MS = 1_000L

        /**
         * Minimum gap between captures of the same app. Eight seconds is long
         * enough that scrolling a feed produces a handful of captures rather
         * than hundreds, and short enough that moving between conversations is
         * still picked up.
         */
        const val PACKAGE_COOLDOWN_MS = 8_000L
    }
}
