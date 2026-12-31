package cl.ofertasshark.chat.notify;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import cl.ofertasshark.chat.notify.AlertStates.State;
import cl.ofertasshark.chat.notify.AlertStates.Step;
import cl.ofertasshark.chat.notify.RingDecider.Show;

/** Keys: m = match, n = non-match shown without sound, p = a message without state. Lists are newest first. */
public class AlertStatesTest {

    private static final List<String> NONE = Collections.emptyList();

    private final AlertStates states = new AlertStates();

    private static List<String> list(String... keys) {
        return Arrays.asList(keys);
    }

    /** Nothing was dismissed, and the app has not shown anything yet. */
    private Step next(List<String> listed, List<String> delayed, boolean wantsRing, long now) {
        return nextAfterShow(-AlertNotifications.QUIET_MS, listed, delayed, wantsRing, now);
    }

    private Step nextAfterShow(long lastShow, List<String> listed, List<String> delayed, boolean wantsRing, long now) {
        return states.next(listed, Collections.nCopies(listed.size(), 1), delayed, wantsRing, 0, now, lastShow);
    }

    /** The user dismissed a notification whose newest message had the date 100. */
    private Step nextAfterDismissal(List<String> listed, List<Integer> dates, List<String> delayed, boolean wantsRing) {
        return states.next(listed, dates, delayed, wantsRing, 100, 2000, 0);
    }

    /** Does with the list what the app does, and returns it as Telegram saw it. */
    private static List<String> build(Step step, List<String> listed) {
        step.toFront(listed);
        List<String> built = new ArrayList<>(listed);
        step.putBack(listed);
        return built;
    }

    private static void assertStep(Show show, int first, long wait, Step step) {
        assertSame(show, step.show);
        assertEquals(first, step.first);
        assertEquals(wait, step.wait);
    }

    /** The step waits, and the refresh after it rings for a match. */
    private static void assertRingIn(long wait, Step step) {
        assertStep(Show.LATER, 0, wait, step);
        assertTrue(step.willRing);
    }

    @Test
    public void aSecondCopyNeverChangesAState() {
        for (State state : State.values()) {
            states.add(state.name(), state);
            for (State other : State.values()) {
                states.add(state.name(), other);
                assertSame(state, states.get(state.name()));
            }
        }
        assertNull(states.get("p"));
    }

    @Test
    public void onlyTheLast500StatesAreKept() {
        for (int id = 1; id <= 501; id++) {
            states.add("m" + id, State.WAITING);
        }
        assertNull(states.get("m1"));
        assertSame(State.WAITING, states.get("m2"));
        assertSame(State.WAITING, states.get("m501"));
    }

    @Test
    public void channelAndIdMakeTheKey() {
        assertEquals("-12:3", AlertStates.key(-12, 3));
    }

    @Test
    public void theNewestWaitingMatchComesFirstAndNoneWaitsAfterwards() {
        states.add("m1", State.WAITING);
        states.add("m2", State.WAITING);
        states.add("n3", State.SILENT);
        assertStep(Show.RING_WAITING, 1, 5000, next(list("n3", "m2", "m1"), NONE, false, 0));
        assertSame(State.ANNOUNCED, states.get("m1"));
        assertSame(State.ANNOUNCED, states.get("m2"));
        assertSame(State.SILENT, states.get("n3"));
    }

    @Test
    public void aMatchThatIsNotListedDoesNotRing() {
        states.add("m1", State.WAITING);
        assertStep(Show.AS_ASKED, 0, 0, next(list("p2"), NONE, false, 0));
        assertSame(State.WAITING, states.get("m1"));
    }

    // it has a state as soon as it arrives, and is listed a moment later
    @Test
    public void aRingAnnouncesOnlyWhatIsListed() {
        states.add("m1", State.WAITING);
        states.add("m2", State.WAITING);
        states.add("n3", State.SILENT);
        assertStep(Show.RING_WAITING, 0, 0, next(list("m1"), list("m1"), true, 1000));
        assertSame(State.WAITING, states.get("m2"));
        assertStep(Show.AS_ASKED, 0, 0, next(list("p4", "m1"), list("p4"), true, 1100));
        assertSame(State.WAITING, states.get("m2"));
        assertStep(Show.RING_WAITING, 1, 5000, next(list("n3", "m2", "p4", "m1"), list("m2", "n3"), true, 1200));
    }

