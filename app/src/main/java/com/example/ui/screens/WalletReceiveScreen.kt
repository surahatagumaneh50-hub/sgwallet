package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.crypto.PqcCrypto
import com.example.crypto.RsaBitSize
import com.example.crypto.WalletCryptoMode
import com.example.ui.components.BitSizeBadge
import com.example.ui.components.CopyableMonoField
import com.example.ui.components.CryptoModeBadge
import com.example.ui.components.QrCodeCard
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.AlertCrimsonContainer
import com.example.ui.theme.CoinGold
import com.example.ui.theme.CoinGoldContainer
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberCyanContainer
import com.example.ui.theme.MonoLargeStyle
import com.example.ui.theme.MonoValueStyle
import com.example.ui.theme.VaultOutline
import com.example.ui.theme.VaultSurface
import com.example.ui.theme.VaultSurfaceElevated
import com.example.ui.theme.VerifiedEmerald
import com.example.ui.theme.VerifiedEmeraldContainer
import com.example.viewmodel.WalletUiState
import kotlinx.coroutines.delay

@Composable
fun WalletReceiveScreen(
    uiState: WalletUiState,
    onSelectCryptoMode: (WalletCryptoMode) -> Unit,
    onSelectBitSize: (RsaBitSize) -> Unit = { onSelectCryptoMode(WalletCryptoMode.fromRsaBitSize(it)) },
    onRegenerateKeyPair: () -> Unit,
    onTogglePrivateKey: () -> Unit,
    onRunLiveFactorization: () -> Unit,
    onSyncFromCloud: () -> Unit,
    onResetDemo: () -> Unit,
    onDismissIncomingNotice: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val keyPair = uiState.activeKeyPair
    var addressCopied by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(addressCopied) {
        if (addressCopied) {
            delay(1600)
            addressCopied = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "LegacyCoin Vault",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CloudDone,
                        contentDescription = null,
                        tint = VerifiedEmerald,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = uiState.userEmail.ifBlank { uiState.userDisplayName.ifBlank { "Firebase Synced" } },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onSyncFromCloud,
                    enabled = !uiState.isSyncingFromCloud,
                    modifier = Modifier.testTag("sync_cloud_button")
                ) {
                    if (uiState.isSyncingFromCloud) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = CyberCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = "Refresh balance and transfers from Firebase",
                            tint = CyberCyan
                        )
                    }
                }
                IconButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = "Sign out of Google account",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        uiState.incomingCloudNotice?.let { notice ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDismissIncomingNotice),
                shape = RoundedCornerShape(12.dp),
                color = VerifiedEmeraldContainer,
                border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.7f))
            ) {
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = VerifiedEmerald,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        uiState.cloudSyncError?.let { errorMsg ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = AlertCrimsonContainer,
                border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.6f))
            ) {
                Text(
                    text = "Cloud sync notice: $errorMsg",
                    style = MaterialTheme.typography.bodySmall,
                    color = AlertCrimson,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Balance Hero Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = VaultSurface,
            border = BorderStroke(1.dp, VaultOutline)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                CoinGold.copy(alpha = 0.14f),
                                CyberCyan.copy(alpha = 0.06f),
                                VaultSurface
                            )
                        )
                    )
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "FIREBASE CLOUD BALANCE",
                            style = MaterialTheme.typography.labelMedium,
                            color = CoinGold
                        )
                        CryptoModeBadge(mode = uiState.activeMode)
                    }
                    Text(
                        text = uiState.formattedBalance,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("wallet_balance_text")
                    )

                    val displayedAddress = uiState.activeAddress
                    if (displayedAddress.isNotEmpty()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    copyToClipboard(context, "Wallet Address", displayedAddress)
                                    addressCopied = true
                                }
                                .minimumInteractiveComponentSize()
                                .testTag("wallet_address_copy_row"),
                            shape = RoundedCornerShape(12.dp),
                            color = VaultSurfaceElevated.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, VaultOutline)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (uiState.activeMode == WalletCryptoMode.ML_DSA_44) {
                                            "QUANTUM-SAFE WALLET ADDRESS"
                                        } else {
                                            "WALLET ADDRESS"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = displayedAddress,
                                        style = MonoLargeStyle,
                                        color = if (uiState.activeMode == WalletCryptoMode.ML_DSA_44) {
                                            VerifiedEmerald
                                        } else {
                                            CyberCyan
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("wallet_address_text")
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Icon(
                                    imageVector = if (addressCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = stringResource(R.string.cd_copy_value),
                                    tint = if (addressCopied) VerifiedEmerald else CyberCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bit-Size Selector Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = VaultSurface,
            border = BorderStroke(1.dp, VaultOutline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Cryptographic Signature Engine",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onRegenerateKeyPair,
                        enabled = !uiState.isGeneratingKey,
                        modifier = Modifier.testTag("regenerate_keypair_button")
                    ) {
                        if (uiState.isGeneratingKey) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = CyberCyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Autorenew,
                                contentDescription = "Generate new active keypair",
                                tint = CyberCyan
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BitSizeToggleChip(
                        label = "RSA-80",
                        sublabel = "40-bit p, q",
                        selected = uiState.activeMode == WalletCryptoMode.RSA_80,
                        accentColor = CoinGold,
                        containerColor = CoinGoldContainer,
                        onClick = { onSelectBitSize(RsaBitSize.RSA_80) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("toggle_rsa_80")
                    )
                    BitSizeToggleChip(
                        label = "RSA-2048",
                        sublabel = "1024-bit p, q",
                        selected = uiState.activeMode == WalletCryptoMode.RSA_2048,
                        accentColor = CyberCyan,
                        containerColor = CyberCyanContainer,
                        onClick = { onSelectBitSize(RsaBitSize.RSA_2048) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("toggle_rsa_2048")
                    )
                    BitSizeToggleChip(
                        label = "ML-DSA-44",
                        sublabel = "Quantum-Safe",
                        selected = uiState.activeMode == WalletCryptoMode.ML_DSA_44,
                        accentColor = VerifiedEmerald,
                        containerColor = VerifiedEmeraldContainer,
                        onClick = { onSelectCryptoMode(WalletCryptoMode.ML_DSA_44) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("toggle_ml_dsa_44")
                    )
                }

                // Live Size Comparison Banner
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VaultSurfaceElevated,
                    border = BorderStroke(1.dp, VaultOutline)
                ) {
                    val rsa80PkBytes = uiState.rsa80KeyPair?.n?.toByteArray()?.size ?: 10
                    val rsa2048PkBytes = uiState.rsa2048KeyPair?.n?.toByteArray()?.size ?: 256
                    val pqcPkBytes = uiState.pqcKeyPair?.publicKeyBytes?.size ?: PqcCrypto.PUBLIC_KEY_BYTES
                    val activeSizesText = when (uiState.activeMode) {
                        WalletCryptoMode.RSA_80 ->
                            "Active RSA-80: PK $rsa80PkBytes B • SK $rsa80PkBytes B • Sig $rsa80PkBytes B"
                        WalletCryptoMode.RSA_2048 ->
                            "Active RSA-2048: PK $rsa2048PkBytes B • SK ~256 B • Sig 256 B"
                        WalletCryptoMode.ML_DSA_44 ->
                            "Active ML-DSA-44: PK $pqcPkBytes B • SK ${PqcCrypto.PRIVATE_KEY_BYTES} B • Sig ${PqcCrypto.SIGNATURE_BYTES} B"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = activeSizesText,
                            style = MonoValueStyle,
                            color = when (uiState.activeMode) {
                                WalletCryptoMode.RSA_80 -> CoinGold
                                WalletCryptoMode.RSA_2048 -> CyberCyan
                                WalletCryptoMode.ML_DSA_44 -> VerifiedEmerald
                            }
                        )
                        Text(
                            text = "Compare: RSA-80 ($rsa80PkBytes B) vs RSA-2048 ($rsa2048PkBytes B) vs ML-DSA-44 ($pqcPkBytes B PK / ${PqcCrypto.SIGNATURE_BYTES} B Sig)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = when (uiState.activeMode) {
                        WalletCryptoMode.RSA_80 ->
                            "Educational Demo Mode: n is ~80 bits so live integer factorization of n into (p, q) can be demonstrated."
                        WalletCryptoMode.RSA_2048 ->
                            "Production RSA Mode: n is 2048 bits using two 1024-bit probable primes; classical factoring is infeasible (vulnerable only to future large-scale quantum Shor's)."
                        WalletCryptoMode.ML_DSA_44 ->
                            "NIST FIPS 204 Post-Quantum Mode: Module-Lattice Digital Signature Algorithm (ML-DSA-44). Immune to Shor's algorithm; keys encoded with Base45 + QR ErrorCorrectionLevel.L."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Receive QR Code Card
        if (uiState.receiveQrJson.isNotEmpty()) {
            QrCodeCard(
                bitmap = uiState.receiveQrBitmap,
                contentDescription = stringResource(R.string.cd_wallet_qr),
                caption = if (uiState.activeMode == WalletCryptoMode.ML_DSA_44) {
                    "ML-DSA-44 Receive QR: {\"algo\":\"ML-DSA-44\",\"addr\",\"pk\"(Base45)}"
                } else {
                    "Receive QR: {\"algo\":\"RSA\",\"addr\", \"n\", \"e\"}"
                },
                jsonPayload = uiState.receiveQrJson,
                copyTag = "copy_receive_qr_json"
            )
        }

        // Key Parameters Card
        if (keyPair != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = VaultSurface,
                border = BorderStroke(1.dp, VaultOutline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = CoinGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Cryptographic Key Material",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    CopyableMonoField(
                        label = "PUBLIC MODULUS n (${keyPair.n.bitLength()} bits)",
                        value = keyPair.n.toString(),
                        copyLabel = "RSA Modulus n",
                        testTag = "copy_public_n",
                        maxLines = 4
                    )

                    CopyableMonoField(
                        label = "PUBLIC EXPONENT e",
                        value = keyPair.e.toString(),
                        copyLabel = "RSA Exponent e",
                        testTag = "copy_public_e",
                        maxLines = 1
                    )

                    // Private Key d behind eye toggle
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PRIVATE EXPONENT d (KEEP SECRET)",
                                style = MaterialTheme.typography.labelMedium,
                                color = CoinGold
                            )
                            IconButton(
                                onClick = onTogglePrivateKey,
                                modifier = Modifier.testTag("toggle_private_key_button")
                            ) {
                                Icon(
                                    imageVector = if (uiState.isPrivateKeyVisible) {
                                        Icons.Default.VisibilityOff
                                    } else {
                                        Icons.Default.Visibility
                                    },
                                    contentDescription = stringResource(R.string.cd_toggle_private_key),
                                    tint = CoinGold
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(VaultSurfaceElevated)
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = if (uiState.isPrivateKeyVisible) {
                                    keyPair.d.toString()
                                } else {
                                    "•".repeat(28) + " (tap eye to reveal)"
                                },
                                style = MonoValueStyle,
                                color = if (uiState.isPrivateKeyVisible) {
                                    CoinGold
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = if (uiState.isPrivateKeyVisible) 6 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("private_key_d_text")
                            )
                        }
                    }

                    AnimatedVisibility(visible = uiState.isPrivateKeyVisible) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CopyableMonoField(
                                label = "PRIME FACTOR p (${keyPair.p.bitLength()} bits)",
                                value = keyPair.p.toString(),
                                copyLabel = "RSA Prime p",
                                testTag = "copy_prime_p",
                                maxLines = 3
                            )
                            CopyableMonoField(
                                label = "PRIME FACTOR q (${keyPair.q.bitLength()} bits)",
                                value = keyPair.q.toString(),
                                copyLabel = "RSA Prime q",
                                testTag = "copy_prime_q",
                                maxLines = 3
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onRunLiveFactorization,
                        enabled = !uiState.isFactorizing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("live_factorization_button"),
                        border = BorderStroke(1.dp, CoinGold.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoinGold)
                    ) {
                        if (uiState.isFactorizing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = CoinGold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Running Pollard's Rho on n...")
                        } else {
                            Icon(
                                imageVector = Icons.Default.LockOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Demonstrate Live Factorization of n")
                        }
                    }

                    uiState.factorizationResult?.let { cracked ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CoinGoldContainer,
                            border = BorderStroke(1.dp, CoinGold.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Factored n in ${cracked.elapsedMs} ms!",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CoinGold,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "p = ${cracked.p}",
                                    style = MonoValueStyle,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "q = ${cracked.q}",
                                    style = MonoValueStyle,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Recovered d = ${cracked.d}",
                                    style = MonoValueStyle,
                                    color = CoinGold
                                )
                            }
                        }
                    }

                    uiState.factorizationMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = CyberCyan
                        )
                    }
                }
            }
        } else if (uiState.activeMode == WalletCryptoMode.ML_DSA_44 && uiState.pqcKeyPair != null) {
            val pqc = uiState.pqcKeyPair
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = VaultSurface,
                border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = VerifiedEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "ML-DSA-44 Key Material (FIPS 204)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    CopyableMonoField(
                        label = "PUBLIC KEY pk (${pqc.publicKeyBytes.size} bytes • ${pqc.publicKeyBase45.length} Base45 chars)",
                        value = pqc.publicKeyBase45,
                        copyLabel = "ML-DSA-44 Public Key (Base45)",
                        testTag = "copy_pqc_public_key",
                        maxLines = 4
                    )

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PRIVATE KEY sk (${pqc.privateKeyBytes.size} bytes • KEEP SECRET)",
                                style = MaterialTheme.typography.labelMedium,
                                color = CoinGold
                            )
                            IconButton(
                                onClick = onTogglePrivateKey,
                                modifier = Modifier.testTag("toggle_private_key_button")
                            ) {
                                Icon(
                                    imageVector = if (uiState.isPrivateKeyVisible) {
                                        Icons.Default.VisibilityOff
                                    } else {
                                        Icons.Default.Visibility
                                    },
                                    contentDescription = stringResource(R.string.cd_toggle_private_key),
                                    tint = CoinGold
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(VaultSurfaceElevated)
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = if (uiState.isPrivateKeyVisible) {
                                    pqc.privateKeyBase45
                                } else {
                                    "•".repeat(28) + " (tap eye to reveal)"
                                },
                                style = MonoValueStyle,
                                color = if (uiState.isPrivateKeyVisible) {
                                    CoinGold
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = if (uiState.isPrivateKeyVisible) 5 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("private_key_d_text")
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VerifiedEmeraldContainer,
                        border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "Signature Size: ${PqcCrypto.SIGNATURE_BYTES} bytes • Resistant to Shor's Quantum Algorithm (Module-LWE / SIS Lattice Hardness).",
                            style = MaterialTheme.typography.bodySmall,
                            color = VerifiedEmerald,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // Explicit Demo Reset Control (never triggered accidentally by Refresh/Sync)
        OutlinedButton(
            onClick = { showResetConfirmDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("reset_wallet_button"),
            border = BorderStroke(1.dp, VaultOutline),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        ) {
            Icon(
                imageVector = Icons.Default.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Reset Demo Balance to 1000.00 COINS")
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            containerColor = VaultSurface,
            title = {
                Text(
                    text = "Reset Demo Balance?",
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "This resets your Firebase balance back to 1000.00 COINS and clears recorded spent nonces.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirmDialog = false
                        onResetDemo()
                    }
                ) {
                    Text("Reset to 1000", color = AlertCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text("Cancel", color = CyberCyan)
                }
            }
        )
    }
}

@Composable
private fun BitSizeToggleChip(
    label: String,
    sublabel: String,
    selected: Boolean,
    accentColor: androidx.compose.ui.graphics.Color,
    containerColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize(),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) containerColor else VaultSurfaceElevated,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accentColor else VaultOutline
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (selected) accentColor else VaultOutline)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) accentColor else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = sublabel,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
