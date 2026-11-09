package com.f3tch.feature.search.launch

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Best effort at reopening the *thing* that was captured inside an app,
 * rather than just the app.
 *
 * ### Why this cannot simply be a deep link
 *
 * In-app rows come from the accessibility service, which reads the text on
 * screen. It never sees a message id, a row id or a URI — a captured Gmail
 * row is the words "Amazon Pay India, Payment Reminder, Pay bill, 4:54 pm"
 * and nothing else. There is no identifier to deep-link with, because none
 * was ever available to capture.
 *
 * So the next best thing is to hand the app its own search. Gmail opening on
 * a search for that subject puts the message one tap away instead of
 * somewhere in an inbox; it is not the message itself, and pretending
 * otherwise would be worse than being plain about it.
 *
 * ### Everything here is resolved before it is used
 *
 * Each candidate is checked against the package manager first. Firing an
 * intent nothing handles either crashes or silently opens a browser, and for
 * an app the user picked that is a worse outcome than opening the app plainly.
 */
internal object InAppDeepLink {

    /**
     * An intent that opens [packageName] showing results for [query], or null
     * when that app offers no way in.
     */
    fun searchIntent(context: Context, packageName: String, query: String): Intent? {
        if (query.isBlank()) return null
        val trimmed = query.take(MAX_QUERY_LENGTH)

        webSearchIntent(packageName, trimmed)?.let { intent ->
            if (resolves(context, intent)) return intent
        }

        // The platform's own contract: an app with a searchable activity
        // handles ACTION_SEARCH. Most large apps declare one; many do not,
        // which is why it is resolved rather than assumed.
        val generic = Intent(Intent.ACTION_SEARCH)
            .setPackage(packageName)
            .putExtra(SearchManager.QUERY, trimmed)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (resolves(context, generic)) return generic

        return null
    }

    /**
     * Apps whose own web surface the Android app claims, so a VIEW of that URL
     * lands in the app rather than a browser.
     *
     * Kept to the handful that are verified app links. Guessing a URL scheme
     * for an arbitrary package tends to open a browser tab the user did not
     * ask for.
     */
    private fun webSearchIntent(packageName: String, query: String): Intent? {
        val encoded = Uri.encode(query)
        val url = when (packageName) {
            "com.google.android.gm" ->
                "https://mail.google.com/mail/u/0/#search/$encoded"
            "com.google.android.apps.docs",
            "com.google.android.apps.docs.editors.docs",
            -> "https://drive.google.com/drive/search?q=$encoded"
            "com.android.chrome", "com.google.android.googlequicksearchbox" ->
                "https://www.google.com/search?q=$encoded"
            else -> return null
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .setPackage(packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * queryIntentActivities, not resolveActivity: the latter can answer with
     * the system resolver rather than a real handler, which reads as "yes"
     * and then shows the user a chooser they did not ask for.
     */
    private fun resolves(context: Context, intent: Intent): Boolean =
        runCatching {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)

    /**
     * Captured rows can be a whole screen's worth of text. Past a few words a
     * search matches nothing, so the query is the beginning of the row — which
     * for a captured list item is the sender and subject.
     */
    private const val MAX_QUERY_LENGTH = 60
}
