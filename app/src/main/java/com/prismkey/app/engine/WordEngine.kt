package com.prismkey.app.engine

import android.content.Context
import com.prismkey.app.data.SnippetItem
import kotlin.math.abs

/** One chip in the suggestion bar. [replaceLen] characters before the cursor are replaced by [text]. */
data class Suggestion(val text: String, val replaceLen: Int, val appendSpace: Boolean = true)

/**
 * Word prediction, auto-correct and next-word learning.
 *  - English: frequency ordered dictionary (assets/words_en.txt) + words the user types
 *  - Myanmar: common words / phrases (assets/words_my.txt), matched against the end of what was typed
 *  - Snippets: "/trigger" shows the snippet text as a chip
 */
class WordEngine(context: Context) {

    private val sp = context.getSharedPreferences("prismkey_words", Context.MODE_PRIVATE)

    private val en: List<String> = readAsset(context, "words_en.txt")
    private val my: List<String> = readAsset(context, "words_my.txt")
    private val enSet: HashSet<String> = HashSet(en)
    private val enAlpha: List<String> = en.filter { w -> w.all { it in 'a'..'z' } }

    private val userWords = HashMap<String, Int>()
    private val bigrams = HashMap<String, Int>() // "prev\tnext" -> count
    private var dirty = 0

    init {
        loadUser()
    }

    private fun readAsset(context: Context, name: String): List<String> = try {
        context.assets.open(name).bufferedReader(Charsets.UTF_8).useLines { seq ->
            seq.map { it.trim() }.filter { it.isNotEmpty() }.toList()
        }
    } catch (e: Exception) {
        emptyList()
    }

    // ------------------------------------------------------------------ learning

    private fun loadUser() {
        try {
            sp.getString("words", "")?.lineSequence()?.forEach { line ->
                val p = line.split('\t')
                if (p.size == 2) p[1].toIntOrNull()?.let { userWords[p[0]] = it }
            }
            sp.getString("bigrams", "")?.lineSequence()?.forEach { line ->
                val p = line.split('\t')
                if (p.size == 3) p[2].toIntOrNull()?.let { bigrams[p[0] + "\t" + p[1]] = it }
            }
        } catch (e: Exception) {
            // corrupted store: start fresh
            userWords.clear()
            bigrams.clear()
        }
    }

    fun flush() {
        if (dirty == 0) return
        dirty = 0
        if (userWords.size > 3000) {
            val keep = userWords.entries.sortedByDescending { it.value }.take(2000)
            userWords.clear()
            keep.forEach { userWords[it.key] = it.value }
        }
        if (bigrams.size > 3000) {
            val keep = bigrams.entries.sortedByDescending { it.value }.take(2000)
            bigrams.clear()
            keep.forEach { bigrams[it.key] = it.value }
        }
        val w = StringBuilder()
        userWords.forEach { (k, v) -> w.append(k).append('\t').append(v).append('\n') }
        val b = StringBuilder()
        bigrams.forEach { (k, v) -> b.append(k).append('\t').append(v).append('\n') }
        sp.edit().putString("words", w.toString()).putString("bigrams", b.toString()).apply()
    }

    private fun isLatinWord(w: String) =
        w.length in 2..24 && w.all { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' }

    /** A Myanmar word / phrase the user typed (letters + vowel signs only, no digits or punctuation). */
    private fun isMyWord(w: String) =
        w.length in 2..30 && w.all { it in '\u1000'..'\u103F' || it in '\u1050'..'\u109F' && it != '\u104A' && it != '\u104B' } &&
            w.any { it in '\u1000'..'\u1021' }

    /** The Myanmar words the user chose or typed most often (shown in Settings / for debugging). */
    fun learnedMyanmarCount(): Int = userWords.keys.count { isMyWord(it) }

    /** Call when a Myanmar phrase was finished (space, ။, Enter, or a suggestion chosen). */
    fun learnMy(prev: String?, run: String) {
        if (!isMyWord(run)) return
        userWords[run] = (userWords[run] ?: 0) + 1
        if (prev != null && isMyWord(prev)) {
            val key = prev + "\t" + run
            bigrams[key] = (bigrams[key] ?: 0) + 1
        }
        dirty++
        if (dirty >= 8) flush()
    }

    /** Call when a word was finished (space typed or suggestion chosen). */
    fun learn(prev: String?, word: String) {
        if (isMyWord(word)) { learnMy(prev, word); return }
        val lw = word.lowercase()
        if (!isLatinWord(lw)) return
        userWords[lw] = (userWords[lw] ?: 0) + 1
        val lp = prev?.lowercase()
        if (lp != null && isLatinWord(lp)) {
            val key = lp + "\t" + lw
            bigrams[key] = (bigrams[key] ?: 0) + 1
        }
        dirty++
        if (dirty >= 12) flush()
    }

    /** The user undid an auto-correction: this word is intentional, never "fix" it again. */
    fun keepAsIs(word: String) {
        val lw = word.lowercase()
        if (!isLatinWord(lw)) return
        userWords[lw] = (userWords[lw] ?: 0).coerceAtLeast(3)
        dirty++
        flush()
    }

    // ------------------------------------------------------------------ auto-correct

    /** Returns the corrected word, or null when the word should be left alone. */
    fun correct(raw: String): String? {
        if (raw.length < 3 || raw.length > 20) return null
        if (!raw.all { it in 'a'..'z' || it in 'A'..'Z' }) return null
        if (raw[0].isUpperCase()) return null // names / sentence starts: never touch
        val lw = raw.lowercase()
        if (enSet.contains(lw) || (userWords[lw] ?: 0) >= 2) return null
        for (w in enAlpha) {
            val dl = w.length - lw.length
            if (dl < -1 || dl > 1) continue
            if (dl != 0 && lw.length < 5) continue // short words: only same-length fixes (teh -> the)
            if (within1(lw, w)) return w
        }
        return null
    }

    /** true when a and b differ by one substitution / insertion / deletion / adjacent swap. */
    private fun within1(a: String, b: String): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (abs(la - lb) > 1) return false
        if (la == lb) {
            var i = 0
            while (i < la && a[i] == b[i]) i++
            if (i == la) return true
            if (a.substring(i + 1) == b.substring(i + 1)) return true
            if (i + 1 < la && a[i] == b[i + 1] && a[i + 1] == b[i] &&
                a.substring(i + 2) == b.substring(i + 2)
            ) return true
            return false
        }
        val s = if (la < lb) a else b
        val l = if (la < lb) b else a
        var i = 0
        while (i < s.length && s[i] == l[i]) i++
        return s.substring(i) == l.substring(i + 1)
    }

