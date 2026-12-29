package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.Base45
import com.example.crypto.FactorizationResult
import com.example.crypto.PqcCrypto
import com.example.crypto.PqcKeyPair
import com.example.crypto.PqcReceiveQrPayload
import com.example.crypto.PqcSignedPaymentPayload
import com.example.crypto.PqcVerificationResult
import com.example.crypto.ReceiveQrPayload
import com.example.crypto.RsaBitSize
import com.example.crypto.RsaCrypto
import com.example.crypto.RsaKeyPair
import com.example.crypto.SignatureVerificationResult
import com.example.crypto.SignedPaymentPayload
import com.example.crypto.WalletCryptoMode
import com.example.data.CloudTransferDoc
import com.example.data.FirestoreWalletRepository
import com.example.data.PublicWalletDoc
import com.example.data.ReplayNonceException
import com.example.data.WalletRepository
import com.example.data.WalletTransactionDoc
import com.example.qr.QrCodeGenerator
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Collections

sealed interface VerificationOutcome {
    data class Credited(
        val payload: SignedPaymentPayload,
        val mathDetails: SignatureVerificationResult,
        val newBalance: BigDecimal
    ) : VerificationOutcome

    data class CompromiseAlert(
        val payload: SignedPaymentPayload,
        val mathDetails: SignatureVerificationResult,
        val deductedAmount: BigDecimal,
        val newBalance: BigDecimal,
        val headline: String = COMPROMISE_HEADLINE
    ) : VerificationOutcome

    data class ValidThirdParty(
        val payload: SignedPaymentPayload,
        val mathDetails: SignatureVerificationResult
    ) : VerificationOutcome

    data class ReplayBlocked(
        val nonce: String,
        val payload: SignedPaymentPayload
    ) : VerificationOutcome

    data class InvalidSignature(
        val payload: SignedPaymentPayload,
        val mathDetails: SignatureVerificationResult
    ) : VerificationOutcome

    data class PqcCredited(
        val payload: PqcSignedPaymentPayload,
        val pqcDetails: PqcVerificationResult,
        val newBalance: BigDecimal
    ) : VerificationOutcome

    data class PqcValidThirdParty(
        val payload: PqcSignedPaymentPayload,
        val pqcDetails: PqcVerificationResult
    ) : VerificationOutcome

    data class PqcReplayBlocked(
        val nonce: String,
        val payload: PqcSignedPaymentPayload
    ) : VerificationOutcome

    data class PqcInvalidSignature(
        val payload: PqcSignedPaymentPayload?,
        val pqcDetails: PqcVerificationResult?,
        val headline: String = PQC_ATTACK_BLOCKED_HEADLINE
    ) : VerificationOutcome

    data class ParseError(val message: String) : VerificationOutcome

    companion object {
        const val COMPROMISE_HEADLINE =
            "\uD83D\uDEA8 UNAUTHORIZED VALID SIGNATURE DETECTED! PRIVATE KEY COMPROMISED!"
        const val PQC_ATTACK_BLOCKED_HEADLINE =
            "\uD83D\uDEE1\uFE0F ATTACK BLOCKED: Invalid ML-DSA Lattice Signature!"
    }
}

data class WalletUiState(
    val isLoading: Boolean = true,
    val isSyncingFromCloud: Boolean = false,
    val isGeneratingKey: Boolean = false,
    val isProcessingTransaction: Boolean = false,
    val userDisplayName: String = "",
    val userEmail: String = "",
    val cloudSyncError: String? = null,
    val incomingCloudNotice: String? = null,
    val activeMode: WalletCryptoMode = WalletCryptoMode.RSA_80,
    val activeBitSize: RsaBitSize = RsaBitSize.RSA_80,
    val rsa80KeyPair: RsaKeyPair? = null,
    val rsa2048KeyPair: RsaKeyPair? = null,
    val pqcKeyPair: PqcKeyPair? = null,
    val balance: BigDecimal = FirestoreWalletRepository.INITIAL_BALANCE,
    val isPrivateKeyVisible: Boolean = false,
    val receiveQrJson: String = "",
    val receiveQrBitmap: Bitmap? = null,
    val usedNonces: Set<String> = emptySet(),
    val transactions: List<WalletTransactionDoc> = emptyList(),
    val registeredPeerWallets: List<PublicWalletDoc> = emptyList(),
    // Live RSA-80 factorization lab
    val isFactorizing: Boolean = false,
    val factorizationResult: FactorizationResult? = null,
    val factorizationMessage: String? = null,
    // Send Coins tab
    val recipientInput: String = "",
    val scannedReceiver: ReceiveQrPayload? = null,
    val scannedPqcReceiver: PqcReceiveQrPayload? = null,
    val amountInput: String = "",
    val sendError: String? = null,
    val sendDeliveryNotice: String? = null,
    val signedPaymentPayload: SignedPaymentPayload? = null,
    val signedPqcPaymentPayload: PqcSignedPaymentPayload? = null,
    val signedPaymentJson: String? = null,
    val signedPaymentQrBitmap: Bitmap? = null,
    val signedPaymentQrIsCompactRef: Boolean = false,
    // Receive / Verify tab
    val verifyJsonInput: String = "",
    val verificationOutcome: VerificationOutcome? = null,
    val isSimulatingAttack: Boolean = false
) {
    val activeKeyPair: RsaKeyPair?
        get() = when (activeMode) {
            WalletCryptoMode.RSA_80 -> rsa80KeyPair
            WalletCryptoMode.RSA_2048 -> rsa2048KeyPair
            WalletCryptoMode.ML_DSA_44 -> null
        }

    val activeAddress: String
        get() = when (activeMode) {
            WalletCryptoMode.RSA_80 -> rsa80KeyPair?.address.orEmpty()
            WalletCryptoMode.RSA_2048 -> rsa2048KeyPair?.address.orEmpty()
            WalletCryptoMode.ML_DSA_44 -> pqcKeyPair?.address.orEmpty()
        }

    val formattedBalance: String
        get() = balance.setScale(2, RoundingMode.HALF_UP).toPlainString() + " COINS"
}

