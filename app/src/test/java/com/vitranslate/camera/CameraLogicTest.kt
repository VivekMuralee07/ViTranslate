package com.vitranslate.camera

import com.vitranslate.core.Language
import com.vitranslate.online.VisionClient
import com.vitranslate.ui.camera.CameraState
import com.vitranslate.ui.camera.OverlayItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class GeometryTest {
    @Test fun tiltedLineKeepsItsTilt() {
        // A line 100 wide and 20 tall, turned 10 degrees about (0, 0).
        val a = Math.toRadians(10.0)
        fun turn(x: Float, y: Float) = listOf((x * Math.cos(a) - y * Math.sin(a)).toFloat(), (x * Math.sin(a) + y * Math.cos(a)).toFloat())
        val corners = turn(0f, 0f) + turn(100f, 0f) + turn(100f, 20f) + turn(0f, 20f)
        val p = Placement.around(listOf(SeenLine("Exit", corners)))
        assertEquals(10f, p.angle, 0.01f)
        assertEquals(100f, p.width, 0.01f)
        assertEquals(20f, p.height, 0.01f)
    }

    @Test fun cornersFromTheSensorOnlyGiveTheTilt() {
        // Phone upright: the sensor's picture is turned a quarter, so a level sign's top edge
        // reads as 90 degrees. The translation must still fill the screen box, level.
        val level = Placement.around(listOf(SeenLine.tilted("前座請繫安全帶", 100f, 900f, 700f, 980f, 90f)))
        assertEquals(0f, level.angle, 0.01f)
        assertEquals(600f, level.width, 0.01f)
        assertEquals(80f, level.height, 0.01f)
        assertEquals(400f, level.cx, 0.01f)
        assertEquals(940f, level.cy, 0.01f)
        // A sign tilted 5 degrees, seen through the same quarter turn.
        val tilted = Placement.around(listOf(SeenLine.tilted("Exit", 0f, 0f, 200f, 40f, 95f)))
        assertEquals(5f, tilted.angle, 0.01f)
        assertTrue(tilted.width in 180f..200f)
        assertTrue(tilted.height in 15f..40f)
        assertEquals(100f, tilted.cx, 0.01f)
    }

    @Test fun aMenuIsTranslatedLineByLineAndAParagraphWhole() {
        val menu = SeenBlock(
            listOf(
                SeenLine.box("滷肉飯 35元", 0f, 0f, 200f, 30f),
                SeenLine.box("牛肉麵 120元", 0f, 40f, 200f, 70f),
            )
        )
        val pieces = Layout.pieces(menu, joinNoSpaces = true)
        assertEquals(listOf("滷肉飯 35元", "牛肉麵 120元"), pieces.map { it.text })
        assertEquals(55f, pieces[1].placement.cy, 0.01f)

        val notice = SeenBlock(
            listOf(
                SeenLine.box("Please keep this door closed", 0f, 0f, 300f, 20f),
                SeenLine.box("at all times, thank you.", 0f, 24f, 300f, 44f),
            )
        )
        val one = Layout.pieces(notice, joinNoSpaces = false).single()
        assertEquals("Please keep this door closed at all times, thank you.", one.text)
        assertEquals(44f, one.placement.height, 0.01f)
    }

    @Test fun shortStandaloneLinesAreAList() {
        assertTrue(Layout.looksLikeList(listOf("Arrivals", "Departures", "Baggage"), noSpaces = false))
        assertFalse(Layout.looksLikeList(listOf("Keep left", "when using"), noSpaces = false))
        assertFalse(Layout.looksLikeList(listOf("Only one line"), noSpaces = false))
    }

    @Test fun fitGoesThereAndBack() {
        val fit = Fit.contain(4000, 3000, 1080, 2400)
        assertEquals(0.27f, fit.scale, 0.001f)
        assertEquals(0f, fit.dx, 0.01f)
        val p = Placement(2000f, 1500f, 400f, 100f, 5f)
        val back = fit.toImage(fit.toView(p))
        assertEquals(p.cx, back.cx, 0.1f)
        assertEquals(p.width, back.width, 0.1f)
        assertEquals(1200f, fit.toView(p).cy, 0.5f)
    }
}

class TrackerTest {
    private fun piece(text: String, x: Float, y: Float) =
        TextPiece(text, Placement(x, y, 100f, 20f, 0f), listOf(text))

    @Test fun samTextKeepsItsIdAndGlides() {
        val t = Tracker(graceMs = 500, ease = 0.5f)
        val first = t.update(listOf(piece("Exit", 100f, 100f)), now = 0).single()
        val second = t.update(listOf(piece("Exit", 110f, 104f)), now = 100).single()
        assertEquals(first.id, second.id)
        assertEquals(105f, second.placement.cx, 0.01f)
    }

