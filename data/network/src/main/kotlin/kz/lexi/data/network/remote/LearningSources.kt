package kz.lexi.data.network.remote

import java.time.Instant
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*

class SessionRemoteSource(private val client: RemoteClient) {
    suspend fun changes(owner: UUID, after: Long = 0, limit: Int = 50) =
        client.run(owner) { sessionPage(after, limit) }

    suspend fun get(owner: UUID, id: UUID) = client.run(owner) {
        request {
            api.readSession(bearer, filter() + mapOf("select" to SESSION_FIELDS, "id" to "eq.$id"))
        }.oneOrNull()?.row(owner)?.also { if (it.value.id != id) invalid() }
    }

    suspend fun create(session: LearningSession) = client.run(session.userId) {
        if (session.endedAt != null || session.meta.deletedAt != null) fail(SyncError.REJECTED)
        val body = CreateSession(owner.toString(), session.id.toString(), session.language.code,
            session.startedAt.micros().toString())
        request {
            api.createSession(bearer, mapOf("select" to SESSION_FIELDS), body)
        }.written().row(owner).checked().also {
            if (it.value.id != session.id || it.value.endedAt != null) invalid()
        }
    }

    suspend fun finish(owner: UUID, id: UUID, at: Instant) = client.run(owner) {
        requireRpc("finish_session")
        val end = at.micros()
        request { api.finish(bearer, FinishSession(id.toString(), end.toString())) }.row(owner).checked().also {
            if (it.value.id != id || it.value.endedAt != end) invalid()
        }
    }
}

class ReviewRemoteSource(private val client: RemoteClient) {
    suspend fun changes(owner: UUID, after: Long = 0, limit: Int = 50) =
        client.run(owner) { reviewPage(after, limit) }

    suspend fun event(owner: UUID, id: UUID) = client.run(owner) {
        request {
            api.readReview(bearer, filter() + mapOf("select" to REVIEW_FIELDS, "id" to "eq.$id"))
        }.oneOrNull()?.row(owner)?.also { if (it.value.id != id) invalid() }
    }

    // Persist the original history and expected server revision together for retries.
    suspend fun commit(event: ReviewHistory, expected: Long) = client.run(event.userId) {
        if (expected < 0 || event.meta.deletedAt != null) fail(SyncError.REJECTED)
        requireRpc("commit_review")
        val instant = event.reviewedAt.micros()
        val body = CommitReview(event.id.toString(), event.wordId.toString(), event.sessionId.toString(),
            event.rating.name, instant.toString(), expected)
        val result = request { api.commit(bearer, body) }
        val history = result.history.row(owner).checked()
        val progress = result.progress.row(owner).checked(expected)
        val saved = history.value
        if (saved.id != event.id || saved.sessionId != event.sessionId || saved.wordId != event.wordId ||
            saved.rating != event.rating || saved.reviewedAt != instant ||
            progress.value.wordId != event.wordId || history.revision <= progress.revision) invalid()
        ReviewReceipt(history, progress)
    }
}
