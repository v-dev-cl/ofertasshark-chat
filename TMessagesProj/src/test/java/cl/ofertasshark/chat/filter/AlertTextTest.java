package cl.ofertasshark.chat.filter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

public class AlertTextTest {

    private static final String LINE_1 = "😴 DRank Paris Polera. 🔎 | 🦈\n\n";

    private static AlertText alert(String priceLines) {
        AlertText alert = AlertText.parse(LINE_1 + priceLines);
        assertNotNull(priceLines, alert);
        return alert;
    }

    private static void assertValues(Long price, Double discountPct, AlertText alert) {
        assertEquals("price", price, alert.price);
        assertEquals("discountPct", discountPct, alert.discountPct);
    }

    // written by the server's own template
    private static JsonArray samples() throws Exception {
        try (InputStream in = AlertTextTest.class.getResourceAsStream("/alert-text-samples.json");
             Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonArray();
        }
    }

    @Test
    public void everySampleGivesTheProductsOwnValues() throws Exception {
        JsonArray samples = samples();
        assertEquals(81, samples.size());
        StringBuilder wrong = new StringBuilder();
        for (JsonElement element : samples) {
            JsonObject sample = element.getAsJsonObject();
            String id = sample.get("id").getAsString();
            AlertText alert = AlertText.parse(sample.get("text").getAsString());
            if (alert == null) {
                wrong.append('\n').append(id).append(": not read as an alert");
                continue;
            }
            String store = AlertText.normalize(sample.get("store").getAsString());
            if (!alert.header.startsWith(store)) {
                wrong.append('\n').append(id).append(": header ").append(alert.header);
            }
            boolean marketplace = sample.get("marketplace").getAsBoolean();
            Long price = sample.get("price").isJsonNull() ? null : sample.get("price").getAsLong();
            Double pct = sample.get("discountPct").isJsonNull() ? null : sample.get("discountPct").getAsDouble();
            if (marketplace != alert.marketplace) {
                wrong.append('\n').append(id).append(": marketplace ").append(alert.marketplace);
            }
            if (price == null ? alert.price != null : !price.equals(alert.price)) {
                wrong.append('\n').append(id).append(": price ").append(alert.price).append(", not ").append(price);
            }
            if (pct == null ? alert.discountPct != null : !pct.equals(alert.discountPct)) {
                wrong.append('\n').append(id).append(": discount ").append(alert.discountPct).append(", not ").append(pct);
            }
        }
        assertEquals("", wrong.toString());
    }

    @Test
    public void otherLayoutsAreNotAlerts() {
        assertNull(AlertText.parse(null));
        assertNull(AlertText.parse(""));
        assertNull(AlertText.parse("Cupón 20% en Paris"));
        assertNull(AlertText.parse("Photo"));
        assertNull(AlertText.parse("Nike \n📩 Nuevo producto 📩\nAir Max\nStock 3\nPrecio $100 -> $40 (60%)"));
    }

    @Test
    public void anAlertNeedsTheRankAsAWordAndAPriceLine() {
        assertNull(AlertText.parse("DRanking de ofertas\n\n$100 -> $40 (60%)"));
        assertNull(AlertText.parse("DRank Paris Polera. 🔎"));
        assertNull(AlertText.parse(LINE_1 + "Stock 3\nPRODUCTO"));
        assertNull(AlertText.parse("Ofertas\nDRank\n$100 -> $40 (60%)"));
    }

    @Test
    public void theRankCountsOnlyAtTheStartOfTheFirstLine() {
        for (String line : new String[]{"🔥 SRank 💥 Paris Polera. 🔎", "SRank Paris Polera. 🔎", "\u200b 🅱️ BRank Paris Polera. 🔎",
                "\u00a0🚨\u2060 ARank 💥 Paris Polera. 🔎"}) {
            AlertText alert = AlertText.parse(line + "\n\n$100 -> $40 (60%)");
            assertNotNull(line, alert);
            assertEquals(line, "paris polera.", alert.header);
        }
        for (String line : new String[]{"Ahora las alertas SRank llegan antes", "🔥 Las SRank", "1️⃣ SRank", "🔥 5 SRank", "Ñ SRank"}) {
            assertNull(line, AlertText.parse(line + "\nDe 10 -> 5 minutos"));
        }
    }

    @Test
    public void theHeaderIsTheStoreAndNameOfLineOne() {
        AlertText alert = AlertText.parse("🚨 ARank 💥 París ⚠️ 📦⚡ Polera  Niño. 🔎 | 🦈 \n\n$100 -> $10 (90%)");
        assertEquals("paris polera nino.", alert.header);
        assertTrue(alert.marketplace);
    }