    // ------------------------------------------------------------------ suggestions

    private fun applyCase(typed: String, w: String): String = when {
        typed.length > 1 && typed.all { it.isUpperCase() } -> w.uppercase()
        typed.isNotEmpty() && typed[0].isUpperCase() -> w.replaceFirstChar { it.uppercase() }
        else -> w
    }

    private fun suggestEnglish(typed: String, max: Int): List<String> {
        val lp = typed.lowercase()
        val scored = ArrayList<Pair<String, Int>>()
        for (i in en.indices) {
            val w = en[i]
            if (w.length > lp.length && w.startsWith(lp)) {
                scored.add(w to (100000 - i + (userWords[w] ?: 0) * 2000))
            }
        }
        for ((w, c) in userWords) {
            if (!enSet.contains(w) && w.length > lp.length && w.startsWith(lp)) {
                scored.add(w to (50000 + c * 2000))
            }
        }
        val out = ArrayList<String>()
        scored.sortedByDescending { it.second }.take(max).forEach { out.add(it.first) }
        if (out.size < max && lp.length >= 3) {
            for (w in enAlpha) {
                if (out.size >= max) break
                if (w == lp || out.contains(w)) continue
                val dl = w.length - lp.length
                if (dl < -1 || dl > 1) continue
                if (within1(lp, w)) out.add(w)
            }
        }
        return out.map { applyCase(typed, it) }
    }

    private fun isMyLetter(c: Char) = c in '\u1000'..'\u1021' || c == '\u1025' || c == '\u1027' || c == '\u103F'

    private fun suggestMyanmar(token: String, max: Int): List<Suggestion> {
        val start = (token.length - 16).coerceAtLeast(0)
        for (i in start until token.length) {
            if (!isMyLetter(token[i])) continue
            val suffix = token.substring(i)
            if (i > 0 && suffix.length < 2) continue
            // 1) words / phrases the user types often (a letter or two is enough)
            val mine = userWords.entries
                .filter { it.key.length > suffix.length && it.key.startsWith(suffix) && isMyWord(it.key) }
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.length })
                .map { it.key }
            // 2) built-in common words, the ones the user picked before first
            val common = my.filter { it.length > suffix.length && it.startsWith(suffix) && it !in mine }
                .sortedByDescending { userWords[it] ?: 0 }
            val hits = (mine.take(2) + common + mine.drop(2)).distinct().take(max)
            if (hits.isNotEmpty()) return hits.map { Suggestion(it, suffix.length, appendSpace = false) }
        }
        return emptyList()
    }

    fun nextWords(prev: String?, max: Int): List<String> {
        val lp = prev?.lowercase() ?: return emptyList()
        if (lp.isEmpty()) return emptyList()
        val prefix = lp + "\t"
        return bigrams.entries
            .filter { it.key.startsWith(prefix) }
            .sortedByDescending { it.value }
            .take(max)
            .map { it.key.substring(prefix.length) }
    }

    /**
     * @param token  the text since the last space, before the cursor
     * @param prev   the previous finished word (may be null)
     */
    fun suggest(token: String, prev: String?, snippets: List<SnippetItem>): List<Suggestion> {
        val out = ArrayList<Suggestion>()

        // 1) snippets
        if (token.isNotEmpty()) {
            for (sn in snippets) {
                val t = sn.trigger.trim()
                if (t.isEmpty()) continue
                val hit = if (t.startsWith("/")) t.startsWith(token, ignoreCase = true)
                else token.length >= 2 && t.equals(token, ignoreCase = true)
                if (hit && sn.content.isNotBlank()) out.add(Suggestion(sn.content.trim(), token.length))
                if (out.size >= 2) break
            }
        }

        // 2) nothing typed yet: predict the next word
        if (token.isEmpty()) {
            nextWords(prev, 3).forEach { out.add(Suggestion(it, 0)) }
            return out.take(3)
        }

        // 3) Myanmar text being typed
        val myRun = token.takeLastWhile { it in '\u1000'..'\u109F' }
        if (myRun.isNotEmpty()) {
            out.addAll(suggestMyanmar(myRun, 3))
            return out.distinctBy { it.text }.take(3)
        }

        // 4) Latin word being typed
        val latin = token.takeLastWhile { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' }
        if (latin.isNotEmpty() && !token.startsWith("/")) {
            val eng = suggestEnglish(latin, 3)
            val burg = KeyboardFeatures.getBurglishSuggestions(latin).firstOrNull()
            val room = 3 - out.size
            val words = if (burg != null && room > 0) eng.take((room - 1).coerceAtLeast(0)) else eng.take(room)
            words.forEach { out.add(Suggestion(it, latin.length)) }
            if (burg != null && out.size < 3) out.add(Suggestion(burg, latin.length))
        }
        return out.distinctBy { it.text }.take(3)
    }
}