    @Test
    public void whatSoundedInTheOpenChatDoesNotRingLater() {
        states.add("m1", State.WAITING);
        states.add("n2", State.SILENT);
        for (String key : list("m1", "n2", "p3")) {
            states.announce(key);
        }
        assertSame(State.ANNOUNCED, states.get("m1"));
        assertSame(State.SILENT, states.get("n2"));
        assertNull(states.get("p3"));
    }

    @Test
    public void aMatchRingsOnceWhenItsLiveCopyArrives() {
        states.add("m1", State.WAITING);
        assertStep(Show.RING_WAITING, 0, 0, next(list("m1"), list("m1"), true, 1000));
        states.add("m1", State.ANNOUNCED);
        assertStep(Show.LATER, 0, 4900, next(list("m1"), list("m1"), true, 1100));
        assertStep(Show.LATER, 0, 4900, next(list("m1"), NONE, false, 1100));
        assertStep(Show.AS_ASKED, 0, 0, next(list("m1"), NONE, false, 6000));
    }

    @Test
    public void aRingLastsExactlyFiveSeconds() {
        states.add("m1", State.WAITING);
        next(list("m1"), NONE, true, 1000);
        assertStep(Show.LATER, 0, 1, next(list("p2", "m1"), NONE, false, 5999));
        assertStep(Show.AS_ASKED, 0, 0, next(list("p2", "m1"), NONE, false, 6000));
    }

    @Test
    public void aRingEndsWhenItsMessageIsNoLongerListed() {
        states.add("m1", State.WAITING);
        next(list("m1", "p0"), NONE, true, 1000);
        assertStep(Show.AS_ASKED, 0, 0, next(list("p0"), NONE, false, 1100));
    }

    @Test
    public void aNormalMessageRingsWhileAMatchRings() {
        states.add("m1", State.WAITING);
        next(list("m1"), NONE, true, 1000);
        assertStep(Show.AS_ASKED, 0, 0, next(list("p2", "m1"), list("p2"), true, 2000));
        // now p2 rings, and Telegram decides about its own refreshes
        assertStep(Show.AS_ASKED, 0, 0, next(list("p2", "m1"), NONE, false, 2100));
    }

    @Test
    public void theNewestDelayedMessageWithoutStateRingsBelowANonMatch() {
        states.add("n4", State.SILENT);
        states.add("m2", State.ANNOUNCED);
        List<String> listed = list("n4", "p3", "m2", "p1", "p0");
        assertStep(Show.RING_WAITING, 1, 5000, next(listed, list("p1", "p3", "n4", "m2"), true, 0));
        assertStep(Show.RING_WAITING, 3, 5000, next(listed, list("p1", "n4", "p9"), true, 0));
    }

    @Test
    public void aNonMatchWaitsWhileANormalMessageRings() {
        assertStep(Show.AS_ASKED, 0, 0, next(list("p1"), list("p1"), true, 1000));
        states.add("n2", State.SILENT);
        assertStep(Show.LATER, 0, 3000, next(list("n2", "p1"), list("n2"), true, 3000));
        assertStep(Show.AS_ASKED, 0, 0, next(list("n2", "p1"), NONE, false, 6000));
    }

    @Test
    public void aRowThreeRingIsNotAMatch() {
        states.add("n2", State.SILENT);
        assertStep(Show.RING_WAITING, 1, 5000, next(list("n2", "p1"), list("p1", "n2"), true, 1000));
        assertStep(Show.AS_ASKED, 0, 0, next(list("p1", "n2"), NONE, false, 2000));
    }

    @Test
    public void aSilentNotificationIsNotARing() {
        states.add("n1", State.SILENT);
        assertStep(Show.AS_ASKED, 0, 0, next(list("n1"), list("n1"), true, 1000));
        assertStep(Show.AS_ASKED, 0, 0, next(list("n1"), NONE, false, 1100));
        assertStep(Show.AS_ASKED, 0, 0, next(list("p2", "n1"), NONE, false, 1200));
        assertStep(Show.AS_ASKED, 0, 0, next(list("n1", "p2"), NONE, false, 1300));
    }

