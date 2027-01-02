package org.telegram.ui.Wthih;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import androidx.core.app.NotificationCompat;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

/** Keeps the archive download running after the app is left and shows how far it got. */
public class WthihArchiveService extends Service {

    private static final String CHANNEL = "wthih_archive", PAUSE = "pause";
    private static final int ONGOING = 7701, FINISHED = 7702;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;

    static void start() {
        try {
            Context context = ApplicationLoader.applicationContext;
            Intent intent = new Intent(context, WthihArchiveService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Exception e) {
            // The download still runs while the app is open.
            FileLog.e(e);
        }
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (WthihArchive.running()) {
                manager.notify(ONGOING, notification(true));
                handler.postDelayed(this, 1000);
            } else {
                stopForeground(true);
                manager.notify(FINISHED, notification(false));
                stopSelf();
            }
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && PAUSE.equals(intent.getAction())) {
            WthihArchive.pause();
        }
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Архив чатов", NotificationManager.IMPORTANCE_LOW));
        }
        manager.cancel(FINISHED);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(ONGOING, notification(true), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(ONGOING, notification(true));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        if (wakeLock == null) {
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wthih:archive");
            wakeLock.acquire(6 * 60 * 60 * 1000L);
        }
        handler.removeCallbacks(tick);
        handler.post(tick);
        return START_NOT_STICKY;
    }

    private Notification notification(boolean ongoing) {
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(ongoing ? android.R.drawable.stat_sys_download : android.R.drawable.stat_sys_download_done)
                .setContentTitle("Архив чатов")
                .setContentText(WthihArchive.status())
                .setOngoing(ongoing)
                .setOnlyAlertOnce(true);
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (open != null) {
            builder.setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE));
        }
        WthihArchive.Progress progress = WthihArchive.progress();
        int[] preparing = WthihArchive.preparing();
        if (ongoing && preparing != null) {
            builder.setProgress(preparing[1], preparing[0], false);
        } else if (ongoing && progress != null) {
            String text = progress.messages + " из " + progress.messagesTotal + " сообщений"
                    + (progress.photosTotal > 0 ? ", фото " + progress.photos + "/" + progress.photosTotal : "");
            builder.setContentText(text)
                    .setSubText(WthihSearch.time(progress.secondsLeft))
                    .setProgress(Math.max(1, progress.messagesTotal + progress.photosTotal), progress.messages + progress.photos, false);
        }
        if (ongoing) {
            Intent pause = new Intent(this, WthihArchiveService.class).setAction(PAUSE);
            builder.addAction(0, "Пауза", PendingIntent.getService(this, 1, pause, PendingIntent.FLAG_IMMUTABLE));
        }
        return builder.build();
    }

    /** Android limits how long a download may go on in the background. */
    @Override
    public void onTimeout(int startId, int fgsType) {
        WthihArchive.pause();
        handler.removeCallbacks(tick);
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        wakeLock = null;
        super.onDestroy();
    }
}
