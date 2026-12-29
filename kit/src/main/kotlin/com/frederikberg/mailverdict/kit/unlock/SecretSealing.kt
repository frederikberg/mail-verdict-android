package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.contract.SealedFields
import com.frederikberg.mailverdict.contract.TransportKey
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HpkePublicKey
import com.google.crypto.tink.hybrid.subtle.HpkeEncrypt
import com.google.crypto.tink.util.Bytes
import org.conscrypt.Conscrypt
import org.conscrypt.HpkeContextSender
import org.conscrypt.HpkeSuite
import org.conscrypt.XdhKeySpec
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.util.Base64

/**
 * Seals the phone's secret to one running copy of the server's key service: HPKE base mode, single shot, with
 * HKDF-SHA256 and ChaCha20-Poly1305. The person and the way in are bound through `info`, so a sealed secret
 * taken from one request opens nothing for anybody else.
 */
object SecretSealing {
    /** The hybrid form (X-Wing), or X25519 alone on a phone whose processor or system the library with the hybrid does not run on. */
    fun seal(
        key: DeviceKey,
        transport: TransportKey,
    ): SealedFields {
        val secret = Base64.getDecoder().decode(key.secret)
        val info = info(key.userId, key.openerId)
        val hybrid = hybridSupport
        val sealed =
            if (hybrid != null) {
                hybrid.seal(decode(transport.hybrid), info, secret)
            } else {
                sealClassic(decode(transport.x25519), info, secret)
            }
        return SealedFields(
            openerId = key.openerId,
            copy = transport.copy,
            secret = Base64.getEncoder().encodeToString(sealed),
            classic = hybrid == null,
        )
    }

    internal fun info(
        userId: String,
        openerId: String,
    ): ByteArray =
        """["mail-verdict","device secret","${userId.lowercase()}","${openerId.lowercase()}"]"""
            .toByteArray()

    /** Null where Conscrypt's native code does not load; found out once. */
    internal val hybridSupport: Hybrid? by lazy {
        try {
            Hybrid()
        } catch (_: LinkageError) {
            null
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    internal class Hybrid {
        private val provider = Conscrypt.newProvider()
        private val keys = KeyFactory.getInstance("XWING", provider)
        private val suite =
            HpkeSuite(HpkeSuite.KEM_XWING, HpkeSuite.KDF_HKDF_SHA256, HpkeSuite.AEAD_CHACHA20POLY1305).name()

        fun seal(
            recipient: ByteArray,
            info: ByteArray,
            plain: ByteArray,
        ): ByteArray {
            val sender = HpkeContextSender.getInstance(suite, provider)
            sender.init(keys.generatePublic(XdhKeySpec(recipient)), info)
            return sender.encapsulated + sender.seal(plain, ByteArray(0))
        }
    }

    internal fun sealClassic(
        recipient: ByteArray,
        info: ByteArray,
        plain: ByteArray,
    ): ByteArray =
        HpkeEncrypt
            .create(
                HpkePublicKey.create(classicParameters, Bytes.copyFrom(recipient), null),
            ).encrypt(plain, info)

    private val classicParameters: HpkeParameters by lazy {
        HpkeParameters
            .builder()
            .setVariant(HpkeParameters.Variant.NO_PREFIX)
            .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
            .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
            .setAeadId(HpkeParameters.AeadId.CHACHA20_POLY1305)
            .build()
    }

    private fun decode(text: String) = Base64.getDecoder().decode(text)
}
