package cl.ofertasshark.chat.notify;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import cl.ofertasshark.chat.notify.AlertStates.State;
import cl.ofertasshark.chat.notify.AlertStates.Step;
import cl.ofertasshark.chat.notify.RingDecider.Show;

/** Random traffic through the real decisions and through Android's two limits. */
public class AndroidLimitTest {

    @Test
    public void everyMatchSoundsAndNoneWaitsLonger() {
        Phone phone = runAll(AlertNotifications.QUIET_MS);
        assertTrue(phone.rings > 10_000);
        assertEquals("in " + phone.rings + " rings", "refused 0, muted 0, late 0, never rang 0", phone.result());
    }

    /** Android's own limits are 1 s, but it can handle a post 0.4 s after we sent it. */
    @Test
    public void with1200MsAndroidWouldRefuseSome() {
        assertTrue(runAll(1200).refused > 0);
    }

    private static Phone runAll(long quiet) {
        Phone sum = new Phone(quiet, 0, 0, 0);
        for (int assistant : new int[]{0, 200}) {
            for (int accounts : new int[]{1, 2, 4}) {
                for (int chats = 1; chats <= 7; chats++) {
                    Phone phone = new Phone(quiet, assistant, accounts, chats);
                    phone.run(8000);
                    sum.rings += phone.rings;
                    sum.refused += phone.refused;
                    sum.muted += phone.muted;
                    sum.late += phone.late;
                    sum.neverRang += phone.neverRang;
                }
            }
        }
        return sum;
    }

    /**
     * NotificationManagerService with its RateEstimator and AlertRateLimiter. It handles a post up to 200 ms after
     * notify(), or 200 ms later still when the phone has a notification assistant. Both limits count from then.
     */
    private static final class Android {
        final ArrayDeque<Runnable> sent = new ArrayDeque<>();
        final ArrayDeque<Long> handledAt = new ArrayDeque<>();
        final Set<String> there = new HashSet<>();
        double interval = 1000;
        long lastPost = -1;
        long lastSound = -1000;

        /** False when an update comes above 5 per second. A new notification is never refused. */
        boolean notify(String id, Runnable sound, long now, long handled) {
            handleUntil(now);
            if (there.contains(id) && intervalAt(now) < 0.2) {
                return false;
            }
            send(handled, () -> {
                interval = intervalAt(handledAt.peek());
                lastPost = handledAt.peek();
                there.add(id);
                if (sound != null) {
                    sound.run();
                }
            });
            return true;
        }

        void cancel(String id, long handled) {
            send(handled, () -> there.remove(id));
        }

        /** False when it is muted. */
        boolean sounds() {
            if (handledAt.peek() - lastSound < 1000) {
                return false;
            }
            lastSound = handledAt.peek();
            return true;
        }

        private void send(long at, Runnable work) {
            handledAt.add(handledAt.isEmpty() ? at : Math.max(at, handledAt.getLast()));
            sent.add(work);
        }

        void handleUntil(long now) {
            while (!sent.isEmpty() && handledAt.peek() <= now) {
                sent.peek().run();
                sent.remove();
                handledAt.remove();
            }
        }

        private double intervalAt(long now) {
            return lastPost < 0 ? interval : 0.8 * interval + 0.2 * Math.max((now - lastPost) / 1000.0, 0.0005);
        }
    }

    /** The app: one queue and one Android for all accounts. */
    private static final class Phone {
        static final long NEVER = Long.MAX_VALUE;

        final Random random;
        final Android android = new Android();
        final List<Account> accounts = new ArrayList<>();
        final long quiet;
        final int assistant;
        final int chats;
        long now;
        long lastShow;
        int rings, refused, muted, late, neverRang;

        Phone(long quiet, int assistant, int accounts, int chats) {
            random = new Random(1000 * assistant + 100 * accounts + chats);
            this.quiet = quiet;
            this.assistant = assistant;
            this.chats = chats;
            lastShow = -quiet;
            for (int i = 0; i < accounts; i++) {
                this.accounts.add(new Account(i));
            }
        }

        String result() {
            return "refused " + refused + ", muted " + muted + ", late " + late + ", never rang " + neverRang;
        }

