package com.ardyn.alphashift.backup

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Versioned, authenticated backups for the current SharedPreferences-based data model.
 * Local copies are protected by an Android Keystore AES key. Portable cloud copies
 * use a user-held passphrase, so they can be restored on a different Android device.
 */
object BackupManager {
    private const val SCHEMA = 1
    private const val LOCAL_ALIAS = "alpha_shift_local_backup_v1"
    private const val LOCAL_MAGIC = "ALPHALOC1"
    private const val CLOUD_MAGIC = "ALPHACLD1"
    private const val KDF_ITERATIONS = 210_000
    private const val MAX_BACKUP_BYTES = 20 * 1024 * 1024
    private val includedPreferences = listOf(
        "alpha_shift_local_data",
        "alpha_shift_workplaces",
        "alpha_shift_onboarding",
        "alpha_security"
    )

    data class LocalBackupInfo(val file: File, val modifiedAt: Long, val size: Long)

    fun latestLocalBackup(context: Context): LocalBackupInfo? =
        backupDirectory(context).listFiles { file -> file.isFile && file.name.endsWith(".abk") }
            ?.maxByOrNull { it.lastModified() }
            ?.let { LocalBackupInfo(it, it.lastModified(), it.length()) }

    fun createLocalBackup(context: Context): LocalBackupInfo {
        val directory = backupDirectory(context)
        check(directory.exists() || directory.mkdirs()) { "پوشه پشتیبان‌گیری ساخته نشد." }
        val payload = createSnapshot(context).toByteArray(Charsets.UTF_8)
        val encrypted = encryptLocal(payload, getOrCreateLocalKey())
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val target = File(directory, "alpha_shift_$stamp.abk")
        val temporary = File(directory, "alpha_shift_$stamp.tmp")
        temporary.writeBytes(encrypted)
        check(temporary.renameTo(target)) { "ذخیره نسخه پشتیبان کامل نشد." }
        directory.listFiles { file -> file.isFile && file.name.endsWith(".abk") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(7)?.forEach { it.delete() }
        return LocalBackupInfo(target, target.lastModified(), target.length())
    }

    fun restoreLatestLocal(context: Context): LocalBackupInfo {
        val info = latestLocalBackup(context) ?: error("نسخه پشتیبان محلی پیدا نشد.")
        val encrypted = info.file.readBytes()
        require(encrypted.size <= MAX_BACKUP_BYTES) { "حجم فایل پشتیبان معتبر نیست." }
        val plain = decryptLocal(encrypted, getOrCreateLocalKey())
        restoreSnapshot(context, String(plain, Charsets.UTF_8))
        return info
    }

    fun writeCloudBackup(context: Context, output: OutputStream, passphrase: CharArray) {
        require(passphrase.size >= 10) { "گذرواژه پشتیبان باید حداقل ۱۰ نویسه داشته باشد." }
        val payload = createSnapshot(context).toByteArray(Charsets.UTF_8)
        output.write(encryptCloud(payload, passphrase))
        output.flush()
    }

    fun restoreCloudBackup(context: Context, input: InputStream, passphrase: CharArray) {
        require(passphrase.size >= 10) { "گذرواژه پشتیبان معتبر نیست." }
        val encrypted = input.readBytes()
        require(encrypted.size in 1..MAX_BACKUP_BYTES) { "حجم فایل پشتیبان معتبر نیست." }
        val plain = decryptCloud(encrypted, passphrase)
        restoreSnapshot(context, String(plain, Charsets.UTF_8))
        createLocalBackup(context)
    }

    private fun backupDirectory(context: Context) = File(context.filesDir, "secure_backups")

    private fun createSnapshot(context: Context): String {
        val root = JSONObject()
            .put("format", "ALPHA_SHIFT_BACKUP")
            .put("schema", SCHEMA)
            .put("createdAt", System.currentTimeMillis())
        val data = JSONObject()
        includedPreferences.forEach { name ->
            val prefs = com.ardyn.alphashift.SecurePreferences.get(context,name)
            val values = JSONObject()
            prefs.all.forEach { (key, value) ->
                if (name == "alpha_security" && key in setOf("background_at", "biometric_enabled")) return@forEach
                val encoded = encodePreference(value) ?: return@forEach
                values.put(key, encoded)
            }
            data.put(name, values)
        }
        root.put("preferences", data)
        return root.toString()
    }

    private fun encodePreference(value: Any?): JSONObject? {
        val result = JSONObject()
        when (value) {
            is String -> result.put("type", "string").put("value", value)
            is Boolean -> result.put("type", "boolean").put("value", value)
            is Int -> result.put("type", "int").put("value", value)
            is Long -> result.put("type", "long").put("value", value)
            is Float -> result.put("type", "float").put("value", value.toDouble())
            is Set<*> -> result.put("type", "strings").put("value", JSONArray(value.filterIsInstance<String>()))
            else -> return null
        }
        return result
    }

    private fun restoreSnapshot(context: Context, json: String) {
        val root = JSONObject(json)
        require(root.optString("format") == "ALPHA_SHIFT_BACKUP") { "این فایل، پشتیبان ALPHA Shift نیست." }
        require(root.optInt("schema", -1) == SCHEMA) { "نسخه فایل پشتیبان با این نسخه برنامه سازگار نیست." }
        val data = root.getJSONObject("preferences")
        includedPreferences.forEach { name ->
            val values = data.optJSONObject(name) ?: JSONObject()
            val editor = com.ardyn.alphashift.SecurePreferences.get(context,name).edit().clear()
            val keys = values.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val encoded = values.getJSONObject(key)
                when (encoded.getString("type")) {
                    "string" -> editor.putString(key, encoded.getString("value"))
                    "boolean" -> editor.putBoolean(key, encoded.getBoolean("value"))
                    "int" -> editor.putInt(key, encoded.getInt("value"))
                    "long" -> editor.putLong(key, encoded.getLong("value"))
                    "float" -> editor.putFloat(key, encoded.getDouble("value").toFloat())
                    "strings" -> {
                        val array = encoded.getJSONArray("value")
                        val set = (0 until array.length()).map { array.getString(it) }.toSet()
                        editor.putStringSet(key, set)
                    }
                }
            }
            if (name == "alpha_security") {
                editor.putLong("background_at", 0L)
                editor.putBoolean("biometric_enabled", false)
            }
            check(editor.commit()) { "بازیابی اطلاعات کامل نشد." }
        }
    }

