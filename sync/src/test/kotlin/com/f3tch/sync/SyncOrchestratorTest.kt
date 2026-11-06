package com.f3tch.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.f3tch.core.common.time.FakeTimeSource
import com.f3tch.core.database.dao.SourceStateDao
import com.f3tch.core.database.entity.SourceStateEntity
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.sources.SearchSource
import com.f3tch.sources.SourceRegistry
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Tests for the sync policy.
 *
 * These cover the decisions that are expensive to get wrong in the field and
 * nearly invisible when they are: retrying a cursor the server has already
 * rejected, advancing a cursor past changes that failed to apply, ignoring a
 * `Retry-After`, and leaving a disabled source's data indexed.
 */
class SyncOrchestratorTest {

    // --- fakes ---------------------------------------------------------------

    private class FakeIndexWriter : IndexWriter {
        val written = mutableMapOf<SourceId, MutableList<IndexDocument>>()
        val cleared = mutableListOf<SourceId>()
        var flushes = 0
        var counts = mutableMapOf<SourceId, Int>()

        override suspend fun write(sourceId: SourceId, documents: List<IndexDocument>): Int {
            written.getOrPut(sourceId) { mutableListOf() }.addAll(documents)
            return documents.size
        }

        override suspend fun remove(sourceId: SourceId, ids: List<String>) = ids.size
        override suspend fun clearSource(sourceId: SourceId) { cleared += sourceId }
        override suspend fun countFor(sourceId: SourceId) = counts[sourceId] ?: 0
        override suspend fun flush() { flushes++ }
        override suspend fun clearAll() { cleared += SourceId.indexed }
    }

    private class FakeSourceStateDao : SourceStateDao {
        val rows = mutableMapOf<String, SourceStateEntity>()
        override fun observeAll(): Flow<List<SourceStateEntity>> = flowOf(rows.values.toList())
        override suspend fun get(sourceKey: String) = rows[sourceKey]
        override suspend fun upsert(state: SourceStateEntity) { rows[state.sourceKey] = state }
        override suspend fun updateCursor(sourceKey: String, cursor: String?) {
            rows[sourceKey]?.let { rows[sourceKey] = it.copy(cursor = cursor) }
        }
        override suspend fun delete(sourceKey: String) { rows.remove(sourceKey) }
        override suspend fun clear() { rows.clear() }
    }

