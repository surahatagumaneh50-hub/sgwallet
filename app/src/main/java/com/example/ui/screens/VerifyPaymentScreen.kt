package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.crypto.RsaCrypto
import com.example.crypto.WalletCryptoMode
import com.example.ui.components.CryptoModeBadge
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.AlertCrimsonContainer
import com.example.ui.theme.AlertCrimsonOnContainer
import com.example.ui.theme.CoinGold
import com.example.ui.theme.CoinGoldContainer
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoValueStyle
import com.example.ui.theme.VaultObsidian
import com.example.ui.theme.VaultOutline
import com.example.ui.theme.VaultSurface
import com.example.ui.theme.VaultSurfaceElevated
import com.example.ui.theme.VerifiedEmerald
import com.example.ui.theme.VerifiedEmeraldContainer
import com.example.ui.theme.VerifiedEmeraldOnContainer
import com.example.viewmodel.VerificationOutcome
import com.example.viewmodel.WalletUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VerifyPaymentScreen(
    uiState: WalletUiState,
    onOpenPaymentScanner: () -> Unit,
    onVerifyJsonChanged: (String) -> Unit,
    onVerifyClicked: () -> Unit,
    onClearClicked: () -> Unit,
    onSimulatePeerPayment: () -> Unit,
    onSimulateTheftAttack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isPqcMode = uiState.activeMode == WalletCryptoMode.ML_DSA_44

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
                    text = "Verify Payment",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Auto-detects RSA & ML-DSA-44 + Network Node Guard",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            CryptoModeBadge(mode = uiState.activeMode)
        }

        // Scan or Paste Card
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
                Button(
                    onClick = onOpenPaymentScanner,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("scan_payment_qr_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberCyan,
                        contentColor = VaultObsidian
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = stringResource(R.string.cd_scan_qr),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Scan Payment QR",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedTextField(
                    value = uiState.verifyJsonInput,
                    onValueChange = onVerifyJsonChanged,
                    label = { Text("Or Paste Signed Payment JSON (RSA or ML-DSA-44)") },
                    placeholder = {
                        Text("{\"algo\":\"RSA\" or \"ML-DSA-44\",\"from\":\"...\",\"to\":\"...\",...}")
                    },
                    textStyle = MonoValueStyle,
                    minLines = 3,
                    maxLines = 6,
                    trailingIcon = {
                        if (uiState.verifyJsonInput.isNotEmpty()) {
                            IconButton(onClick = onClearClicked) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Clear JSON input"
                                )
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyberCyan,
                        unfocusedBorderColor = VaultOutline,
                        focusedContainerColor = VaultSurfaceElevated,
                        unfocusedContainerColor = VaultSurfaceElevated
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("verify_json_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                            if (!clipText.isNullOrBlank()) {
                                onVerifyJsonChanged(clipText)
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("paste_payload_button"),
                        border = BorderStroke(1.dp, VaultOutline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = "Paste Payload",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Paste")
                    }

                    OutlinedButton(
                        onClick = onVerifyClicked,
                        enabled = uiState.verifyJsonInput.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("verify_payment_button"),
                        border = BorderStroke(1.dp, CyberCyan),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Verify Signature & Process")
                    }
                }
            }
        }

        // Verification Outcome Card
        AnimatedVisibility(visible = uiState.verificationOutcome != null) {
            uiState.verificationOutcome?.let { outcome ->
                VerificationOutcomeCard(outcome = outcome)
            }
        }

        // Cryptographic Demo Lab (real BigInteger & ML-DSA-44 simulation for single-device testing)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = VaultSurface,
            border = BorderStroke(1.dp, VaultOutline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Science,
                        contentDescription = null,
                        tint = CoinGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Single-Device Crypto Lab",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = if (isPqcMode) {
                        "Test real ML-DSA-44 FIPS 204 lattice verification and forged-signature attack blocking on this device."
                    } else {
                        "Test real BigInteger verification and the RSA-80 key-theft network check directly on this device."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onSimulatePeerPayment,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("simulate_peer_payment_button"),
                        border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = VerifiedEmerald)
                    ) {
                        Text("Peer +50", style = MaterialTheme.typography.labelLarge)
                    }

                    OutlinedButton(
                        onClick = onSimulateTheftAttack,
                        enabled = !uiState.isSimulatingAttack,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("simulate_theft_attack_button"),
                        border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson)
                    ) {
                        if (uiState.isSimulatingAttack) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = AlertCrimson
                            )
                        } else {
                            Text(
                                text = if (isPqcMode) "Forge ML-DSA" else "Crack & Drain",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }

        // Used Nonces Replay Ledger
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = VaultSurface,
            border = BorderStroke(1.dp, VaultOutline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Replay Guard: Used Nonces (${uiState.usedNonces.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (uiState.usedNonces.isEmpty()) {
                    Text(
                        text = "No verified transaction nonces recorded yet. Re-submitting any verified payment JSON will be blocked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        uiState.usedNonces.forEach { nonce ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = VaultSurfaceElevated,
                                border = BorderStroke(1.dp, VaultOutline)
                            ) {
                                Text(
                                    text = nonce,
                                    style = MonoValueStyle,
                                    color = CyberCyan,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Cloud Transaction Ledger from Firestore
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = VaultSurface,
            border = BorderStroke(1.dp, VaultOutline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Firebase Transaction Ledger (${uiState.transactions.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (uiState.transactions.isEmpty()) {
                    Text(
                        text = "No cloud transactions recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    uiState.transactions.take(10).forEach { tx ->
                        val isCredit = tx.type == "RECEIVE"
                        val isTheft = tx.type == "THEFT_DRAIN"
                        val amountColor = when {
                            isCredit -> VerifiedEmerald
                            isTheft -> AlertCrimson
                            else -> CoinGold
                        }
                        val prefix = if (isCredit) "+" else "-"
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = VaultSurfaceElevated,
                            border = BorderStroke(1.dp, VaultOutline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tx.type,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = amountColor
                                    )
                                    Text(
                                        text = if (isCredit) "From ${tx.fromAddress}" else "To ${tx.toAddress}",
                                        style = MonoValueStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "$prefix${java.math.BigDecimal.valueOf(tx.amount).setScale(2, java.math.RoundingMode.HALF_UP)} COINS",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = amountColor,
                                    fontWeight = FontWeight.Bold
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

@Composable
private fun VerificationOutcomeCard(outcome: VerificationOutcome) {
    when (outcome) {
        is VerificationOutcome.CompromiseAlert -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("compromise_alert_card"),
                shape = MaterialTheme.shapes.large,
                color = AlertCrimsonContainer,
                border = BorderStroke(2.dp, AlertCrimson)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Security Alert",
                            tint = AlertCrimson,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = outcome.headline,
                            style = MaterialTheme.typography.titleMedium,
                            color = AlertCrimson,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Network Node Check detected a mathematically valid signature from your own address (${outcome.payload.from}) signed with your own Public Key (n, e) to ${outcome.payload.to}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AlertCrimsonOnContainer
                    )
                    Text(
                        text = "Deducted: -${RsaCrypto.canonicalAmountString(outcome.deductedAmount)} COINS • New Balance: ${outcome.newBalance.toPlainString()} COINS",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                    Text(
                        text = "sig^e mod n == H(m) mod n = ${outcome.mathDetails.recoveredHashInt}",
                        style = MonoValueStyle,
                        color = AlertCrimsonOnContainer
                    )
                }
            }
        }

        is VerificationOutcome.Credited -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("verified_credited_card"),
                shape = MaterialTheme.shapes.large,
                color = VerifiedEmeraldContainer,
                border = BorderStroke(1.5.dp, VerifiedEmerald)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Verified",
                            tint = VerifiedEmerald,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Signature Valid! +${RsaCrypto.canonicalAmountString(outcome.payload.amount)} COINS Added",
                            style = MaterialTheme.typography.titleMedium,
                            color = VerifiedEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "From: ${outcome.payload.from}\nNew Balance: ${outcome.newBalance.toPlainString()} COINS",
                        style = MaterialTheme.typography.bodySmall,
                        color = VerifiedEmeraldOnContainer
                    )
                    Text(
                        text = "Math proof: sig^e mod n == ${outcome.mathDetails.recoveredHashInt}",
                        style = MonoValueStyle,
                        color = VerifiedEmeraldOnContainer
                    )
                }
            }
        }

        is VerificationOutcome.ValidThirdParty -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("verified_third_party_card"),
                shape = MaterialTheme.shapes.large,
                color = VaultSurface,
                border = BorderStroke(1.5.dp, CyberCyan)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = null,
                            tint = CyberCyan
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Signature Mathematically Valid (Other Recipient)",
                            style = MaterialTheme.typography.titleMedium,
                            color = CyberCyan
                        )
                    }
                    Text(
                        text = "Recipient ${outcome.payload.to} does not match this wallet's address, so balance was not modified.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is VerificationOutcome.ReplayBlocked -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("replay_blocked_card"),
                shape = MaterialTheme.shapes.large,
                color = CoinGoldContainer,
                border = BorderStroke(1.5.dp, CoinGold)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Block,
                            contentDescription = null,
                            tint = CoinGold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Replay Attack Blocked",
                            style = MaterialTheme.typography.titleMedium,
                            color = CoinGold,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Nonce '${outcome.nonce}' has already been spent and recorded. Duplicate transaction rejected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        is VerificationOutcome.InvalidSignature -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("invalid_signature_card"),
                shape = MaterialTheme.shapes.large,
                color = AlertCrimsonContainer,
                border = BorderStroke(1.5.dp, AlertCrimson)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.GppBad,
                            contentDescription = null,
                            tint = AlertCrimson
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Invalid RSA Signature — Rejected",
                            style = MaterialTheme.typography.titleMedium,
                            color = AlertCrimson,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = outcome.mathDetails.reason ?: "Mathematical signature verification failed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AlertCrimsonOnContainer
                    )
                    Text(
                        text = "Expected H(m) mod n: ${outcome.mathDetails.expectedHashInt}\nRecovered sig^e mod n: ${outcome.mathDetails.recoveredHashInt ?: "N/A"}",
                        style = MonoValueStyle,
                        color = AlertCrimsonOnContainer
                    )
                }
            }
        }

        is VerificationOutcome.PqcCredited -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pqc_verified_credited_card"),
                shape = MaterialTheme.shapes.large,
                color = VerifiedEmeraldContainer,
                border = BorderStroke(1.5.dp, VerifiedEmerald)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Verified ML-DSA-44",
                            tint = VerifiedEmerald,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "ML-DSA-44 Signature Valid! +${RsaCrypto.canonicalAmountString(outcome.payload.amount)} COINS Added",
                            style = MaterialTheme.typography.titleMedium,
                            color = VerifiedEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "From: ${outcome.payload.from}\nNew Balance: ${outcome.newBalance.toPlainString()} COINS",
                        style = MaterialTheme.typography.bodySmall,
                        color = VerifiedEmeraldOnContainer
                    )
                    Text(
                        text = "FIPS 204 Lattice Proof: ${outcome.pqcDetails.publicKeyByteSize} B pk • ${outcome.pqcDetails.signatureByteSize} B sig verified",
                        style = MonoValueStyle,
                        color = VerifiedEmeraldOnContainer
                    )
                }
            }
        }

        is VerificationOutcome.PqcValidThirdParty -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pqc_verified_third_party_card"),
                shape = MaterialTheme.shapes.large,
                color = VaultSurface,
                border = BorderStroke(1.5.dp, CyberCyan)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = null,
                            tint = CyberCyan
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "ML-DSA-44 Signature Valid (Other Recipient)",
                            style = MaterialTheme.typography.titleMedium,
                            color = CyberCyan
                        )
                    }
                    Text(
                        text = "Recipient ${outcome.payload.to} does not match this wallet's address, so balance was not modified.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is VerificationOutcome.PqcReplayBlocked -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pqc_replay_blocked_card"),
                shape = MaterialTheme.shapes.large,
                color = CoinGoldContainer,
                border = BorderStroke(1.5.dp, CoinGold)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Block,
                            contentDescription = null,
                            tint = CoinGold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "ML-DSA-44 Replay Attack Blocked",
                            style = MaterialTheme.typography.titleMedium,
                            color = CoinGold,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Nonce '${outcome.nonce}' has already been spent and recorded. Duplicate transaction rejected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        is VerificationOutcome.PqcInvalidSignature -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pqc_invalid_signature_card"),
                shape = MaterialTheme.shapes.large,
                color = AlertCrimsonContainer,
                border = BorderStroke(2.dp, AlertCrimson)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.GppBad,
                            contentDescription = "Attack Blocked",
                            tint = AlertCrimson,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = outcome.headline,
                            style = MaterialTheme.typography.titleMedium,
                            color = AlertCrimson,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = outcome.pqcDetails?.reason
                            ?: "ML-DSA-44 signature verification failed against sender's FIPS 204 lattice public key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AlertCrimsonOnContainer
                    )
                    outcome.payload?.let { p ->
                        Text(
                            text = "Claimed from: ${p.from} • Rejected ${RsaCrypto.canonicalAmountString(p.amount)} COINS",
                            style = MonoValueStyle,
                            color = AlertCrimsonOnContainer
                        )
                    }
                }
            }
        }

        is VerificationOutcome.ParseError -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("parse_error_card"),
                shape = MaterialTheme.shapes.large,
                color = AlertCrimsonContainer,
                border = BorderStroke(1.dp, AlertCrimson)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Error,
                        contentDescription = null,
                        tint = AlertCrimson
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = outcome.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = AlertCrimsonOnContainer
                    )
                }
            }
        }
    }
}
