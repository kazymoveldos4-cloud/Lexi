package kz.lexi.data.repository.sync

import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kz.lexi.core.common.*
import kz.lexi.data.network.remote.*
import kz.lexi.data.repository.RepositoryScope

/** The last state that this device and the cloud agreed on. */
data class PreferenceBase(val value: LearningProfile, val revision: Long)

data class LocalPreferences(val value: LearningProfile?, val base: PreferenceBase?)

/** Device storage of the preferences. The value is null until onboarding has been completed. */
interface PreferenceStore {
    fun observe(owner: UUID): Flow<LocalPreferences>
    suspend fun load(owner: UUID): LocalPreferences

    /**
     * Atomically stores [next] as both the value and the base.
     * Returns false and changes nothing if the value is no longer [seen] or cannot be represented.
     */
    suspend fun commit(owner: UUID, seen: LearningProfile?, next: PreferenceBase): Boolean
}

/** A field changed only in the cloud comes from the cloud. A field edited on this device keeps the edit. */
internal fun merge(base: LearningProfile, local: LearningProfile, remote: LearningProfile): LearningProfile {
    fun <T> pick(field: (LearningProfile) -> T): T =
        if (field(local) == field(base)) field(remote) else field(local)
    return LearningProfile(pick { it.mascot }, pick { it.theme }, pick { it.language }, pick { it.level },
        pick { it.goals }, pick { it.interests }, pick { it.minutes })
}

class PreferenceSync internal constructor(
    private val scope: RepositoryScope,
    private val store: PreferenceStore,
    private val own: suspend (UUID) -> AppResult<RemoteRow<LearningProfile>?>,
    private val create: suspend (UUID, LearningProfile) -> AppResult<RemoteRow<LearningProfile>>,
    private val update: suspend (UUID, LearningProfile, Long) -> AppResult<RemoteRow<LearningProfile>>,
) {
    constructor(scope: RepositoryScope, store: PreferenceStore, remote: PreferenceRemoteSource) :
        this(scope, store, remote::own, remote::create, remote::update)

    fun observe(owner: UUID) = store.observe(owner)

    suspend fun sync(owner: UUID): AppResult<Unit> {
        val key = scope.capture(owner) ?: return AppResult.Failure(AuthenticationError.UNAUTHORIZED)
        return scope.run(key) { id ->
            var result: AppResult<Unit> = AppResult.Failure(SyncError.CONFLICT)
            // Another device or a local edit may intervene. Start again from fresh copies of both sides.
            for (attempt in 1..3) {
                result = exchange(id)
                if (result != AppResult.Failure(SyncError.CONFLICT)) break
            }
            result
        }
    }

    private suspend fun exchange(owner: UUID): AppResult<Unit> {
        val cloud = when (val reply = own(owner)) {
            is AppResult.Failure -> return reply
            is AppResult.Success -> reply.value
        }
        val (local, base) = store.load(owner)
        if (cloud != null && cloud.serverMeta.deletedAt != null) return AppResult.Failure(SyncError.REJECTED)
        if (cloud == null) {
            // Defaults of an unfinished onboarding are never published.
            if (local == null) return AppResult.Success(Unit)
            return publish(owner, local, create(owner, local))
        }
        // Without a common base nothing proves that this device is newer, so the account wins.
        val target = if (local == null || base == null) cloud.value else merge(base.value, local, cloud.value)
        if (target != cloud.value) return publish(owner, local, update(owner, target, cloud.revision))
        if (local == cloud.value && base?.revision == cloud.revision) return AppResult.Success(Unit)
        return accept(owner, local, cloud)
    }

    private suspend fun publish(
        owner: UUID, seen: LearningProfile?, reply: AppResult<RemoteRow<LearningProfile>>,
    ) = when (reply) {
        is AppResult.Failure -> reply
        is AppResult.Success -> accept(owner, seen, reply.value)
    }

    private suspend fun accept(owner: UUID, seen: LearningProfile?, row: RemoteRow<LearningProfile>): AppResult<Unit> =
        if (store.commit(owner, seen, PreferenceBase(row.value, row.revision))) AppResult.Success(Unit)
        else AppResult.Failure(SyncError.CONFLICT)
}
