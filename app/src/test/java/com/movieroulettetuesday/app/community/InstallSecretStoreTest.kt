package com.movieroulettetuesday.app.community

import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import java.io.File
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class InstallSecretStoreTest {
    private fun freshAesKey(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }.generateKey()

    @Test
    fun aesGcmRoundTripUniqueIvsAndTamperDetection() {
        val key = freshAesKey()
        val cipher = AesGcmSecretCipher(keyProvider = { key })
        val plain = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef".toByteArray(Charsets.UTF_8)

        val blob1 = cipher.encrypt(plain)
        val blob2 = cipher.encrypt(plain)
        assertFalse("Each encryption must use a fresh random 12-byte IV", blob1.contentEquals(blob2))
        assertArrayEquals(plain, cipher.decrypt(blob1))
        assertArrayEquals(plain, cipher.decrypt(blob2))

        // Flip a bit in the ciphertext -> AEADBadTagException
        val tampered = blob1.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0x01).toByte()
        try {
            cipher.decrypt(tampered)
            fail("Expected AEADBadTagException on tampered ciphertext")
        } catch (_: AEADBadTagException) {
            // expected
        }

        // Too-short blob rejected
        try {
            cipher.decrypt(ByteArray(10))
            fail("Expected IllegalArgumentException on short blob")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun secretPersistsEncryptedReloadsRecoversRotatesAndClears() {
        val key = freshAesKey()
        val cipher = AesGcmSecretCipher(keyProvider = { key })
        val storage = InMemoryKeyValueStore()
        val store = InstallSecretStore(storage, cipher)

        assertFalse(store.hasSecret())
        assertFalse(store.isRegistered())

        val secret = store.getOrCreate()
        assertEquals(64, secret.length)
        assertTrue(InstallSecretStore.isValidHexSecret(secret))
        assertEquals(Sha256.hex(secret), store.installHash())
        assertTrue(store.hasSecret())
        assertFalse(store.isRegistered())

        // Stored value must be encrypted, never plaintext hex
        val storedBlob = storage.getString(InstallSecretStore.KEY_SECRET_BLOB)!!
        assertFalse(storedBlob.contains(secret))

        store.markRegistered()
        assertTrue(store.isRegistered())

        // Reloading from same storage + key yields identical secret & registered flag
        val reloaded = InstallSecretStore(storage, cipher)
        assertEquals(secret, reloaded.getOrCreate())
        assertTrue(reloaded.isRegistered())

        // Corrupt ciphertext -> regenerates fresh secret and resets registered flag
        storage.putString(InstallSecretStore.KEY_SECRET_BLOB, "bm90LXZhbGlkLWdjbS1ibG9i")
        val recovered = InstallSecretStore(storage, cipher)
        val fresh = recovered.getOrCreate()
        assertNotEquals(secret, fresh)
        assertTrue(InstallSecretStore.isValidHexSecret(fresh))
        assertFalse(recovered.isRegistered())

        // Rotate generates a brand-new secret and resets registered flag
        recovered.markRegistered()
        val rotated = recovered.rotate()
        assertNotEquals(fresh, rotated)
        assertFalse(recovered.isRegistered())

        // Clear wipes secret and registered flag
        recovered.markRegistered()
        recovered.clear()
        assertFalse(recovered.hasSecret())
        assertFalse(recovered.isRegistered())
    }

    @Test
    fun backupExclusionXmlAndManifestExcludeInstallSecretPrefs() {
        val mainDir = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        val backupRules = File(mainDir, "res/xml/backup_rules.xml").readText()
        val dataExtraction = File(mainDir, "res/xml/data_extraction_rules.xml").readText()
        val manifest = File(mainDir, "AndroidManifest.xml").readText()

        val prefsFile = "${InstallSecretStore.PREFS_NAME}.xml"
        assertTrue("backup_rules.xml must exclude $prefsFile", backupRules.contains("path=\"$prefsFile\""))
        assertTrue("backup_rules.xml must use sharedpref domain", backupRules.contains("domain=\"sharedpref\""))

        val cloudBlock = dataExtraction.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        val transferBlock = dataExtraction.substringAfter("<device-transfer>").substringBefore("</device-transfer>")
        assertTrue("cloud-backup must exclude $prefsFile", cloudBlock.contains(prefsFile))
        assertTrue("device-transfer must exclude $prefsFile", transferBlock.contains(prefsFile))

        assertTrue("AndroidManifest.xml must wire backup_rules", manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))
        assertTrue("AndroidManifest.xml must wire data_extraction_rules", manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
    }
}
