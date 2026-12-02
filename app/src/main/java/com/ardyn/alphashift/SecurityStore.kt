package com.ardyn.alphashift

import android.content.Context
import com.ardyn.alphashift.backup.BackupScheduler
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object SecurityStore {
    private const val PREFS = "alpha_security"
    private const val ITERATIONS = 120000
    private const val KEY_LENGTH = 256

    fun hasPin(context: Context): Boolean {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        return p.contains("pin_hash") && p.contains("pin_salt")
    }

    fun setPin(context: Context, pin: String) {
        require(pin.length==4 && pin.all(Char::isDigit))
        val hadPin=hasPin(context)
        val salt=ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash=derive(pin,salt)
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit()
            .putString("pin_salt",Base64.encodeToString(salt,Base64.NO_WRAP))
            .putString("pin_hash",Base64.encodeToString(hash,Base64.NO_WRAP))
            .putLong("background_at",0L)
            .putInt("failed_unlock_attempts",0)
            .putLong("lockout_until",0L)
            .apply()
        recordEvent(context,if(hadPin) "PIN_CHANGED" else "PIN_CREATED")
        BackupScheduler.requestNow(context)
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        if(pin.length!=4 || !pin.all(Char::isDigit) || isTemporarilyLocked(context)) return false
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val saltText=p.getString("pin_salt",null) ?: return false
        val hashText=p.getString("pin_hash",null) ?: return false
        return try {
            val salt=Base64.decode(saltText,Base64.NO_WRAP)
            val expected=Base64.decode(hashText,Base64.NO_WRAP)
            val valid=MessageDigest.isEqual(expected,derive(pin,salt))
            if(valid) {
                p.edit().putInt("failed_unlock_attempts",0).putLong("lockout_until",0L).apply()
                recordEvent(context,"PIN_UNLOCK_SUCCESS")
            } else registerFailedAttempt(context,"PIN_UNLOCK_FAILED")
            valid
        } catch (_: Exception) {
            registerFailedAttempt(context,"PIN_UNLOCK_ERROR")
            false
        }
    }

    private fun derive(pin:String,salt:ByteArray):ByteArray {
        val spec=PBEKeySpec(pin.toCharArray(),salt,ITERATIONS,KEY_LENGTH)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }

    fun hasPattern(context:Context):Boolean {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        return p.contains("pattern_hash") && p.contains("pattern_salt")
    }

    fun setPattern(context:Context, pattern:List<Int>) {
        require(pattern.size>=4 && pattern.distinct().size==pattern.size && pattern.all { it in 0..8 })
        val salt=ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash=derive(pattern.joinToString(","),salt)
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit()
            .putString("pattern_salt",Base64.encodeToString(salt,Base64.NO_WRAP))
            .putString("pattern_hash",Base64.encodeToString(hash,Base64.NO_WRAP)).apply()
        recordEvent(context,"PATTERN_CONFIGURED")
        BackupScheduler.requestNow(context)
    }

    fun verifyPattern(context:Context, pattern:List<Int>):Boolean {
        if(pattern.size<4 || pattern.distinct().size!=pattern.size || pattern.any { it !in 0..8 } || isTemporarilyLocked(context)) return false
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        return try {
            val salt=Base64.decode(p.getString("pattern_salt",null) ?: return false,Base64.NO_WRAP)
            val expected=Base64.decode(p.getString("pattern_hash",null) ?: return false,Base64.NO_WRAP)
            val valid=MessageDigest.isEqual(expected,derive(pattern.joinToString(","),salt))
            if(valid) {
                p.edit().putInt("failed_unlock_attempts",0).putLong("lockout_until",0L).apply()
                recordEvent(context,"PATTERN_UNLOCK_SUCCESS")
            } else registerFailedAttempt(context,"PATTERN_UNLOCK_FAILED")
            valid
        } catch (_:Exception) { registerFailedAttempt(context,"PATTERN_UNLOCK_ERROR"); false }
    }

    fun isBiometricEnabled(context:Context):Boolean = context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getBoolean("biometric_enabled",false)

    fun markBackground(context:Context) {
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putLong("background_at",System.currentTimeMillis()).apply()
        if(hasPin(context)) recordEvent(context,"APP_BACKGROUNDED")
    }

    fun clearBackground(context:Context) {
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putLong("background_at",0L).apply()
    }

    fun shouldLock(context:Context):Boolean {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        if(!hasPin(context)) return false
        val background=p.getLong("background_at",0L)
        if(background==0L) return false
        val timeout=p.getInt("timeout_seconds",60)
        if(timeout<0) return false
        return timeout==0 || System.currentTimeMillis()-background >= timeout*1000L
    }

    data class AuditEvent(val timestamp:Long,val action:String)

    fun recentEvents(context:Context, limit:Int=8):List<AuditEvent> {
        val raw=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString("audit_events","[]") ?: "[]"
        return runCatching {
            val array=org.json.JSONArray(raw)
            (0 until array.length()).map { index ->
                val item=array.getJSONObject(index)
                AuditEvent(item.getLong("at"),item.getString("action"))
            }.sortedByDescending { it.timestamp }.take(limit)
        }.getOrDefault(emptyList())
    }

    fun logEvent(context:Context, action:String) {
        recordEvent(context,action)
    }

    fun isTemporarilyLocked(context:Context):Boolean {
        val until=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getLong("lockout_until",0L)
        return System.currentTimeMillis()<until
    }

    fun lockoutRemainingSeconds(context:Context):Long {
        val until=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getLong("lockout_until",0L)
        return ((until-System.currentTimeMillis()).coerceAtLeast(0L)+999L)/1000L
    }

    private fun registerFailedAttempt(context:Context, action:String) {
        val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val count=prefs.getInt("failed_unlock_attempts",0)+1
        val lockMillis=when {
            count>=10 -> 5*60*1000L
            count>=5 -> 30*1000L
            else -> 0L
        }
        prefs.edit().putInt("failed_unlock_attempts",count)
            .putLong("lockout_until",if(lockMillis>0) System.currentTimeMillis()+lockMillis else 0L)
            .apply()
        recordEvent(context,action)
        if(lockMillis>0) recordEvent(context,"TEMPORARY_LOCKOUT")
    }

    private fun recordEvent(context:Context, action:String) {
        val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val array=runCatching { org.json.JSONArray(prefs.getString("audit_events","[]") ?: "[]") }
            .getOrDefault(org.json.JSONArray())
        array.put(org.json.JSONObject().put("at",System.currentTimeMillis()).put("action",action))
        val trimmed=org.json.JSONArray()
        val start=(array.length()-80).coerceAtLeast(0)
        for(index in start until array.length()) trimmed.put(array.getJSONObject(index))
        prefs.edit().putString("audit_events",trimmed.toString()).apply()
    }
}
