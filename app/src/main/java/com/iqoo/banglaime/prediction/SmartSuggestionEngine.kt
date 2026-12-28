package com.iqoo.banglaime.prediction

import android.content.Context
import android.content.SharedPreferences
import com.iqoo.banglaime.phonetic.AvroSmartDictionary
import com.iqoo.banglaime.phonetic.BanglaPhoneticEngine
import com.iqoo.banglaime.prefs.KeyboardPreferences
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

data class SuggestionTriplet(
    val left: String = "",
    val center: String = "",
    val right: String = "",
    val isWordCompletion: Boolean = false,
) {
    fun orderedList(): List<String> = listOf(left, center, right).filter { it.isNotBlank() }
    fun isEmpty(): Boolean = left.isBlank() && center.isBlank() && right.isBlank()
}

/**
 * Fast (<3ms) tri-mode word prediction, prefix autocomplete, spell-correction,
 * and contextual next-word engine for Avro (অভ্র), Direct Bangla (বাংলা), and English.
 */
class SmartSuggestionEngine(context: Context? = null) {

    private val userPrefs: SharedPreferences? =
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Pre-indexed frequency ranks & fast lookup buckets (built lazily once)
    private val banglaRank: Map<String, Int> by lazy {
        val map = HashMap<String, Int>(SuggestionLexicon.BANGLA_WORDS.size * 2)
        SuggestionLexicon.BANGLA_WORDS.forEachIndexed { idx, word -> map[word] = idx }
        map
    }

    private val englishRank: Map<String, Int> by lazy {
        val map = HashMap<String, Int>(SuggestionLexicon.ENGLISH_WORDS.size * 2)
        SuggestionLexicon.ENGLISH_WORDS.forEachIndexed { idx, word -> map[word] = idx }
        map
    }

    private val banglaByFirstChar: Map<Char, List<String>> by lazy {
        SuggestionLexicon.BANGLA_WORDS.groupBy { it.first() }
    }

    private val banglaBySkeleton: Map<String, List<String>> by lazy {
        SuggestionLexicon.BANGLA_WORDS.groupBy { SuggestionLexicon.banglaPhoneticSkeleton(it) }
    }

    private val banglaBySkelHead: Map<Char, List<Pair<String, String>>> by lazy {
        SuggestionLexicon.BANGLA_WORDS
            .map { it to SuggestionLexicon.banglaPhoneticSkeleton(it) }
            .filter { it.second.isNotEmpty() }
            .groupBy { it.second.first() }
    }

    private val banglishEntries: List<Pair<String, String>> by lazy {
        AvroSmartDictionary.allEntries()
            .entries
            .map { it.key.lowercase(Locale.ROOT) to it.value }
            .sortedBy { it.first.length }
    }

    private val englishByFirstChar: Map<Char, List<String>> by lazy {
        SuggestionLexicon.ENGLISH_WORDS.groupBy { it.first() }
    }

    // Lightweight in-memory user learning (persisted when Context is provided)
    private val learnedWordFreq = HashMap<String, Int>()
    private val learnedBigrams = HashMap<String, HashMap<String, Int>>()

    init {
        loadUserLearning()
    }

