package com.f3tch.feature.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.designsystem.glass.GlassCapability
import com.f3tch.core.designsystem.icon.AppIconLoader
import com.f3tch.core.search.SearchResults
import com.f3tch.feature.overlay.internal.BubbleView
import com.f3tch.feature.overlay.internal.OverlayRootView
import com.f3tch.feature.overlay.internal.OverlayWindowHost
import com.f3tch.feature.overlay.internal.OverlayWindows
import com.f3tch.feature.search.SearchController
import com.f3tch.feature.search.SearchControllerFactory
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.f3tch.sources.actions.QuickActions
import com.f3tch.sources.accessibility.F3tchAccessibilityService

/**
 * Hosts the floating bubble and the search panel.
 *
 * ### Why a foreground service
 *
 * The overlay has to stay available while the user is in other apps, which
 * means the process has to stay alive and the windows have to stay attached.
 * A background service would be killed within minutes on any modern Android,
 * taking the bubble with it.
 *
 * The type is `specialUse`: there is no typed foreground-service category that
 * describes a system-wide launcher surface, and `specialUse` is what Android
 * provides for exactly that case. The justification string required alongside
 * it is in `strings.xml`.
 *
 * ### Warm-up
 *
 * [onCreate] opens the AppSearch session and loads the in-memory app list
 * before the user has touched anything. Both are the kind of cost that would
 * otherwise land on the first keystroke, which is precisely the moment f3tch
 * cannot afford it.
 *
 * ### What stays attached
 *
 * The bubble window is attached for the service's lifetime. The panel window
 * is attached on first open and then kept, parked at 1×1 and untouchable
 * between uses, so later opens reuse the live Compose composition instead of
 * recomposing. See [OverlayWindows.panelParams].
 */
@AndroidEntryPoint
class OverlayService : LifecycleService() {

    @Inject lateinit var controllerFactory: SearchControllerFactory
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var iconLoader: AppIconLoader
    @Inject lateinit var warmUp: OverlayWarmUp
    @Inject lateinit var quickActions: QuickActions

    private lateinit var windows: OverlayWindows
    private lateinit var controller: SearchController

    private var bubble: BubbleView? = null
    private var panelRoot: OverlayRootView? = null
    private var panelHost: OverlayWindowHost? = null
    private var panelAttached = false
    private var panelVisible = false

    private var bubbleX = 0
    private var bubbleY = 0
    private var removeBlurListener: (() -> Unit)? = null

    // Compose state the panel reads. Held here rather than collected inside the
    // composable so the state survives the panel being parked.
    private var queryText by mutableStateOf("")
    private var results by mutableStateOf(SearchResults.empty())
    private var blurActive by mutableStateOf(false)
    private var hapticsEnabled by mutableStateOf(true)
    private var quickActionIds by mutableStateOf(emptyList<String>())

    /**
     * Bumped on every show, so the panel re-focuses its field each time.
     * The panel view is created once and reused, so without this only the
     * first open of an install ever raised the keyboard.
     */
    private var focusEpoch by mutableStateOf(0)

    /**
     * When the panel last closed because a result was opened, on the
     * monotonic clock. Null when it was dismissed outright.
     */
    private var leftToOpenResultAtMillis: Long? = null

