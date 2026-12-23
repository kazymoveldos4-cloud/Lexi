package kz.lexi.app

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kz.lexi.data.network.auth.Tokens
import kz.lexi.data.repository.auth.*
import org.junit.Assert.*
import org.junit.Test

class SessionVaultTest {
    @Test fun encryptedRoundTripAndTampering() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "lexi-test-" + UUID.randomUUID()
        val vault = AndroidSessionVault(context, "local", name)
        val file = File(context.noBackupFilesDir, name)
        val session = SavedSession(Tokens("test-access", "test-refresh", 1000, UUID.randomUUID()), 500, checkNotNull(AndroidBootClock(context).sample()))
        try {
            vault.write(session)
            val bytes = file.readBytes()
            assertFalse(bytes.decodeToString().contains("test-refresh"))
            vault.write(session)
            assertFalse(bytes.contentEquals(file.readBytes()))
            val keys = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            assertTrue(keys.containsAlias(name))
            assertNull(keys.getKey(name, null).encoded)
            val reopened = AndroidSessionVault(context, "local", name)
            val restored = checkNotNull(reopened.read())
            assertEquals(session.tokens.owner, restored.tokens.owner)
            assertTrue(session.tokens.access == restored.tokens.access)
            assertTrue(session.tokens.refresh == restored.tokens.refresh)
            assertEquals(session.tokens.expiresAt, restored.tokens.expiresAt)
            assertEquals(session.verifiedAt, restored.verifiedAt)
            assertEquals(session.anchor, restored.anchor)
            val wrongProject = AndroidSessionVault(context, "other", name)
            assertTrue(runCatching { wrongProject.read() }.isFailure)
            file.writeBytes(bytes.copyOf(bytes.size - 1))
            assertTrue(runCatching { vault.read() }.isFailure)
        } finally {
            vault.clear()
        }
        assertNull(vault.read())
        val keys = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertFalse(keys.containsAlias(name))
    }
}
