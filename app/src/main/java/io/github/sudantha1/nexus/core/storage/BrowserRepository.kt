package io.github.sudantha1.nexus.core.storage

import android.content.Context
import android.os.Bundle
import android.os.Parcel
import io.github.sudantha1.nexus.core.model.BackupPayload
import io.github.sudantha1.nexus.core.model.BookmarkItem
import io.github.sudantha1.nexus.core.model.BrowserSettings
import io.github.sudantha1.nexus.core.model.BrowserTab
import io.github.sudantha1.nexus.core.model.OfflineSnapshot
import io.github.sudantha1.nexus.core.model.SearchEngineConfig
import io.github.sudantha1.nexus.core.model.SitePolicy
import io.github.sudantha1.nexus.core.model.UserScript
import io.github.sudantha1.nexus.core.security.AtomicFileStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
private data class PersistedBrowserState(
    val settings: BrowserSettings = BrowserSettings(),
    val bookmarks: List<BookmarkItem> = emptyList(),
    val sitePolicies: Map<String, SitePolicy> = emptyMap(),
    val customSearchEngines: List<SearchEngineConfig> = emptyList(),
    val userScripts: List<UserScript> = emptyList(),
    val snapshots: List<OfflineSnapshot> = emptyList(),
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: String = "",
)

/**
 * Crash-safe repository persisting browser configuration, site policies, bookmarks,
 * !bang search engines, UserScripts, offline snapshots, and serialized inactive tab Bundles.
 */
