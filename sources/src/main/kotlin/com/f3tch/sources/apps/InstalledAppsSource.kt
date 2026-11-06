package com.f3tch.sources.apps

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.text.Fuzzy
import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchPhase
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.sources.InstantSource
import com.f3tch.sources.SearchSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Installed, launchable apps.
 *
 * ### The in-memory index is the point
 *
 * Launching an app is by far the most common thing anyone does with a search
 * box like this, and it is the case where latency is most obvious — the user
 * already knows what they want and is typing from muscle memory. So the app
 * list is held in RAM as a pre-normalised [AppEntry] array and matched
 * synchronously, with no coroutine hop, no AppSearch round trip and no
 * allocation beyond the result list. A few hundred entries × a handful of
 * candidate strings each is microseconds of work: it can run during the same
 * frame as the keystroke.
 *
 * The same apps are *also* written into AppSearch, so that cross-source
 * ranking, `in:` filters and the zero-state list all work uniformly. The
 * in-memory pass is a fast path, not a separate feature.
 *
 * ### Match terms
 *
 * Each app contributes its label, the label's tokens, camel-case splits
 * ("WhatsApp" → "whats", "app"), initials ("Google Play Store" → "gps") and
 * its package name. Initials and camel-case splits are what make a launcher
 * feel like it reads minds, and neither falls out of ordinary tokenisation.
 */
@Singleton
class InstalledAppsSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(F3tchDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val time: TimeSource,
) : SearchSource, InstantSource {

    override val id: SourceId = SourceId.INSTALLED_APPS

    /**
     * Swapped wholesale rather than mutated, so the synchronous matcher never
     * sees a half-updated list and never needs a lock.
     */
    private val entries = AtomicReference<List<AppEntry>>(emptyList())
    private val refreshMutex = Mutex()

    /** Loads the app list into memory. Cheap to call again; idempotent. */
    suspend fun refresh(): List<AppEntry> = refreshMutex.withLock {
        val loaded = withContext(ioDispatcher) { loadEntries() }
        entries.set(loaded)
        F3tchLog.i(TAG, "indexed ${loaded.size} launchable apps")
        loaded
    }

    suspend fun ensureLoaded() {
        if (entries.get().isEmpty()) refresh()
    }

    /**
     * Current in-memory app list. Empty until [refresh] has run, so callers
     * that need it populated should [ensureLoaded] first.
     */
    fun snapshot(): List<AppEntry> = entries.get()

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport {
        val started = time.elapsedNanos()
        val loaded = refresh()
        // Apps are few and enumeration is cheap, so there is no delta path
        // worth maintaining: clearing and rewriting is simpler and also
        // handles uninstalls, which a delta would have to detect separately.
        writer.clearSource(id)
        val written = writer.write(id, loaded.map { it.toDocument() })
        return SyncReport(
            sourceId = id,
            scope = SyncScope.FULL,
            documentsWritten = written,
            durationMillis = (time.elapsedNanos() - started) / 1_000_000L,
            cursor = loaded.size.toString(),
            outcome = SyncOutcome.SUCCESS,
        )
    }

    // --- InstantSource -------------------------------------------------------

    override fun instantResults(query: SearchQuery, limit: Int): List<SearchResult> {
        if (query.isBlank) return emptyList()
        if (!query.filters.allows(SourceId.INSTALLED_APPS)) return emptyList()
        val snapshot = entries.get()
        if (snapshot.isEmpty()) return emptyList()

        // A bounded insertion sort over a small candidate set beats sorting the
        // whole list: `limit` is ~6 and the list is ~300, so this touches each
        // entry once and keeps only the best few.
        val best = TopK<SearchResult>(limit)
        for (entry in snapshot) {
            val score = entry.score(query)
            if (score <= 0f) continue
            best.offer(score, entry.toResult(score))
        }
        return best.toList()
    }

    override fun zeroStateResults(limit: Int): List<SearchResult> =
        entries.get().take(limit).map { it.toResult(0f) }

    private fun loadEntries(): List<AppEntry> {
        val self = context.packageName
        return queryLauncherActivities().asSequence()
            // Hiding f3tch itself: searching for the search app is noise.
            .filter { it.packageName != self }
            .map { entry ->
                AppEntry(
                    packageName = entry.packageName,
                    activityName = entry.activityName,
                    label = entry.label,
                    normalizedLabel = TextNormalizer.normalize(entry.label),
                    matchTerms = buildMatchTerms(entry.label, entry.packageName),
                )
            }
            // Case-insensitive, locale-aware ordering so the zero-state list
            // and any alphabetical UI agree.
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            .distinctBy { "${it.packageName}/${it.activityName}" }
            .toList()
    }

    /**
     * Enumerates launcher activities, preferring [LauncherApps].
     *
     * `LauncherApps` is the API actually intended for this: it needs no
     * permission, and it returns the right thing for work profiles and for
     * apps that hide from `queryIntentActivities`. `PackageManager` is the
     * fallback for the rare build where the service is unavailable.
     *
     * Both paths are read through [LauncherEntry] rather than through a
     * framework type. The obvious shortcut — adapting
     * `LauncherActivityInfo` into a `ResolveInfo` — needs
     * `LauncherActivityInfo.getActivityInfo()`, which is **API 31+** and would
     * crash every device between minSdk 26 and 30.
     */
    private fun queryLauncherActivities(): List<LauncherEntry> {
        val launcherApps = context.getSystemService(LauncherApps::class.java)
        if (launcherApps != null) {
            val fromLauncher = runCatching {
                launcherApps.getActivityList(null, Process.myUserHandle())
            }.getOrNull()
            if (!fromLauncher.isNullOrEmpty()) {
                return fromLauncher.mapNotNull { activity ->
                    val component = activity.componentName ?: return@mapNotNull null
                    LauncherEntry(
                        packageName = component.packageName,
                        activityName = component.className,
                        label = activity.label?.toString()?.takeIf { it.isNotBlank() }
                            ?: component.className.substringAfterLast('.'),
                    )
                }
            }
        }

        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())
            .mapNotNull { info ->
                val activityInfo = info.activityInfo ?: return@mapNotNull null
                val pkg = activityInfo.packageName ?: return@mapNotNull null
                LauncherEntry(
                    packageName = pkg,
                    activityName = activityInfo.name,
                    label = runCatching { info.loadLabel(pm).toString() }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?: activityInfo.name.substringAfterLast('.'),
                )
            }
    }

    private fun buildMatchTerms(label: String, packageName: String): List<String> {
        val terms = LinkedHashSet<String>()
        terms += TextNormalizer.indexTerms(label)
        // The package name's last segment is often what people half-remember
        // ("com.spotify.music" -> "spotify", "music").
        packageName.split('.').forEach { segment ->
            if (segment.length >= 3 && segment !in GENERIC_PACKAGE_SEGMENTS) {
                terms += TextNormalizer.normalize(segment)
            }
        }
        terms += TextNormalizer.normalize(packageName)
        return terms.filter { it.isNotBlank() }
    }

    private companion object {
        const val TAG = "InstalledApps"

        /** Segments present in most package names; indexing them is noise. */
        val GENERIC_PACKAGE_SEGMENTS = setOf(
            "com", "org", "net", "android", "app", "apps", "mobile", "co", "io", "me",
        )
    }
}

