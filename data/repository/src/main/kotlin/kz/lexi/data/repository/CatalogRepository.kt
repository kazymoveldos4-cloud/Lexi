package kz.lexi.data.repository

import java.util.UUID
import kotlinx.coroutines.flow.flow
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.local.LocalStorage

class CatalogRepository(private val scope: RepositoryScope, private val local: LocalStorage) {
    fun observe(owner: UUID) = flow<AppResult<List<VocabularyRecord>>> {
        val key = scope.capture(owner)
        if (key == null) emit(AppResult.Failure(AuthenticationError.UNAUTHORIZED))
        else scope.observe(key, local::catalog).collect { emit(it) }
    }

    suspend fun add(owner: UUID, rows: List<Word>) = scope.edit(owner) { local.importCatalog(it, rows) }
}