class BrowserRepository(
    private val appContext: Context,
    private val ioScope: CoroutineScope,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val stateFile = File(appContext.filesDir, "browser_state.json")
    private val tabBundlesDir = File(appContext.filesDir, "tab_states")

    private val _settings = MutableStateFlow(BrowserSettings())
    val settings: StateFlow<BrowserSettings> = _settings.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<BookmarkItem>>(emptyList())
    val bookmarks: StateFlow<List<BookmarkItem>> = _bookmarks.asStateFlow()

    private val _sitePolicies = MutableStateFlow<Map<String, SitePolicy>>(emptyMap())
    val sitePolicies: StateFlow<Map<String, SitePolicy>> = _sitePolicies.asStateFlow()

    private val _customSearchEngines = MutableStateFlow<List<SearchEngineConfig>>(emptyList())
    val customSearchEngines: StateFlow<List<SearchEngineConfig>> = _customSearchEngines.asStateFlow()

    private val _userScripts = MutableStateFlow<List<UserScript>>(emptyList())
    val userScripts: StateFlow<List<UserScript>> = _userScripts.asStateFlow()

    private val _snapshots = MutableStateFlow<List<OfflineSnapshot>>(emptyList())
    val snapshots: StateFlow<List<OfflineSnapshot>> = _snapshots.asStateFlow()

    suspend fun loadInitialTabs(): Pair<List<BrowserTab>, String> = withContext(Dispatchers.IO) {
        val raw = AtomicFileStore.readTextOrNull(stateFile)
        val loaded = raw?.let {
            runCatching { json.decodeFromString<PersistedBrowserState>(it) }.getOrNull()
        } ?: PersistedBrowserState()

        _settings.value = loaded.settings
        _bookmarks.value = loaded.bookmarks
        _sitePolicies.value = loaded.sitePolicies
        _customSearchEngines.value = loaded.customSearchEngines
        _userScripts.value = loaded.userScripts
        _snapshots.value = loaded.snapshots.filter { File(it.filePath).exists() }

        val restoredTabs = loaded.tabs.map {
            it.copy(isLoading = false, progress = 0, isRendererCrashed = false, isHibernated = true)
        }.ifEmpty {
            listOf(
                BrowserTab(
                    id = UUID.randomUUID().toString(),
                    url = loaded.settings.homeUrl,
                    title = "Nexus",
                    lastActiveEpochMs = System.currentTimeMillis(),
                ),
            )
        }
        val activeId = loaded.activeTabId.takeIf { id -> restoredTabs.any { it.id == id } }
            ?: restoredTabs.first().id
        Pair(restoredTabs, activeId)
    }

    fun allSearchEngines(): List<SearchEngineConfig> =
        SearchEngineConfig.builtInEngines() + _customSearchEngines.value

    fun policyForHost(host: String?): SitePolicy {
        val normalized = host?.trim()?.lowercase()?.removePrefix("www.").orEmpty()
        if (normalized.isEmpty()) return SitePolicy(host = "")
        return _sitePolicies.value[normalized] ?: SitePolicy(host = normalized)
    }

    fun updateSettings(transform: (BrowserSettings) -> BrowserSettings, tabs: List<BrowserTab>, activeTabId: String) {
        _settings.value = transform(_settings.value)
        schedulePersist(tabs, activeTabId)
    }

    fun upsertSitePolicy(policy: SitePolicy, tabs: List<BrowserTab>, activeTabId: String) {
        val key = policy.host.trim().lowercase().removePrefix("www.")
        if (key.isEmpty()) return
        _sitePolicies.value = _sitePolicies.value.toMutableMap().apply {
            put(key, policy.copy(host = key))
        }
        schedulePersist(tabs, activeTabId)
    }

    fun removeSitePolicy(host: String, tabs: List<BrowserTab>, activeTabId: String) {
        val key = host.trim().lowercase().removePrefix("www.")
        _sitePolicies.value = _sitePolicies.value.toMutableMap().apply { remove(key) }
        schedulePersist(tabs, activeTabId)
    }

    fun toggleBookmark(title: String, url: String, tabs: List<BrowserTab>, activeTabId: String): Boolean {
        val current = _bookmarks.value
        val existing = current.firstOrNull { it.url == url }
        return if (existing != null) {
            _bookmarks.value = current.filterNot { it.id == existing.id }
            schedulePersist(tabs, activeTabId)
            false
        } else {
            val item = BookmarkItem(
                id = UUID.randomUUID().toString(),
                title = title.ifBlank { url },
                url = url,
                createdAtEpochMs = System.currentTimeMillis(),
            )
            _bookmarks.value = listOf(item) + current
            schedulePersist(tabs, activeTabId)
            true
        }
    }

    fun removeBookmark(id: String, tabs: List<BrowserTab>, activeTabId: String) {
        _bookmarks.value = _bookmarks.value.filterNot { it.id == id }
        schedulePersist(tabs, activeTabId)
    }

    fun upsertCustomSearchEngine(engine: SearchEngineConfig, tabs: List<BrowserTab>, activeTabId: String) {
        val cleanBang = if (engine.bang.startsWith("!")) engine.bang.trim() else "!${engine.bang.trim()}"
        val sanitized = engine.copy(bang = cleanBang.lowercase(), isBuiltIn = false)
        val current = _customSearchEngines.value.filterNot { it.id == sanitized.id }
        _customSearchEngines.value = current + sanitized
        schedulePersist(tabs, activeTabId)
    }

    fun deleteCustomSearchEngine(id: String, tabs: List<BrowserTab>, activeTabId: String) {
        _customSearchEngines.value = _customSearchEngines.value.filterNot { it.id == id }
        schedulePersist(tabs, activeTabId)
    }

    fun upsertUserScript(script: UserScript, tabs: List<BrowserTab>, activeTabId: String) {
        val current = _userScripts.value.filterNot { it.id == script.id }
        _userScripts.value = current + script
        schedulePersist(tabs, activeTabId)
    }

    fun deleteUserScript(id: String, tabs: List<BrowserTab>, activeTabId: String) {
        _userScripts.value = _userScripts.value.filterNot { it.id == id }
        schedulePersist(tabs, activeTabId)
    }

    fun addSnapshot(snapshot: OfflineSnapshot, tabs: List<BrowserTab>, activeTabId: String) {
        _snapshots.value = listOf(snapshot) + _snapshots.value
        schedulePersist(tabs, activeTabId)
    }

    fun deleteSnapshot(id: String, tabs: List<BrowserTab>, activeTabId: String) {
        val target = _snapshots.value.firstOrNull { it.id == id }
        _snapshots.value = _snapshots.value.filterNot { it.id == id }
        if (target != null) {
            ioScope.launch(Dispatchers.IO) {
                runCatching { File(target.filePath).delete() }
            }
        }
        schedulePersist(tabs, activeTabId)
    }

    fun persistTabs(tabs: List<BrowserTab>, activeTabId: String) {
        schedulePersist(tabs, activeTabId)
    }

    fun buildBackupPayload(): BackupPayload = BackupPayload(
        exportedAtEpochMs = System.currentTimeMillis(),
        settings = _settings.value,
        bookmarks = _bookmarks.value,
        sitePolicies = _sitePolicies.value,
        customSearchEngines = _customSearchEngines.value,
        userScripts = _userScripts.value,
    )

    fun applyBackupPayload(payload: BackupPayload, tabs: List<BrowserTab>, activeTabId: String) {
        _settings.value = payload.settings
        _bookmarks.value = payload.bookmarks
        _sitePolicies.value = payload.sitePolicies
        _customSearchEngines.value = payload.customSearchEngines
        _userScripts.value = payload.userScripts
        schedulePersist(tabs, activeTabId)
    }

    /**
     * Serializes an inactive tab's WebView navigation Bundle to disk atomically so the live WebView
     * can be recycled with near-zero RAM retention.
     */
    fun saveTabWebViewBundle(tabId: String, bundle: Bundle) {
        val bytes = runCatching {
            val parcel = Parcel.obtain()
            try {
                bundle.writeToParcel(parcel, 0)
                parcel.marshall()
            } finally {
                parcel.recycle()
            }
        }.getOrNull() ?: return

        // Guard against oversized bundles (> 2 MB) causing IPC/storage bloat
        if (bytes.size > 2 * 1024 * 1024) return

        ioScope.launch(Dispatchers.IO) {
            runCatching {
                AtomicFileStore.writeBytesAtomically(tabBundleFile(tabId), bytes)
            }
        }
    }

    fun loadTabWebViewBundle(tabId: String): Bundle? {
        val bytes = AtomicFileStore.readBytesOrNull(tabBundleFile(tabId)) ?: return null
        return runCatching {
            val parcel = Parcel.obtain()
            try {
                parcel.unmarshall(bytes, 0, bytes.size)
                parcel.setDataPosition(0)
                Bundle.CREATOR.createFromParcel(parcel)
            } finally {
                parcel.recycle()
            }
        }.getOrNull()
    }

    fun deleteTabWebViewBundle(tabId: String) {
        ioScope.launch(Dispatchers.IO) {
            runCatching { tabBundleFile(tabId).delete() }
        }
    }

    private fun tabBundleFile(tabId: String): File {
        val safeName = tabId.filter { it.isLetterOrDigit() || it == '-' }
        return File(tabBundlesDir, "$safeName.bundle")
    }

    private fun schedulePersist(tabs: List<BrowserTab>, activeTabId: String) {
        val snapshot = PersistedBrowserState(
            settings = _settings.value,
            bookmarks = _bookmarks.value,
            sitePolicies = _sitePolicies.value,
            customSearchEngines = _customSearchEngines.value,
            userScripts = _userScripts.value,
            snapshots = _snapshots.value,
            tabs = tabs,
            activeTabId = activeTabId,
        )
        ioScope.launch(Dispatchers.IO) {
            runCatching {
                AtomicFileStore.writeTextAtomically(stateFile, json.encodeToString(snapshot))
            }
        }
    }
}
