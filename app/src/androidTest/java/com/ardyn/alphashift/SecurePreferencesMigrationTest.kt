package com.ardyn.alphashift

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SecurePreferencesMigrationTest {
    @Test fun migratesLegacyValuesAndStoresCiphertext() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="migration_test_"+UUID.randomUUID().toString().replace("-","")
        val legacy=context.getSharedPreferences(name,Context.MODE_PRIVATE)
        legacy.edit().putString("shift_sample","secret-shift-data")
            .putInt("count",7).putBoolean("enabled",true).commit()

        val secure=SecurePreferences.get(context,name)
        assertEquals("secret-shift-data",secure.getString("shift_sample",null))
        assertEquals(7,secure.getInt("count",0))
        assertTrue(secure.getBoolean("enabled",false))
        assertTrue("Legacy plaintext preferences should be cleared after migration",legacy.all.isEmpty())

        val encryptedFile=File(context.noBackupFilesDir,"alpha_secure_preferences/$name.bin")
        assertTrue(encryptedFile.exists())
        val raw=String(encryptedFile.readBytes(),Charsets.ISO_8859_1)
        assertFalse("Encrypted file must not contain plaintext shift data",raw.contains("secret-shift-data"))

        assertTrue(secure.edit().putString("shift_sample","updated-value").commit())
        assertEquals("updated-value",SecurePreferences.get(context,name).getString("shift_sample",null))
    }
}
