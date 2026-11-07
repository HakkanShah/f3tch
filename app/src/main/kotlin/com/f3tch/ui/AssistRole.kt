package com.f3tch.ui

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.getSystemService
import com.f3tch.core.common.log.F3tchLog

/**
 * Whether f3tch is the device assistant, and how to ask to become it.
 *
 * ### What this does and does not replace
 *
 * It does not replace a launcher's drawer search field. That field is the
 * launcher's own UI and Android has no API to substitute another app for it —
 * only launchers that choose to offer a "search provider" setting can do it,
 * and most do not.
 *
 * The assistant role is the system-wide slot that *is* reassignable: once
 * held, the assist gesture (long-press home, or the swipe in from a bottom
 * corner on gesture navigation) opens f3tch. It is strictly better than the
 * drawer field for this purpose anyway, because it works from inside any app
 * rather than only from the home screen.
 */
object AssistRole {

    /**
     * True when the device offers the role at all. False below API 29, and on
     * builds that do not ship a role for the assistant.
     */
    fun isAvailable(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val manager = context.getSystemService<RoleManager>() ?: return false
        return runCatching { manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) }
            .getOrDefault(false)
    }

    fun isHeld(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val manager = context.getSystemService<RoleManager>() ?: return false
        return runCatching { manager.isRoleHeld(RoleManager.ROLE_ASSISTANT) }
            .onFailure { F3tchLog.w(TAG, "could not read assistant role", it) }
            .getOrDefault(false)
    }

    /**
     * The system dialog that asks the user to make f3tch the assistant, or
     * null when the role cannot be requested here.
     *
     * Deliberately returns the intent rather than starting it: the caller
     * launches it for a result so it can re-read the role afterwards, and the
     * user's answer is the system's to collect, not ours to assume.
     */
    fun requestIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val manager = context.getSystemService<RoleManager>() ?: return null
        return runCatching { manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT) }
            .onFailure { F3tchLog.w(TAG, "could not build assistant role request", it) }
            .getOrNull()
    }

    private const val TAG = "AssistRole"
}
