package com.lumenconnection.stream.config

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lumenconnection.stream.player.SoundSettings
import com.lumenconnection.stream.ui.theme.DEFAULT_DARK
import com.lumenconnection.stream.ui.theme.DEFAULT_LIGHT
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class Engine { AUTO, NEWPIPE, YTDLP }

/** Espelha o tema do desktop, que tem claro/escuro explícitos além do sistema. */
enum class ThemeMode { SYSTEM, DARK, LIGHT }

enum class LanguageMode { System, PtBr, En }

/** Tudo que decide a aparência, lido de uma vez para o tema não piscar em etapas. */
data class Appearance(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val darkPalette: String = DEFAULT_DARK,
    val lightPalette: String = DEFAULT_LIGHT,
    /** Cor em "#rrggbb"; nulo usa o destaque do próprio tema. */
    val accent: String? = null,
    val accentFromCover: Boolean = false,
    /** Playlists e artistas abrem nas cores da capa. */
    val coverPages: Boolean = true,
    /** Disco girando no player, no lugar da capa. */
    val vinyl: Boolean = false,
    val highContrast: Boolean = false,
    val compact: Boolean = false,
    val reduceMotion: Boolean = false,
)

/** Onde a reprodução parou no desktop, vinda do último snapshot. */
data class DesktopPlayback(
    val trackRemoteId: Long,
    val positionMs: Long,
    val contextName: String,
)

/** Computador pareado. Nulo enquanto não houver pareamento. */
data class PairedServer(
    val serverId: String,
    val name: String,
    val host: String,
    val port: Int,
    val token: String,
)

