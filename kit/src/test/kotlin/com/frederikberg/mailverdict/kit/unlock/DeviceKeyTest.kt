package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.contract.TransportKey
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HpkePrivateKey
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.hybrid.subtle.HpkeDecrypt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.KeyStoreException
import java.util.Base64
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class DeviceKeyTest {
    @get:Rule val folder = TemporaryFolder()

    private val file get() = File(folder.root, "device-keys.bin")

    private fun aesKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun key(
        user: String,
        stage: DeviceKey.Stage = DeviceKey.Stage.Ready,
    ) = DeviceKey.generate(user, "https://mail.example.com", stage)

    @Test
    fun theStoredWayInComesBackAfterARestart() {
        val seal = aesKey()
        val held = key("mum").copy(session = "s1")
        SealedFileDeviceKeyStore(file) { seal }.update("https://a") { it.using(held) }

        assertEquals(held, SealedFileDeviceKeyStore(file) { seal }.ring("https://a").current)
        assertFalse(file.readBytes().decodeToString().contains(held.secret))
    }

    /** A keystore that does not answer must not read as a phone that holds nothing, which would be set up anew. */
    @Test
    fun aStoreThatCannotAnswerIsNotAnEmptyOne() {
        val seal = aesKey()
        val held = key("mum")
        SealedFileDeviceKeyStore(file) { seal }.update("https://a") { it.using(held) }
        var broken = true
        val store = SealedFileDeviceKeyStore(file) { if (broken) throw KeyStoreException("busy") else seal }

        assertThrows(DeviceKeyStoreException::class.java) { store.ring("https://a") }
        assertThrows(DeviceKeyStoreException::class.java) { store.update("https://a") { it.using(key("dad")) } }
        broken = false
        assertEquals(held, store.ring("https://a").current)
    }

    /** A file from another phone or a backup was sealed under a key this phone never had. */
    @Test
    fun aFileFromAnotherPhoneHoldsNothingHere() {
        SealedFileDeviceKeyStore(file) { aesKey() }.update("https://a") { it.using(key("mum")) }
        val here = aesKey()
        val store = SealedFileDeviceKeyStore(file) { here }

        assertNull(store.ring("https://a").current)
        store.update("https://a") { it.using(key("mum")) }
        assertNotNull(SealedFileDeviceKeyStore(file) { here }.ring("https://a").current)
    }

    @Test
    fun signingOutKeepsTheWayInForTheNextSignIn() {
        val mum = key("mum").copy(session = "s1")
        val out = DeviceKeyRing().using(mum).putAway()

        assertNull(out.current)
        assertEquals(mum.copy(session = null), out.keyOf("mum"))
        val dad = key("dad")
        val both = out.using(dad)
        assertEquals(dad, both.current)
        assertEquals(mum.openerId, both.keyOf("mum")?.openerId)
        assertNull(both.forgetting(mum.openerId).keyOf("mum"))
        assertEquals(dad, both.forgetting(mum.openerId).current)
    }

    @Test
    fun theSecretIsNeverPrinted() {
        val held = key("mum").copy(session = "s1")
        val printed = "$held ${DeviceKeyRing().using(held)}"
        assertFalse(printed, held.secret in printed || "s1" in printed)
    }

    @Test
    fun oneServerIsOneOriginHoweverItIsTyped() {
        val same = listOf("https://Mail.example.com/", " https://mail.example.com", "https://mail.example.com:443/app")
        assertEquals(setOf("https://mail.example.com"), same.map(ServerOrigin::of).toSet())
        assertEquals("http://10.0.0.2:8080", ServerOrigin.of("http://10.0.0.2:8080/"))
    }

    /** A phone without the hybrid seals with X25519 alone; what it writes is KEM output and ciphertext and nothing else. */
    @Test
    fun theClassicSealOpensWithTheKeyItWasMadeFor() {
        val parameters =
            HpkeParameters
                .builder()
                .setVariant(HpkeParameters.Variant.NO_PREFIX)
                .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
                .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
                .setAeadId(HpkeParameters.AeadId.CHACHA20_POLY1305)
                .build()
        HybridConfig.register()
        val service = KeysetHandle.generateNew(parameters).primary.key as HpkePrivateKey
        val info = SecretSealing.info("mum", "phone")
        val sealed =
            SecretSealing.sealClassic(
                service.publicKey.publicKeyBytes.toByteArray(),
                info,
                ByteArray(32) { 7 },
            )

        assertEquals(32 + 32 + 16, sealed.size)
        assertArrayEquals(ByteArray(32) { 7 }, HpkeDecrypt.create(service).decrypt(sealed, info))
    }

    @Test
    fun aTransportKeyThatIsNoKeyIsRefusedNotUsed() {
        val broken = TransportKey("copy", Base64.getEncoder().encodeToString(ByteArray(5)), "AAAA")
        assertTrue(runCatching { SecretSealing.seal(key("mum"), broken) }.isFailure)
    }
}
