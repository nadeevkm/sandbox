package org.sandbox.samples;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.security.MessageDigest;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

public final class AuthSystem {

    private final ConcurrentHashMap<String, String> userStorage = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, List<Permissions>> permisStorage = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public AuthSystem() {
        userStorage.put("admin", hashValue("pass123"));
        permisStorage.put("admin", List.of(Permissions.READ, Permissions.WRITE));
    }

    public boolean register(String userName, String password) {
        Objects.requireNonNull(userName, "userName");
        Objects.requireNonNull(password, "password");

        ReentrantLock lock = locks.computeIfAbsent(userName, k -> new ReentrantLock());
        lock.lock();
        try {
            if (userStorage.containsKey(userName)) {
                throw new RuntimeException("User with this name is already registered");
            }
            userStorage.put(userName, hashValue(password));
            permisStorage.put(userName, List.of(Permissions.READ));
            return true;
        } finally {
            lock.unlock();
        }
    }

    public LoginResult login(String userName, String password) {
        Objects.requireNonNull(userName, "userName");
        Objects.requireNonNull(password, "password");

        String stored = userStorage.get(userName);
        if (stored == null || !stored.equals(hashValue(password))) {
            throw new RuntimeException("User name or password is incorrect");
        }
        String token = JWTHelper.generateToken(userName);
        List<Permissions> perms = permisStorage.getOrDefault(userName, Collections.emptyList());
        return new LoginResult(token, perms);
    }

    public List<Permissions> loginByToken(String token, String username) {
        Objects.requireNonNull(token, "token");
        Objects.requireNonNull(username, "username");

        if (!JWTHelper.validateToken(token, username)) {
            throw new RuntimeException("Token is invalid");
        }
        return permisStorage.getOrDefault(username, Collections.emptyList());
    }

    private static String hashValue(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes());
            return Base64.getEncoder().encodeToString(hash);
        } catch (Exception e) {
            throw new RuntimeException("Hashing failed", e);
        }
    }

    // Simple DTO equivalent to Kotlin's Pair<String, List<Permissions>>
    public record LoginResult(String token, List<Permissions> permissions) {}
}

// --- Permissions enum ---
enum Permissions { READ, WRITE }

// --- Very simple JWT helper (no real HMAC signing; mirrors your Kotlin logic) ---
final class JWTHelper {

    private static final String SECRET_KEY = "secret-key";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private JWTHelper() {}

    public static String generateToken(String username) {
        long nowSec = System.currentTimeMillis() / 1000;
        long expSec = nowSec + 3600;

        String header = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
        String payload = "{\"sub\":\"" + username + "\",\"iat\":" + nowSec + ",\"exp\":" + expSec + "}";

        String encodedHeader = Base64.getEncoder().encodeToString(header.getBytes());
        String encodedPayload = Base64.getEncoder().encodeToString(payload.getBytes());

        // NOTE: This is NOT a real JWT signature. It mirrors your Kotlin example.
        String signature = encodedHeader + "." + encodedPayload + "." + SECRET_KEY;
        String encodedSignature = Base64.getEncoder().encodeToString(signature.getBytes());

        return encodedHeader + "." + encodedPayload + "." + encodedSignature;
    }

    public static String extractUsername(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length < 2) return "";
            String payloadJson = new String(Base64.getDecoder().decode(parts[1]));
            JsonNode node = OBJECT_MAPPER.readTree(payloadJson);
            JsonNode sub = node.get("sub");
            return sub == null ? "" : sub.asText();
        } catch (Exception e) {
            return "";
        }
    }

    public static boolean isTokenExpired(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length < 2) return true;
            String payloadJson = new String(Base64.getDecoder().decode(parts[1]));
            JsonNode node = OBJECT_MAPPER.readTree(payloadJson);
            JsonNode exp = node.get("exp");
            if (exp == null) return true;
            long expSec = exp.asLong();
            return expSec < (System.currentTimeMillis() / 1000);
        } catch (Exception e) {
            return true;
        }
    }

    public static boolean validateToken(String token, String username) {
        return username.equals(extractUsername(token)) && !isTokenExpired(token);
    }
}