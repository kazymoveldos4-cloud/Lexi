package kz.lexi.data.repository.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.*
import java.security.KeyStore
import java.util.UUID
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kz.lexi.data.network.auth.Tokens

class AndroidBootClock(context: Context) : BootClock {
    // A process cannot span a reboot. An unavailable counter disables offline access.
    private val boot = try {
        android.provider.Settings.Global.getInt(context.contentResolver,
            android.provider.Settings.Global.BOOT_COUNT, -1)
    } catch (_: SecurityException) { -1 }

    override fun sample() = if (boot < 0) null else BootTime(boot, android.os.SystemClock.elapsedRealtime())
}

class AndroidSessionVault(context: Context, private val project: String,
    private val alias: String = "lexi-session-v1",
) : SessionVault {
    init { require(alias.matches(Regex("lexi-[a-z0-9-]+"))) }
    private val file = AtomicFile(File(context.applicationContext.noBackupFilesDir, alias))
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun generate(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    override suspend fun read(): SavedSession? = withContext(Dispatchers.IO) {
        val encrypted = try { file.readFully() } catch (_: FileNotFoundException) { return@withContext null }
        require(encrypted.size in 29..140000)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, store().getKey(alias, null), GCMParameterSpec(128, encrypted, 0, 12))
        cipher.updateAAD(project.toByteArray())
        val bytes = cipher.doFinal(encrypted, 12, encrypted.size - 12)
        try {
            DataInputStream(bytes.inputStream()).use {
                val owner = UUID(it.readLong(), it.readLong())
                val tokens = Tokens(it.readUTF(), it.readUTF(), it.readLong(), owner)
                val verifiedAt = it.readLong()
                // Legacy vaults must obtain a new online verification first.
                val anchor = if (it.available() == 0) null else {
                    require(it.readInt() == 2)
                    BootTime(it.readInt(), it.readLong())
                }
                val epoch = if (it.available() == 0) UUID.randomUUID() else UUID(it.readLong(), it.readLong())
                val session = SavedSession(tokens, verifiedAt, anchor, epoch)
                require(it.available() == 0)
                session
            }
        } finally { bytes.fill(0) }
    }

    override suspend fun write(value: SavedSession) = withContext(Dispatchers.IO) {
        val key = store().getKey(alias, null) ?: generate()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        require(cipher.iv.size == 12)
        cipher.updateAAD(project.toByteArray())
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use {
            val tokens = value.tokens
            it.writeLong(tokens.owner.mostSignificantBits)
            it.writeLong(tokens.owner.leastSignificantBits)
            it.writeUTF(tokens.access)
            it.writeUTF(tokens.refresh)
            it.writeLong(tokens.expiresAt)
            it.writeLong(value.verifiedAt)
            value.anchor?.let { anchor ->
                it.writeInt(2)
                it.writeInt(anchor.boot)
                it.writeLong(anchor.millis)
                it.writeLong(value.epoch.mostSignificantBits)
                it.writeLong(value.epoch.leastSignificantBits)
            }
        }
        val bytes = output.toByteArray()
        val sealed = try { cipher.iv + cipher.doFinal(bytes) } finally { bytes.fill(0) }
        val stream = file.startWrite()
        try {
            stream.write(sealed)
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        check(file.readFully().contentEquals(sealed))
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        try { store().deleteEntry(alias) } finally { file.delete() }
        check(!file.baseFile.exists())
    }
}
