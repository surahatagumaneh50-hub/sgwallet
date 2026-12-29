package com.example

import com.example.crypto.RsaBitSize
import com.example.crypto.RsaCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

class RsaCryptoTest {

    @Test
    fun `rsa80 keypair satisfies modular inverse and address format`() {
        val kp = RsaCrypto.generateKeyPair(RsaBitSize.RSA_80)
        assertEquals(BigInteger.valueOf(65537L), kp.e)
        assertEquals(kp.p.multiply(kp.q), kp.n)
        val phi = kp.p.subtract(BigInteger.ONE).multiply(kp.q.subtract(BigInteger.ONE))
        assertEquals(BigInteger.ONE, kp.e.multiply(kp.d).mod(phi))
        assertTrue(kp.address.startsWith("rsa1_"))
        assertEquals(21, kp.address.length) // "rsa1_" (5) + 16 hex chars
    }

    @Test
    fun `rsa2048 keypair generates valid 2048-bit key and verifies signature`() {
        val kp = RsaCrypto.generateKeyPair(RsaBitSize.RSA_2048)
        assertTrue(kp.n.bitLength() >= 2046)
        val payload = RsaCrypto.signTransaction(
            keyPair = kp,
            toAddress = "rsa1_0123456789abcdef",
            amount = BigDecimal("125.50"),
            nonce = "n12345"
        )
        val result = RsaCrypto.verifyTransaction(payload)
        assertTrue(result.isValid)
        assertEquals(result.expectedHashInt, result.recoveredHashInt)
    }

    @Test
    fun `sign and verify detects tampering and canonicalizes amount`() {
        val kp = RsaCrypto.generateKeyPair(RsaBitSize.RSA_80)
        val signed = RsaCrypto.signTransaction(
            keyPair = kp,
            toAddress = "rsa1_deadbeef00112233",
            amount = BigDecimal("50.00"),
            nonce = "abc123"
        )
        // Canonical amount ("50") matches "50.00"
        val equivalentAmount = signed.copy(amount = BigDecimal("50"))
        assertTrue(RsaCrypto.verifyTransaction(equivalentAmount).isValid)

        val tamperedAmount = signed.copy(amount = BigDecimal("500"))
        assertFalse(RsaCrypto.verifyTransaction(tamperedAmount).isValid)

        val tamperedRecipient = signed.copy(to = "rsa1_attacker00000000")
        assertFalse(RsaCrypto.verifyTransaction(tamperedRecipient).isValid)
    }

    @Test
    fun `live factorization recovers RSA-80 private key`() {
        val kp = RsaCrypto.generateKeyPair(RsaBitSize.RSA_80)
        val cracked = RsaCrypto.factorizeRsa80(kp.n, kp.e)
        assertNotNull(cracked)
        assertEquals(kp.d, cracked!!.d)
        assertEquals(kp.n, cracked.p.multiply(cracked.q))
    }
}