/** A launcher activity, independent of which API produced it. */
private data class LauncherEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
)

/**
 * One launchable app, with its match terms pre-normalised.
 *
 * Normalising at load time rather than per query is the difference between a
 * matcher that runs in a frame and one that does not: `TextNormalizer.normalize`
 * does Unicode decomposition, which is far too expensive to repeat for every
 * app on every keystroke.
 */
data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val normalizedLabel: String,
    val matchTerms: List<String>,
) {
    fun score(query: SearchQuery): Float {
        val direct = Fuzzy.score(query.normalized, normalizedLabel)
        if (direct >= 0.85f) return direct // already a prefix/exact hit
        val viaTerms = if (query.tokens.size > 1) {
            Fuzzy.scoreTokens(query.tokens, matchTerms)
        } else {
            Fuzzy.bestScore(query.normalized, matchTerms)
        }
        return maxOf(direct, viaTerms)
    }

    fun toResult(score: Float): SearchResult = SearchResult(
        id = documentId(),
        sourceId = SourceId.INSTALLED_APPS,
        category = ResultCategory.APPS,
        title = label,
        subtitle = null,
        icon = IconRef.AppIcon(packageName),
        launch = LaunchAction.LaunchApp(packageName, activityName),
        sensitivity = Sensitivity.PUBLIC,
        score = score,
        phase = SearchPhase.INSTANT,
    )

    fun toDocument(): IndexDocument = IndexDocument(
        id = documentId(),
        sourceId = SourceId.INSTALLED_APPS,
        category = ResultCategory.APPS,
        title = label,
        keywords = matchTerms,
        packageName = packageName,
        sensitivity = Sensitivity.PUBLIC,
        launch = LaunchAction.LaunchApp(packageName, activityName),
        icon = IconRef.AppIcon(packageName),
    )

    private fun documentId(): String = "$packageName/$activityName"
}

/**
 * Keeps the best [capacity] scored items seen.
 *
 * A heap would be asymptotically better but `capacity` here is single digits,
 * where a linear insert into a small array wins on constant factors and
 * allocates nothing per offer.
 */
internal class TopK<T>(private val capacity: Int) {
    private val scores = FloatArray(capacity)
    private val values = arrayOfNulls<Any?>(capacity)
    private var size = 0

    fun offer(score: Float, value: T) {
        if (capacity == 0) return
        if (size == capacity && score <= scores[size - 1]) return
        var i = if (size < capacity) size++ else capacity - 1
        while (i > 0 && scores[i - 1] < score) {
            scores[i] = scores[i - 1]
            values[i] = values[i - 1]
            i--
        }
        scores[i] = score
        values[i] = value
    }

    @Suppress("UNCHECKED_CAST")
    fun toList(): List<T> = List(size) { values[it] as T }
}
