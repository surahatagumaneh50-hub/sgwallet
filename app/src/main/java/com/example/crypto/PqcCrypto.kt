package com.example.crypto

import org.bouncycastle.crypto.generators.MLDSAKeyPairGenerator
import org.bouncycastle.crypto.params.MLDSAKeyGenerationParameters
import org.bouncycastle.crypto.params.MLDSAParameters
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters
import org.bouncycastle.crypto.signers.MLDSASigner
import org.json.JSONObject
import java.math.BigDecimal
import java.security.MessageDigest
import java.security.SecureRandom

enum class WalletCryptoMode(
    val shortLabel: String,
    val subLabel: String,
    val badgeLabel: String
) {
    RSA_80(
        shortLabel = "RSA-80",
        subLabel = "40-bit p, q",
        badgeLabel = "RSA-80 DEMO"
    ),
    RSA_2048(
        shortLabel = "RSA-2048",
        subLabel = "1024-bit p, q",
        badgeLabel = "RSA-2048 SECURE"
    ),
    ML_DSA_44(
        shortLabel = "ML-DSA-44",
        subLabel = "Quantum-Safe",
        badgeLabel = "ML-DSA-44 PQC"
    );

    val isRsa: Boolean
        get() = this == RSA_80 || this == RSA_2048

    fun toRsaBitSizeOrNull(): RsaBitSize? = when (this) {
        RSA_80 -> RsaBitSize.RSA_80
        RSA_2048 -> RsaBitSize.RSA_2048
        ML_DSA_44 -> null
    }

    companion object {
        fun fromRsaBitSize(bitSize: RsaBitSize): WalletCryptoMode = when (bitSize) {
            RsaBitSize.RSA_80 -> RSA_80
            RsaBitSize.RSA_2048 -> RSA_2048
        }

        fun fromStorageName(raw: String?): WalletCryptoMode {
            return entries.firstOrNull { it.name == raw } ?: RSA_80
        }
    }
}

data class PqcKeyPair(
    val publicKey: MLDSAPublicKeyParameters,
    val privateKey: MLDSAPrivateKeyParameters,
    val publicKeyBytes: ByteArray,
    val privateKeyBytes: ByteArray,
    val publicKeyBase45: String,
    val privateKeyBase45: String,
    val address: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PqcKeyPair) return false
        return address == other.address &&
            publicKeyBytes.contentEquals(other.publicKeyBytes) &&
            privateKeyBytes.contentEquals(other.privateKeyBytes)
    }

    override fun hashCode(): Int {
        var result = address.hashCode()
        result = 31 * result + publicKeyBytes.contentHashCode()
        result = 31 * result + privateKeyBytes.contentHashCode()
        return result
    }
}

data class PqcReceiveQrPayload(
    val algo: String,
    val addr: String,
    val publicKeyBase45: String,
    val publicKeyBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PqcReceiveQrPayload) return false
        return algo == other.algo && addr == other.addr && publicKeyBytes.contentEquals(other.publicKeyBytes)
    }

    override fun hashCode(): Int {
        var result = algo.hashCode()
        result = 31 * result + addr.hashCode()
        result = 31 * result + publicKeyBytes.contentHashCode()
        return result
    }
}

data class PqcSignedPaymentPayload(
    val algo: String,
    val from: String,
    val to: String,
    val amount: BigDecimal,
    val nonce: String,
    val publicKeyBase45: String,
    val publicKeyBytes: ByteArray,
    val signatureBase45: String,
    val signatureBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PqcSignedPaymentPayload) return false
        return algo == other.algo &&
            from == other.from &&
            to == other.to &&
            amount == other.amount &&
            nonce == other.nonce &&
            publicKeyBytes.contentEquals(other.publicKeyBytes) &&
            signatureBytes.contentEquals(other.signatureBytes)
    }

    override fun hashCode(): Int {
        var result = algo.hashCode()
        result = 31 * result + from.hashCode()
        result = 31 * result + to.hashCode()
        result = 31 * result + amount.hashCode()
        result = 31 * result + nonce.hashCode()
        result = 31 * result + publicKeyBytes.contentHashCode()
        result = 31 * result + signatureBytes.contentHashCode()
        return result
    }
}

data class PqcCompactPaymentRefPayload(
    val algo: String,
    val from: String,
    val to: String,
    val amount: BigDecimal,
    val nonce: String,
    val signatureBase45: String,
    val signatureBytes: ByteArray
)

data class PqcVerificationResult(
    val isValid: Boolean,
    val messageString: String,
    val publicKeyByteSize: Int,
    val signatureByteSize: Int,
    val reason: String? = null
)

/**
 * NIST FIPS 204 Post-Quantum Cryptography using Bouncy Castle 1.87 ML-DSA-44.
 */
