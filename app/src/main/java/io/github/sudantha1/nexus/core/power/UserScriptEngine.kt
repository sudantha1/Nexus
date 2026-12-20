package io.github.sudantha1.nexus.core.power

import io.github.sudantha1.nexus.core.model.ScriptRunAt
import io.github.sudantha1.nexus.core.model.UserScript
import java.util.Locale
import java.util.UUID

/**
 * Sandboxed UserScripts (Tampermonkey-lite) metadata parser, URL pattern matcher,
 * and isolated strict-mode IIFE wrapper.
 */
object UserScriptEngine {

    fun parseFromSource(sourceCode: String, existingId: String? = null): UserScript {
        var name = "Untitled UserScript"
        val matches = mutableListOf<String>()
        val excludes = mutableListOf<String>()
        var runAt = ScriptRunAt.DOCUMENT_END

        var inHeader = false
        for (rawLine in sourceCode.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("// ==UserScript==")) {
                inHeader = true
                continue
            }
            if (line.startsWith("// ==/UserScript==")) {
                break
            }
            if (!inHeader || !line.startsWith("//")) continue

            val directive = line.removePrefix("//").trim()
            if (!directive.startsWith("@")) continue
            val key = directive.substringBefore(' ').substringBefore('\t').lowercase(Locale.ROOT)
            val value = directive.removePrefix(key).trim()
            if (value.isEmpty()) continue

            when (key) {
                "@name" -> name = value
                "@match", "@include" -> matches.add(value)
                "@exclude" -> excludes.add(value)
                "@run-at" -> {
                    runAt = when (value.lowercase(Locale.ROOT)) {
                        "document-start" -> ScriptRunAt.DOCUMENT_START
                        "document-idle" -> ScriptRunAt.DOCUMENT_IDLE
                        else -> ScriptRunAt.DOCUMENT_END
                    }
                }
            }
        }

        if (matches.isEmpty()) {
            matches.add("*://*/*")
        }

        return UserScript(
            id = existingId ?: UUID.randomUUID().toString(),
            name = name,
            matchPatterns = matches,
            excludePatterns = excludes,
            runAt = runAt,
            enabled = true,
            sourceCode = sourceCode,
        )
    }

    fun matchingScriptsForUrl(
        scripts: List<UserScript>,
        url: String,
        stage: ScriptRunAt,
    ): List<UserScript> {
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return emptyList()
        }
        return scripts.filter { script ->
            script.enabled &&
                script.runAt == stage &&
                script.matchPatterns.any { patternMatches(it, url) } &&
                script.excludePatterns.none { patternMatches(it, url) }
        }
    }

    /**
     * Wraps user script code in an isolated strict-mode IIFE that shadows internal Nexus bridges
     * so third-party userscripts cannot call privileged native JavascriptInterfaces.
     */
    fun wrapInSandbox(script: UserScript): String = """
        (function() {
            'use strict';
            const NexusMedia = undefined;
            const NexusReader = undefined;
            const __nexusMediaControl = undefined;
            try {
                ${script.sourceCode}
            } catch (err) {
                console.warn('[Nexus UserScript: ${script.name.replace("'", "")}]', err);
            }
        })();
    """.trimIndent()

    fun patternMatches(pattern: String, url: String): Boolean {
        val p = pattern.trim()
        if (p == "*" || p == "*://*/*" || p == "<all_urls>") return true
        val regexString = buildString {
            append("^")
            for (ch in p) {
                when (ch) {
                    '*' -> append(".*")
                    '?' -> append("\\?")
                    '.', '+', '^', '$', '(', ')', '[', ']', '{', '}', '|', '\\' -> {
                        append('\\')
                        append(ch)
                    }
                    else -> append(ch)
                }
            }
            append("$")
        }
        return runCatching {
            Regex(regexString, RegexOption.IGNORE_CASE).matches(url)
        }.getOrDefault(false)
    }
}
