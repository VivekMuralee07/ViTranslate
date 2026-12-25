package com.vitranslate.camera

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Exchange rates for price conversion: the day's rates from ExchangeRate-API's free feed (no
 * key, nothing about the user is sent), kept on the phone so prices convert offline, with
 * rough built-in rates until the first download.
 */
class RatesRepository(context: Context, private val http: OkHttpClient = defaultClient()) {
    private val file = File(context.filesDir, "rates.json")
    private val _rates = MutableStateFlow(load() ?: ExchangeRates.BUILT_IN)
    val rates: StateFlow<ExchangeRates> = _rates.asStateFlow()

    /** Downloads today's rates if the saved ones are more than a day old. Quietly does nothing offline. */
    suspend fun refreshIfStale(now: Long = System.currentTimeMillis()) {
        if (_rates.value.live && now - _rates.value.asOf < DAY_MS) return
        val fresh = withContext(Dispatchers.IO) {
            runCatching {
                http.newCall(Request.Builder().url(URL).build()).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    parse(res.body.string(), now)?.also { file.writeText(serialize(it)) }
                }
            }.getOrNull()
        }
        if (fresh != null) _rates.value = fresh
    }

    private fun load(): ExchangeRates? = runCatching { parseSaved(file.readText()) }.getOrNull()

    companion object {
        const val URL = "https://open.er-api.com/v6/latest/USD"
        const val ATTRIBUTION = "Rates by ExchangeRate-API"
        private const val DAY_MS = 24 * 60 * 60 * 1000L

        private fun defaultClient() = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()

        /** Reads the feed's answer; only the currencies the app knows are kept. */
        fun parse(body: String, now: Long): ExchangeRates? {
            val json = JSONObject(body)
            if (json.optString("result") != "success") return null
            val rates = json.getJSONObject("rates")
            val map = Money.entries.mapNotNull { m -> rates.optDouble(m.code).takeIf { !it.isNaN() && it > 0 }?.let { m.code to it } }.toMap()
            if (map.size < 3) return null
            val updated = json.optLong("time_last_update_unix", 0L).takeIf { it > 0 }?.times(1000) ?: now
            return ExchangeRates(map, updated, live = true)
        }

        fun serialize(r: ExchangeRates): String =
            JSONObject().put("asOf", r.asOf).put("rates", JSONObject(r.perUsd as Map<*, *>)).toString()

        fun parseSaved(text: String): ExchangeRates {
            val json = JSONObject(text)
            val rates = json.getJSONObject("rates")
            return ExchangeRates(rates.keys().asSequence().associateWith { rates.getDouble(it) }, json.getLong("asOf"), live = true)
        }
    }
}
