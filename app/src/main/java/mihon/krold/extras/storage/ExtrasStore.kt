package mihon.krold.extras.storage

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import mihon.krold.extras.model.ExtrasSettings
import mihon.krold.extras.model.MangaExtraOverride
import mihon.krold.extras.model.ResolvedIdentity
import java.io.File

@Inject
@SingleIn(AppScope::class)
class ExtrasStore(
    private val context: Context,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val mutex = Mutex()
    private val dir: File by lazy { File(context.filesDir, "krold_extras").apply { mkdirs() } }
    private val overridesFile: File by lazy { File(dir, "overrides.json") }
    private val settingsFile: File by lazy { File(dir, "settings.json") }

    private var overridesCache: MutableMap<Long, MangaExtraOverride>? = null
    private var settingsCache: ExtrasSettings? = null
    private val identityCache = LinkedHashMap<Long, ResolvedIdentity>()

    suspend fun getOverride(mangaId: Long): MangaExtraOverride? = mutex.withLock {
        loadOverridesLocked()[mangaId]
    }

    suspend fun saveOverride(mangaId: Long, override: MangaExtraOverride) = mutex.withLock {
        val map = loadOverridesLocked()
        map[mangaId] = override
        identityCache.remove(mangaId)
        writeAtomic(overridesFile, json.encodeToString(map))
    }

    suspend fun clearOverride(mangaId: Long) = mutex.withLock {
        val map = loadOverridesLocked()
        if (map.remove(mangaId) != null) {
            writeAtomic(overridesFile, json.encodeToString(map))
        }
        identityCache.remove(mangaId)
    }

    suspend fun getSettings(): ExtrasSettings = mutex.withLock {
        settingsCache ?: readSettingsLocked().also { settingsCache = it }
    }

    suspend fun saveSettings(settings: ExtrasSettings) = mutex.withLock {
        settingsCache = settings
        writeAtomic(settingsFile, json.encodeToString(settings))
    }

    suspend fun getCachedIdentity(mangaId: Long): ResolvedIdentity? = mutex.withLock {
        identityCache[mangaId]
    }

    suspend fun putCachedIdentity(mangaId: Long, identity: ResolvedIdentity) = mutex.withLock {
        if (identityCache.size >= 100) {
            val oldest = identityCache.keys.firstOrNull()
            if (oldest != null) identityCache.remove(oldest)
        }
        identityCache[mangaId] = identity
    }

    suspend fun clearMemoryCache() = mutex.withLock {
        identityCache.clear()
    }

    private suspend fun loadOverridesLocked(): MutableMap<Long, MangaExtraOverride> {
        overridesCache?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            if (!overridesFile.exists()) {
                mutableMapOf()
            } else {
                runCatching {
                    json.decodeFromString<Map<Long, MangaExtraOverride>>(overridesFile.readText()).toMutableMap()
                }.getOrDefault(mutableMapOf())
            }
        }
        overridesCache = loaded
        return loaded
    }

    private suspend fun readSettingsLocked(): ExtrasSettings {
        return withContext(Dispatchers.IO) {
            if (!settingsFile.exists()) {
                ExtrasSettings()
            } else {
                runCatching {
                    json.decodeFromString<ExtrasSettings>(settingsFile.readText())
                }.getOrDefault(ExtrasSettings())
            }
        }
    }

    private suspend fun writeAtomic(target: File, content: String) {
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            val tmp = File(dir, "${target.name}.tmp")
            tmp.writeText(content)
            if (!tmp.renameTo(target)) {
                target.writeText(content)
                tmp.delete()
            }
        }
    }
}
