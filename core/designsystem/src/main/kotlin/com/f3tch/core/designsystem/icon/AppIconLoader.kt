package com.f3tch.core.designsystem.icon

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.util.Size
import android.os.Process
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.getSystemService
import androidx.core.graphics.drawable.toBitmap
import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.model.IconRef
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Rasterises app and shortcut icons once, off the composition thread.
 *
 * This exists because the obvious implementation is a performance bug:
 * `PackageManager.getApplicationIcon` hits the package manager and inflates an
 * adaptive icon, which is far too slow to do during composition — and a search
 * list re-composes on every keystroke, for every visible row. So icons are
 * resolved asynchronously, rasterised at a fixed size, and cached by
 * reference.
 *
 * The cache is sized in bytes rather than entries: an adaptive icon at
 * [ICON_PX] is ~40KB, and bounding total memory matters more than bounding
 * count on a device with 400 apps installed.
 */
/**
 * `@Stable` is an honest claim here: this is a process singleton with no
 * public mutable properties, so its identity never changes and Compose can
 * treat it as a stable parameter rather than forcing recomposition of every
 * row that receives it.
 */
@Stable
@Singleton
class AppIconLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(F3tchDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {

    private val cache = object : LruCache<String, ImageBitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            value.width * value.height * 4
    }

    /** Non-blocking: returns a cached bitmap or null if it is not loaded yet. */
    fun peek(ref: IconRef): ImageBitmap? = cacheKey(ref)?.let { cache.get(it) }

    suspend fun load(ref: IconRef): ImageBitmap? {
        val key = cacheKey(ref) ?: return null
        cache.get(key)?.let { return it }
        val bitmap = withContext(ioDispatcher) {
            runCatching {
                when (ref) {
                    is IconRef.Thumbnail -> loadThumbnail(ref.uri)
                    else -> resolve(ref)?.rasterise()
                }
            }.getOrNull()
        } ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    /** Dropped when packages change, so a reinstalled app shows its new icon. */
    fun invalidate(packageName: String? = null) {
        if (packageName == null) {
            cache.evictAll()
        } else {
            cache.snapshot().keys
                .filter { it.startsWith("$packageName|") || it == "app|$packageName" }
                .forEach { cache.remove(it) }
        }
    }

    private fun cacheKey(ref: IconRef): String? = when (ref) {
        is IconRef.AppIcon -> "app|${ref.packageName}"
        is IconRef.ShortcutIcon -> "${ref.packageName}|sc|${ref.shortcutId}"
        is IconRef.Thumbnail -> "thumb|${ref.uri}"
        else -> null
    }

    private fun resolve(ref: IconRef): Drawable? = when (ref) {
        is IconRef.AppIcon -> runCatching {
            context.packageManager.getApplicationIcon(ref.packageName)
        }.getOrNull()

        is IconRef.ShortcutIcon -> {
            val launcherApps: LauncherApps? = context.getSystemService()
            runCatching {
                val query = LauncherApps.ShortcutQuery()
                    .setPackage(ref.packageName)
                    .setShortcutIds(listOf(ref.shortcutId))
                    .setQueryFlags(
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                            LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                            LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
                    )
                val shortcut = launcherApps
                    ?.getShortcuts(query, Process.myUserHandle())
                    ?.firstOrNull()
                shortcut?.let { launcherApps.getShortcutIconDrawable(it, ICON_DENSITY) }
            }.getOrNull()
        }

        else -> null
    }

    private fun Drawable.rasterise(): ImageBitmap =
        toBitmap(width = ICON_PX, height = ICON_PX).asImageBitmap()

    /**
     * A real thumbnail for a photo or video, instead of a generic file glyph.
     *
     * `ContentResolver.loadThumbnail` is the right call from API 29: it asks
     * MediaStore for a *pre-generated* thumbnail where one exists rather than
     * decoding the full image, which matters when a result list can show six
     * of these at once and the originals are 12-megapixel photos.
     *
     * Returns null rather than throwing on anything unreadable — a permission
     * the user revoked, a file deleted since indexing, a format the decoder
     * does not know — so the row falls back to its category tile.
     */
    private fun loadThumbnail(uriString: String): ImageBitmap? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val size = Size(ICON_PX, ICON_PX)
        val bitmap: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { context.contentResolver.loadThumbnail(uri, size, null) }.getOrNull()
        } else {
            // Pre-29 has no loadThumbnail; decoding the original is the only
            // option, bounded by inSampleSize so a large photo does not blow
            // up the cache.
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val options = android.graphics.BitmapFactory.Options().apply {
                        inSampleSize = THUMBNAIL_SAMPLE_SIZE
                    }
                    android.graphics.BitmapFactory.decodeStream(stream, null, options)
                }
            }.getOrNull()
        }
        return bitmap?.asImageBitmap()
    }

    private companion object {
        /**
         * 144px covers a 48dp slot up to 3x density, which is every shipping
         * phone. Rasterising larger would only cost memory.
         */
        const val ICON_PX = 144
        const val ICON_DENSITY = 480 // DisplayMetrics.DENSITY_XXHIGH
        const val CACHE_BYTES = 6 * 1024 * 1024

        /** Enough reduction that a 12MP photo decodes to roughly tile size. */
        const val THUMBNAIL_SAMPLE_SIZE = 8
    }
}

/**
 * Loads [ref]'s bitmap for the current composition.
 *
 * Returns the cached value synchronously on the first frame when there is one,
 * so a scrolled-back-into-view row never flashes a placeholder.
 */
@Composable
fun rememberIconBitmap(ref: IconRef, loader: AppIconLoader?): State<ImageBitmap?> {
    val state = remember(ref) { mutableStateOf(loader?.peek(ref)) }
    LaunchedEffect(ref, loader) {
        if (state.value == null && loader != null) {
            state.value = loader.load(ref)
        }
    }
    return state
}

/** Loader for @Preview, where there is no DI graph. */
@Composable
fun rememberPreviewIconLoader(): AppIconLoader {
    val context = LocalContext.current
    return remember(context) { AppIconLoader(context.applicationContext, Dispatchers.IO) }
}
