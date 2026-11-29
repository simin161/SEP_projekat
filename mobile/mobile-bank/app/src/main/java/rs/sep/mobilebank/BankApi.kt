package rs.sep.mobilebank

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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