    @Test
    public void afterARestartNothingRingsAgain() {
        states.add("n3", State.SILENT);
        assertStep(Show.AS_ASKED, 0, 0, next(list("n3", "m2", "m1"), NONE, false, 0));
        assertStep(Show.AS_ASKED, 0, 0, next(list("m2", "m1"), NONE, false, 0));
    }

    // a push can ring while Telegram loads its list, and that list then comes without it
    @Test
    public void aRingLostInAReloadComesWithTheLiveCopy() {
        states.add("m2", State.WAITING);
        assertStep(Show.RING_WAITING, 0, 0, next(list("m2"), list("m2"), true, 1000));
        states.reloaded(list("m1"), 1050);
        assertStep(Show.AS_ASKED, 0, 0, next(list("m1"), NONE, false, 1050));
        states.add("m2", State.ANNOUNCED);
        assertStep(Show.RING_WAITING, 0, 0, next(list("m2", "m1"), list("m2"), true, 2000));
        assertStep(Show.LATER, 0, 4000, next(list("m2", "m1"), NONE, false, 3000));
    }

    @Test
    public void aRingThatSurvivesAReloadIsNotRepeated() {
        states.add("m2", State.WAITING);
        next(list("m2"), NONE, true, 1000);
        states.reloaded(list("m2", "m1"), 1050);
        assertSame(State.ANNOUNCED, states.get("m2"));
        assertStep(Show.LATER, 0, 4950, next(list("m2", "m1"), NONE, false, 1050));
    }

    @Test
    public void aReloadAfterTheRingChangesNothing() {
        states.add("m2", State.WAITING);
        next(list("m2"), NONE, true, 1000);
        states.reloaded(NONE, 6000);
        assertSame(State.ANNOUNCED, states.get("m2"));
    }

    @Test
    public void aReloadNeverGivesAStateToANormalMessage() {
        next(list("p1"), list("p1"), true, 1000);
        states.reloaded(NONE, 1050);
        assertNull(states.get("p1"));
    }

    // Telegram removes the whole notification when its first message is not after the dismissal
    @Test
    public void anOldMatchStaysBelowAnotherChatsMessage() {
        for (boolean wantsRing : new boolean[]{true, false}) {
            String match = "m" + wantsRing;
            states.add(match, State.WAITING);
            assertStep(Show.AS_ASKED, 0, 0,
                    nextAfterDismissal(list("p2", match), Arrays.asList(105, 100), list(match, "p2"), wantsRing));
            assertSame(State.ANNOUNCED, states.get(match));
        }
    }

    @Test
    public void anOldMatchAloneIsLeftToTelegram() {
        states.add("m1", State.WAITING);
        assertStep(Show.AS_ASKED, 0, 0, nextAfterDismissal(list("m1"), Arrays.asList(100), list("m1"), true));
        assertSame(State.ANNOUNCED, states.get("m1"));
    }

    @Test
    public void theNewestMatchThatIsNotOldRings() {
        states.add("m1", State.WAITING);
        states.add("m2", State.WAITING);
        states.add("m3", State.WAITING);
        assertStep(Show.RING_WAITING, 1, 5000,
                nextAfterDismissal(list("m3", "m2", "m1"), Arrays.asList(100, 101, 99), NONE, true));
        for (String match : list("m1", "m2", "m3")) {
            assertSame(State.ANNOUNCED, states.get(match));
        }
    }

    @Test
    public void anOldNormalMessageStaysBelowANonMatch() {
        states.add("n3", State.SILENT);
        assertStep(Show.AS_ASKED, 0, 0,
                nextAfterDismissal(list("n3", "p1"), Arrays.asList(105, 100), list("p1", "n3"), true));
        assertStep(Show.RING_WAITING, 2, 5000,
                nextAfterDismissal(list("n3", "p1", "p2"), Arrays.asList(105, 100, 101), list("p2", "p1", "n3"), true));
    }