    override fun onCreate() {
        super.onCreate()
        val glass = GlassCapability(this)
        windows = OverlayWindows(this, glass)
        controller = controllerFactory.create(lifecycleScope)

        startForegroundNotification()

        if (!Settings.canDrawOverlays(this)) {
            // Permission was revoked while the service was scheduled to start.
            // Stopping cleanly is better than sitting there as a notification
            // with no bubble.
            F3tchLog.w(TAG, "overlay permission missing; stopping")
            stopSelf()
            return
        }

        blurActive = windows.isBlurActive()
        removeBlurListener = glass.observeBlurAvailability { enabled ->
            blurActive = enabled
            if (panelVisible) refreshPanelGlass()
        }

        lifecycleScope.launch {
            // Warming these costs nothing visible now and saves the first
            // keystroke later.
            warmUp.run()
        }

        lifecycleScope.launch {
            settingsRepository.settings.collect { current ->
                windows.hideFromCapture = current.hidePanelFromCapture
                // Read here rather than at each touch: the preference changes
                // about once in an install's life, and the panel should not
                // hit DataStore on the tap path.
                hapticsEnabled = current.hapticsEnabled
                quickActionIds = current.quickActions
                bubble?.hapticsEnabled = current.hapticsEnabled
                if (panelVisible) refreshPanelGlass()
            }
        }
        lifecycleScope.launch {
            controller.query.collect { queryText = it }
        }
        lifecycleScope.launch {
            controller.results.collect { results = it }
        }

        lifecycleScope.launch { showBubble() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_TOGGLE_PANEL -> togglePanel()
            ACTION_SHOW_PANEL -> showPanel()
            ACTION_HIDE_PANEL -> hidePanel()
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        // Sticky: if the process is killed for memory the bubble should come
        // back, because the user explicitly turned it on.
        return START_STICKY
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    override fun onDestroy() {
        removeBlurListener?.invoke()
        removeBlurListener = null
        bubble?.let(windows::remove)
        bubble = null
        panelRoot?.let { if (panelAttached) windows.remove(it) }
        panelAttached = false
        panelHost?.destroy()
        panelHost = null
        panelRoot = null
        super.onDestroy()
    }

    // --- Bubble --------------------------------------------------------------

    private suspend fun showBubble() {
        if (bubble != null) return
        val settings = settingsRepository.settings.first()
        val bounds = windows.usableBounds()
        val density = resources.displayMetrics.density
        // The view is wider than the bubble it draws: it carries an invisible
        // touch margin so the target stays above 48dp while the ink is 36dp.
        val size = ((BubbleView.BUBBLE_DP + 2f * BubbleView.TOUCH_SLOP_DP) * density).toInt()

        // Position the visible disc, not the view. Offsetting by the view
        // would push the bubble a touch-margin's width away from the screen
        // edge, and the margin is meant to be invisible. Clamped at zero so
        // the touchable area never hangs off the screen, where it is lost.
        val edgeOffset = (EDGE_MARGIN_DP * density - BubbleView.TOUCH_SLOP_DP * density)
            .coerceAtLeast(0f)

        bubbleX = if (settings.bubbleOnRightEdge) {
            (bounds.right - size - edgeOffset).toInt()
        } else {
            (bounds.left + edgeOffset).toInt()
        }
        bubbleY = (bounds.top + (bounds.height() - size) * settings.bubbleVerticalFraction).toInt()

        // Qualified: with non-transitive R the mark belongs to the design
        // system's resource namespace, not this module's.
        val icon = androidx.core.content.ContextCompat.getDrawable(
            this,
            com.f3tch.core.designsystem.R.drawable.ic_f3tch_mark,
        )
        val view = BubbleView(this, icon, bubbleCallbacks)
        val params = windows.bubbleParams(bubbleX, bubbleY)
        if (!windows.add(view, params)) {
            F3tchLog.w(TAG, "could not attach bubble window")
            stopSelf()
            return
        }
        bubble = view
    }

    private val bubbleCallbacks = object : BubbleView.Callbacks {
        override fun onMove(x: Int, y: Int) {
            bubbleX = x
            bubbleY = y
            val view = bubble ?: return
            windows.update(view, windows.bubbleParams(x, y))
        }

        override fun currentPosition(): Pair<Int, Int> = bubbleX to bubbleY

        override fun bounds() = windows.usableBounds()

        override fun onTap() = togglePanel()

        override fun onLongPress() {
            // Long press is the escape hatch to real settings, including the
            // "turn this off" switch.
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .setClassName(packageName, MAIN_ACTIVITY)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }

        override fun onSettled(onRightEdge: Boolean, verticalFraction: Float) {
            lifecycleScope.launch {
                settingsRepository.setBubblePosition(onRightEdge, verticalFraction)
            }
        }
    }

    // --- Panel ---------------------------------------------------------------

    private fun togglePanel() {
        if (panelVisible) hidePanel() else showPanel()
    }

    private fun showPanel() {
        val root = ensurePanel() ?: return

        // A query kept from the last open is only worth restoring while the
        // user is plausibly still on the same errand. Past that it is someone
        // else's search, and finding a stale word already typed is worse than
        // finding an empty box.
        val resumable = leftToOpenResultAtMillis?.let {
            android.os.SystemClock.elapsedRealtime() - it < RESUME_QUERY_WINDOW_MS
        } == true
        if (!resumable) controller.clear()
        leftToOpenResultAtMillis = null

        root.dismissEnabled = true
        panelVisible = true
        focusEpoch++
        windows.update(root, windows.panelParams(interactive = true))
        panelHost?.onInteractive()
        bubble?.visibility = android.view.View.GONE
    }

    /**
     * @param keepQuery true when the panel is closing because the user went
     *   off to open a result. Clearing the query then is what forced them to
     *   type the whole search again on the way back, which for anything that
     *   opens full-screen — a PDF, a chat — is every single time.
     */
    private fun hidePanel(keepQuery: Boolean = false) {
        val root = panelRoot ?: return
        if (!panelVisible) return
        panelVisible = false
        root.dismissEnabled = false
        if (keepQuery) {
            leftToOpenResultAtMillis = android.os.SystemClock.elapsedRealtime()
        } else {
            leftToOpenResultAtMillis = null
            controller.clear()
        }
        windows.update(root, windows.panelParams(interactive = false))
        panelHost?.onHidden()
        bubble?.visibility = android.view.View.VISIBLE
    }

    private fun refreshPanelGlass() {
        val root = panelRoot ?: return
        windows.update(root, windows.panelParams(interactive = panelVisible))
    }

    /** Creates and attaches the panel window on first use; reuses it after. */
    private fun ensurePanel(): OverlayRootView? {
        panelRoot?.let { return it }

        val host = OverlayWindowHost()
        val root = OverlayRootView(this, onDismissRequest = ::hidePanel)
        val composeView = ComposeView(this).apply {
            setContent {
                OverlayPanel(
                    queryText = queryText,
                    results = results,
                    blurActive = blurActive,
                    hapticsEnabled = hapticsEnabled,
                    focusEpoch = focusEpoch,
                    iconLoader = iconLoader,
                    onQueryChange = controller::onQueryChange,
                    onResultForget = controller::forget,
                    quickActions = quickActionIds,
                    quickActionCatalogue = quickActions.catalogue(),
                    serviceBound = F3tchAccessibilityService.isBound,
                    onQuickActionsChanged = { ids ->
                        lifecycleScope.launch { settingsRepository.setQuickActions(ids) }
                    },
                    onResultClick = { result ->
                        // Keep the query: the user is stepping out to look at
                        // this, not finishing with the search.
                        if (controller.open(result)) hidePanel(keepQuery = true)
                    },
                    onSubmit = {
                        controller.submitToWeb()
                        hidePanel()
                    },
                )
            }
        }
        root.addView(composeView)

        // Owners must be attached before the view reaches a window, or the
        // first composition crashes looking for them.
        host.attachTo(root)

        if (!windows.add(root, windows.panelParams(interactive = false))) {
            F3tchLog.w(TAG, "could not attach panel window")
            host.destroy()
            return null
        }
        host.onWindowAttached()

        panelHost = host
        panelRoot = root
        panelAttached = true
        return root
    }

    // --- Foreground notification ---------------------------------------------

    private fun startForegroundNotification() {
        val manager: NotificationManager? = getSystemService()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager != null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_notification_channel),
                // MIN: this notification exists because the platform requires
                // one, not because there is anything to tell the user. It
                // should be as quiet and unobtrusive as the system allows.
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = getString(R.string.overlay_notification_channel_desc)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            manager.createNotificationChannel(channel)
        }

        val stopIntent = PendingIntent.getService(
            this,
            REQUEST_STOP,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.f3tch.core.designsystem.R.drawable.ic_f3tch_mark_mono)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setShowWhen(false)
            .setSilent(true)
            .addAction(0, getString(R.string.overlay_notification_stop), stopIntent)
            .build()

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )
    }

    companion object {
        /**
         * How long a query survives the user stepping away to open a result.
         *
         * Two minutes covers glancing at a PDF or replying to a message and
         * coming back for the next hit, which is the case this exists for,
         * without a search from this morning greeting them this afternoon.
         */
        private const val RESUME_QUERY_WINDOW_MS = 2 * 60 * 1000L

        private const val TAG = "OverlayService"
        private const val CHANNEL_ID = "f3tch_overlay"
        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_STOP = 11
        private const val EDGE_MARGIN_DP = 6f
        private const val MAIN_ACTIVITY = "com.f3tch.ui.MainActivity"

        const val ACTION_TOGGLE_PANEL = "com.f3tch.overlay.TOGGLE"
        const val ACTION_SHOW_PANEL = "com.f3tch.overlay.SHOW"
        const val ACTION_HIDE_PANEL = "com.f3tch.overlay.HIDE"
        const val ACTION_STOP = "com.f3tch.overlay.STOP"

        fun start(context: Context) {
            val intent = Intent(context, OverlayService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, OverlayService::class.java).setAction(ACTION_STOP),
            )
        }

        fun toggle(context: Context) {
            context.startForegroundService(
                Intent(context, OverlayService::class.java).setAction(ACTION_TOGGLE_PANEL),
            )
        }
    }
}
