package com.example.data

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.crypto.Base45
import com.example.crypto.PqcCrypto
import com.example.crypto.PqcKeyPair
import com.example.crypto.PqcSignedPaymentPayload
import com.example.crypto.RsaBitSize
import com.example.crypto.RsaCrypto
import com.example.crypto.RsaKeyPair
import com.example.crypto.SignedPaymentPayload
import com.example.crypto.WalletCryptoMode
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

@Keep
@IgnoreExtraProperties
data class UserWalletDoc(
    val userId: String = "",
    val displayName: String = "",
    val balance: Double = 1000.0,
    val activeBitSize: String = RsaBitSize.RSA_80.name,
    val walletAddress: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PublicWalletDoc(
    @DocumentId val id: String = "",
    val walletAddress: String = "",
    val ownerUid: String = "",
    val bitSize: String = RsaBitSize.RSA_80.name,
    val algo: String = "RSA",
    val pk: String = "",
    val n: String = "",
    val e: String = "65537",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudTransferDoc(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val toUid: String = "",
    val fromAddress: String = "",
    val toAddress: String = "",
    val amount: Double = 0.0,
    val nonce: String = "",
    val algo: String = "RSA",
    val pk: String = "",
    val n: String = "",
    val e: String = "65537",
    val sig: String = "",
    val status: String = "UNCLAIMED",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SpentNonceDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nonce: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WalletTransactionDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val type: String = "SEND",
    val fromAddress: String = "",
    val toAddress: String = "",
    val amount: Double = 0.0,
    val nonce: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class OutgoingPaymentResult(
    val newBalance: BigDecimal,
    val deliveredToFirebaseUid: String?
)

data class SyncCloudResult(
    val wallet: UserWalletDoc?,
    val peerWallets: List<PublicWalletDoc>,
    val unclaimedTransfers: List<CloudTransferDoc>
)

class FirestoreWalletRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    suspend fun ensureWalletInitialized(
        userId: String,
        displayName: String?,
        initialBitSize: RsaBitSize,
        initialWalletAddress: String
    ): Result<UserWalletDoc> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            val docRef = db.collection("users").document(uid)
            val existingSnap = try {
                docRef.get(Source.SERVER).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                    docRef.get().await()
                } else {
                    throw e
                }
            }
            if (existingSnap.exists()) {
                val existingDoc = existingSnap.toObject(
                    UserWalletDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserWalletDoc(
                    userId = uid,
                    displayName = displayName.orEmpty().take(120),
                    balance = INITIAL_BALANCE.toDouble(),
                    activeBitSize = initialBitSize.name,
                    walletAddress = initialWalletAddress
                )
                return Result.success(existingDoc)
            }

            val cleanName = displayName?.trim()?.take(120).takeIf { !it.isNullOrEmpty() }
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "balance" to INITIAL_BALANCE.toDouble(),
                "activeBitSize" to initialBitSize.name,
                "walletAddress" to initialWalletAddress,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanName != null) {
                payload["displayName"] = cleanName
            }
            docRef.set(payload).await()
            Result.success(
                UserWalletDoc(
                    userId = uid,
                    displayName = cleanName.orEmpty(),
                    balance = INITIAL_BALANCE.toDouble(),
                    activeBitSize = initialBitSize.name,
                    walletAddress = initialWalletAddress
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun registerPublicWallet(userId: String, keyPair: RsaKeyPair): Result<Unit> {
        val docPath = "wallets/${keyPair.address}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val ref = db.collection("wallets").document(keyPair.address)
            val existingSnap = ref.get().await()
            if (!existingSnap.exists()) {
                ref.set(
                    mapOf(
                        "walletAddress" to keyPair.address,
                        "ownerUid" to uid,
                        "bitSize" to keyPair.bitSize.name,
                        "algo" to "RSA",
                        "n" to keyPair.n.toString(),
                        "e" to keyPair.e.toString(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else if (existingSnap.getString("ownerUid") == uid) {
                ref.update(
                    mapOf(
                        "bitSize" to keyPair.bitSize.name,
                        "algo" to "RSA",
                        "n" to keyPair.n.toString(),
                        "e" to keyPair.e.toString(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun registerPqcPublicWallet(userId: String, keyPair: PqcKeyPair): Result<Unit> {
        val docPath = "wallets/${keyPair.address}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val ref = db.collection("wallets").document(keyPair.address)
            val existingSnap = ref.get().await()
            if (!existingSnap.exists()) {
                ref.set(
                    mapOf(
                        "walletAddress" to keyPair.address,
                        "ownerUid" to uid,
                        "bitSize" to WalletCryptoMode.ML_DSA_44.name,
                        "algo" to PqcCrypto.ALGO_ML_DSA_44,
                        "pk" to keyPair.publicKeyBase45,
                        "n" to "",
                        "e" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else if (existingSnap.getString("ownerUid") == uid) {
                ref.update(
                    mapOf(
                        "bitSize" to WalletCryptoMode.ML_DSA_44.name,
                        "algo" to PqcCrypto.ALGO_ML_DSA_44,
                        "pk" to keyPair.publicKeyBase45,
                        "n" to "",
                        "e" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun lookupPublicWallet(walletAddress: String): PublicWalletDoc? {
        if (!walletAddress.matches(VALID_DOC_ID_REGEX)) return null
        return try {
            requireUserId()
            val snap = db.collection("wallets").document(walletAddress).get().await()
            if (snap.exists()) {
                snap.toObject(
                    PublicWalletDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            } else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "wallets/$walletAddress")
            null
        }
    }

    fun observePublicWallets(): Flow<List<PublicWalletDoc>> = flow {
        requireUserId()
        val colRef = db.collection("wallets")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PublicWalletDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeIncomingUnclaimedTransfers(userId: String): Flow<List<CloudTransferDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val query = db.collection("transfers")
            .whereEqualTo("toUid", uid)
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudTransferDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter { it.status == "UNCLAIMED" }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, "transfers")
                    }
                    throw error
                }
        )
    }

    fun observeWallet(userId: String): Flow<UserWalletDoc?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) {
                        null
                    } else {
                        snapshot.toObject(
                            UserWalletDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeSpentNonces(userId: String): Flow<Set<String>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val colRef = db.collection("users").document(uid).collection("spentNonces")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SpentNonceDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).mapNotNull { it.nonce.takeIf { n -> n.isNotBlank() } }.toSet()
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeTransactions(userId: String): Flow<List<WalletTransactionDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val colRef = db.collection("users").document(uid).collection("transactions")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        WalletTransactionDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun updateActiveKeyMetadata(
        userId: String,
        bitSize: RsaBitSize,
        walletAddress: String
    ): Result<Unit> = updateActiveModeMetadata(
        userId = userId,
        mode = WalletCryptoMode.fromRsaBitSize(bitSize),
        walletAddress = walletAddress
    )

    suspend fun updateActiveModeMetadata(
        userId: String,
        mode: WalletCryptoMode,
        walletAddress: String
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "activeBitSize" to mode.name,
                        "walletAddress" to walletAddress,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordOutgoingPayment(
        userId: String,
        signedPayload: SignedPaymentPayload
    ): Result<OutgoingPaymentResult> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val amountVal = signedPayload.amount.setScale(2, RoundingMode.HALF_UP)
            val walletRef = db.collection("users").document(uid)
            val txRef = walletRef.collection("transactions").document()
            val validDirId = signedPayload.to.matches(VALID_DOC_ID_REGEX)
            val recipientDirRef = if (validDirId) db.collection("wallets").document(signedPayload.to) else null
            val transferDocId = RsaCrypto.sha256Hex(signedPayload.nonce).take(32)
            val transferRef = db.collection("transfers").document(transferDocId)

            val result = db.runTransaction { txn ->
                val snap = txn.get(walletRef)
                val recipientSnap = recipientDirRef?.let { txn.get(it) }
                val recipientOwnerUid = recipientSnap?.getString("ownerUid")

                val currentNum = (snap.get("balance") as? Number)?.toDouble() ?: 0.0
                val currentBd = BigDecimal.valueOf(currentNum).setScale(2, RoundingMode.HALF_UP)
                if (currentBd < amountVal) {
                    throw IllegalStateException(
                        "Insufficient cloud balance (${currentBd.toPlainString()} COINS)."
                    )
                }
                val newBd = currentBd.subtract(amountVal).setScale(2, RoundingMode.HALF_UP)

                txn.update(
                    walletRef,
                    mapOf(
                        "balance" to newBd.toDouble(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                txn.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "type" to "SEND",
                        "fromAddress" to signedPayload.from.take(64),
                        "toAddress" to signedPayload.to.take(64),
                        "amount" to amountVal.toDouble(),
                        "nonce" to signedPayload.nonce.take(128),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                val deliveredToUid = if (!recipientOwnerUid.isNullOrBlank()) {
                    txn.set(
                        transferRef,
                        mapOf(
                            "fromUid" to uid,
                            "toUid" to recipientOwnerUid,
                            "fromAddress" to signedPayload.from.take(64),
                            "toAddress" to signedPayload.to.take(64),
                            "amount" to amountVal.toDouble(),
                            "nonce" to signedPayload.nonce.take(128),
                            "n" to signedPayload.n.toString().take(1024),
                            "e" to signedPayload.e.toString().take(32),
                            "sig" to signedPayload.sig.toString().take(1024),
                            "status" to "UNCLAIMED",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    recipientOwnerUid
                } else {
                    null
                }

                OutgoingPaymentResult(
                    newBalance = newBd,
                    deliveredToFirebaseUid = deliveredToUid
                )
            }.await()

            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordOutgoingPqcPayment(
        userId: String,
        signedPayload: PqcSignedPaymentPayload
    ): Result<OutgoingPaymentResult> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val amountVal = signedPayload.amount.setScale(2, RoundingMode.HALF_UP)
            val walletRef = db.collection("users").document(uid)
            val txRef = walletRef.collection("transactions").document()
            val validDirId = signedPayload.to.matches(VALID_DOC_ID_REGEX)
            val recipientDirRef = if (validDirId) db.collection("wallets").document(signedPayload.to) else null
            val transferDocId = RsaCrypto.sha256Hex(signedPayload.nonce).take(32)
            val transferRef = db.collection("transfers").document(transferDocId)

            val result = db.runTransaction { txn ->
                val snap = txn.get(walletRef)
                val recipientSnap = recipientDirRef?.let { txn.get(it) }
                val recipientOwnerUid = recipientSnap?.getString("ownerUid")

                val currentNum = (snap.get("balance") as? Number)?.toDouble() ?: 0.0
                val currentBd = BigDecimal.valueOf(currentNum).setScale(2, RoundingMode.HALF_UP)
                if (currentBd < amountVal) {
                    throw IllegalStateException(
                        "Insufficient cloud balance (${currentBd.toPlainString()} COINS)."
                    )
                }
                val newBd = currentBd.subtract(amountVal).setScale(2, RoundingMode.HALF_UP)

                txn.update(
                    walletRef,
                    mapOf(
                        "balance" to newBd.toDouble(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                txn.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "type" to "SEND",
                        "fromAddress" to signedPayload.from.take(64),
                        "toAddress" to signedPayload.to.take(64),
                        "amount" to amountVal.toDouble(),
                        "nonce" to signedPayload.nonce.take(128),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                val deliveredToUid = if (!recipientOwnerUid.isNullOrBlank()) {
                    txn.set(
                        transferRef,
                        mapOf(
                            "fromUid" to uid,
                            "toUid" to recipientOwnerUid,
                            "fromAddress" to signedPayload.from.take(64),
                            "toAddress" to signedPayload.to.take(64),
                            "amount" to amountVal.toDouble(),
                            "nonce" to signedPayload.nonce.take(128),
                            "algo" to PqcCrypto.ALGO_ML_DSA_44,
                            "pk" to signedPayload.publicKeyBase45.take(2500),
                            "n" to "",
                            "e" to "",
                            "sig" to signedPayload.signatureBase45.take(5000),
                            "status" to "UNCLAIMED",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    recipientOwnerUid
                } else {
                    null
                }

                OutgoingPaymentResult(
                    newBalance = newBd,
                    deliveredToFirebaseUid = deliveredToUid
                )
            }.await()

            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun claimIncomingTransfer(
        userId: String,
        transfer: CloudTransferDoc
    ): Result<BigDecimal> {
        val transferPath = "transfers/${transfer.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            check(transfer.toUid == uid) { "Cannot claim transfer belonging to another user." }

            val amountBd = BigDecimal.valueOf(transfer.amount).setScale(2, RoundingMode.HALF_UP)
            if (transfer.algo == PqcCrypto.ALGO_ML_DSA_44) {
                val pqcPayload = PqcSignedPaymentPayload(
                    algo = PqcCrypto.ALGO_ML_DSA_44,
                    from = transfer.fromAddress,
                    to = transfer.toAddress,
                    amount = amountBd,
                    nonce = transfer.nonce,
                    publicKeyBase45 = transfer.pk,
                    publicKeyBytes = Base45.decode(transfer.pk),
                    signatureBase45 = transfer.sig,
                    signatureBytes = Base45.decode(transfer.sig)
                )
                val pqcCheck = PqcCrypto.verifyTransaction(pqcPayload)
                if (!pqcCheck.isValid) {
                    throw IllegalStateException("Transfer failed ML-DSA-44 signature verification.")
                }
            } else {
                val payload = SignedPaymentPayload(
                    algo = "RSA",
                    from = transfer.fromAddress,
                    to = transfer.toAddress,
                    amount = amountBd,
                    nonce = transfer.nonce,
                    n = BigInteger(transfer.n),
                    e = BigInteger(transfer.e),
                    sig = BigInteger(transfer.sig)
                )
                val mathCheck = RsaCrypto.verifyTransaction(payload)
                if (!mathCheck.isValid) {
                    throw IllegalStateException("Transfer failed RSA signature verification.")
                }
            }

            val nonceDocId = RsaCrypto.sha256Hex(transfer.nonce).take(32)
            val walletRef = db.collection("users").document(uid)
            val nonceRef = walletRef.collection("spentNonces").document(nonceDocId)
            val txRef = walletRef.collection("transactions").document()
            val transferRef = db.collection("transfers").document(transfer.id)

            val updatedBalance = db.runTransaction { txn ->
                val transferSnap = txn.get(transferRef)
                if (!transferSnap.exists() || transferSnap.getString("status") != "UNCLAIMED") {
                    throw ReplayNonceException(transfer.nonce)
                }
                val existingNonce = txn.get(nonceRef)
                if (existingNonce.exists()) {
                    throw ReplayNonceException(transfer.nonce)
                }
                val walletSnap = txn.get(walletRef)
                val currentNum = (walletSnap.get("balance") as? Number)?.toDouble()
                    ?: INITIAL_BALANCE.toDouble()
                val currentBd = BigDecimal.valueOf(currentNum).setScale(2, RoundingMode.HALF_UP)
                val newBd = currentBd.add(amountBd).setScale(2, RoundingMode.HALF_UP)

                txn.update(
                    transferRef,
                    mapOf(
                        "status" to "CLAIMED",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (walletSnap.exists()) {
                    txn.update(
                        walletRef,
                        mapOf(
                            "balance" to newBd.toDouble(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    txn.set(
                        walletRef,
                        mapOf(
                            "userId" to uid,
                            "balance" to newBd.toDouble(),
                            "activeBitSize" to RsaBitSize.RSA_80.name,
                            "walletAddress" to transfer.toAddress.take(64),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                txn.set(
                    nonceRef,
                    mapOf(
                        "userId" to uid,
                        "nonce" to transfer.nonce.take(128),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                txn.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "type" to "RECEIVE",
                        "fromAddress" to transfer.fromAddress.take(64),
                        "toAddress" to transfer.toAddress.take(64),
                        "amount" to amountBd.toDouble(),
                        "nonce" to transfer.nonce.take(128),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                newBd
            }.await()

            Result.success(updatedBalance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, transferPath)
            Result.failure(e)
        }
    }

    suspend fun recordVerifiedCredit(
        userId: String,
        fromAddress: String,
        toAddress: String,
        amount: BigDecimal,
        nonce: String
    ): Result<BigDecimal> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val amountVal = amount.setScale(2, RoundingMode.HALF_UP)
            val nonceDocId = RsaCrypto.sha256Hex(nonce).take(32)
            val walletRef = db.collection("users").document(uid)
            val nonceRef = walletRef.collection("spentNonces").document(nonceDocId)
            val txRef = walletRef.collection("transactions").document()
            val transferRef = db.collection("transfers").document(nonceDocId)

            val updatedBalance = db.runTransaction { txn ->
                val existingNonce = txn.get(nonceRef)
                if (existingNonce.exists()) {
                    throw ReplayNonceException(nonce)
                }
                val transferSnap = txn.get(transferRef)
                val walletSnap = txn.get(walletRef)

                if (transferSnap.exists()) {
                    val status = transferSnap.getString("status")
                    if (status == "CLAIMED") {
                        throw ReplayNonceException(nonce)
                    }
                    if (transferSnap.getString("toUid") == uid && status == "UNCLAIMED") {
                        txn.update(
                            transferRef,
                            mapOf(
                                "status" to "CLAIMED",
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
                val currentNum = (walletSnap.get("balance") as? Number)?.toDouble() ?: 0.0
                val currentBd = BigDecimal.valueOf(currentNum).setScale(2, RoundingMode.HALF_UP)
                val newBd = currentBd.add(amountVal).setScale(2, RoundingMode.HALF_UP)

                txn.update(
                    walletRef,
                    mapOf(
                        "balance" to newBd.toDouble(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                txn.set(
                    nonceRef,
                    mapOf(
                        "userId" to uid,
                        "nonce" to nonce.take(128),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                txn.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "type" to "RECEIVE",
                        "fromAddress" to fromAddress.take(64),
                        "toAddress" to toAddress.take(64),
                        "amount" to amountVal.toDouble(),
                        "nonce" to nonce.take(128),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                newBd
            }.await()

            Result.success(updatedBalance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordTheftDrain(
        userId: String,
        fromAddress: String,
        toAddress: String,
        amount: BigDecimal,
        nonce: String
    ): Result<BigDecimal> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val amountVal = amount.setScale(2, RoundingMode.HALF_UP)
            val nonceDocId = RsaCrypto.sha256Hex(nonce).take(32)
            val walletRef = db.collection("users").document(uid)
            val nonceRef = walletRef.collection("spentNonces").document(nonceDocId)
            val txRef = walletRef.collection("transactions").document()

            val updatedBalance = db.runTransaction { txn ->
                val existingNonce = txn.get(nonceRef)
                if (existingNonce.exists()) {
                    throw ReplayNonceException(nonce)
                }
                val walletSnap = txn.get(walletRef)
                val currentNum = (walletSnap.get("balance") as? Number)?.toDouble() ?: 0.0
                val currentBd = BigDecimal.valueOf(currentNum).setScale(2, RoundingMode.HALF_UP)
                val deducted = amountVal.min(currentBd)
                val newBd = currentBd.subtract(deducted)
                    .max(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP)

                txn.update(
                    walletRef,
                    mapOf(
                        "balance" to newBd.toDouble(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                txn.set(
                    nonceRef,
                    mapOf(
                        "userId" to uid,
                        "nonce" to nonce.take(128),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                txn.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "type" to "THEFT_DRAIN",
                        "fromAddress" to fromAddress.take(64),
                        "toAddress" to toAddress.take(64),
                        "amount" to amountVal.toDouble(),
                        "nonce" to nonce.take(128),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                newBd
            }.await()

            Result.success(updatedBalance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordThirdPartyNonce(userId: String, nonce: String): Result<Unit> {
        val nonceDocId = RsaCrypto.sha256Hex(nonce).take(32)
        val docPath = "users/$userId/spentNonces/$nonceDocId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val nonceRef = db.collection("users").document(uid)
                .collection("spentNonces").document(nonceDocId)
            nonceRef.set(
                mapOf(
                    "userId" to uid,
                    "nonce" to nonce.take(128),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun resetDemoWallet(
        userId: String,
        rsa80Address: String
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val walletRef = db.collection("users").document(uid)
            val noncesSnap = walletRef.collection("spentNonces").get().await()

            val batch = db.batch()
            batch.update(
                walletRef,
                mapOf(
                    "balance" to INITIAL_BALANCE.toDouble(),
                    "activeBitSize" to RsaBitSize.RSA_80.name,
                    "walletAddress" to rsa80Address,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            noncesSnap.documents.forEach { doc -> batch.delete(doc.reference) }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncFromServer(
        userId: String,
        rsa80KeyPair: RsaKeyPair?,
        rsa2048KeyPair: RsaKeyPair?,
        pqcKeyPair: PqcKeyPair? = null
    ): Result<SyncCloudResult> {
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            rsa80KeyPair?.let { registerPublicWallet(uid, it) }
            rsa2048KeyPair?.let { registerPublicWallet(uid, it) }
            pqcKeyPair?.let { registerPqcPublicWallet(uid, it) }

            val walletSnap = db.collection("users").document(uid).get(Source.SERVER).await()
            val walletDoc = if (walletSnap.exists()) {
                walletSnap.toObject(
                    UserWalletDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            } else null

            val publicSnap = db.collection("wallets").get(Source.SERVER).await()
            val peers = publicSnap.toObjects(
                PublicWalletDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).filter { it.ownerUid != uid }
                .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }

            val transfersSnap = db.collection("transfers")
                .whereEqualTo("toUid", uid)
                .get(Source.SERVER)
                .await()
            val unclaimed = transfersSnap.toObjects(
                CloudTransferDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).filter { it.status == "UNCLAIMED" }

            Result.success(
                SyncCloudResult(
                    wallet = walletDoc,
                    peerWallets = peers,
                    unclaimedTransfers = unclaimed
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "users/$userId")
            Result.failure(e)
        }
    }

    companion object {
        val INITIAL_BALANCE: BigDecimal = BigDecimal("1000.00")
        private val VALID_DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
    }
}

class ReplayNonceException(val nonce: String) :
    IllegalStateException("Replay attack blocked: nonce '$nonce' already spent.")
