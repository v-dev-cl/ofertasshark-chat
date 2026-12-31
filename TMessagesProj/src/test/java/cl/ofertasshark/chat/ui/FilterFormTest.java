package cl.ofertasshark.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import cl.ofertasshark.chat.filter.AlertFilter;
import cl.ofertasshark.chat.ui.FilterForm.Block;
import cl.ofertasshark.chat.ui.FilterForm.Tone;

public class FilterFormTest {

    private static final String ALERT =
            "✅ CRank Mercado Libre Set Zapatillas Samsung. 🔎 | 🦈 \n\n$100.000 -> $40.000 (60%)";

    @Test
    public void aListIsSplitAtCommasWithoutBlanksAndRepeats() {
        assertEquals(Arrays.asList("Falabella", "Paris"), FilterForm.splitList("Falabella, Paris ,,falabella"));
        assertEquals(Collections.emptyList(), FilterForm.splitList(""));
        assertEquals(Collections.emptyList(), FilterForm.splitList(" , \u00a0, \u200b ,"));
    }

    @Test
    public void repeatsIgnoreAccentsAndInvisibleCharactersAndKeepTheFirstSpelling() {
        assertEquals(Arrays.asList("Peluquería", "La Polar"),
                FilterForm.splitList("Peluquería, PELUQUERIA, pelu\u200bqueria, La Polar, la  polar\u00a0"));
    }

    // Enter can arrive as a line break, and a pasted list may have one entry per line
    @Test
    public void aSemicolonOrALineBreakSeparatesToo() {
        assertEquals(Arrays.asList("Samsung", "Apple", "iphone 17"), FilterForm.splitList("Samsung; Apple\niphone 17\r\n"));
    }

    // the rest stays in the field: a fast typist or a dictation may be in the middle of the next word
    @Test
    public void onlyWhatIsBeforeTheLastSeparatorIsFinished() {
        assertEquals("samsung,", finished("samsung,"));
        assertEquals("samsung;", finished("samsung;App"));
        assertEquals("samsung, apple\n", finished("samsung, apple\niph"));
        assertEquals(",", finished(","));
        assertEquals("", finished("samsung galaxy"));
        assertEquals("", finished(""));
    }

    private static String finished(String typed) {
        return typed.substring(0, FilterForm.finishedEnd(typed));
    }

    // as people search on Google; an alert never has the quotes
    @Test
    public void quotesAroundAnEntryAreLeftOut() {
        assertEquals(Arrays.asList("iphone 17", "galaxy s25", "smart tv", "tv 55\"", "\"lego"),
                FilterForm.splitList("\"iphone 17\", “galaxy s25” , «smart tv», tv 55\", \"lego, \"\", \"iphone 17\""));
    }

    @Test
    public void whatIsAddedIsFoundInAnAlert() {
        for (String typed : Arrays.asList("samsung", "\"Samsung\"", "\u200eSamsung", "Sam\u00adsung\u200f", "zapatillas samsung,",
                "lego\nSAMSÚNG")) {
            AlertFilter filter = FilterForm.filter(true, "", "", "", Collections.emptyList(), FilterForm.splitList(typed),
                    Collections.emptyList(), false, AlertFilter.Mode.DROP);
            assertTrue(typed, filter.matches(ALERT));
        }
    }

    @Test
    public void whatIsTypedIsAddedAfterTheTags() {
        assertEquals(Arrays.asList("Samsung", "Apple"), FilterForm.add(Arrays.asList("Samsung"), "Apple"));
        assertEquals(Arrays.asList("Samsung", "a", "b", "c"), FilterForm.add(Arrays.asList("Samsung"), "a, b, c"));
        assertEquals(Arrays.asList("Samsung", "iphone 17"), FilterForm.add(Arrays.asList("Samsung"), " iphone 17 ,"));
        assertEquals(Arrays.asList("Samsung"), FilterForm.add(Arrays.asList("Samsung"), " , "));
        assertEquals(Collections.emptyList(), FilterForm.add(Collections.emptyList(), ""));
    }

    @Test
    public void aRepeatedWordIsNotAddedAndTheTagStaysAsItWas() {
        assertEquals(Arrays.asList("Peluquería"), FilterForm.add(Arrays.asList("Peluquería"), "PELUQUERIA"));
        assertEquals(Arrays.asList("Peluquería", "Paris"),
                FilterForm.add(Arrays.asList("Peluquería"), "peluqueria, Paris, París"));
    }

    // saved before there were tags: such a word may hold a semicolon
    @Test
    public void aSavedWordIsNeverSplitAgain() {
        assertEquals(Arrays.asList("Samsung; Apple", "lego"), FilterForm.add(Arrays.asList("Samsung; Apple"), "lego"));
    }

