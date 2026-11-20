package ar.com.dimensiontech.gestion.data.offline

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import ar.com.dimensiontech.gestion.data.session.TokenStore
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Entity(tableName = "offline_snapshots", primaryKeys = ["scopeKey", "resourceKey"])
data class OfflineSnapshotEntity(
    val scopeKey: String,
    val resourceKey: String,
    val ciphertext: String,
    val iv: String,
    val fetchedAt: Long,
    val expiresAt: Long
)

@Entity(tableName = "offline_drafts", primaryKeys = ["scopeKey", "draftType"])
data class OfflineDraftEntity(
    val scopeKey: String,
    val draftType: String,
    val ciphertext: String,
    val iv: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Dao
interface OfflineDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSnapshot(snapshot: OfflineSnapshotEntity)

    @Query("SELECT * FROM offline_snapshots WHERE scopeKey = :scopeKey AND resourceKey = :resourceKey AND expiresAt > :now LIMIT 1")
    suspend fun findSnapshot(scopeKey: String, resourceKey: String, now: Long): OfflineSnapshotEntity?

    @Query("DELETE FROM offline_snapshots WHERE expiresAt <= :now")
    suspend fun deleteExpiredSnapshots(now: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDraft(draft: OfflineDraftEntity)

    @Query("SELECT * FROM offline_drafts WHERE scopeKey = :scopeKey AND draftType = :draftType LIMIT 1")
    suspend fun findDraft(scopeKey: String, draftType: String): OfflineDraftEntity?

    @Query("DELETE FROM offline_drafts WHERE scopeKey = :scopeKey AND draftType = :draftType")
    suspend fun deleteDraft(scopeKey: String, draftType: String)
}

@Database(
    entities = [OfflineSnapshotEntity::class, OfflineDraftEntity::class],
    version = 1,
    exportSchema = false
)
abstract class OfflineDatabase : RoomDatabase() {
    abstract fun offlineDao(): OfflineDao

    companion object {
        @Volatile private var instance: OfflineDatabase? = null

        fun get(context: Context): OfflineDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                OfflineDatabase::class.java,
                "dimension-tech-offline.db"
            ).build().also { instance = it }
        }
    }
}

/** AES-GCM payload encryption. The installation key never leaves Android Keystore. */
class OfflinePayloadCipher {
    data class Encrypted(val ciphertext: String, val iv: String)

    fun encrypt(value: String): Encrypted {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val bytes = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Encrypted(
            Base64.encodeToString(bytes, Base64.NO_WRAP),
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        )
    }

    fun decrypt(ciphertext: String, iv: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(GCM_TAG_BITS, Base64.decode(iv, Base64.NO_WRAP))
        )
        return String(cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "dimension-tech-offline-data-key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}

class OfflineStore private constructor(context: Context) {
    private val dao = OfflineDatabase.get(context).offlineDao()
    private val cipher = OfflinePayloadCipher()

    suspend fun putSnapshot(scopeKey: String, resourceKey: String, json: String) {
        require(OfflinePolicy.canCacheRead(resourceKey)) { "Recurso no habilitado para caché offline." }
        val encrypted = cipher.encrypt(json)
        val now = System.currentTimeMillis()
        dao.saveSnapshot(
            OfflineSnapshotEntity(
                scopeKey, resourceKey, encrypted.ciphertext, encrypted.iv,
                now, now + SNAPSHOT_TTL_MILLIS
            )
        )
    }

    suspend fun getSnapshot(scopeKey: String, resourceKey: String): String? {
        require(OfflinePolicy.canCacheRead(resourceKey)) { "Recurso no habilitado para caché offline." }
        val row = dao.findSnapshot(scopeKey, resourceKey, System.currentTimeMillis()) ?: return null
        return try {
            cipher.decrypt(row.ciphertext, row.iv)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveDraft(scopeKey: String, draftType: String, json: String) {
        require(OfflinePolicy.canSaveDraft(draftType)) { "Tipo de borrador no habilitado sin conexión." }
        val previous = dao.findDraft(scopeKey, draftType)
        val encrypted = cipher.encrypt(json)
        val now = System.currentTimeMillis()
        dao.saveDraft(
            OfflineDraftEntity(
                scopeKey, draftType, encrypted.ciphertext, encrypted.iv,
                previous?.createdAt ?: now, now
            )
        )
    }

    suspend fun readDraft(scopeKey: String, draftType: String): String? {
        require(OfflinePolicy.canSaveDraft(draftType)) { "Tipo de borrador no habilitado sin conexión." }
        val row = dao.findDraft(scopeKey, draftType) ?: return null
        return try {
            cipher.decrypt(row.ciphertext, row.iv)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun deleteDraft(scopeKey: String, draftType: String) {
        require(OfflinePolicy.canSaveDraft(draftType)) { "Tipo de borrador no habilitado sin conexión." }
        dao.deleteDraft(scopeKey, draftType)
    }

    companion object {
        private const val SNAPSHOT_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000

        fun get(context: Context): OfflineStore = OfflineStore(context.applicationContext)

        /** User scope is a one-way digest of the active token; branch data is additionally isolated. */
        fun scopeKey(context: Context, branchId: String = "global"): String {
            val token = TokenStore(context.applicationContext).read() ?: return "signed-out:$branchId"
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(token.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            return "$digest:$branchId"
        }
    }
}
