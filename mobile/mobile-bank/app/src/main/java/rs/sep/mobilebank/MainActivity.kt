package rs.sep.mobilebank

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import rs.sep.mobilebank.ui.theme.MobileBankTheme
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.content.Context
import androidx.compose.runtime.LaunchedEffect

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MobileBankTheme {
                val context = LocalContext.current
                val prefs = remember { context.getSharedPreferences("mobile_bank", Context.MODE_PRIVATE) }
                var token by remember { mutableStateOf(prefs.getString("token", null)) }

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    if (token == null) {
                        LoginScreen(
                            onLoggedIn = { newToken -> token = newToken },
                            modifier = Modifier.padding(innerPadding)
                        )
                    } else {
                        ScannerScreen(
                            token = token!!,
                            onLogout = {
                                prefs.edit().remove("token").apply()
                                token = null
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ScannerScreen(token: String, onLogout: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("mobile_bank", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var scannedText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var bankUrl by remember { mutableStateOf(prefs.getString("bank_url", "http://") ?: "http://") }
    var username by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<PaymentPreview?>(null) }
    var result by remember { mutableStateOf<PaymentResult?>(null) }
    var accountInfo by remember { mutableStateOf<AccountInfo?>(null) }

    LaunchedEffect(token) {
        try {
            username = withContext(Dispatchers.IO) { me(bankUrl.trim().trimEnd('/'), token) }
            accountInfo = withContext(Dispatchers.IO) { account(bankUrl.trim().trimEnd('/'), token) }
        } catch (e: UnauthorizedException) {
            onLogout()
        } catch (e: Exception) {
            errorText = "Cannot reach bank: ${e.message}"
        }
    }

    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(text = "Mobile Bank")
        username?.let { Text(text = "Logged in as $it") }
        accountInfo?.let { a ->
            Text(text = "Account: ${a.accountNumber}")
            Text(text = "Available: ${a.available} ${a.currency}")
            Text(text = "Reserved: ${a.reserved} ${a.currency}")
        }
        Button(onClick = {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
            GmsBarcodeScanning.getClient(context, options)
                .startScan()
                .addOnSuccessListener { barcode ->
                    scannedText = barcode.rawValue
                    errorText = null
                    result = null
                    val qrText = barcode.rawValue ?: return@addOnSuccessListener
                    scope.launch {
                        try {
                            preview = withContext(Dispatchers.IO) {
                                checkQr(bankUrl.trim().trimEnd('/'), token, qrText)
                            }
                        } catch (e: UnauthorizedException) {
                            onLogout()
                        } catch (e: IllegalArgumentException) {
                            preview = null
                            errorText = e.message
                        } catch (e: Exception) {
                            errorText = "Cannot reach bank: ${e.message}"
                        }
                    }
                }
                .addOnCanceledListener {
                    errorText = "Scanning was cancelled"
                }
                .addOnFailureListener { e ->
                    errorText = "Error: ${e.message}"
                }
        }) {
            Text(text = "Scan QR")
        }
        preview?.let { p ->
            Text(text = "Recipient: ${p.recipientName}")
            Text(text = "Recipient account: ${p.recipientAccount}")
            Text(text = "Amount: ${p.amount} ${p.currency}")
            if (p.purpose.isNotEmpty()) {
                Text(text = "Purpose: ${p.purpose}")
            }
            Button(onClick = {
                scannedText?.let { qrText ->
                    errorText = null
                    scope.launch {
                        try {
                            result = withContext(Dispatchers.IO) {
                                pay(bankUrl.trim().trimEnd('/'), token, qrText)
                            }
                            preview = null
                            accountInfo = withContext(Dispatchers.IO) {
                                account(bankUrl.trim().trimEnd('/'), token)
                            }
                        } catch (e: UnauthorizedException) {
                            onLogout()
                        } catch (e: IllegalArgumentException) {
                            errorText = e.message
                        } catch (e: Exception) {
                            errorText = "Cannot reach bank: ${e.message}"
                        }
                    }
                }
            }) {
                Text(text = "Pay")
            }
        }
        result?.let { r ->
            if (r.status == "SUCCEEDED") {
                Text(text = "Payment successful", color = MaterialTheme.colorScheme.primary)
            } else {
                Text(text = "Payment failed: ${r.message}", color = MaterialTheme.colorScheme.error)
            }
            Text(text = "Amount: ${r.amount} ${r.currency}")
            Text(text = "Transaction: ${r.transactionId}")
        }
        errorText?.let { Text(text = it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = onLogout) {
            Text(text = "Log out")
        }
    }
}
