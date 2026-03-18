package org.sandbox

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.security.MessageDigest
import java.util.*
import java.util.concurrent.locks.ReentrantLock

class AuthSystem {

    private val userStorage = mutableMapOf<String, String>()
    private val permisStorage = mutableMapOf<String, List<Permissions>>()
    private val locks = mutableMapOf<String, ReentrantLock>()

    init {
        userStorage["admin"] = hashValue("pass123")
        permisStorage["admin"] = mutableListOf(Permissions.READ, Permissions.WRITE)
    }

    fun register(userName: String, password: String): Boolean {
        val lock = locks.computeIfAbsent(userName) { ReentrantLock() }
        lock.lock()
        try {
            if (userStorage.containsKey(userName)) {
                throw RuntimeException("User with this name is already registered")
            }
            userStorage[userName] = hashValue(password)
            permisStorage[userName] = mutableListOf(Permissions.READ)
            return true
        } finally {
            lock.unlock()
        }
    }

    fun login(userName: String, password: String): Pair<String, List<Permissions>> {
        if (!userStorage.containsKey(userName) || userStorage[userName] != hashValue(password)) {
            throw RuntimeException("User name or password is incorrect")
        }
        return JWTHelper.generateToken(userName) to permisStorage[userName].orEmpty()
    }

    fun loginByToken(token: String, username: String): List<Permissions> {
        if (!JWTHelper.validateToken(token, username)) {
            throw RuntimeException("Token is invalid")
        }
        return permisStorage[username].orEmpty()
    }

    private fun hashValue(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(value.toByteArray())
        return Base64.getEncoder().encodeToString(hash)
    }

}

enum class Permissions { READ, WRITE }

object JWTHelper {

    private const val SECRET_KEY = "secret-key"
    private val objectMapper = jacksonObjectMapper()

    fun generateToken(username: String): String {
        val header = """{"alg": "HS256", "typ": "JWT"}"""
        val payload = """{
            "sub": "$username",
            "iat": ${System.currentTimeMillis() / 1000},
            "exp": ${System.currentTimeMillis() / 1000 + 3600}
        }""".trimMargin()

        val encodedHeader = Base64.getEncoder().encodeToString(header.toByteArray())
        val encodedPayload = Base64.getEncoder().encodeToString(payload.toByteArray())

        // Signature creation
        val signature = "$encodedHeader.$encodedPayload.$SECRET_KEY"
        val encodedSignature = Base64.getEncoder().encodeToString(signature.toByteArray())

        return "$encodedHeader.$encodedPayload.$encodedSignature"
    }

    fun extractUsername(token: String): String {
        val parts = token.split(".")
        val payload = String(Base64.getDecoder().decode(parts[1]))
        val jsonNode: JsonNode = objectMapper.readTree(payload)
        return jsonNode["sub"]?.asText() ?: ""
    }

    fun isTokenExpired(token: String): Boolean {
        val parts = token.split(".")
        val payload = String(Base64.getDecoder().decode(parts[1]))
        val jsonNode: JsonNode = objectMapper.readTree(payload)
        val exp = jsonNode["exp"]?.asLong() ?: return true
        return exp < System.currentTimeMillis() / 1000
    }

    fun validateToken(token: String, username: String): Boolean {
        return username == extractUsername(token) && !isTokenExpired(token)
    }
}