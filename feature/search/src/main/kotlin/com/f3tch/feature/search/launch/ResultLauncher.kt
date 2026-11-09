package com.f3tch.feature.search.launch

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.ContactsContract
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.getSystemService
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.model.LaunchAction
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import com.f3tch.sources.accessibility.F3tchAccessibilityService
import com.f3tch.sources.actions.QuickAction
import com.f3tch.sources.actions.QuickActions

/**
 * Turns a [LaunchAction] into something that actually happens.
 *
 * ### Everything here starts from a non-activity context
 *
 * The overlay is a `Service`, not an `Activity`, so every intent needs
 * `FLAG_ACTIVITY_NEW_TASK`. Getting this wrong fails only at runtime and only
 * from the overlay, which is why it is applied centrally rather than per call
 * site.
 *
 * ### It never completes a destructive or costly action
 *
 * [LaunchAction.Dial] opens the dialer pre-filled (`ACTION_DIAL`) rather than
 * placing the call (`ACTION_CALL`). A search result is a navigation target, and
 * a mis-tap in a list should never cost the user a phone call. Same reasoning
 * applies to anything added later: f3tch takes you somewhere, it does not act
 * on your behalf.
 */
@Singleton
class ResultLauncher @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /** @return true when something was launched. */
    fun launch(action: LaunchAction): Boolean = when (action) {
        is LaunchAction.LaunchApp -> launchApp(action)
        is LaunchAction.LaunchShortcut -> launchShortcut(action)
        is LaunchAction.ViewUri -> view(action.uri, action.mimeType)
        is LaunchAction.ViewContact -> viewContact(action.lookupUri)
        is LaunchAction.Dial -> dial(action.number)
        is LaunchAction.OpenUrl -> openUrl(action.url)
        is LaunchAction.SystemAction ->
            if (action.action.startsWith(QuickActions.PREFIX)) {
                deviceAction(action.action)
            } else {
                systemAction(action)
            }
        is LaunchAction.WebSearch -> webSearch(action.query)
        is LaunchAction.ReopenInApp -> reopenInApp(action)
        is LaunchAction.CopyText -> copy(action.text)
    }

    private fun launchApp(action: LaunchAction.LaunchApp): Boolean {
        // The launcher-provided intent is preferred: it carries the app's own
        // preferred entry activity and any extras the OEM expects. Falling back
        // to an explicit component handles apps whose launcher activity was
        // recorded at index time but has since been renamed.
        val byPackage = context.packageManager.getLaunchIntentForPackage(action.packageName)
        if (byPackage != null) {
            return start(byPackage)
        }
        val activityName = action.activityName
        if (activityName != null) {
            val explicit = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(action.packageName, activityName)
            return start(explicit)
        }
        F3tchLog.w(TAG, "no launch intent for ${action.packageName}")
        return false
    }

    private fun launchShortcut(action: LaunchAction.LaunchShortcut): Boolean {
        val launcherApps: LauncherApps = context.getSystemService() ?: return false
        return runCatching {
            launcherApps.startShortcut(
                action.packageName,
                action.shortcutId,
                null,
                null,
                Process.myUserHandle(),
            )
            true
        }.getOrElse { error ->
            // Only the active home app may start another app's shortcut; fall
            // back to simply opening the app rather than failing silently.
            F3tchLog.w(TAG, "startShortcut refused, opening app instead", error)
            launchApp(LaunchAction.LaunchApp(action.packageName))
        }
    }

    private fun view(uri: String, mimeType: String?): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            if (mimeType != null) {
                setDataAndType(Uri.parse(uri), mimeType)
            } else {
                data = Uri.parse(uri)
            }
            // The receiving app needs read access to a MediaStore uri it did
            // not query itself.
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return start(intent)
    }

    private fun viewContact(lookupUri: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(
            Uri.parse(lookupUri),
            ContactsContract.Contacts.CONTENT_ITEM_TYPE,
        )
        return start(intent)
    }

    private fun dial(number: String): Boolean =
        start(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))

    private fun openUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        // A Custom Tab keeps the user in context and inherits their default
        // browser's cookies and sign-ins, which a WebView would not.
        val custom = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setUrlBarHidingEnabled(true)
            .build()
        custom.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            custom.launchUrl(context, uri)
            true
        }.getOrElse {
            start(Intent(Intent.ACTION_VIEW, uri))
        }
    }

    /**
     * Performs a device action rather than opening a Settings screen.
     *
     * [LaunchAction.SystemAction] otherwise carries a `Settings.ACTION_*`
     * intent name. The namespaced prefix is what distinguishes the two, and
     * it cannot collide with a real intent action.
     */
    private fun deviceAction(payload: String): Boolean {
        val action = QuickActions.actionOf(payload) ?: return false
        // These are performGlobalAction calls and simply do not exist while
        // Android has the service unbound. Rather than no-op under the user's
        // finger, send them to the one screen that fixes it.
        if (action.needsService && !F3tchAccessibilityService.isBound) {
            toast("${action.label} needs accessibility access")
            return start(
                Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        return when (action) {
            QuickAction.PASTE_SEARCH -> pasteAndSearch()
            QuickAction.SCREENSHOT -> F3tchAccessibilityService.takeScreenshot()
            QuickAction.RECENTS -> F3tchAccessibilityService.showRecents()
            QuickAction.LOCK -> F3tchAccessibilityService.lockScreen()
            QuickAction.NOTIFICATIONS -> F3tchAccessibilityService.showNotifications()
            QuickAction.QUICK_SETTINGS -> F3tchAccessibilityService.showQuickSettings()
            QuickAction.SPLIT_SCREEN -> F3tchAccessibilityService.splitScreen()
            QuickAction.POWER -> F3tchAccessibilityService.showPowerDialog()
            QuickAction.PLAY_PAUSE -> F3tchAccessibilityService.playPause()
            // Settings panels float over the current app instead of launching
            // Settings, which is the entire reason they earn a tile.
            QuickAction.WIFI -> panel(android.provider.Settings.Panel.ACTION_WIFI)
            QuickAction.VOLUME -> panel(android.provider.Settings.Panel.ACTION_VOLUME)
            QuickAction.CAMERA -> start(
                Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            QuickAction.ALARM -> start(
                Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            QuickAction.TIMER -> start(
                Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )

            QuickAction.INTERNET ->
                panel(android.provider.Settings.Panel.ACTION_INTERNET_CONNECTIVITY)

            QuickAction.BACK -> F3tchAccessibilityService.back()
            QuickAction.HOME -> F3tchAccessibilityService.home()

            QuickAction.BLUETOOTH -> settings(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
            QuickAction.DND -> settings(android.provider.Settings.ACTION_SOUND_SETTINGS)
            QuickAction.AIRPLANE -> settings(android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            QuickAction.BATTERY_SAVER ->
                settings(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)
            QuickAction.DISPLAY -> settings(android.provider.Settings.ACTION_DISPLAY_SETTINGS)

            // CATEGORY_APP_* resolves to whichever app the user has set for
            // the job, rather than a package guessed at build time.
            QuickAction.BROWSER -> appCategory(Intent.CATEGORY_APP_BROWSER)
            QuickAction.CALENDAR -> appCategory(Intent.CATEGORY_APP_CALENDAR)
            QuickAction.CALCULATOR -> appCategory(Intent.CATEGORY_APP_CALCULATOR)
            QuickAction.MAPS -> appCategory(Intent.CATEGORY_APP_MAPS)
            QuickAction.CONTACTS -> appCategory(Intent.CATEGORY_APP_CONTACTS)
            QuickAction.GALLERY -> appCategory(Intent.CATEGORY_APP_GALLERY)
            QuickAction.MUSIC -> appCategory(Intent.CATEGORY_APP_MUSIC)

            QuickAction.DIAL -> start(
                Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            QuickAction.VOICE -> start(
                Intent(android.speech.RecognizerIntent.ACTION_WEB_SEARCH)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** A full Settings screen, for the toggles with no inline panel. */
    private fun settings(action: String): Boolean =
        start(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    /**
     * Opens whichever app the user has chosen for a job.
     *
     * CATEGORY_APP_* is the platform's own way of asking for "the browser"
     * or "the calculator" without naming a package, so this follows the
     * user's defaults instead of a guess frozen at build time.
     */
    private fun appCategory(category: String): Boolean =
        start(
            Intent(Intent.ACTION_MAIN)
                .addCategory(category)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )

    /**
     * An inline system panel, available from API 29. Below that there is no
     * such thing, so the tile does nothing rather than dumping the user into
     * a full Settings screen they did not ask for.
     */
    private fun panel(action: String): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return false
        return start(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /**
     * Searches the web for whatever is on the clipboard.
     *
     * Reading the clipboard is restricted to the focused window from Android
     * 10, and from 12 the system shows the user a toast saying f3tch read it.
     * Both are correct: this only runs on an explicit tap, and the user being
     * told is the point rather than a problem. An empty or unreadable
     * clipboard returns false so the caller does not dismiss the panel for
     * nothing.
     */
    private fun pasteAndSearch(): Boolean {
        val clipboard = context.getSystemService<android.content.ClipboardManager>()
            ?: return false
        val text = runCatching {
            clipboard.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
                ?.trim()
        }.getOrNull()
        if (text.isNullOrBlank()) return false
        return webSearch(text)
    }

    private fun systemAction(action: LaunchAction.SystemAction): Boolean {
        val intent = Intent(action.action)
        action.dataUri?.let { intent.data = Uri.parse(it) }
        // Several Settings screens expect the calling package, and some OEM
        // builds reject the intent without it.
        if (action.dataUri == null && action.action.contains("APP")) {
            intent.data = Uri.fromParts("package", context.packageName, null)
        }
        return start(intent)
    }

    private fun webSearch(query: String): Boolean {
        val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", query)
        return runCatching { start(intent) }.getOrDefault(false)
    }

    /**
     * Reopens what was captured inside an app.
     *
     * Order matters. First try to put the app on its own search for the
     * captured text, which lands on or beside the actual item. Only if the
     * app offers no way in does this fall back to opening it plainly — and
     * only then is the text copied, as something to paste into whatever
     * search the app does have.
     *
     * Previously the copy happened every time and the app always opened at
     * its own front door, so tapping a captured Gmail row opened the inbox
     * and silently changed the user's clipboard, which is a surprising thing
     * for a search result to do.
     */
    private fun reopenInApp(action: LaunchAction.ReopenInApp): Boolean {
        val query = action.clipboardHint.orEmpty()
        val deepLink = InAppDeepLink.searchIntent(context, action.packageName, query)
        if (deepLink != null && start(deepLink)) return true

        // No search to hand it to. Copy, but say so: silently changing the
        // clipboard and opening an app at its front door looks like the tap
        // did nothing, which is exactly what it was reported as.
        F3tchLog.d(TAG) { "no in-app search for ${action.packageName}; opening it plainly" }
        val copied = action.clipboardHint?.let { copy(it) } == true
        if (copied) toast("Copied \u2014 paste it into the app's own search")
        return launchApp(LaunchAction.LaunchApp(action.packageName))
    }

    /**
     * A short message, for the cases where the tap does something other than
     * the obvious. Posted on the main looper because this can be reached from
     * the search dispatcher.
     */
    private fun toast(message: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching {
                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }

    private fun copy(text: String): Boolean {
        val clipboard: ClipboardManager = context.getSystemService() ?: return false
        val clip = ClipData.newPlainText("f3tch", text).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Keeps the copied value out of clipboard-sharing surfaces and
                // off the "pasted from" toast. Numbers and addresses copied
                // from search results are personal data.
                description.extras = android.os.PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        clipboard.setPrimaryClip(clip)
        return true
    }

    private fun start(intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            F3tchLog.w(TAG, "nothing handles ${intent.action}", e)
            false
        } catch (e: SecurityException) {
            F3tchLog.w(TAG, "not permitted to start ${intent.action}", e)
            false
        }
    }

    private companion object {
        const val TAG = "ResultLauncher"
    }
}
