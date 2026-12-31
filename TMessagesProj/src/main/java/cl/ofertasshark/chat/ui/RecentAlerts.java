package cl.ofertasshark.chat.ui;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cl.ofertasshark.chat.filter.AlertFilter;

/** How many of a channel's latest posts on the phone pass a filter. */
final class RecentAlerts {

    /** Answers on the UI thread, for the last 200 posts. */
    static void count(int account, long dialogId, AlertFilter filter, Utilities.Callback<FilterForm.Count> done) {
        MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            List<String> texts = new ArrayList<>();
            SQLiteCursor cursor = null;
            try {
                // mid > 0: only posts the server has
                cursor = storage.getDatabase().queryFinalized(String.format(Locale.US,
                        "SELECT data FROM messages_v2 WHERE uid = %d AND mid > 0 ORDER BY mid DESC LIMIT 200", dialogId));
                while (cursor.next()) {
                    NativeByteBuffer data = cursor.byteBufferValue(0);
                    if (data != null) {
                        TLRPC.Message message = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                        data.reuse();
                        if (message != null) {
                            texts.add(message.message);
                        }
                    }
                }
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                if (cursor != null) {
                    cursor.dispose();
                }
            }
            FilterForm.Count counted = FilterForm.count(texts, filter);
            AndroidUtilities.runOnUIThread(() -> done.run(counted));
        });
    }
}