object PqcCrypto {
    const val ALGO_ML_DSA_44 = "ML-DSA-44"
    const val ALGO_ML_DSA_44_REF = "ML-DSA-44-REF"
    const val PUBLIC_KEY_BYTES = 1312
    const val PRIVATE_KEY_BYTES = 2560
    const val SIGNATURE_BYTES = 2420

    private val secureRandom = SecureRandom()

    fun generateKeyPair(): PqcKeyPair {
        val generator = MLDSAKeyPairGenerator()
        generator.init(MLDSAKeyGenerationParameters(secureRandom, MLDSAParameters.ml_dsa_44))
        val pair = generator.generateKeyPair()
        val pub = pair.public as MLDSAPublicKeyParameters
        val priv = pair.private as MLDSAPrivateKeyParameters
        val pubBytes = pub.encoded
        val privBytes = priv.encoded
        return PqcKeyPair(
            publicKey = pub,
            privateKey = priv,
            publicKeyBytes = pubBytes,
            privateKeyBytes = privBytes,
            publicKeyBase45 = Base45.encode(pubBytes),
            privateKeyBase45 = Base45.encode(privBytes),
            address = deriveAddress(pubBytes)
        )
    }

    fun keyPairFromEncoded(publicKeyBytes: ByteArray, privateKeyBytes: ByteArray): PqcKeyPair {
        require(publicKeyBytes.size == PUBLIC_KEY_BYTES) {
            "Expected $PUBLIC_KEY_BYTES-byte ML-DSA-44 public key, got ${publicKeyBytes.size}"
        }
        require(privateKeyBytes.size == PRIVATE_KEY_BYTES) {
            "Expected $PRIVATE_KEY_BYTES-byte ML-DSA-44 private key, got ${privateKeyBytes.size}"
        }
        val pub = MLDSAPublicKeyParameters(MLDSAParameters.ml_dsa_44, publicKeyBytes)
        val priv = MLDSAPrivateKeyParameters(MLDSAParameters.ml_dsa_44, privateKeyBytes)
        return PqcKeyPair(
            publicKey = pub,
            privateKey = priv,
            publicKeyBytes = publicKeyBytes,
            privateKeyBytes = privateKeyBytes,
            publicKeyBase45 = Base45.encode(publicKeyBytes),
            privateKeyBase45 = Base45.encode(privateKeyBytes),
            address = deriveAddress(publicKeyBytes)
        )
    }

