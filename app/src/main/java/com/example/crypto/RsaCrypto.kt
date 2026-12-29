package com.example.crypto

import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

enum class RsaBitSize(
    val totalBits: Int,
    val primeBits: Int,
    val displayName: String,
    val badgeLabel: String
) {
    RSA_80(
        totalBits = 80,
        primeBits = 40,
        displayName = "RSA-80 (Educational Demo)",
        badgeLabel = "RSA-80 DEMO"
    ),
    RSA_2048(
        totalBits = 2048,
        primeBits = 1024,
        displayName = "RSA-2048 (Production)",
        badgeLabel = "RSA-2048 SECURE"
    )
}

data class RsaKeyPair(
    val bitSize: RsaBitSize,
    val p: BigInteger,
    val q: BigInteger,
    val n: BigInteger,
    val e: BigInteger,
    val d: BigInteger,
    val address: String
)

data class ReceiveQrPayload(
    val algo: String,
    val addr: String,
    val n: BigInteger,
    val e: BigInteger
)

data class SignedPaymentPayload(
    val algo: String,
    val from: String,
    val to: String,
    val amount: BigDecimal,
    val nonce: String,
    val n: BigInteger,
    val e: BigInteger,
    val sig: BigInteger
)

data class SignatureVerificationResult(
    val isValid: Boolean,
    val messageString: String,
    val expectedHashInt: BigInteger,
    val recoveredHashInt: BigInteger?,
    val reason: String? = null
)

data class FactorizationResult(
    val p: BigInteger,
    val q: BigInteger,
    val phi: BigInteger,
    val d: BigInteger,
    val elapsedMs: Long
)

object RsaCrypto {
    val PUBLIC_EXPONENT: BigInteger = BigInteger.valueOf(65537L)
    private val secureRandom = SecureRandom()

    fun generateKeyPair(bitSize: RsaBitSize): RsaKeyPair {
        val e = PUBLIC_EXPONENT
        while (true) {
            val p = BigInteger.probablePrime(bitSize.primeBits, secureRandom)
            val q = BigInteger.probablePrime(bitSize.primeBits, secureRandom)
            if (p == q) continue

            val n = p.multiply(q)
            val phi = p.subtract(BigInteger.ONE).multiply(q.subtract(BigInteger.ONE))
            if (phi.gcd(e) != BigInteger.ONE) continue

            val d = e.modInverse(phi)
            val address = deriveAddress(n, e)
            return RsaKeyPair(
                bitSize = bitSize,
                p = p,
                q = q,
                n = n,
                e = e,
                d = d,
                address = address
            )
        }
    }

    fun keyPairFromPrimes(bitSize: RsaBitSize, p: BigInteger, q: BigInteger): RsaKeyPair {
        val e = PUBLIC_EXPONENT
        val n = p.multiply(q)
        val phi = p.subtract(BigInteger.ONE).multiply(q.subtract(BigInteger.ONE))
        require(phi.gcd(e) == BigInteger.ONE) { "e must be coprime to phi(n)" }
        val d = e.modInverse(phi)
        val address = deriveAddress(n, e)
        return RsaKeyPair(
            bitSize = bitSize,
            p = p,
            q = q,
            n = n,
            e = e,
            d = d,
            address = address
        )
    }

    fun deriveAddress(n: BigInteger, e: BigInteger): String {
        val digestHex = sha256Hex(n.toString() + e.toString())
        return "rsa1_" + digestHex.take(16)
    }

    fun sha256Bytes(input: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(input.toByteArray(Charsets.UTF_8))
    }

    fun sha256Hex(input: String): String {
        return sha256Bytes(input).joinToString("") { "%02x".format(it) }
    }

