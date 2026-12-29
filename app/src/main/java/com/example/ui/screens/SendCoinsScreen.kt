package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.crypto.PqcCrypto
import com.example.crypto.RsaCrypto
import com.example.crypto.WalletCryptoMode
import com.example.data.PublicWalletDoc
import com.example.ui.components.CryptoModeBadge
import com.example.ui.components.QrCodeCard
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.AlertCrimsonContainer
import com.example.ui.theme.CoinGold
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoValueStyle
import com.example.ui.theme.VaultObsidian
import com.example.ui.theme.VaultOutline
import com.example.ui.theme.VaultSurface
import com.example.ui.theme.VaultSurfaceElevated
import com.example.ui.theme.VerifiedEmerald
import com.example.ui.theme.VerifiedEmeraldContainer
import com.example.viewmodel.WalletUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SendCoinsScreen(
    uiState: WalletUiState,
    onOpenReceiverScanner: () -> Unit,
    onRecipientChanged: (String) -> Unit,
    onSelectPeerWallet: (PublicWalletDoc) -> Unit,
    onAmountChanged: (String) -> Unit,
    onSignAndCreatePaymentQr: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isPqcMode = uiState.activeMode == WalletCryptoMode.ML_DSA_44
    var fullPayloadCopied by remember { mutableStateOf(false) }

    LaunchedEffect(fullPayloadCopied) {
        if (fullPayloadCopied) {
            delay(1800)
            fullPayloadCopied = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Send Coins",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (isPqcMode) {
                        "Sign with ML-DSA-44 & transfer via Firebase + QR"
                    } else {
                        "Sign message & transfer via Firebase + QR"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            CryptoModeBadge(mode = uiState.activeMode)
        }

        // Sender Balance Banner
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = VaultSurface,
            border = BorderStroke(1.dp, VaultOutline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SIGNING AS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = uiState.activeAddress.ifEmpty { "..." },
                        style = MonoValueStyle,
                        color = if (isPqcMode) VerifiedEmerald else CyberCyan
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "CLOUD BALANCE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = uiState.formattedBalance,
                        style = MaterialTheme.typography.titleMedium,
                        color = CoinGold
                    )
                }
            }
        }

        // Recipient Card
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
                Text(
                    text = "1. Receiver Destination",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                OutlinedButton(
                    onClick = onOpenReceiverScanner,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("scan_receiver_qr_button"),
                    border = BorderStroke(1.dp, CyberCyan),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = stringResource(R.string.cd_scan_qr),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scan Receiver QR (RSA or ML-DSA-44)")
                }

                OutlinedTextField(
                    value = uiState.recipientInput,
                    onValueChange = onRecipientChanged,
                    label = { Text("Receiver Address or Receive QR JSON") },
                    placeholder = { Text("rsa1_... or pq1_...") },
                    textStyle = MonoValueStyle,
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyberCyan,
                        unfocusedBorderColor = VaultOutline,
                        focusedContainerColor = VaultSurfaceElevated,
                        unfocusedContainerColor = VaultSurfaceElevated
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recipient_address_input")
                )

                val matchedPeer = uiState.registeredPeerWallets.firstOrNull {
                    it.walletAddress == uiState.recipientInput.trim()
                }

                if (uiState.registeredPeerWallets.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Registered Firebase Wallets (${uiState.registeredPeerWallets.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            uiState.registeredPeerWallets.take(8).forEach { wallet ->
                                val selected = uiState.recipientInput.trim() == wallet.walletAddress
                                val modeLabel = when {
                                    wallet.algo == PqcCrypto.ALGO_ML_DSA_44 ||
                                        wallet.bitSize == WalletCryptoMode.ML_DSA_44.name -> "ML-DSA-44"
                                    else -> wallet.bitSize.replace("RSA_", "RSA-")
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectPeerWallet(wallet) },
                                    label = {
                                        Text(
                                            text = "${wallet.walletAddress} ($modeLabel)",
                                            style = MonoValueStyle
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CyberCyan.copy(alpha = 0.16f),
                                        selectedLabelColor = CyberCyan
                                    )
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "No other Google-signed wallets found in Firebase yet. Sign in with another Google account on a second device (or switch accounts) to enable instant cloud auto-claim.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (matchedPeer != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CloudDone,
                            contentDescription = null,
                            tint = VerifiedEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Firebase wallet verified — recipient receives coins automatically in real time",
                            style = MaterialTheme.typography.bodySmall,
                            color = VerifiedEmerald
                        )
                    }
                } else if (uiState.recipientInput.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = CoinGold,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Address not in Firebase /wallets yet — recipient can claim via Signed Payment QR",
                            style = MaterialTheme.typography.bodySmall,
                            color = CoinGold
                        )
                    }
                }

                if (uiState.scannedReceiver != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = VerifiedEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Verified receiver key (${uiState.scannedReceiver.n.bitLength()}-bit RSA)",
                            style = MaterialTheme.typography.bodySmall,
                            color = VerifiedEmerald
                        )
                    }
                } else if (uiState.scannedPqcReceiver != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = VerifiedEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Verified receiver key (ML-DSA-44 Quantum-Safe, ${uiState.scannedPqcReceiver.publicKeyBytes.size} B PK)",
                            style = MaterialTheme.typography.bodySmall,
                            color = VerifiedEmerald
                        )
                    }
                }
            }
        }

        // Amount & Sign Card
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
                Text(
                    text = if (isPqcMode) {
                        "2. Amount & ML-DSA-44 Lattice Signature"
                    } else {
                        "2. Amount & RSA Signature"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                OutlinedTextField(
                    value = uiState.amountInput,
                    onValueChange = onAmountChanged,
                    label = { Text("Amount (COINS)") },
                    placeholder = { Text("50") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CoinGold,
                        unfocusedBorderColor = VaultOutline,
                        focusedContainerColor = VaultSurfaceElevated,
                        unfocusedContainerColor = VaultSurfaceElevated
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("send_amount_input")
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("10", "50", "100", "250").forEach { preset ->
                        FilterChip(
                            selected = uiState.amountInput == preset,
                            onClick = { onAmountChanged(preset) },
                            label = { Text("$preset COINS") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyberCyan.copy(alpha = 0.16f),
                                selectedLabelColor = CyberCyan
                            )
                        )
                    }
                }

                uiState.sendError?.let { errorMsg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AlertCrimsonContainer,
                        border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = AlertCrimson,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        )
                    }
                }

                Button(
                    onClick = onSignAndCreatePaymentQr,
                    enabled = !uiState.isProcessingTransaction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("sign_create_payment_qr_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isPqcMode) VerifiedEmerald else CyberCyan,
                        contentColor = VaultObsidian
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (uiState.isProcessingTransaction) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = VaultObsidian
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Sending via Firebase...",
                            style = MaterialTheme.typography.labelLarge
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Draw,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPqcMode) {
                                "Sign with ML-DSA-44 & Create QR"
                            } else {
                                "Sign & Create Payment QR"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // Delivery status notice
        uiState.sendDeliveryNotice?.let { notice ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = VerifiedEmeraldContainer,
                border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudDone,
                        contentDescription = null,
                        tint = VerifiedEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Signed Payment QR Output (RSA or ML-DSA-44)
        val rsaPayload = uiState.signedPaymentPayload
        val pqcPayload = uiState.signedPqcPaymentPayload
        val signedJson = uiState.signedPaymentJson

        AnimatedVisibility(
            visible = signedJson != null && (rsaPayload != null || pqcPayload != null)
        ) {
            if (signedJson != null && (rsaPayload != null || pqcPayload != null)) {
                val amountStr = rsaPayload?.let { RsaCrypto.canonicalAmountString(it.amount) }
                    ?: pqcPayload?.let { RsaCrypto.canonicalAmountString(it.amount) }
                    .orEmpty()

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    QrCodeCard(
                        bitmap = uiState.signedPaymentQrBitmap,
                        contentDescription = stringResource(R.string.cd_payment_qr),
                        caption = if (pqcPayload != null) {
                            if (uiState.signedPaymentQrIsCompactRef) {
                                "ML-DSA-44 Payment QR (Base45 sig + Firebase PK ref) • $amountStr COINS"
                            } else {
                                "ML-DSA-44 Quantum-Safe Payment QR (Base45 EC-L) • $amountStr COINS"
                            }
                        } else {
                            "Signed Payment QR • $amountStr COINS"
                        },
                        jsonPayload = signedJson,
                        copyTag = "copy_signed_payment_json"
                    )

                    OutlinedButton(
                        onClick = {
                            copyToClipboard(context, "LegacyCoin Payment JSON", signedJson)
                            fullPayloadCopied = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("copy_full_payment_payload_button"),
                        border = BorderStroke(
                            1.dp,
                            if (fullPayloadCopied) VerifiedEmerald else CyberCyan
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (fullPayloadCopied) VerifiedEmerald else CyberCyan
                        )
                    ) {
                        Icon(
                            imageVector = if (fullPayloadCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_value),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (fullPayloadCopied) {
                                "Copied Full Payment Payload!"
                            } else {
                                "Copy Payload (${signedJson.length} chars)"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    if (rsaPayload != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = VaultSurface,
                            border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.4f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "RSA Signature Proof (sig = H(m)^d mod n)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = VerifiedEmerald
                                )
                                Text(
                                    text = "Message: ${RsaCrypto.buildTransactionMessage(rsaPayload.from, rsaPayload.to, rsaPayload.amount, rsaPayload.nonce)}",
                                    style = MonoValueStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Nonce: ${rsaPayload.nonce}",
                                    style = MonoValueStyle,
                                    color = CyberCyan
                                )
                                Text(
                                    text = "sig: ${rsaPayload.sig}",
                                    style = MonoValueStyle,
                                    color = CoinGold,
                                    maxLines = 3
                                )
                            }
                        }
                    } else if (pqcPayload != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = VaultSurface,
                            border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.4f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "ML-DSA-44 Lattice Signature Proof (FIPS 204)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = VerifiedEmerald
                                )
                                Text(
                                    text = "Key/Sig Size: ${pqcPayload.publicKeyBytes.size} B pk • ${pqcPayload.signatureBytes.size} B sig",
                                    style = MonoValueStyle,
                                    color = CyberCyan
                                )
                                Text(
                                    text = "Message: ${RsaCrypto.buildTransactionMessage(pqcPayload.from, pqcPayload.to, pqcPayload.amount, pqcPayload.nonce)}",
                                    style = MonoValueStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Nonce: ${pqcPayload.nonce}",
                                    style = MonoValueStyle,
                                    color = CyberCyan
                                )
                                Text(
                                    text = "sig (Base45): ${pqcPayload.signatureBase45}",
                                    style = MonoValueStyle,
                                    color = CoinGold,
                                    maxLines = 3
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}
