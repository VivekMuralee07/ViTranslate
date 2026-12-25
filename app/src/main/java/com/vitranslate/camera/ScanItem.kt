package com.vitranslate.camera

import com.vitranslate.core.Language
import org.json.JSONArray
import org.json.JSONObject

/**
 * One piece of text in a saved picture, positioned in the saved picture's own pixels (see
 * [Fit] for drawing it at any size).
 */
data class ScanItem(
    val placement: Placement,
    val original: String,
    val translated: String,
    val source: Language?,
    val colors: SignColors?,
    val prices: List<String>,
) {
    companion object {
        fun toJson(items: List<ScanItem>): String = JSONArray().apply {
            items.forEach { i ->
                put(
                    JSONObject()
                        .put("cx", i.placement.cx.toDouble()).put("cy", i.placement.cy.toDouble())
                        .put("w", i.placement.width.toDouble()).put("h", i.placement.height.toDouble())
                        .put("angle", i.placement.angle.toDouble())
                        .put("original", i.original).put("translated", i.translated)
                        .put("source", i.source?.code ?: "")
                        .apply { i.colors?.let { put("bg", it.background).put("fg", it.text) } }
                        .put("prices", JSONArray(i.prices)),
                )
            }
        }.toString()

        fun fromJson(text: String): List<ScanItem> {
            val arr = JSONArray(text)
            return (0 until arr.length()).map { n ->
                val o = arr.getJSONObject(n)
                val prices = o.optJSONArray("prices")
                ScanItem(
                    placement = Placement(
                        o.getDouble("cx").toFloat(), o.getDouble("cy").toFloat(),
                        o.getDouble("w").toFloat(), o.getDouble("h").toFloat(), o.optDouble("angle", 0.0).toFloat(),
                    ),
                    original = o.getString("original"),
                    translated = o.getString("translated"),
                    source = o.optString("source").takeIf { it.isNotEmpty() }?.let { c -> Language.entries.firstOrNull { it.code == c } },
                    colors = if (o.has("bg")) SignColors(o.getInt("bg"), o.getInt("fg")) else null,
                    prices = if (prices == null) emptyList() else List(prices.length()) { prices.getString(it) },
                )
            }
        }
    }
}
