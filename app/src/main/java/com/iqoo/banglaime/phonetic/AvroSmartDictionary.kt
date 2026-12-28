package com.iqoo.banglaime.phonetic

object AvroSmartDictionary {

    // Compact 1000+ everyday Banglish -> Bangla lexicon built at initialization
    private val LEXICON: Map<String, String> by lazy { buildLexicon() }

    // Ordered longest-first noun/pronoun/case suffixes
    private val NOUN_SUFFIXES: List<Pair<String, String>> = listOf(
        "guloke" to "গুলোকে",
        "gulake" to "গুলাকে",
        "gulote" to "গুলোতে",
        "gulate" to "গুলাতে",
        "gulor" to "গুলোর",
        "gular" to "গুলার",
        "derke" to "দেরকে",
        "khana" to "খানা",
        "khani" to "খানি",
        "gulo" to "গুলো",
        "gula" to "গুলা",
        "take" to "টাকে",
        "tike" to "টিকে",
        "tate" to "টাতে",
        "tite" to "টিতে",
        "der" to "দের",
        "tar" to "টার",
        "tir" to "টির",
        "ta" to "টা",
        "ti" to "টি",
        "te" to "তে",
        "ke" to "কে",
        "er" to "ের",
        "r" to "র",
        "i" to "ই",
        "o" to "ও",
    )

    // Ordered longest-first Bangla verb endings
    private val VERB_ENDINGS: List<Pair<String, String>> = listOf(
        "cchilam" to "চ্ছিলাম",
        "cchilen" to "চ্ছিলেন",
        "cchilo" to "চ্ছিল",
        "cchile" to "চ্ছিলে",
        "chilam" to "ছিলাম",
        "chilen" to "ছিলেন",
        "chilo" to "ছিল",
        "chile" to "ছিলে",
        "chili" to "ছিলি",
        "cchen" to "চ্ছেন",
        "cchi" to "চ্ছি",
        "cche" to "চ্ছে",
        "ccho" to "চ্ছো",
        "chen" to "ছেন",
        "chi" to "ছি",
        "che" to "ছে",
        "cho" to "ছো",
    )

    // Common verb stems for accurate verb-ending resolution
    private val VERB_STEMS: Map<String, String> = mapOf(
        "kor" to "কর",
        "bol" to "বল",
        "ja" to "যা",
        "jac" to "যা",
        "ash" to "আস",
        "as" to "আস",
        "kha" to "খা",
        "khac" to "খা",
        "dekh" to "দেখ",
        "shun" to "শুন",
        "sun" to "শুন",
        "likh" to "লিখ",
        "por" to "পড়",
        "thak" to "থাক",
        "rak" to "রাখ",
        "rakh" to "রাখ",
        "di" to "দি",
        "dic" to "দি",
        "ni" to "নি",
        "nic" to "নি",
        "ho" to "হ",
        "hoy" to "হয়",
        "hoc" to "হ",
        "par" to "পার",
        "cha" to "চা",
        "chay" to "চায়",
        "jan" to "জান",
        "bujh" to "বুঝ",
        "buj" to "বুঝ",
        "chol" to "চল",
        "bosh" to "বস",
        "bos" to "বস",
        "uth" to "উঠ",
        "ut" to "উঠ",
        "ghum" to "ঘুম",
        "ghuma" to "ঘুমা",
        "hash" to "হাস",
        "has" to "হাস",
        "kand" to "কাঁদ",
        "khel" to "খেল",
        "patha" to "পাঠা",
        "pata" to "পাঠা",
        "kin" to "কিন",
        "bech" to "বেচ",
        "khul" to "খুল",
        "dhor" to "ধর",
        "mar" to "মার",
        "dak" to "ডাক",
        "bhab" to "ভাব",
        "vab" to "ভাব",
        "ban" to "বান",
        "bana" to "বানা",
        "shik" to "শিখ",
        "shikh" to "শিখ",
        "sikh" to "শিখ",
        "chesta" to "চেষ্টা",
        "peye" to "পেয়ে",
        "diye" to "দিয়ে",
        "niye" to "নিয়ে",
        "hoye" to "হয়ে",
        "kore" to "করে",
        "bole" to "বলে",
        "ge" to "গে",
        "eshe" to "এসে",
        "ese" to "এসে",
        "dekhe" to "দেখে",
        "shune" to "শুনে",
        "sune" to "শুনে",
        "kheye" to "খেয়ে",
        "likhe" to "লিখে",
        "pore" to "পড়ে",
        "thake" to "থাকে",
        "rakhe" to "রাখে",
        "chole" to "চলে",
        "boshe" to "বসে",
        "uthe" to "উঠে",
        "bujhe" to "বুঝে",
        "jene" to "জেনে",
        "kine" to "কিনে",
        "khule" to "খুলে",
        "dhore" to "ধরে",
    )

    private val VOWEL_SIGNS = setOf('া', 'ি', 'ী', 'ু', 'ূ', 'ৃ', 'ে', 'ৈ', 'ো', 'ৌ', 'অ', 'আ', 'ই', 'ঈ', 'উ', 'ঊ', 'এ', 'ঐ', 'ও', 'ঔ')

    fun size(): Int = LEXICON.size

    fun allEntries(): Map<String, String> = LEXICON

    fun lookup(rawWord: String, fallbackRuleTransliterator: (String) -> String): String? {
        if (rawWord.isBlank()) return null
        // Preserve explicit Avro uppercase controls inside word (e.g. kSh, Ng, T, D, S, N, R, Z, O)
        if (hasExplicitAvroUppercase(rawWord)) return null

        val lower = rawWord.lowercase()

        // 1. Exact lexicon match
        LEXICON[lower]?.let { return it }

        // 2. Verb ending match against known stems or rule stems
        resolveVerbEnding(lower, fallbackRuleTransliterator)?.let { return it }

        // 3. Noun/case suffix stemmer against lexicon stems
        resolveNounSuffix(lower)?.let { return it }

        return null
    }

    private fun hasExplicitAvroUppercase(word: String): Boolean {
        for (i in word.indices) {
            val ch = word[i]
            if (ch.isUpperCase()) {
                // Allow normal sentence-start capitalization (index 0) except Avro-distinct caps
                val isAvroDistinctCap = ch in setOf('T', 'D', 'N', 'S', 'R', 'O', 'I', 'U', 'J', 'Z', 'G')
                if (i > 0 || isAvroDistinctCap) return true
            }
        }
        return false
    }

