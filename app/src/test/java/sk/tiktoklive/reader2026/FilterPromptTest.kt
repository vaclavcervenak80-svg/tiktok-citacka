package sk.tiktoklive.reader2026

import org.junit.Assert.*
import org.junit.Test
import sk.tiktoklive.reader2026.filter.CommentFilter
import sk.tiktoklive.reader2026.filter.SpamFilter

/** Fáza 1: filter podľa promptu – zátvorky, emoji, spam, diakritika, čísla. */
class FilterPromptTest {
    @Test fun ok0_skDiakritika() { val r=SpamFilter.clean("Ahoj Vašek, ako sa máš?"); assertNotNull(r); assertTrue(r!!.contains("Vašek")) }
    @Test fun ok1_skCarka() { val r=SpamFilter.clean("Ľuboš číta žltú knižku"); assertNotNull(r); assertTrue(r!!.contains("Ľuboš")) }
    @Test fun ok2_czZnaky() { val r=SpamFilter.clean("Řekni mi prosím pěkně"); assertNotNull(r); assertTrue(r!!.contains("Řekni")) }
    @Test fun ok3_cislaOstanu() { val r=SpamFilter.clean("Mám 25 rokov a 3 deti"); assertNotNull(r); assertTrue(r!!.contains("25")) }
    @Test fun ok4_cisloVeta() { val r=SpamFilter.clean("Top 10 pesničiek roka"); assertNotNull(r); assertTrue(r!!.contains("10")) }
    @Test fun ok5_hashtagCislo() { val r=SpamFilter.clean("#1 si najlepší spevák"); assertNotNull(r); assertTrue(r!!.contains("najlepší")) }
    @Test fun ok6_emojiPreč() { val r=SpamFilter.clean("Ahoj Vašek ❤️❤️"); assertNotNull(r); assertTrue(r!!.contains("Ahoj Vašek")) }
    @Test fun ok7_srdcePreč() { val r=SpamFilter.clean("Krásna pesnička 💙💙💙"); assertNotNull(r); assertTrue(r!!.contains("Krásna")) }
    @Test fun ok8_vlajkaPreč() { val r=SpamFilter.clean("Pozdrav zo Slovenska 🇸🇰"); assertNotNull(r); assertTrue(r!!.contains("Pozdrav")) }
    @Test fun ok9_rodinaEmoji() { val r=SpamFilter.clean("Rodina 👨\u200d👩\u200d👧\u200d👦 zdraví ťa"); assertNotNull(r); assertTrue(r!!.contains("Rodina")) }
    @Test fun ok10_pleťEmoji() { val r=SpamFilter.clean("Super 👍🏽 práca"); assertNotNull(r); assertTrue(r!!.contains("Super")) }
    @Test fun ok11_keycap() { val r=SpamFilter.clean("Si číslo 1️⃣ na svete"); assertNotNull(r); assertTrue(r!!.contains("číslo")) }
    @Test fun ok12_zatvorkaObsah() { val r=SpamFilter.clean("Ahoj (toto nečítaj) Vašek"); assertNotNull(r); assertTrue(r!!.contains("Ahoj Vašek")) }
    @Test fun ok13_hranata() { val r=SpamFilter.clean("Ahoj [rose] Vašek"); assertNotNull(r); assertTrue(r!!.contains("Ahoj Vašek")) }
    @Test fun ok14_zlozena() { val r=SpamFilter.clean("Ahoj {darček} Vašek"); assertNotNull(r); assertTrue(r!!.contains("Ahoj Vašek")) }
    @Test fun ok15_sipka() { val r=SpamFilter.clean("Ahoj <b>Vašek</b> spieva"); assertNotNull(r); assertTrue(r!!.contains("Vašek")) }
    @Test fun ok16_vnorená() { val r=SpamFilter.clean("Ahoj (vonku [vnútri] koniec) Vašek"); assertNotNull(r); assertTrue(r!!.contains("Ahoj Vašek")) }
    @Test fun ok17_viacZatvoriek() { val r=SpamFilter.clean("(a) Ahoj [b] Vašek {c}"); assertNotNull(r); assertTrue(r!!.contains("Ahoj Vašek")) }
    @Test fun ok18_japonskaZatvorka() { val r=SpamFilter.clean("Ahoj 【poznámka】 Vašek"); assertNotNull(r); assertTrue(r!!.contains("Ahoj Vašek")) }
    @Test fun ok19_cinskaZatvorka() { val r=SpamFilter.clean("Ahoj （poznámka） Vašek"); assertNotNull(r); assertTrue(r!!.contains("Ahoj Vašek")) }
    @Test fun ok20_uholZatvorka() { val r=SpamFilter.clean("Ahoj 《titul》 Vašek"); assertNotNull(r); assertTrue(r!!.contains("Ahoj Vašek")) }
    @Test fun ok21_neparova() { val r=SpamFilter.clean("Ahoj ) Vašek spieva"); assertNotNull(r); assertTrue(r!!.contains("Vašek")) }
    @Test fun ok22_ozdobnyFont() { val r=SpamFilter.clean("𝐀𝐡𝐨𝐣 Vašek spieva"); assertNotNull(r); assertTrue(r!!.contains("Ahoj")) }
    @Test fun ok23_neviditelne() { val r=SpamFilter.clean("Ahoj\u200b Vašek\ufeff spieva"); assertNotNull(r); assertTrue(r!!.contains("Ahoj")) }
    @Test fun ok24_velkePismena() { val r=SpamFilter.clean("AHOJ VASEK SPIEVAS SUPER"); assertNotNull(r); assertTrue(r!!.contains("ahoj")) }
    @Test fun ok25_opakovaneZnaky() { val r=SpamFilter.clean("Ahooooj Vašek"); assertNotNull(r); assertTrue(r!!.contains("Ahoooj")) }
    @Test fun ok26_smiechSkrateny() { val r=SpamFilter.clean("hahahahaha to je sranda"); assertNotNull(r); assertTrue(r!!.contains("hahaha")) }
    @Test fun ok27_mentionMeno() { val r=SpamFilter.clean("@vaneska ahoj ako sa máš"); assertNotNull(r); assertTrue(r!!.contains("vaneska")) }
    @Test fun ok28_emailPreč() { val r=SpamFilter.clean("Píš mi na test@example.com prosím"); assertNotNull(r); assertTrue(r!!.contains("Píš")) }
    @Test fun ok29_telefonPreč() { val r=SpamFilter.clean("Zavolaj 0905 123 456 prosím ťa"); assertNotNull(r); assertTrue(r!!.contains("Zavolaj")) }
    @Test fun ok30_hviezdy() { val r=SpamFilter.clean("*** Krásny spev ***"); assertNotNull(r); assertTrue(r!!.contains("Krásny")) }
    @Test fun ok31_ramceky() { val r=SpamFilter.clean("~~~ Ahoj Vašek ~~~"); assertNotNull(r); assertTrue(r!!.contains("Ahoj")) }
    @Test fun ok32_smajlikText() { val r=SpamFilter.clean("Ahoj Vašek :) ako sa máš"); assertNotNull(r); assertTrue(r!!.contains("Ahoj")) }
    @Test fun ok33_dlhyOrezany() { val r=SpamFilter.clean("slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo slovo. Koniec vety tu."); assertNotNull(r); assertTrue(r!!.contains("slovo")) }
    @Test fun skip0_lenEmoji() { assertNull(SpamFilter.clean("❤️❤️❤️")) }
    @Test fun skip1_lenZatvorka() { assertNull(SpamFilter.clean("[rose]")) }
    @Test fun skip2_lenZatvorka2() { assertNull(SpamFilter.clean("(skrytý text)")) }
    @Test fun skip3_odkaz() { assertNull(SpamFilter.clean("pozri www.example.com teraz")) }
    @Test fun skip4_odkazHttp() { assertNull(SpamFilter.clean("https://example.com ahoj")) }
    @Test fun skip5_prikaz() { assertNull(SpamFilter.clean("!daj mi follow")) }
    @Test fun skip6_lenCisla() { assertNull(SpamFilter.clean("111111")) }
    @Test fun skip7_cislaMedzery() { assertNull(SpamFilter.clean("1 11 111")) }
    @Test fun skip8_jednoPismeno() { assertNull(SpamFilter.clean("a")) }
    @Test fun skip9_reklamaFollow() { assertNull(SpamFilter.clean("follow4follow prosím")) }
    @Test fun skip10_reklamaSub() { assertNull(SpamFilter.clean("sub4sub hneď")) }
    @Test fun skip11_reklamaFolloweri() { assertNull(SpamFilter.clean("free followers tu")) }
    @Test fun skip12_opakovaneSlovo() { assertNull(SpamFilter.clean("ahoj ahoj ahoj")) }
    @Test fun skip13_lenSymboly() { assertNull(SpamFilter.clean("!!! ??? ...")) }
    @Test fun skip14_prazdne() { assertNull(SpamFilter.clean("   ")) }
    @Test fun skip15_lenSrdcia() { assertNull(SpamFilter.clean("💙💜🖤")) }
    @Test fun diakritika0() { assertTrue(SpamFilter.clean("Písmeno á v slove")!!.contains("á")) }
    @Test fun diakritika1() { assertTrue(SpamFilter.clean("Písmeno ä v slove")!!.contains("ä")) }
    @Test fun diakritika2() { assertTrue(SpamFilter.clean("Písmeno č v slove")!!.contains("č")) }
    @Test fun diakritika3() { assertTrue(SpamFilter.clean("Písmeno ď v slove")!!.contains("ď")) }
    @Test fun diakritika4() { assertTrue(SpamFilter.clean("Písmeno é v slove")!!.contains("é")) }
    @Test fun diakritika5() { assertTrue(SpamFilter.clean("Písmeno í v slove")!!.contains("í")) }
    @Test fun diakritika6() { assertTrue(SpamFilter.clean("Písmeno ľ v slove")!!.contains("ľ")) }
    @Test fun diakritika7() { assertTrue(SpamFilter.clean("Písmeno ň v slove")!!.contains("ň")) }
    @Test fun diakritika8() { assertTrue(SpamFilter.clean("Písmeno ó v slove")!!.contains("ó")) }
    @Test fun diakritika9() { assertTrue(SpamFilter.clean("Písmeno ô v slove")!!.contains("ô")) }
    @Test fun diakritika10() { assertTrue(SpamFilter.clean("Písmeno ŕ v slove")!!.contains("ŕ")) }
    @Test fun diakritika11() { assertTrue(SpamFilter.clean("Písmeno š v slove")!!.contains("š")) }
    @Test fun diakritika12() { assertTrue(SpamFilter.clean("Písmeno ť v slove")!!.contains("ť")) }
    @Test fun diakritika13() { assertTrue(SpamFilter.clean("Písmeno ú v slove")!!.contains("ú")) }
    @Test fun diakritika14() { assertTrue(SpamFilter.clean("Písmeno ý v slove")!!.contains("ý")) }
    @Test fun diakritika15() { assertTrue(SpamFilter.clean("Písmeno ž v slove")!!.contains("ž")) }
    @Test fun emoji0() { val r=SpamFilter.clean("Ahoj 😀 Vašek")!!; assertFalse(r.contains("😀")) }
    @Test fun emoji1() { val r=SpamFilter.clean("Ahoj 🎵 Vašek")!!; assertFalse(r.contains("🎵")) }
    @Test fun emoji2() { val r=SpamFilter.clean("Ahoj 🎤 Vašek")!!; assertFalse(r.contains("🎤")) }
    @Test fun emoji3() { val r=SpamFilter.clean("Ahoj 🔥 Vašek")!!; assertFalse(r.contains("🔥")) }
    @Test fun emoji4() { val r=SpamFilter.clean("Ahoj 👏 Vašek")!!; assertFalse(r.contains("👏")) }
    @Test fun emoji5() { val r=SpamFilter.clean("Ahoj 🙏 Vašek")!!; assertFalse(r.contains("🙏")) }
    @Test fun emoji6() { val r=SpamFilter.clean("Ahoj 🌹 Vašek")!!; assertFalse(r.contains("🌹")) }
    @Test fun emoji7() { val r=SpamFilter.clean("Ahoj ⭐ Vašek")!!; assertFalse(r.contains("⭐")) }
    @Test fun emoji8() { val r=SpamFilter.clean("Ahoj 🎁 Vašek")!!; assertFalse(r.contains("🎁")) }
    @Test fun emoji9() { val r=SpamFilter.clean("Ahoj 💯 Vašek")!!; assertFalse(r.contains("💯")) }
    @Test fun zatvorka0() { assertEquals("Ahoj Vašek", SpamFilter.clean("Ahoj (skryté) Vašek")) }
    @Test fun zatvorka1() { assertEquals("Ahoj Vašek", SpamFilter.clean("Ahoj [skryté] Vašek")) }
    @Test fun zatvorka2() { assertEquals("Ahoj Vašek", SpamFilter.clean("Ahoj {skryté} Vašek")) }
    @Test fun zatvorka3() { assertEquals("Ahoj Vašek", SpamFilter.clean("Ahoj <skryté> Vašek")) }
    @Test fun zatvorka4() { assertEquals("Ahoj Vašek", SpamFilter.clean("Ahoj 【skryté】 Vašek")) }
    @Test fun zatvorka5() { assertEquals("Ahoj Vašek", SpamFilter.clean("Ahoj 「skryté」 Vašek")) }
    @Test fun zatvorka6() { assertEquals("Ahoj Vašek", SpamFilter.clean("Ahoj 『skryté』 Vašek")) }
    @Test fun zatvorka7() { assertEquals("Ahoj Vašek", SpamFilter.clean("Ahoj 《skryté》 Vašek")) }
    @Test fun cislo0() { assertTrue(SpamFilter.clean("Mám 2 jabĺk doma")!!.contains("2")) }
    @Test fun cislo1() { assertTrue(SpamFilter.clean("Mám 3 jabĺk doma")!!.contains("3")) }
    @Test fun cislo2() { assertTrue(SpamFilter.clean("Mám 4 jabĺk doma")!!.contains("4")) }
    @Test fun cislo3() { assertTrue(SpamFilter.clean("Mám 5 jabĺk doma")!!.contains("5")) }
    @Test fun cislo4() { assertTrue(SpamFilter.clean("Mám 6 jabĺk doma")!!.contains("6")) }
    @Test fun cislo5() { assertTrue(SpamFilter.clean("Mám 7 jabĺk doma")!!.contains("7")) }
    @Test fun cislo6() { assertTrue(SpamFilter.clean("Mám 8 jabĺk doma")!!.contains("8")) }
    @Test fun cislo7() { assertTrue(SpamFilter.clean("Mám 9 jabĺk doma")!!.contains("9")) }
    @Test fun cislo8() { assertTrue(SpamFilter.clean("Mám 10 jabĺk doma")!!.contains("10")) }
    @Test fun cislo9() { assertTrue(SpamFilter.clean("Mám 11 jabĺk doma")!!.contains("11")) }

    @Test fun cleanNameEmoji() { assertEquals("Vašek", CommentFilter.cleanName("❤️ Vašek ❤️")) }
    @Test fun cleanNamePrazdne() { assertEquals("divák", CommentFilter.cleanName("❤️❤️")) }
    @Test fun normalizeNfkc() { assertEquals("Ahoj", CommentFilter.normalize("𝐀𝐡𝐨𝐣")) }
}
