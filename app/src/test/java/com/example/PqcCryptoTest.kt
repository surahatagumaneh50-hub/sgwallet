package com.example

import com.example.crypto.Base45
import com.example.crypto.PqcCrypto
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.security.SecureRandom

class PqcCryptoTest {

    @Test
    fun `base45 round trip works for empty odd even and pqc byte lengths`() {
        val rng = SecureRandom()
        listOf(0, 1, 2, 3, 17, 1312, 2420, 2560).forEach { len ->
            val raw = ByteArray(len)
            rng.nextBytes(raw)
            val encoded = Base45.encode(raw)
            val decoded = Base45.decode(encoded)
            assertArrayEquals("Mismatch for byte length $len", raw, decoded)
            val rfc9285Alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"
            assertTrue(encoded.all { it in rfc9285Alphabet })
        }
    }

    @Test
    fun `ml_dsa_44 keypair matches NIST FIPS 204 byte sizes and pq1 address`() {
        val kp = PqcCrypto.generateKeyPair()
        assertEquals(PqcCrypto.PUBLIC_KEY_BYTES, kp.publicKeyBytes.size)
        assertEquals(PqcCrypto.PRIVATE_KEY_BYTES, kp.privateKeyBytes.size)
        assertTrue(kp.address.startsWith("pq1_"))
        assertEquals(20, kp.address.length) // "pq1_" (4) + 16 hex chars

        val restored = PqcCrypto.keyPairFromEncoded(kp.publicKeyBytes, kp.privateKeyBytes)
        assertEquals(kp.address, restored.address)
        assertEquals(kp.publicKeyBase45, restored.publicKeyBase45)
        assertEquals(kp.privateKeyBase45, restored.privateKeyBase45)
    }

    @Test
    fun `ml_dsa_44 sign and verify enforces 2420 byte signature and rejects forgery`() {
        val alice = PqcCrypto.generateKeyPair()
        val bob = PqcCrypto.generateKeyPair()

        val signed = PqcCrypto.signTransaction(
            keyPair = alice,
            toAddress = bob.address,
            amount = BigDecimal("75.00"),
            nonce = "pqc9988"
        )
        assertEquals(PqcCrypto.SIGNATURE_BYTES, signed.signatureBytes.size)

        // Valid signature + canonical amount equivalence
        assertTrue(PqcCrypto.verifyTransaction(signed.copy(amount = BigDecimal("75"))).isValid)

        // Tampered amount
        assertFalse(PqcCrypto.verifyTransaction(signed.copy(amount = BigDecimal("750"))).isValid)

        // Tampered recipient
        assertFalse(PqcCrypto.verifyTransaction(signed.copy(to = "pq1_attacker00000000")).isValid)

        // Tampered signature byte
        val forgedSig = signed.signatureBytes.copyOf()
        forgedSig[42] = (forgedSig[42].toInt() xor 0xFF).toByte()
        assertFalse(PqcCrypto.verifyTransaction(signed.copy(signatureBytes = forgedSig)).isValid)

        // Forged sender key swap
        assertFalse(
            PqcCrypto.verifyTransaction(
                signed.copy(
                    from = bob.address,
                    publicKeyBase45 = bob.publicKeyBase45,
                    publicKeyBytes = bob.publicKeyBytes
                )
            ).isValid
        )
    }

    @Test
    fun `zxing fits mldsa44 receive qr and compact payment qr cleanly with EC L`() {
        val kp = PqcCrypto.generateKeyPair()
        val signed = PqcCrypto.signTransaction(
            keyPair = kp,
            toAddress = "pq1_0123456789abcdef",
            amount = BigDecimal("50"),
            nonce = "n12345"
        )

        val receiveJson = """{"algo":"ML-DSA-44","addr":"${kp.address}","pk":"${kp.publicKeyBase45}"}"""
        val compactPaymentJson = """{"algo":"ML-DSA-44-REF","from":"${signed.from}","to":"${signed.to}","amount":50,"nonce":"${signed.nonce}","sig":"${signed.signatureBase45}"}"""

        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
            EncodeHintType.QR_COMPACT to true,
            EncodeHintType.MARGIN to 1
        )
        val receiveMatrix = QRCodeWriter().encode(receiveJson, BarcodeFormat.QR_CODE, 920, 920, hints)
        assertTrue(receiveMatrix.width >= 920)

        val compactMatrix = QRCodeWriter().encode(compactPaymentJson, BarcodeFormat.QR_CODE, 920, 920, hints)
        assertTrue(compactMatrix.width >= 920)
    }
}
