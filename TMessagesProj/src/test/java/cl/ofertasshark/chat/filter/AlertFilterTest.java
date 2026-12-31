package cl.ofertasshark.chat.filter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AlertFilterTest {

    private static final String ALERT =
            "✅ CRank Mercado Libre ⚠️ Set Zapatillas Samsung KitchenAid. 🔎 | 🦈 \n\n$100.000 -> $40.000 (60%)";
    private static final String UNKNOWN_PRICE =
            "😴 DRank Jumbo Queso. 🔎 | 🦈 \n\n$7.196 x 1kg 🔀 $3.600 x 1kg (50%)";

    private static List<String> list(String... values) {
        return Arrays.asList(values);
    }

    private static final List<String> NONE = Collections.emptyList();

    private static AlertFilter filter(Integer minDiscountPct, Long minPrice, Long maxPrice, List<String> stores,
                                      List<String> words, List<String> excludeWords) {
        return new AlertFilter(true, minDiscountPct, minPrice, maxPrice, stores, words, excludeWords, false,
                AlertFilter.Mode.DROP);
    }

    private static AlertFilter stores(String... stores) {
        return filter(null, null, null, list(stores), NONE, NONE);
    }

    private static AlertFilter words(String... words) {
        return filter(null, null, null, NONE, list(words), NONE);
    }

    private static AlertFilter without(String... excludeWords) {
        return filter(null, null, null, NONE, NONE, list(excludeWords));
    }

    private static AlertFilter prices(Long minPrice, Long maxPrice) {
        return filter(null, minPrice, maxPrice, NONE, NONE, NONE);
    }

    private static AlertFilter discount(int minDiscountPct) {
        return filter(minDiscountPct, null, null, NONE, NONE, NONE);
    }

    @Test
    public void fieldsAreAndValuesAreOr() {
        List<String> stores = list("Paris", "Mercado Libre");
        List<String> words = list("lego", "samsung");
        assertTrue(filter(60, null, null, stores, words, NONE).matches(ALERT));
        assertFalse(filter(61, null, null, stores, words, NONE).matches(ALERT));
        assertFalse(filter(60, null, null, list("Paris"), words, NONE).matches(ALERT));
        assertFalse(filter(60, null, null, stores, list("lego"), NONE).matches(ALERT));
    }

    @Test
    public void aStoreMatchesFromTheStartOnly() {
        assertTrue(stores("mercado").matches(ALERT));
        assertTrue(stores("MERCADO LIBRE").matches(ALERT));
        assertFalse(stores("libre").matches(ALERT));
        assertFalse(stores("merc").matches(ALERT));
        assertTrue(stores("Mercado Libre Set Zapatillas Samsung KitchenAid.").matches(ALERT));
        assertFalse(stores("Lider").matches("DRank Lider24 Pan. 🔎\n\n$10 -> $5 (50%)"));
    }

    @Test
    public void wordsSearchTheStoreToo() {
        assertTrue(words("libre").matches(ALERT));
        assertFalse(without("libre").matches(ALERT));
    }

    @Test
    public void wordsMatchPartsExclusionsWholeWords() {
        assertTrue(words("zapatilla").matches(ALERT));
        assertTrue(without("kit").matches(ALERT));
        assertFalse(without("kitchenaid").matches(ALERT));
    }

    @Test
    public void anExcludedPhraseMatchesAsWritten() {
        assertFalse(without("set zapatillas").matches(ALERT));
        assertTrue(without("set-zapatillas").matches(ALERT));
        // not only letters and digits, so also found inside a word
        assertFalse(without("t zapa").matches(ALERT));
    }

    @Test
    public void exclusionsAloneMeanEverythingExcept() {
        AlertFilter filter = without("lego");
        assertTrue(filter.isActive());
        assertTrue(filter.matches(ALERT));
        assertFalse(filter.matches("DRank Paris Lego City. 🔎\n\n$10 -> $5 (50%)"));
    }

    @Test
    public void accentsAndCaseDoNotMatter() {
        assertTrue(words("ZAPATÍLLAS").matches(ALERT));
        assertTrue(stores("Mércado").matches(ALERT));
        assertFalse(without("SÁMSUNG").matches(ALERT));
    }

    @Test
    public void unknownPriceAndDiscountPass() {
        assertTrue(prices(null, 100L).matches(UNKNOWN_PRICE));
        assertTrue(prices(1_000_000L, null).matches(UNKNOWN_PRICE));
        assertTrue(discount(90).matches("DRank Paris Polera. 🔎\n\n$100 -> $90 ()"));
    }

    @Test
    public void priceLimitsIncludeTheirValue() {
        assertTrue(prices(40000L, 40000L).matches(ALERT));
        assertFalse(prices(null, 39999L).matches(ALERT));
        assertFalse(prices(40001L, null).matches(ALERT));
    }

    @Test
    public void marketplaceCanBeExcluded() {
        AlertFilter filter = new AlertFilter(true, null, null, null, NONE, NONE, NONE, true, AlertFilter.Mode.DROP);
        assertTrue(filter.isActive());
        assertFalse(filter.matches(ALERT));
        assertTrue(filter.matches(UNKNOWN_PRICE));
    }

    @Test
    public void whatIsNotAnAlertAlwaysMatches() {
        assertTrue(discount(90).matches("Cupón 20% en Paris"));
        assertTrue(discount(90).matches(null));
    }

    @Test
    public void offOrEmptyMatchesEverything() {
        AlertFilter empty = filter(null, null, null, NONE, NONE, NONE);
        assertFalse(empty.isActive());
        assertTrue(empty.matches(ALERT));
        AlertFilter disabled =
                new AlertFilter(false, 90, null, null, NONE, NONE, NONE, false, AlertFilter.Mode.DROP);
        assertFalse(disabled.isActive());
        assertTrue(disabled.matches(ALERT));
        assertFalse(AlertFilter.OFF.enabled);
        assertFalse(AlertFilter.OFF.isActive());
        assertSame(AlertFilter.Mode.DROP, AlertFilter.OFF.mode);
    }

    @Test
    public void eachFieldAloneMakesAFilterActive() {
        assertTrue(discount(1).isActive());
        assertTrue(prices(1L, null).isActive());
        assertTrue(prices(null, 1L).isActive());
        assertTrue(stores("paris").isActive());
        assertTrue(words("lego").isActive());
        assertTrue(without("lego").isActive());
    }

    @Test
    public void blankEntriesCountAsNotSet() {
        // a lone accent is also blank once normalized
        AlertFilter blank = filter(null, null, null, list("", " "), list("\u00A0", "\u0301"), list("  "));
        assertFalse(blank.isActive());
        assertEquals(list("", " "), blank.stores);
        assertTrue(filter(60, null, null, list(" "), list(""), list(" ")).matches(ALERT));
        assertFalse(words("", "lego").matches(ALERT));
    }

    // as copied from an alert: the sender puts zero-width characters inside words
    @Test
    public void aPastedWordMayHoldAZeroWidthCharacter() {
        assertTrue(words("Sam\u200Bsung").matches(ALERT));
        assertFalse(without("Sam\u200Bsung").matches(ALERT));
    }

    @Test
    public void aPastedStoreMayHoldAZeroWidthCharacter() {
        assertTrue(stores("Mercado\u200B Libre").matches(ALERT));
    }

    @Test
    public void aPastedStoreMayHoldAHeaderIcon() {
        assertTrue(stores("Paris \u26A0\uFE0F").matches("DRank Paris \u26A0\uFE0F Polera. 🔎\n\n$10 -> $5 (50%)"));
    }

    @Test
    public void anInvisibleEntryIsBlank() {
        AlertFilter invisible = words("\u200B");
        assertFalse(invisible.isActive());
        assertTrue(invisible.matches(ALERT));
        assertEquals(list("\u200B"), invisible.words);
    }

    @Test
    public void theListsCannotBeChangedFromOutside() {
        List<String> typed = new ArrayList<>(list("lego"));
        AlertFilter filter = filter(null, null, null, typed, typed, typed);
        typed.add("samsung");
        assertEquals(list("lego"), filter.stores);
        assertEquals(list("lego"), filter.words);
        assertEquals(list("lego"), filter.excludeWords);
        assertThrows(UnsupportedOperationException.class, () -> filter.stores.add("x"));
        assertThrows(UnsupportedOperationException.class, () -> filter.words.add("x"));
        assertThrows(UnsupportedOperationException.class, () -> filter.excludeWords.add("x"));
    }

    @Test
    public void aNullListIsEmpty() {
        AlertFilter filter = filter(60, null, null, null, null, null);
        assertEquals(NONE, filter.stores);
        assertEquals(NONE, filter.words);
        assertEquals(NONE, filter.excludeWords);
        assertTrue(filter.matches(ALERT));
    }

    private static void assertSameFields(AlertFilter expected, AlertFilter actual) {
        assertEquals(expected.enabled, actual.enabled);
        assertEquals(expected.minDiscountPct, actual.minDiscountPct);
        assertEquals(expected.minPrice, actual.minPrice);
        assertEquals(expected.maxPrice, actual.maxPrice);
        assertEquals(expected.stores, actual.stores);
        assertEquals(expected.words, actual.words);
        assertEquals(expected.excludeWords, actual.excludeWords);
        assertEquals(expected.excludeMarketplace, actual.excludeMarketplace);
        assertEquals(expected.mode, actual.mode);
    }

    @Test
    public void jsonKeepsEverything() {
        AlertFilter full = new AlertFilter(true, 60, 1000L, 5_000_000_000L, list("París", " "),
                list("\"lego\"\n🦈"), list("kit"), true, AlertFilter.Mode.SILENT);
        assertSameFields(full, AlertFilter.fromJson(full.toJson()));
        assertSameFields(AlertFilter.OFF, AlertFilter.fromJson(AlertFilter.OFF.toJson()));
        assertSame(AlertFilter.OFF, AlertFilter.fromJson("{bad"));
        assertSame(AlertFilter.OFF, AlertFilter.fromJson(null));
        assertSame(AlertFilter.OFF, AlertFilter.fromJson(""));
        assertSame(AlertFilter.OFF, AlertFilter.fromJson("[]"));
    }

    @Test
    public void missingJsonFieldsAreOff() {
        assertSameFields(AlertFilter.OFF, AlertFilter.fromJson("{}"));
        AlertFilter filter = AlertFilter.fromJson("{\"enabled\":true,\"words\":[\"lego\"]}");
        assertTrue(filter.isActive());
        assertEquals(list("lego"), filter.words);
        assertNull(filter.minPrice);
    }

    @Test
    public void anUnknownJsonModeIsDrop() {
        AlertFilter filter = AlertFilter.fromJson("{\"enabled\":true,\"mode\":\"HIDE\"}");
        assertTrue(filter.enabled);
        assertSame(AlertFilter.Mode.DROP, filter.mode);
    }

    @Test
    public void jsonValuesOfTheWrongTypeAreOff() {
        assertSameFields(AlertFilter.OFF, AlertFilter.fromJson("{\"enabled\":\"true\",\"minDiscountPct\":\"60\","
                + "\"minPrice\":1.5,\"maxPrice\":1e99,\"stores\":\"paris\",\"words\":{},\"excludeWords\":null,"
                + "\"excludeMarketplace\":1,\"mode\":[]}"));
        assertNull(AlertFilter.fromJson("{\"minDiscountPct\":3000000000}").minDiscountPct);
        assertEquals(list("lego"),
                AlertFilter.fromJson("{\"words\":[null,5,{},[],\"lego\"]}").words);
    }
}