        void run(int events) {
            long next = 0;
            while (true) {
                Account first = accounts.get(0);
                for (Account account : accounts) {
                    first = account.wakesAt() < first.wakesAt() ? account : first;
                }
                if (events > 0 && next <= first.wakesAt()) {
                    now = Math.max(now, next);
                    accounts.get(random.nextInt(accounts.size())).arrive();
                    next += pause();
                    events--;
                } else if (first.wakesAt() != NEVER) {
                    now = Math.max(now, first.wakesAt());
                    first.wake();
                } else {
                    break;
                }
            }
            android.handleUntil(NEVER);
            for (Account account : accounts) {
                neverRang += account.waiting.size();
            }
        }

        private int pause() {
            return random.nextInt(new int[]{1, 50, 1500, 60_000}[random.nextInt(4)]);
        }

        private long handled() {
            return now + assistant + random.nextInt(201);
        }

        private final class Account {
            final int slot;
            final AlertStates states = new AlertStates();
            final List<String> listed = new ArrayList<>(); // chat:id, newest first
            final List<String> delayed = new ArrayList<>();
            /** Matches that did not ring yet, and since when they could. */
            final Map<String, Long> waiting = new HashMap<>();
            Set<String> shown = new LinkedHashSet<>();
            long refreshAt = NEVER;
            long delayAt = NEVER;
            int id;

            Account(int slot) {
                this.slot = slot;
            }

            void arrive() {
                int kind = random.nextInt(4);
                if (kind == 0) { // an unread count changed
                    show(false);
                    return;
                }
                String key = (random.nextInt(20) == 0 ? "new" + id : "chat" + random.nextInt(chats)) + ":" + ++id;
                if (kind != 1) {
                    states.add(key, kind == 2 ? State.WAITING : State.SILENT);
                }
                listed.add(0, key);
                delayed.add(key);
                if (random.nextBoolean()) { // a push
                    show(true);
                    delayed.clear();
                } else { // live: Telegram waits before it shows
                    delayAt = now + (random.nextBoolean() ? 1000 : 3000);
                }
            }

            long wakesAt() {
                return Math.min(refreshAt, delayAt);
            }

            void wake() {
                if (refreshAt <= delayAt) {
                    refreshAt = NEVER;
                    show(false);
                } else {
                    delayAt = NEVER;
                    if (!delayed.isEmpty()) {
                        show(true);
                        delayed.clear();
                    }
                }
            }

            private void show(boolean wantsRing) {
                if (listed.isEmpty()) {
                    lastShow = now;
                    return;
                }
                for (String key : listed) {
                    if (states.get(key) == State.WAITING) {
                        waiting.putIfAbsent(key, now);
                    }
                }
                boolean newestSilent = states.get(listed.get(0)) == State.SILENT;
                Step step = states.next(listed, Collections.nCopies(listed.size(), 1), delayed, wantsRing, 0, now,
                        lastShow + quiet - AlertNotifications.QUIET_MS);
                if (step.show != Show.LATER) {
                    refreshAt = NEVER;
                    boolean match = step.show == Show.RING_WAITING && !waiting.isEmpty();
                    if (match) {
                        rings++;
                        for (long since : waiting.values()) {
                            late += now > Math.max(since, lastShow + quiet) ? 1 : 0;
                        }
                        waiting.clear();
                        listed.subList(Math.min(30, listed.size()), listed.size()).clear();
                    }
                    post(match, step.show == Show.RING_WAITING || wantsRing && !newestSilent);
                    lastShow = now;
                }
                long wait = step.refreshIn(refreshAt != NEVER);
                if (wait > 0) {
                    refreshAt = now + wait;
                }
            }

            /** The main notification, the only one with a sound, and then up to 7 chats. */
            private void post(boolean match, boolean ring) {
                now += random.nextInt(100);
                boolean accepted = android.notify(slot + "", !ring ? null : () -> {
                    if (!android.sounds() && match) {
                        muted++;
                    }
                }, now, handled());
                if (match && !accepted) {
                    refused++;
                }
                Set<String> before = shown;
                shown = new LinkedHashSet<>();
                for (String key : listed) {
                    if (shown.size() < 7) {
                        shown.add(key.substring(0, key.indexOf(':')));
                    }
                }
                before.removeAll(shown);
                for (String chat : before) {
                    android.cancel(slot + chat, handled());
                }
                for (String chat : shown) {
                    now += 1 + random.nextInt(5);
                    android.notify(slot + chat, null, now, handled());
                }
            }
        }
    }
}
