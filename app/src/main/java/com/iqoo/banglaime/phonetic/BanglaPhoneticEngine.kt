package com.iqoo.banglaime.phonetic

object BanglaPhoneticEngine {

    private const val HASANTA = "\u09CD"
    private const val KAR_AA = "\u09BE"
    private const val KAR_I = "\u09BF"
    private const val KAR_II = "\u09C0"
    private const val KAR_U = "\u09C1"
    private const val KAR_UU = "\u09C2"
    private const val KAR_RRI = "\u09C3"
    private const val KAR_E = "\u09C7"
    private const val KAR_OI = "\u09C8"
    private const val KAR_O = "\u09CB"
    private const val KAR_OU = "\u09CC"
    private const val YA_FALA = "\u09CD\u09AF"
    private const val BA_FALA = "\u09CD\u09AC"
    private const val RA_FALA = "\u09CD\u09B0"

    private val NON_CONJUNCT_MARKS = setOf('ং', 'ঃ', 'ঁ', 'ৎ')

    private val BANGLA_DIGITS = mapOf(
        '0' to '০',
        '1' to '১',
        '2' to '২',
        '3' to '৩',
        '4' to '৪',
        '5' to '৫',
        '6' to '৬',
        '7' to '৭',
        '8' to '৮',
        '9' to '৯',
    )

    private val COMMON_WORDS = mapOf(
        "ami" to "আমি",
        "amar" to "আমার",
        "amra" to "আমরা",
        "tumi" to "তুমি",
        "tomar" to "তোমার",
        "apni" to "আপনি",
        "apnar" to "আপনার",
        "bangla" to "বাংলা",
        "bangladesh" to "বাংলাদেশ",
        "dhaka" to "ঢাকা",
        "bhalo" to "ভালো",
        "valo" to "ভালো",
        "bhalobasha" to "ভালোবাসা",
        "kemon" to "কেমন",
        "acho" to "আছো",
        "achen" to "আছেন",
        "achi" to "আছি",
        "dhonnobad" to "ধন্যবাদ",
        "shuvo" to "শুভ",
        "shokal" to "সকাল",
        "sokal" to "সকাল",
        "bikal" to "বিকাল",
        "sondha" to "সন্ধ্যা",
        "ratri" to "রাত্রি",
        "ekhon" to "এখন",
        "kothay" to "কোথায়",
        "keno" to "কেন",
        "kivabe" to "কিভাবে",
        "kibhabe" to "কিভাবে",
        "kotha" to "কথা",
        "desh" to "দেশ",
        "shonar" to "সোনার",
        "chobi" to "ছবি",
        "pani" to "পানি",
        "khabar" to "খাবার",
        "phone" to "ফোন",
        "message" to "মেসেজ",
        "assalamu" to "আসসালামু",
        "alaikum" to "আলাইকুম",
        "allah" to "আল্লাহ",
        "hafez" to "হাফেজ",
        "taka" to "টাকা",
        "shomoy" to "সময়",
        "somoy" to "সময়",
        "din" to "দিন",
        "raat" to "রাত",
        "rat" to "রাত",
        "bari" to "বাড়ি",
        "kaj" to "কাজ",
        "hobe" to "হবে",
        "hoyeche" to "হয়েছে",
        "korbo" to "করবো",
        "korchi" to "করছি",
        "jabo" to "যাবো",
        "asbo" to "আসবো",
        "ashbo" to "আসবো",
        "thik" to "ঠিক",
        "ache" to "আছে",
        "nei" to "নেই",
        "nai" to "নাই",
        "onek" to "অনেক",
        "sundor" to "সুন্দর",
        "shundor" to "সুন্দর",
        "bondhu" to "বন্ধু",
    )

    private val ALTERNATE_SUGGESTIONS = mapOf(
        "dhaka" to listOf("ঢাকা", "ধাকা"),
        "bhalo" to listOf("ভালো", "ভাল"),
        "valo" to listOf("ভালো", "ভাল"),
        "acho" to listOf("আছো", "আছ"),
        "koro" to listOf("করো", "কর"),
        "shonar" to listOf("সোনার", "শোনার"),
        "sokal" to listOf("সকাল", "শকাল"),
        "ki" to listOf("কি", "কী"),
        "taka" to listOf("টাকা", "তাকা"),
        "din" to listOf("দিন", "দীন"),
        "bari" to listOf("বাড়ি", "বারি"),
        "shomoy" to listOf("সময়", "শময়"),
        "somoy" to listOf("সময়", "সোময়"),
        "chobi" to listOf("ছবি", "চবি"),
        "kotha" to listOf("কথা", "কোথা"),
        "ekhon" to listOf("এখন", "একন"),
    )

