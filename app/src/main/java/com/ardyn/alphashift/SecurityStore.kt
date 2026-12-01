package com.ardyn.alphashift

import android.content.Context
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
        val salt=ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash=derive(pin,salt)
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit()
            .putString("pin_salt",Base64.encodeToString(salt,Base64.NO_WRAP))
            .putString("pin_hash",Base64.encodeToString(hash,Base64.NO_WRAP))
            .putLong("background_at",0L)
            .apply()
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        if(pin.length!=4 || !pin.all(Char::isDigit)) return false
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val saltText=p.getString("pin_salt",null) ?: return false
        val hashText=p.getString("pin_hash",null) ?: return false
        return try {
            val salt=Base64.decode(saltText,Base64.NO_WRAP)
            val expected=Base64.decode(hashText,Base64.NO_WRAP)
            MessageDigest.isEqual(expected,derive(pin,salt))
        } catch (_: Exception) { false }
    }

    private fun derive(pin:String,salt:ByteArray):ByteArray {
        val spec=PBEKeySpec(pin.toCharArray(),salt,ITERATIONS,KEY_LENGTH)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }

    fun isBiometricEnabled(context:Context):Boolean = context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getBoolean("biometric_enabled",false)

    fun markBackground(context:Context) {
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putLong("background_at",System.currentTimeMillis()).apply()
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
}
