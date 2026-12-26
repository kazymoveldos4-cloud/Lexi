package kz.lexi.data.database

import androidx.room.withTransaction
import java.time.Instant
import java.util.UUID
import kz.lexi.data.database.entity.*

data class ExerciseSnapshot(val session: ExerciseSessionEntity, val questions: List<ExerciseQuestionEntity>,
    val attempts: List<ExerciseAttemptEntity>, val earnedXp: Long = 0) {
    val current get() = questions.firstOrNull { it.status != "done" }
}

/** The supplied review writer participates in the same Room transaction. A rejected review throws. */
class ExerciseStore(private val db: LexiDatabase) {
    private val dao = db.exerciseDao()
    suspend fun active(owner: UUID, epoch: String) = dao.active(owner,epoch)
    suspend fun draft(owner: UUID, epoch: String, question: UUID, value: String) =
        dao.draft(owner,epoch,question,value)
    suspend fun read(owner: UUID, id: UUID, epoch: String): ExerciseSnapshot? = db.withTransaction {
        dao.session(owner, id, epoch)?.let { ExerciseSnapshot(it, dao.questions(owner,id), dao.attempts(owner,id), dao.earnedXp(owner,id)) }
    }
    suspend fun create(row: ExerciseSessionEntity, questions: List<ExerciseQuestionEntity>) = db.withTransaction {
        if (dao.session(row.userId,row.id,row.epoch) == null) {
            require(questions.isNotEmpty() && questions.all { it.userId == row.userId && it.sessionId == row.id })
            dao.insert(row)
            dao.insertQuestions(questions)
        }
    }
    suspend fun answer(owner: UUID, id: UUID, epoch: String, question: UUID, ordinal: Int,
        input: String, correct: Boolean, at: Instant, valid: () -> Boolean,
        writeReview: suspend (UUID, UUID) -> Unit) = db.withTransaction {
        check(valid())
        val snapshot = checkNotNull(read(owner,id,epoch))
        val event = UUID.nameUUIDFromBytes("lexi/attempt/$owner/$question/$ordinal".toByteArray())
        val previous = snapshot.attempts.filter { it.questionId == question }
        if (previous.any { it.id == event }) return@withTransaction
        val q = checkNotNull(snapshot.current)
        require(q.id == question && previous.size == ordinal && (ordinal == 0 || !previous.last().correct))
        val due = db.wordProgressDao().getProgress(owner,q.wordId)?.nextReviewAt
        val reviewedWords = snapshot.questions.filter { previousQuestion ->
            snapshot.attempts.any { it.questionId == previousQuestion.id && it.reviewId != null }
        }.map { it.wordId }.toSet()
        val review = if (q.wordId !in reviewedWords && ordinal == 0 && snapshot.session.learningSessionId != null && (due == null || due <= at)) {
            writeReview(q.wordId,event)
            val receipt = checkNotNull(db.reviewHistoryDao().event(owner,event))
            require(receipt.wordId == q.wordId && receipt.sessionId == snapshot.session.learningSessionId)
            event
        } else null
        dao.insert(ExerciseAttemptEntity(event,owner,question,ordinal,input,q.expected,correct,at.toEpochMilli(),review))
        dao.update(owner,question,"answered",input)
        check(valid())
    }
    suspend fun advance(owner: UUID, id: UUID, epoch: String, question: UUID, at: Long,
        valid: () -> Boolean, finish: suspend () -> Unit) = db.withTransaction {
        check(valid())
        val snapshot = checkNotNull(read(owner,id,epoch))
        if (snapshot.current?.id != question) return@withTransaction
        require(snapshot.current?.status == "answered")
        dao.update(owner,question,"done","")
        if (snapshot.questions.last().id == question) {
            finish()
            dao.finish(owner,id,at)
        }
        check(valid())
    }
}