    private data class TokenRule(
        val key: String,
        val output: String,
        val kar: String = "",
        val canConjunct: Boolean = true,
    )

    private val VOWEL_RULES = listOf(
        TokenRule("rri", "ঋ", kar = KAR_RRI),
        TokenRule("OI", "ঐ", kar = KAR_OI),
        TokenRule("oi", "ঐ", kar = KAR_OI),
        TokenRule("OU", "ঔ", kar = KAR_OU),
        TokenRule("ou", "ঔ", kar = KAR_OU),
        TokenRule("aa", "আ", kar = KAR_AA),
        TokenRule("ee", "ঈ", kar = KAR_II),
        TokenRule("ii", "ঈ", kar = KAR_II),
        TokenRule("oo", "ঊ", kar = KAR_UU),
        TokenRule("uu", "ঊ", kar = KAR_UU),
        TokenRule("A", "আ", kar = KAR_AA),
        TokenRule("I", "ঈ", kar = KAR_II),
        TokenRule("U", "ঊ", kar = KAR_UU),
        TokenRule("O", "ও", kar = KAR_O),
        TokenRule("a", "আ", kar = KAR_AA),
        TokenRule("i", "ই", kar = KAR_I),
        TokenRule("u", "উ", kar = KAR_U),
        TokenRule("e", "এ", kar = KAR_E),
        TokenRule("o", "অ", kar = ""),
    )

    private val CONSONANT_RULES = listOf(
        TokenRule("kSh", "ক্ষ"),
        TokenRule("ksh", "ক্ষ"),
        TokenRule("chh", "ছ"),
        TokenRule("shh", "ষ"),
        TokenRule("Ch", "ছ"),
        TokenRule("Sh", "ষ"),
        TokenRule("kh", "খ"),
        TokenRule("gh", "ঘ"),
        TokenRule("Ng", "ঙ"),
        TokenRule("NG", "ঞ"),
        TokenRule("ch", "চ"),
        TokenRule("jh", "ঝ"),
        TokenRule("Th", "ঠ"),
        TokenRule("Dh", "ঢ"),
        TokenRule("Rh", "ঢ়"),
        TokenRule("th", "থ"),
        TokenRule("dh", "ধ"),
        TokenRule("ph", "ফ"),
        TokenRule("bh", "ভ"),
        TokenRule("sh", "শ"),
        TokenRule("t`", "ৎ", canConjunct = false),
        TokenRule("k", "ক"),
        TokenRule("g", "গ"),
        TokenRule("c", "চ"),
        TokenRule("j", "জ"),
        TokenRule("J", "য"),
        TokenRule("T", "ট"),
        TokenRule("D", "ড"),
        TokenRule("N", "ণ"),
        TokenRule("R", "ড়"),
        TokenRule("t", "ত"),
        TokenRule("d", "দ"),
        TokenRule("n", "ন"),
        TokenRule("p", "প"),
        TokenRule("f", "ফ"),
        TokenRule("b", "ব"),
        TokenRule("v", "ভ"),
        TokenRule("m", "ম"),
        TokenRule("z", "য"),
        TokenRule("l", "ল"),
        TokenRule("s", "স"),
        TokenRule("S", "ষ"),
        TokenRule("h", "হ"),
        TokenRule("q", "ক"),
        TokenRule("x", "ক্স"),
    )

