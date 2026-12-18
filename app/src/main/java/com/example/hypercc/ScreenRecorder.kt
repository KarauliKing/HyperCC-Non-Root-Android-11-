package com.example.hypercc

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Transparent prompt host for Android MediaProjection screen recording when OEM direct launch is restricted. */
class ScreenRecordActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ScreenRecordService.isRecording) {
            ScreenRecordService.stop(this)
            finish()
            return
        }
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAPTURE && resultCode == RESULT_OK && data != null) {
            val svcIntent = Intent(this, ScreenRecordService::class.java).apply {
                action = ScreenRecordService.ACTION_START
                putExtra(ScreenRecordService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenRecordService.EXTRA_RESULT_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(svcIntent) else startService(svcIntent)
        }
        finish()
    }

    companion object {
        private const val REQ_CAPTURE = 7104

        fun launch(ctx: Context) {
            ctx.startActivity(Intent(ctx, ScreenRecordActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** Foreground service that records the screen to Movies/HyperCC via MediaProjection + MediaRecorder. */
class ScreenRecordService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var recorder: MediaRecorder? = null
    private var outputUri: Uri? = null
    private var outputPfd: ParcelFileDescriptor? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopRecordingAndSave(showToast = true)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (isRecording) return START_NOT_STICKY
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
                if (code != Activity.RESULT_OK || data == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureChannel()
                startForeground(NOTIF_ID, buildNotification())
                val started = startRecording(code, data)
                if (!started) {
                    Toast.makeText(this, "Screen recording could not start", Toast.LENGTH_SHORT).show()
                    stopRecordingAndSave(showToast = false)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startRecording(resultCode: Int, resultData: Intent): Boolean {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = runCatching { mpm.getMediaProjection(resultCode, resultData) }.getOrNull() ?: return false
        projection = proj

        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        val rawW = dm.widthPixels.coerceAtLeast(360)
        val rawH = dm.heightPixels.coerceAtLeast(640)
        // Even dimensions keep hardware H.264 encoders happy across MediaTek/Qualcomm devices.
        val width = (rawW / 2) * 2
        val height = (rawH / 2) * 2
        val density = dm.densityDpi.coerceAtLeast(160)

        val fileName = "HyperCC_Rec_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
        @Suppress("DEPRECATION")
        val mr = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        recorder = mr

        return runCatching {
            mr.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            mr.setVideoEncodingBitRate(6_000_000)
            mr.setVideoFrameRate(30)
            mr.setVideoSize(width, height)

            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/HyperCC")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore insert returned null")
                outputUri = uri
                val pfd = contentResolver.openFileDescriptor(uri, "w")
                    ?: throw IllegalStateException("Cannot open output descriptor")
                outputPfd = pfd
                mr.setOutputFile(pfd.fileDescriptor)
            } else {
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "HyperCC").apply { mkdirs() }
                mr.setOutputFile(File(dir, fileName).absolutePath)
            }

            mr.prepare()
            virtualDisplay = proj.createVirtualDisplay(
                "HyperCCScreenRecord",
                width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                mr.surface, null, null
            )
            mr.start()
            isRecording = true
            true
        }.getOrDefault(false)
    }

    private fun stopRecordingAndSave(showToast: Boolean) {
        isRecording = false
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { recorder?.stop() }
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
        runCatching { outputPfd?.close() }
        outputPfd = null
        runCatching { projection?.stop() }
        projection = null
        outputUri?.let { uri ->
            if (Build.VERSION.SDK_INT >= 29) {
                runCatching {
                    val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                    contentResolver.update(uri, done, null, null)
                }
            }
        }
        outputUri = null
        if (showToast) {
            Toast.makeText(this, "Screen recording saved to Movies/HyperCC", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        stopRecordingAndSave(showToast = false)
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "Screen Recording", NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, ScreenRecordService::class.java).setAction(ACTION_STOP)
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        val stopPi = PendingIntent.getService(this, 1, stopIntent, piFlags)
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_screen_record)
            .setContentTitle("Screen recording")
            .setContentText("Tap Stop to finish and save video")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stopPi).build())
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.hypercc.ACTION_START_RECORD"
        const val ACTION_STOP = "com.example.hypercc.ACTION_STOP_RECORD"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "hypercc_screen_record"
        private const val NOTIF_ID = 4912

        @Volatile
        var isRecording: Boolean = false
            private set

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, ScreenRecordService::class.java).setAction(ACTION_STOP))
        }
    }
}
