package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.crypto.Base45
import com.example.crypto.PqcCrypto
import com.example.crypto.PqcKeyPair
import com.example.crypto.RsaBitSize
import com.example.crypto.RsaCrypto
import com.example.crypto.RsaKeyPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.math.BigInteger

private val Context.walletDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "legacycoin_rsa_keys_prefs"
)

data class LocalRsaKeyStoreData(
    val rsa80KeyPair: RsaKeyPair,
    val rsa2048KeyPair: RsaKeyPair,
    val pqcKeyPair: PqcKeyPair
)

/**
 * Stores per-user RSA private primes (p, q) and ML-DSA-44 keypair locally on-device while
 * cloud coin balance, spent nonces, and transactions live in Cloud Firestore.
 */
class WalletRepository(private val context: Context) {

    private fun keyRsa80P(uid: String) = stringPreferencesKey("rsa80_p_$uid")
    private fun keyRsa80Q(uid: String) = stringPreferencesKey("rsa80_q_$uid")
    private fun keyRsa2048P(uid: String) = stringPreferencesKey("rsa2048_p_$uid")
    private fun keyRsa2048Q(uid: String) = stringPreferencesKey("rsa2048_q_$uid")
    private fun keyPqcPk(uid: String) = stringPreferencesKey("mldsa44_pk_$uid")
    private fun keyPqcSk(uid: String) = stringPreferencesKey("mldsa44_sk_$uid")

    suspend fun loadOrCreateKeysForUser(userId: String): LocalRsaKeyStoreData =
        withContext(Dispatchers.IO) {
            val prefs = context.walletDataStore.data.first()
            val rsa80 = restoreOrGenerate(
                bitSize = RsaBitSize.RSA_80,
                pStr = prefs[keyRsa80P(userId)],
                qStr = prefs[keyRsa80Q(userId)]
            )
            val rsa2048 = restoreOrGenerate(
                bitSize = RsaBitSize.RSA_2048,
                pStr = prefs[keyRsa2048P(userId)],
                qStr = prefs[keyRsa2048Q(userId)]
            )
            val pqc = restoreOrGeneratePqc(
                pkBase45 = prefs[keyPqcPk(userId)],
                skBase45 = prefs[keyPqcSk(userId)]
            )

            context.walletDataStore.edit { mutable ->
                mutable[keyRsa80P(userId)] = rsa80.p.toString()
                mutable[keyRsa80Q(userId)] = rsa80.q.toString()
                mutable[keyRsa2048P(userId)] = rsa2048.p.toString()
                mutable[keyRsa2048Q(userId)] = rsa2048.q.toString()
                mutable[keyPqcPk(userId)] = pqc.publicKeyBase45
                mutable[keyPqcSk(userId)] = pqc.privateKeyBase45
            }

            LocalRsaKeyStoreData(
                rsa80KeyPair = rsa80,
                rsa2048KeyPair = rsa2048,
                pqcKeyPair = pqc
            )
        }

    suspend fun saveKeyPairForUser(userId: String, keyPair: RsaKeyPair) {
        context.walletDataStore.edit { prefs ->
            when (keyPair.bitSize) {
                RsaBitSize.RSA_80 -> {
                    prefs[keyRsa80P(userId)] = keyPair.p.toString()
                    prefs[keyRsa80Q(userId)] = keyPair.q.toString()
                }
                RsaBitSize.RSA_2048 -> {
                    prefs[keyRsa2048P(userId)] = keyPair.p.toString()
                    prefs[keyRsa2048Q(userId)] = keyPair.q.toString()
                }
            }
        }
    }

    suspend fun savePqcKeyPairForUser(userId: String, keyPair: PqcKeyPair) {
        context.walletDataStore.edit { prefs ->
            prefs[keyPqcPk(userId)] = keyPair.publicKeyBase45
            prefs[keyPqcSk(userId)] = keyPair.privateKeyBase45
        }
    }

    private fun restoreOrGenerate(
        bitSize: RsaBitSize,
        pStr: String?,
        qStr: String?
    ): RsaKeyPair {
        if (!pStr.isNullOrBlank() && !qStr.isNullOrBlank()) {
            val restored = runCatching {
                RsaCrypto.keyPairFromPrimes(bitSize, BigInteger(pStr), BigInteger(qStr))
            }.getOrNull()
            if (restored != null) return restored
        }
        return RsaCrypto.generateKeyPair(bitSize)
    }

    private fun restoreOrGeneratePqc(
        pkBase45: String?,
        skBase45: String?
    ): PqcKeyPair {
        if (!pkBase45.isNullOrBlank() && !skBase45.isNullOrBlank()) {
            val restored = runCatching {
                PqcCrypto.keyPairFromEncoded(
                    publicKeyBytes = Base45.decode(pkBase45),
                    privateKeyBytes = Base45.decode(skBase45)
                )
            }.getOrNull()
            if (restored != null) return restored
        }
        return PqcCrypto.generateKeyPair()
    }
}