    /**
     * Avro (`অভ্র`) mode:
     * - Center slot = best smart dictionary / suffix-stemmed Bangla match
     * - Left & Right slots = top prefix-completed & fuzzy Banglish-to-Bangla candidates
     */
    fun suggestAvro(composingRaw: String): List<String> {
        val clean = composingRaw.trim()
        if (clean.isEmpty()) return emptyList()
        val lower = clean.lowercase(Locale.ROOT)

        val candidates = LinkedHashSet<String>(12)

        // 1. Primary live transliteration (smart dictionary + verb/noun stemmer + phonetic rule engine)
        val primary = BanglaPhoneticEngine.transliterate(clean)
        if (primary.isNotBlank()) {
            candidates.add(primary)
        }

        // 2. High-priority Banglish prefix overrides (e.g., guru -> গুরুত্বপূর্ণ, proyo -> প্রয়োজন / প্রয়োজনীয়)
        for ((prefix, words) in SuggestionLexicon.BANGLISH_PRIORITY_PREFIX) {
            if (lower.startsWith(prefix) || prefix.startsWith(lower) && lower.length >= 3) {
                words.forEach { candidates.add(it) }
            }
        }

        // 3. Prefix completions from AvroSmartDictionary (prefer shortest natural completions first)
        if (lower.length >= 2) {
            var count = 0
            for ((key, value) in banglishEntries) {
                if (key.startsWith(lower)) {
                    candidates.add(value)
                    if (++count >= 8) break
                }
            }
        }

        // 4. Prefix completions in the Bangla lexicon starting from the transliterated primary
        if (primary.length >= 2) {
            val prefixHits = findBanglaPrefixMatches(primary, limit = 6)
            candidates.addAll(prefixHits)

            // 5. Fuzzy skeleton/edit-distance Bangla corrections if few candidates
            if (candidates.size < 4) {
                candidates.addAll(findBanglaCorrections(primary, limit = 4))
            }
        }

        // 6. Fuzzy Banglish match if still sparse (e.g. slight vowel typo like "pryo" -> "প্রয়োজন")
        if (candidates.size < 4 && lower.length >= 3) {
            val fuzzyBanglish = findFuzzyBanglishMatches(lower, limit = 3)
            candidates.addAll(fuzzyBanglish)
        }

        val ordered = candidates.toList()
        // If we have a priority override for this prefix and it differs from rule output, surface it cleanly
        val priorityTop = SuggestionLexicon.BANGLISH_PRIORITY_PREFIX
            .firstOrNull { lower.startsWith(it.first) || (lower.length >= 3 && it.first.startsWith(lower)) }
            ?.second
        if (priorityTop != null && lower.length >= 3) {
            val merged = LinkedHashSet<String>()
            val exactDict = AvroSmartDictionary.allEntries()[lower]
            if (exactDict != null) {
                merged.add(exactDict)
            } else {
                merged.add(priorityTop.first())
            }
            merged.addAll(priorityTop)
            merged.addAll(ordered)
            return merged.take(3)
        }

        return rankWithUserFreq(ordered).take(3)
    }

    /**
     * Direct Bangla (`বাংলা` Probhat) mode:
     * Prefix autocomplete + Bangla phonetic-skeleton & edit-distance spell correction.
     */
    fun suggestBanglaDirect(partialWord: String): List<String> {
        val clean = partialWord.trim()
        if (clean.isEmpty()) return emptyList()

        val candidates = LinkedHashSet<String>(12)

        // 1. Exact typo override (instant <0.01ms hit for common spelling mistakes)
        SuggestionLexicon.BANGLA_TYPO_MAP[clean]?.let { canonical ->
            candidates.add(canonical)
        }

        // 2. Prefix autocomplete on Bangla lexicon (frequency-ordered)
        val prefixHits = findBanglaPrefixMatches(clean, limit = 8)
        candidates.addAll(prefixHits)

        // 3. Phonetic skeleton exact match (শ/ষ/স, ণ/ন, ি/ী, ু/ূ, ড়/ঢ়/র, য/জ/য়)
        val skel = SuggestionLexicon.banglaPhoneticSkeleton(clean)
        if (skel.length >= 2) {
            banglaBySkeleton[skel]
                ?.sortedBy { banglaRank[it] ?: Int.MAX_VALUE }
                ?.take(4)
                ?.let { candidates.addAll(it) }
        }

        // 4. Bounded edit-distance correction over skeleton bucket
        if (clean.length >= 2 && candidates.size < 6) {
            candidates.addAll(findBanglaCorrections(clean, limit = 5))
        }

        // Keep exact typo correction pinned first when present
        val typoFix = SuggestionLexicon.BANGLA_TYPO_MAP[clean]
        if (typoFix != null) {
            val rest = rankWithUserFreq(candidates.filter { it != typoFix })
            return (listOf(typoFix) + rest).take(3)
        }

        // If user word is already valid and exact, still show longer completions beside it
        val ranked = rankWithUserFreq(candidates.toList())
        if (ranked.isEmpty()) return listOf(clean)
        return ranked.take(3)
    }