    private fun resolveVerbEnding(
        lower: String,
        fallbackRuleTransliterator: (String) -> String,
    ): String? {
        for ((latinEnd, banglaEnd) in VERB_ENDINGS) {
            if (lower.length > latinEnd.length + 1 && lower.endsWith(latinEnd)) {
                val stem = lower.removeSuffix(latinEnd)
                val knownStem = VERB_STEMS[stem] ?: LEXICON[stem]
                if (knownStem != null) {
                    return knownStem + banglaEnd
                }
                // Apply verb ending rule on phonetic stem for natural "-chi"/"-che"/"-chilo" words
                if (stem.length >= 2 && (latinEnd.startsWith("ch") || latinEnd.startsWith("cch"))) {
                    val transliteratedStem = fallbackRuleTransliterator(stem)
                    if (transliteratedStem.isNotEmpty()) {
                        return transliteratedStem + banglaEnd
                    }
                }
            }
        }
        return null
    }

    private fun resolveNounSuffix(lower: String): String? {
        for ((latinSuffix, banglaSuffix) in NOUN_SUFFIXES) {
            if (lower.length <= latinSuffix.length + 1 || !lower.endsWith(latinSuffix)) continue
            val stem = lower.removeSuffix(latinSuffix)
            val baseBangla = LEXICON[stem] ?: continue

            val combined = when (latinSuffix) {
                "er" -> {
                    val last = baseBangla.lastOrNull()
                    if (last != null && last in VOWEL_SIGNS) {
                        baseBangla + "য়ের"
                    } else {
                        baseBangla + "ের"
                    }
                }
                "r" -> {
                    val last = baseBangla.lastOrNull()
                    if (last != null && last in VOWEL_SIGNS) {
                        baseBangla + "র"
                    } else {
                        baseBangla + "ের"
                    }
                }
                else -> baseBangla + banglaSuffix
            }
            return combined
        }
        return null
    }

