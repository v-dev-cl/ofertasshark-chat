package cl.ofertasshark.chat.filter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class UnseenMatchesTest {

    private static final int ALL = 0;
    private static final long CHANNEL = -100, OTHER_CHANNEL = -200;

    private static String add(String saved, int... ids) {
        for (int id : ids) {
            saved = UnseenMatches.add(saved, matches(id));
        }
        return saved;
    }

    private static List<UnseenMatches.Match> matches(int... ids) {
        List<UnseenMatches.Match> matches = new ArrayList<>();
        for (int id : ids) {
            matches.add(new UnseenMatches.Match(id, id + 1000, "alert " + id));
        }
        return matches;
    }

    private static List<Integer> ids(String saved, int inboxMax) {
        List<Integer> ids = new ArrayList<>();
        for (UnseenMatches.Match match : UnseenMatches.read(saved, inboxMax)) {
            ids.add(match.id);
        }
        return ids;
    }

    @Test
    public void theNewestComesFirst() {
        String saved = add(null, 5);
        assertEquals(Arrays.asList(5), ids(saved, ALL));
        assertEquals(Arrays.asList(9, 5), ids(add(saved, 9), ALL));
    }

    @Test
    public void anOlderIdArrivingLateGoesInItsPlace() {
        assertEquals(Arrays.asList(9, 7, 5), ids(add(null, 5, 9, 7), ALL));
    }

    // remember() tells a repeat by getting the same string back
    @Test
    public void aRepeatedIdChangesNothing() {
        String saved = add(null, 5, 9);
        assertSame(saved, add(saved, 5));
        assertSame(saved, UnseenMatches.add(saved, Collections.singletonList(new UnseenMatches.Match(9, 1, "another text"))));
    }

    @Test
    public void onlyTheHighest50IdsAreKept() {
        String saved = null;
        for (int id = 2; id <= 52; id++) {
            saved = add(saved, id);
        }
        List<Integer> kept = ids(saved, ALL);
        assertEquals(50, kept.size());
        assertEquals(Integer.valueOf(52), kept.get(0));
        assertEquals(Integer.valueOf(3), kept.get(49));
        assertEquals(kept, ids(add(saved, 1), ALL));
    }

    @Test
    public void onlyWhatIsAfterInboxMaxIsRead() {
        String saved = add(null, 5, 9);
        assertEquals(Arrays.asList(9), ids(saved, 5));
        assertEquals(Collections.emptyList(), ids(saved, 9));
    }

    @Test
    public void aMatchIsKeptAsItWas() {
        String text = "\"Lego\" \\ City\n\nline two\r\n🦈 ✅ {\"id\":1}";
        String saved = UnseenMatches.add(null, Collections.singletonList(new UnseenMatches.Match(5, 1_766_000_000, text)));
        UnseenMatches.Match match = UnseenMatches.read(add(saved, 9), ALL).get(1);
        assertEquals(5, match.id);
        assertEquals(1_766_000_000, match.date);
        assertEquals(text, match.text);
    }

    @Test
    public void aNullTextIsEmpty() {
        UnseenMatches.Match match = new UnseenMatches.Match(5, 1, null);
        assertEquals("", match.text);
        assertEquals("", UnseenMatches.read(UnseenMatches.add(null, Collections.singletonList(match)), ALL).get(0).text);
    }

    @Test
    public void damagedJsonIsEmpty() {
        for (String damaged : new String[]{null, "", "{bad", "{}", "5", "[1]", "[{}]",
                "[{\"id\":9,\"date\":1,\"text\":\"a\"},{\"id\":"}) {
            assertEquals(damaged, Collections.emptyList(), ids(damaged, ALL));
            assertEquals(damaged, Arrays.asList(5), ids(add(damaged, 5), ALL));
        }
    }

    @Test
    public void aBatchIsOneWriteAndKeepsTheHighest50() {
        FakePreferences preferences = new FakePreferences();
        UnseenMatches.remember(preferences, CHANNEL, matches(5, 9, 7, 9));
        assertEquals(1, preferences.writes);
        assertEquals(Arrays.asList(9, 7, 5), ids(preferences.getString("-100", null), ALL));

        int[] many = new int[60];
        for (int i = 0; i < many.length; i++) {
            many[i] = i + 10;
        }
        UnseenMatches.remember(preferences, CHANNEL, matches(many));
        assertEquals(2, preferences.writes);
        List<Integer> kept = ids(preferences.getString("-100", null), ALL);
        assertEquals(50, kept.size());
        assertEquals(Integer.valueOf(69), kept.get(0));
        assertEquals(Integer.valueOf(20), kept.get(49));
    }

    @Test
    public void onlyWhatIsNotStoredIsNew() {
        FakePreferences preferences = new FakePreferences();
        assertEquals(new HashSet<>(Arrays.asList(5, 9)), UnseenMatches.newIds(preferences, CHANNEL, matches(5, 9, 5)));
        UnseenMatches.remember(preferences, CHANNEL, matches(5, 9));
        assertEquals(Collections.singleton(7), UnseenMatches.newIds(preferences, CHANNEL, matches(9, 7, 5)));
        // another channel counts its own posts
        assertEquals(Collections.singleton(9), UnseenMatches.newIds(preferences, OTHER_CHANNEL, matches(9)));
    }

    @Test
    public void nothingNewIsNotWritten() {
        FakePreferences preferences = new FakePreferences();
        UnseenMatches.remember(preferences, CHANNEL, matches(5, 9));
        UnseenMatches.remember(preferences, CHANNEL, matches(9, 5));
        assertEquals(1, preferences.writes);
    }

    @Test
    public void aChannelIsForgottenAlone() {
        FakePreferences preferences = new FakePreferences();
        UnseenMatches.remember(preferences, CHANNEL, matches(5));
        UnseenMatches.remember(preferences, OTHER_CHANNEL, matches(9));
        UnseenMatches.forget(preferences, CHANNEL);
        assertEquals(Collections.singleton("-200"), preferences.getAll().keySet());
        assertEquals(3, preferences.writes);
        // a channel without a filter is saved each time its screen is left
        UnseenMatches.forget(preferences, CHANNEL);
        assertEquals(3, preferences.writes);
    }

    @Test
    public void aLogoutForgetsEveryChannel() {
        FakePreferences preferences = new FakePreferences();
        UnseenMatches.forgetAll(preferences);
        assertEquals(0, preferences.writes);
        UnseenMatches.remember(preferences, CHANNEL, matches(5));
        UnseenMatches.remember(preferences, OTHER_CHANNEL, matches(9));
        UnseenMatches.forgetAll(preferences);
        assertEquals(Collections.emptySet(), preferences.getAll().keySet());
    }

    @Test
    public void beforeTheAccountIsLoadedEveryMatchIsNewAndNothingIsStored() {
        assertEquals(Collections.singleton(5), UnseenMatches.newIds(null, CHANNEL, matches(5, 5)));
        UnseenMatches.remember(null, CHANNEL, matches(5));
        UnseenMatches.forget(null, CHANNEL);
        UnseenMatches.forgetAll(null);
    }
}