    @Test fun aSlightlyDifferentReadingInTheSamePlaceIsTheSamePiece() {
        val t = Tracker()
        val first = t.update(listOf(piece("Platfonn 3", 100f, 100f)), now = 0).single()
        val second = t.update(listOf(piece("Platform 3", 102f, 100f)), now = 100).single()
        assertEquals(first.id, second.id)
        assertEquals("platform 3", second.key)
    }

    @Test fun missedTextStaysAMomentThenGoes() {
        val t = Tracker(graceMs = 500)
        t.update(listOf(piece("Exit", 100f, 100f), piece("Toilets", 100f, 300f)), now = 0)
        assertEquals(2, t.update(listOf(piece("Exit", 100f, 100f)), now = 300).size)
        assertEquals(1, t.update(listOf(piece("Exit", 100f, 100f)), now = 800).size)
    }

    @Test fun aNewSignFarAwayJumpsInsteadOfSliding() {
        val t = Tracker(ease = 0.5f)
        t.update(listOf(piece("Exit", 100f, 100f)), now = 0)
        assertEquals(400f, t.update(listOf(piece("Exit", 400f, 100f)), now = 50).single().placement.cx, 0.01f)
    }
}

class SignColorsTest {
    private val red = 0xFFC62828.toInt()
    private val white = 0xFFFFFFFF.toInt()

    @Test fun readsARedSignWithWhiteLetters() {
        val w = 200; val h = 100
        val px = IntArray(w * h) { red }
        // White "letters": vertical strokes across the middle of the text box.
        for (y in 40 until 60) for (x in 60 until 140) if ((x / 6) % 2 == 0) px[y * w + x] = white
        val c = SignColors.estimate(px, w, h, Placement(100f, 50f, 80f, 20f, 0f))
        assertEquals(red, c.background)
        assertEquals(white, c.text)
    }

    @Test fun lettersTooCloseToTheBackgroundBecomeBlackOrWhite() {
        val w = 100; val h = 100
        val px = IntArray(w * h) { 0xFF202020.toInt() }
        val c = SignColors.estimate(px, w, h, Placement(50f, 50f, 40f, 20f, 0f))
        assertEquals(white, c.text)
        assertTrue(SignColors.contrast(c.text, c.background) > 4.5)
    }
}

class PricesTest {
    private fun find(text: String, language: Language? = null) = Prices.find(text, language).map { it.currency to it.amount }

    @Test fun readsPricesWithTheirMarks() {
        assertEquals(listOf("TWD" to 120.0), find("牛肉麵 NT$120"))
        assertEquals(listOf("TWD" to 35.0), find("滷肉飯 35元", Language.MANDARIN_TAIWAN))
        assertEquals(listOf("JPY" to 1200.0), find("ラーメン 1,200円"))
        assertEquals(listOf("JPY" to 980.0), find("¥980", Language.JAPANESE))
        assertEquals(listOf("EUR" to 4.5), find("Café 4,50 €"))
        assertEquals(listOf("KRW" to 9000.0), find("비빔밥 9,000원"))
        assertEquals(listOf("INR" to 250.0), find("Thali Rs. 250"))
        assertEquals(listOf("THB" to 60.0), find("ข้าวผัด 60 บาท"))
        assertEquals(listOf("USD" to 4.5, "USD" to 12.0), find("Coffee $4.50, Lunch $12"))
    }

    @Test fun aBareDollarSignIsTaiwanDollarsOnATaiwanSign() {
        assertEquals(listOf("TWD" to 60.0), find("珍珠奶茶 $60", Language.MANDARIN_TAIWAN))
    }

    @Test fun ignoresNumbersWithoutAMark() {
        assertTrue(find("Platform 3, open 10:00-22:00").isEmpty())
    }

    @Test fun parsesGroupingAndDecimals() {
        assertEquals(1200.0, Prices.parse("1.200")!!, 0.0)
        assertEquals(4.5, Prices.parse("4,50")!!, 0.0)
        assertEquals(1234567.0, Prices.parse("1,234,567")!!, 0.0)
    }

    @Test fun convertsIntoTheHomeCurrency() {
        val rates = ExchangeRates(mapOf("USD" to 1.0, "TWD" to 32.0, "INR" to 84.0), 0, live = true)
        val notes = rates.notes(Prices.find("NT$120", null), Money.INR)
        assertEquals(listOf("NT$120 ≈ ₹315"), notes)
        assertTrue(rates.notes(Prices.find("₹500", null), Money.INR).isEmpty())
        assertEquals("$4.50", Money.USD.format(4.5))
        assertEquals("$1,250", Money.USD.format(1250.0))
    }

