package com.shuaige.floating;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

/**
 * Screen capture session. Started only after the user grants the system
 * MediaProjection consent for this session. Keeps only the latest frame in
 * memory; nothing is uploaded here. Stopping discards the frame.
 */
public class CaptureService extends Service {
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_RESULT_DATA = "result_data";
    public static final String ACTION_STOP = "com.shuaige.floating.STOP_CAPTURE";

    // v3.8 (Antigravity audit): latestFrame is written on the capture
    // thread and read/recycled on the main thread; FRAME_LOCK makes
    // swap+recycle atomic vs compress so no use-after-recycle.
    private static final Object FRAME_LOCK = new Object();
    private static volatile Bitmap latestFrame;
    private static volatile boolean running;
    private static volatile long lastConvertMs;

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private HandlerThread thread;
    private Handler handler;

    public static boolean isRunning() { return running; }

    /** JPEG of the latest frame, or null. Compressed on demand at question time. */
    public static byte[] latestJpeg() {
        if (!running) return null;
        synchronized (FRAME_LOCK) {
            Bitmap b = latestFrame;
            if (b == null || b.isRecycled()) return null;
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.JPEG, 70, out);
                return out.toByteArray();
            } catch (Exception e) {
                return null;
            }
        }
    }

    /** v3.8: bypass the 700ms convert throttle so the NEXT frame
     *  (e.g. after keyboard/input-bar close) is converted at once
     *  instead of the model seeing a stale keyboard-covered frame. */
    public static void requestFreshFrame() {
        lastConvertMs = 0;
    }

    public static void discardFrame() {
        synchronized (FRAME_LOCK) {
            Bitmap b = latestFrame;
            latestFrame = null;
            if (b != null && !b.isRecycled()) b.recycle();
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running) return START_NOT_STICKY;
        startForegroundWithNotification();
        try {
            int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
            Intent data = intent.getParcelableExtra(EXTRA_RESULT_DATA);
            MediaProjectionManager mpm =
                    (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(resultCode, data);
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { stopSelf(); }
            }, new Handler(getMainLooper()));

            DisplayMetrics dm = new DisplayMetrics();
            WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            wm.getDefaultDisplay().getRealMetrics(dm);
            final int width = dm.widthPixels;
            final int height = dm.heightPixels;
            final int density = dm.densityDpi;

            thread = new HandlerThread("capture");
            thread.start();
            handler = new Handler(thread.getLooper());
            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
            imageReader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                @Override public void onImageAvailable(ImageReader reader) {
                    Image image = null;
                    try {
                        image = reader.acquireLatestImage();
                        if (image == null) return;
                        long now = System.currentTimeMillis();
                        if (now - lastConvertMs < 700) return; // ~1.4 fps is plenty
                        lastConvertMs = now;
                        Bitmap frame = imageToBitmap(image, width, height);
                        if (frame != null) {
                            Bitmap scaled = downscale(frame, 720);
                            synchronized (FRAME_LOCK) {
                                Bitmap old = latestFrame;
                                latestFrame = scaled;
                                if (old != null && old != scaled
                                        && !old.isRecycled()) {
                                    old.recycle();
                                }
                            }
                        }
                    } catch (Exception ignored) {
                    } finally {
                        if (image != null) image.close();
                    }
                }
            }, handler);
            virtualDisplay = projection.createVirtualDisplay(
                    "shuaige-screen", width, height, density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader.getSurface(), null, handler);
            running = true;
            OverlayService.notifyCaptureStateChanged();
        } catch (Exception e) {
            running = false;
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private Bitmap imageToBitmap(Image image, int width, int height) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer buffer = plane.getBuffer();
        int pixelStride = plane.getPixelStride();
        int rowStride = plane.getRowStride();
        int rowPadding = rowStride - pixelStride * width;
        Bitmap bitmap = Bitmap.createBitmap(
                width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888);
        bitmap.copyPixelsFromBuffer(buffer);
        if (rowPadding == 0) return bitmap;
        Bitmap cropped = Bitmap.createBitmap(bitmap, 0, 0, width, height);
        bitmap.recycle();
        return cropped;
    }

    private Bitmap downscale(Bitmap src, int targetWidth) {
        if (src.getWidth() <= targetWidth) return src;
        int targetHeight = Math.max(1, src.getHeight() * targetWidth / src.getWidth());
        Bitmap scaled = Bitmap.createScaledBitmap(src, targetWidth, targetHeight, true);
        if (scaled != src) src.recycle();
        return scaled;
    }

    private void startForegroundWithNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        String channelId = "capture";
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(
                    channelId, "看屏状态", NotificationManager.IMPORTANCE_LOW));
        }
        Intent stop = new Intent(this, CaptureService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, channelId)
                .setContentTitle("帅哥正在看屏")
                .setContentText("只在你提问时发送当前画面。点停止立即断开。")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel, "停止看屏", stopPi).build())
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1001, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1001, n);
        }
    }

    @Override public void onDestroy() {
        running = false;
        discardFrame();
        try { if (virtualDisplay != null) virtualDisplay.release(); } catch (Exception ignored) {}
        try { if (imageReader != null) imageReader.close(); } catch (Exception ignored) {}
        try { if (projection != null) projection.stop(); } catch (Exception ignored) {}
        try { if (thread != null) thread.quitSafely(); } catch (Exception ignored) {}
        OverlayService.notifyCaptureStateChanged();
        super.onDestroy();
    }
}
