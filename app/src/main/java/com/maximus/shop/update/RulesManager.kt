package com.maximus.shop.update

import android.content.Context
import com.maximus.shop.model.Aisle
import com.maximus.shop.parser.ShoppingParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class RulesStatus(
    val version: Int = 0,
    val stopWordsCount: Int = 0,
    val triggersCount: Int = 0
)

object RulesManager {
    private const val PREFS = "maximus_shop_ota_rules"
    private const val KEY_JSON = "rules_json"
    private const val RULES_URL =
        "https://raw.githubusercontent.com/maxsimus058/MAXIMUS_SHOP/main/rules.json"

    fun loadCached(context: Context): RulesStatus {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_JSON, null) ?: return RulesStatus()
        return parseAndApply(raw)
    }

    suspend fun syncFromGitHub(context: Context): Result<RulesStatus> = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(RULES_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
            }
            if (conn.responseCode !in 200..299) {
                return@withContext Result.failure(Exception("HTTP ${conn.responseCode}"))
            }
            val raw = conn.inputStream.bufferedReader().use { it.readText() }
            val status = parseAndApply(raw)
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_JSON, raw)
                .apply()
            Result.success(status)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseAndApply(raw: String): RulesStatus {
        return try {
            val json = JSONObject(raw)
            val version = json.optInt("version", 1)

            val triggers = mutableListOf<String>()
            val tArr = json.optJSONArray("triggers")
            if (tArr != null) {
                for (i in 0 until tArr.length()) {
                    val v = tArr.optString(i).trim()
                    if (v.isNotEmpty()) triggers.add(v)
                }
            }

            val stopWords = mutableListOf<String>()
            val sArr = json.optJSONArray("stopWords")
            if (sArr != null) {
                for (i in 0 until sArr.length()) {
                    val v = sArr.optString(i).trim()
                    if (v.isNotEmpty()) stopWords.add(v)
                }
            }

            val aisleMap = mutableMapOf<Aisle, List<String>>()
            val aObj = json.optJSONObject("aisleKeywords")
            if (aObj != null) {
                for (aisle in Aisle.entries) {
                    val arr = aObj.optJSONArray(aisle.name) ?: continue
                    val list = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i).trim()
                        if (v.isNotEmpty()) list.add(v)
                    }
                    if (list.isNotEmpty()) aisleMap[aisle] = list
                }
            }

            ShoppingParser.applyRemoteRules(triggers, stopWords, aisleMap)
            RulesStatus(version = version, stopWordsCount = stopWords.size, triggersCount = triggers.size)
        } catch (_: Exception) {
            RulesStatus()
        }
    }
}