    fun transliterate(input: String): String {
        if (input.isEmpty()) return ""

        val result = StringBuilder(input.length)
        val token = StringBuilder()

        fun flushWord() {
            if (token.isNotEmpty()) {
                result.append(transliterateWord(token.toString()))
                token.setLength(0)
            }
        }

        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                ch.isLetter() || ch == '`' || ch == '^' || ch == ':' -> {
                    token.append(ch)
                    i++
                }
                ch == ',' && i + 1 < input.length && input[i + 1] == ',' -> {
                    token.append(",,")
                    i += 2
                }
                else -> {
                    flushWord()
                    when {
                        BANGLA_DIGITS.containsKey(ch) -> {
                            result.append(BANGLA_DIGITS[ch])
                            i++
                        }
                        ch == '.' -> {
                            if (i + 2 < input.length && input[i + 1] == '.' && input[i + 2] == '.') {
                                result.append("...")
                                i += 3
                            } else if (i + 1 < input.length && input[i + 1] == '.') {
                                result.append('.')
                                i += 2
                            } else {
                                result.append('।')
                                i++
                            }
                        }
                        ch == '$' -> {
                            result.append('৳')
                            i++
                        }
                        else -> {
                            result.append(ch)
                            i++
                        }
                    }
                }
            }
        }
        flushWord()
        return result.toString()
    }

    fun suggest(composing: String): List<String> {
        if (composing.isBlank()) return emptyList()
        val lower = composing.lowercase()
        val suggestions = LinkedHashSet<String>()

        ALTERNATE_SUGGESTIONS[lower]?.let { suggestions.addAll(it) }

        val primary = transliterate(composing)
        if (primary.isNotEmpty()) suggestions.add(primary)

        val ruleOnly = transliterateByRules(composing)
        if (ruleOnly.isNotEmpty()) suggestions.add(ruleOnly)

        if (composing.endsWith("o") && !composing.endsWith("oo") && composing.length >= 2) {
            val withExplicitO = transliterateByRules(composing.dropLast(1) + "O")
            if (withExplicitO.isNotEmpty()) suggestions.add(withExplicitO)
        }

        if (lower.contains("t") && !composing.contains("T")) {
            val retroflex = transliterateByRules(composing.replaceFirst('t', 'T'))
            if (retroflex.isNotEmpty()) suggestions.add(retroflex)
        } else if (lower.contains("d") && !composing.contains("D")) {
            val retroflex = transliterateByRules(composing.replaceFirst('d', 'D'))
            if (retroflex.isNotEmpty()) suggestions.add(retroflex)
        } else if (lower.contains("s") && !composing.contains("sh")) {
            val palatal = transliterateByRules(composing.replaceFirst("s", "sh"))
            if (palatal.isNotEmpty()) suggestions.add(palatal)
        }

        suggestions.add(composing)
        return suggestions.take(5)
    }

    private fun transliterateWord(word: String): String {
        val exactLower = word.lowercase()
        if (word == exactLower) {
            COMMON_WORDS[exactLower]?.let { return it }
        }
        return transliterateByRules(word)
    }

    private fun transliterateByRules(word: String): String {
        val out = StringBuilder(word.length * 2)
        var i = 0
        var prevWasConsonant = false
        var prevCanConjunct = false

        while (i < word.length) {
            val remaining = word.substring(i)

            // Explicit Avro syllable break (`)
            if (remaining.startsWith("`")) {
                prevWasConsonant = false
                prevCanConjunct = false
                i++
                continue
            }

            // Explicit Hasanta (,,)
            if (remaining.startsWith(",,")) {
                out.append(HASANTA)
                prevWasConsonant = false
                prevCanConjunct = false
                i += 2
                continue
            }

            // Chandrabindu (^) and Bisarga (:)
            if (remaining.startsWith("^")) {
                out.append('ঁ')
                prevWasConsonant = false
                prevCanConjunct = false
                i++
                continue
            }
            if (remaining.startsWith(":")) {
                out.append('ঃ')
                prevWasConsonant = false
                prevCanConjunct = false
                i++
                continue
            }

            // Explicit Ya-fala (Z -> ্য after consonant, য otherwise)
            if (remaining.startsWith("Z")) {
                if (prevWasConsonant && prevCanConjunct) {
                    out.append(YA_FALA)
                } else {
                    out.append('য')
                }
                prevWasConsonant = true
                prevCanConjunct = true
                i++
                continue
            }

            // Anusvara vs Umo (ng -> ঙ before vowel, ং before consonant or end of word)
            if (remaining.startsWith("ng")) {
                val nextChar = word.getOrNull(i + 2)
                if (nextChar != null && isAsciiVowel(nextChar)) {
                    if (prevWasConsonant && prevCanConjunct) out.append(HASANTA)
                    out.append('ঙ')
                    prevWasConsonant = true
                    prevCanConjunct = true
                } else {
                    out.append('ং')
                    prevWasConsonant = false
                    prevCanConjunct = false
                }
                i += 2
                continue
            }

            // Vowel rri (ঋ / ৃ) must be matched before standalone 'r'
            if (remaining.startsWith("rri")) {
                if (prevWasConsonant) out.append(KAR_RRI) else out.append('ঋ')
                prevWasConsonant = false
                prevCanConjunct = false
                i += 3
                continue
            }

            // Ra-fala (consonant + r -> ্র) and Ref (r + consonant -> র্ + consonant)
            if (remaining.startsWith("r")) {
                val lastChar = out.lastOrNull()
                if (prevWasConsonant && prevCanConjunct && lastChar != null && lastChar !in NON_CONJUNCT_MARKS && lastChar != 'র') {
                    out.append(RA_FALA)
                } else {
                    out.append('র')
                }
                prevWasConsonant = true
                prevCanConjunct = true
                i++
                continue
            }

            // Ya-fala (y/Y after consonant -> ্য, else য়)
            if (remaining.startsWith("y") || remaining.startsWith("Y")) {
                val nextChar = word.getOrNull(i + 1)
                val nextIsVowel = nextChar != null && isAsciiVowel(nextChar)
                if (prevWasConsonant && prevCanConjunct && (nextIsVowel || remaining.startsWith("Y"))) {
                    out.append(YA_FALA)
                    prevWasConsonant = true
                    prevCanConjunct = true
                } else {
                    out.append('য়')
                    prevWasConsonant = true
                    prevCanConjunct = false
                }
                i++
                continue
            }

            // Ba-fala (w/W after consonant -> ্ব, else ও / ওয়)
            if (remaining.startsWith("w") || remaining.startsWith("W")) {
                if (prevWasConsonant && prevCanConjunct) {
                    out.append(BA_FALA)
                    prevWasConsonant = true
                    prevCanConjunct = true
                } else if (i == 0) {
                    out.append('ও')
                    prevWasConsonant = false
                    prevCanConjunct = false
                } else {
                    out.append("ওয়")
                    prevWasConsonant = true
                    prevCanConjunct = false
                }
                i++
                continue
            }

            // Vowels & Kar-signs
            val vowelMatch = VOWEL_RULES.firstOrNull { remaining.startsWith(it.key) }
            if (vowelMatch != null) {
                if (prevWasConsonant) {
                    if (vowelMatch.kar.isNotEmpty()) out.append(vowelMatch.kar)
                } else {
                    out.append(vowelMatch.output)
                }
                prevWasConsonant = false
                prevCanConjunct = false
                i += vowelMatch.key.length
                continue
            }

            // Consonants & Juktoborno (auto-hasanta between adjacent consonants, including Ref after 'র')
            val consonantMatch = CONSONANT_RULES.firstOrNull { remaining.startsWith(it.key) }
            if (consonantMatch != null) {
                if (prevWasConsonant && prevCanConjunct) {
                    val lastChar = out.lastOrNull()
                    if (lastChar != null && lastChar !in NON_CONJUNCT_MARKS) {
                        out.append(HASANTA)
                    }
                }
                out.append(consonantMatch.output)
                prevWasConsonant = true
                prevCanConjunct = consonantMatch.canConjunct
                i += consonantMatch.key.length
                continue
            }

            // Fallback for uppercase letters without special Bangla mapping
            val lowerChar = word[i].lowercaseChar()
            if (lowerChar != word[i]) {
                val lowerStr = lowerChar.toString()
                val lowerVowel = VOWEL_RULES.firstOrNull { it.key == lowerStr }
                if (lowerVowel != null) {
                    if (prevWasConsonant) {
                        if (lowerVowel.kar.isNotEmpty()) out.append(lowerVowel.kar)
                    } else {
                        out.append(lowerVowel.output)
                    }
                    prevWasConsonant = false
                    prevCanConjunct = false
                    i++
                    continue
                }
                val lowerConsonant = CONSONANT_RULES.firstOrNull { it.key == lowerStr }
                if (lowerConsonant != null) {
                    if (prevWasConsonant && prevCanConjunct) {
                        val lastChar = out.lastOrNull()
                        if (lastChar != null && lastChar !in NON_CONJUNCT_MARKS) {
                            out.append(HASANTA)
                        }
                    }
                    out.append(lowerConsonant.output)
                    prevWasConsonant = true
                    prevCanConjunct = lowerConsonant.canConjunct
                    i++
                    continue
                }
            }

            out.append(word[i])
            prevWasConsonant = false
            prevCanConjunct = false
            i++
        }

        return out.toString()
    }

    private fun isAsciiVowel(ch: Char): Boolean {
        return ch == 'a' || ch == 'e' || ch == 'i' || ch == 'o' || ch == 'u' ||
            ch == 'A' || ch == 'E' || ch == 'I' || ch == 'O' || ch == 'U'
    }
}