    @Test fun homeCurrencyFollowsThePhone() {
        assertEquals(Money.INR, Money.home(Locale.forLanguageTag("en-IN"), Language.ENGLISH))
        assertEquals(Money.INR, Money.home(Locale.ENGLISH, Language.HINDI))
    }

    @Test fun readsTheRatesFeed() {
        val body = """{"result":"success","time_last_update_unix":1766620800,"rates":{"USD":1,"INR":89.9,"TWD":31.2,"XYZ":5}}"""
        val r = RatesRepository.parse(body, now = 0)!!
        assertEquals(89.9, r.perUsd["INR"]!!, 0.0)
        assertFalse("XYZ" in r.perUsd)
        assertEquals(1766620800000L, r.asOf)
        assertNull(RatesRepository.parse("""{"result":"error"}""", 0))
    }
}

class ScriptGuessTest {
    @Test fun scriptSettlesMostLanguages() {
        assertEquals(Language.MANDARIN_TAIWAN, ScriptGuess.fromScript("出口 Exit", Language.ENGLISH))
        assertEquals(Language.JAPANESE, ScriptGuess.fromScript("出口 でぐち", Language.MANDARIN_TAIWAN))
        assertEquals(Language.JAPANESE, ScriptGuess.fromScript("出口", Language.JAPANESE))
        assertEquals(Language.KOREAN, ScriptGuess.fromScript("출구", Language.ENGLISH))
        assertEquals(Language.HINDI, ScriptGuess.fromScript("निकास", Language.ENGLISH))
        assertNull(ScriptGuess.fromScript("Exit", Language.MANDARIN_TAIWAN))
        // One stray character in a long English line stays English.
        assertNull(ScriptGuess.fromScript("Welcome to the Taipei 101 observatory 景", Language.ENGLISH))
    }

    @Test fun shortLatinTextIsTakenAsTheTripLanguageIfLatin() {
        assertEquals(Language.SPANISH, ScriptGuess.latinFallback(Language.SPANISH))
        assertEquals(Language.ENGLISH, ScriptGuess.latinFallback(Language.JAPANESE))
        assertEquals(Language.MANDARIN_TAIWAN, ScriptGuess.fromIdentifier("zh-Hant"))
        assertNull(ScriptGuess.fromIdentifier("pt"))
    }
}

class VisionClientTest {
    @Test fun relayAddressBecomesHttps() {
        assertEquals("https://relay.example.com/v1/image", VisionClient.endpoint("wss://relay.example.com/v1/translate", "image"))
        assertEquals("https://relay.example.com/v1/explain", VisionClient.endpoint("relay.example.com/", "explain"))
        assertEquals("http://10.0.2.2:8080/v1/image", VisionClient.endpoint("ws://10.0.2.2:8080", "image"))
    }

    @Test fun parsesBlocks() {
        val b = VisionClient.parseBlocks("""{"blocks":[{"text":"出口","translation":"Exit","language":"zh-TW","box":[1,2,3,4]},{"text":"x","box":[1]}]}""").single()
        assertEquals("Exit", b.translation)
        assertEquals(listOf(1, 2, 3, 4), b.box)
    }
}

class ScanItemTest {
    @Test fun roundTripsThroughJson() {
        val items = listOf(
            ScanItem(Placement(10f, 20f, 30f, 40f, 3f), "出口", "Exit", Language.MANDARIN_TAIWAN, SignColors(0xFF1E7A4C.toInt(), -1), emptyList()),
            ScanItem(Placement(1f, 2f, 3f, 4f, 0f), "Coffee $4", "Coffee $4", Language.ENGLISH, null, listOf("$4.00 ≈ ₹350")),
        )
        assertEquals(items, ScanItem.fromJson(ScanItem.toJson(items)))
    }

    @Test fun readingOrderIsRowsThenLeftToRight() {
        fun item(id: Long, x: Float, y: Float) = OverlayItem(id, Placement(x, y, 80f, 20f, 0f), "t$id", Language.ENGLISH, "T$id")
        val s = CameraState(from = Language.ENGLISH, to = Language.HINDI, items = listOf(item(1, 300f, 102f), item(2, 100f, 100f), item(3, 100f, 200f)))
        assertEquals(listOf(2L, 1L, 3L), s.readingOrder.map { it.id })
        assertNotEquals(0, s.readingOrder.size)
    }
}

class SignGlossaryTest {
    private val zh = com.vitranslate.core.Language.MANDARIN_TAIWAN
    private val en = com.vitranslate.core.Language.ENGLISH

