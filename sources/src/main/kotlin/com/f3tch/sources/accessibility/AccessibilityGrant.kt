package com.f3tch.sources.accessibility

import android.content.Context
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import androidx.core.content.getSystemService
import com.f3tch.core.common.log.F3tchLog
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether the user has actually switched f3tch on in Android's accessibility
 * settings.
 *
 * This is a separate question from f3tch's own in-app indexing switch, and
 * conflating the two is why granting the permission appeared to do nothing:
 * the app reported "On for 3 apps" purely from its own stored preferences,
 * which say nothing about whether the OS ever bound the service. The two
 * settings live in different places, either can be revoked without the other,
 * and only the system knows the answer to this one.
 *
 * Read on demand rather than cached. The user leaves for Android settings and
 * comes back, so any cached answer is stale exactly when it is being looked
 * at, and the call is a cheap in-process list walk.
 */
@Singleton
class AccessibilityGrant @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun isGranted(): Boolean {
        val manager = context.getSystemService<AccessibilityManager>() ?: return false
        return runCatching {
            manager
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { info ->
                    val service = info.resolveInfo?.serviceInfo ?: return@any false
                    service.packageName == context.packageName && service.name == SERVICE_CLASS
                }
        }.onFailure { F3tchLog.w(TAG, "could not read enabled accessibility services", it) }
            .getOrDefault(false)
    }

    private companion object {
        const val TAG = "A11yGrant"

        /**
         * Spelled out rather than taken from `F3tchAccessibilityService::class`
         * so that R8 renaming the class cannot silently break the comparison —
         * the manifest entry this is matched against is a literal string and
         * is not renamed with it.
         */
        const val SERVICE_CLASS = "com.f3tch.sources.accessibility.F3tchAccessibilityService"
    }
}
