package com.surendramaran.yolov8tflite;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.view.WindowManager;
import java.util.concurrent.atomic.AtomicBoolean;

class ScreenReaderService : Service(), Detector.DetectorListener {

    private var mediaProjection: MediaProjection? = null;
    private var virtualDisplay: VirtualDisplay? = null;
    private var imageReader: ImageReader? = null;
    private lateinit var detector: Detector;
    private lateinit var windowManager: WindowManager;
    private lateinit var overlayView: OverlayView;

    // Hilo secundario y candado para que el celular NUNCA se congele
    private lateinit var backgroundThread: HandlerThread;
    private lateinit var backgroundHandler: Handler;
    private val isProcessing = AtomicBoolean(false);

    override fun onCreate() {
        super.onCreate();
        startForegroundNotification();

        backgroundThread = HandlerThread("WildRiftAIThread").apply { start() };
        backgroundHandler = Handler(backgroundThread.looper);

        detector = Detector(this, Constants.MODEL_PATH, Constants.LABELS_PATH, this);

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager;
        overlayView = OverlayView(this, null);

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        );
        windowManager.addView(overlayView, params);
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("RESULT_CODE", Activity.RESULT_CANCELED) ?: return START_NOT_STICKY;
        val data: Intent = intent.getParcelableExtra("DATA") ?: return START_NOT_STICKY;

        val metrics = resources.displayMetrics;
        // Escala al 40% para lectura ultrarrápida sin consumir RAM de Wild Rift
        val width = (metrics.widthPixels * 0.4f).toInt();
        val height = (metrics.heightPixels * 0.4f).toInt();
        val density = metrics.densityDpi;

        val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager;
        mediaProjection = mpManager.getMediaProjection(resultCode, data);

        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "WildRiftReader", width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, null
        );

        imageReader?.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener;

            // Si la IA sigue ocupada con el cuadro anterior, soltar este para no colgar la app
            if (!isProcessing.compareAndSet(false, true)) {
                image.close();
                return@setOnImageAvailableListener;
            }

            try {
                val planes = image.planes;
                val buffer = planes[0].buffer;
                val pixelStride = planes[0].pixelStride;
                val rowStride = planes[0].rowStride;
                val rowPadding = rowStride - pixelStride * width;

                val bitmap = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888);
                bitmap.copyPixelsFromBuffer(buffer);
                image.close();

                val cleanBitmap = Bitmap.createBitmap(bitmap, 0, 0, width, height);
                bitmap.recycle();

                detector.detect(cleanBitmap);
            } catch (e: Exception) {
                image.close();
            } finally {
                isProcessing.set(false);
            }
        }, backgroundHandler);

        return START_STICKY;
    }

    override fun onSegmentResult(frame: Bitmap, mask: Bitmap?) {
        overlayView.post {
            overlayView.updateMaskAndFrame(frame, mask);
        }
    }

    private fun startForegroundNotification() {
        val channelId = "wildrift_overlay";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Filtro Wild Rift", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel);
        }
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("Filtro IA Activo")
            .setContentText("Analizando campeón en segundo plano...")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build();
        startForeground(1, notification);
    }

    override fun onDestroy() {
        super.onDestroy();
        backgroundThread.quitSafely();
        windowManager.removeView(overlayView);
        virtualDisplay?.release();
        mediaProjection?.stop();
        detector.close();
    }

    override fun onBind(intent: Intent?): IBinder? = null;
}
    override fun onCreate() {
        super.onCreate();
        startForegroundNotification();

        try {
            backgroundThread = HandlerThread("WildRiftAIThread").apply { start() };
            backgroundHandler = Handler(backgroundThread.looper);

            detector = Detector(this, Constants.MODEL_PATH, Constants.LABELS_PATH, this);

            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager;
            overlayView = OverlayView(this, null);

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else
                    WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            );
            windowManager.addView(overlayView, params);
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, "Error IA: ${e.message}", android.widget.Toast.LENGTH_LONG).show();
            stopSelf();
        }
    }
