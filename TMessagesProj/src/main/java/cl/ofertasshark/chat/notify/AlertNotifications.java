package cl.ofertasshark.chat.notify;

import android.content.Context;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.collection.LongSparseArray;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.SQLite.SQLiteDatabase;
import org.telegram.SQLite.SQLiteException;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.support.LongSparseIntArray;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.TLGen_Peer_peerChannel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import cl.ofertasshark.chat.filter.AlertFilter;
import cl.ofertasshark.chat.filter.FilterStore;
import cl.ofertasshark.chat.filter.UnseenMatches;
import cl.ofertasshark.chat.notify.AlertStates.State;

/**
 * What Telegram's NotificationsController asks before it counts, shows or rings. One per account.
 * When something fails here, the message or the notification is handled as in Telegram.
 */
public final class AlertNotifications {

    /** How long a sound is protected from a silent refresh. */
    public static final long RING_MS = 5000;
    /**
     * A match rings only when the app has shown nothing for this long. Android refuses updates above 5 per second and mutes
     * a sound less than 1 s after the last one. It counts from when it handled them, up to 0.4 s after we sent them.
     */
    static final long QUIET_MS = 1500;

    private final int account;
    private final AlertStates states = new AlertStates();
    private final NewMatches newMatches = new NewMatches(states, new NewMatches.Store() {
        @Override
        public Set<Integer> newIds(long dialogId, List<UnseenMatches.Match> matches) {
            return UnseenMatches.newIds(account, dialogId, matches);
        }

        @Override
        public void remember(long dialogId, List<UnseenMatches.Match> matches) {
            UnseenMatches.remember(account, dialogId, matches);
        }
    });

    // only used on the notification queue, which all accounts share
    private static long lastShow = -QUIET_MS;
    private AlertStates.Step step;
    private PowerManager.WakeLock wakeLock;
    private int reloadKept, reloadDropped;

    public AlertNotifications(int account) {
        this.account = account;
    }

