package com.ardyn.alphashift

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM encrypted SharedPreferences backed by an Android Keystore key.
 * On first access, legacy plaintext preferences are copied and verified in the
 * encrypted file before the old XML preference file is cleared.
 */
class SecurePreferences private constructor(
    context: Context,
    private val preferenceName: String
) : SharedPreferences {
    private val appContext = context.applicationContext
    private val lock = Any()
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<SharedPreferences.OnSharedPreferenceChangeListener>()
    private val atomicFile: AtomicFile
    private val keyAlias: String = "alpha_prefs_" + MessageDigest.getInstance("SHA-256")
        .digest(preferenceName.toByteArray(Charsets.UTF_8))
        .take(12).joinToString("") { "%02x".format(it) }

    @Volatile
    private var values: MutableMap<String, Any>

    init {
        val directory = File(appContext.noBackupFilesDir, "alpha_secure_preferences")
        check(directory.exists() || directory.mkdirs()) { "پوشه امن اطلاعات ساخته نشد." }
        atomicFile = AtomicFile(File(directory, "$preferenceName.bin"))
        values = loadOrMigrate()
    }

    override fun getAll(): MutableMap<String, *> = synchronized(lock) { deepCopy(values) }
    override fun getString(key: String, defValue: String?): String? = synchronized(lock) { values[key] as? String ?: defValue }
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
        synchronized(lock) { ((values[key] as? Set<*>)?.filterIsInstance<String>()?.toSet() ?: defValues)?.toMutableSet() }
    override fun getInt(key: String, defValue: Int): Int = synchronized(lock) { values[key] as? Int ?: defValue }
    override fun getLong(key: String, defValue: Long): Long = synchronized(lock) { values[key] as? Long ?: defValue }
    override fun getFloat(key: String, defValue: Float): Float = synchronized(lock) { values[key] as? Float ?: defValue }
    override fun getBoolean(key: String, defValue: Boolean): Boolean = synchronized(lock) { values[key] as? Boolean ?: defValue }
    override fun contains(key: String): Boolean = synchronized(lock) { values.containsKey(key) }
    override fun edit(): SharedPreferences.Editor = SecureEditor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners.add(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners.remove(listener)
    }

    private fun loadOrMigrate(): MutableMap<String, Any> = synchronized(lock) {
        val legacy = appContext.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
        if (atomicFile.baseFile.exists()) {
            val encryptedValues = decrypt(atomicFile.openRead().use { it.readBytes() })
            clearLegacyAfterVerifiedMigration(legacy, encryptedValues)
            return@synchronized encryptedValues
        }
        val legacyValues = legacy.all
        val unsupportedKeys = legacyValues.filterValues { normalizeValue(it) == null }.keys
        check(unsupportedKeys.isEmpty()) {
            "مهاجرت امن متوقف شد؛ نوع داده پشتیبانی‌نشده در کلیدهای: ${unsupportedKeys.joinToString()} . اطلاعات قدیمی حفظ شده‌اند."
        }
        val oldValues = legacyValues.mapValues { (_, value) ->
            checkNotNull(normalizeValue(value))
        }.toMutableMap()
        persist(oldValues)
        val persistedValues = decrypt(atomicFile.openRead().use { it.readBytes() })
        check(persistedValues == oldValues) {
            "تطبیق نسخه رمزنگاری‌شده پس از ذخیره‌سازی ناموفق بود؛ اطلاعات قدیمی حفظ شدند."
        }
        clearLegacyAfterVerifiedMigration(legacy, persistedValues)
        persistedValues
    }

    /**
     * Retry cleanup after an interrupted migration. Never delete legacy data
     * unless it exactly matches the already-persisted encrypted snapshot.
     */
    private fun clearLegacyAfterVerifiedMigration(
        legacy: SharedPreferences,
        encryptedValues: Map<String, Any>
    ) {
        val legacyValues = legacy.all
        if (legacyValues.isEmpty()) return

        val unsupportedKeys = legacyValues.filterValues { normalizeValue(it) == null }.keys
        check(unsupportedKeys.isEmpty()) {
            "پاک‌سازی نسخه قدیمی متوقف شد؛ نوع داده پشتیبانی‌نشده در کلیدهای: ${unsupportedKeys.joinToString()} . اطلاعات قدیمی حفظ شده‌اند."
        }
        val normalizedLegacy = legacyValues.mapValues { (_, value) ->
            checkNotNull(normalizeValue(value))
        }
        check(normalizedLegacy == encryptedValues) {
            "اطلاعات قدیمی با نسخه رمزنگاری‌شده یکسان نیستند؛ برای جلوگیری از حذف داده، فایل قدیمی حفظ شد."
        }
        check(legacy.edit().clear().commit()) {
            "پاک‌سازی نسخه قدیمی پس از رمزنگاری انجام نشد؛ در اجرای بعدی دوباره تلاش خواهد شد."
        }
    }

    private fun normalizeValue(value: Any?): Any? = when (value) {
        is String, is Boolean, is Int, is Long, is Float -> value
        is Set<*> -> value.filterIsInstance<String>().toSet()
        else -> null
    }

    private fun deepCopy(source: Map<String, Any>): MutableMap<String, Any> =
        source.mapValues { (_, value) -> if (value is Set<*>) value.toSet() else value }.toMutableMap()

    private fun encode(source: Map<String, Any>): ByteArray {
        val root = JSONObject()
        source.forEach { (key, value) ->
            val item = JSONObject()
            when (value) {
                is String -> item.put("type", "string").put("value", value)
                is Boolean -> item.put("type", "boolean").put("value", value)
                is Int -> item.put("type", "int").put("value", value)
                is Long -> item.put("type", "long").put("value", value)
                is Float -> item.put("type", "float").put("value", value.toDouble())
                is Set<*> -> item.put("type", "set").put("value", JSONArray(value.filterIsInstance<String>()))
                else -> error("نوع داده پشتیبانی‌نشده است.")
            }
            root.put(key, item)
        }
        return root.toString().toByteArray(Charsets.UTF_8)
    }

    private fun decode(bytes: ByteArray): MutableMap<String, Any> {
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        val result = mutableMapOf<String, Any>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val item = root.getJSONObject(key)
            val value: Any = when (item.getString("type")) {
                "string" -> item.getString("value")
                "boolean" -> item.getBoolean("value")
                "int" -> item.getInt("value")
                "long" -> item.getLong("value")
                "float" -> item.getDouble("value").toFloat()
                "set" -> {
                    val array = item.getJSONArray("value")
                    (0 until array.length()).map { array.getString(it) }.toSet()
                }
                else -> error("نوع داده رمزنگاری‌شده ناشناخته است.")
            }
            result[key] = value
        }
        return result
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(preferenceName.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(plain)
        val magic = "ASPF1".toByteArray(Charsets.US_ASCII)
        return magic + byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + encrypted
    }

    private fun decrypt(blob: ByteArray): MutableMap<String, Any> {
        val magic = "ASPF1".toByteArray(Charsets.US_ASCII)
        require(blob.size > magic.size + 1 && blob.copyOfRange(0, magic.size).contentEquals(magic)) {
            "ساختار اطلاعات رمزنگاری‌شده معتبر نیست."
        }
        val ivLength = blob[magic.size].toInt() and 0xff
        require(ivLength in 12..16 && blob.size > magic.size + 1 + ivLength)
        val ivStart = magic.size + 1
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, blob.copyOfRange(ivStart, ivStart + ivLength)))
        cipher.updateAAD(preferenceName.toByteArray(Charsets.UTF_8))
        return decode(cipher.doFinal(blob.copyOfRange(ivStart + ivLength, blob.size)))
    }

    private fun persist(source: Map<String, Any>) {
        val encrypted = encrypt(encode(source))
        var stream: java.io.FileOutputStream? = null
        try {
            stream = atomicFile.startWrite()
            stream.write(encrypted)
            stream.fd.sync()
            atomicFile.finishWrite(stream)
        } catch (error: Exception) {
            if (stream != null) atomicFile.failWrite(stream)
            throw error
        }
    }

    private inner class SecureEditor : SharedPreferences.Editor {
        private val updates = mutableMapOf<String, Any?>()
        private val removals = mutableSetOf<String>()
        private var clearRequested = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor =
            putValue(key, value)
        override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor =
            putValue(key, values?.toSet())
        override fun putInt(key: String, value: Int): SharedPreferences.Editor = putValue(key, value)
        override fun putLong(key: String, value: Long): SharedPreferences.Editor = putValue(key, value)
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = putValue(key, value)
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = putValue(key, value)
        override fun remove(key: String): SharedPreferences.Editor {
            updates.remove(key); removals.add(key); return this
        }
        override fun clear(): SharedPreferences.Editor {
            clearRequested = true; updates.clear(); removals.clear(); return this
        }
        private fun putValue(key: String, value: Any?): SharedPreferences.Editor {
            if (value == null) return remove(key)
            updates[key] = normalizeValue(value)
            removals.remove(key)
            return this
        }
        override fun commit(): Boolean = try {
            val changed = synchronized(lock) {
                val next = if (clearRequested) mutableMapOf() else deepCopy(values)
                removals.forEach { next.remove(it) }
                updates.forEach { (key, value) -> if (value != null) next[key] = value }
                val keys = (values.keys + next.keys).filter { values[it] != next[it] }.toSet()
                persist(next)
                values = next
                keys
            }
            changed.forEach { key -> listeners.forEach { it.onSharedPreferenceChanged(this@SecurePreferences, key) } }
            true
        } catch (_: Exception) { false }

        override fun apply() { check(commit()) { "ذخیره امن اطلاعات انجام نشد." } }
    }

    companion object {
        private val instances = mutableMapOf<String, SecurePreferences>()
        fun get(context: Context, name: String): SharedPreferences = synchronized(instances) {
            instances[name] ?: SecurePreferences(context.applicationContext, name).also { instances[name] = it }
        }
    }
}
