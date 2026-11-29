package rs.sep.mobilebank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LoginScreen(onLoggedIn: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("mobile_bank", Context.MODE_PRIVATE) }
    var bankUrl by remember { mutableStateOf(prefs.getString("bank_url", "http://") ?: "http://") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(text = "Login")
        OutlinedTextField(
            value = bankUrl,
            onValueChange = {
                bankUrl = it
                prefs.edit().putString("bank_url", it).apply()
            },
            label = { Text("Bank URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = {
            scope.launch {
                message = try {
                    val token = withContext(Dispatchers.IO) {
                        login(bankUrl.trim().trimEnd('/'), username.trim(), password)
                    }
                    prefs.edit().putString("token", token).apply()
                    onLoggedIn(token)
                    "Logged in, token: ${token.take(20)}..."
                } catch (e: IllegalArgumentException) {
                    e.message
                } catch (e: Exception) {
                    "Cannot reach bank: ${e.message}"
                }
            }
        }, modifier = Modifier.fillMaxWidth()) {
            Text(text = "Log in")
        }
        message?.let { Text(text = it) }
    }
}