    fun generateNonce(): String {
        val bytes = ByteArray(8)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun canonicalAmountString(amount: BigDecimal): String {
        return if (amount.compareTo(BigDecimal.ZERO) == 0) {
            "0"
        } else {
            amount.stripTrailingZeros().toPlainString()
        }
    }

    fun buildTransactionMessage(
        from: String,
        to: String,
        amount: BigDecimal,
        nonce: String
    ): String {
        return "$from|$to|${canonicalAmountString(amount)}|$nonce"
    }

    fun hashMessageToInt(message: String, modulusN: BigInteger): BigInteger {
        require(modulusN > BigInteger.ONE) { "Modulus n must be greater than 1" }
        val fullHash = BigInteger(1, sha256Bytes(message))
        return fullHash.mod(modulusN)
    }

    fun signMessage(message: String, d: BigInteger, n: BigInteger): BigInteger {
        val hashInt = hashMessageToInt(message, n)
        return hashInt.modPow(d, n)
    }

    fun signTransaction(
        keyPair: RsaKeyPair,
        toAddress: String,
        amount: BigDecimal,
        nonce: String = generateNonce()
    ): SignedPaymentPayload {
        val message = buildTransactionMessage(
            from = keyPair.address,
            to = toAddress,
            amount = amount,
            nonce = nonce
        )
        val sig = signMessage(message, keyPair.d, keyPair.n)
        return SignedPaymentPayload(
            algo = "RSA",
            from = keyPair.address,
            to = toAddress,
            amount = amount,
            nonce = nonce,
            n = keyPair.n,
            e = keyPair.e,
            sig = sig
        )
    }

    fun verifyTransaction(
        payload: SignedPaymentPayload,
        overridePublicN: BigInteger? = null,
        overridePublicE: BigInteger? = null
    ): SignatureVerificationResult {
        val n = overridePublicN ?: payload.n
        val e = overridePublicE ?: payload.e
        val message = buildTransactionMessage(
            from = payload.from,
            to = payload.to,
            amount = payload.amount,
            nonce = payload.nonce
        )

        if (n <= BigInteger.ONE || e <= BigInteger.ONE) {
            return SignatureVerificationResult(
                isValid = false,
                messageString = message,
                expectedHashInt = BigInteger.ZERO,
                recoveredHashInt = null,
                reason = "Invalid RSA public modulus or exponent"
            )
        }

        if (payload.sig < BigInteger.ZERO || payload.sig >= n) {
            val expected = hashMessageToInt(message, n)
            return SignatureVerificationResult(
                isValid = false,
                messageString = message,
                expectedHashInt = expected,
                recoveredHashInt = null,
                reason = "Signature integer is outside valid range [0, n)"
            )
        }

        val expectedHashInt = hashMessageToInt(message, n)
        val recoveredHashInt = payload.sig.modPow(e, n)
        val valid = recoveredHashInt == expectedHashInt

        return SignatureVerificationResult(
            isValid = valid,
            messageString = message,
            expectedHashInt = expectedHashInt,
            recoveredHashInt = recoveredHashInt,
            reason = if (valid) null else "sig^e mod n does not match SHA-256(message) mod n"
        )
    }

    fun encodeReceiveQrJson(keyPair: RsaKeyPair): String {
        return JSONObject().apply {
            put("algo", "RSA")
            put("addr", keyPair.address)
            put("n", keyPair.n.toString())
            put("e", keyPair.e.toString())
        }.toString()
    }

    fun parseReceiveQrJson(raw: String): Result<ReceiveQrPayload> {
        return runCatching {
            val obj = JSONObject(raw.trim())
            val algo = obj.getString("algo")
            require(algo.equals("RSA", ignoreCase = true)) { "Unsupported algo: $algo" }
            val addr = obj.getString("addr").trim()
            require(addr.isNotEmpty()) { "Missing receiver address" }
            val n = BigInteger(obj.getString("n").trim())
            val e = BigInteger(obj.getString("e").trim())
            ReceiveQrPayload(algo = "RSA", addr = addr, n = n, e = e)
        }
    }

    fun encodeSignedPaymentJson(payload: SignedPaymentPayload): String {
        val normalized = payload.amount.stripTrailingZeros()
        val obj = JSONObject().apply {
            put("algo", payload.algo)
            put("from", payload.from)
            put("to", payload.to)
            if (normalized.scale() <= 0) {
                try {
                    put("amount", normalized.longValueExact())
                } catch (_: ArithmeticException) {
                    put("amount", normalized)
                }
            } else {
                put("amount", normalized)
            }
            put("nonce", payload.nonce)
            put("n", payload.n.toString())
            put("e", payload.e.toString())
            put("sig", payload.sig.toString())
        }
        return obj.toString()
    }

    fun parseSignedPaymentJson(raw: String): Result<SignedPaymentPayload> {
        return runCatching {
            val obj = JSONObject(raw.trim())
            val algo = obj.getString("algo")
            require(algo.equals("RSA", ignoreCase = true)) { "Unsupported algorithm: $algo" }
            val from = obj.getString("from").trim()
            val to = obj.getString("to").trim()
            val amountStr = obj.get("amount").toString().trim()
            val amount = BigDecimal(amountStr)
            require(amount > BigDecimal.ZERO) { "Amount must be greater than zero" }
            val nonce = obj.getString("nonce").trim()
            require(from.isNotEmpty() && to.isNotEmpty() && nonce.isNotEmpty()) {
                "Missing required transaction fields"
            }
            val n = BigInteger(obj.getString("n").trim())
            val e = BigInteger(obj.getString("e").trim())
            val sig = BigInteger(obj.getString("sig").trim())

            SignedPaymentPayload(
                algo = "RSA",
                from = from,
                to = to,
                amount = amount,
                nonce = nonce,
                n = n,
                e = e,
                sig = sig
            )
        }
    }

    /**
     * Real on-device Pollard's Rho (Brent variant with batched GCD) to demonstrate why RSA-80
     * can be factored live while RSA-2048 cannot.
     */
    fun factorizeRsa80(n: BigInteger, e: BigInteger = PUBLIC_EXPONENT): FactorizationResult? {
        if (n.bitLength() > 96 || n <= BigInteger.ONE) return null
        val startMs = System.currentTimeMillis()
        val factor = findFactorBrent(n) ?: return null
        if (factor == BigInteger.ONE || factor == n) return null
        val other = n.divide(factor)
        val p = minOf(factor, other)
        val q = maxOf(factor, other)
        if (!p.isProbablePrime(20) || !q.isProbablePrime(20)) return null
        val phi = p.subtract(BigInteger.ONE).multiply(q.subtract(BigInteger.ONE))
        if (phi.gcd(e) != BigInteger.ONE) return null
        val d = e.modInverse(phi)
        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        return FactorizationResult(p = p, q = q, phi = phi, d = d, elapsedMs = elapsed)
    }

    private fun findFactorBrent(n: BigInteger): BigInteger? {
        if (n.mod(BigInteger.TWO) == BigInteger.ZERO) return BigInteger.TWO
        val maxAttempts = 6
        for (attempt in 0 until maxAttempts) {
            var y = BigInteger(n.bitLength() - 1, secureRandom).mod(n.subtract(BigInteger.ONE)).add(BigInteger.ONE)
            val c = BigInteger(n.bitLength() - 1, secureRandom).mod(n.subtract(BigInteger.ONE)).add(BigInteger.ONE)
            val m = 128
            var g = BigInteger.ONE
            var r = 1
            var q = BigInteger.ONE
            var x = y
            var ys = y
            var iterations = 0
            val maxIterations = 2_500_000

            while (g == BigInteger.ONE && iterations < maxIterations) {
                x = y
                for (i in 0 until r) {
                    y = y.multiply(y).add(c).mod(n)
                }
                var k = 0
                while (k < r && g == BigInteger.ONE && iterations < maxIterations) {
                    ys = y
                    val limit = minOf(m, r - k)
                    for (i in 0 until limit) {
                        y = y.multiply(y).add(c).mod(n)
                        val diff = x.subtract(y).abs()
                        q = q.multiply(diff).mod(n)
                        iterations++
                    }
                    g = q.gcd(n)
                    k += m
                }
                r = r shl 1
            }

            if (g == n) {
                do {
                    ys = ys.multiply(ys).add(c).mod(n)
                    g = x.subtract(ys).abs().gcd(n)
                    iterations++
                } while (g == BigInteger.ONE && iterations < maxIterations)
            }

            if (g > BigInteger.ONE && g < n) {
                return g
            }
        }
        return null
    }
}
