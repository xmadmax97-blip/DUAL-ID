package com.example.extensions

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.WebResourceResponse
import com.example.model.ContentScriptSpec
import com.example.model.DeckId
import com.example.model.ExtensionCompatLevel
import com.example.model.InstalledExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

/**
 * Isolated Quetta / Chrome Manifest V2 & V3 ZIP extension installer, registry,
 * URL pattern matcher, content script injector, and local popup asset server.
 */
class ExtensionManager(private val context: Context) {

    private val rootDir = File(context.filesDir, "extensions").apply { mkdirs() }
    private val maxTotalBytes = 50L * 1024L * 1024L // 50 MB safety cap
    private val maxEntries = 1200

    private val _extensionsA = MutableStateFlow(loadRegistry(DeckId.A))
    val extensionsA: StateFlow<List<InstalledExtension>> = _extensionsA.asStateFlow()

    private val _extensionsB = MutableStateFlow(loadRegistry(DeckId.B))
    val extensionsB: StateFlow<List<InstalledExtension>> = _extensionsB.asStateFlow()

    // In-memory cache avoids disk reads on every page load inside both browsers
    private val fileTextCache = ConcurrentHashMap<String, String>()

    fun getExtensions(deckId: DeckId): List<InstalledExtension> {
        return when (deckId) {
            DeckId.A -> _extensionsA.value
            DeckId.B -> _extensionsB.value
        }
    }

