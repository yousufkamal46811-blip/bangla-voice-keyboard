package com.iqoo.banglaime

import com.iqoo.banglaime.phonetic.BanglaPhoneticEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BanglaPhoneticEngineTest {

    @Test
    fun `transliterate common Bangla words and phrases`() {
        assertEquals("আমি বাংলা ভালোবাসা", BanglaPhoneticEngine.transliterate("ami bangla bhalobasha"))
        assertEquals("তুমি কেমন আছো", BanglaPhoneticEngine.transliterate("tumi kemon acho"))
        assertEquals("ঢাকা বাংলাদেশ", BanglaPhoneticEngine.transliterate("dhaka bangladesh"))
    }

    @Test
    fun `transliterate digits punctuation and currency`() {
        assertEquals("১২৩৪৫৬৭৮৯০", BanglaPhoneticEngine.transliterate("1234567890"))
        assertEquals("আমি।", BanglaPhoneticEngine.transliterate("ami."))
        assertEquals("৫০০৳", BanglaPhoneticEngine.transliterate("500$"))
    }

    @Test
    fun `transliterate conjuncts ref ya-fala ba-fala and ra-fala`() {
        assertEquals("কথা", BanglaPhoneticEngine.transliterate("kotha"))
        assertEquals("কর্ম", BanglaPhoneticEngine.transliterate("kormo"))
        assertEquals("প্রথম", BanglaPhoneticEngine.transliterate("prothom"))
        assertEquals("স্বাধীন", BanglaPhoneticEngine.transliterate("swadheen"))
        assertEquals("বিশ্বাস", BanglaPhoneticEngine.transliterate("bishwas"))
        assertEquals("সত্য", BanglaPhoneticEngine.transliterate("sotyo"))
        assertEquals("কৃষি", BanglaPhoneticEngine.transliterate("krriShi"))
        val suggestions = BanglaPhoneticEngine.suggest("dhaka")
        assertTrue(suggestions.contains("ঢাকা"))
    }
}