    @Test
    public void anOldMatchStopsWaitingWhileAnotherRings() {
        states.add("m2", State.WAITING);
        next(list("m2"), NONE, true, 1000);
        states.add("m1", State.WAITING);
        assertStep(Show.LATER, 0, 4000, nextAfterDismissal(list("m2", "m1"), Arrays.asList(105, 100), NONE, false));
        assertSame(State.ANNOUNCED, states.get("m1"));
    }

    @Test
    public void withoutStatesADismissalChangesNothing() {
        for (boolean wantsRing : new boolean[]{true, false}) {
            for (List<Integer> dates : Arrays.asList(Arrays.asList(105, 100), Arrays.asList(100, 105), Arrays.asList(100, 99))) {
                assertStep(Show.AS_ASKED, 0, 0,
                        nextAfterDismissal(list("p2", "p1"), dates, list("p1", "p2"), wantsRing));
            }
        }
    }

    // Telegram reads the first message as the newest one: "mark as read" would stop at the match
    @Test
    public void aMatchBelowANonMatchIsFirstOnlyWhileItRings() {
        states.add("m1", State.WAITING);
        states.add("n2", State.SILENT);
        List<String> listed = new ArrayList<>(list("n2", "m1", "p0"));
        Step ring = next(listed, list("n2", "m1"), true, 1000);
        assertStep(Show.RING_WAITING, 1, 5000, ring);
        assertEquals(list("m1", "n2", "p0"), build(ring, listed));
        assertEquals(list("n2", "m1", "p0"), listed);

        assertStep(Show.LATER, 0, 3000, next(listed, NONE, false, 3000));
        Step refresh = next(listed, NONE, false, 6000);
        assertStep(Show.AS_ASKED, 0, 0, refresh);
        assertEquals(list("n2", "m1", "p0"), build(refresh, listed));
    }

    @Test
    public void aMatchBelowAnotherChatsMessageIsFirstOnlyWhileItRings() {
        states.add("m1", State.WAITING);
        List<String> listed = new ArrayList<>(list("p2", "m1"));
        Step ring = next(listed, list("p2", "m1"), true, 1000);
        assertStep(Show.RING_WAITING, 1, 5000, ring);
        assertEquals(list("m1", "p2"), build(ring, listed));
        assertEquals(list("p2", "m1"), listed);
        Step refresh = next(listed, NONE, false, 6000);
        assertStep(Show.AS_ASKED, 0, 0, refresh);
        assertEquals(list("p2", "m1"), build(refresh, listed));
    }

    @Test
    public void aSecondMatchRingsWhileARefreshIsScheduled() {
        states.add("m1", State.WAITING);
        states.add("n2", State.SILENT);
        List<String> listed = new ArrayList<>(list("n2", "m1"));
        build(next(listed, list("n2", "m1"), true, 1000), listed);

        // the newest of all: this notification is right, and needs no refresh
        states.add("m3", State.WAITING);
        listed.add(0, "m3");
        Step second = next(listed, list("m3"), true, 3000);
        assertStep(Show.RING_WAITING, 0, 0, second);
        assertEquals(list("m3", "n2", "m1"), build(second, listed));
        assertStep(Show.LATER, 0, 2000, next(listed, NONE, false, 6000));

        // below a non-match: its refresh counts from its own ring
        states.add("m4", State.WAITING);
        states.add("n5", State.SILENT);
        listed.addAll(0, list("n5", "m4"));
        Step third = next(listed, list("n5", "m4"), true, 7000);
        assertStep(Show.RING_WAITING, 1, 5000, third);
        assertEquals(list("m4", "n5", "m3", "n2", "m1"), build(third, listed));
        assertEquals(list("n5", "m4", "m3", "n2", "m1"), listed);
        assertStep(Show.LATER, 0, 1000, next(listed, NONE, false, 11000));
        assertStep(Show.AS_ASKED, 0, 0, next(listed, NONE, false, 12000));
    }

