package kz.lexi.app.navigation

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import java.util.UUID
import kotlinx.coroutines.flow.*
import kz.lexi.core.designsystem.*

internal class MascotPreferences(private val store: DataStore<Preferences>) {
    private fun key(owner: UUID) = stringPreferencesKey("companion_v4_$owner")

    fun observe(owner: UUID): Flow<MascotChoice> = store.data.map { prefs ->
        val parts = prefs[key(owner)]?.split('/')
        MascotChoice(
            MascotType.entries.firstOrNull { it.name == parts?.getOrNull(0) } ?: MascotType.Ocean,
            MascotTheme.entries.firstOrNull { it.name == parts?.getOrNull(1) } ?: MascotTheme.System,
        )
    }.distinctUntilChanged()

    suspend fun save(session: ScreenSession, choice: MascotChoice): Boolean {
        if (!session.valid()) return false
        store.edit {
            if (session.valid()) it[key(session.key.owner)] = "${choice.type.name}/${choice.theme.name}"
        }
        return session.valid()
    }
}