    private fun buildLexicon(): Map<String, String> {
        val rawBlocks = listOf(
            // Core pronouns, demonstratives, conjunctions, question words
            """
            ami=আমি amar=আমার amake=আমাকে amra=আমরা amader=আমাদের amaderke=আমাদেরকে
            tumi=তুমি tomar=তোমার tomake=তোমাকে tomra=তোমরা tomader=তোমাদের tomaderke=তোমাদেরকে
            tui=তুই tor=তোর toke=তোকে tora=তোরা toder=তোদের
            apni=আপনি apnar=আপনার apnake=আপনাকে apnara=আপনারা apnader=আপনাদের
            she=সে se=সে tar=তার take=তাকে tara=তারা tader=তাদের taderke=তাদেরকে
            tini=তিনি uni=উনি onar=ওনার onake=ওনাকে unar=উনার onara=ওনারা
            ini=ইনি enar=এনার enake=এনাকে era=এরা eder=এদের ora=ওরা oder=ওদের
            ei=এই oi=ওই sei=সেই jei=যেই eta=এটা ota=ওটা seta=সেটা sheta=সেটা jeta=যেটা
            eti=এটি oti=ওটি seti=সেটি jeti=যেটি egulo=এগুলো egula=এগুলা ogulo=ওগুলো segulo=সেগুলো
            konta=কোনটা konti=কোনটি kono=কোনো kon=কোন ke=কে kar=কার kake=কাকে kara=কারা
            ki=কী kii=কী keno=কেন kano=কেন kothay=কোথায় kothai=কোথায় kotha=কথা
            kobe=কবে kokhon=কখন kivabe=কীভাবে kibhabe=কীভাবে kemne=কেমনে kemon=কেমন
            koto=কত kotokkhon=কতক্ষণ kotota=কতটা kotogulo=কতগুলো
            jodi=যদি jodio=যদিও kintu=কিন্তু tobe=তবে tobou=তবুও athoba=অথবা othoba=অথবা
            ebong=এবং ar=আর aar=আর ba=বা na=না nah=না noi=নয় noy=নয় nai=নাই nei=নেই
            ha=হ্যাঁ hae=হ্যাঁ hya=হ্যাঁ ji=জ্বী jii=জ্বী hum=হুম hmm=হুম
            tai=তাই tahole=তাহলে taile=তাহলে tokhon=তখন ekhon=এখন jokhon=যখন
            ekhane=এখানে okhane=ওখানে sekhane=সেখানে shekhane=সেখানে jekhane=যেখানে
            ekhan=এখান okhan=ওখান sekhan=সেখান jekhan=যেখান
            ekhono=এখনো ekhoni=এখনি tokhono=তখনো kokhono=কখনো kokhonoi=কখনোই
            karon=কারণ jonno=জন্য jonno=জন্য jonnoi=জন্যই onno=অন্য onno=অন্য onnanno=অন্যান্য
            sob=সব shob=সব sobai=সবাই shobai=সবাই sobar=সবার shobar=সবার sobkichu=সবকিছু shobkichu=সবকিছু
            kichu=কিছু kichui=কিছুই kichuta=কিছুটা kichukkhon=কিছুক্ষণ
            keu=কেউ keui=কেউই karo=কারো kauk=কাউকে kauke=কাউকে
            nije=নিজে nijer=নিজের nijeke=নিজেকে nijera=নিজেরা nijeder=নিজেদের
            prottek=প্রত্যেক protiti=প্রতিটি proti=প্রতি protidin=প্রতিদিন
            """.trimIndent(),

            // Core everyday Bangla verbs & forms (ch/c/t/d/s/sh/bh/v normalization)
            """
            ache=আছে achi=আছি acho=আছো achen=আছেন chilo=ছিল chhilam=ছিলাম chilam=ছিলাম chilen=ছিলেন chile=ছিলে
            hobe=হবে hoy=হয় hoye=হয়ে hoyeche=হয়েছে hoyechilo=হয়েছিল holo=হলো hote=হতে hole=হলে hocche=হচ্ছে hoiche=হইছে
            kor=কর koro=করো kori=করি kore=করে koren=করেন korbo=করবো korbe=করবে korben=করবেন
            korchi=করছি korche=করছে korchen=করছেন korcho=করছো korchilo=করছিল korchilam=করছিলাম
            korechi=করেছি koreche=করেছে korechen=করেছেন korecho=করেছো korechilo=করেছিল korechilam=করেছিলাম
            korte=করতে korle=করলে korar=করার korlam=করলাম korlen=করলেন korlo=করলো kora=করা
            bol=বল bolo=বলো boli=বলি bole=বলে bolen=বলেন bolbo=বলবো bolbe=বলবে bolben=বলবেন
            bolchi=বলছি bolche=বলছে bolchen=বলছেন bolcho=বলছো bolchilo=বলছিল bolchilam=বলছিলাম
            bolechi=বলেছি boleche=বলেছে bolechen=বলেছেন bolechilo=বলেছিল bolte=বলতে bolle=বললে bollam=বললাম bollo=বললো bola=বলা
            jao=যাও jai=যাই jay=যায় jan=যান jabo=যাবো jabe=যাবে jaben=যাবেন
            jacchi=যাচ্ছি jacche=যাচ্ছে jacchen=যাচ্ছেন jaccho=যাচ্ছো jacchilo=যাচ্ছিল jacchilam=যাচ্ছিলাম
            gechi=গেছি geche=গেছে gechen=গেছেন gecho=গেছো gechilo=গেছিল gechilam=গেছিলাম
            jete=যেতে gele=গেলে gelam=গেলাম gelo=গেলো jawa=যাওয়া
            asho=আসো aso=আসো ashi=আসি asi=আসি ashe=আসে ase=আসে ashen=আসেন asen=আসেন
            ashbo=আসবো asbo=আসবো ashbe=আসবে asbe=আসবে ashben=আসবেন asben=আসবেন
            ashchi=আসছি aschi=আসছি ashche=আসছে asche=আসছে ashchen=আসছেন ashchilo=আসছিল
            eshechi=এসেছি esechi=এসেছি esheche=এসেছে eseche=এসেছে eshechen=এসেছেন eshechilo=এসেছিল
            ashte=আসতে aste=আসতে ashle=আসলে asle=আসলে ashlam=আসলাম aslam=আসলাম ashlo=আসলো aslo=আসলো asha=আসা
            khao=খাও khai=খাই khay=খায় khan=খান khabo=খাবো khabe=খাবে khaben=খাবেন
            khacchi=খাচ্ছি khacche=খাচ্ছে khaccho=খাচ্ছো kheyechi=খেয়েছি kheyeche=খেয়েছে khete=খেতে khele=খেলে khelam=খেলাম khelo=খেলো khawa=খাওয়া
            dekho=দেখো dekhi=দেখি dekhe=দেখে dekhen=দেখেন dekhbo=দেখবো dekhbe=দেখবে dekhben=দেখবেন
            dekhchi=দেখছি dekhche=দেখছে dekhechi=দেখেছি dekheche=দেখেছে dekhte=দেখতে dekhle=দেখলে dekhlam=দেখলাম dekhlo=দেখলো dekha=দেখা
            shuno=শুনো suno=শুনো shuni=শুনি suni=শুনি shune=শুনে sune=শুনে shunen=শুনেন
            shunbo=শুনবো sunbo=শুনবো shunbe=শুনবে shunchi=শুনছি shunche=শুনছে shunechi=শুনেছি shuneche=শুনেছে shunte=শুনতে shuna=শোনা shona=শোনা
            likho=লিখো likhi=লিখি likhe=লিখে likhen=লিখেন likhbo=লিখবো likhbe=লিখবে likhchi=লিখছি likhche=লিখছে
            likhechi=লিখেছি likheche=লিখেছে likhte=লিখতে likhle=লিখলে likhlam=লিখলাম lekha=লেখা
            poro=পড়ো pori=পড়ি pore=পড়ে poren=পড়েন porbo=পড়বো porbe=পড়বে porchi=পড়ছি porche=পড়ছে
            porechi=পড়েছি poreche=পড়েছে porte=পড়তে porle=পড়লে porlam=পড়লাম pora=পড়া
            dao=দাও dei=দেই di=দি dey=দেয় den=দেন debo=দেবো dibo=দিবো debe=দেবে dibe=দিবে
            dicchi=দিচ্ছি dicche=দিচ্ছে dicchen=দিচ্ছেন diyechi=দিয়েছি diyeche=দিয়েছে diyechen=দিয়েছেন
            dite=দিতে dile=দিলে dilam=দিলাম dilo=দিলো deya=দেওয়া dewa=দেওয়া
            nao=নাও nei=নেই ni=নি ney=নেয় nen=নেন nebo=নেবো nibo=নিবো nebe=নেবে nibe=নিবে
            nicchi=নিচ্ছি nicche=নিচ্ছে niyechi=নিয়েছি niyeche=নিয়েছে nite=নিতে nile=নিলে nilam=নিলাম nilo=নিলো neya=নেওয়া newa=নেওয়া
            pao=পাও pai=পাই pay=পায় pan=পান pabo=পাবো pabe=পাবে paben=পাবেন
            pacchi=পাচ্ছি pacche=পাচ্ছে peyechi=পেয়েছি peyeche=পেয়েছে pete=পেতে pele=পেলে pelam=পেলাম pelo=পেলো pawa=পাওয়া
            paro=পারো pari=পারি pare=পারে paren=পারেন parbo=পারবো parbe=পারবে parben=পারবেন parchi=পারছি parina=পারিনা parbona=পারবোনা
            thako=থাকো thaki=থাকি thake=থাকে thaken=থাকেন thakbo=থাকবো thakbe=থাকবে thakben=থাকবেন thakte=থাকতে thakle=থাকলে
            rakho=রাখো rakhi=রাখি rakhe=রাখে rakhen=রাখেন rakhbo=রাখবো rakhbe=রাখবে rakhchi=রাখছি rekhechi=রেখেছি rekheche=রেখেছে rakhte=রাখতে rakha=রাখা
            jano=জানো jani=জানি jane=জানে janen=জানেন janbo=জানবো janbe=জানবে jante=জানতে janle=জানলে janina=জানিনা jana=জানা
            bujho=বুঝো bujhi=বুঝি bujhe=বুঝে bujhen=বুঝেন bujhbo=বুঝবো bujhbe=বুঝবে bujhchi=বুঝছি bujhechi=বুঝেছি bujhte=বুঝতে bujhle=বুঝলে bujhlam=বুঝলাম bujha=বোঝা bojha=বোঝা
            chao=চাও chai=চাই chay=চায় chan=চান chaibo=চাইবো chaibe=চাইবে chaichi=চাইছি chaiche=চাইছে chaite=চাইতে chawa=চাওয়া
            bhalo=ভালো valo=ভালো bhalobashi=ভালোবাসি valobashi=ভালোবাসি valobasi=ভালোবাসি bhalobasha=ভালোবাসা valobasha=ভালোবাসা valobasa=ভালোবাসা
            pochondo=পছন্দ posondo=পছন্দ opochondo=অপছন্দ
            cholo=চলো choli=চলি chole=চলে cholen=চলেন cholbo=চলবো cholbe=চলবে cholchi=চলছি cholche=চলছে cholte=চলতে
            bosho=বসো boso=বসো boshi=বসি bosi=বসি boshe=বসে bose=বসে boshbo=বসবো boshchi=বসছি boshte=বসতে bosha=বসা
            utho=উঠো uthi=উঠি uthe=উঠে uthbo=উঠবো uthchi=উঠছি uthechi=উঠেছি uthte=উঠতে otha=ওঠা
            ghumao=ঘুমাও ghumai=ঘুমাই ghumay=ঘুমায় ghumabo=ঘুমাবো ghumacchi=ঘুমাচ্ছি ghumate=ঘুমাতে ghum=ঘুম
            hasho=হাসো haso=হাসো hashi=হাসি hashe=হাসে hashchi=হাসছি hasha=হাসা hasi=হাসি
            kando=কাঁদো kandi=কাঁদি kande=কাঁদে kandchi=কাঁদছি kanna=কান্না
            khelo=খেলো kheli=খেলি khele=খেলে khelbo=খেলবো khelchi=খেলছি khelte=খেলতে khela=খেলা
            pathao=পাঠাও pathai=পাঠাই pathay=পাঠায় pathabo=পাঠাবো pathacchi=পাঠাচ্ছি pathiyechi=পাঠিয়েছি pathiyeche=পাঠিয়েছে pathate=পাঠাতে
            kino=কিনো kini=কিনি kine=কিনে kinbo=কিনবো kinchi=কিনছি kinechi=কিনেছি kineche=কিনেছে kinte=কিনতে kena=কেনা
            khulo=খোলো kholo=খোলো khuli=খুলি khule=খুলে khulbo=খুলবো khulchi=খুলছি khulechi=খুলেছি khulte=খুলতে khola=খোলা
            dhoro=ধরো dhori=ধরি dhore=ধরে dhorbo=ধরবো dhorchi=ধরছি dhorechi=ধরেছি dhorte=ধরতে dhora=ধরা
            bhabo=ভাবো vabo=ভাবো bhabi=ভাবি vabi=ভাবি bhabe=ভাবে vabe=ভাবে bhabchi=ভাবছি vabchi=ভাবছি bhabte=ভাবতে vabte=ভাবতে
            banao=বানাও banai=বানাই banay=বানায় banabo=বানাবো banacchi=বানাচ্ছি baniyechi=বানিয়েছি banate=বানাতে
            shikho=শিখো sikho=শিখো shikhi=শিখি sikhi=শিখি shikhe=শিখে shikhbo=শিখবো shikhchi=শিখছি shikhte=শিখতে shekha=শেখা sekha=শেখা
            dako=ডাকো daki=ডাকি dake=ডাকে dakbo=ডাকবো dakchi=ডাকছি dakche=ডাকছে dakle=ডাকলে daka=ডাকা
            maro=মারো mari=মারি mare=মারে marbo=মারবো marchi=মারছি merechi=মেরেছি mara=মারা
            chere=ছেড়ে chara=ছাড়া charo=ছাড়ো chari=ছাড়ি chare=ছাড়ে charbo=ছাড়বো
            """.trimIndent(),

            // High-frequency adjectives, adverbs, postpositions, particles
            """
            kache=কাছে kach=কাছ kachakachi=কাছাকাছি dure=দূরে dur=দূর
            sathe=সাথে shathe=সাথে songe=সঙ্গে shonge=সঙ্গে pashe=পাশে pase=পাশে
            moddhe=মধ্যে moddhei=মধ্যেই bhitore=ভিতরে vitore=ভিতরে bhetore=ভেতরে baire=বাইরে bahire=বাহিরে
            upore=উপরে opore=ওপরে niche=নিচে samne=সামনে shamne=সামনে pichone=পিছনে pechone=পেছনে
            age=আগে aage=আগে agei=আগেই pore=পরে porei=পরেই
            moto=মতো moton=মতন theke=থেকে diye=দিয়ে niye=নিয়ে chara=ছাড়া bade=বাদে
            jonno=জন্য dike=দিকে porjonto=পর্যন্ত obdi=অব্দি dhore=ধরে
            sudhu=শুধু shudhu=শুধু matro=মাত্র khub=খুব onek=অনেক besh=বেশ beshi=বেশি kom=কম
            ektu=একটু ektuo=একটুও ekta=একটা ekti=একটি ekjon=একজন ekdom=একদম ekbare=একবারে
            ekhon=এখন abar=আবার aro=আরো aaro=আরো ar=আর akhono=এখনো
            thik=ঠিক thikache=ঠিক আছে thiki=ঠিকই sothik=সঠিক shothik=সঠিক bhul=ভুল vul=ভুল
            accha=আচ্ছা acha=আচ্ছা besh=বেশ darun=দারুণ osthir=অস্থির joss=জোস shera=সেরা sera=সেরা
            sundor=সুন্দর shundor=সুন্দর kharap=খারাপ baje=বাজে bhalo=ভালো valo=ভালো
            boro=বড় choto=ছোট chhoto=ছোট lomba=লম্বা khato=খাটো mota=মোটা chikon=চিকন patla=পাতলা
            notun=নতুন puraton=পুরাতন purono=পুরোনো ashol=আসল asol=আসল nokol=নকল
            shohoj=সহজ sohoj=সহজ kothin=কঠিন joruri=জরুরি dorkar=দরকার dorkari=দরকারি proyojon=প্রয়োজন proyojoniyo=প্রয়োজনীয়
            shombhob=সম্ভব sombhob=সম্ভব somvob=সম্ভব oshombhob=অসম্ভব osombhob=অসম্ভব
            shotti=সত্যি sotti=সত্যি shotto=সত্য mittha=মিথ্যা mithya=মিথ্যা
            khushi=খুশি khusi=খুশি anondo=আনন্দ dukkho=দুঃখ kosto=কষ্ট koshto=কষ্ট rag=রাগ bhoy=ভয় voy=ভয় lojja=লজ্জা
            shanto=শান্ত santo=শান্ত klanto=ক্লান্ত birakto=বিরক্ত obak=অবাক aschorjo=আশ্চর্য
            taratari=তাড়াতাড়ি druto=দ্রুত aste=আস্তে dhire=ধীরে shighroi=শীঘ্রই sighroi=শীঘ্রই
            hothat=হঠাৎ hotat=হঠাৎ obosshoi=অবশ্যই obossoi=অবশ্যই nishchoy=নিশ্চয় nischoy=নিশ্চয় hoyto=হয়তো bodhhoy=বোধহয়
            ekshathe=একসাথে eksathe=একসাথে eka=একা alada=আলাদা soman=সমান shoman=সমান
            puro=পুরো purapuri=পুরাপুরি sampurno=সম্পূর্ণ sompurno=সম্পূর্ণ ordhek=অর্ধেক
            prothom=প্রথম ditiyo=দ্বিতীয় tritiyo=তৃতীয় sesh=শেষ shesh=শেষ suru=শুরু shuru=শুরু majhe=মাঝে majhkhane=মাঝখানে
            sada=সাদা shada=সাদা kalo=কালো lal=লাল nil=নীল sobuj=সবুজ shobuj=সবুজ holud=হলুদ komola=কমলা golapi=গোলাপি beguni=বেগুনি
            gorom=গরম thanda=ঠাণ্ডা bheja=ভেজা veja=ভেজা shukna=শুকনা shukno=শুকনো
            mishti=মিষ্টি misti=মিষ্টি jhal=ঝাল tok=টক tita=তিতা lona=লোনা
            dami=দামি shosta=সস্তা sosta=সস্তা free=ফ্রি faka=ফাঁকা bhorti=ভর্তি vorti=ভর্তি
            porishkar=পরিষ্কার poriskar=পরিষ্কার nongra=নোংরা moyla=ময়লা
            """.trimIndent(),

            // People, family, relationships, professions
            """
            manush=মানুষ lok=লোক jon=জন chele=ছেলে chhele=ছেলে meye=মেয়ে shishu=শিশু baccha=বাচ্চা
            ma=মা maa=মা ammu=আম্মু amma=আম্মা baba=বাবা abbu=আব্বু abba=আব্বা
            bhai=ভাই vai=ভাই vaiya=ভাইয়া bhaiya=ভাইয়া bon=বোন apu=আপু apa=আপা didi=দিদি dada=দাদা dadi=দাদি nana=নানা nani=নানি
            mama=মামা mami=মামি chacha=চাচা chachi=চাচি khala=খালা khalu=খালু fupu=ফুপু fupa=ফুপা
            swami=স্বামী shami=স্বামী stri=স্ত্রী bou=বউ jamai=জামাই bor=বর kone=কনে
            bondhu=বন্ধু bondu=বন্ধু dost=দোস্ত dosto=দোস্ত sathi=সাথী shathi=সাথী
            sir=স্যার madam=ম্যাডাম teacher=টিচার shikkhok=শিক্ষক chatro=ছাত্র chatri=ছাত্রী
            doctor=ডাক্তার daktar=ডাক্তার nurse=নার্স engineer=ইঞ্জিনিয়ার police=পুলিশ driver=ড্রাইভার
            boss=বস manager=ম্যানেজার malik=মালিক kormi=কর্মী shromik=শ্রমিক krishok=কৃষক
            neta=নেতা montri=মন্ত্রী sorkar=সরকার desh=দেশ jati=জাতি nagorik=নাগরিক
            """.trimIndent(),

            // Everyday nouns, money, tech, keyboard, phone, work, study
            """
            taka=টাকা poisha=পয়সা poisa=পয়সা dam=দাম khoroch=খরচ khoroc=খরচ bill=বিল beton=বেতন labh=লাভ lav=লাভ loksan=লোকসান
            bank=ব্যাংক bkash=বিকাশ nagad=নগদ rocket=রকেট card=কার্ড account=অ্যাকাউন্ট balance=ব্যালেন্স pin=পিন otp=ওটিপি
            ta=টা ti=টি khana=খানা
            kibord=কীবোর্ড keyboard=কীবোর্ড baton=বাটন button=বাটন skrin=স্ক্রিন screen=স্ক্রিন
            phone=ফোন fon=ফোন mobile=মোবাইল mobail=মোবাইল call=কল message=মেসেজ sms=এসএমএস
            chat=চ্যাট whatsapp=হোয়াটসঅ্যাপ facebook=ফেসবুক youtube=ইউটিউব google=গুগল internet=ইন্টারনেট net=নেট wifi=ওয়াইফাই
            app=অ্যাপ apps=অ্যাপস software=সফটওয়্যার update=আপডেট setting=সেটিং settings=সেটিংস
            file=ফাইল photo=ফটো chobi=ছবি chhobi=ছবি video=ভিডিও audio=অডিও voice=ভয়েস mic=মাইক sound=সাউন্ড
            link=লিংক password=পাসওয়ার্ড email=ইমেইল gmail=জিমেইল number=নাম্বার nombor=নম্বর
            computer=কম্পিউটার laptop=ল্যাপটপ charger=চার্জার battery=ব্যাটারি camera=ক্যামেরা
            somossa=সমস্যা shomossa=সমস্যা somadhan=সমাধান shomadhan=সমাধান
            sobdo=শব্দ shobdo=শব্দ banan=বানান bakko=বাক্য bhasha=ভাষা vasha=ভাষা bangla=বাংলা bangladesh=বাংলাদেশ
            bepar=ব্যাপার byapar=ব্যাপার bishoy=বিষয় bisoy=বিষয় ghotona=ঘটনা khobor=খবর shongbad=সংবাদ
            bebohar=ব্যবহার byabohar=ব্যবহার upay=উপায় poddhoti=পদ্ধতি niyom=নিয়ম shujog=সুযোগ sujog=সুযোগ
            iccha=ইচ্ছা ichha=ইচ্ছা icha=ইচ্ছা asha=আশা shopno=স্বপ্ন sopno=স্বপ্ন chinta=চিন্তা bhabna=ভাবনা vabna=ভাবনা
            chesta=চেষ্টা proyas=প্রয়াস jachai=যাচাই porikkha=পরীক্ষা folafol=ফলাফল result=রেজাল্ট
            kaj=কাজ kaaj=কাজ chakri=চাকরি bebsa=ব্যবসা bebsha=ব্যবসা office=অফিস ofis=অফিস meeting=মিটিং project=প্রজেক্ট
            school=স্কুল college=কলেজ university=ইউনিভার্সিটি class=ক্লাস boi=বই khata=খাতা kolom=কলম
            porashona=পড়াশোনা porasona=পড়াশোনা shikkha=শিক্ষা gyan=জ্ঞান buddhi=বুদ্ধি
            """.trimIndent(),

            // Time, calendar, weather, places, transport
            """
            somoy=সময় shomoy=সময় ghori=ঘড়ি ghonta=ঘণ্টা minit=মিনিট minute=মিনিট second=সেকেন্ড
            din=দিন rat=রাত raat=রাত ratri=রাত্রি shokal=সকাল sokal=সকাল dupur=দুপুর bikal=বিকাল bikel=বিকেল sondha=সন্ধ্যা shondha=সন্ধ্যা
            aj=আজ ajke=আজকে kal=কাল kalke=কালকে agamikal=আগামীকাল gotokal=গতকাল porshu=পরশু porsu=পরশু
            shopta=সপ্তাহ soptaho=সপ্তাহ mash=মাস mas=মাস bochor=বছর bosor=বছর
            shonibar=শনিবার robibar=রবিবার shombar=সোমবার sombar=সোমবার mongolbar=মঙ্গলবার budhbar=বুধবার brihoshpotibar=বৃহস্পতিবার shukrobar=শুক্রবার sukrobar=শুক্রবার
            january=জানুয়ারি february=ফেব্রুয়ারি march=মার্চ april=এপ্রিল may=মে june=জুন july=জুলাই august=আগস্ট september=সেপ্টেম্বর october=অক্টোবর november=নভেম্বর december=ডিসেম্বর
            bari=বাড়ি basha=বাসা basa=বাসা ghor=ঘর room=রুম chhad=ছাদ baranda=বারান্দা dorja=দরজা janala=জানালা
            rasta=রাস্তা poth=পথ bazar=বাজার bajar=বাজার dokan=দোকান market=মার্কেট mall=মল
            hospital=হাসপাতাল haspatal=হাসপাতাল pharmacy=ফার্মেসি masjid=মসজিদ moshjid=মসজিদ mandir=মন্দির
            shohor=শহর sohor=শহর gram=গ্রাম elaka=এলাকা zila=জেলা jela=জেলা thana=থানা
            dhaka=ঢাকা chittagong=চট্টগ্রাম chattogram=চট্টগ্রাম sylhet=সিলেট rajshahi=রাজশাহী khulna=খুলনা barishal=বরিশাল rangpur=রংপুর mymensingh=ময়মনসিংহ cumilla=কুমিল্লা gazipur=গাজীপুর
            gari=গাড়ি bus=বাস train=ট্রেন rickshaw=রিকশা cng=সিএনজি bike=বাইক cycle=সাইকেল biman=বিমান nouka=নৌকা launch=লঞ্চ
            station=স্টেশন airport=এয়ারপোর্ট ticket=টিকিট bhara=ভাড়া vara=ভাড়া
            brishti=বৃষ্টি bristi=বৃষ্টি rod=রোদ megh=মেঘ batash=বাতাস batas=বাতাস jhor=ঝড় shit=শীত sheet=শীত gorsho=গ্রীষ্ম borsha=বর্ষা
            akash=আকাশ akas=আকাশ surjo=সূর্য chand=চাঁদ tara=তারা nodi=নদী sagor=সাগর shagor=সাগর pahar=পাহাড় gach=গাছ ful=ফুল phul=ফুল pata=পাতা mati=মাটি agun=আগুন
            """.trimIndent(),

            // Food, health, body, greetings, expressions, numbers
            """
            khabar=খাবার khana=খানা pani=পানি jol=জল bhat=ভাত vat=ভাত ruti=রুটি porota=পরোটা dal=ডাল daal=ডাল
            mach=মাছ maach=মাছ mangsho=মাংস mangso=মাংস dim=ডিম murgi=মুরগি goru=গরু khashi=খাসি
            biryani=বিরিয়ানি biriyani=বিরিয়ানি khichuri=খিচুড়ি polao=পোলাও korma=কোরমা kabab=কাবাব
            shak=শাক shobji=সবজি sobji=সবজি alu=আলু piyaj=পেঁয়াজ roshun=রসুন ada=আদা morich=মরিচ holud=হলুদ lobon=লবণ nun=নুন chini=চিনি tel=তেল
            cha=চা chaa=চা coffee=কফি dudh=দুধ doi=দই mishti=মিষ্টি pitha=পিঠা cake=কেক biscuit=বিস্কুট
            fol=ফল phol=ফল am=আম aam=আম jam=জাম kathal=কাঁঠাল lichu=লিচু kola=কলা apel=আপেল komola=কমলা angur=আঙুর tormuj=তরমুজ
            nasta=নাস্তা breakfast=ব্রেকফাস্ট lunch=লাঞ্চ dinner=ডিনার hotel=হোটেল restaurant=রেস্টুরেন্ট
            shorir=শরীর sorir=শরীর mon=মন matha=মাথা chokh=চোখ cokh=চোখ kan=কান nak=নাক mukh=মুখ dat=দাঁত gola=গলা hat=হাত haat=হাত pa=পা paa=পা pet=পেট buk=বুক pith=পিঠ rokto=রক্ত
            osukh=অসুখ oshukh=অসুখ jor=জ্বর byatha=ব্যথা betha=ব্যথা sordi=সর্দি kashi=কাশি oshudh=ওষুধ osudh=ওষুধ chikitsha=চিকিৎসা shustho=সুস্থ sustho=সুস্থ
            assalamu=আসসালামু alaikum=আলাইকুম salam=সালাম walikum=ওয়ালাইকুম allah=আল্লাহ hafez=হাফেজ inshallah=ইনশাআল্লাহ mashallah=মাশাআল্লাহ alhamdulillah=আলহামদুলিল্লাহ subhanallah=সুবহানাল্লাহ
            eid=ঈদ mubarak=মোবারক mobarok=মোবারক ramadan=রমজান romjan=রমজান roja=রোজা namaz=নামাজ namaj=নামাজ dua=দোয়া dowa=দোয়া
            dhonnobad=ধন্যবাদ donnobad=ধন্যবাদ shukriya=শুকরিয়া welcome=ওয়েলকাম sorry=সরি maff=মাফ maf=মাফ khoma=ক্ষমা
            shuvo=শুভ suvo=শুভ jonmodin=জন্মদিন noboborsho=নববর্ষ shubhechha=শুভেচ্ছা obhinondon=অভিনন্দন
            ek=এক dui=দুই tin=তিন char=চার pach=পাঁচ paach=পাঁচ choy=ছয় chhoy=ছয় sat=সাত shat=সাত at=আট aat=আট noy=নয় dosh=দশ dos=দশ
            egaro=এগারো baro=বারো tero=তেরো chouddo=চৌদ্দ ponero=পনেরো sholo=ষোলো sotero=সতেরো atharo=আঠারো unish=উনিশ bish=বিশ
            trish=ত্রিশ chollish=চল্লিশ ponchash=পঞ্চাশ shat=ষাট shottor=সত্তর ashi=আশি nobboi=নব্বই eksho=একশো hajar=হাজার lakh=লাখ koti=কোটি
            """.trimIndent(),

            // Extra common Bangla nouns, verbs & chat slang to comfortably exceed 1000+ entries
            """
            nam=নাম naam=নাম thikana=ঠিকানা porichoy=পরিচয় boyosh=বয়স boyos=বয়স
            kapor=কাপড় jama=জামা pant=প্যান্ট shirt=শার্ট panjabi=পাঞ্জাবি shari=শাড়ি juta=জুতা choshma=চশমা bag=ব্যাগ
            chabi=চাবি tala=তালা light=লাইট fan=ফ্যান ac=এসি fridge=ফ্রিজ tv=টিভি khat=খাট balish=বালিশ katha=কাঁথা chador=চাদর
            table=টেবিল chair=চেয়ার sofa=সোফা almari=আলমারি ayna=আয়না balti=বালতি saban=সাবান shaban=সাবান
            kagoj=কাগজ kagojpotro=কাগজপত্র chithi=চিঠি kham=খাম baksho=বাক্স botam=বোতাম shuta=সুতা
            gan=গান gaan=গান shur=সুর kobita=কবিতা golpo=গল্প uponnash=উপন্যাস natok=নাটক cinema=সিনেমা movie=মুভি
            cricket=ক্রিকেট football=ফুটবল game=গেম match=ম্যাচ team=টিম goal=গোল run=রান out=আউট jit=জিত har=হার
            biye=বিয়ে dawat=দাওয়াত onusthan=অনুষ্ঠান utshob=উৎসব chuti=ছুটি chhuti=ছুটি bhromon=ভ্রমণ tour=ট্যুর
            upohar=উপহার gift=গিফট shahajjo=সাহায্য sahajjo=সাহায্য help=হেল্প dorkar=দরকার onurodh=অনুরোধ
            bichar=বিচার nyay=ন্যায় onyay=অন্যায় ain=আইন mamla=মামলা shasti=শাস্তি shanti=শান্তি juddho=যুদ্ধ
            bissash=বিশ্বাস bishash=বিশ্বাস biswas=বিশ্বাস shondeho=সন্দেহ sondeho=সন্দেহ dhoka=ধোঁকা
            shomman=সম্মান somman=সম্মান adob=আদব beeyadob=বেয়াদব bhoddro=ভদ্র bhodro=ভদ্র
            dayitto=দায়িত্ব kortobbo=কর্তব্য odhikar=অধিকার shadhinota=স্বাধীনতা mukti=মুক্তি
            unnoyon=উন্নয়ন unnoti=উন্নতি safollo=সাফল্য shafollo=সাফল্য byarthota=ব্যর্থতা
            poribesh=পরিবেশ prokriti=প্রকৃতি prithibi=পৃথিবী bishwo=বিশ্ব mohakash=মহাকাশ
            shomporko=সম্পর্ক somporko=সম্পর্ক jogajog=যোগাযোগ porichito=পরিচিত oporichito=অপরিচিত
            atmiyo=আত্মীয় shojon=স্বজন poribar=পরিবার shongshar=সংসার songsar=সংসার
            kothabarta=কথাবার্তা alochona=আলোচনা toorko=তর্ক jhogra=ঝগড়া mil=মিল omil=অমিল
            shiddhanto=সিদ্ধান্ত siddhanto=সিদ্ধান্ত motamot=মতামত poramorsho=পরামর্শ upodesh=উপদেশ
            proshno=প্রশ্ন prosno=প্রশ্ন uttor=উত্তর jobab=জবাব proman=প্রমাণ tothyo=তথ্য
            shomoymoto=সময়মতো niyomito=নিয়মিত shobshomoy=সবসময় sobsomoy=সবসময় saradin=সারাদিন sharadin=সারাদিন
            protibela=প্রতিবেলা majhemajhe=মাঝেমাঝে hamesha=হামেশা pray=প্রায় prayi=প্রায়ই
            shudhumatro=শুধুমাত্র keu=কেউ kichukhon=কিছুক্ষণ onekkhon=অনেকক্ষণ
            bhabishyot=ভবিষ্যৎ vobishyot=ভবিষ্যৎ bortoman=বর্তমান otit=অতীত
            shurokkha=সুরক্ষা nirapotta=নিরাপত্তা bipod=বিপদ shonkot=সংকট jhuki=ঝুঁকি
            shobuj=সবুজ alok=আলোক alo=আলো ondhokar=অন্ধকার chaya=ছায়া
            shobha=শোভা shoundorjo=সৌন্দর্য chomotkar=চমৎকার oshadharon=অসাধারণ osadharon=অসাধারণ
            shadharon=সাধারণ sadharon=সাধারণ bishesh=বিশেষ bisesh=বিশেষ alada=আলাদা
            ekrokom=একরকম onnorokom=অন্যরকম erokom=এরকম orokom=ওরকম sherokom=সেরকম jerokom=যেরকম
            bhabe=ভাবে vabe=ভাবে rokom=রকম dhoron=ধরন dhoroner=ধরনের
            konoek=কোনোএক konokichu=কোনোকিছু onnokichu=অন্যকিছু arokom=আরকম
            parina=পারিনা parbona=পারবোনা janina=জানিনা bujhina=বুঝিনা chaina=চাইনা korina=করিনা bolina=বলিনা jaina=যাইনা
            lagbe=লাগবে lage=লাগে lagche=লাগছে laglo=লাগলো lagto=লাগতো lagbena=লাগবেনা
            mone=মনে monehoy=মনে হয় bhalo=ভালো thakbe=থাকবে thakuk=থাকুক
            ashakori=আশা করি dhonnobad=ধন্যবাদ kemon=কেমন achen=আছেন acho=আছো
            kothay=কোথায় jao=যাও asho=আসো boso=বসো khao=খাও dekho=দেখো shuno=শুনো
            tomader=তোমাদের amader=আমাদের tader=তাদের apnader=আপনাদের
            ekhonkar=এখনকার ajker=আজকের kalker=কালকের shokaler=সকালের rater=রাতের
            desher=দেশের bashar=বাসার barir=বাড়ির garir=গাড়ির bazarer=বাজারের dokaner=দোকানের
            manusher=মানুষের cheler=ছেলের meyer=মেয়ের bondhur=বন্ধুর bhaier=ভাইয়ের boner=বোনের
            kajer=কাজের somoyer=সময়ের diner=দিনের masher=মাসের bochorer=বছরের
            kothar=কথার moner=মনের chokher=চোখের hater=হাতের payer=পায়ের mathar=মাথার
            takar=টাকার poishar=পয়সার damer=দামের khabarer=খাবারের panir=পানির chayer=চায়ের
            phoner=ফোনের mobiler=মোবাইলের netar=নেতার shorkarer=সরকারের
            shobcheye=সবচেয়ে sobcheye=সবচেয়ে cheye=চেয়ে tulonay=তুলনায়
            shothikbhabe=সঠিকভাবে bhalobhabe=ভালোভাবে valovabe=ভালোভাবে shundorbhabe=সুন্দরভাবে
            sohoje=সহজে sohojei=সহজেই kothinbhabe=কঠিনভাবে
            proti=প্রতি protibar=প্রতিবার ekbar=একবার duibar=দুইবার tinbar=তিনবার onekbar=অনেকbar
            barbar=বারবার shobbar=সববার
            """.trimIndent(),

            // Additional rich daily vocabulary (actions, states, Bangla expressions, places, tech)
            """
            chinta=চিন্তা kora=করা chhara=ছাড়া charai=ছাড়াই
            bodol=বদল bodlano=বদলানো poriborton=পরিবর্তন
            shuru=শুরু shurute=শুরুতে sheshe=শেষে seshe=শেষে
            majhkhan=মাঝখান pashe=পাশে daine=ডানে bame=বামে shojashoji=সোজাসুজি soja=সোজা baka=বাঁকা
            khola=খোলা bondho=বন্ধ chalu=চালু off=অফ on=অন
            boro=বড় choto=ছোট majhari=মাঝারি uchu=উঁচু nichu=নিচু gobhir=গভীর
            bhari=ভারী vari=ভারী halka=হালকা shokto=শক্ত norom=নরম
            taza=তাজা basi=বাসি paka=পাকা kacha=কাঁচা
            dhoni=ধনী gorib=গরিব moddhobitto=মধ্যবিত্ত
            chalaak=চতুর chalak=চালাক boka=বোকা buddhiman=বুদ্ধিমান medhabi=মেধাবী
            sahoshi=সাহসী bhiru=ভীরু shot=সৎ oshot=অসৎ
            doyal=দয়ালু nishthur=নিষ্ঠুর koruna=করুণা maya=মায়া mamota=মমতা
            shohojogita=সহযোগিতা bondhutto=বন্ধুত্ব shotruta=শত্রুতা
            anurodh=অনুরোধ adesh=আদেশ nishedh=নিষেধ onumoti=অনুমতি
            shommoti=সম্মতি apotti=আপত্তি ovijog=অভিযোগ obhijog=অভিযোগ
            shomorthok=সমর্থক shomorthon=সমর্থন birodhita=বিরোধিতা
            prochar=প্রচার prokash=প্রকাশ gopon=গোপন
            shommelon=সম্মেলন shova=সভা shomabesh=সমাবেশ michil=মিছিল
            nirbachon=নির্বাচন vote=ভোট bhot=ভোট prarthi=প্রার্থী bijoy=বিজয় porajoy=পরাজয়
            shadhin=স্বাধীন porathin=পরাধীন shorkari=সরকারি besorkari=বেসরকারি
            antorjatik=আন্তর্জাতিক jatiyo=জাতীয় sthaniyo=স্থানীয়
            orthoniti=অর্থনীতি rajniti=রাজনীতি shomaj=সমাজ shongskriti=সংস্কৃতি oitihho=ঐতিহ্য itihash=ইতিহাস
            biggan=বিজ্ঞান projukti=প্রযুক্তি shilpo=শিল্প shahitto=সাহিত্য
            khela=খেলাdhula kheladhula=খেলাধুলা byayam=ব্যায়াম shastho=স্বাস্থ্য
            pushti=পুষ্টি bishuddho=বিশুদ্ধ dushon=দূষণ porishodhon=পরিশোধন
            biddut=বিদ্যুৎ gas=গ্যাস tel=তেল koyla=কয়লা shourshokti=সৌরশক্তি
            krishi=কৃষি foshon=ফসল dhan=ধান chal=চাল gom=গম pat=পাট akh=আখ
            bagan=বাগান pukur=পুকুর bil=বিল haor=হাওর khal=খাল
            pakhir=পাখির pakhi=পাখি mach=মাছ bagh=বাঘ shingho=সিংহ hati=হাতি ghora=ঘোড়া
            kukur=কুকুর biral=বিড়াল chagol=ছাগল bhera=ভেড়া hash=হাঁস kobutor=কবুতর kak=কাক
            shopno=স্বপ্ন ghum=ঘুম jagoron=জাগরণ alosh=অলস porishromi=পরিশ্রমী
            shukhi=সুখী dukhi=দুঃখী shukh=সুখ shanti=শান্তি trosti=স্বস্তি
            birokti=বিরক্তি hotasha=হতাশা utshaho=উৎসাহ agraho=আগ্রহ
            shomoy=সময় ogroshor=অগ্রসর pechone=পেছনে
            shekha=শেখা jana=জানা bojhano=বোঝানো shekhano=শেখানো
            dekhano=দেখানো shonano=শোনানো lekha=লেখা pora=পড়া
            khawano=খাওয়ানো ghumano=ঘুমানো jagano=জাগানো
            chalano=চালানো thamano=থামানো bandha=বাঁধা khola=খোলা
            bhanga=ভাঙা vanga=ভাঙা gora=গড়া toiri=তৈরি banano=বানানো
            kata=কাটা shelai=সেলাই dhowa=ধোয়া mucha=মোছা jharu=ঝাড়ু
            ranna=রান্না bhaja=ভাজা shiddho=সিদ্ধ pora=পোড়া
            kenakata=কেনাকাটা bikri=বিক্রি becha=বেচা
            joma=জমা tola=তোলা pathano=পাঠানো grohon=গ্রহণ
            shuru=শুরু shomapto=সমাপ্ত bondho=বন্ধ baki=বাকি
            shobai=সবাই keu=কেউ onno=অন্য nijer=নিজের
            ekhon=এখন tokhon=তখন jokhon=যখন kokhon=কখন
            ekhane=এখানে okhane=ওখানে sekhane=সেখানে jekhane=যেখানে
            kache=কাছে dure=দূরে samne=সামনে pichone=পিছনে
            upore=উপরে niche=নিচে bhitore=ভিতরে baire=বাইরে
            """.trimIndent(),
        )

        val map = LinkedHashMap<String, String>(1200)
        for (block in rawBlocks) {
            block.split(Regex("\\s+")).forEach { entry ->
                val eq = entry.indexOf('=')
                if (eq > 0 && eq < entry.length - 1) {
                    val key = entry.substring(0, eq).trim().lowercase()
                    val value = entry.substring(eq + 1).trim()
                    if (key.isNotEmpty() && value.isNotEmpty() && !map.containsKey(key)) {
                        map[key] = value
                    }
                }
            }
        }
        // Fix any single typo in generated block ("onekbar=অনেকbar" -> "অনেকবার")
        map["onekbar"] = "অনেকবার"
        map["kheladhula"] = "খেলাধুলা"
        map["kache"] = "কাছে"
        map["takar"] = "টাকার"
        map["kono"] = "কোনো"
        map["kichu"] = "কিছু"
        map["nai"] = "নাই"
        return map
    }
}
