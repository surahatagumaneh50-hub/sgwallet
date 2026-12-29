package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.FirestoreWalletRepository
import com.example.data.WalletRepository
import com.example.qr.QrScannerOverlay
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.SendCoinsScreen
import com.example.ui.screens.VerifyPaymentScreen
import com.example.ui.screens.WalletReceiveScreen
import com.example.ui.screens.signOutFromGoogleAndFirebase
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberCyanContainer
import com.example.ui.theme.LegacyCoinTheme
import com.example.ui.theme.VaultObsidian
import com.example.ui.theme.VaultSurface
import com.example.viewmodel.WalletUiState
import com.example.viewmodel.WalletViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class WalletTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    WALLET(
        labelRes = R.string.tab_wallet,
        selectedIcon = Icons.Filled.AccountBalanceWallet,
        unselectedIcon = Icons.Outlined.AccountBalanceWallet,
        testTag = "nav_tab_wallet"
    ),
    SEND(
        labelRes = R.string.tab_send,
        selectedIcon = Icons.AutoMirrored.Filled.Send,
        unselectedIcon = Icons.AutoMirrored.Outlined.Send,
        testTag = "nav_tab_send"
    ),
    VERIFY(
        labelRes = R.string.tab_verify,
        selectedIcon = Icons.Filled.VerifiedUser,
        unselectedIcon = Icons.Outlined.VerifiedUser,
        testTag = "nav_tab_verify"
    )
}

enum class ActiveScannerMode {
    NONE,
    SCAN_RECEIVER,
    SCAN_PAYMENT
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LegacyCoinTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedWalletHost(
                currentUserId = user.uid,
                displayName = user.displayName,
                email = user.email
            )
        }
    }
}

@Composable
fun AuthenticatedWalletHost(
    currentUserId: String,
    displayName: String?,
    email: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: WalletViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                WalletViewModel(
                    localKeyRepository = WalletRepository(app.applicationContext),
                    firestoreRepository = FirestoreWalletRepository(db),
                    currentUserId = currentUserId,
                    initialDisplayName = displayName,
                    initialEmail = email
                )
            }
        }
    )

    LegacyCoinApp(
        viewModel = viewModel,
        onSignOut = {
            signOutFromGoogleAndFirebase(credentialManager, scope)
        }
    )
}

@Composable
fun LegacyCoinApp(
    viewModel: WalletViewModel,
    onSignOut: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(WalletTab.WALLET) }
    var scannerMode by rememberSaveable { mutableStateOf(ActiveScannerMode.NONE) }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 700.dp

            if (useNavigationRail) {
                Scaffold(
                    containerColor = VaultObsidian,
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        NavigationRail(containerColor = VaultSurface) {
                            WalletTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = CyberCyan,
                                        selectedTextColor = CyberCyan,
                                        indicatorColor = CyberCyanContainer
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            TabContentArea(
                                selectedTab = selectedTab,
                                uiState = uiState,
                                viewModel = viewModel,
                                onOpenReceiverScanner = { scannerMode = ActiveScannerMode.SCAN_RECEIVER },
                                onOpenPaymentScanner = { scannerMode = ActiveScannerMode.SCAN_PAYMENT },
                                onSignOut = onSignOut,
                                modifier = Modifier.widthIn(max = 640.dp)
                            )
                        }
                    }
                }
            } else {
                Scaffold(
                    containerColor = VaultObsidian,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        NavigationBar(containerColor = VaultSurface) {
                            WalletTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = CyberCyan,
                                        selectedTextColor = CyberCyan,
                                        indicatorColor = CyberCyanContainer
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        TabContentArea(
                            selectedTab = selectedTab,
                            uiState = uiState,
                            viewModel = viewModel,
                            onOpenReceiverScanner = { scannerMode = ActiveScannerMode.SCAN_RECEIVER },
                            onOpenPaymentScanner = { scannerMode = ActiveScannerMode.SCAN_PAYMENT },
                            onSignOut = onSignOut,
                            modifier = Modifier.widthIn(max = 600.dp)
                        )
                    }
                }
            }
        }

        if (scannerMode != ActiveScannerMode.NONE) {
            QrScannerOverlay(
                title = if (scannerMode == ActiveScannerMode.SCAN_RECEIVER) {
                    "Scan Receiver QR"
                } else {
                    "Scan Signed Payment QR"
                },
                subtitle = if (scannerMode == ActiveScannerMode.SCAN_RECEIVER) {
                    "Point camera at a LegacyCoin Receive QR code"
                } else {
                    "Point camera at a LegacyCoin Payment QR code"
                },
                onQrScanned = { rawValue ->
                    val mode = scannerMode
                    scannerMode = ActiveScannerMode.NONE
                    when (mode) {
                        ActiveScannerMode.SCAN_RECEIVER -> viewModel.onReceiverQrScanned(rawValue)
                        ActiveScannerMode.SCAN_PAYMENT -> viewModel.onPaymentQrScanned(rawValue)
                        ActiveScannerMode.NONE -> Unit
                    }
                },
                onDismiss = { scannerMode = ActiveScannerMode.NONE }
            )
        }
    }
}

@Composable
private fun TabContentArea(
    selectedTab: WalletTab,
    uiState: WalletUiState,
    viewModel: WalletViewModel,
    onOpenReceiverScanner: () -> Unit,
    onOpenPaymentScanner: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (uiState.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = CyberCyan)
        }
        return
    }

    when (selectedTab) {
        WalletTab.WALLET -> WalletReceiveScreen(
            uiState = uiState,
            onSelectCryptoMode = viewModel::selectCryptoMode,
            onSelectBitSize = viewModel::selectBitSize,
            onRegenerateKeyPair = viewModel::regenerateActiveKeyPair,
            onTogglePrivateKey = viewModel::togglePrivateKeyVisibility,
            onRunLiveFactorization = viewModel::runLiveFactorization,
            onSyncFromCloud = viewModel::syncFromFirebase,
            onResetDemo = viewModel::resetWalletBalanceAndNonces,
            onDismissIncomingNotice = viewModel::dismissIncomingNotice,
            onSignOut = onSignOut,
            modifier = modifier
        )

        WalletTab.SEND -> SendCoinsScreen(
            uiState = uiState,
            onOpenReceiverScanner = onOpenReceiverScanner,
            onRecipientChanged = viewModel::updateRecipientInput,
            onSelectPeerWallet = viewModel::selectRegisteredPeerWallet,
            onAmountChanged = viewModel::updateAmountInput,
            onSignAndCreatePaymentQr = viewModel::signAndCreatePaymentQr,
            modifier = modifier
        )

        WalletTab.VERIFY -> VerifyPaymentScreen(
            uiState = uiState,
            onOpenPaymentScanner = onOpenPaymentScanner,
            onVerifyJsonChanged = viewModel::updateVerifyJsonInput,
            onVerifyClicked = { viewModel.verifyPaymentJson() },
            onClearClicked = viewModel::clearVerificationState,
            onSimulatePeerPayment = viewModel::simulatePeerPayment,
            onSimulateTheftAttack = viewModel::simulateRsa80TheftAttack,
            modifier = modifier
        )
    }
}