    /**
     * English (`English`) mode:
     * Prefix autocomplete + Damerau-Levenshtein <=2 typo correction, preserving capitalization.
     */
    fun suggestEnglish(partialWord: String): List<String> {
        val clean = partialWord.trim()
        if (clean.isEmpty()) return emptyList()
        val lower = clean.lowercase(Locale.ROOT)
        if (!lower.all { it in 'a'..'z' || it == '\'' }) return emptyList()

        val candidates = LinkedHashSet<String>(12)

        // 0. High-frequency mobile prefix shortcuts (e.g. "ser" -> "search", "service", "server")
        ENGLISH_SHORTCUTS[lower]?.let { candidates.addAll(it) }

        // 1. User-learned prefix matches
        val learnedHits = learnedWordFreq.entries
            .filter { it.key.startsWith(lower) && it.key.all { ch -> ch in 'a'..'z' || ch == '\'' } }
            .sortedByDescending { it.value }
            .map { it.key }
            .take(3)
        candidates.addAll(learnedHits)

        // 2. Prefix autocomplete in frequency-ordered English lexicon
        val firstChar = lower.first()
        val bucket = englishByFirstChar[firstChar].orEmpty()
        var prefCount = 0
        val exactMatch = englishRank.containsKey(lower)
        if (exactMatch) {
            candidates.add(lower)
            prefCount++
        }
        for (word in bucket) {
            if (word != lower && word.startsWith(lower)) {
                candidates.add(word)
                if (++prefCount >= 8) break
            }
        }

        // 3. Damerau-Levenshtein typo correction (distance <= 2) when word isn't exact or completions sparse
        if ((!exactMatch || candidates.size < 3) && lower.length >= 3) {
            val typos = findEnglishTypoCorrections(lower, limit = 5)
            candidates.addAll(typos)
        }

        // Order: if exact match exists keep it in top 3 alongside best completions; if typo, best correction first
        val ranked = if (!exactMatch && candidates.isNotEmpty()) {
            val typoFirst = candidates.toList()
            typoFirst
        } else {
            candidates.toList()
        }

        return ranked.take(3).map { preserveCase(clean, it) }
    }