    private class FakePreferences(initial: Preferences) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)
        override val data: Flow<Preferences> = state
        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences = transform(state.value).also { state.value = it }
    }

    /** Records what it was asked for and returns a canned report. */
    private class StubSource(
        override val id: SourceId,
        override val requiredPermissions: List<String> = emptyList(),
        private val report: (SyncScope, String?) -> SyncReport,
    ) : SearchSource {
        var lastScope: SyncScope? = null
        var lastCursor: String? = null
        var callCount = 0

        override suspend fun sync(
            scope: SyncScope,
            cursor: String?,
            writer: IndexWriter,
        ): SyncReport {
            callCount++
            lastScope = scope
            lastCursor = cursor
            return report(scope, cursor)
        }
    }

    private fun orchestrator(
        sources: Set<SearchSource>,
        dao: FakeSourceStateDao = FakeSourceStateDao(),
        writer: FakeIndexWriter = FakeIndexWriter(),
        enabled: Set<SourceId> = sources.map { it.id }.toSet(),
        grantedPermissions: Set<String> = emptySet(),
        time: FakeTimeSource = FakeTimeSource(now = 1_000_000L),
    ): Triple<SyncOrchestrator, FakeSourceStateDao, FakeIndexWriter> {
        val prefs = mutablePreferencesOf(
            androidx.datastore.preferences.core.stringSetPreferencesKey("enabled_sources")
                to enabled.map { it.key }.toSet(),
        )
        val settings = SettingsRepository(FakePreferences(prefs))
        val checker = object : SyncPermissionChecker {
            override fun isGranted(permission: String) = permission in grantedPermissions
        }
        return Triple(
            SyncOrchestrator(SourceRegistry(sources), writer, dao, settings, checker, time),
            dao,
            writer,
        )
    }

    // --- tests ---------------------------------------------------------------

    @Test
    fun `a source with no stored cursor is forced to a full pass`() = runTest {
        val source = StubSource(SourceId.GOOGLE_DRIVE) { scope, _ ->
            SyncReport(SourceId.GOOGLE_DRIVE, scope, cursor = "token-1", outcome = SyncOutcome.SUCCESS)
        }
        val (orchestrator, dao, _) = orchestrator(setOf(source))

        orchestrator.sync(requestedScope = SyncScope.DELTA)

        // A delta is meaningless without a cursor; asking for one anyway is
        // how a source silently indexes nothing.
        assertThat(source.lastScope).isEqualTo(SyncScope.FULL)
        assertThat(dao.rows[SourceId.GOOGLE_DRIVE.key]?.cursor).isEqualTo("token-1")
    }

    @Test
    fun `a stored cursor enables a delta pass`() = runTest {
        val source = StubSource(SourceId.GOOGLE_DRIVE) { scope, _ ->
            SyncReport(SourceId.GOOGLE_DRIVE, scope, cursor = "token-2", outcome = SyncOutcome.SUCCESS)
        }
        val dao = FakeSourceStateDao().apply {
            rows[SourceId.GOOGLE_DRIVE.key] =
                SourceStateEntity(SourceId.GOOGLE_DRIVE.key, cursor = "token-1")
        }
        val (orchestrator, _, _) = orchestrator(setOf(source), dao = dao)

        orchestrator.sync(requestedScope = SyncScope.DELTA)

        assertThat(source.lastScope).isEqualTo(SyncScope.DELTA)
        assertThat(source.lastCursor).isEqualTo("token-1")
    }

    @Test
    fun `an expired cursor is cleared so the next pass rebuilds`() = runTest {
        val source = StubSource(SourceId.GMAIL) { scope, _ ->
            SyncReport(SourceId.GMAIL, scope, outcome = SyncOutcome.CURSOR_EXPIRED)
        }
        val dao = FakeSourceStateDao().apply {
            rows[SourceId.GMAIL.key] = SourceStateEntity(SourceId.GMAIL.key, cursor = "old-history-id")
        }
        val (orchestrator, _, _) = orchestrator(setOf(source), dao = dao)

        orchestrator.sync(requestedScope = SyncScope.DELTA)

        // Retrying a token the server has rejected is the classic delta-sync
        // failure: it never recovers on its own.
        assertThat(dao.rows[SourceId.GMAIL.key]?.cursor).isNull()
    }

    @Test
    fun `a failed pass does not advance the cursor`() = runTest {
        val source = StubSource(SourceId.GOOGLE_DRIVE) { scope, _ ->
            SyncReport.failed(SourceId.GOOGLE_DRIVE, scope, "network down")
        }
        val dao = FakeSourceStateDao().apply {
            rows[SourceId.GOOGLE_DRIVE.key] =
                SourceStateEntity(SourceId.GOOGLE_DRIVE.key, cursor = "token-1")
        }
        val (orchestrator, _, _) = orchestrator(setOf(source), dao = dao)

        orchestrator.sync()

        // Advancing past changes that failed to apply would skip them forever.
        assertThat(dao.rows[SourceId.GOOGLE_DRIVE.key]?.cursor).isEqualTo("token-1")
        assertThat(dao.rows[SourceId.GOOGLE_DRIVE.key]?.consecutiveFailures).isEqualTo(1)
    }

    @Test
    fun `a server-advised backoff is persisted as an absolute instant`() = runTest {
        val time = FakeTimeSource(now = 1_000_000L)
        val source = StubSource(SourceId.GMAIL) { scope, _ ->
            SyncReport(
                SourceId.GMAIL, scope,
                outcome = SyncOutcome.RATE_LIMITED,
                retryAfterMillis = 60_000L,
            )
        }
        val (orchestrator, dao, _) = orchestrator(setOf(source), time = time)

        orchestrator.sync()

        assertThat(dao.rows[SourceId.GMAIL.key]?.retryNotBeforeMillis).isEqualTo(1_060_000L)
    }

    @Test
    fun `a source inside its backoff window is skipped without being called`() = runTest {
        val time = FakeTimeSource(now = 1_000_000L)
        val source = StubSource(SourceId.GMAIL) { scope, _ ->
            SyncReport(SourceId.GMAIL, scope, outcome = SyncOutcome.SUCCESS)
        }
        val dao = FakeSourceStateDao().apply {
            rows[SourceId.GMAIL.key] = SourceStateEntity(
                SourceId.GMAIL.key,
                cursor = "x",
                retryNotBeforeMillis = 2_000_000L,
            )
        }
        val (orchestrator, _, _) = orchestrator(setOf(source), dao = dao, time = time)

        val reports = orchestrator.sync()

        // The whole point of honouring Retry-After is not making the call.
        assertThat(source.callCount).isEqualTo(0)
        assertThat(reports.single().outcome).isEqualTo(SyncOutcome.SKIPPED)
    }

    @Test
    fun `backoff expiry lets the source run again`() = runTest {
        val time = FakeTimeSource(now = 3_000_000L)
        val source = StubSource(SourceId.GMAIL) { scope, _ ->
            SyncReport(SourceId.GMAIL, scope, outcome = SyncOutcome.SUCCESS)
        }
        val dao = FakeSourceStateDao().apply {
            rows[SourceId.GMAIL.key] = SourceStateEntity(
                SourceId.GMAIL.key, cursor = "x", retryNotBeforeMillis = 2_000_000L,
            )
        }
        val (orchestrator, _, _) = orchestrator(setOf(source), dao = dao, time = time)

        orchestrator.sync()

        assertThat(source.callCount).isEqualTo(1)
    }

    @Test
    fun `a disabled source has its data deleted, not merely hidden`() = runTest {
        val source = StubSource(SourceId.CONTACTS) { scope, _ ->
            SyncReport(SourceId.CONTACTS, scope, outcome = SyncOutcome.SUCCESS)
        }
        val dao = FakeSourceStateDao().apply {
            rows[SourceId.CONTACTS.key] = SourceStateEntity(SourceId.CONTACTS.key, cursor = "c")
        }
        val (orchestrator, _, writer) = orchestrator(
            setOf(source), dao = dao, enabled = emptySet(),
        )

        orchestrator.sync()

        // Switching a source off is a privacy control, so it must remove the
        // indexed content rather than stop showing it.
        assertThat(writer.cleared).contains(SourceId.CONTACTS)
        assertThat(dao.rows).doesNotContainKey(SourceId.CONTACTS.key)
        assertThat(source.callCount).isEqualTo(0)
    }

    @Test
    fun `a source missing its permission is skipped with a reason`() = runTest {
        val source = StubSource(
            SourceId.CONTACTS,
            requiredPermissions = listOf("android.permission.READ_CONTACTS"),
        ) { scope, _ -> SyncReport(SourceId.CONTACTS, scope, outcome = SyncOutcome.SUCCESS) }
        val (orchestrator, dao, _) = orchestrator(setOf(source), grantedPermissions = emptySet())

        val reports = orchestrator.sync()

        assertThat(source.callCount).isEqualTo(0)
        assertThat(reports.single().outcome).isEqualTo(SyncOutcome.SKIPPED)
        // The reason is surfaced verbatim in settings, so it must be recorded.
        assertThat(dao.rows[SourceId.CONTACTS.key]?.lastMessage).contains("permission")
    }

    @Test
    fun `a granted permission lets the source run`() = runTest {
        val source = StubSource(
            SourceId.CONTACTS,
            requiredPermissions = listOf("android.permission.READ_CONTACTS"),
        ) { scope, _ -> SyncReport(SourceId.CONTACTS, scope, outcome = SyncOutcome.SUCCESS) }
        val (orchestrator, _, _) = orchestrator(
            setOf(source),
            grantedPermissions = setOf("android.permission.READ_CONTACTS"),
        )

        orchestrator.sync()

        assertThat(source.callCount).isEqualTo(1)
    }

    @Test
    fun `a thrown exception becomes a failure report rather than killing the pass`() = runTest {
        val exploding = StubSource(SourceId.GOOGLE_DRIVE) { _, _ -> error("boom") }
        val healthy = StubSource(SourceId.GMAIL) { scope, _ ->
            SyncReport(SourceId.GMAIL, scope, documentsWritten = 3, outcome = SyncOutcome.SUCCESS)
        }
        val (orchestrator, _, _) = orchestrator(setOf(exploding, healthy))

        val reports = orchestrator.sync()

        // One broken connector must not stop every other source syncing.
        assertThat(reports).hasSize(2)
        assertThat(reports.first { it.sourceId == SourceId.GOOGLE_DRIVE }.outcome)
            .isEqualTo(SyncOutcome.FAILED)
        assertThat(reports.first { it.sourceId == SourceId.GMAIL }.outcome)
            .isEqualTo(SyncOutcome.SUCCESS)
        assertThat(healthy.callCount).isEqualTo(1)
    }

    @Test
    fun `the index is flushed once per pass and only when something changed`() = runTest {
        val writing = StubSource(SourceId.GMAIL) { scope, _ ->
            SyncReport(SourceId.GMAIL, scope, documentsWritten = 5, outcome = SyncOutcome.SUCCESS)
        }
        val (orchestrator, _, writer) = orchestrator(setOf(writing))
        orchestrator.sync()
        assertThat(writer.flushes).isEqualTo(1)

        val idle = StubSource(SourceId.GMAIL) { scope, _ ->
            SyncReport(SourceId.GMAIL, scope, documentsWritten = 0, outcome = SyncOutcome.SUCCESS)
        }
        val (orchestrator2, _, writer2) = orchestrator(setOf(idle))
        orchestrator2.sync()
        // An fsync for nothing is pure battery cost.
        assertThat(writer2.flushes).isEqualTo(0)
    }

    @Test
    fun `targets restrict which sources run`() = runTest {
        val drive = StubSource(SourceId.GOOGLE_DRIVE) { s, _ ->
            SyncReport(SourceId.GOOGLE_DRIVE, s, outcome = SyncOutcome.SUCCESS)
        }
        val gmail = StubSource(SourceId.GMAIL) { s, _ ->
            SyncReport(SourceId.GMAIL, s, outcome = SyncOutcome.SUCCESS)
        }
        val (orchestrator, _, _) = orchestrator(setOf(drive, gmail))

        orchestrator.sync(targets = setOf(SourceId.GMAIL))

        assertThat(gmail.callCount).isEqualTo(1)
        assertThat(drive.callCount).isEqualTo(0)
    }

    @Test
    fun `wipe clears the index and all bookkeeping`() = runTest {
        val dao = FakeSourceStateDao().apply {
            rows[SourceId.GMAIL.key] = SourceStateEntity(SourceId.GMAIL.key, cursor = "x")
        }
        val (orchestrator, _, writer) = orchestrator(emptySet(), dao = dao)

        orchestrator.wipeEverything()

        assertThat(writer.cleared).containsAtLeastElementsIn(SourceId.indexed)
        assertThat(dao.rows).isEmpty()
    }

    @Test
    fun `a successful pass records the document count and clears failures`() = runTest {
        val writer = FakeIndexWriter().apply { counts[SourceId.GMAIL] = 42 }
        val source = StubSource(SourceId.GMAIL) { scope, _ ->
            SyncReport(SourceId.GMAIL, scope, documentsWritten = 42, cursor = "h2", outcome = SyncOutcome.SUCCESS)
        }
        val dao = FakeSourceStateDao().apply {
            rows[SourceId.GMAIL.key] = SourceStateEntity(
                SourceId.GMAIL.key, cursor = "h1", consecutiveFailures = 4,
            )
        }
        val (orchestrator, _, _) = orchestrator(setOf(source), dao = dao, writer = writer)

        orchestrator.sync()

        val row = dao.rows[SourceId.GMAIL.key]!!
        assertThat(row.documentCount).isEqualTo(42)
        assertThat(row.consecutiveFailures).isEqualTo(0)
        assertThat(row.cursor).isEqualTo("h2")
        assertThat(row.retryNotBeforeMillis).isEqualTo(0L)
    }
}