    suspend fun importZipExtension(deckId: DeckId, uri: Uri): Result<InstalledExtension> =
        withContext(Dispatchers.IO) {
            val extId = "ext_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val deckDir = File(rootDir, deckId.storageKey).apply { mkdirs() }
            val tempDir = File(deckDir, "${extId}_tmp")
            val finalDir = File(deckDir, extId)

            try {
                if (tempDir.exists()) tempDir.deleteRecursively()
                tempDir.mkdirs()

                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: return@withContext Result.failure(IllegalArgumentException("Unable to open selected ZIP file."))

                var totalBytes = 0L
                var entryCount = 0
                val buffer = ByteArray(8192)
                val canonicalTemp = tempDir.canonicalPath + File.separator

                inputStream.use { raw ->
                    ZipInputStream(BufferedInputStream(raw)).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            entryCount++
                            if (entryCount > maxEntries) {
                                throw SecurityException("Extension ZIP contains too many files (max $maxEntries).")
                            }
                            val entryName = entry.name.replace('\\', '/')
                            if (entryName.contains("__MACOSX") || entryName.startsWith("/")) {
                                zis.closeEntry()
                                entry = zis.nextEntry
                                continue
                            }

                            val targetFile = File(tempDir, entryName)
                            if (!targetFile.canonicalPath.startsWith(canonicalTemp)) {
                                throw SecurityException("Blocked unsafe ZIP path entry.")
                            }

                            if (entry.isDirectory) {
                                targetFile.mkdirs()
                            } else {
                                targetFile.parentFile?.mkdirs()
                                FileOutputStream(targetFile).use { fos ->
                                    var read = zis.read(buffer)
                                    while (read != -1) {
                                        totalBytes += read
                                        if (totalBytes > maxTotalBytes) {
                                            throw SecurityException("Extension ZIP exceeds 50 MB limit.")
                                        }
                                        fos.write(buffer, 0, read)
                                        read = zis.read(buffer)
                                    }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }

                // Locate manifest.json either at root or inside a single top-level directory
                val manifestFile = findManifestFile(tempDir)
                    ?: run {
                        tempDir.deleteRecursively()
                        return@withContext Result.failure<InstalledExtension>(
                            IllegalArgumentException("No manifest.json found. Please choose a valid Quetta / Chrome extension .zip.")
                        )
                    }

                val extensionContentRoot = manifestFile.parentFile ?: tempDir
                val manifestJson = JSONObject(manifestFile.readText(Charsets.UTF_8))

                // Move effective extension root to finalDir
                if (finalDir.exists()) finalDir.deleteRecursively()
                if (extensionContentRoot.canonicalPath == tempDir.canonicalPath) {
                    if (!tempDir.renameTo(finalDir)) {
                        tempDir.copyRecursively(finalDir, overwrite = true)
                        tempDir.deleteRecursively()
                    }
                } else {
                    extensionContentRoot.copyRecursively(finalDir, overwrite = true)
                    tempDir.deleteRecursively()
                }

                val parsed = parseManifest(
                    id = extId,
                    deckId = deckId,
                    installDir = finalDir,
                    manifest = manifestJson,
                    sizeBytes = totalBytes
                )

                val updated = listOf(parsed) + getExtensions(deckId)
                saveRegistry(deckId, updated)
                emitRegistry(deckId, updated)
                Result.success(parsed)
            } catch (e: Exception) {
                tempDir.deleteRecursively()
                finalDir.deleteRecursively()
                Result.failure(e)
            }
        }

    fun toggleExtension(deckId: DeckId, extId: String, enabled: Boolean) {
        val updated = getExtensions(deckId).map {
            if (it.id == extId) it.copy(enabled = enabled) else it
        }
        saveRegistry(deckId, updated)
        emitRegistry(deckId, updated)
    }

    fun deleteExtension(deckId: DeckId, extId: String) {
        val target = getExtensions(deckId).firstOrNull { it.id == extId }
        if (target != null) {
            fileTextCache.keys.removeIf { it.startsWith(target.installDirPath) }
            File(target.installDirPath).deleteRecursively()
        }
        val updated = getExtensions(deckId).filterNot { it.id == extId }
        saveRegistry(deckId, updated)
        emitRegistry(deckId, updated)
    }

    /**
     * Returns matching enabled extensions count and a single JS payload that safely
     * injects matching CSS + Chrome extension API polyfill + JS content scripts.
     */
    fun buildInjectionPayload(deckId: DeckId, url: String, phase: String = "document_end"): Pair<Int, String> {
        if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
            return 0 to ""
        }
        val activeExts = getExtensions(deckId).filter { it.enabled }
        val sb = StringBuilder()
        var matchedExtCount = 0

        for (ext in activeExts) {
            val matchingSpecs = ext.contentScripts.filter { spec ->
                val matchesUrl = spec.matches.any { pattern -> matchesChromePattern(pattern, url) }
                val excluded = spec.excludeMatches.any { pattern -> matchesChromePattern(pattern, url) }
                matchesUrl && !excluded
            }
            if (matchingSpecs.isEmpty()) continue
            matchedExtCount++

            val safeExtDir = File(ext.installDirPath)
            val extOrigin = "https://ext-local.dualdeck/${ext.id}/"
            val storagePrefix = "dd_ext_${deckId.storageKey}_${ext.id}_"

            // Wrap each extension in its own IIFE with isolated chrome shim
            sb.append("(function(){\n")
            sb.append("const __ddExtKey = '${escapeJs(ext.id)}_${phase}';\n")
            sb.append("if(window.__ddLoaded && window.__ddLoaded[__ddExtKey]) return;\n")
            sb.append("window.__ddLoaded = window.__ddLoaded || {}; window.__ddLoaded[__ddExtKey] = true;\n")

            // Inject CSS rules safely
            for (spec in matchingSpecs) {
                if (!matchesRunAt(spec.runAt, phase)) continue
                for (cssRel in spec.cssFiles) {
                    val cssFile = safeResolve(safeExtDir, cssRel) ?: continue
                    if (cssFile.exists() && cssFile.isFile) {
                        val cssText = fileTextCache.getOrPut(cssFile.absolutePath) {
                            cssFile.readText(Charsets.UTF_8)
                        }
                        sb.append(
                            """
                            try {
                              const st = document.createElement('style');
                              st.setAttribute('data-dualdeck-ext', '${escapeJs(ext.id)}');
                              st.textContent = ${JSONObject.quote(cssText)};
                              (document.head || document.documentElement).appendChild(st);
                            } catch(e){}
                            """.trimIndent()
                        ).append('\n')
                    }
                }
            }

            // Minimal Chrome Extension API compatibility shim scoped per extension
            sb.append(buildChromeApiShim(ext, extOrigin, storagePrefix)).append('\n')

            // Inject JS content scripts
            for (spec in matchingSpecs) {
                if (!matchesRunAt(spec.runAt, phase)) continue
                for (jsRel in spec.jsFiles) {
                    val jsFile = safeResolve(safeExtDir, jsRel) ?: continue
                    if (jsFile.exists() && jsFile.isFile) {
                        val jsText = fileTextCache.getOrPut(jsFile.absolutePath) {
                            jsFile.readText(Charsets.UTF_8)
                        }
                        sb.append("try {\n")
                        sb.append(jsText)
                        sb.append("\n} catch(err) { console.warn('[DualDeck Ext ${escapeJs(ext.name)}]', err); }\n")
                    }
                }
            }
            sb.append("})();\n")
        }

        return matchedExtCount to sb.toString()
    }

    /**
     * Serves local extension resources (popup HTML, JS modules, CSS, icons) via
     * virtual origin `https://ext-local.dualdeck/<ext_id>/<path>`.
     */
    fun interceptExtensionResource(deckId: DeckId, url: String): WebResourceResponse? {
        val prefix = "https://ext-local.dualdeck/"
        if (!url.startsWith(prefix)) return null
        val remainder = url.removePrefix(prefix).substringBefore('?').substringBefore('#')
        val extId = remainder.substringBefore('/')
        val relPath = remainder.substringAfter('/', "")
        val ext = getExtensions(deckId).firstOrNull { it.id == extId } ?: return null
        val target = safeResolve(File(ext.installDirPath), relPath) ?: return null
        if (!target.exists() || !target.isFile) return null
        val mime = guessMimeType(target.name)
        return WebResourceResponse(mime, "UTF-8", FileInputStream(target))
    }

    fun getPopupUrl(ext: InstalledExtension): String? {
        val popup = ext.popupRelativePath?.trim()?.removePrefix("/") ?: return null
        if (popup.isEmpty()) return null
        return "https://ext-local.dualdeck/${ext.id}/$popup"
    }

    fun getExtensionIconFile(ext: InstalledExtension): File? {
        val icon = ext.iconRelativePath ?: return null
        val resolved = safeResolve(File(ext.installDirPath), icon) ?: return null
        return resolved.takeIf { it.exists() && it.isFile }
    }

    private fun buildChromeApiShim(
        ext: InstalledExtension,
        extOrigin: String,
        storagePrefix: String
    ): String {
        val safeName = JSONObject.quote(ext.name)
        val safeVersion = JSONObject.quote(ext.version)
        val safeId = JSONObject.quote(ext.id)
        val safeOrigin = JSONObject.quote(extOrigin)
        val safePrefix = JSONObject.quote(storagePrefix)

        return """
        const __ddMakeStorage = () => ({
          get(keys, cb) {
            const out = {};
            try {
              if (keys == null) {
                for (let i = 0; i < localStorage.length; i++) {
                  const k = localStorage.key(i);
                  if (k && k.startsWith($safePrefix)) {
                    out[k.slice($safePrefix.length)] = JSON.parse(localStorage.getItem(k));
                  }
                }
              } else if (typeof keys === 'string') {
                const v = localStorage.getItem($safePrefix + keys);
                if (v !== null) out[keys] = JSON.parse(v);
              } else if (Array.isArray(keys)) {
                keys.forEach(k => {
                  const v = localStorage.getItem($safePrefix + k);
                  if (v !== null) out[k] = JSON.parse(v);
                });
              } else if (typeof keys === 'object') {
                Object.keys(keys).forEach(k => {
                  const v = localStorage.getItem($safePrefix + k);
                  out[k] = v !== null ? JSON.parse(v) : keys[k];
                });
              }
            } catch(e){}
            if (typeof cb === 'function') cb(out);
            return Promise.resolve(out);
          },
          set(obj, cb) {
            try {
              Object.keys(obj || {}).forEach(k => {
                localStorage.setItem($safePrefix + k, JSON.stringify(obj[k]));
              });
            } catch(e){}
            if (typeof cb === 'function') cb();
            return Promise.resolve();
          },
          remove(keys, cb) {
            try {
              const list = Array.isArray(keys) ? keys : [keys];
              list.forEach(k => localStorage.removeItem($safePrefix + k));
            } catch(e){}
            if (typeof cb === 'function') cb();
            return Promise.resolve();
          },
          clear(cb) {
            try {
              const rm = [];
              for (let i = 0; i < localStorage.length; i++) {
                const k = localStorage.key(i);
                if (k && k.startsWith($safePrefix)) rm.push(k);
              }
              rm.forEach(k => localStorage.removeItem(k));
            } catch(e){}
            if (typeof cb === 'function') cb();
            return Promise.resolve();
          }
        });
        window.chrome = window.chrome || {};
        window.chrome.runtime = Object.assign(window.chrome.runtime || {}, {
          id: $safeId,
          getURL: (p) => $safeOrigin + String(p || '').replace(/^\/+/, ''),
          getManifest: () => ({ name: $safeName, version: $safeVersion, manifest_version: ${ext.manifestVersion} }),
          sendMessage: (msg, cb) => { if (typeof cb === 'function') cb(undefined); return Promise.resolve(); },
          onMessage: { addListener: () => {}, removeListener: () => {} }
        });
        window.chrome.storage = window.chrome.storage || { local: __ddMakeStorage(), sync: __ddMakeStorage() };
        window.chrome.i18n = window.chrome.i18n || { getMessage: (k) => k };
        window.browser = window.browser || window.chrome;
        """.trimIndent()
    }

    private fun parseManifest(
        id: String,
        deckId: DeckId,
        installDir: File,
        manifest: JSONObject,
        sizeBytes: Long
    ): InstalledExtension {
        val name = resolveLocalizedName(manifest.optString("name", "Unnamed Extension"), installDir)
        val version = manifest.optString("version", "1.0")
        val mv = manifest.optInt("manifest_version", 3)
        val desc = resolveLocalizedName(manifest.optString("description", ""), installDir)

        val permissions = manifest.optJSONArray("permissions").toStringList()
        val hostPermissions = manifest.optJSONArray("host_permissions").toStringList()

        val contentScripts = mutableListOf<ContentScriptSpec>()
        val csArray = manifest.optJSONArray("content_scripts")
        if (csArray != null) {
            for (i in 0 until csArray.length()) {
                val obj = csArray.optJSONObject(i) ?: continue
                contentScripts.add(
                    ContentScriptSpec(
                        matches = obj.optJSONArray("matches").toStringList(),
                        excludeMatches = obj.optJSONArray("exclude_matches").toStringList(),
                        jsFiles = obj.optJSONArray("js").toStringList(),
                        cssFiles = obj.optJSONArray("css").toStringList(),
                        runAt = obj.optString("run_at", "document_idle"),
                        allFrames = obj.optBoolean("all_frames", false)
                    )
                )
            }
        }

        val actionObj = manifest.optJSONObject("action") ?: manifest.optJSONObject("browser_action")
        val popupPath = actionObj?.optString("default_popup", "")?.takeIf { it.isNotBlank() }

        val iconPath = pickBestIconPath(manifest.optJSONObject("icons"))
            ?: actionObj?.optJSONObject("default_icon")?.let { pickBestIconPath(it) }
            ?: actionObj?.optString("default_icon", "")?.takeIf { it.isNotBlank() }

        val bgObj = manifest.optJSONObject("background")
        val bgScript = bgObj?.optString("service_worker", "")?.takeIf { it.isNotBlank() }
            ?: bgObj?.optJSONArray("scripts")?.optString(0)?.takeIf { it.isNotBlank() }

        val compat = when {
            popupPath != null -> ExtensionCompatLevel.POPUP_READY
            bgScript != null && contentScripts.isEmpty() -> ExtensionCompatLevel.LIMITED_BG
            bgScript != null -> ExtensionCompatLevel.LIMITED_BG
            else -> ExtensionCompatLevel.FULL_SCRIPT
        }

        return InstalledExtension(
            id = id,
            deckId = deckId,
            name = name,
            version = version,
            manifestVersion = mv,
            description = desc,
            enabled = true,
            installDirPath = installDir.absolutePath,
            iconRelativePath = iconPath,
            popupRelativePath = popupPath,
            backgroundScript = bgScript,
            permissions = permissions,
            hostPermissions = hostPermissions,
            contentScripts = contentScripts,
            compatLevel = compat,
            installedAtMs = System.currentTimeMillis(),
            sizeBytes = sizeBytes
        )
    }

    private fun resolveLocalizedName(raw: String, installDir: File): String {
        if (!raw.startsWith("__MSG_") || !raw.endsWith("__")) return raw
        val key = raw.removePrefix("__MSG_").removeSuffix("__")
        val localeFile = File(installDir, "_locales/en/messages.json")
            .takeIf { it.exists() }
            ?: File(installDir, "_locales/en_US/messages.json").takeIf { it.exists() }
            ?: return raw
        return try {
            val json = JSONObject(localeFile.readText(Charsets.UTF_8))
            json.optJSONObject(key)?.optString("message", raw) ?: raw
        } catch (_: Exception) {
            raw
        }
    }

    private fun pickBestIconPath(icons: JSONObject?): String? {
        if (icons == null) return null
        val preferred = listOf("128", "96", "64", "48", "32", "16")
        for (size in preferred) {
            val path = icons.optString(size, "")
            if (path.isNotBlank()) return path
        }
        val keys = icons.keys()
        return if (keys.hasNext()) icons.optString(keys.next()).takeIf { it.isNotBlank() } else null
    }

    private fun findManifestFile(dir: File): File? {
        val direct = File(dir, "manifest.json")
        if (direct.exists() && direct.isFile) return direct
        val children = dir.listFiles()?.filter { it.isDirectory } ?: return null
        if (children.size == 1) {
            val nested = File(children.first(), "manifest.json")
            if (nested.exists() && nested.isFile) return nested
        }
        return children.firstNotNullOfOrNull { child ->
            File(child, "manifest.json").takeIf { it.exists() && it.isFile }
        }
    }

    private fun matchesRunAt(specRunAt: String, currentPhase: String): Boolean {
        return when (currentPhase) {
            "document_start" -> specRunAt == "document_start"
            else -> specRunAt != "document_start"
        }
    }

    private fun safeResolve(baseDir: File, relative: String): File? {
        val clean = relative.replace('\\', '/').removePrefix("/")
        val file = File(baseDir, clean)
        val baseCanonical = baseDir.canonicalPath + File.separator
        return if (file.canonicalPath.startsWith(baseCanonical)) file else null
    }

    private fun escapeJs(s: String): String =
        s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "")

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "html", "htm" -> "text/html"
            "js", "mjs" -> "application/javascript"
            "css" -> "text/css"
            "json" -> "application/json"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "svg" -> "image/svg+xml"
            "webp" -> "image/webp"
            "woff2" -> "font/woff2"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    private fun emitRegistry(deckId: DeckId, list: List<InstalledExtension>) {
        when (deckId) {
            DeckId.A -> _extensionsA.value = list
            DeckId.B -> _extensionsB.value = list
        }
    }