    @Test
    public void aNormalMessageBelowANonMatchIsFirstOnlyWhileItRings() {
        states.add("n2", State.SILENT);
        states.add("n3", State.SILENT);
        List<String> listed = new ArrayList<>(list("n3", "n2", "p1"));
        Step ring = next(listed, list("n3", "n2", "p1"), true, 1000);
        assertStep(Show.RING_WAITING, 2, 5000, ring);
        assertEquals(list("p1", "n3", "n2"), build(ring, listed));
        assertEquals(list("n3", "n2", "p1"), listed);
        assertStep(Show.LATER, 0, 4000, next(listed, NONE, false, 2000));
        Step refresh = next(listed, NONE, false, 6000);
        assertStep(Show.AS_ASKED, 0, 0, refresh);
        assertEquals(list("n3", "n2", "p1"), build(refresh, listed));
    }

    @Test
    public void withoutAMoveNothingIsPutBack() {
        states.add("m2", State.WAITING);
        List<String> listed = new ArrayList<>(list("m2", "p1"));
        for (Step step : Arrays.asList(next(listed, list("m2"), true, 1000), next(listed, NONE, false, 2000),
                next(listed, NONE, false, 6000), next(listed, list("p1"), true, 7000))) {
            assertEquals(list("m2", "p1"), build(step, listed));
            assertEquals(list("m2", "p1"), listed);
            assertFalse(step.putBack(listed));
        }
    }

    // Telegram can empty its list while it shows, and showing can fail
    @Test
    public void aListThatChangedIsLeftAlone() {
        states.add("m1", State.WAITING);
        List<String> listed = new ArrayList<>(list("n3", "n2", "m1"));
        Step step = next(listed, NONE, true, 1000);
        step.toFront(listed);
        assertEquals(list("m1", "n3", "n2"), listed);

        List<String> empty = new ArrayList<>();
        assertFalse(step.putBack(empty));
        assertEquals(NONE, empty);
        List<String> newer = new ArrayList<>(list("p4", "m1", "n3", "n2"));
        assertFalse(step.putBack(newer));
        assertEquals(list("p4", "m1", "n3", "n2"), newer);
        List<String> shorter = new ArrayList<>(list("m1", "n2"));
        assertTrue(step.putBack(shorter));
        assertEquals(list("n2", "m1"), shorter);

        assertTrue(step.putBack(listed));
        assertEquals(list("n3", "n2", "m1"), listed);
    }

    @Test
    public void anOldMatchDoesNotCountAsWaiting() {
        states.add("m1", State.WAITING);
        states.add("m2", State.WAITING);
        states.add("m3", State.ANNOUNCED);
        states.add("n4", State.SILENT);
        List<String> listed = list("p5", "n4", "m3", "m1");
        assertFalse(states.isMatchWaiting(listed, Arrays.asList(105, 104, 103, 100), 100));
        assertTrue(states.isMatchWaiting(listed, Arrays.asList(105, 104, 103, 101), 100));
        assertFalse(states.isMatchWaiting(NONE, Collections.emptyList(), 0));
        // asking changes nothing
        assertSame(State.WAITING, states.get("m1"));
    }

    @Test
    public void aMatchRingsWhenTheAppHasShownNothingForAWhile() {
        states.add("m1", State.WAITING);
        assertRingIn(1000, nextAfterShow(1000, list("m1"), list("m1"), true, 1500));
        // asking again does not move the ring
        assertRingIn(1, nextAfterShow(1000, list("m1"), NONE, false, 2499));
        assertSame(State.WAITING, states.get("m1"));
        assertStep(Show.RING_WAITING, 0, 0, nextAfterShow(1000, list("m1"), NONE, false, 2500));
        assertSame(State.ANNOUNCED, states.get("m1"));
    }

    @Test
    public void aSecondMatchRightAfterARingRingsToo() {
        states.add("m1", State.WAITING);
        assertStep(Show.RING_WAITING, 0, 0, next(list("m1"), list("m1"), true, 1000));
        states.add("m2", State.WAITING);
        assertRingIn(1440, nextAfterShow(1040, list("m2", "m1"), list("m2"), true, 1100));
        assertStep(Show.RING_WAITING, 0, 0, nextAfterShow(1040, list("m2", "m1"), NONE, false, 2540));
    }

