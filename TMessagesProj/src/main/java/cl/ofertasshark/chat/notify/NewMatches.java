package cl.ofertasshark.chat.notify;

import java.util.List;
import java.util.Set;

import cl.ofertasshark.chat.filter.UnseenMatches;
import cl.ofertasshark.chat.notify.AlertStates.State;

/**
 * Gives new matches their state and stores them. The push and the live copy of an alert can come at once: only one
 * may find it new, and the ANNOUNCED of the other must not come first. So both steps are under one lock. It is this
 * object and not the states, because the notification queue needs those while the disk is written.
 */
final class NewMatches {

    /** UnseenMatches for one account. */
    interface Store {
        Set<Integer> newIds(long dialogId, List<UnseenMatches.Match> matches);

        void remember(long dialogId, List<UnseenMatches.Match> matches);
    }

    private final AlertStates states;
    private final Store store;

    NewMatches(AlertStates states, Store store) {
        this.states = states;
        this.store = store;
    }

    synchronized void add(long dialogId, List<UnseenMatches.Match> matches) {
        Set<Integer> newIds = store.newIds(dialogId, matches);
        // before the write: Telegram can load a stored match at once, and without a state it would be listed silently
        for (UnseenMatches.Match match : matches) {
            states.add(AlertStates.key(dialogId, match.id), newIds.contains(match.id) ? State.WAITING : State.ANNOUNCED);
        }
        if (!newIds.isEmpty()) {
            store.remember(dialogId, matches);
        }
    }
}