    @Test fun stationsAndBoardWordsUseTheirRealNames() {
        assertEquals("Badu", SignGlossary.lookup("八堵", zh, en))
        assertEquals("Local", SignGlossary.lookup("區 間", zh, en))
        assertEquals("Bound for Badu", SignGlossary.lookup("開往八堵", zh, en))
        assertEquals("Via Pingxi", SignGlossary.lookup("經平溪", zh, en))
        assertEquals("Platform 2B", SignGlossary.lookup("2B月台", zh, en))
        assertEquals("Houtong, Badouzi", SignGlossary.lookup("猴硐、八斗子", zh, en))
        assertEquals(null, SignGlossary.lookup("今天天氣很好", zh, en))
        assertEquals(null, SignGlossary.lookup("八堵", zh, com.vitranslate.core.Language.HINDI))
    }

    @Test fun aBilingualSignShowsItsOwnEnglish() {
        assertEquals("The Next Train", SignGlossary.lookup("最近發車時間 The Next Train", zh, en))
        assertEquals("Northbound", SignGlossary.bilingual("北上 Northbound"))
        assertEquals(null, SignGlossary.bilingual("4826 實際開車時間"))
        assertEquals(null, SignGlossary.bilingual("Platform 1"))
    }

    @Test fun aSharpPictureMapsOntoTheScreenLikeThePreview() {
        // 3000x4000 picture behind a 1080x2400 preview drawn to fill and centred.
        val fit = Fit.cover(3000, 4000, 1080, 2400)
        assertEquals(0.6f, fit.scale, 0.0001f)
        assertEquals((1080 - 1800) / 2f, fit.dx, 0.01f)
        assertEquals(0f, fit.dy, 0.01f)
    }
}

class TableTest {
    private fun w(t: String, l: Float, r: Float) = Cells.Word(t, l, 0f, r, 20f)

    @Test fun aRowAcrossColumnsIsSplitIntoCells() {
        val row = listOf(w("瑞芳", 0f, 40f), w("06:13", 80f, 130f), w("06:26", 160f, 210f), w("猴", 260f, 280f), w("硐", 281f, 300f))
        val cells = Cells.split(row)
        assertEquals(listOf("瑞芳", "06:13", "06:26", "猴硐"), cells.map { Cells.join(it) })
        // Words of one phrase stay together.
        assertEquals(1, Cells.split(listOf(w("Next", 0f, 40f), w("train", 46f, 90f))).size)
        assertEquals("Next train", Cells.join(listOf(w("Next", 0f, 40f), w("train", 46f, 90f))))
        // A spaced-out heading stays one piece.
        assertEquals(1, Cells.split(listOf(w("出", 0f, 20f), w("口", 60f, 80f))).size)
    }

    @Test fun tableRowsAreNotTakenForAParagraph() {
        val rows = SeenBlock(
            listOf(
                SeenLine.box("平溪線 區間車 時刻表 八堵 瑞芳", 0f, 0f, 300f, 20f),
                SeenLine.box("05:07 05:14 05:20", 0f, 24f, 300f, 44f),
            )
        )
        assertEquals(2, Layout.pieces(rows, joinNoSpaces = true).size)
    }

    @Test fun routesAndListsOfStations() {
        val zh = com.vitranslate.core.Language.MANDARIN_TAIWAN
        val en = com.vitranslate.core.Language.ENGLISH
        assertEquals("Badouzi–Jingtong", SignGlossary.lookup("八斗子一菁桐", zh, en))
        assertEquals("Pingxi / Shen'ao Line", SignGlossary.lookup("平溪/深澳線", zh, en))
        assertEquals("Houtong, Badouzi", SignGlossary.lookup("猴硐、八斗子", zh, en))
    }
}

class MisreadTest {
    private val zh = com.vitranslate.core.Language.MANDARIN_TAIWAN
    private val en = com.vitranslate.core.Language.ENGLISH

    @Test fun stationNamesSurviveTheReadersSlips() {
        assertEquals("Badouzi–Jingtong", SignGlossary.lookup("入斗子一菁桐", zh, en))
        assertEquals("Jingtong–Badouzi", SignGlossary.lookup("菁相一八斗子", zh, en))
        assertEquals("Houtong", SignGlossary.lookup("猴洞", zh, en))
        assertEquals("Sandiaoling", SignGlossary.lookup("三紹嶺", zh, en))
    }

    @Test fun marksAndTimesStayAroundTheLabel() {
        assertEquals("▲ Badu–Jingtong 11:41", SignGlossary.lookup("▲八堵一菁桐 11:41", zh, en))
        assertEquals("△ Jingtong–Badouzi", SignGlossary.lookup("△菁桐一八斗子", zh, en))
    }
}
