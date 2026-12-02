package com.geno1024.aigp.inspire.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.geno1024.aigp.inspire.core.AgentBackends
import com.geno1024.aigp.inspire.core.BackendInfo
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "inspire_settings")

@Serializable
data class ServerProfile(
    val id: String,
    val url: String,
    val backend: String = AgentBackends.OPENCODE_ID,
    val username: String? = null,
    val password: String? = null,
    val name: String = "",
) {
    val displayName: String
        get() = name.takeIf { it.isNotBlank() } ?: url.removePrefix("http://").removePrefix("https://")

    val backendInfo: BackendInfo
        get() = AgentBackends.info(backend)
}

@Serializable
data class Selections(
    val workspaceRoots: Map<String, String> = emptyMap(),
    val lastProjects: Map<String, String> = emptyMap(),
    val lastSessions: Map<String, String> = emptyMap(),
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val SERVERS = stringPreferencesKey("servers")
        val ACTIVE_SERVER = stringPreferencesKey("active_server")
        val SELECTIONS = stringPreferencesKey("selections")
        val THEME = stringPreferencesKey("theme")
        val LANGUAGE = stringPreferencesKey("language")
        val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
        val UPDATE_SOURCE = stringPreferencesKey("update_source")
        val DISMISSED_VERSION = stringPreferencesKey("dismissed_version")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    val servers: Flow<List<ServerProfile>> = context.dataStore.data.map { prefs ->
        prefs[Keys.SERVERS]?.let { raw ->
            runCatching { json.decodeFromString<List<ServerProfile>>(raw) }.getOrNull()
        } ?: emptyList()
    }

    val activeServerId: Flow<String?> = context.dataStore.data.map { it[Keys.ACTIVE_SERVER] }

    val selections: Flow<Selections> = context.dataStore.data.map { prefs ->
        prefs[Keys.SELECTIONS]?.let { raw ->
            runCatching { json.decodeFromString<Selections>(raw) }.getOrNull()
        } ?: Selections()
    }

    val theme: Flow<String> = context.dataStore.data.map { it[Keys.THEME] ?: "system" }
    val language: Flow<String> = context.dataStore.data.map { it[Keys.LANGUAGE] ?: "system" }

    /** Canary while every build is a prerelease; stable once plain releases exist. */
    val updateChannel: Flow<String> = context.dataStore.data.map { it[Keys.UPDATE_CHANNEL] ?: "canary" }

    /** A prefix proxy, e.g. `https://ghfast.top`; empty means direct GitHub. */
    val updateSource: Flow<String> = context.dataStore.data.map { it[Keys.UPDATE_SOURCE] ?: "" }
    val dismissedVersion: Flow<String?> = context.dataStore.data.map { it[Keys.DISMISSED_VERSION] }

    suspend fun currentServers(): List<ServerProfile> = servers.first()

    suspend fun upsertServer(profile: ServerProfile) {
        val next = currentServers().toMutableList()
        val index = next.indexOfFirst { it.id == profile.id }
        if (index >= 0) next[index] = profile else next += profile
        context.dataStore.edit { it[Keys.SERVERS] = json.encodeToString(next) }
    }

    suspend fun removeServer(id: String) {
        val next = currentServers().filterNot { it.id == id }
        context.dataStore.edit {
            it[Keys.SERVERS] = json.encodeToString(next)
            if (it[Keys.ACTIVE_SERVER] == id) it.remove(Keys.ACTIVE_SERVER)
        }
    }

    suspend fun setActiveServer(id: String?) {
        context.dataStore.edit { prefs ->
            if (id == null) prefs.remove(Keys.ACTIVE_SERVER) else prefs[Keys.ACTIVE_SERVER] = id
        }
    }

    suspend fun setWorkspaceRoot(serverId: String, path: String) =
        updateSelections { it.copy(workspaceRoots = it.workspaceRoots + (serverId to path)) }

    suspend fun setLastProject(serverId: String, path: String) =
        updateSelections { it.copy(lastProjects = it.lastProjects + (serverId to path)) }

    suspend fun setLastSession(serverId: String, projectPath: String, sessionId: String) =
        updateSelections { it.copy(lastSessions = it.lastSessions + (sessionKey(serverId, projectPath) to sessionId)) }

    suspend fun setTheme(theme: String) {
        context.dataStore.edit { it[Keys.THEME] = theme }
    }

    suspend fun setLanguage(language: String) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language }
    }

    suspend fun setUpdateChannel(channel: String) {
        context.dataStore.edit { it[Keys.UPDATE_CHANNEL] = channel }
    }

    suspend fun setUpdateSource(source: String) {
        context.dataStore.edit { it[Keys.UPDATE_SOURCE] = source }
    }

    suspend fun setDismissedVersion(version: String?) {
        context.dataStore.edit { prefs ->
            if (version.isNullOrBlank()) prefs.remove(Keys.DISMISSED_VERSION)
            else prefs[Keys.DISMISSED_VERSION] = version
        }
    }

    private suspend fun updateSelections(transform: (Selections) -> Selections) {
        val current = selections.first()
        context.dataStore.edit { it[Keys.SELECTIONS] = json.encodeToString(transform(current)) }
    }

    companion object {
        fun newServer(
            url: String,
            username: String?,
            password: String?,
            name: String,
            backend: String = AgentBackends.OPENCODE_ID,
        ): ServerProfile =
            ServerProfile(
                id = UUID.randomUUID().toString(),
                url = url,
                backend = backend,
                username = username?.takeIf { it.isNotBlank() },
                password = password?.takeIf { it.isNotBlank() },
                name = name.trim(),
            )

        fun sessionKey(serverId: String, projectPath: String): String = "$serverId|$projectPath"
    }
}
