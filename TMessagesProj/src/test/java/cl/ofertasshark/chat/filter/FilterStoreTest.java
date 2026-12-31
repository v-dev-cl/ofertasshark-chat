package cl.ofertasshark.chat.filter;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Collections;

public class FilterStoreTest {

    private static final String ACTIVE = new AlertFilter(true, 60, null, null, null, null, null, false,
            AlertFilter.Mode.DROP).toJson();

    @Test
    public void onlyChannelsWithAnActiveFilterCount() {
        FakePreferences preferences = new FakePreferences();
        preferences.values.put("-100", ACTIVE);
        preferences.values.put("-200", AlertFilter.OFF.toJson());
        assertEquals(Collections.singletonList(-100L), FilterStore.activeChannels(1, preferences));
    }

    // Telegram loads its unread messages with this list
    @Test
    public void anEntryThatIsNotAFilterIsSkipped() {
        FakePreferences preferences = new FakePreferences();
        preferences.values.put("version", ACTIVE);
        preferences.values.put("", ACTIVE);
        preferences.values.put("-300", 5);
        preferences.values.put("-400", "{bad");
        preferences.values.put("-100", ACTIVE);
        assertEquals(Collections.singletonList(-100L), FilterStore.activeChannels(2, preferences));
    }
}