    @Test
    public void aDiscountIsAWholePercentageUpTo99() {
        assertNull(FilterForm.discount(""));
        assertNull(FilterForm.discount("0"));
        assertNull(FilterForm.discount("%"));
        assertNull(FilterForm.discount(",5"));
        assertEquals(Integer.valueOf(60), FilterForm.discount("60"));
        assertEquals(Integer.valueOf(60), FilterForm.discount("60 %"));
        assertEquals(Integer.valueOf(12), FilterForm.discount("12,5"));
        assertEquals(Integer.valueOf(12), FilterForm.discount("12.5"));
        assertEquals(Integer.valueOf(99), FilterForm.discount("150"));
        assertEquals(Integer.valueOf(99), FilterForm.discount("99999999999999999999999"));
        assertEquals(Integer.valueOf(5), FilterForm.discount("005"));
    }

    @Test
    public void moneyKeepsOnlyTheDigits() {
        assertNull(FilterForm.money(""));
        assertNull(FilterForm.money("$ ."));
        assertEquals(Long.valueOf(20000), FilterForm.money("$20.000"));
        assertEquals(Long.valueOf(20000), FilterForm.money("20000"));
        assertEquals(Long.valueOf(Long.MAX_VALUE), FilterForm.money("99999999999999999999999"));
        assertEquals(Long.valueOf(7), FilterForm.money("00000000000000000000007"));
    }

    @Test
    public void theFilterIsBuiltFromWhatTheFieldsSay() {
        AlertFilter filter = FilterForm.filter(false, "60 %", "$1.000", "", Collections.singletonList("Paris"),
                Collections.singletonList("lego"), Collections.singletonList("usado"), true, AlertFilter.Mode.SILENT);
        assertEquals(false, filter.enabled);
        assertEquals(Integer.valueOf(60), filter.minDiscountPct);
        assertEquals(Long.valueOf(1000), filter.minPrice);
        assertNull(filter.maxPrice);
        assertEquals(Collections.singletonList("Paris"), filter.stores);
        assertEquals(Collections.singletonList("lego"), filter.words);
        assertEquals(Collections.singletonList("usado"), filter.excludeWords);
        assertEquals(true, filter.excludeMarketplace);
        assertEquals(AlertFilter.Mode.SILENT, filter.mode);
    }

    @Test
    public void onlyAlertsAreCounted() {
        AlertFilter filter = filter(true, "61", "", "");
        assertCount(0, 1, FilterForm.count(Arrays.asList(ALERT, "Hola", "", null), filter));
        assertCount(1, 1, FilterForm.count(Arrays.asList(ALERT, "Hola"), AlertFilter.OFF));
    }

    @Test
    public void aMinimumPriceAboveTheMaximumIsSavedAsTypedAndNothingMatches() {
        AlertFilter filter = filter(true, "", "50000", "30000");
        AlertFilter saved = AlertFilter.fromJson(filter.toJson());
        assertEquals(Long.valueOf(50000), saved.minPrice);
        assertEquals(Long.valueOf(30000), saved.maxPrice);
        FilterForm.Count count = FilterForm.count(Collections.singletonList(ALERT), saved);
        assertEquals("Ninguna de las últimas 1 alertas coincide", FilterForm.countLine(count));
    }

    @Test
    public void theCountLineAsksToOpenTheChannelWhenThereIsNoAlert() {
        assertEquals("Coinciden 12 de las últimas 187 alertas", line(12, 187));
        assertEquals("Ninguna de las últimas 89 alertas coincide", line(0, 89));
        assertEquals("Abre el canal para ver cuántas alertas coinciden", line(0, 0));
        assertEquals("Abre el canal para ver cuántas alertas coinciden", line(0, 0, "Falabela"));
    }

    private static final String FALABELLA =
            "✅ CRank Falabella Set Zapatillas Samsung. 🔎 | 🦈 \n\n$100.000 -> $40.000 (60%)",
            PARIS = "✅ CRank Paris Set Zapatillas Samsung. 🔎 | 🦈 \n\n$100.000 -> $40.000 (60%)";

    // with a wrong name next to a right one the count is not zero, so only the hint can say it
    @Test
    public void aStoreWithoutRecentAlertsIsNamed() {
        FilterForm.Count count = FilterForm.count(Arrays.asList(FALABELLA, PARIS), stores("Falabela, Paris", ""));
        assertCount(1, 2, count);
        assertEquals(Collections.singletonList("Falabela"), count.quietStores);
        assertEquals("Coinciden 1 de las últimas 2 alertas. Sin alertas recientes de: Falabela. ¿Está bien escrito?",
                FilterForm.countLine(count));
        assertEquals("Ninguna de las últimas 89 alertas coincide. Sin alertas recientes de: Falabela, Pari. ¿Está bien escrito?",
                line(0, 89, "Falabela", "Pari"));
    }

    @Test
    public void aStoreHasAlertsAlsoWhenTheOtherRulesLeaveThemOut() {
        FilterForm.Count count = FilterForm.count(Arrays.asList(FALABELLA, PARIS), stores("falabella, París", "90"));
        assertCount(0, 2, count);
        assertEquals(Collections.emptyList(), count.quietStores);
    }

