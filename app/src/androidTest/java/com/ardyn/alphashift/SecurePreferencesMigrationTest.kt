package com.ardyn.alphashift

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SecurePreferencesMigrationTest {
    private fun uniqueName() = "migration_test_" + UUID.randomUUID().toString().replace("-", "")

    private fun createFreshInstance(context: Context, name: String): SecurePreferences {
        val constructor = SecurePreferences::class.java
            .getDeclaredConstructor(Context::class.java, String::class.java)
            .apply { isAccessible = true }
        return constructor.newInstance(context, name)
    }

    @Test
    fun migratesLegacyValuesAndStoresCiphertext() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = uniqueName()
        val legacy = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        legacy.edit()
            .putString("shift_sample", "secret-shift-data")
            .putInt("count", 7)
            .putBoolean("enabled", true)
            .commit()

        val secure = SecurePreferences.get(context, name)
        assertEquals("secret-shift-data", secure.getString("shift_sample", null))
        assertEquals(7, secure.getInt("count", 0))
        assertTrue(secure.getBoolean("enabled", false))
        assertTrue("Legacy plaintext preferences should be cleared after migration", legacy.all.isEmpty())

        val encryptedFile = File(context.noBackupFilesDir, "alpha_secure_preferences/$name.bin")
        assertTrue(encryptedFile.exists())
        val raw = String(encryptedFile.readBytes(), Charsets.ISO_8859_1)
        assertFalse("Encrypted file must not contain plaintext shift data", raw.contains("secret-shift-data"))

        assertTrue(secure.edit().putString("shift_sample", "updated-value").commit())
        assertEquals("updated-value", SecurePreferences.get(context, name).getString("shift_sample", null))
    }

    @Test
    fun retriesLegacyCleanupWhenEncryptedSnapshotAlreadyExists() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = uniqueName()
        val legacy = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        legacy.edit().putString("shift_sample", "same-value").putInt("count", 12).commit()

        SecurePreferences.get(context, name)
        assertTrue(legacy.all.isEmpty())

        // Simulate an interrupted cleanup: the encrypted snapshot exists while
        // an identical legacy plaintext XML payload remains.
        legacy.edit().putString("shift_sample", "same-value").putInt("count", 12).commit()
        assertTrue(legacy.all.isNotEmpty())

        val fresh = createFreshInstance(context, name)
        assertEquals("same-value", fresh.getString("shift_sample", null))
        assertEquals(12, fresh.getInt("count", 0))
        assertTrue("A matching legacy plaintext file must be cleared on retry", legacy.all.isEmpty())
    }

    @Test
    fun preservesLegacyDataWhenItDiffersFromEncryptedSnapshot() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = uniqueName()
        val legacy = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        legacy.edit().putString("shift_sample", "original-value").commit()
        SecurePreferences.get(context, name)

        legacy.edit().putString("shift_sample", "newer-legacy-value").commit()
        try {
            createFreshInstance(context, name)
            fail("Conflicting legacy data must not be silently deleted")
        } catch (expected: InvocationTargetException) {
            assertTrue(expected.cause is IllegalStateException)
        }
        assertEquals("newer-legacy-value", legacy.getString("shift_sample", null))
    }
}