/**
 * Preferências do app. Volume e fila não ficam aqui: o estado de reprodução é
 * do banco da biblioteca (`playback_state`), que é a fonte da verdade.
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val ENGINE = stringPreferencesKey("engine")
        val RATE_LIMIT_KBPS = intPreferencesKey("rate_limit_kbps")
        val CUSTOM_TREE_URI = stringPreferencesKey("custom_tree_uri")
        val SUBTITLES = booleanPreferencesKey("subtitles")
        val PLAYLIST = booleanPreferencesKey("playlist")
        val HISTORY_IMPORTED = booleanPreferencesKey("history_imported")
        val LAST_FORMAT = stringPreferencesKey("last_format")

        // As chaves da 0.x continuam valendo: quem atualiza mantém o que escolheu.
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val COMPACT = booleanPreferencesKey("compact")
        val DARK_PALETTE = stringPreferencesKey("dark_palette")
        val LIGHT_PALETTE = stringPreferencesKey("light_palette")
        val ACCENT = stringPreferencesKey("accent")
        val ACCENT_FROM_COVER = booleanPreferencesKey("accent_from_cover")
        val COVER_PAGES = booleanPreferencesKey("cover_pages")
        val VINYL = booleanPreferencesKey("vinyl")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val LANGUAGE = stringPreferencesKey("language")
        val SOUND = stringPreferencesKey("sound")

        val ONLINE_LYRICS = booleanPreferencesKey("online_lyrics")
        val ONLINE_INFO = booleanPreferencesKey("online_info")
        val FRESH_SHUFFLE = booleanPreferencesKey("fresh_shuffle")
        val TRIM_SILENCE = booleanPreferencesKey("trim_silence")
        // "last_sync…": os números das músicas são deste aparelho, não viajam num backup.
        val WEEK = stringPreferencesKey("last_sync_free_week")
        val EXTRAS_REV = stringPreferencesKey("sync_extras_rev")

        val LAST_YTDLP_UPDATE = longPreferencesKey("last_ytdlp_update")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val LAST_APP_UPDATE_CHECK = longPreferencesKey("last_app_update_check")
        val SKIPPED_VERSION = stringPreferencesKey("skipped_version")
        val SEEN_VERSION = stringPreferencesKey("seen_version")

        val SYNC_SERVER_ID = stringPreferencesKey("sync_server_id")
        val SYNC_SERVER_NAME = stringPreferencesKey("sync_server_name")
        val SYNC_HOST = stringPreferencesKey("sync_host")
        val SYNC_PORT = intPreferencesKey("sync_port")
        val SYNC_TOKEN = stringPreferencesKey("sync_token")
        val LAST_SYNC_AT = longPreferencesKey("last_sync_at")
        val SYNC_ALL_PLAYLISTS = booleanPreferencesKey("sync_all_playlists")
        val DEVICE_ID = stringPreferencesKey("device_id")

        // Guardado por `remoteId` porque os ids locais diferem dos do desktop.
        val DESKTOP_TRACK = longPreferencesKey("desktop_track_remote_id")
        val DESKTOP_POSITION = longPreferencesKey("desktop_position_ms")
        val DESKTOP_CONTEXT = stringPreferencesKey("desktop_context_name")
    }

    private val prefs: Flow<Preferences> = context.dataStore.data

    private fun <T> read(block: (Preferences) -> T): Flow<T> = prefs.map(block).distinctUntilChanged()

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }

    private inline fun <reified E : Enum<E>> Preferences.enumOr(
        key: Preferences.Key<String>,
        default: E,
    ): E = this[key]?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: default

    // --- Downloads ---

    val engine: Flow<Engine> = read { it.enumOr(Keys.ENGINE, Engine.AUTO) }
    val rateLimitKbps: Flow<Int> = read { it[Keys.RATE_LIMIT_KBPS] ?: 0 }
    val customTreeUri: Flow<String?> = read { it[Keys.CUSTOM_TREE_URI] }
    val subtitles: Flow<Boolean> = read { it[Keys.SUBTITLES] ?: false }
    val playlist: Flow<Boolean> = read { it[Keys.PLAYLIST] ?: false }

    /** Último formato usado: quem só baixa música não escolhe de novo a cada link. */
    val lastFormat: Flow<String?> = read { it[Keys.LAST_FORMAT] }

    /** Os áudios baixados na 0.x já foram levados para a biblioteca? */
    suspend fun historyImported(): Boolean = prefs.first()[Keys.HISTORY_IMPORTED] ?: false
    suspend fun setHistoryImported() = edit { it[Keys.HISTORY_IMPORTED] = true }

    suspend fun setEngine(value: Engine) = edit { it[Keys.ENGINE] = value.name }
    suspend fun setRateLimitKbps(value: Int) = edit { it[Keys.RATE_LIMIT_KBPS] = value.coerceAtLeast(0) }
    suspend fun setCustomTreeUri(value: String?) = edit {
        if (value == null) it.remove(Keys.CUSTOM_TREE_URI) else it[Keys.CUSTOM_TREE_URI] = value
    }
    suspend fun setSubtitles(value: Boolean) = edit { it[Keys.SUBTITLES] = value }
    suspend fun setPlaylist(value: Boolean) = edit { it[Keys.PLAYLIST] = value }
    suspend fun setLastFormat(value: String) = edit { it[Keys.LAST_FORMAT] = value }

    // --- Aparência e idioma ---

    val appearance: Flow<Appearance> = read {
        Appearance(
            mode = it.enumOr(Keys.THEME_MODE, ThemeMode.SYSTEM),
            darkPalette = it[Keys.DARK_PALETTE] ?: DEFAULT_DARK,
            lightPalette = it[Keys.LIGHT_PALETTE] ?: DEFAULT_LIGHT,
            accent = it[Keys.ACCENT],
            accentFromCover = it[Keys.ACCENT_FROM_COVER] ?: false,
            coverPages = it[Keys.COVER_PAGES] ?: true,
            vinyl = it[Keys.VINYL] ?: false,
            highContrast = it[Keys.HIGH_CONTRAST] ?: false,
            compact = it[Keys.COMPACT] ?: false,
            reduceMotion = it[Keys.REDUCE_MOTION] ?: false,
        )
    }
    val language: Flow<LanguageMode> = read { it.enumOr(Keys.LANGUAGE, LanguageMode.System) }

    suspend fun setThemeMode(value: ThemeMode) = edit { it[Keys.THEME_MODE] = value.name }
    suspend fun setPalette(id: String, dark: Boolean) = edit {
        it[if (dark) Keys.DARK_PALETTE else Keys.LIGHT_PALETTE] = id
    }
    suspend fun setAccent(hex: String?) = edit {
        if (hex == null) it.remove(Keys.ACCENT) else it[Keys.ACCENT] = hex
    }
    suspend fun setAccentFromCover(value: Boolean) = edit { it[Keys.ACCENT_FROM_COVER] = value }
    suspend fun setCoverPages(value: Boolean) = edit { it[Keys.COVER_PAGES] = value }
    suspend fun setVinyl(value: Boolean) = edit { it[Keys.VINYL] = value }
    suspend fun setHighContrast(value: Boolean) = edit { it[Keys.HIGH_CONTRAST] = value }
    suspend fun setCompact(value: Boolean) = edit { it[Keys.COMPACT] = value }
    suspend fun setReduceMotion(value: Boolean) = edit { it[Keys.REDUCE_MOTION] = value }
    suspend fun setLanguage(value: LanguageMode) {
        // Espelha no SharedPreferences para o attachBaseContext conseguir ler o
        // idioma de forma síncrona antes de a Activity subir.
        LocaleOverride.persist(context, value)
        edit { it[Keys.LANGUAGE] = value.name }
    }

    // --- Som ---

    val sound: Flow<SoundSettings> = read { p ->
        p[Keys.SOUND]?.let { runCatching { Json.decodeFromString<SoundSettings>(it) }.getOrNull() }
            ?: SoundSettings()
    }

    suspend fun setSound(value: SoundSettings) = edit { it[Keys.SOUND] = Json.encodeToString(value) }

    // --- Internet e reprodução (2.7) ---

    /** Desligadas até a pessoa ler o que sai do aparelho. */
    val onlineLyrics: Flow<Boolean> = read { it[Keys.ONLINE_LYRICS] ?: false }
    val onlineInfo: Flow<Boolean> = read { it[Keys.ONLINE_INFO] ?: false }
    val freshShuffle: Flow<Boolean> = read { it[Keys.FRESH_SHUFFLE] ?: true }
    val trimSilence: Flow<Boolean> = read { it[Keys.TRIM_SILENCE] ?: false }

    suspend fun setOnlineLyrics(value: Boolean) = edit { it[Keys.ONLINE_LYRICS] = value }
    suspend fun setOnlineInfo(value: Boolean) = edit { it[Keys.ONLINE_INFO] = value }
    suspend fun setFreshShuffle(value: Boolean) = edit { it[Keys.FRESH_SHUFFLE] = value }
    suspend fun setTrimSilence(value: Boolean) = edit { it[Keys.TRIM_SILENCE] = value }

    /** A segunda-feira da lista guardada, em dias, e as músicas dela. */
    suspend fun week(): Pair<Long, List<Long>> {
        val parts = prefs.first()[Keys.WEEK].orEmpty().split(':')
        return (parts[0].toLongOrNull() ?: 0L) to parts.getOrElse(1) { "" }.split(',').mapNotNull { it.toLongOrNull() }
    }

    suspend fun setWeek(monday: Long, ids: List<Long>) = edit { it[Keys.WEEK] = "$monday:${ids.joinToString(",")}" }

    // --- Atualizações ---

    val lastYtDlpUpdate: Flow<Long> = read { it[Keys.LAST_YTDLP_UPDATE] ?: 0L }
    val autoCheckUpdates: Flow<Boolean> = read { it[Keys.AUTO_CHECK_UPDATES] ?: true }
    val lastAppUpdateCheck: Flow<Long> = read { it[Keys.LAST_APP_UPDATE_CHECK] ?: 0L }
    val skippedVersion: Flow<String> = read { it[Keys.SKIPPED_VERSION].orEmpty() }

    /** A última versão cujas novidades a pessoa já viu; vazio antes da 2.6. */
    suspend fun seenVersion(): String = prefs.first()[Keys.SEEN_VERSION].orEmpty()
    suspend fun setSeenVersion(value: String) = edit { it[Keys.SEEN_VERSION] = value }

    suspend fun setAutoCheckUpdates(value: Boolean) = edit { it[Keys.AUTO_CHECK_UPDATES] = value }
    suspend fun setLastAppUpdateCheck(value: Long) = edit { it[Keys.LAST_APP_UPDATE_CHECK] = value }
    suspend fun setSkippedVersion(value: String) = edit { it[Keys.SKIPPED_VERSION] = value }
    suspend fun setLastYtDlpUpdate(value: Long) = edit { it[Keys.LAST_YTDLP_UPDATE] = value }

    // --- Backup ---

    /** O que é deste aparelho ou é segredo: nem sai num backup, nem é trocado por um. */
    private fun travels(name: String) = !name.startsWith("sync_") && !name.startsWith("desktop_") &&
        !name.startsWith("last_sync") && !name.contains("update") && name !in setOf(
            Keys.DEVICE_ID.name, Keys.CUSTOM_TREE_URI.name, Keys.SEEN_VERSION.name, Keys.SKIPPED_VERSION.name,
        )

    suspend fun export(): String = buildJsonObject {
        prefs.first().asMap().filterKeys { travels(it.name) }.forEach { (key, value) ->
            when (value) {
                is Boolean -> put(key.name, value)
                is Number -> put(key.name, value)
                is String -> put(key.name, value)
            }
        }
    }.toString()

    suspend fun import(text: String) {
        val values = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        // Os números só existem com o tipo que o app usa: chave desconhecida fica de fora.
        val ints = setOf(Keys.RATE_LIMIT_KBPS.name)
        edit { p ->
            values.filterKeys(::travels).forEach { (name, element) ->
                val v = element as? JsonPrimitive ?: return@forEach
                when {
                    v.isString -> p[stringPreferencesKey(name)] = v.content
                    v.booleanOrNull != null -> p[booleanPreferencesKey(name)] = v.boolean
                    name in ints -> v.intOrNull?.let { p[intPreferencesKey(name)] = it }
                }
            }
        }
        // O idioma também mora fora daqui, para a tela já abrir nele.
        LocaleOverride.persist(context, language.first())
    }

    // --- Sincronização com o computador ---

    val pairedServer: Flow<PairedServer?> = read { p ->
        val id = p[Keys.SYNC_SERVER_ID]
        val token = p[Keys.SYNC_TOKEN]
        val host = p[Keys.SYNC_HOST]
        if (id.isNullOrBlank() || token.isNullOrBlank() || host.isNullOrBlank()) null
        else PairedServer(id, p[Keys.SYNC_SERVER_NAME] ?: host, host, p[Keys.SYNC_PORT] ?: 45150, token)
    }
    val lastSyncAt: Flow<Long> = read { it[Keys.LAST_SYNC_AT] ?: 0L }
    val syncAllPlaylists: Flow<Boolean> = read { it[Keys.SYNC_ALL_PLAYLISTS] ?: false }

    /** Estado de reprodução que veio do desktop no último snapshot. */
    val desktopPlayback: Flow<DesktopPlayback?> = read { p ->
        p[Keys.DESKTOP_TRACK]?.takeIf { it > 0 }?.let { remoteId ->
            DesktopPlayback(remoteId, p[Keys.DESKTOP_POSITION] ?: 0, p[Keys.DESKTOP_CONTEXT].orEmpty())
        }
    }

    /** Marca do último pacote de dados do computador, para não baixá-lo de novo sem mudança. */
    suspend fun extrasRev(): String = prefs.first()[Keys.EXTRAS_REV].orEmpty()
    suspend fun setExtrasRev(value: String) = edit { it[Keys.EXTRAS_REV] = value }

    suspend fun setSyncAllPlaylists(value: Boolean) = edit { it[Keys.SYNC_ALL_PLAYLISTS] = value }
    suspend fun setLastSyncAt(value: Long) = edit { it[Keys.LAST_SYNC_AT] = value }

    suspend fun saveDesktopPlayback(playback: DesktopPlayback?) = edit {
        if (playback == null) {
            it.remove(Keys.DESKTOP_TRACK)
            it.remove(Keys.DESKTOP_POSITION)
            it.remove(Keys.DESKTOP_CONTEXT)
        } else {
            it[Keys.DESKTOP_TRACK] = playback.trackRemoteId
            it[Keys.DESKTOP_POSITION] = playback.positionMs
            it[Keys.DESKTOP_CONTEXT] = playback.contextName
        }
    }

    suspend fun savePairedServer(server: PairedServer) = edit {
        it[Keys.SYNC_SERVER_ID] = server.serverId
        it[Keys.SYNC_SERVER_NAME] = server.name
        it[Keys.SYNC_HOST] = server.host
        it[Keys.SYNC_PORT] = server.port
        it[Keys.SYNC_TOKEN] = server.token
    }

    /** Chamado quando o desktop devolve 401 (token revogado) ou o usuário desfaz o pareamento. */
    suspend fun clearPairedServer() = edit {
        it.remove(Keys.SYNC_SERVER_ID)
        it.remove(Keys.SYNC_SERVER_NAME)
        it.remove(Keys.SYNC_HOST)
        it.remove(Keys.SYNC_PORT)
        it.remove(Keys.SYNC_TOKEN)
        it.remove(Keys.LAST_SYNC_AT)
        it.remove(Keys.EXTRAS_REV)
    }

    /** Atualiza só o endereço: o IP do desktop muda, mas o pareamento continua valendo. */
    suspend fun updateServerAddress(host: String, port: Int) = edit {
        it[Keys.SYNC_HOST] = host
        it[Keys.SYNC_PORT] = port
    }

    /** Identidade estável deste aparelho perante o desktop; criada na primeira leitura. */
    suspend fun deviceId(): String {
        prefs.first()[Keys.DEVICE_ID]?.takeIf { it.isNotBlank() }?.let { return it }
        val generated = java.util.UUID.randomUUID().toString()
        edit { it[Keys.DEVICE_ID] = generated }
        return generated
    }
}
