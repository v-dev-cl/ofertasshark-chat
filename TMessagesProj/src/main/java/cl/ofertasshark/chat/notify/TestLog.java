package cl.ofertasshark.chat.notify;

import android.content.Context;
import android.os.PowerManager;

import androidx.core.app.NotificationManagerCompat;

import com.google.firebase.messaging.RemoteMessage;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import cl.ofertasshark.chat.filter.FilterStore;

/**
 * Debug builds only: shark-log.csv in the app's external files folder, for tools/compare.py. Each line is
 * time, event, dialog, message, details. Text only for the test channel; chats without a filter are not identified.
 */
public final class TestLog {

    private static final long TEST_DIALOG = -BuildConfig.SHARK_TEST_CHANNEL_ID;

    private TestLog() {
    }

    static boolean isOn() {
        return BuildVars.DEBUG_VERSION;
    }

    public static void push(RemoteMessage message) {
        if (isOn()) {
            event("push", 0, 0, "priority=" + message.getPriority() + " original=" + message.getOriginalPriority()
                    + " sent=" + message.getSentTime() + " delayMs=" + (System.currentTimeMillis() - message.getSentTime())
                    + phoneState());
        }
    }

    /** Google threw away pushes it was holding for this phone. */
    public static void pushesDeleted() {
        if (isOn()) {
            event("push-deleted", 0, 0, phoneState().trim());
        }
    }

    public static void decoded(int account, String locKey, JSONObject json, JSONObject custom, long dialogId) {
        if (isOn()) {
            JSONArray args = json.optJSONArray("loc_args");
            String text = args == null ? "" : args.optString(args.length() - 1, "");
            boolean named = isNamed(account, dialogId);
            event("decoded", named ? dialogId : 0, named ? custom.optInt("msg_id") : 0,
                    "loc_key=" + locKey + " len=" + text.length() + " arrow=" + text.contains("->")
                            + (named && dialogId == TEST_DIALOG ? " text=" + text : ""));
        }
    }

    public static void shown(int account, MessageObject last, boolean ring, List<MessageObject> pending) {
        if (!isOn()) {
            return;
        }
        boolean allowed = NotificationManagerCompat.from(ApplicationLoader.applicationContext).areNotificationsEnabled();
        StringBuilder ids = new StringBuilder();
        if (isNamed(account, last.getDialogId())) {
            // a restart lists at most 50 of Telegram's messages and 50 matches
            for (int i = 0, n = 0; i < pending.size() && n < 100; i++) {
                if (pending.get(i).getDialogId() == last.getDialogId()) {
                    ids.append(n++ == 0 ? "" : ";").append(pending.get(i).getId());
                }
            }
        }
        message(account, allowed ? "shown" : "blocked", last, "ring=" + ring + " pending=" + pending.size() + " ids=" + ids);
    }

    /** Telegram takes the notification away, or has none to show. */
    public static void dismissed(int account) {
        if (isOn()) {
            event("dismissed", 0, 0, "account=" + account);
        }
    }

    static void message(int account, String event, MessageObject message, String details) {
        boolean named = isNamed(account, message.getDialogId());
        event(event, named ? message.getDialogId() : 0, named ? message.getId() : 0, details);
    }

    /** Written at once, not queued: Android may stop the process right after a push. */
    static synchronized void event(String event, long dialogId, int messageId, String details) {
        try {
            File dir = ApplicationLoader.applicationContext.getExternalFilesDir(null);
            if (dir == null) {
                return;
            }
            try (OutputStream out = new FileOutputStream(new File(dir, "shark-log.csv"), true)) {
                out.write(csvLine(System.currentTimeMillis(), event, dialogId, messageId, details).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private static String csvLine(long timeMs, String event, long dialogId, int messageId, String details) {
        String d = details == null ? "" : details.replaceAll("[\\r\\n]+", " | ").replace("\"", "\"\"");
        return timeMs + "," + event + "," + dialogId + "," + messageId + ",\"" + d + "\"\n";
    }

    private static boolean isNamed(int account, long dialogId) {
        return dialogId != 0 && (dialogId == TEST_DIALOG || FilterStore.get(account, dialogId).isActive());
    }

    private static String phoneState() {
        try {
            PowerManager pm = (PowerManager) ApplicationLoader.applicationContext.getSystemService(Context.POWER_SERVICE);
            return " idle=" + pm.isDeviceIdleMode()
                    + " service=" + MessagesController.getGlobalNotificationsSettings().getBoolean("pushService", false)
                    + " connection=" + ConnectionsManager.getInstance(UserConfig.selectedAccount).isPushConnectionEnabled();
        } catch (Throwable e) {
            return " state=" + e.getClass().getSimpleName();
        }
    }
}
