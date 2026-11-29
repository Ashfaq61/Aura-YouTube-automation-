package com.example.core

import android.content.Context
import android.net.Uri
import com.example.data.local.AuraLocalDb
import com.example.data.model.ManagedChannel
import com.example.data.model.UserCompanyProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class BackupManager(
    private val context: Context,
    private val localDb: AuraLocalDb
) {
    suspend fun exportWorkspaceBackup(
        uri: Uri,
        profile: UserCompanyProfile?,
        channels: List<ManagedChannel>
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val providers = localDb.providerConfigDao().getAllOnce()
            val root = JSONObject().apply {
                put("backupVersion", 1)
                put("exportedAtMs", System.currentTimeMillis())
                put("company", JSONObject().apply {
                    put("companyName", profile?.companyName ?: "AURA Autonomous Media")
                    put("dailyVideoLimit", profile?.dailyVideoLimit ?: 2)
                    put("dailyBudgetUsd", profile?.dailyBudgetUsd ?: 10.0)
                    put("publishingMode", profile?.publishingMode ?: "APPROVAL_REQUIRED")
                    put("preferredPublishHours", JSONArray(profile?.preferredPublishHours ?: listOf(9, 15, 20)))
                    put("allowedCategories", JSONArray(profile?.allowedCategories ?: emptyList<String>()))
                })
                put("channels", JSONArray().apply {
                    channels.forEach { ch ->
                        put(JSONObject().apply {
                            put("channelTitle", ch.channelTitle)
                            put("niche", ch.niche)
                            put("handle", ch.handle)
                            put("description", ch.description)
                            put("targetLanguage", ch.targetLanguage)
                            put("playlists", JSONArray(ch.playlists))
                        })
                    }
                })
                put("providers", JSONArray().apply {
                    providers.forEach { p ->
                        put(JSONObject().apply {
                            put("providerId", p.providerId)
                            put("baseUrl", p.baseUrl)
                            put("defaultModel", p.defaultModel)
                            put("enabled", p.enabled)
                        })
                    }
                })
            }
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open destination file"))
            Result.success("Exported ${channels.size} channels & ${providers.size} provider configs (secrets excluded for safety).")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importWorkspaceBackup(uri: Uri): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to read backup file"))
            val json = JSONObject(raw)
            val providersArr = json.optJSONArray("providers") ?: JSONArray()
            for (i in 0 until providersArr.length()) {
                val p = providersArr.getJSONObject(i)
                val id = p.optString("providerId")
                if (id.isNotBlank()) {
                    localDb.providerConfigDao().updateSettings(
                        id = id,
                        model = p.optString("defaultModel"),
                        enabled = p.optBoolean("enabled", true),
                        baseUrl = p.optString("baseUrl"),
                        now = System.currentTimeMillis()
                    )
                }
            }
            Result.success(json)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
