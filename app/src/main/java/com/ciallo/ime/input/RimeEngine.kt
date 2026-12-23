package com.ciallo.ime.input

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal object RimeEngine {
    data class Profile(val fuzzy: Set<Int>, val completion: Boolean, val learning: Boolean, val reset: Int)
    data class Candidate(val text: String, val remaining: String)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val available = try {
        System.loadLibrary("ciallo_rime")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }
    private var opened: Profile? = null
    private var failed: Profile? = null
    private var lastReset = 0

    suspend fun warm(context: Context, profile: Profile) = withContext(worker) {
        open(context, profile)
    }

    suspend fun candidates(context: Context, profile: Profile, code: String): List<Candidate> = withContext(worker) {
        if (!open(context, profile)) return@withContext emptyList()
        nativeCandidates(code)?.toString(Charsets.UTF_8).orEmpty().lineSequence().mapNotNull {
            val fields = it.split('\t', limit = 2)
            if (fields.size == 2 && fields[0].isNotEmpty() && '\uFFFD' !in fields[0] &&
                fields[1].all { char -> char in 'a'..'z' }
            ) Candidate(fields[0], fields[1]) else null
        }.toList()
    }

    suspend fun learn(profile: Profile, code: String, word: String) = withContext(worker) {
        if (profile.learning && opened == profile && code.isNotEmpty()) {
            nativeLearn(code, word.toByteArray(Charsets.UTF_8))
        }
    }

    suspend fun close() = withContext(worker) {
        if (opened != null) nativeClose()
        opened = null
        failed = null
    }

    private fun open(context: Context, profile: Profile): Boolean {
        if (!available || profile.reset < lastReset || profile == failed) return false
        if (profile == opened) return true
        if (opened != null) nativeClose()
        opened = null
        return try {
            val shared = File(context.filesDir, "rime-shared-1.1.0")
            val ready = File(shared, ".copied")
            if (!ready.exists()) {
                shared.deleteRecursively()
                copyAssets(context, "rime", shared)
                ready.createNewFile()
            }
            val user = resetUserDirectory(context, profile.reset)
            val patch = File(user, "luna_pinyin_simp.custom.yaml")
            val content = schemaPatch(profile)
            if (!patch.exists() || patch.readText(Charsets.UTF_8) != content) {
                patch.writeText(content, Charsets.UTF_8)
                val compiled = File(user, "build/luna_pinyin_simp.schema.yaml")
                if (compiled.exists() && !compiled.delete()) throw IOException("Cannot refresh Rime schema")
            }
            if (!nativeOpen(shared.absolutePath, user.absolutePath)) {
                failed = profile
                false
            } else {
                opened = profile
                failed = null
                true
            }
        } catch (_: IOException) {
            failed = profile
            false
        }
    }

    suspend fun clearLearning(context: Context, reset: Int) = withContext(worker) {
        if (reset < lastReset) return@withContext
        if (opened?.reset != reset) {
            if (opened != null) nativeClose()
            opened = null
            failed = null
        }
        resetUserDirectory(context, reset)
    }

    private fun resetUserDirectory(context: Context, reset: Int): File {
        lastReset = reset
        val parent = File(context.filesDir, "rime-users")
        val directory = File(parent, reset.toString())
        parent.listFiles()?.filter { it != directory }?.forEach { old ->
            if (!old.deleteRecursively()) throw IOException("Cannot remove obsolete Rime profile")
        }
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create Rime profile")
        return directory
    }

    private fun copyAssets(context: Context, path: String, target: File) {
        val children = context.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            context.assets.open(path).use { input -> target.outputStream().use { input.copyTo(it) } }
            return
        }
        if (!target.isDirectory && !target.mkdirs()) throw IOException("Cannot extract Rime assets")
        children.filterNot { path == "rime" && it == "licenses" }.forEach {
            copyAssets(context, "$path/$it", File(target, it))
        }
    }

    internal fun schemaPatch(profile: Profile) = buildString {
        appendLine("patch:")
        appendLine("  schema/dependencies: []")
        appendLine("  engine/translators: [script_translator]")
        appendLine("  engine/filters: [simplifier@zh_hans, uniquifier]")
        appendLine("  translator/enable_user_dict: ${profile.learning}")
        appendLine("  translator/enable_completion: ${profile.completion}")
        appendLine("  translator/enable_word_completion: ${profile.completion}")
        appendLine("  speller/algebra:")
        appendLine("    __patch:")
        appendLine("      - pinyin:/abbreviation")
        appendLine("      - pinyin:/spelling_correction")
        for ((index, pair) in PinyinEngine.fuzzyPairs.withIndex()) {
            if (index !in profile.fuzzy) continue
            val (short, long) = pair
            for ((from, to) in listOf(short to long, long to short)) {
                val rule = when {
                    index < 3 && from == short -> "^$from(?!h)/$to"
                    index < 3 -> "^$from/$to"
                    else -> "$from$/$to"
                }
                appendLine("      - __append: ['derive/$rule/']")
            }
        }
        appendLine("      - pinyin:/key_correction")
    }

    private external fun nativeOpen(shared: String, user: String): Boolean
    private external fun nativeCandidates(code: String): ByteArray?
    private external fun nativeLearn(code: String, word: ByteArray)
    private external fun nativeClose()
}