class WalletViewModel(
    private val localKeyRepository: WalletRepository,
    private val firestoreRepository: FirestoreWalletRepository,
    private val currentUserId: String,
    private val initialDisplayName: String?,
    private val initialEmail: String?
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        WalletUiState(
            userDisplayName = initialDisplayName.orEmpty(),
            userEmail = initialEmail.orEmpty()
        )
    )
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

    private val claimingTransferIds: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())

    init {
        initializeWalletAndObserve()
    }

    private fun initializeWalletAndObserve() {
        viewModelScope.launch {
            val localKeys = localKeyRepository.loadOrCreateKeysForUser(currentUserId)
            val initResult = firestoreRepository.ensureWalletInitialized(
                userId = currentUserId,
                displayName = initialDisplayName,
                initialBitSize = RsaBitSize.RSA_80,
                initialWalletAddress = localKeys.rsa80KeyPair.address
            )

            // Register RSA-80, RSA-2048, and ML-DSA-44 public addresses in /wallets so peers
            // can resolve any wallet mode by address and send transferable coins via Firebase.
            val reg80 = firestoreRepository.registerPublicWallet(currentUserId, localKeys.rsa80KeyPair)
            val reg2048 = firestoreRepository.registerPublicWallet(currentUserId, localKeys.rsa2048KeyPair)
            val regPqc = firestoreRepository.registerPqcPublicWallet(currentUserId, localKeys.pqcKeyPair)
            val firstError = initResult.exceptionOrNull()
                ?: reg80.exceptionOrNull()
                ?: reg2048.exceptionOrNull()
                ?: regPqc.exceptionOrNull()

            val initialMode = WalletCryptoMode.fromStorageName(initResult.getOrNull()?.activeBitSize)
            val initialBitSize = initialMode.toRsaBitSizeOrNull() ?: RsaBitSize.RSA_80
            val initialBalance = initResult.getOrNull()?.balance?.let {
                BigDecimal.valueOf(it).setScale(2, RoundingMode.HALF_UP)
            } ?: FirestoreWalletRepository.INITIAL_BALANCE

            val (receiveJson, receiveBitmap) = buildReceiveQr(
                mode = initialMode,
                rsa80 = localKeys.rsa80KeyPair,
                rsa2048 = localKeys.rsa2048KeyPair,
                pqc = localKeys.pqcKeyPair
            )

            _uiState.update {
                it.copy(
                    isLoading = false,
                    cloudSyncError = firstError?.localizedMessage,
                    activeMode = initialMode,
                    activeBitSize = initialBitSize,
                    rsa80KeyPair = localKeys.rsa80KeyPair,
                    rsa2048KeyPair = localKeys.rsa2048KeyPair,
                    pqcKeyPair = localKeys.pqcKeyPair,
                    balance = initialBalance,
                    receiveQrJson = receiveJson,
                    receiveQrBitmap = receiveBitmap
                )
            }

            startRealtimeObservers()
        }
    }

    private suspend fun buildReceiveQr(
        mode: WalletCryptoMode,
        rsa80: RsaKeyPair,
        rsa2048: RsaKeyPair,
        pqc: PqcKeyPair
    ): Pair<String, Bitmap?> {
        return when (mode) {
            WalletCryptoMode.RSA_80 -> {
                val json = RsaCrypto.encodeReceiveQrJson(rsa80)
                json to QrCodeGenerator.generateQrBitmap(json)
            }
            WalletCryptoMode.RSA_2048 -> {
                val json = RsaCrypto.encodeReceiveQrJson(rsa2048)
                json to QrCodeGenerator.generateQrBitmap(json)
            }
            WalletCryptoMode.ML_DSA_44 -> {
                val json = PqcCrypto.encodeReceiveQrJson(pqc)
                json to QrCodeGenerator.generateQrBitmap(
                    content = json,
                    lowErrorCorrectionCompact = true
                )
            }
        }
    }

    private fun startRealtimeObservers() {
        viewModelScope.launch {
            firestoreRepository.observeWallet(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing wallet", rootError)
                    _uiState.update {
                        it.copy(cloudSyncError = rootError.message ?: "Failed to sync cloud balance")
                    }
                }
                .collect { walletDoc ->
                    if (walletDoc != null) {
                        val cloudBalance = BigDecimal.valueOf(walletDoc.balance)
                            .setScale(2, RoundingMode.HALF_UP)
                        _uiState.update {
                            it.copy(
                                balance = cloudBalance,
                                cloudSyncError = null
                            )
                        }
                    }
                }
        }

        viewModelScope.launch {
            firestoreRepository.observeSpentNonces(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing spent nonces", firestoreError ?: error)
                }
                .collect { nonces ->
                    _uiState.update { it.copy(usedNonces = nonces) }
                }
        }

        viewModelScope.launch {
            firestoreRepository.observeTransactions(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing transactions", firestoreError ?: error)
                }
                .collect { txs ->
                    _uiState.update { it.copy(transactions = txs) }
                }
        }

        viewModelScope.launch {
            firestoreRepository.observePublicWallets()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing public wallets", firestoreError ?: error)
                }
                .collect { wallets ->
                    val peers = wallets.filter { it.ownerUid != currentUserId }
                    _uiState.update { it.copy(registeredPeerWallets = peers) }
                }
        }

        viewModelScope.launch {
            firestoreRepository.observeIncomingUnclaimedTransfers(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing incoming transfers", rootError)
                    _uiState.update {
                        it.copy(
                            cloudSyncError = rootError.localizedMessage
                                ?: "Failed to listen for incoming transfers"
                        )
                    }
                }
                .collect { pendingList ->
                    processPendingIncomingTransfers(pendingList)
                }
        }
    }

    private fun processPendingIncomingTransfers(pendingList: List<CloudTransferDoc>) {
        pendingList.forEach { transfer ->
            if (claimingTransferIds.add(transfer.id)) {
                viewModelScope.launch {
                    try {
                        val claimRes = firestoreRepository.claimIncomingTransfer(
                            userId = currentUserId,
                            transfer = transfer
                        )
                        if (claimRes.isSuccess) {
                            val amountStr = BigDecimal.valueOf(transfer.amount)
                                .setScale(2, RoundingMode.HALF_UP)
                                .toPlainString()
                            _uiState.update {
                                it.copy(
                                    balance = claimRes.getOrThrow(),
                                    cloudSyncError = null,
                                    incomingCloudNotice = "Received +$amountStr COINS from ${transfer.fromAddress} via Firebase (${transfer.algo})!"
                                )
                            }
                        } else {
                            val err = claimRes.exceptionOrNull()
                            if (err != null && err !is ReplayNonceException) {
                                _uiState.update {
                                    it.copy(
                                        cloudSyncError = err.localizedMessage
                                            ?: "Failed to claim incoming Firebase transfer."
                                    )
                                }
                            }
                        }
                    } finally {
                        claimingTransferIds.remove(transfer.id)
                    }
                }
            }
        }
    }

    fun syncFromFirebase() {
        val current = _uiState.value
        if (current.isSyncingFromCloud) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSyncingFromCloud = true,
                    cloudSyncError = null
                )
            }
            val res = firestoreRepository.syncFromServer(
                userId = currentUserId,
                rsa80KeyPair = current.rsa80KeyPair,
                rsa2048KeyPair = current.rsa2048KeyPair,
                pqcKeyPair = current.pqcKeyPair
            )
            if (res.isFailure) {
                _uiState.update {
                    it.copy(
                        isSyncingFromCloud = false,
                        cloudSyncError = res.exceptionOrNull()?.localizedMessage
                            ?: "Could not reach Firebase server."
                    )
                }
                return@launch
            }
            val sync = res.getOrThrow()
            val serverBalance = sync.wallet?.balance?.let {
                BigDecimal.valueOf(it).setScale(2, RoundingMode.HALF_UP)
            } ?: _uiState.value.balance

            _uiState.update {
                it.copy(
                    isSyncingFromCloud = false,
                    balance = serverBalance,
                    registeredPeerWallets = sync.peerWallets,
                    cloudSyncError = null,
                    incomingCloudNotice = if (sync.unclaimedTransfers.isEmpty()) {
                        "Synced live balance from Firebase: ${serverBalance.toPlainString()} COINS"
                    } else {
                        it.incomingCloudNotice
                    }
                )
            }
            if (sync.unclaimedTransfers.isNotEmpty()) {
                processPendingIncomingTransfers(sync.unclaimedTransfers)
            }
        }
    }

    fun dismissIncomingNotice() {
        _uiState.update { it.copy(incomingCloudNotice = null) }
    }

    fun selectCryptoMode(mode: WalletCryptoMode) {
        val current = _uiState.value
        if (current.activeMode == mode) return
        val rsa80 = current.rsa80KeyPair ?: return
        val rsa2048 = current.rsa2048KeyPair ?: return
        val pqc = current.pqcKeyPair ?: return

        viewModelScope.launch {
            val (receiveJson, receiveBitmap) = buildReceiveQr(
                mode = mode,
                rsa80 = rsa80,
                rsa2048 = rsa2048,
                pqc = pqc
            )
            val newAddress = when (mode) {
                WalletCryptoMode.RSA_80 -> rsa80.address
                WalletCryptoMode.RSA_2048 -> rsa2048.address
                WalletCryptoMode.ML_DSA_44 -> pqc.address
            }

            _uiState.update {
                it.copy(
                    activeMode = mode,
                    activeBitSize = mode.toRsaBitSizeOrNull() ?: it.activeBitSize,
                    isPrivateKeyVisible = false,
                    receiveQrJson = receiveJson,
                    receiveQrBitmap = receiveBitmap,
                    factorizationResult = null,
                    factorizationMessage = null
                )
            }

            when (mode) {
                WalletCryptoMode.RSA_80 -> firestoreRepository.registerPublicWallet(currentUserId, rsa80)
                WalletCryptoMode.RSA_2048 -> firestoreRepository.registerPublicWallet(currentUserId, rsa2048)
                WalletCryptoMode.ML_DSA_44 -> firestoreRepository.registerPqcPublicWallet(currentUserId, pqc)
            }
            val res = firestoreRepository.updateActiveModeMetadata(
                userId = currentUserId,
                mode = mode,
                walletAddress = newAddress
            )
            if (res.isFailure) {
                _uiState.update {
                    it.copy(cloudSyncError = res.exceptionOrNull()?.localizedMessage)
                }
            }
        }
    }

    fun selectBitSize(bitSize: RsaBitSize) {
        selectCryptoMode(WalletCryptoMode.fromRsaBitSize(bitSize))
    }

    fun regenerateActiveKeyPair() {
        val state = _uiState.value
        if (state.isGeneratingKey) return
        val mode = state.activeMode

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGeneratingKey = true,
                    factorizationResult = null,
                    factorizationMessage = null
                )
            }

            if (mode == WalletCryptoMode.ML_DSA_44) {
                val newPqc = withContext(Dispatchers.Default) {
                    PqcCrypto.generateKeyPair()
                }
                localKeyRepository.savePqcKeyPairForUser(currentUserId, newPqc)
                val receiveJson = PqcCrypto.encodeReceiveQrJson(newPqc)
                val receiveBitmap = QrCodeGenerator.generateQrBitmap(
                    content = receiveJson,
                    lowErrorCorrectionCompact = true
                )
                firestoreRepository.registerPqcPublicWallet(currentUserId, newPqc)
                firestoreRepository.updateActiveModeMetadata(
                    userId = currentUserId,
                    mode = WalletCryptoMode.ML_DSA_44,
                    walletAddress = newPqc.address
                )
                _uiState.update { current ->
                    current.copy(
                        isGeneratingKey = false,
                        pqcKeyPair = newPqc,
                        receiveQrJson = receiveJson,
                        receiveQrBitmap = receiveBitmap,
                        isPrivateKeyVisible = false
                    )
                }
            } else {
                val bitSize = mode.toRsaBitSizeOrNull() ?: RsaBitSize.RSA_80
                val newPair = withContext(Dispatchers.Default) {
                    RsaCrypto.generateKeyPair(bitSize)
                }
                localKeyRepository.saveKeyPairForUser(currentUserId, newPair)
                val receiveJson = RsaCrypto.encodeReceiveQrJson(newPair)
                val receiveBitmap = QrCodeGenerator.generateQrBitmap(receiveJson)

                firestoreRepository.registerPublicWallet(currentUserId, newPair)
                firestoreRepository.updateActiveModeMetadata(
                    userId = currentUserId,
                    mode = mode,
                    walletAddress = newPair.address
                )

                _uiState.update { current ->
                    current.copy(
                        isGeneratingKey = false,
                        rsa80KeyPair = if (bitSize == RsaBitSize.RSA_80) newPair else current.rsa80KeyPair,
                        rsa2048KeyPair = if (bitSize == RsaBitSize.RSA_2048) newPair else current.rsa2048KeyPair,
                        receiveQrJson = receiveJson,
                        receiveQrBitmap = receiveBitmap,
                        isPrivateKeyVisible = false
                    )
                }
            }
        }
    }

    fun togglePrivateKeyVisibility() {
        _uiState.update { it.copy(isPrivateKeyVisible = !it.isPrivateKeyVisible) }
    }

    fun runLiveFactorization() {
        val keyPair = _uiState.value.activeKeyPair ?: return
        if (_uiState.value.isFactorizing) return

        if (keyPair.bitSize == RsaBitSize.RSA_2048) {
            _uiState.update {
                it.copy(
                    factorizationResult = null,
                    factorizationMessage = "RSA-2048 uses two 1024-bit primes (2048-bit modulus). Factoring n on-device is computationally infeasible (~10^30+ operations)."
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isFactorizing = true,
                    factorizationResult = null,
                    factorizationMessage = null
                )
            }
            val result = withContext(Dispatchers.Default) {
                RsaCrypto.factorizeRsa80(keyPair.n, keyPair.e)
            }
            _uiState.update {
                it.copy(
                    isFactorizing = false,
                    factorizationResult = result,
                    factorizationMessage = if (result == null) {
                        "Factorization hit iteration budget; retry to factor this 80-bit modulus."
                    } else null
                )
            }
        }
    }

    fun updateRecipientInput(value: String) {
        val trimmed = value.trim()
        if (trimmed.startsWith("{")) {
            val parsedRsa = RsaCrypto.parseReceiveQrJson(trimmed).getOrNull()
            if (parsedRsa != null) {
                _uiState.update {
                    it.copy(
                        recipientInput = parsedRsa.addr,
                        scannedReceiver = parsedRsa,
                        scannedPqcReceiver = null,
                        sendError = null
                    )
                }
                return
            }
            val parsedPqc = PqcCrypto.parseReceiveQrJson(trimmed).getOrNull()
            if (parsedPqc != null) {
                _uiState.update {
                    it.copy(
                        recipientInput = parsedPqc.addr,
                        scannedReceiver = null,
                        scannedPqcReceiver = parsedPqc,
                        sendError = null
                    )
                }
                return
            }
        }
        _uiState.update {
            it.copy(
                recipientInput = value,
                scannedReceiver = if (it.scannedReceiver?.addr == trimmed) it.scannedReceiver else null,
                scannedPqcReceiver = if (it.scannedPqcReceiver?.addr == trimmed) it.scannedPqcReceiver else null,
                sendError = null
            )
        }
    }

    fun selectRegisteredPeerWallet(wallet: PublicWalletDoc) {
        if (wallet.algo == PqcCrypto.ALGO_ML_DSA_44 || wallet.bitSize == WalletCryptoMode.ML_DSA_44.name) {
            val pqcPayload = runCatching {
                val bytes = Base45.decode(wallet.pk)
                PqcReceiveQrPayload(
                    algo = PqcCrypto.ALGO_ML_DSA_44,
                    addr = wallet.walletAddress,
                    publicKeyBase45 = wallet.pk,
                    publicKeyBytes = bytes
                )
            }.getOrNull()
            _uiState.update {
                it.copy(
                    recipientInput = wallet.walletAddress,
                    scannedReceiver = null,
                    scannedPqcReceiver = pqcPayload,
                    sendError = null
                )
            }
            return
        }

        val parsedN = runCatching { java.math.BigInteger(wallet.n) }.getOrNull()
        val parsedE = runCatching { java.math.BigInteger(wallet.e) }.getOrNull()
        val receivePayload = if (parsedN != null && parsedE != null) {
            ReceiveQrPayload(
                algo = "RSA",
                addr = wallet.walletAddress,
                n = parsedN,
                e = parsedE
            )
        } else null

        _uiState.update {
            it.copy(
                recipientInput = wallet.walletAddress,
                scannedReceiver = receivePayload,
                scannedPqcReceiver = null,
                sendError = null
            )
        }
    }

    fun onReceiverQrScanned(raw: String) {
        val parsedRsa = RsaCrypto.parseReceiveQrJson(raw)
        if (parsedRsa.isSuccess) {
            val payload = parsedRsa.getOrThrow()
            _uiState.update {
                it.copy(
                    recipientInput = payload.addr,
                    scannedReceiver = payload,
                    scannedPqcReceiver = null,
                    sendError = null
                )
            }
            return
        }

        val parsedPqc = PqcCrypto.parseReceiveQrJson(raw)
        if (parsedPqc.isSuccess) {
            val payload = parsedPqc.getOrThrow()
            _uiState.update {
                it.copy(
                    recipientInput = payload.addr,
                    scannedReceiver = null,
                    scannedPqcReceiver = payload,
                    sendError = null
                )
            }
            return
        }

        val trimmed = raw.trim()
        if (trimmed.startsWith("rsa1_") || trimmed.startsWith("pq1_")) {
            _uiState.update {
                it.copy(
                    recipientInput = trimmed,
                    scannedReceiver = null,
                    scannedPqcReceiver = null,
                    sendError = null
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    sendError = "Scanned QR is not a valid LegacyCoin RSA or ML-DSA-44 Receive QR payload."
                )
            }
        }
    }

    fun updateAmountInput(value: String) {
        _uiState.update { it.copy(amountInput = value, sendError = null) }
    }

    fun signAndCreatePaymentQr() {
        val state = _uiState.value
        if (state.isProcessingTransaction) return
        val toAddress = state.recipientInput.trim()

        if (toAddress.isEmpty()) {
            _uiState.update { it.copy(sendError = "Scan a receiver QR or enter a recipient address.") }
            return
        }

        val amount = runCatching { BigDecimal(state.amountInput.trim()) }.getOrNull()
        if (amount == null || amount <= BigDecimal.ZERO) {
            _uiState.update { it.copy(sendError = "Enter a valid coin amount greater than 0.") }
            return
        }

        if (amount > state.balance) {
            _uiState.update {
                it.copy(sendError = "Insufficient balance (${state.formattedBalance} available).")
            }
            return
        }

        if (state.activeMode == WalletCryptoMode.ML_DSA_44) {
            val pqcKey = state.pqcKeyPair ?: return
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        isProcessingTransaction = true,
                        sendError = null,
                        sendDeliveryNotice = null
                    )
                }
                val signedPqc = withContext(Dispatchers.Default) {
                    PqcCrypto.signTransaction(
                        keyPair = pqcKey,
                        toAddress = toAddress,
                        amount = amount
                    )
                }
                val txResult = firestoreRepository.recordOutgoingPqcPayment(
                    userId = currentUserId,
                    signedPayload = signedPqc
                )
                if (txResult.isFailure) {
                    _uiState.update {
                        it.copy(
                            isProcessingTransaction = false,
                            sendError = txResult.exceptionOrNull()?.localizedMessage
                                ?: "Failed to update Firebase balance."
                        )
                    }
                    return@launch
                }

                val outcome = txResult.getOrThrow()
                val fullJson = PqcCrypto.encodeSignedPaymentJson(signedPqc)
                val fullBitmap = QrCodeGenerator.generateQrBitmap(
                    content = fullJson,
                    lowErrorCorrectionCompact = true
                )
                val isCompactRef = fullBitmap == null
                val qrBitmap = fullBitmap ?: QrCodeGenerator.generateQrBitmap(
                    content = PqcCrypto.encodeCompactPaymentQrJson(signedPqc),
                    lowErrorCorrectionCompact = true
                )

                val deliveryMsg = if (outcome.deliveredToFirebaseUid != null) {
                    "Quantum-safe ML-DSA-44 transfer sent to ${signedPqc.to} via Firebase! Recipient will auto-claim upon lattice verification."
                } else {
                    "Signed with ML-DSA-44 (${PqcCrypto.SIGNATURE_BYTES}-byte signature). Copy the full JSON payload or scan the QR on the receiver."
                }

                _uiState.update {
                    it.copy(
                        isProcessingTransaction = false,
                        balance = outcome.newBalance,
                        sendError = null,
                        sendDeliveryNotice = deliveryMsg,
                        signedPaymentPayload = null,
                        signedPqcPaymentPayload = signedPqc,
                        signedPaymentJson = fullJson,
                        signedPaymentQrBitmap = qrBitmap,
                        signedPaymentQrIsCompactRef = isCompactRef
                    )
                }
            }
            return
        }

        val keyPair = state.activeKeyPair ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessingTransaction = true,
                    sendError = null,
                    sendDeliveryNotice = null
                )
            }
            val signed = withContext(Dispatchers.Default) {
                RsaCrypto.signTransaction(
                    keyPair = keyPair,
                    toAddress = toAddress,
                    amount = amount
                )
            }

            val txResult = firestoreRepository.recordOutgoingPayment(
                userId = currentUserId,
                signedPayload = signed
            )

            if (txResult.isFailure) {
                _uiState.update {
                    it.copy(
                        isProcessingTransaction = false,
                        sendError = txResult.exceptionOrNull()?.localizedMessage
                            ?: "Failed to update Firebase balance."
                    )
                }
                return@launch
            }

            val outcome = txResult.getOrThrow()
            val json = RsaCrypto.encodeSignedPaymentJson(signed)
            val qrBitmap = QrCodeGenerator.generateQrBitmap(json)
            val deliveryMsg = if (outcome.deliveredToFirebaseUid != null) {
                "Transfer sent to Firebase wallet ${signed.to}. Recipient's Firebase balance will credit automatically upon RSA verification!"
            } else {
                "Address not registered in Firebase directory yet — share the Signed Payment QR for the receiver to scan & verify."
            }

            _uiState.update {
                it.copy(
                    isProcessingTransaction = false,
                    balance = outcome.newBalance,
                    sendError = null,
                    sendDeliveryNotice = deliveryMsg,
                    signedPaymentPayload = signed,
                    signedPqcPaymentPayload = null,
                    signedPaymentJson = json,
                    signedPaymentQrBitmap = qrBitmap,
                    signedPaymentQrIsCompactRef = false
                )
            }
        }
    }

    fun updateVerifyJsonInput(value: String) {
        _uiState.update { it.copy(verifyJsonInput = value) }
    }

    fun onPaymentQrScanned(raw: String) {
        _uiState.update { it.copy(verifyJsonInput = raw) }
        verifyPaymentJson(raw)
    }

    fun verifyPaymentJson(rawInput: String = _uiState.value.verifyJsonInput) {
        val detectedAlgo = runCatching {
            JSONObject(rawInput.trim()).optString("algo", "RSA").trim()
        }.getOrElse { "" }

        if (detectedAlgo.equals(PqcCrypto.ALGO_ML_DSA_44, ignoreCase = true) ||
            detectedAlgo.equals(PqcCrypto.ALGO_ML_DSA_44_REF, ignoreCase = true)
        ) {
            verifyPqcPaymentJson(rawInput, detectedAlgo)
            return
        }

        val parsedResult = RsaCrypto.parseSignedPaymentJson(rawInput)
        if (parsedResult.isFailure) {
            _uiState.update {
                it.copy(
                    verificationOutcome = VerificationOutcome.ParseError(
                        parsedResult.exceptionOrNull()?.message
                            ?: "Invalid JSON payment payload."
                    )
                )
            }
            return
        }

        val payload = parsedResult.getOrThrow()
        val state = _uiState.value

        if (payload.nonce in state.usedNonces) {
            _uiState.update {
                it.copy(
                    verificationOutcome = VerificationOutcome.ReplayBlocked(
                        nonce = payload.nonce,
                        payload = payload
                    )
                )
            }
            return
        }

        val ownKeys = listOfNotNull(state.rsa80KeyPair, state.rsa2048KeyPair)
        val matchingOwnSender = ownKeys.firstOrNull { it.address == payload.from }

        viewModelScope.launch {
            if (matchingOwnSender != null) {
                val mathCheck = RsaCrypto.verifyTransaction(
                    payload = payload,
                    overridePublicN = matchingOwnSender.n,
                    overridePublicE = matchingOwnSender.e
                )
                val matchesOwnPublicKey =
                    payload.n == matchingOwnSender.n && payload.e == matchingOwnSender.e

                if (mathCheck.isValid && matchesOwnPublicKey) {
                    val drainResult = firestoreRepository.recordTheftDrain(
                        userId = currentUserId,
                        fromAddress = payload.from,
                        toAddress = payload.to,
                        amount = payload.amount,
                        nonce = payload.nonce
                    )
                    if (drainResult.isFailure) {
                        val err = drainResult.exceptionOrNull()
                        if (err is ReplayNonceException) {
                            _uiState.update {
                                it.copy(
                                    verificationOutcome = VerificationOutcome.ReplayBlocked(
                                        nonce = payload.nonce,
                                        payload = payload
                                    )
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    verificationOutcome = VerificationOutcome.ParseError(
                                        err?.localizedMessage ?: "Failed to record transaction in Firebase."
                                    )
                                )
                            }
                        }
                        return@launch
                    }

                    val newBalance = drainResult.getOrThrow()
                    _uiState.update {
                        it.copy(
                            balance = newBalance,
                            usedNonces = it.usedNonces + payload.nonce,
                            verificationOutcome = VerificationOutcome.CompromiseAlert(
                                payload = payload,
                                mathDetails = mathCheck,
                                deductedAmount = payload.amount,
                                newBalance = newBalance
                            )
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            verificationOutcome = VerificationOutcome.InvalidSignature(
                                payload = payload,
                                mathDetails = mathCheck
                            )
                        )
                    }
                }
                return@launch
            }

            val mathCheck = RsaCrypto.verifyTransaction(payload)
            if (!mathCheck.isValid) {
                _uiState.update {
                    it.copy(
                        verificationOutcome = VerificationOutcome.InvalidSignature(
                            payload = payload,
                            mathDetails = mathCheck
                        )
                    )
                }
                return@launch
            }

            val myActiveAddress = state.activeKeyPair?.address
            val isForMyWallet = payload.to == myActiveAddress ||
                ownKeys.any { it.address == payload.to }

            if (isForMyWallet) {
                val creditResult = firestoreRepository.recordVerifiedCredit(
                    userId = currentUserId,
                    fromAddress = payload.from,
                    toAddress = payload.to,
                    amount = payload.amount,
                    nonce = payload.nonce
                )
                if (creditResult.isFailure) {
                    val err = creditResult.exceptionOrNull()
                    if (err is ReplayNonceException) {
                        _uiState.update {
                            it.copy(
                                verificationOutcome = VerificationOutcome.ReplayBlocked(
                                    nonce = payload.nonce,
                                    payload = payload
                                )
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                verificationOutcome = VerificationOutcome.ParseError(
                                    err?.localizedMessage ?: "Failed to credit Firebase balance."
                                )
                            )
                        }
                    }
                    return@launch
                }

                val newBalance = creditResult.getOrThrow()
                _uiState.update {
                    it.copy(
                        balance = newBalance,
                        usedNonces = it.usedNonces + payload.nonce,
                        verificationOutcome = VerificationOutcome.Credited(
                            payload = payload,
                            mathDetails = mathCheck,
                            newBalance = newBalance
                        )
                    )
                }
            } else {
                firestoreRepository.recordThirdPartyNonce(currentUserId, payload.nonce)
                _uiState.update {
                    it.copy(
                        usedNonces = it.usedNonces + payload.nonce,
                        verificationOutcome = VerificationOutcome.ValidThirdParty(
                            payload = payload,
                            mathDetails = mathCheck
                        )
                    )
                }
            }
        }
    }

    private fun verifyPqcPaymentJson(rawInput: String, detectedAlgo: String) {
        viewModelScope.launch {
            val state = _uiState.value
            val payload = if (detectedAlgo.equals(PqcCrypto.ALGO_ML_DSA_44_REF, ignoreCase = true)) {
                val compactRes = PqcCrypto.parseCompactPaymentRefJson(rawInput)
                if (compactRes.isFailure) {
                    _uiState.update {
                        it.copy(
                            verificationOutcome = VerificationOutcome.PqcInvalidSignature(
                                payload = null,
                                pqcDetails = null
                            )
                        )
                    }
                    return@launch
                }
                val compact = compactRes.getOrThrow()
                val senderWallet = if (compact.from == state.pqcKeyPair?.address) {
                    PublicWalletDoc(
                        walletAddress = compact.from,
                        pk = state.pqcKeyPair.publicKeyBase45
                    )
                } else {
                    state.registeredPeerWallets.firstOrNull { it.walletAddress == compact.from }
                        ?: firestoreRepository.lookupPublicWallet(compact.from)
                }
                if (senderWallet == null || senderWallet.pk.isBlank()) {
                    _uiState.update {
                        it.copy(
                            verificationOutcome = VerificationOutcome.ParseError(
                                "Compact ML-DSA-44 QR scanned, but sender public key for ${compact.from} was not found in Firebase. Paste the full ML-DSA-44 JSON payload."
                            )
                        )
                    }
                    return@launch
                }
                val pkBytes = runCatching { Base45.decode(senderWallet.pk) }.getOrNull()
                if (pkBytes == null) {
                    _uiState.update {
                        it.copy(
                            verificationOutcome = VerificationOutcome.PqcInvalidSignature(
                                payload = null,
                                pqcDetails = null
                            )
                        )
                    }
                    return@launch
                }
                PqcSignedPaymentPayload(
                    algo = PqcCrypto.ALGO_ML_DSA_44,
                    from = compact.from,
                    to = compact.to,
                    amount = compact.amount,
                    nonce = compact.nonce,
                    publicKeyBase45 = senderWallet.pk,
                    publicKeyBytes = pkBytes,
                    signatureBase45 = compact.signatureBase45,
                    signatureBytes = compact.signatureBytes
                )
            } else {
                val parsed = PqcCrypto.parseSignedPaymentJson(rawInput)
                if (parsed.isFailure) {
                    _uiState.update {
                        it.copy(
                            verificationOutcome = VerificationOutcome.PqcInvalidSignature(
                                payload = null,
                                pqcDetails = null
                            )
                        )
                    }
                    return@launch
                }
                parsed.getOrThrow()
            }

            if (payload.nonce in state.usedNonces) {
                _uiState.update {
                    it.copy(
                        verificationOutcome = VerificationOutcome.PqcReplayBlocked(
                            nonce = payload.nonce,
                            payload = payload
                        )
                    )
                }
                return@launch
            }

            val pqcCheck = withContext(Dispatchers.Default) {
                PqcCrypto.verifyTransaction(payload)
            }
            if (!pqcCheck.isValid) {
                _uiState.update {
                    it.copy(
                        verificationOutcome = VerificationOutcome.PqcInvalidSignature(
                            payload = payload,
                            pqcDetails = pqcCheck
                        )
                    )
                }
                return@launch
            }

            val ownAddresses = listOfNotNull(
                state.rsa80KeyPair?.address,
                state.rsa2048KeyPair?.address,
                state.pqcKeyPair?.address
            )
            val isForMyWallet = payload.to == state.activeAddress || payload.to in ownAddresses

            if (isForMyWallet) {
                val creditResult = firestoreRepository.recordVerifiedCredit(
                    userId = currentUserId,
                    fromAddress = payload.from,
                    toAddress = payload.to,
                    amount = payload.amount,
                    nonce = payload.nonce
                )
                if (creditResult.isFailure) {
                    val err = creditResult.exceptionOrNull()
                    if (err is ReplayNonceException) {
                        _uiState.update {
                            it.copy(
                                verificationOutcome = VerificationOutcome.PqcReplayBlocked(
                                    nonce = payload.nonce,
                                    payload = payload
                                )
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                verificationOutcome = VerificationOutcome.ParseError(
                                    err?.localizedMessage ?: "Failed to credit Firebase balance."
                                )
                            )
                        }
                    }
                    return@launch
                }

                val newBalance = creditResult.getOrThrow()
                _uiState.update {
                    it.copy(
                        balance = newBalance,
                        usedNonces = it.usedNonces + payload.nonce,
                        verificationOutcome = VerificationOutcome.PqcCredited(
                            payload = payload,
                            pqcDetails = pqcCheck,
                            newBalance = newBalance
                        )
                    )
                }
            } else {
                firestoreRepository.recordThirdPartyNonce(currentUserId, payload.nonce)
                _uiState.update {
                    it.copy(
                        usedNonces = it.usedNonces + payload.nonce,
                        verificationOutcome = VerificationOutcome.PqcValidThirdParty(
                            payload = payload,
                            pqcDetails = pqcCheck
                        )
                    )
                }
            }
        }
    }

    fun simulatePeerPayment() {
        val state = _uiState.value
        val myAddress = state.activeAddress
        if (myAddress.isEmpty()) return

        if (state.activeMode == WalletCryptoMode.ML_DSA_44) {
            viewModelScope.launch {
                val signedJson = withContext(Dispatchers.Default) {
                    val peerKey = PqcCrypto.generateKeyPair()
                    val payload = PqcCrypto.signTransaction(
                        keyPair = peerKey,
                        toAddress = myAddress,
                        amount = BigDecimal("50")
                    )
                    PqcCrypto.encodeSignedPaymentJson(payload)
                }
                _uiState.update { it.copy(verifyJsonInput = signedJson) }
                verifyPaymentJson(signedJson)
            }
            return
        }

        viewModelScope.launch {
            val signedJson = withContext(Dispatchers.Default) {
                val peerKey = RsaCrypto.generateKeyPair(RsaBitSize.RSA_80)
                val payload = RsaCrypto.signTransaction(
                    keyPair = peerKey,
                    toAddress = myAddress,
                    amount = BigDecimal("50")
                )
                RsaCrypto.encodeSignedPaymentJson(payload)
            }
            _uiState.update { it.copy(verifyJsonInput = signedJson) }
            verifyPaymentJson(signedJson)
        }
    }

    fun simulateRsa80TheftAttack() {
        val state = _uiState.value
        if (state.activeMode == WalletCryptoMode.ML_DSA_44) {
            simulateForgedPqcAttack()
            return
        }
        val activeKey = state.activeKeyPair ?: return
        if (state.isSimulatingAttack) return

        if (activeKey.bitSize != RsaBitSize.RSA_80) {
            _uiState.update {
                it.copy(
                    verificationOutcome = VerificationOutcome.ParseError(
                        "Switch to RSA-80 Demo Mode to run the live factorization key-theft attack. RSA-2048 resists factoring!"
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSimulatingAttack = true) }
            val forgedJson = withContext(Dispatchers.Default) {
                val cracked = RsaCrypto.factorizeRsa80(activeKey.n, activeKey.e)
                    ?: return@withContext null
                val stolenKeyPair = RsaKeyPair(
                    bitSize = RsaBitSize.RSA_80,
                    p = cracked.p,
                    q = cracked.q,
                    n = activeKey.n,
                    e = activeKey.e,
                    d = cracked.d,
                    address = activeKey.address
                )
                val drainTx = RsaCrypto.signTransaction(
                    keyPair = stolenKeyPair,
                    toAddress = "rsa1_attacker_drain",
                    amount = BigDecimal("150")
                )
                RsaCrypto.encodeSignedPaymentJson(drainTx)
            }
            _uiState.update { it.copy(isSimulatingAttack = false) }
            if (forgedJson == null) {
                _uiState.update {
                    it.copy(
                        verificationOutcome = VerificationOutcome.ParseError(
                            "Factorization attempt timed out; tap again to retry."
                        )
                    )
                }
            } else {
                _uiState.update { it.copy(verifyJsonInput = forgedJson) }
                verifyPaymentJson(forgedJson)
            }
        }
    }

    private fun simulateForgedPqcAttack() {
        val pqcKey = _uiState.value.pqcKeyPair ?: return
        if (_uiState.value.isSimulatingAttack) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSimulatingAttack = true) }
            val forgedJson = withContext(Dispatchers.Default) {
                val attackerKey = PqcCrypto.generateKeyPair()
                val forgedSig = PqcCrypto.signTransaction(
                    keyPair = attackerKey,
                    toAddress = "pq1_attacker_drain",
                    amount = BigDecimal("150")
                )
                val spoofedPayload = forgedSig.copy(
                    from = pqcKey.address,
                    publicKeyBase45 = pqcKey.publicKeyBase45,
                    publicKeyBytes = pqcKey.publicKeyBytes
                )
                PqcCrypto.encodeSignedPaymentJson(spoofedPayload)
            }
            _uiState.update { it.copy(isSimulatingAttack = false, verifyJsonInput = forgedJson) }
            verifyPaymentJson(forgedJson)
        }
    }

    fun clearVerificationState() {
        _uiState.update {
            it.copy(
                verifyJsonInput = "",
                verificationOutcome = null
            )
        }
    }

    fun resetWalletBalanceAndNonces() {
        viewModelScope.launch {
            val rsa80 = _uiState.value.rsa80KeyPair ?: return@launch
            val result = firestoreRepository.resetDemoWallet(
                userId = currentUserId,
                rsa80Address = rsa80.address
            )
            if (result.isFailure) {
                _uiState.update {
                    it.copy(
                        cloudSyncError = result.exceptionOrNull()?.localizedMessage
                            ?: "Failed to reset cloud wallet."
                    )
                }
                return@launch
            }
            val receiveJson = RsaCrypto.encodeReceiveQrJson(rsa80)
            val receiveBitmap = QrCodeGenerator.generateQrBitmap(receiveJson)
            _uiState.update {
                it.copy(
                    activeMode = WalletCryptoMode.RSA_80,
                    activeBitSize = RsaBitSize.RSA_80,
                    balance = FirestoreWalletRepository.INITIAL_BALANCE,
                    usedNonces = emptySet(),
                    receiveQrJson = receiveJson,
                    receiveQrBitmap = receiveBitmap,
                    signedPaymentPayload = null,
                    signedPqcPaymentPayload = null,
                    signedPaymentJson = null,
                    signedPaymentQrBitmap = null,
                    signedPaymentQrIsCompactRef = false,
                    verificationOutcome = null,
                    verifyJsonInput = "",
                    sendError = null,
                    sendDeliveryNotice = null,
                    incomingCloudNotice = null,
                    cloudSyncError = null,
                    factorizationResult = null,
                    factorizationMessage = null
                )
            }
        }
    }

    private companion object {
        const val TAG = "WalletViewModel"
    }
}