    private fun registryFile(deckId: DeckId): File {
        return File(rootDir, "registry_${deckId.storageKey}.json")
    }

    private fun saveRegistry(deckId: DeckId, list: List<InstalledExtension>) {
        val arr = JSONArray()
        list.forEach { ext ->
            val obj = JSONObject().apply {
                put("id", ext.id)
                put("name", ext.name)
                put("version", ext.version)
                put("manifestVersion", ext.manifestVersion)
                put("description", ext.description)
                put("enabled", ext.enabled)
                put("installDirPath", ext.installDirPath)
                put("iconRelativePath", ext.iconRelativePath ?: "")
                put("popupRelativePath", ext.popupRelativePath ?: "")
                put("backgroundScript", ext.backgroundScript ?: "")
                put("permissions", JSONArray(ext.permissions))
                put("hostPermissions", JSONArray(ext.hostPermissions))
                put("compatLevel", ext.compatLevel.name)
                put("installedAtMs", ext.installedAtMs)
                put("sizeBytes", ext.sizeBytes)
                put("contentScripts", JSONArray().apply {
                    ext.contentScripts.forEach { cs ->
                        put(JSONObject().apply {
                            put("matches", JSONArray(cs.matches))
                            put("excludeMatches", JSONArray(cs.excludeMatches))
                            put("js", JSONArray(cs.jsFiles))
                            put("css", JSONArray(cs.cssFiles))
                            put("runAt", cs.runAt)
                            put("allFrames", cs.allFrames)
                        })
                    }
                })
            }
            arr.put(obj)
        }
        registryFile(deckId).writeText(arr.toString(), Charsets.UTF_8)
    }