    /** True for a channel that does not notify its non-matches at all. Never fails: Telegram loads its unread messages with it. */
    public static boolean dropsAlerts(int account, long dialogId) {
        try {
            AlertFilter filter = FilterStore.get(account, dialogId);
            return filter.isActive() && filter.mode == AlertFilter.Mode.DROP;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    /** Runs before Telegram counts or saves anything, on the thread that brings the messages. */
    public void onNewMessages(ArrayList<MessageObject> messages, boolean isFcm) {
        Map<Long, List<UnseenMatches.Match>> matches = new HashMap<>();
        for (Iterator<MessageObject> iterator = messages.iterator(); iterator.hasNext(); ) {
            if (isDropped(iterator.next(), isFcm, matches)) {
                iterator.remove();
            }
        }
        for (Map.Entry<Long, List<UnseenMatches.Match>> channel : matches.entrySet()) {
            try {
                newMatches.add(channel.getKey(), channel.getValue());
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }

    /** Decides about a new message. Adds a match to those of its channel, which are stored together. */
    private boolean isDropped(MessageObject message, boolean isFcm, Map<Long, List<UnseenMatches.Match>> found) {
        try {
            AlertFilter filter = filterOf(message);
            if (filter == null) {
                return false;
            }
            boolean matches = filter.matches(message.messageOwner.message);
            boolean drop = !matches && filter.mode == AlertFilter.Mode.DROP;
            if (matches) {
                found.computeIfAbsent(message.getDialogId(), id -> new ArrayList<>()).add(new UnseenMatches.Match(
                        message.getId(), message.messageOwner.date, message.messageOwner.message));
            } else if (!drop) {
                states.add(key(message), State.SILENT);
            }
            if (TestLog.isOn()) {
                TestLog.message(account, matches ? "notify" : drop ? "drop" : "silent", message,
                        "source=" + (isFcm ? "push" : "live")
                                + " lateS=" + (System.currentTimeMillis() / 1000 - message.messageOwner.date));
            }
            return drop;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    public boolean isSilent(MessageObject message) {
        return states.get(key(message)) == State.SILENT;
    }

    /** The message sounded in the open chat, so it must not ring when Telegram lists it later. */
    public void onChatSound(MessageObject message) {
        states.announce(key(message));
        if (TestLog.isOn()) {
            TestLog.message(account, "chat-sound", message, null);
        }
    }

    /** False for a message that must not be listed again. A match gets no state, so it does not ring again. */
    public boolean keepOnReload(MessageObject message) {
        try {
            AlertFilter filter = filterOf(message);
            if (filter == null) {
                return true;
            }
            boolean matches = filter.matches(message.messageOwner.message);
            boolean drop = !matches && filter.mode == AlertFilter.Mode.DROP;
            if (drop) {
                reloadDropped++;
            } else {
                reloadKept++;
            }
            if (!matches && !drop) {
                states.add(key(message), State.SILENT);
            }
            if (TestLog.isOn()) {
                TestLog.message(account, matches ? "reload-notify" : drop ? "reload-drop" : "silent", message,
                        matches || drop ? null : "source=reload");
            }
            return !drop;
        } catch (Exception e) {
            FileLog.e(e);
            return true;
        }
    }

    /** A saved push of an alert that this reload already listed. Telegram would count it twice. */
    public boolean isSecondCopy(MessageObject push, ArrayList<MessageObject> listed) {
        try {
            return filterOf(push) != null && keys(listed).contains(key(push));
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    /** Runs when Telegram has built its list again and is about to show it. */
    public void onReloaded(ArrayList<MessageObject> pushMessages) {
        try {
            states.reloaded(keys(pushMessages), SystemClock.elapsedRealtime());
            if (TestLog.isOn()) {
                TestLog.event("reload", 0, 0, "kept=" + reloadKept + " dropped=" + reloadDropped + " account=" + account);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        reloadKept = reloadDropped = 0;
    }

    /** Adds the unread matches that Telegram did not load. Runs on the storage queue. */
    public void addUnseen(ArrayList<TLRPC.Message> messages, LongSparseArray<Integer> pushDialogs,
                          ArrayList<Long> chatsToLoad, SQLiteDatabase database) {
        for (long dialogId : FilterStore.activeChannels(account)) {
            try {
                addUnseen(dialogId, messages, pushDialogs, chatsToLoad, database);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
        // the order of Telegram's own query
        Collections.sort(messages, (a, b) -> a.date != b.date ? Integer.compare(b.date, a.date) : Integer.compare(b.id, a.id));
    }

    private void addUnseen(long dialogId, ArrayList<TLRPC.Message> messages, LongSparseArray<Integer> pushDialogs,
                           ArrayList<Long> chatsToLoad, SQLiteDatabase database) {
        Integer inboxMax = inboxMax(dialogId, database);
        // not in the chat list: the user left the channel
        if (inboxMax == null) {
            return;
        }
        List<UnseenMatches.Match> unseen = UnseenMatches.unread(account, dialogId, inboxMax);
        if (unseen.isEmpty()) {
            return;
        }
        Set<Integer> loaded = new HashSet<>();
        for (TLRPC.Message message : messages) {
            if (message.dialog_id == dialogId) {
                loaded.add(message.id);
            }
        }
        List<TLRPC.Message> missing = new ArrayList<>();
        for (UnseenMatches.Match match : unseen) {
            if (!loaded.contains(match.id)) {
                missing.add(restore(dialogId, match));
            }
        }
        // nothing can fail from here on: Telegram's lists change together or not at all
        messages.addAll(missing);
        if (!chatsToLoad.contains(-dialogId)) {
            chatsToLoad.add(-dialogId);
        }
        if (pushDialogs.get(dialogId) == null) {
            pushDialogs.put(dialogId, unseen.size());
        }
    }

    private static Integer inboxMax(long dialogId, SQLiteDatabase database) {
        SQLiteCursor cursor = null;
        try {
            cursor = database.queryFinalized("SELECT inbox_max FROM dialogs WHERE did = " + dialogId);
            return cursor.next() ? cursor.intValue(0) : null;
        } catch (SQLiteException e) {
            FileLog.e(e);
            return null;
        } finally {
            if (cursor != null) {
                cursor.dispose();
            }
        }
    }

    private static TLRPC.Message restore(long dialogId, UnseenMatches.Match match) {
        TLRPC.TL_message message = new TLRPC.TL_message();
        message.id = match.id;
        message.date = match.date;
        message.message = match.text;
        message.dialog_id = dialogId;
        message.peer_id = new TLGen_Peer_peerChannel();
        message.peer_id.channel_id = -dialogId;
        message.from_id = message.peer_id;
        message.post = true;
        message.unread = true;
        return message;
    }

    /**
     * True when the only news is more unread alerts in channels that drop them, and no match waits. Telegram
     * would show the notification again, and cancel the rings of other chats that are still waiting.
     */
    public boolean onlyDroppedAlerts(LongSparseIntArray update, LongSparseArray<Integer> pushDialogs,
                                     ArrayList<MessageObject> pushMessages) {
        try {
            for (int i = 0; i < update.size(); i++) {
                Integer current = pushDialogs.get(update.keyAt(i));
                if (!dropsAlerts(account, update.keyAt(i)) || update.valueAt(i) <= (current == null ? 0 : current)) {
                    return false;
                }
            }
            // the match can be part of this update, and then no other call may come to ring it
            return update.size() != 0 && !states.isMatchWaiting(keys(pushMessages), dates(pushMessages), dismissDate());
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    /** Decides about the notification Telegram is about to show, and puts the message that rings first. */
    public RingDecider.Show beforeShow(ArrayList<MessageObject> pushMessages, ArrayList<MessageObject> delayed,
                                       boolean notifyAboutLast) {
        step = null;
        if (pushMessages.isEmpty()) {
            return RingDecider.Show.AS_ASKED;
        }
        try {
            AlertStates.Step next = states.next(keys(pushMessages), dates(pushMessages), keys(delayed),
                    notifyAboutLast, dismissDate(), SystemClock.elapsedRealtime(), lastShow);
            if (next.show == RingDecider.Show.LATER && TestLog.isOn()) {
                TestLog.message(account, "later", pushMessages.get(0), "ms=" + next.wait + " ring=" + next.willRing);
            }
            next.toFront(pushMessages);
            step = next;
            return next.show;
        } catch (Exception e) {
            FileLog.e(e);
            return RingDecider.Show.AS_ASKED;
        }
    }

    /** Runs after Telegram showed it, or after LATER. Returns the milliseconds until the refresh to schedule now, or 0. */
    public long afterShow(ArrayList<MessageObject> pushMessages, boolean refreshScheduled) {
        if (step == null || step.show != RingDecider.Show.LATER) {
            lastShow = SystemClock.elapsedRealtime();
        }
        if (step == null || step.first > 0 && !step.putBack(pushMessages)) {
            return 0;
        }
        if (step.willRing) {
            stayAwake(step.wait + 1000); // a second to build the notification
        }
        return step.refreshIn(refreshScheduled);
    }

    /** Telegram waits a moment before it shows what came over the open connection. */
    public void onDelay(ArrayList<MessageObject> pushMessages, long ms) {
        try {
            if (states.isMatchWaiting(keys(pushMessages), dates(pushMessages), dismissDate())) {
                stayAwake(ms + 1000);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    /** Telegram lets the phone sleep right after LATER, and the ring would come when it wakes up. */
    private void stayAwake(long ms) {
        try {
            Context context = ApplicationLoader.applicationContext;
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ofertasshark:ring");
                wakeLock.setReferenceCounted(false);
            }
            wakeLock.acquire(ms);
            if (!pm.isInteractive()) {
                RingWaitService.start(context, ms);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    /** Another user can log in to this account slot. */
    public void clear() {
        states.clear();
    }

    /** The filter this message has to pass, or null. Only broadcast channels can have one. */
    private AlertFilter filterOf(MessageObject message) {
        if (message == null || message.messageOwner == null || message.messageOwner.action != null
                || message.isReactionPush || message.isStoryReactionPush || message.isStoryPush || message.isLiveStoryPush) {
            return null;
        }
        AlertFilter filter = FilterStore.get(account, message.getDialogId());
        return filter.isActive() ? filter : null;
    }

    private static String key(MessageObject message) {
        return AlertStates.key(message.getDialogId(), message.getId());
    }

    /** The one showTelegramNotification reads. */
    private int dismissDate() {
        return MessagesController.getNotificationsSettings(account).getInt("dismissDate", 0);
    }

    private static List<Integer> dates(ArrayList<MessageObject> messages) {
        List<Integer> dates = new ArrayList<>(messages.size());
        for (MessageObject message : messages) {
            dates.add(message.messageOwner.date);
        }
        return dates;
    }

    private static List<String> keys(ArrayList<MessageObject> messages) {
        List<String> keys = new ArrayList<>(messages.size());
        for (MessageObject message : messages) {
            keys.add(key(message));
        }
        return keys;
    }
}
