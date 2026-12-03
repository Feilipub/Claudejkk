package btc.engine

import kotlin.test.*

class ScreenReaderTest {
    @Test fun readsMt5ChartWithOneClickPanel() {
        val s = ScreenReader.read(RF.mt5(), referencePrice = 53_540.0)
        assertTrue(s.confident, s.issues.toString())
        assertEquals("MetaTrader 5", s.platform); assertEquals(Instrument.BTCUSDT, s.instrument); assertEquals("M1", s.timeframe)
        assertEquals(53539.67, s.bid, 1e-9); assertEquals(53546.07, s.ask, 1e-9); assertEquals(0.07, s.lots, 1e-9)
        assertEquals(6.40, s.quote!!.spread, 1e-6)
    }
    @Test fun priceInOnePieceOrWithThousandsSeparatorIsRead() {
        val s = ScreenReader.read(RF.mt5(sell = listOf("53 539.67"), buy = listOf("53,546.07")))
        assertEquals(53539.67, s.bid, 1e-9); assertEquals(53546.07, s.ask, 1e-9)
    }
    @Test fun buttonsFollowTheLabelsNotFixedCoordinates() {
        val a = ScreenReader.read(RF.mt5()); val b = ScreenReader.read(RF.mt5(dx = 37, dy = 410))
        assertEquals(a.buyButton!!.cx + 37, b.buyButton!!.cx); assertEquals(a.buyButton!!.cy + 410, b.buyButton!!.cy)
        assertEquals(a.sellButton!!.cx + 37, b.sellButton!!.cx)
        assertTrue(a.buyButton!!.l > a.sellButton!!.r, "buy and sell targets must not overlap")
        assertEquals(b.bid, a.bid)
    }
    @Test fun goldIsRecognised() {
        val s = ScreenReader.read(RF.mt5(symbol = "XAUUSDm", sell = listOf("2651.", "32"), buy = listOf("2651.", "52"), lots = "0.01"))
        assertEquals(Instrument.XAUUSD, s.instrument); assertEquals(0.20, s.ask - s.bid, 1e-6); assertTrue(s.confident, s.issues.toString())
    }
    @Test fun wrongTimeframeStopsTheRobot() {
        val s = ScreenReader.read(RF.mt5(tf = "M5"))
        assertFalse(s.confident); assertTrue(s.issues.any { "M5" in it })
    }
    @Test fun missingTimeframeIsADoubtNotAGuess() {
        val f = RF.mt5(); val s = ScreenReader.read(f.copy(items = f.items.filter { "M1" !in it.text }))
        assertNull(s.timeframe); assertFalse(s.confident)
    }
    @Test fun twoInstrumentsOnScreenIsAmbiguous() {
        val s = ScreenReader.read(RF.mt5(extra = listOf(ScreenText("XAUUSDm", Box(58, 900, 200, 930)))))
        assertFalse(s.confident); assertNull(s.instrument)
    }
    @Test fun unknownAppIsNeverTrusted() {
        assertFalse(ScreenReader.read(RF.mt5(pkg = "com.example.fake")).confident)
        assertFalse(ScreenReader.read(RF.mt5(pkg = null)).confident)
    }
    @Test fun unreadableOrAbsurdPricesAreRejected() {
        assertFalse(ScreenReader.read(RF.mt5(sell = listOf("5353?"))).confident)
        assertTrue(ScreenReader.read(RF.mt5(sell = listOf("53546.", "07"), buy = listOf("53539.", "67"))).issues.any { "menor" in it })
        assertTrue(ScreenReader.read(RF.mt5(buy = listOf("58546.", "07"))).issues.any { "implausível" in it })
        assertTrue(ScreenReader.read(RF.mt5(), referencePrice = 60_000.0).issues.any { "não confere" in it })
    }
    @Test fun missingButtonsAreReported() {
        val f = RF.mt5(); val s = ScreenReader.read(f.copy(items = f.items.filter { it.text != "BUY" }))
        assertNull(s.buyButton); assertFalse(s.confident)
    }
    @Test fun sensitiveScreensAreDiscardedUnread() {
        val s = ScreenReader.read(RF.mt5(extra = listOf(ScreenText("Digite sua senha", Box(100, 1000, 500, 1040)))))
        assertTrue(s.sensitive); assertFalse(s.confident); assertNull(s.instrument); assertTrue(s.bid.isNaN()); assertNull(s.buyButton)
    }
    @Test fun privacyZonesHideTextBeforeReading() {
        val pwd = ScreenText("Código de verificação 123456", Box(100, 1000, 700, 1040))
        assertTrue(ScreenReader.read(RF.mt5(extra = listOf(pwd))).sensitive)
        val s = ScreenReader.read(RF.mt5(extra = listOf(pwd)), zones = listOf(Box(0, 950, 1080, 1100)))
        assertFalse(s.sensitive); assertTrue(s.confident)
        assertFalse(ScreenReader.read(RF.mt5(), zones = listOf(Box(0, 250, 1080, 380))).confident, "a zone over the buttons hides them")
    }
    @Test fun positionAndOrderFeedbackAreRead() {
        val s = ScreenReader.read(RF.mt5(extra = listOf(ScreenText("BTCUSDm, buy 0.07", Box(58, 1300, 400, 1330)), ScreenText("Done", Box(400, 1500, 500, 1540)))))
        assertEquals(BrokerPosition("BTCUSDT", 1, 0.07, Double.NaN), s.position?.copy(entryPrice = Double.NaN)); assertEquals(Feedback.EXECUTADA, s.feedback)
        assertNull(ScreenReader.read(RF.mt5()).position)
        assertEquals(Feedback.RECUSADA, ScreenReader.read(RF.mt5(extra = listOf(ScreenText("Not enough money", Box(300, 1500, 700, 1540))))).feedback)
        assertEquals(Feedback.RECUSADA, ScreenReader.read(RF.mt5(extra = listOf(ScreenText("Requote", Box(300, 1500, 700, 1540)), ScreenText("Done", Box(1, 1, 9, 9))))).feedback)
    }
    @Test fun wordsFromOcrAreJoinedPerRow() {
        fun w(s: String, l: Int, r: Int, top: Int = 1300) = ScreenText(s, Box(l, top, r, top + 30))
        val s = ScreenReader.read(RF.mt5(extra = listOf(w("BTCUSDm,", 58, 200), w("sell", 210, 260), w("0.07", 270, 330), w("Not", 300, 350, 1500), w("enough", 360, 460, 1502), w("money", 470, 560, 1499))))
        assertEquals(-1, s.position!!.dir); assertEquals(0.07, s.position!!.lots, 1e-9); assertEquals(Feedback.RECUSADA, s.feedback)
        assertTrue(ScreenReader.read(RF.mt5(extra = listOf(w("Verification", 100, 300), w("code", 310, 380)))).sensitive)
    }
    @Test fun numbers() {
        assertEquals(53539.67, ScreenReader.parseNumber("53539,67"), 1e-9); assertEquals(2345.6, ScreenReader.parseNumber("2,345.60"), 1e-9)
        assertEquals(2345.6, ScreenReader.parseNumber("2.345,60"), 1e-9); assertEquals(12345.0, ScreenReader.parseNumber("12,345"), 1e-9)
        assertTrue(ScreenReader.parseNumber("1.2.3").isNaN()); assertTrue(ScreenReader.parseNumber("").isNaN())
    }
    @Test fun quoteCandlesNeverInventBars() {
        val qc = QuoteCandles(); val t = RF.NOON
        qc.onQuote(Quote("XAUUSD", 2650.0, 2650.2, t + 1_000)); qc.onQuote(Quote("XAUUSD", 2651.0, 2651.2, t + 30_000)); qc.onQuote(Quote("XAUUSD", 2649.0, 2649.2, t + 59_000))
        qc.onQuote(Quote("XAUUSD", 2649.5, 2649.7, t + 61_000))
        val c = qc.candles(); assertEquals(2, c.size); assertEquals(2650.1, c[0].open, 1e-9); assertEquals(2651.1, c[0].high, 1e-9); assertEquals(2649.1, c[0].close, 1e-9)
        assertTrue(c[0].volume.isNaN(), "volume is unknown, not invented")
        qc.onQuote(Quote("XAUUSD", 2650.0, 2650.2, t + 5 * 60_000 + 1)); qc.onQuote(Quote("XAUUSD", 2650.0, 2650.2, t + 6 * 60_000 + 1))
        assertEquals(4, qc.candles().size, "the 3 missing minutes are a gap"); assertEquals(1, qc.contiguous())
    }
}
