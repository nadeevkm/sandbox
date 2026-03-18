package org.sandbox

import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

class UrlShortener {
    private val urlMap = ConcurrentHashMap<String, String>()
    private val locks = ConcurrentHashMap<String, ReentrantLock>()

    fun shortenUrl(url: String): String {
        val urlLock = locks.computeIfAbsent(url) { ReentrantLock() }
        urlLock.lock()
        try {
            if (urlMap.contains(url)){
                return urlMap[url]!!
            } else {
                val shortUrl = getShort(url)
                urlMap[url] = shortUrl
                return shortUrl
            }
        }
        finally {
            urlLock.unlock()
        }
    }


    // !!! wrong method -
    fun getUrl(url: String): String{
        if (!urlMap.contains(url)){
            throw RuntimeException() // not found
        }
        val urlLock = locks.computeIfAbsent(url) { ReentrantLock() }
        urlLock.lock()
        try {
            // double checking under lock
            if (!urlMap.contains(url)){
                locks.remove(url) // <--- can't remove locks while in lock!!! another thread could create new similar lock in that case and come here
                throw RuntimeException() // not fount
            } else {
                return urlMap[url]!!
            }
        }
        finally {
            urlLock.unlock()
        }
    }

    fun removeMapping(url: String){
        if (!urlMap.contains(url)){
            throw RuntimeException() // not found
        }
        val urlLock = locks.computeIfAbsent(url) { ReentrantLock() }
        urlLock.lock()
        try {
            urlMap.remove(url)
            locks.remove(url) // <--- can't remove locks while in lock!!! another thread could create new similar lock in that case and come here
        }
        finally {
            urlLock.unlock()
        }
    }

    private fun getShort(url: String) : String{
        val hexHash = Integer.toHexString(url.hashCode())
        val base64 = Base64.getUrlEncoder().encodeToString(hexHash.toByteArray()).trimEnd('=')
        return "http://short.com/$base64"
    }

    // for testing, emulates access to db
    public fun getCount(): Int {
        return urlMap.size
    }
}