    fun deriveAddress(publicKeyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKeyBytes)
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "pq1_" + hex.take(16)
    }

    fun signTransaction(
        keyPair: PqcKeyPair,
        toAddress: String,
        amount: BigDecimal,
        nonce: String = RsaCrypto.generateNonce()
    ): PqcSignedPaymentPayload {
        val message = RsaCrypto.buildTransactionMessage(
            from = keyPair.address,
            to = toAddress,
            amount = amount,
            nonce = nonce
        )
        val msgBytes = message.toByteArray(Charsets.UTF_8)
        val signer = MLDSASigner()
        signer.init(true, keyPair.privateKey)
        signer.update(msgBytes, 0, msgBytes.size)
        val sigBytes = signer.generateSignature()

        return PqcSignedPaymentPayload(
            algo = ALGO_ML_DSA_44,
            from = keyPair.address,
            to = toAddress,
            amount = amount,
            nonce = nonce,
            publicKeyBase45 = keyPair.publicKeyBase45,
            publicKeyBytes = keyPair.publicKeyBytes,
            signatureBase45 = Base45.encode(sigBytes),
            signatureBytes = sigBytes
        )
    }

    fun verifyTransaction(payload: PqcSignedPaymentPayload): PqcVerificationResult {
        val message = RsaCrypto.buildTransactionMessage(
            from = payload.from,
            to = payload.to,
            amount = payload.amount,
            nonce = payload.nonce
        )
        if (payload.publicKeyBytes.size != PUBLIC_KEY_BYTES) {
            return PqcVerificationResult(
                isValid = false,
                messageString = message,
                publicKeyByteSize = payload.publicKeyBytes.size,
                signatureByteSize = payload.signatureBytes.size,
                reason = "Invalid ML-DSA-44 public key length (${payload.publicKeyBytes.size} bytes)"
            )
        }
        if (payload.signatureBytes.size != SIGNATURE_BYTES) {
            return PqcVerificationResult(
                isValid = false,
                messageString = message,
                publicKeyByteSize = payload.publicKeyBytes.size,
                signatureByteSize = payload.signatureBytes.size,
                reason = "Invalid ML-DSA-44 signature length (${payload.signatureBytes.size} bytes)"
            )
        }

        val valid = runCatching {
            val publicKeyParams = MLDSAPublicKeyParameters(
                MLDSAParameters.ml_dsa_44,
                payload.publicKeyBytes
            )
            val msgBytes = message.toByteArray(Charsets.UTF_8)
            val verifier = MLDSASigner()
            verifier.init(false, publicKeyParams)
            verifier.update(msgBytes, 0, msgBytes.size)
            verifier.verifySignature(payload.signatureBytes)
        }.getOrDefault(false)

        return PqcVerificationResult(
            isValid = valid,
            messageString = message,
            publicKeyByteSize = payload.publicKeyBytes.size,
            signatureByteSize = payload.signatureBytes.size,
            reason = if (valid) null else "ML-DSA-44 lattice signature verification failed"
        )
    }

    fun encodeReceiveQrJson(keyPair: PqcKeyPair): String {
        return JSONObject().apply {
            put("algo", ALGO_ML_DSA_44)
            put("addr", keyPair.address)
            put("pk", keyPair.publicKeyBase45)
        }.toString()
    }

    fun parseReceiveQrJson(raw: String): Result<PqcReceiveQrPayload> {
        return runCatching {
            val obj = JSONObject(raw.trim())
            val algo = obj.getString("algo").trim()
            require(algo.equals(ALGO_ML_DSA_44, ignoreCase = true)) { "Not an ML-DSA-44 payload" }
            val addr = obj.getString("addr").trim()
            require(addr.isNotEmpty()) { "Missing receiver address" }
            val pkBase45 = obj.getString("pk").trim()
            val pkBytes = Base45.decode(pkBase45)
            require(pkBytes.size == PUBLIC_KEY_BYTES) {
                "Invalid ML-DSA-44 public key size: ${pkBytes.size}"
            }
            PqcReceiveQrPayload(
                algo = ALGO_ML_DSA_44,
                addr = addr,
                publicKeyBase45 = pkBase45,
                publicKeyBytes = pkBytes
            )
        }
    }

    fun encodeSignedPaymentJson(payload: PqcSignedPaymentPayload): String {
        val normalized = payload.amount.stripTrailingZeros()
        return JSONObject().apply {
            put("algo", ALGO_ML_DSA_44)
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
            put("pk", payload.publicKeyBase45)
            put("sig", payload.signatureBase45)
        }.toString()
    }

    /**
     * Compact QR reference JSON omitting pk (resolved from Firebase /wallets/{from}) so the
     * full 2,420-byte ML-DSA-44 signature fits inside a single QR Version 40-L Alphanumeric code.
     */
    fun encodeCompactPaymentQrJson(payload: PqcSignedPaymentPayload): String {
        val normalized = payload.amount.stripTrailingZeros()
        return JSONObject().apply {
            put("algo", ALGO_ML_DSA_44_REF)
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
            put("sig", payload.signatureBase45)
        }.toString()
    }

    fun parseSignedPaymentJson(raw: String): Result<PqcSignedPaymentPayload> {
        return runCatching {
            val obj = JSONObject(raw.trim())
            val algo = obj.getString("algo").trim()
            require(algo.equals(ALGO_ML_DSA_44, ignoreCase = true)) { "Unsupported algo: $algo" }
            val from = obj.getString("from").trim()
            val to = obj.getString("to").trim()
            val amount = BigDecimal(obj.get("amount").toString().trim())
            require(amount > BigDecimal.ZERO) { "Amount must be greater than zero" }
            val nonce = obj.getString("nonce").trim()
            require(from.isNotEmpty() && to.isNotEmpty() && nonce.isNotEmpty()) {
                "Missing required transaction fields"
            }
            val pkBase45 = obj.getString("pk").trim()
            val sigBase45 = obj.getString("sig").trim()
            val pkBytes = Base45.decode(pkBase45)
            val sigBytes = Base45.decode(sigBase45)

            PqcSignedPaymentPayload(
                algo = ALGO_ML_DSA_44,
                from = from,
                to = to,
                amount = amount,
                nonce = nonce,
                publicKeyBase45 = pkBase45,
                publicKeyBytes = pkBytes,
                signatureBase45 = sigBase45,
                signatureBytes = sigBytes
            )
        }
    }

    fun parseCompactPaymentRefJson(raw: String): Result<PqcCompactPaymentRefPayload> {
        return runCatching {
            val obj = JSONObject(raw.trim())
            val algo = obj.getString("algo").trim()
            require(algo.equals(ALGO_ML_DSA_44_REF, ignoreCase = true)) { "Not a compact ML-DSA-44 ref" }
            val from = obj.getString("from").trim()
            val to = obj.getString("to").trim()
            val amount = BigDecimal(obj.get("amount").toString().trim())
            require(amount > BigDecimal.ZERO) { "Amount must be greater than zero" }
            val nonce = obj.getString("nonce").trim()
            val sigBase45 = obj.getString("sig").trim()
            val sigBytes = Base45.decode(sigBase45)

            PqcCompactPaymentRefPayload(
                algo = ALGO_ML_DSA_44_REF,
                from = from,
                to = to,
                amount = amount,
                nonce = nonce,
                signatureBase45 = sigBase45,
                signatureBytes = sigBytes
            )
        }
    }
}
