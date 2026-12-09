package com.example.data.remote

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class MarketHttpClient(
    private val minHostSpacingMs: Long = 350L,
    private val allowCleartextForLocalTest: Boolean = false
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .apply {
            if (!allowCleartextForLocalTest) {
                connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.COMPATIBLE_TLS))
            }
        }
        .build()

    private val hostMutexes = ConcurrentHashMap<String, Mutex>()
    private val lastHostCallMs = ConcurrentHashMap<String, Long>()
    private val inFlightRequests = ConcurrentHashMap<String, CompletableDeferred<Result<HttpFetchResponse>>>()

    data class HttpFetchResponse(
        val body: String,
        val latencyMs: Long
    )

    suspend fun getString(url: String): Result<HttpFetchResponse> {
        val parsed = url.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("نشانی نامعتبر است"))

        if (!allowCleartextForLocalTest && !parsed.isHttps) {
            return Result.failure(SecurityException("فقط ارتباط امن HTTPS مجاز است"))
        }

        // Deduplicate concurrent identical requests
        val existing = inFlightRequests[url]
        if (existing != null) {
            return existing.await()
        }

        val deferred = CompletableDeferred<Result<HttpFetchResponse>>()
        val raceWinner = inFlightRequests.putIfAbsent(url, deferred)
        if (raceWinner != null) {
            return raceWinner.await()
        }

        try {
            val host = parsed.host
            val mutex = hostMutexes.getOrPut(host) { Mutex() }
            val result = mutex.withLock {
                val now = System.currentTimeMillis()
                val last = lastHostCallMs[host] ?: 0L
                val waitMs = minHostSpacingMs - (now - last)
                if (waitMs > 0) {
                    delay(waitMs)
                }
                val startNs = System.nanoTime()
                val response = executeRequest(url)
                lastHostCallMs[host] = System.currentTimeMillis()
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                response.map { body -> HttpFetchResponse(body = body, latencyMs = elapsedMs) }
            }
            deferred.complete(result)
            return result
        } catch (t: Throwable) {
            val failure = Result.failure<HttpFetchResponse>(t)
            deferred.complete(failure)
            return failure
        } finally {
            inFlightRequests.remove(url)
        }
    }

    private suspend fun executeRequest(url: String): Result<String> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "ATLAS-AI-TRADER-Android/1.0")
            .get()
            .build()

        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                return@withContext Result.failure(IOException("خطای سرور HTTP ${resp.code}"))
            }
            val body = resp.body?.string()
                ?: return@withContext Result.failure(IOException("پاسخ خالی از سرور"))
            Result.success(body)
        }
    }
}