    @Test
    public void textIsNormalizedAsTheAlertFiltersDoIt() {
        assertEquals("nandu x 2", AlertText.normalize(" Ñandú\u00A0 X\t2 "));
    }

    @Test
    public void aNameOverSeveralLinesStaysInTheHeader() {
        AlertText alert = AlertText.parse("😴 DRank Paris Polera\nSamsung. 🔎 | 🦈\n\n$100 -> $40 (60%)");
        assertEquals("paris polera samsung.", alert.header);
        assertValues(40L, 60.0, alert);
    }

    @Test
    public void theRestOfTheNameIsNotAPriceLine() {
        AlertText alert = AlertText.parse("😴 DRank Jumbo ⚠️ Pisco\n$1 -> (35%) 750 cc. 🔎\n\n$100 -> $90 (10%)");
        assertValues(90L, 10.0, alert);
        assertTrue(alert.marketplace);
        assertNull(AlertText.parse("DRank Pisco\n$1 -> $1 (35%) 🔎\n\nPRODUCTO"));
    }

    @Test
    public void withoutASearchLinkTheHeaderIsLineOne() {
        AlertText alert = AlertText.parse("😴 DRank Paris Polera\n$100 -> $40 (60%)\n01/03/2024 $80\n🔎");
        assertEquals("paris polera", alert.header);
        assertValues(40L, 60.0, alert);
    }

    @Test
    public void percentagesInTheNameAreIgnored() {
        AlertText alert = AlertText.parse("😴 DRank Jumbo Pisco (35%) 750 cc. 🔎\n\n$10.000 -> $9.000 (10%)");
        assertValues(9000L, 10.0, alert);
    }

    @Test
    public void aPriceIncreaseIsNegative() {
        assertValues(1500L, -50.0, alert("$1.000 -> $1.500 (-50%)"));
    }

    @Test
    public void threePricesUseTheLastOne() {
        assertValues(100L, 66.66666666666667, alert("$300 -> $200 -> $100 (66,66666666666667%)"));
    }

    @Test
    public void theLowestPriceAndTheLargestDiscountWin() {
        assertValues(945L, 38.64, alert("$1.540 -> $990 (35,71%)\n$1.540 🔀 (req. 5) $945 (38.64%)"));
    }

    @Test
    public void emptyBracketsMeanZeroOnlyWhenThePricesAreEqual() {
        assertValues(100L, 0.0, alert("$100 -> $100 ()  💳"));
        assertValues(90L, null, alert("$100 -> $90 ()"));
    }

    @Test
    public void aPricePerUnitLeavesThePriceUnknown() {
        assertValues(null, 20.0, alert("$100 -> $90 (10%)\n$5 x 1kg 🔀 $4 x 1kg (20%)"));
    }

    @Test
    public void readingStopsAtTheFirstDate() {
        assertValues(90L, 10.0, alert("$100 -> $90 (10%)\n01/03/2024 $80\n$100 -> $1 (99%)"));
        assertValues(90L, 10.0, alert("$100 -> $90 (10%)\n2024/03/01 $80\n$100 -> $1 (99%)"));
    }

    @Test
    public void zeroWidthCharactersDoNotBreakWords() {
        AlertText alert = AlertText.parse("😴 DR\u200Cank Paris Sam\u200Bsung. 🔎\n\n$100 -\u200B> $9\u200B0 (10%)");
        assertTrue(alert.header, alert.header.contains("samsung"));
        assertValues(90L, 10.0, alert);
    }

    @Test
    public void amounts() {
        assertEquals(Long.valueOf(1604230), AlertText.amount("$1.604.230"));
        assertEquals(Long.valueOf(1299), AlertText.amount("$1,299.50"));
        assertEquals(Long.valueOf(12), AlertText.amount("$12,5"));
        assertEquals(Long.valueOf(7196), AlertText.amount("$7.196,333"));
        assertEquals(Long.valueOf(3333), AlertText.amount("$3.333,3.333.333.333.335"));
        // the other separator is there more than once: only the first one can be the decimal one
        assertEquals(Long.valueOf(33), AlertText.amount("$33,333.333.333.333.336"));
        assertEquals(Long.valueOf(33), AlertText.amount("$33.333,333,333"));
        assertNull(AlertText.amount("U$1,299"));
        assertNull(AlertText.amount("12,5€"));
        assertNull(AlertText.amount("11.500 (pts)"));
        assertNull(AlertText.amount("$99999999999999999999"));
    }

    @Test
    public void withoutAnArrowThePriceIsNextToThePercentage() {
        assertValues(179990L, 0.0, alert("$179.990\n$179.990 (0%)"));
    }
}
