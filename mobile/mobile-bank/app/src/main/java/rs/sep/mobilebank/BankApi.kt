package rs.sep.mobilebank

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

fun login(baseUrl: String, username: String, password: String): String {
    val connection = URL("$baseUrl/api/mobile/auth/login").openConnection() as HttpURLConnection
    connection.requestMethod = "POST"
    connection.connectTimeout = 5000
    connection.readTimeout = 5000
    connection.doOutput = true
    connection.setRequestProperty("Content-Type", "application/json")
    try {
        val body = JSONObject()
            .put("username", username)
            .put("password", password)
            .toString()
        connection.outputStream.use { it.write(body.toByteArray()) }

        if (connection.responseCode == 401) {
            throw IllegalArgumentException("Wrong username or password")
        }
        if (connection.responseCode != 200) {
            throw IllegalStateException("Bank error: ${connection.responseCode}")
        }

        val response = connection.inputStream.bufferedReader().use { it.readText() }
        return JSONObject(response).getString("accessToken")
    } finally {
        connection.disconnect()
    }
}

class UnauthorizedException : Exception("Session expired, please log in again")

fun me(baseUrl: String, token: String): String {
    val connection = URL("$baseUrl/api/mobile/me").openConnection() as HttpURLConnection
    connection.connectTimeout = 5000
    connection.readTimeout = 5000
    connection.setRequestProperty("Authorization", "Bearer $token")
    try {
        if (connection.responseCode == 401) {
            throw UnauthorizedException()
        }
        val response = connection.inputStream.bufferedReader().use { it.readText() }
        return JSONObject(response).getString("username")
    } finally {
        connection.disconnect()
    }
}

data class PaymentPreview(
    val paymentId: String,
    val recipientName: String,
    val recipientAccount: String,
    val amount: String,
    val currency: String,
    val purpose: String
)

fun checkQr(baseUrl: String, token: String, qrText: String): PaymentPreview {
    val connection = URL("$baseUrl/api/mobile/payments/qr/check").openConnection() as HttpURLConnection
    connection.requestMethod = "POST"
    connection.connectTimeout = 5000
    connection.readTimeout = 5000
    connection.doOutput = true
    connection.setRequestProperty("Content-Type", "application/json")
    connection.setRequestProperty("Authorization", "Bearer $token")
    try {
        val body = JSONObject().put("qrText", qrText).toString()
        connection.outputStream.use { it.write(body.toByteArray()) }

        if (connection.responseCode == 401) {
            throw UnauthorizedException()
        }
        if (connection.responseCode == 400) {
            val error = connection.errorStream.bufferedReader().use { it.readText() }
            throw IllegalArgumentException(JSONObject(error).getString("detail"))
        }

        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        return PaymentPreview(
            paymentId = json.getString("paymentId"),
            recipientName = json.getString("recipientName"),
            recipientAccount = json.getString("recipientAccount"),
            amount = String.format(Locale.US, "%.2f", json.getDouble("amount")),
            currency = json.getString("currency"),
            purpose = json.optString("purpose", "")
        )
    } finally {
        connection.disconnect()
    }
}

data class PaymentResult(
    val transactionId: String,
    val status: String,
    val amount: String,
    val currency: String,
    val message: String
)

fun pay(baseUrl: String, token: String, qrText: String): PaymentResult {
    val connection = URL("$baseUrl/api/mobile/payments/qr/pay").openConnection() as HttpURLConnection
    connection.requestMethod = "POST"
    connection.connectTimeout = 5000
    connection.readTimeout = 5000
    connection.doOutput = true
    connection.setRequestProperty("Content-Type", "application/json")
    connection.setRequestProperty("Authorization", "Bearer $token")
    try {
        val body = JSONObject().put("qrText", qrText).toString()
        connection.outputStream.use { it.write(body.toByteArray()) }

        if (connection.responseCode == 401) {
            throw UnauthorizedException()
        }
        if (connection.responseCode == 400) {
            val error = connection.errorStream.bufferedReader().use { it.readText() }
            throw IllegalArgumentException(JSONObject(error).getString("detail"))
        }

        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        return PaymentResult(
            transactionId = json.getString("transactionId"),
            status = json.getString("status"),
            amount = String.format(Locale.US, "%.2f", json.getDouble("amount")),
            currency = json.getString("currency"),
            message = json.getString("message")
        )
    } finally {
        connection.disconnect()
    }
}

data class AccountInfo(
    val accountNumber: String,
    val available: String,
    val reserved: String,
    val currency: String
)

fun account(baseUrl: String, token: String): AccountInfo {
    val connection = URL("$baseUrl/api/mobile/account").openConnection() as HttpURLConnection
    connection.connectTimeout = 5000
    connection.readTimeout = 5000
    connection.setRequestProperty("Authorization", "Bearer $token")
    try {
        if (connection.responseCode == 401) {
            throw UnauthorizedException()
        }
        if (connection.responseCode != 200) {
            throw IllegalStateException("Bank error: ${connection.responseCode}")
        }
        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        return AccountInfo(
            accountNumber = json.getString("accountNumber"),
            available = String.format(Locale.US, "%.2f", json.getDouble("available")),
            reserved = String.format(Locale.US, "%.2f", json.getDouble("reserved")),
            currency = json.getString("currency")
        )
    } finally {
        connection.disconnect()
    }
}