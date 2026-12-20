package com.vitranslate.update

import org.json.JSONObject

/**
 * Describes the newest release. CI publishes it as `update.json` next to the APK on each
 * GitHub release, so `releases/latest/download/update.json` always points at the newest one.
 */
data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val notes: String,
) {
    fun isNewerThan(installedVersionCode: Int) = versionCode > installedVersionCode

    companion object {
        fun parse(json: String): UpdateManifest {
            val o = JSONObject(json)
            val sha = o.getString("sha256").lowercase()
            require(sha.matches(Regex("[0-9a-f]{64}"))) { "Bad sha256 in update manifest" }
            val url = o.getString("apkUrl")
            require(url.startsWith("https://")) { "Update URL must be https" }
            return UpdateManifest(
                versionCode = o.getInt("versionCode"),
                versionName = o.getString("versionName"),
                apkUrl = url,
                sha256 = sha,
                sizeBytes = o.optLong("sizeBytes", -1),
                notes = o.optString("notes", ""),
            )
        }
    }
}
