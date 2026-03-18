package org.repetition

import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

data class Res(
    val prop1: String,
    val prop2: Long
)

class SomeClass(
    private val properti: Map<Int, Long> = ConcurrentHashMap<Int, Long>()
){
    private val prop = "prop";

    fun `do`(par1: String, par2: List<String>):List<Res>{

        return (1..2).map {Res("113", 12)}
    }
}

class UrlShortenerLocks {

    private val urlLocks = ConcurrentHashMap<String, ReentrantLock>()
    private val shortToFull = ConcurrentHashMap<String, String>()
    private val fullToShort = ConcurrentHashMap<String, String>()

    fun shortenUrl(url: String) : String {
        val lock = urlLocks.computeIfAbsent(url) { ReentrantLock() }
        lock.lock()
        try {
            var short = fullToShort.get(url)
            if (short == null){
                short = shorten(url)
                shortToFull[short] = url
            }
            return short
        } finally {
            lock.unlock()
        }
    }

    fun resolve(shortUrl: String) : String {
        return shortToFull.get(shortUrl) ?: throw UrlShortenerException()
    }

    fun deleteMapping(url: String){
        val lock = urlLocks.computeIfAbsent(url) { ReentrantLock() }
        lock.lock()
        try {
            shortToFull.remove(fullToShort[url])
            fullToShort.remove(url)
        }
        finally {
            lock.unlock()
        }
    }

    private fun shorten(value: String) : String {
       TODO()
    }
}

class UrlShortenerNoLocks(
    private val domain: String = "https://sho.rt/",
    private val salt: String = "SOME_FIXED_SECRET_SALT"
) { // ~ CAS

    private val shortsMapping = ConcurrentHashMap<String, String>()
    private val fullsMapping = ConcurrentHashMap<String, String>()

    fun shortenUrl(originalUrl: String) : String {
        while (true){
            fullsMapping[originalUrl]?.let { existingShort ->
                return existingShort
            }

            val short = shorten(originalUrl)

            val existing = shortsMapping.putIfAbsent(short, originalUrl)

            if (existing == null){
                fullsMapping[originalUrl] = short
                return short
            }
        }
    }

    // or can be even without while
    fun createShortUrl(original: String, customAlias: String? = null): String {
        require(original.isNotBlank()) { "original URL must not be blank" }

        fullsMapping[original]?.let { existingCode ->
            return domain + existingCode
        }

        if (customAlias != null) {
            val alias = customAlias.trim()
            val prevAlias = shortsMapping.putIfAbsent(alias, original)
            if (prevAlias != null) {
                throw IllegalArgumentException("alias '$alias' is already taken")
            }
            fullsMapping.putIfAbsent(original, alias)
            return domain + alias
        }

        val code = shorten(original)

        // Try to insert candidate mapping. If another thread inserted first, read the actual value
        val prev = shortsMapping.putIfAbsent(code, original)
        val actual = prev ?: shortsMapping[code]

        if (actual == original) {
            // Ensure reverse mapping exists (idempotent, use putIfAbsent to avoid overwriting concurrent value)
            fullsMapping.putIfAbsent(original, code)
            return domain + code
        }

        // Collision with another original detected
        throw IllegalStateException("collision detected for generated short code")
    }


    fun resolve(shortUrl: String) : String {
        return shortsMapping.get(shortUrl) ?: throw UrlShortenerException()
    }

    fun deleteMapping(shortUrl: String){
        val removedFull = shortsMapping.remove(shortUrl)
            ?: return
        fullsMapping.remove(removedFull)
    }

    fun deleteMappingByOriginal(originalUrl: String){
        val removedShort = fullsMapping.remove(originalUrl)
            ?: return
        shortsMapping.remove(removedShort)
    }


    private fun shorten(original: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val input = original + salt
        val hash = md.digest(input.toByteArray())
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hash)

        //return org.apache.commons.codec.binary.Base62.encode(hash)

        //return encodeBase62(hash) // manually
    }

    private fun encodeBase62(bytes: ByteArray): String {
        val sb = StringBuilder()
        var value = 0L
        var count = 0
        for (b in bytes) {
            value = (value shl 8) or (b.toInt() and 0xFF).toLong()
            count += 8
            while (count >= 6) {
                val idx = ((value shr (count - 6)) and 63).toInt()
                sb.append(alphabet[idx % alphabet.length])
                count -= 6
            }
        }
        return sb.toString()
    }

    private val alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
}

class UrlShortenerException : RuntimeException()