    @Test
    public void withoutStoresOrWithoutAlertsNoStoreIsNamed() {
        assertEquals(Collections.emptyList(), FilterForm.count(Arrays.asList(FALABELLA, PARIS), stores("", "60")).quietStores);
        assertEquals("Abre el canal para ver cuántas alertas coinciden",
                FilterForm.countLine(FilterForm.count(Collections.singletonList("Hola"), stores("Falabela", ""))));
    }

    private static AlertFilter filter(boolean enabled, String discount, String minPrice, String maxPrice) {
        return FilterForm.filter(enabled, discount, minPrice, maxPrice, Collections.emptyList(), Collections.emptyList(),
                Collections.emptyList(), false, AlertFilter.Mode.DROP);
    }

    private static AlertFilter stores(String stores, String discount) {
        return FilterForm.filter(true, discount, "", "", FilterForm.splitList(stores), Collections.emptyList(),
                Collections.emptyList(), false, AlertFilter.Mode.DROP);
    }

    private static void assertCount(int matching, int alerts, FilterForm.Count count) {
        assertEquals(matching + " of " + alerts, count.matching + " of " + count.alerts);
    }

    private static String line(int matching, int alerts, String... quietStores) {
        return FilterForm.countLine(new FilterForm.Count(matching, alerts, Arrays.asList(quietStores)));
    }

    @Test
    public void aPriceOfZeroIsNotSet() {
        assertNull(FilterForm.money("0"));
        assertNull(FilterForm.money("$0"));
        assertNull(FilterForm.money("000"));
        AlertFilter filter = filter(true, "", "$0", "0");
        assertNull(filter.minPrice);
        assertNull(filter.maxPrice);
    }

    @Test
    public void theCountIsTheSameWhileTheSwitchIsOff() {
        AlertFilter off = filter(false, "61", "", "");
        assertCount(0, 1, FilterForm.count(Collections.singletonList(ALERT), off));
    }

    @Test
    public void aToneIsSilentOnlyWhenItIsNoSoundAndNotACloudTone() {
        assertTrue(new Tone("NoSound", 0).isSilent());
        // Telegram writes "NoSound" next to the ID of a tone from its cloud, which does ring
        assertFalse(new Tone("NoSound", 5368324170671202286L).isSilent());
        assertFalse(new Tone("Default", 0).isSilent());
        assertFalse(new Tone("content://media/internal/audio/media/27", 0).isSilent());
        assertFalse(new Tone(null, 0).isSilent());
    }

    private static final Tone NONE = new Tone(null, 0), SILENT = new Tone("NoSound", 0), RINGS = new Tone("Default", 0);

    @Test
    public void aChannelThatRingsHasNoBlock() {
        assertNull(FilterForm.block(true, false, true, false, NONE, NONE));
        assertNull(FilterForm.block(true, false, true, true, RINGS, RINGS));
    }

    @Test
    public void thePhoneDoesNotShowTheAppsNotifications() {
        assertEquals(Block.PHONE, FilterForm.block(false, false, true, false, NONE, NONE));
    }

    @Test
    public void theChannelIsMuted() {
        assertEquals(Block.MUTED, FilterForm.block(true, true, true, false, NONE, NONE));
    }

    @Test
    public void theChannelHasNoSoundOfItsOwn() {
        assertEquals(Block.NO_SOUND, FilterForm.block(true, false, false, false, NONE, NONE));
        assertEquals(Block.NO_SOUND, FilterForm.block(true, false, true, true, SILENT, RINGS));
    }

    @Test
    public void theToneOfAllChannelsIsSilent() {
        assertEquals(Block.GENERAL_TONE, FilterForm.block(true, false, true, false, NONE, SILENT));
        // settings of its own, but no tone among them
        assertEquals(Block.GENERAL_TONE, FilterForm.block(true, false, true, true, NONE, SILENT));
        assertEquals(Block.GENERAL_TONE, FilterForm.block(true, false, true, true, new Tone("", 0), SILENT));
    }

    // Telegram reads the channel's tone only while its own settings are on
    @Test
    public void onlyTheToneInUseCounts() {
        assertNull(FilterForm.block(true, false, true, false, SILENT, RINGS));
        assertEquals(Block.GENERAL_TONE, FilterForm.block(true, false, true, false, RINGS, SILENT));
        assertNull(FilterForm.block(true, false, true, true, RINGS, SILENT));
        assertNull(FilterForm.block(true, false, true, true, new Tone("NoSound", 5368324170671202286L), SILENT));
    }

    @Test
    public void theFirstBlockThatAppliesIsShown() {
        assertEquals(Block.PHONE, FilterForm.block(false, true, false, true, SILENT, SILENT));
        assertEquals(Block.MUTED, FilterForm.block(true, true, false, true, SILENT, SILENT));
        assertEquals(Block.NO_SOUND, FilterForm.block(true, false, false, false, NONE, SILENT));
        assertEquals(Block.NO_SOUND, FilterForm.block(true, false, true, true, SILENT, SILENT));
    }
}
