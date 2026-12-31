package cl.ofertasshark.chat.notify;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What was decided about each post of a filtered channel, and what rang last. Messages are known by
 * key: Telegram replaces their objects. Used by the push thread, the main thread and the notification queue.
 */
final class AlertStates {

    enum State { SILENT, WAITING, ANNOUNCED }

    /** What to do with the notification that Telegram is about to show. */
    static final class Step {
        final RingDecider.Show show;
        /** Position of the message that has to come first. */
        final int first;
        /** Milliseconds until the notification has to be refreshed, or 0. */
        final long wait;
        /** A match is waiting for that refresh to ring. */
        final boolean willRing;
        private Object moved;

        private Step(RingDecider.Show show, int first, long wait, boolean willRing) {
            this.show = show;
            this.first = first;
            this.wait = wait;
            this.willRing = willRing;
        }

        /** Milliseconds until a refresh to schedule, or 0. One that is already scheduled stays, unless it is too late for a ring. */
        long refreshIn(boolean scheduled) {
            return scheduled && !willRing ? 0 : wait;
        }

        /** Only while Telegram builds the notification: it also takes the first message for the newest one. */
        <T> void toFront(List<T> list) {
            if (first > 0) {
                T message = list.remove(first);
                list.add(0, message);
                moved = message;
            }
        }

        /** False when nothing was moved, or when the list was emptied or changed meanwhile. */
        <T> boolean putBack(List<T> list) {
            if (moved == null || list.isEmpty() || list.get(0) != moved) {
                return false;
            }
            T message = list.remove(0);
            list.add(Math.min(first, list.size()), message);
            return true;
        }
    }

    private static final int MAX = 500;

    private final HashMap<String, State> states = new LinkedHashMap<String, State>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, State> eldest) {
            return size() > MAX;
        }
    };

    private String rangKey;
    private boolean rangIsMatch;
    private long rangAt;

    static String key(long dialogId, int messageId) {
        return dialogId + ":" + messageId;
    }

    synchronized State get(String key) {
        return states.get(key);
    }

    /** Only for a message without a state: a second copy changes nothing. */
    synchronized void add(String key, State state) {
        if (!states.containsKey(key)) {
            states.put(key, state);
        }
    }

    /** For a match that waits; anything else keeps its state. */
    synchronized void announce(String key) {
        if (states.get(key) == State.WAITING) {
            states.put(key, State.ANNOUNCED);
        }
    }

    /** Telegram built its list again. A match that was ringing and is not in it lost its sound: its live copy rings. */
    synchronized void reloaded(List<String> listed, long now) {
        if (rangIsMatch && now - rangAt < AlertNotifications.RING_MS && !listed.contains(rangKey)) {
            states.put(rangKey, State.WAITING);
        }
    }

    /** True when a listed match will ring. The parameters are those of next(). */
    synchronized boolean isMatchWaiting(List<String> listed, List<Integer> dates, int dismissDate) {
        for (int i = 0; i < listed.size(); i++) {
            if (states.get(listed.get(i)) == State.WAITING && !isDismissed(dates.get(i), dismissDate)) {
                return true;
            }
        }
        return false;
    }

    /** With such a message first, Telegram removes the whole notification. */
    private static boolean isDismissed(int date, int dismissDate) {
        return date <= dismissDate;
    }

    synchronized void clear() {
        states.clear();
        rangKey = null;
        rangIsMatch = false;
    }

    /**
     * @param listed      keys of pushMessages, newest first and not empty
     * @param dates       their dates, in seconds
     * @param dismissDate date of the first message in the last notification the user dismissed
     * @param lastShow    when the app last finished showing a notification, of any account
     */
    synchronized Step next(List<String> listed, List<Integer> dates, List<String> delayed, boolean wantsRing,
                           int dismissDate, long now, long lastShow) {
        int match = -1;
        int other = -1;
        for (int i = 0; i < listed.size() && match < 0; i++) {
            State state = states.get(listed.get(i));
            if (isDismissed(dates.get(i), dismissDate)) {
                announce(listed.get(i));
            } else if (state == State.WAITING) {
                match = i;
            } else if (state == null && other < 0 && delayed.contains(listed.get(i))) {
                other = i;
            }
        }
        long left = rangKey != null && listed.contains(rangKey) ? rangAt + AlertNotifications.RING_MS - now : 0;
        RingDecider.Recent recent = left <= 0 ? RingDecider.Recent.NOTHING
                : !rangIsMatch ? RingDecider.Recent.OTHER
                : rangKey.equals(listed.get(0)) ? RingDecider.Recent.NEWEST_MATCH : RingDecider.Recent.MATCH;
        boolean newestSilent = states.get(listed.get(0)) == State.SILENT;
        long ringIn = lastShow + AlertNotifications.QUIET_MS - now;

        RingDecider.Show show = RingDecider.decide(wantsRing, newestSilent, match >= 0, ringIn > 0, other >= 0, recent);
        if (show == RingDecider.Show.LATER) {
            return new Step(show, 0, match >= 0 ? ringIn : left, match >= 0);
        }
        int first = show != RingDecider.Show.RING_WAITING ? 0 : match >= 0 ? match : other;
        if (show == RingDecider.Show.RING_WAITING || wantsRing && !newestSilent) {
            rangKey = listed.get(first);
            rangIsMatch = match >= 0;
            rangAt = now;
            // only what is listed: a match that is still on its way there has its state already
            for (String key : listed) {
                announce(key);
            }
        }
        // the moved message goes back to its place, so what is shown now is wrong about the newest one
        return new Step(show, first, first > 0 ? AlertNotifications.RING_MS : 0, false);
    }
}
