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
import mihon.krold.extras.model.CachedIdentityEntry
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtrasSettings
import mihon.krold.extras.model.MangaExtraOverride
import mihon.krold.extras.model.ResolvedIdentity
import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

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
    private val identityCacheFile: File by lazy { File(dir, "identity_cache.json") }

    private var overridesCache: MutableMap<Long, MangaExtraOverride>? = null
    private var settingsCache: ExtrasSettings? = null
    private var identityCache: MutableMap<Long, CachedIdentityEntry>? = null

    suspend fun getOverride(mangaId: Long): MangaExtraOverride? = mutex.withLock {
        loadOverridesLocked()[mangaId]
    }

    suspend fun saveOverride(mangaId: Long, override: MangaExtraOverride) = mutex.withLock {
        val map = loadOverridesLocked()
        map[mangaId] = override
        removeCachedIdentityLocked(mangaId)
        writeAtomic(overridesFile, json.encodeToString(map))
    }

    suspend fun clearOverride(mangaId: Long) = mutex.withLock {
        val map = loadOverridesLocked()
        if (map.remove(mangaId) != null) {
            writeAtomic(overridesFile, json.encodeToString(map))
        }
        removeCachedIdentityLocked(mangaId)
    }

    suspend fun getSettings(): ExtrasSettings = mutex.withLock {
        settingsCache ?: readSettingsLocked().also { settingsCache = it }
    }

    suspend fun saveSettings(settings: ExtrasSettings) = mutex.withLock {
        val normalized = settings.copy(sfwDefaultMigrated = true)
        settingsCache = normalized
        writeAtomic(settingsFile, json.encodeToString(normalized), restrictPermissions = true)
    }

    suspend fun getCachedIdentity(mangaId: Long): ResolvedIdentity? = mutex.withLock {
        val map = loadIdentityCacheLocked()
        val entry = map[mangaId] ?: return@withLock null
        val ageMs = Clock.System.now().toEpochMilliseconds() - entry.cachedAtEpochMs
        if (ageMs > IDENTITY_TTL_MS) {
            map.remove(mangaId)
            writeAtomic(identityCacheFile, json.encodeToString(map))
            return@withLock null
        }
        entry.identity
    }

    suspend fun putCachedIdentity(mangaId: Long, identity: ResolvedIdentity) = mutex.withLock {
        val map = loadIdentityCacheLocked()
        if (map.size >= MAX_CACHED_IDENTITIES) {
            val oldestKey = map.entries.minByOrNull { it.value.cachedAtEpochMs }?.key
            if (oldestKey != null) map.remove(oldestKey)
        }
        map[mangaId] = CachedIdentityEntry(
            identity = identity,
            cachedAtEpochMs = Clock.System.now().toEpochMilliseconds(),
        )
        writeAtomic(identityCacheFile, json.encodeToString(map))
    }

    suspend fun clearIdentityCache() = mutex.withLock {
        identityCache = mutableMapOf()
        withContext(Dispatchers.IO) {
            runCatching { identityCacheFile.delete() }
        }
    }

    private suspend fun removeCachedIdentityLocked(mangaId: Long) {
        val map = loadIdentityCacheLocked()
        if (map.remove(mangaId) != null) {
            writeAtomic(identityCacheFile, json.encodeToString(map))
        }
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

    private suspend fun loadIdentityCacheLocked(): MutableMap<Long, CachedIdentityEntry> {
        identityCache?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            if (!identityCacheFile.exists()) {
                mutableMapOf()
            } else {
                runCatching {
                    json.decodeFromString<Map<Long, CachedIdentityEntry>>(identityCacheFile.readText()).toMutableMap()
                }.getOrDefault(mutableMapOf())
            }
        }
        identityCache = loaded
        return loaded
    }

    private suspend fun readSettingsLocked(): ExtrasSettings {
        val loaded = withContext(Dispatchers.IO) {
            if (!settingsFile.exists()) {
                ExtrasSettings(sfwDefaultMigrated = true)
            } else {
                applyOwnerOnlyPermissions(settingsFile)
                runCatching {
                    json.decodeFromString<ExtrasSettings>(settingsFile.readText())
                }.getOrDefault(ExtrasSettings(sfwDefaultMigrated = true))
            }
        }
        if (!loaded.sfwDefaultMigrated) {
            val migrated = loaded.copy(
                defaultRatingFilter = ExtraRatingFilter.SFW,
                sfwDefaultMigrated = true,
            )
            writeAtomic(settingsFile, json.encodeToString(migrated), restrictPermissions = true)
            return migrated
        }
        return loaded
    }

    private suspend fun writeAtomic(
        target: File,
        content: String,
        restrictPermissions: Boolean = false,
    ) {
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            val tmp = File(dir, "${target.name}.tmp")
            if (restrictPermissions) {
                tmp.createNewFile()
                applyOwnerOnlyPermissions(tmp)
            }
            tmp.writeText(content)
            if (!tmp.renameTo(target)) {
                if (restrictPermissions) {
                    target.createNewFile()
                    applyOwnerOnlyPermissions(target)
                }
                target.writeText(content)
                tmp.delete()
            } else if (restrictPermissions) {
                applyOwnerOnlyPermissions(target)
            }
        }
    }

    private fun applyOwnerOnlyPermissions(file: File) {
        file.setReadable(false, false)
        file.setReadable(true, true)
        file.setWritable(false, false)
        file.setWritable(true, true)
    }

    companion object {
        private val IDENTITY_TTL_MS = 7.days.inWholeMilliseconds
        private const val MAX_CACHED_IDENTITIES = 300
    }
}