    private fun getOrCreateLocalKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(LOCAL_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                LOCAL_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encryptLocal(plain: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(plain)
        return LOCAL_MAGIC.toByteArray(Charsets.US_ASCII) + byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + encrypted
    }

    private fun decryptLocal(data: ByteArray, key: SecretKey): ByteArray {
        val magic = LOCAL_MAGIC.toByteArray(Charsets.US_ASCII)
        require(data.size > magic.size + 1 && data.copyOfRange(0, magic.size).contentEquals(magic)) { "ساختار پشتیبان محلی معتبر نیست." }
        val ivLength = data[magic.size].toInt() and 0xff
        val ivStart = magic.size + 1
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data.copyOfRange(ivStart, ivStart + ivLength)))
        return cipher.doFinal(data.copyOfRange(ivStart + ivLength, data.size))
    }

    private fun deriveCloudKey(passphrase: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(passphrase, salt, KDF_ITERATIONS, 256)
        return try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES")
        } finally { spec.clearPassword() }
    }

    private fun encryptCloud(plain: ByteArray, passphrase: CharArray): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = deriveCloudKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(plain)
        return CLOUD_MAGIC.toByteArray(Charsets.US_ASCII) + salt + byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + encrypted
    }

    private fun decryptCloud(data: ByteArray, passphrase: CharArray): ByteArray {
        val magic = CLOUD_MAGIC.toByteArray(Charsets.US_ASCII)
        require(data.size > magic.size + 29 && data.copyOfRange(0, magic.size).contentEquals(magic)) { "ساختار فایل پشتیبان ابری معتبر نیست." }
        var offset = magic.size
        val salt = data.copyOfRange(offset, offset + 16); offset += 16
        val ivLength = data[offset].toInt() and 0xff; offset += 1
        val iv = data.copyOfRange(offset, offset + ivLength); offset += ivLength
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveCloudKey(passphrase, salt), GCMParameterSpec(128, iv))
        return cipher.doFinal(data.copyOfRange(offset, data.size))
    }
}