    private fun loadRegistry(deckId: DeckId): List<InstalledExtension> {
        val file = registryFile(deckId)
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val dirPath = obj.optString("installDirPath")
                    if (!File(dirPath).exists()) continue
                    val csArr = obj.optJSONArray("contentScripts")
                    val specs = mutableListOf<ContentScriptSpec>()
                    if (csArr != null) {
                        for (j in 0 until csArr.length()) {
                            val c = csArr.optJSONObject(j) ?: continue
                            specs.add(
                                ContentScriptSpec(
                                    matches = c.optJSONArray("matches").toStringList(),
                                    excludeMatches = c.optJSONArray("excludeMatches").toStringList(),
                                    jsFiles = c.optJSONArray("js").toStringList(),
                                    cssFiles = c.optJSONArray("css").toStringList(),
                                    runAt = c.optString("runAt", "document_idle"),
                                    allFrames = c.optBoolean("allFrames", false)
                                )
                            )
                        }
                    }
                    add(
                        InstalledExtension(
                            id = obj.optString("id"),
                            deckId = deckId,
                            name = obj.optString("name"),
                            version = obj.optString("version"),
                            manifestVersion = obj.optInt("manifestVersion", 3),
                            description = obj.optString("description"),
                            enabled = obj.optBoolean("enabled", true),
                            installDirPath = dirPath,
                            iconRelativePath = obj.optString("iconRelativePath").takeIf { it.isNotBlank() },
                            popupRelativePath = obj.optString("popupRelativePath").takeIf { it.isNotBlank() },
                            backgroundScript = obj.optString("backgroundScript").takeIf { it.isNotBlank() },
                            permissions = obj.optJSONArray("permissions").toStringList(),
                            hostPermissions = obj.optJSONArray("hostPermissions").toStringList(),
                            contentScripts = specs,
                            compatLevel = runCatching {
                                ExtensionCompatLevel.valueOf(obj.optString("compatLevel"))
                            }.getOrDefault(ExtensionCompatLevel.FULL_SCRIPT),
                            installedAtMs = obj.optLong("installedAtMs", 0L),
                            sizeBytes = obj.optLong("sizeBytes", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val item = optString(i)
                if (item.isNotBlank()) add(item)
            }
        }
    }

    companion object {
        private val patternRegexCache = ConcurrentHashMap<String, Regex>()

        // Matches Chrome extension match patterns including all_urls, scheme wildcards, and subdomain globs.
        fun matchesChromePattern(pattern: String, url: String): Boolean {
            val trimmed = pattern.trim()
            if (trimmed == "<all_urls>") {
                return url.startsWith("http://") || url.startsWith("https://")
            }
            val regex = patternRegexCache.getOrPut(trimmed) {
                val regexStr = buildString {
                    append("^")
                    var i = 0
                    while (i < trimmed.length) {
                        when (val ch = trimmed[i]) {
                            '*' -> {
                                if (i + 1 < trimmed.length && trimmed[i + 1] == '.') {
                                    append("(?:[^/]+\\.)?")
                                    i++
                                } else {
                                    append(".*")
                                }
                            }
                            '.', '?', '+', '^', '$', '(', ')', '[', ']', '{', '}', '|', '\\' -> {
                                append('\\').append(ch)
                            }
                            else -> append(ch)
                        }
                        i++
                    }
                    append("$")
                }
                Regex(regexStr, RegexOption.IGNORE_CASE)
            }
            return runCatching { regex.matches(url) }.getOrDefault(false)
        }
    }
}