    @Test
    public void aNonMatchWaitsWithTheMatch() {
        states.add("m1", State.WAITING);
        states.add("n2", State.SILENT);
        assertRingIn(1400, nextAfterShow(1000, list("m1"), list("m1"), true, 1100));
        assertRingIn(1300, nextAfterShow(1000, list("n2", "m1"), list("n2"), true, 1200));
        Step ring = nextAfterShow(1000, list("n2", "m1"), NONE, false, 2500);
        assertStep(Show.RING_WAITING, 1, 5000, ring);
        assertFalse(ring.willRing);
    }

    @Test
    public void nothingWaitsForAMatchThatWasRead() {
        states.add("m1", State.WAITING);
        assertRingIn(1400, nextAfterShow(1000, list("m1", "p0"), list("m1"), true, 1100));
        assertStep(Show.AS_ASKED, 0, 0, nextAfterShow(1000, list("p0"), NONE, false, 1200));
        // below another match that is ringing, the refresh waits for that one
        states.add("m2", State.WAITING);
        next(list("m2", "p0"), NONE, true, 3000);
        states.add("m3", State.WAITING);
        assertRingIn(1430, nextAfterShow(3030, list("m3", "m2", "p0"), list("m3"), true, 3100));
        Step silent = nextAfterShow(3030, list("m2", "p0"), NONE, false, 3200);
        assertStep(Show.LATER, 0, 4800, silent);
        assertFalse(silent.willRing);
    }

    // a known limit: Telegram asks for a ring only once, and here nothing is left that rings
    @Test
    public void aNormalMessageStaysSilentWhenTheMatchItWaitedWithIsRead() {
        states.add("m1", State.WAITING);
        assertRingIn(1300, nextAfterShow(1000, list("p2", "m1"), list("p2", "m1"), true, 1200));
        assertStep(Show.AS_ASKED, 0, 0, nextAfterShow(1000, list("p2"), NONE, false, 1300));
    }

    @Test
    public void aMatchThatIsDismissedWhileItWaitsDoesNotRing() {
        states.add("m2", State.WAITING);
        assertRingIn(500, states.next(list("m2", "p1"), Arrays.asList(100, 99), NONE, true, 0, 2000, 1000));
        assertStep(Show.AS_ASKED, 0, 0, states.next(list("m2", "p1"), Arrays.asList(100, 99), NONE, false, 100, 2100, 1000));
        assertSame(State.ANNOUNCED, states.get("m2"));
    }

    @Test
    public void onlyARingReplacesARefreshThatIsScheduled() {
        states.add("m1", State.WAITING);
        Step ring = nextAfterShow(1000, list("m1"), NONE, true, 1500);
        assertEquals(1000, ring.refreshIn(false));
        assertEquals(1000, ring.refreshIn(true));
        next(list("m1"), NONE, true, 3000);
        Step silent = next(list("p2", "m1"), NONE, false, 4000);
        assertEquals(4000, silent.refreshIn(false));
        assertEquals(0, silent.refreshIn(true));
        Step noRefresh = next(list("p2", "m1"), NONE, false, 9000);
        assertEquals(0, noRefresh.refreshIn(false));
    }

    // another user can log in to the same account slot
    @Test
    public void clearingForgetsEverything() {
        states.add("n1", State.SILENT);
        states.add("m3", State.WAITING);
        next(list("m3", "n1"), NONE, true, 1000);
        states.add("m4", State.WAITING);
        states.clear();
        for (String key : list("n1", "m3", "m4")) {
            assertNull(states.get(key));
        }
        states.reloaded(NONE, 1100);
        assertNull(states.get("m3"));
        assertStep(Show.AS_ASKED, 0, 0, next(list("m3", "n1"), NONE, false, 1200));
        assertStep(Show.AS_ASKED, 0, 0, next(list("n1", "m3"), list("n1"), true, 1300));
    }

    @Test
    public void withoutStatesTelegramDecides() {
        for (long now = 1000; now < 9000; now += 1000) {
            assertStep(Show.AS_ASKED, 0, 0, next(list("p" + now, "p0"), list("p0"), true, now));
            assertStep(Show.AS_ASKED, 0, 0, next(list("p0", "p" + now), NONE, false, now + 100));
        }
    }
}