    /**
     * Contextual next-word predictions after Space/punctuation:
     * User-learned bigrams first, then curated bigrams, then frequency defaults.
     */
    fun suggestNextWord(mode: String, previousWord: String): List<String> {
        val isEnglish = mode == KeyboardPreferences.MODE_ENGLISH
        val cleanPrev = previousWord.trim()
            .trimEnd('.', '।', ',', '!', '?', ';', ':', '"', '\'', ')', ']')
            .let { if (isEnglish) it.lowercase(Locale.ROOT) else it }

        val out = LinkedHashSet<String>(6)

        if (cleanPrev.isNotEmpty()) {
            // 1. User-learned bigrams take highest priority
            learnedBigrams[cleanPrev]
                ?.entries
                ?.sortedByDescending { it.value }
                ?.map { it.key }
                ?.filter { w ->
                    val wordIsAscii = w.all { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' }
                    if (isEnglish) wordIsAscii else !wordIsAscii
                }
                ?.take(3)
                ?.let { out.addAll(it) }

            // 2. Curated bigram table
            val table = if (isEnglish) SuggestionLexicon.ENGLISH_BIGRAMS else SuggestionLexicon.BANGLA_BIGRAMS
            table[cleanPrev]?.let { out.addAll(it) }
        }

        // 3. Mode-appropriate frequency fallbacks
        val defaults = if (isEnglish) SuggestionLexicon.ENGLISH_DEFAULT_IDLE else SuggestionLexicon.BANGLA_DEFAULT_IDLE
        defaults.forEach { if (out.size < 3) out.add(it) }

        return out.take(3)
    }

    /**
     * Maps up to 3 ordered candidates into [Left | Primary Center | Right] slots
     * matching the ergonomic thumb layout of the single 42dp suggestion strip.
     */
    fun toTriplet(candidates: List<String>, isWordCompletion: Boolean): SuggestionTriplet {
        val clean = candidates.filter { it.isNotBlank() }.distinct().take(3)
        return when (clean.size) {
            0 -> SuggestionTriplet(isWordCompletion = isWordCompletion)
            1 -> SuggestionTriplet(center = clean[0], isWordCompletion = isWordCompletion)
            2 -> SuggestionTriplet(left = clean[1], center = clean[0], isWordCompletion = isWordCompletion)
            else -> SuggestionTriplet(left = clean[1], center = clean[0], right = clean[2], isWordCompletion = isWordCompletion)
        }
    }

    fun learnWord(mode: String, prevWord: String?, word: String) {
        val isEnglish = mode == KeyboardPreferences.MODE_ENGLISH
        val cleanWord = word.trim()
            .trimEnd('.', '।', ',', '!', '?', ';', ':', '"', '\'')
            .let { if (isEnglish) it.lowercase(Locale.ROOT) else it }
        if (cleanWord.length < 2 || cleanWord.length > 32) return

        // Avoid storing numeric tokens or punctuation noise
        if (cleanWord.any { it.isDigit() }) return

        learnedWordFreq[cleanWord] = (learnedWordFreq[cleanWord] ?: 0) + 1
        if (learnedWordFreq.size > MAX_LEARNED_WORDS) {
            val weakest = learnedWordFreq.minByOrNull { it.value }?.key
            if (weakest != null) learnedWordFreq.remove(weakest)
        }

        val cleanPrev = prevWord?.trim()
            ?.trimEnd('.', '।', ',', '!', '?', ';', ':', '"', '\'')
            ?.let { if (isEnglish) it.lowercase(Locale.ROOT) else it }
        if (!cleanPrev.isNullOrEmpty() && cleanPrev.length in 1..32 && cleanPrev != cleanWord) {
            val nextMap = learnedBigrams.getOrPut(cleanPrev) { HashMap() }
            nextMap[cleanWord] = (nextMap[cleanWord] ?: 0) + 1
            if (nextMap.size > MAX_BIGRAMS_PER_KEY) {
                val weakest = nextMap.minByOrNull { it.value }?.key
                if (weakest != null) nextMap.remove(weakest)
            }
            if (learnedBigrams.size > MAX_BIGRAM_KEYS) {
                val firstKey = learnedBigrams.keys.firstOrNull()
                if (firstKey != null) learnedBigrams.remove(firstKey)
            }
        }

        persistUserLearning()
    }

    private fun findBanglaPrefixMatches(prefix: String, limit: Int): List<String> {
        val firstChar = prefix.firstOrNull() ?: return emptyList()
        val bucket = banglaByFirstChar[firstChar].orEmpty()
        val exact = mutableListOf<String>()
        val longer = mutableListOf<String>()
        for (word in bucket) {
            if (word == prefix) {
                exact.add(word)
            } else if (word.startsWith(prefix)) {
                longer.add(word)
                if (longer.size >= limit + 6) break
            }
        }
        val sortedLonger = longer.sortedWith(
            compareBy<String> { banglaRank[it] ?: Int.MAX_VALUE }.thenBy { it.length },
        )
        return (exact + sortedLonger).take(limit)
    }

    private fun findBanglaCorrections(word: String, limit: Int): List<String> {
        val skel = SuggestionLexicon.banglaPhoneticSkeleton(word)
        if (skel.length < 2) return emptyList()
        val maxDist = if (skel.length <= 4) 1 else 2

        val scored = mutableListOf<Triple<Int, Int, String>>() // (distance, freqRank, word)
        // Search primary skeleton head + any alternate head char for common Bangla swaps
        val heads = buildList {
            add(skel.first())
            if (skel.length >= 2 && word.first() in "বপতদকগ") add(skel[1])
        }
        val checked = HashSet<String>(128)
        for (h in heads) {
            val bucket = banglaBySkelHead[h].orEmpty()
            for ((candidate, candSkel) in bucket) {
                if (!checked.add(candidate)) continue
                if (abs(candSkel.length - skel.length) > maxDist) continue
                val dist = damerauLevenshtein(skel, candSkel, maxDist)
                if (dist in 0..maxDist) {
                    val rank = banglaRank[candidate] ?: 9999
                    scored.add(Triple(dist, rank, candidate))
                }
            }
        }
        return scored
            .sortedWith(compareBy({ it.first }, { it.second }))
            .map { it.third }
            .take(limit)
    }

    private fun findFuzzyBanglishMatches(lower: String, limit: Int): List<String> {
        val maxDist = if (lower.length <= 4) 1 else 2
        val hits = mutableListOf<Pair<Int, String>>()
        for ((key, value) in banglishEntries) {
            if (key.first() != lower.first()) continue
            if (abs(key.length - lower.length) > maxDist) continue
            val dist = damerauLevenshtein(lower, key, maxDist)
            if (dist in 1..maxDist) {
                hits.add(dist to value)
            }
        }
        return hits.sortedBy { it.first }.map { it.second }.distinct().take(limit)
    }

    private fun findEnglishTypoCorrections(lower: String, limit: Int): List<String> {
        val maxDist = if (lower.length <= 4) 1 else 2
        val firstChar = lower.first()
        val scored = mutableListOf<Triple<Int, Int, String>>() // (distance, freqRank, word)

        // Include primary bucket plus adjacent common swap letters (e.g. c/k, i/e, f/p, s/c)
        val bucketsToScan = buildList {
            add(firstChar)
            when (firstChar) {
                'c' -> add('k')
                'k' -> add('c')
                'f' -> add('p')
                'p' -> add('f')
                'e' -> add('i')
                'i' -> add('e')
                's' -> add('c')
            }
        }

        for (ch in bucketsToScan) {
            val bucket = englishByFirstChar[ch].orEmpty()
            for (candidate in bucket) {
                if (abs(candidate.length - lower.length) > maxDist) continue
                val dist = damerauLevenshtein(lower, candidate, maxDist)
                if (dist in 1..maxDist) {
                    val rank = englishRank[candidate] ?: 9999
                    // Slight preference for matching length, first letter, and missing double letters (e.g. acount -> account)
                    val isMissingDouble = candidate.length == lower.length + 1 && isSingleDoubleInsertion(lower, candidate)
                    val penalty = (if (candidate.first() != firstChar) 2 else 0) +
                        if (abs(candidate.length - lower.length) == 0 || isMissingDouble) 0 else 1
                    scored.add(Triple(dist * 10 + penalty, rank, candidate))
                }
            }
        }

        return scored
            .sortedWith(compareBy({ it.first }, { it.second }))
            .map { it.third }
            .distinct()
            .take(limit)
    }

    private fun isSingleDoubleInsertion(shorter: String, longer: String): Boolean {
        if (longer.length != shorter.length + 1) return false
        var i = 0
        var j = 0
        var skipped = false
        while (i < shorter.length && j < longer.length) {
            if (shorter[i] == longer[j]) {
                i++
                j++
            } else if (!skipped && j > 0 && longer[j] == longer[j - 1]) {
                skipped = true
                j++
            } else {
                return false
            }
        }
        return i == shorter.length
    }

    private fun rankWithUserFreq(words: List<String>): List<String> {
        if (learnedWordFreq.isEmpty()) return words
        return words.sortedByDescending { (learnedWordFreq[it] ?: 0) }
    }

    private fun preserveCase(input: String, suggestion: String): String {
        if (input.isEmpty() || suggestion.isEmpty()) return suggestion
        return when {
            input.length >= 2 && input.all { !it.isLetter() || it.isUpperCase() } ->
                suggestion.uppercase(Locale.ROOT)
            input.first().isUpperCase() ->
                suggestion.replaceFirstChar { it.uppercase(Locale.ROOT) }
            else -> suggestion
        }
    }

    private fun loadUserLearning() {
        val prefs = userPrefs ?: return
        val wordsRaw = prefs.getString(KEY_LEARNED_WORDS, "") ?: ""
        if (wordsRaw.isNotEmpty()) {
            wordsRaw.split(ENTRY_SEP).forEach { entry ->
                val parts = entry.split(KV_SEP)
                if (parts.size == 2) {
                    val count = parts[1].toIntOrNull() ?: 1
                    learnedWordFreq[parts[0]] = count
                }
            }
        }
        val bgRaw = prefs.getString(KEY_LEARNED_BIGRAMS, "") ?: ""
        if (bgRaw.isNotEmpty()) {
            bgRaw.split(ENTRY_SEP).forEach { entry ->
                val parts = entry.split(KV_SEP)
                if (parts.size == 3) {
                    val count = parts[2].toIntOrNull() ?: 1
                    learnedBigrams.getOrPut(parts[0]) { HashMap() }[parts[1]] = count
                }
            }
        }
    }

    private fun persistUserLearning() {
        val prefs = userPrefs ?: return
        val wordsStr = learnedWordFreq.entries
            .sortedByDescending { it.value }
            .take(MAX_LEARNED_WORDS)
            .joinToString(ENTRY_SEP) { "${it.key}$KV_SEP${it.value}" }

        val bgList = mutableListOf<String>()
        for ((prev, nextMap) in learnedBigrams) {
            nextMap.entries
                .sortedByDescending { it.value }
                .take(MAX_BIGRAMS_PER_KEY)
                .forEach { (next, count) ->
                    bgList.add("$prev$KV_SEP$next$KV_SEP$count")
                }
        }

        prefs.edit()
            .putString(KEY_LEARNED_WORDS, wordsStr)
            .putString(KEY_LEARNED_BIGRAMS, bgList.joinToString(ENTRY_SEP))
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "iqoo_bangla_ime_suggestions"
        private const val KEY_LEARNED_WORDS = "learned_words_v1"
        private const val KEY_LEARNED_BIGRAMS = "learned_bigrams_v1"
        private const val ENTRY_SEP = "\u001E"
        private const val KV_SEP = "\u001F"
        private const val MAX_LEARNED_WORDS = 250
        private const val MAX_BIGRAM_KEYS = 120
        private const val MAX_BIGRAMS_PER_KEY = 6

        private val ENGLISH_SHORTCUTS: Map<String, List<String>> = mapOf(
            "ser" to listOf("search", "service", "server"),
        )

        /**
         * Early-exiting Damerau-Levenshtein (optimal string alignment) distance.
         * Returns maxDist + 1 if the true distance exceeds maxDist.
         */
        fun damerauLevenshtein(a: String, b: String, maxDist: Int): Int {
            val lenA = a.length
            val lenB = b.length
            if (a == b) return 0
            if (abs(lenA - lenB) > maxDist) return maxDist + 1
            if (lenA == 0) return if (lenB <= maxDist) lenB else maxDist + 1
            if (lenB == 0) return if (lenA <= maxDist) lenA else maxDist + 1

            var prev2 = IntArray(lenB + 1)
            var prev = IntArray(lenB + 1) { it }
            var curr = IntArray(lenB + 1)

            for (i in 1..lenA) {
                curr[0] = i
                var rowMin = curr[0]
                val ca = a[i - 1]
                for (j in 1..lenB) {
                    val cb = b[j - 1]
                    val cost = if (ca == cb) 0 else 1
                    var value = min(
                        min(prev[j] + 1, curr[j - 1] + 1),
                        prev[j - 1] + cost,
                    )
                    if (i > 1 && j > 1 && ca == b[j - 2] && a[i - 2] == cb) {
                        value = min(value, prev2[j - 2] + 1)
                    }
                    curr[j] = value
                    if (value < rowMin) rowMin = value
                }
                if (rowMin > maxDist) return maxDist + 1
                val tmp = prev2
                prev2 = prev
                prev = curr
                curr = tmp
            }
            return prev[lenB]
        }
    }
}
