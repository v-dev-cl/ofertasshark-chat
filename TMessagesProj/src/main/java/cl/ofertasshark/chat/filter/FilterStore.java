package cl.ofertasshark.chat.filter;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/** Each channel's filter, saved on the phone for the account that set it. */
public final class FilterStore {

    // read by the push thread, the notification queue and the storage queue
    private static final ConcurrentHashMap<String, AlertFilter> CACHE = new ConcurrentHashMap<>();

    /** Never null. OFF until the account is loaded. */
    public static AlertFilter get(int account, long dialogId) {
        long userId = userId(account);
        if (userId == 0) {
            return AlertFilter.OFF;
        }
        AlertFilter filter = CACHE.get(userId + ":" + dialogId);
        return filter != null ? filter : load(userId, preferences(userId), dialogId);
    }

    private static AlertFilter load(long userId, SharedPreferences preferences, long dialogId) {
        AlertFilter filter = AlertFilter.fromJson(preferences.getString(Long.toString(dialogId), null));
        // not put: a set() made meanwhile wins
        AlertFilter newer = CACHE.putIfAbsent(userId + ":" + dialogId, filter);
        return newer != null ? newer : filter;
    }

    public static void set(int account, long dialogId, AlertFilter filter) {
        long userId = userId(account);
        if (userId == 0) {
            return;
        }
        preferences(userId).edit().putString(Long.toString(dialogId), filter.toJson()).apply();
        CACHE.put(userId + ":" + dialogId, filter);
        // last: from here on no new match of this channel is stored
        if (!filter.isActive()) {
            UnseenMatches.forget(account, dialogId);
        }
    }

    /** Channels whose filter isActive(). Never fails: Telegram loads its unread messages with it. */
    public static List<Long> activeChannels(int account) {
        try {
            long userId = userId(account);
            return userId == 0 ? new ArrayList<>() : activeChannels(userId, preferences(userId));
        } catch (Exception e) {
            FileLog.e(e);
            return new ArrayList<>();
        }
    }

    static List<Long> activeChannels(long userId, SharedPreferences preferences) {
        List<Long> channels = new ArrayList<>();
        for (String key : preferences.getAll().keySet()) {
            try {
                long dialogId = Long.parseLong(key);
                if (load(userId, preferences, dialogId).isActive()) {
                    channels.add(dialogId);
                }
            } catch (RuntimeException e) {
                // not a channel, or not a filter: the others still count
            }
        }
        return channels;
    }

    private static long userId(int account) {
        return UserConfig.getInstance(account).getClientUserId();
    }

    private static SharedPreferences preferences(long userId) {
        return ApplicationLoader.applicationContext.getSharedPreferences("shark_filters_" + userId,
                Context.MODE_PRIVATE);
    }
}
