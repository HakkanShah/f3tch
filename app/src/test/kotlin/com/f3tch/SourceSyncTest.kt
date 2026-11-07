package com.f3tch

import android.Manifest
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncScope
import com.f3tch.sources.actions.SystemActionsSource
import com.f3tch.sources.apps.InstalledAppsSource
import com.f3tch.sources.people.CallLogSource
import com.f3tch.sources.people.ContactsSource
import com.f3tch.sources.files.DeviceFilesSource
import com.f3tch.core.common.time.SystemTimeSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Runs each ContentResolver-backed source against Robolectric's providers.
 *
 * These exist because of a bug that shipped: `CallLogSource` passed
 * `"DATE DESC LIMIT 4000"` as a sort order, which Android 11+ rejects with
 * `Invalid token LIMIT`. It surfaced to the user as a broken source with a
 * raw SQL error printed in the settings screen. A test that simply *calls*
 * each source would have caught it, and now does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = F3tchApplication::class)
class SourceSyncTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val time = SystemTimeSource()

    private class RecordingWriter : IndexWriter {
        val documents = mutableListOf<IndexDocument>()
        override suspend fun write(sourceId: SourceId, documents: List<IndexDocument>): Int {
            this.documents += documents
            return documents.size
        }
        override suspend fun remove(sourceId: SourceId, ids: List<String>) = ids.size
        override suspend fun clearSource(sourceId: SourceId) = Unit
        override suspend fun countFor(sourceId: SourceId) = documents.size
        override suspend fun flush() = Unit
        override suspend fun clearAll() = Unit
    }

    private fun grant(vararg permissions: String) {
        shadowOf(context.applicationContext as android.app.Application)
            .grantPermissions(*permissions)
    }

    @Test
    fun `call log sync does not throw and does not use LIMIT in sort order`() = runTest {
        grant(Manifest.permission.READ_CALL_LOG)
        val source = CallLogSource(context, Dispatchers.Unconfined, time)
        val report = source.sync(SyncScope.FULL, cursor = null, writer = RecordingWriter())

        // The regression: an IllegalArgumentException from the provider was
        // caught and reported as FAILED with "Invalid token LIMIT".
        assertThat(report.outcome).isNotEqualTo(SyncOutcome.FAILED)
        assertThat(report.message ?: "").doesNotContain("LIMIT")
    }

    @Test
    fun `contacts sync does not throw`() = runTest {
        grant(Manifest.permission.READ_CONTACTS)
        val source = ContactsSource(context, Dispatchers.Unconfined, time)
        val report = source.sync(SyncScope.FULL, cursor = null, writer = RecordingWriter())
        assertThat(report.outcome).isNotEqualTo(SyncOutcome.FAILED)
    }

    @Test
    fun `device files sync does not throw`() = runTest {
        grant(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
        )
        val source = DeviceFilesSource(context, Dispatchers.Unconfined, time)
        val report = source.sync(SyncScope.FULL, cursor = null, writer = RecordingWriter())
        assertThat(report.outcome).isNotEqualTo(SyncOutcome.FAILED)
    }

    @Test
    fun `delta sync round-trips the cursor each source returns`() = runTest {
        grant(Manifest.permission.READ_CALL_LOG)
        val source = CallLogSource(context, Dispatchers.Unconfined, time)
        val first = source.sync(SyncScope.FULL, null, RecordingWriter())
        // Feeding a source its own cursor back must not fail; this is the
        // steady state every pass after the first.
        val second = source.sync(SyncScope.DELTA, first.cursor, RecordingWriter())
        assertThat(second.outcome).isNotEqualTo(SyncOutcome.FAILED)
    }

    @Test
    fun `installed apps enumerates without throwing`() = runTest {
        val source = InstalledAppsSource(context, Dispatchers.Unconfined, time)
        val report = source.sync(SyncScope.FULL, null, RecordingWriter())
        assertThat(report.outcome).isEqualTo(SyncOutcome.SUCCESS)
    }

    @Test
    fun `system actions resolve without throwing`() = runTest {
        val source = SystemActionsSource(context, time)
        val report = source.sync(SyncScope.FULL, null, RecordingWriter())
        assertThat(report.outcome).isEqualTo(SyncOutcome.SUCCESS)
    }
}
