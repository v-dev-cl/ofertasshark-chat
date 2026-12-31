package cl.ofertasshark.chat.filter;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The matching alerts of each channel that the user has not read, text included. */
public final class UnseenMatches {

    public static final class Match {
        public final int id, date;
        public final String text;

        public Match(int id, int date, String text) {
            this.id = id;
            this.date = date;
            this.text = text == null ? "" : text;
        }
    }

    // Telegram's own limit after a restart
    private static final int MAX = 50;

    /** The IDs that are not stored yet. */
    public static synchronized Set<Integer> newIds(int account, long dialogId, List<Match> matches) {
        return newIds(preferences(account), dialogId, matches);
    }

    static Set<Integer> newIds(SharedPreferences preferences, long dialogId, List<Match> matches) {
        Set<Integer> ids = new HashSet<>();
        for (Match match : matches) {
            ids.add(match.id);
        }
        if (preferences != null) {
            for (Match saved : read(preferences.getString(Long.toString(dialogId), null), Integer.MIN_VALUE)) {
                ids.remove(saved.id);
            }
        }
        return ids;
    }

    /** One write for all of them. */
    public static synchronized void remember(int account, long dialogId, List<Match> matches) {
        remember(preferences(account), dialogId, matches);
    }

    static void remember(SharedPreferences preferences, long dialogId, List<Match> matches) {
        if (preferences == null) {
            return;
        }
        String key = Long.toString(dialogId);
        String saved = preferences.getString(key, null);
        String added = add(saved, matches);
        if (added != saved) {
            // commit: Android may stop the app right after a push
            preferences.edit().putString(key, added).commit();
        }
    }

    /** For a channel whose filter is not active any more. */
    public static synchronized void forget(int account, long dialogId) {
        forget(preferences(account), dialogId);
    }

    static void forget(SharedPreferences preferences, long dialogId) {
        String key = Long.toString(dialogId);
        if (preferences != null && preferences.contains(key)) {
            preferences.edit().remove(key).commit();
        }
    }

    /** For a logout, while the account still has its user ID. */
    public static synchronized void forgetAll(int account) {
        forgetAll(preferences(account));
    }

    static void forgetAll(SharedPreferences preferences) {
        // without the check, a user without filters would get an empty file
        if (preferences != null && !preferences.getAll().isEmpty()) {
            preferences.edit().clear().commit();
        }
    }

    /** Matches after inboxMax, newest first. Forgets the rest. */
    public static synchronized List<Match> unread(int account, long dialogId, int inboxMax) {
        SharedPreferences preferences = preferences(account);
        if (preferences == null) {
            return new ArrayList<>();
        }
        String key = Long.toString(dialogId);
        String saved = preferences.getString(key, null);
        List<Match> unread = read(saved, inboxMax);
        if (unread.size() < read(saved, Integer.MIN_VALUE).size()) {
            if (unread.isEmpty()) {
                preferences.edit().remove(key).commit();
            } else {
                preferences.edit().putString(key, write(unread)).commit();
            }
        }
        return unread;
    }

    // newest first, no repeated ID, at most 50. The same string back when all of them are already there.
    static String add(String savedJson, List<Match> matches) {
        List<Match> all = read(savedJson, Integer.MIN_VALUE);
        Set<Integer> ids = new HashSet<>();
        for (Match saved : all) {
            ids.add(saved.id);
        }
        boolean changed = false;
        for (Match match : matches) {
            if (ids.add(match.id)) {
                all.add(match);
                changed = true;
            }
        }
        if (!changed) {
            return savedJson;
        }
        Collections.sort(all, (a, b) -> Integer.compare(b.id, a.id));
        return write(all.subList(0, Math.min(all.size(), MAX)));
    }

    // empty when null or unreadable
    static List<Match> read(String savedJson, int inboxMax) {
        List<Match> matches = new ArrayList<>();
        if (savedJson == null) {
            return matches;
        }
        try {
            for (JsonElement element : JsonParser.parseString(savedJson).getAsJsonArray()) {
                JsonObject object = element.getAsJsonObject();
                Match match = new Match(object.get("id").getAsInt(), object.get("date").getAsInt(),
                        object.get("text").getAsString());
                if (match.id > inboxMax) {
                    matches.add(match);
                }
            }
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
        return matches;
    }

    private static String write(List<Match> matches) {
        JsonArray array = new JsonArray();
        for (Match match : matches) {
            JsonObject object = new JsonObject();
            object.addProperty("id", match.id);
            object.addProperty("date", match.date);
            object.addProperty("text", match.text);
            array.add(object);
        }
        return array.toString();
    }

    // null until the account is loaded. Named by user ID: Telegram reuses an account's position.
    private static SharedPreferences preferences(int account) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        return userId == 0 ? null
                : ApplicationLoader.applicationContext.getSharedPreferences("shark_unseen_" + userId,
                Context.MODE_PRIVATE);
    }
}
