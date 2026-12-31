package cl.ofertasshark.chat.notify;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import cl.ofertasshark.chat.filter.UnseenMatches.Match;
import cl.ofertasshark.chat.notify.AlertStates.State;
import cl.ofertasshark.chat.notify.RingDecider.Show;

public class NewMatchesTest {

    private static final long CHANNEL = -100;

    private final ExecutorService threads = Executors.newCachedThreadPool();
    private final AlertStates states = new AlertStates();
    private final FakeStore store = new FakeStore();
    private final NewMatches matches = new NewMatches(states, store);

    private enum Step { CHECKED, WRITING, WRITTEN }

    /** Counts its writes. A test can do something at each step, or stop there as a slow disk does. */
    private static class FakeStore implements NewMatches.Store {

        private final Set<Integer> stored = new HashSet<>();
        int writes;

        void at(Step step) {
        }

        @Override
        public Set<Integer> newIds(long dialogId, List<Match> matches) {
            Set<Integer> ids = new HashSet<>();
            synchronized (stored) {
                for (Match match : matches) {
                    if (!stored.contains(match.id)) {
                        ids.add(match.id);
                    }
                }
            }
            at(Step.CHECKED);
            return ids;
        }

        @Override
        public void remember(long dialogId, List<Match> matches) {
            at(Step.WRITING);
            synchronized (stored) {
                writes++;
                for (Match match : matches) {
                    stored.add(match.id);
                }
            }
            at(Step.WRITTEN);
        }
    }

    @After
    public void stopThreads() {
        threads.shutdownNow();
    }

    private static List<Match> batch(int... ids) {
        List<Match> batch = new ArrayList<>();
        for (int id : ids) {
            batch.add(new Match(id, 1, "alert " + id));
        }
        return batch;
    }

    private static String key(int id) {
        return AlertStates.key(CHANNEL, id);
    }

    private Show show(AlertStates states, int id, long now) {
        List<String> listed = Collections.singletonList(key(id));
        return states.next(listed, Collections.singletonList(1), listed, true, 0, now, -AlertNotifications.QUIET_MS).show;
    }

    @Test
    public void aBatchIsStoredOnceAndEachMatchWaits() {
        matches.add(CHANNEL, batch(1, 2, 3, 2));
        assertEquals(1, store.writes);
        for (int id = 1; id <= 3; id++) {
            assertSame(State.WAITING, states.get(key(id)));
        }
    }

    @Test
    public void aStoredMatchIsAnnouncedAndNotStoredAgain() {
        store.stored.add(1);
        matches.add(CHANNEL, batch(1));
        assertSame(State.ANNOUNCED, states.get(key(1)));
        assertEquals(0, store.writes);
        matches.add(CHANNEL, batch(1, 2));
        assertSame(State.ANNOUNCED, states.get(key(1)));
        assertSame(State.WAITING, states.get(key(2)));
        assertEquals(1, store.writes);
    }

    // a reload lists what is stored, and rings a match only when it finds its state
    @Test
    public void aMatchHasItsStateBeforeItIsStored() {
        List<State> found = new ArrayList<>();
        new NewMatches(states, new FakeStore() {
            @Override
            void at(Step step) {
                if (step == Step.WRITING) {
                    found.add(states.get(key(1)));
                    found.add(states.get(key(2)));
                }
            }
        }).add(CHANNEL, batch(1, 2));
        assertEquals(Collections.nCopies(2, State.WAITING), found);
    }

    /** The first thread stops at this step until the second one is done, or has waited for it. */
    private void bringTwice(Step stop) throws Exception {
        CountDownLatch firstIsThere = new CountDownLatch(1), secondIsDone = new CountDownLatch(1);
        AlertStates states = new AlertStates();
        NewMatches matches = new NewMatches(states, new FakeStore() {
            @Override
            void at(Step step) {
                if (step == stop && firstIsThere.getCount() > 0) {
                    firstIsThere.countDown();
                    await(secondIsDone, 200);
                }
            }
        });
        Future<?> first = threads.submit(() -> matches.add(CHANNEL, batch(1)));
        assertTrue(await(firstIsThere, 5000));
        Future<?> second = threads.submit(() -> {
            matches.add(CHANNEL, batch(1));
            secondIsDone.countDown();
        });
        first.get(5, TimeUnit.SECONDS);
        second.get(5, TimeUnit.SECONDS);
        assertSame(stop.name(), State.WAITING, states.get(key(1)));
        assertSame(Show.RING_WAITING, show(states, 1, 1000));
        assertSame(Show.LATER, show(states, 1, 1100));
    }

    private static boolean await(CountDownLatch latch, long ms) {
        try {
            return latch.await(ms, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    public void thePushAndTheLiveCopyTogetherWaitOnce() throws Exception {
        for (Step stop : Step.values()) {
            bringTwice(stop);
        }
    }

    @Test
    public void theNotificationQueueDoesNotWaitForTheDisk() throws Exception {
        states.add(key(7), State.WAITING);
        List<Show> shown = new ArrayList<>();
        new NewMatches(states, new FakeStore() {
            @Override
            void at(Step step) {
                if (step != Step.WRITING) {
                    return;
                }
                try {
                    threads.submit(() -> {
                        assertNull(states.get("p"));
                        states.reloaded(Collections.singletonList(key(7)), 900);
                        shown.add(show(states, 7, 1000));
                    }).get(2, TimeUnit.SECONDS);
                } catch (InterruptedException | ExecutionException | TimeoutException e) {
                    throw new AssertionError("the notification queue waits", e);
                }
            }
        }).add(CHANNEL, batch(1));
        assertEquals(Collections.singletonList(Show.RING_WAITING), shown);
    }
}
