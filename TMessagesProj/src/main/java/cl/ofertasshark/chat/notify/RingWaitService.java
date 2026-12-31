package cl.ofertasshark.chat.notify;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;

/**
 * Runs while a match waits to ring and the screen is off. In deep sleep Samsung freezes background apps every 5 seconds and
 * switches off their wake locks, so the ring would come with the next push. Samsung promises to spare foreground services.
 * Android shows such a service only after 10 seconds, or at once when the app had another one in the last 2 minutes.
 */
public final class RingWaitService extends Service {

    private static final String CHANNEL = "shark_ring_wait";
    private static final int NOTIFICATION_ID = 303; // chats use their own ID, Telegram's services use other small ones
    private static final String MS = "ms";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isForeground;

    /** Android allows it for some seconds after an urgent push. Otherwise only the wake lock is left. */
    static void start(Context context, long ms) {
        try {
            context.startService(new Intent(context, RingWaitService.class).putExtra(MS, ms));
        } catch (Exception e) {
            log("refused " + e.getClass().getSimpleName());
            FileLog.e(e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // once: every call can count as a post, and with more than 5 per second Android refuses the ring
        if (!isForeground) {
            isForeground = toForeground();
        }
        // only the newest start stops the service
        handler.postDelayed(() -> stopSelf(startId), intent == null ? 0 : intent.getLongExtra(MS, 0));
        return START_NOT_STICKY;
    }

    private boolean toForeground() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
            } else {
                startForeground(NOTIFICATION_ID, notification());
            }
            log("foreground");
            return true;
        } catch (Exception e) {
            log("background " + e.getClass().getSimpleName());
            FileLog.e(e);
            return false;
        }
    }

    /** After 3 minutes Android would report an app that does not stop. */
    @Override
    public void onTimeout(int startId) {
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification notification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel(CHANNEL, "En segundo plano", NotificationManager.IMPORTANCE_LOW));
        }
        return new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.notification)
                .setContentTitle("Preparando una alerta")
                .build();
    }

    private static void log(String details) {
        if (TestLog.isOn()) {
            TestLog.event("wait-service", 0, 0, details);
        }
    }
}
