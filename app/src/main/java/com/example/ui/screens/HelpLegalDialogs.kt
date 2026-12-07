package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.firebase.AppPricingConfig
import com.example.firebase.DEFAULT_FREE_CONVERSIONS

enum class LegalDocType(val title: String) {
    HELP("Help & Support"),
    TERMS("Terms of Service"),
    PRIVACY("Privacy Policy"),
    REFUND("Refund Policy")
}

@Composable
fun HelpLegalDialog(
    docType: LegalDocType,
    pricingConfig: AppPricingConfig,
    userEmail: String = "",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var helpSubject by remember { mutableStateOf("Smart Printable Support") }
    var helpMessage by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = docType.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (docType) {
                    LegalDocType.HELP -> {
                        Text(
                            text = "Need help with a PDF conversion or Premium activation? Write to us and we'll respond quickly.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Support Email: ${pricingConfig.supportEmail}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedTextField(
                            value = helpSubject,
                            onValueChange = { helpSubject = it.take(80) },
                            label = { Text("Topic") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = helpMessage,
                            onValueChange = { helpMessage = it.take(500) },
                            label = { Text("Describe your issue") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("help_message_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    copyToClipboard(context, "Support Email", pricingConfig.supportEmail)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("help_copy_email_btn")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy Email")
                            }
                            Button(
                                onClick = {
                                    val body = buildString {
                                        if (helpMessage.isNotBlank()) appendLine(helpMessage.trim())
                                        if (userEmail.isNotBlank()) {
                                            appendLine()
                                            appendLine("Account: $userEmail")
                                        }
                                    }
                                    val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                        data = Uri.parse("mailto:${Uri.encode(pricingConfig.supportEmail)}")
                                        putExtra(Intent.EXTRA_SUBJECT, helpSubject.ifBlank { "Smart Printable Support" })
                                        putExtra(Intent.EXTRA_TEXT, body)
                                    }
                                    runCatching { context.startActivity(mailIntent) }.onFailure {
                                        copyToClipboard(context, "Support Email", pricingConfig.supportEmail)
                                        Toast.makeText(
                                            context,
                                            "No email app found. Support email copied!",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("help_send_email_btn")
                            ) {
                                Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Email Us")
                            }
                        }
                    }

                    LegalDocType.TERMS -> {
                        LegalSection(
                            heading = "1. Free & Premium Plans",
                            body = "Each student account and Android device includes up to $DEFAULT_FREE_CONVERSIONS free printable PDF conversions (up to ${pricingConfig.freePageLimit} pages each). Once free conversions are finished, Smart Printable Premium costs ₹${pricingConfig.priceInr} for ${pricingConfig.durationDays} days of unlimited conversions (up to ${pricingConfig.premiumPageLimit} pages per PDF). Active Premium works across devices on your Google account."
                        )
                        LegalSection(
                            heading = "2. Manual UPI Verification",
                            body = "Payments are verified manually by our admin after you upload your UPI payment screenshot showing the UTR Number or Transaction ID. Access is activated for ${pricingConfig.durationDays} days upon approval (usually within 24 hours). Submitting fake or edited screenshots may lead to rejection."
                        )
                        LegalSection(
                            heading = "3. Fair Use",
                            body = "Smart Printable processes your PDFs and images locally on your Android device. You are responsible for ensuring you have the right to print the study material you import."
                        )
                    }

                    LegalDocType.PRIVACY -> {
                        LegalSection(
                            heading = "1. Local-First PDF Processing",
                            body = "Your lecture PDFs, screenshots, and converted printable sheets are processed 100% locally on your phone. We never upload your study PDFs to any server."
                        )
                        LegalSection(
                            heading = "2. Account, Device & Payment Info",
                            body = "We store only your Google sign-in name, email, conversion count, Premium expiry date, a one-way SHA-256 hashed app-scoped device identifier (used strictly to prevent duplicate free trials), and any UPI payment screenshot you voluntarily upload for verification."
                        )
                        LegalSection(
                            heading = "3. Contact",
                            body = "For account or privacy inquiries, email ${pricingConfig.supportEmail}."
                        )
                    }

                    LegalDocType.REFUND -> {
                        LegalSection(
                            heading = "Digital Activation & Refunds",
                            body = "Because Smart Printable Premium (₹${pricingConfig.priceInr} / ${pricingConfig.durationDays} days) is activated after manual screenshot verification, payments are generally non-refundable once Premium has been activated."
                        )
                        LegalSection(
                            heading = "Accidental / Duplicate Payments",
                            body = "If you paid twice by mistake or your verified payment was not activated within 24 hours, email ${pricingConfig.supportEmail} with your screenshot and registered Google email for prompt resolution."
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun LegalSection(heading: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = heading,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
    }
}

fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}
