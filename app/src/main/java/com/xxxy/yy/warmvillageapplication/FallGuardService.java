package com.xxxy.yy.warmvillageapplication;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Base64;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import org.json.JSONObject;

/**
 * 后台摔倒守护前台服务：
 * - 通知栏常驻“守护中”，锁屏/切后台持续读取加速度传感器；
 * - 真实检测：自由落体（<3）→ 撞击（>=20）→ 撞击后持续静止（约 1.2 秒）；
 * - 失重瞬间（g<2.5）静默调用 Camera2 抓拍一张照片，作为后端 AI 双校验（加速度 + 视觉躺卧）的取证；
 * - 检测到疑似摔倒后进入 10 秒防误报倒计时（高优先级通知 + 锁屏全屏提醒），
 *   老人可取消；未取消则把抓拍照片与加速度结果上传 /guardian/fall-verify-sensor 交叉核验，
 *   确认真摔倒后生成急救工单；上报失败时回退到一键求助接口。
 */
public class FallGuardService extends Service implements SensorEventListener {

    private static final String TAG = "FallGuardService";

    public static final String ACTION_START = "com.xxxy.yy.warmvillageapplication.action.GUARD_START";
    public static final String ACTION_STOP = "com.xxxy.yy.warmvillageapplication.action.GUARD_STOP";
    public static final String ACTION_CANCEL_ALERT = "com.xxxy.yy.warmvillageapplication.action.CANCEL_ALERT";
    public static final String ACTION_CONFIRM_ALERT = "com.xxxy.yy.warmvillageapplication.action.CONFIRM_ALERT";
    public static final String ACTION_SIMULATE_FALL = "com.xxxy.yy.warmvillageapplication.action.SIMULATE_FALL";

    private static final String CHANNEL_GUARD = "fall_guard";
    private static final String CHANNEL_ALARM = "fall_alarm";
    private static final String CHANNEL_RESULT = "fall_result";
    private static final int NOTIFY_GUARD = 1001;
    private static final int NOTIFY_ALARM = 1002;
    private static final int NOTIFY_RESULT = 1003;

    // 摔倒判定参数（默认“中”灵敏度；低/高灵敏度通过界面调节）
    private static final double FREEFALL_THRESHOLD = 3.0;
    private static final double IMPACT_THRESHOLD = 20.0;
    private static final long FREEFALL_WAIT_IMPACT_MS = 900;
    private static final long IMPACT_WINDOW_MS = 3500;
    private static final long IMPACT_IGNORE_MS = 250;
    private static final long SETTLE_HOLD_MS = 1200;
    private static final double SETTLE_TOLERANCE = 3.5;
    private static final int SETTLE_MIN_SAMPLES = 12;
    private static final long COOLDOWN_MS = 30000;
    private static final long ALERT_COUNTDOWN_MS = 10000;
    /** 失重瞬间抓拍阈值：合加速度 g<2.5 时立刻静默抓拍。 */
    private static final double CAPTURE_TRIGGER_MAG = 2.5;

    private static volatile boolean guarding = false;
    private static volatile boolean alerting = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private PowerManager.WakeLock wakeLock;
    private NotificationManager notificationManager;

    // 传感器判定状态：0 静止 / 1 自由落体 / 2 撞击后观察
    private int detState = 0;
    private long freefallStart = 0;
    private long impactTime = 0;
    private long settleStart = 0;
    private int settleSamples = 0;
    private long lastFallTriggerAt = 0;

    private Runnable alertTimeout;
    private int alertToken = 0;
    private int simToken = 0;
    private boolean sensorAvailable = false;
    private boolean sensorRegistered = false;

    // 失重瞬间静默抓拍
    private volatile byte[] pendingPhoto = null;
    private volatile boolean capturing = false;
    private volatile int captureGen = 0;

    public static boolean isGuarding() {
        return guarding;
    }

    public static boolean isAlerting() {
        return alerting;
    }

    // ===================== 灵敏度设置 =====================

    public static String sensitivityName(int level) {
        if (level == Session.SENSITIVITY_LOW) {
            return "低";
        }
        if (level == Session.SENSITIVITY_HIGH) {
            return "高";
        }
        return "中";
    }

    public static String sensitivityName() {
        return sensitivityName(Session.guardSensitivity());
    }

    public static String sensitivityThresholdText(int level) {
        if (level == Session.SENSITIVITY_LOW) {
            return "自由落体<2.2，撞击≥26，静止≤2.5";
        }
        if (level == Session.SENSITIVITY_HIGH) {
            return "自由落体<4.0，撞击≥15，静止≤4.5";
        }
        return "自由落体<3.0，撞击≥20，静止≤3.5";
    }

    public static double freefallThreshold() {
        int level = Session.guardSensitivity();
        if (level == Session.SENSITIVITY_LOW) {
            return 2.2;
        }
        if (level == Session.SENSITIVITY_HIGH) {
            return 4.0;
        }
        return FREEFALL_THRESHOLD;
    }

    public static double impactThreshold() {
        int level = Session.guardSensitivity();
        if (level == Session.SENSITIVITY_LOW) {
            return 26.0;
        }
        if (level == Session.SENSITIVITY_HIGH) {
            return 15.0;
        }
        return IMPACT_THRESHOLD;
    }

    public static double settleTolerance() {
        int level = Session.guardSensitivity();
        if (level == Session.SENSITIVITY_LOW) {
            return 2.5;
        }
        if (level == Session.SENSITIVITY_HIGH) {
            return 4.5;
        }
        return SETTLE_TOLERANCE;
    }

    /** 由 Activity 调用：登录后的老人/家属账号自动开启后台守护（幂等）。 */
    public static void start(Context context) {
        if (context == null || !Session.isLoggedIn() || !Session.isGuardEnabled()) {
            return;
        }
        String role = Session.role();
        if (!"ELDER".equals(role) && !"FAMILY".equals(role)) {
            return;
        }
        Context app = context.getApplicationContext();
        Intent intent = new Intent(app, FallGuardService.class).setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent);
            } else {
                app.startService(intent);
            }
            guarding = true;
        } catch (Exception e) {
            Log.w(TAG, "启动守护服务失败：" + e.getMessage());
        }
    }

    public static void stop(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        app.stopService(new Intent(app, FallGuardService.class));
        guarding = false;
        Session.setGuardEnabled(false);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        createChannels();
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
        sensorAvailable = accelerometer != null;
        acquireWakeLock();
        registerSensor();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        ensureForeground();
        if (!Session.isLoggedIn()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopGuarding();
            return START_NOT_STICKY;
        }
        guarding = true;
        registerSensor();
        if (ACTION_CANCEL_ALERT.equals(action)) {
            cancelAlert();
        } else if (ACTION_CONFIRM_ALERT.equals(action)) {
            if (alerting) {
                submitFallAlert();
            }
        } else if (ACTION_SIMULATE_FALL.equals(action)) {
            simulateSensorFallSequence();
        }
        return START_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // 划掉最近任务时也保持后台守护
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        guarding = false;
        alerting = false;
        alertToken++;
        simToken++;
        clearCapture();
        handler.removeCallbacksAndMessages(null);
        unregisterSensor();
        cancelVibration();
        if (notificationManager != null) {
            notificationManager.cancel(NOTIFY_ALARM);
        }
        stopForeground(true);
        releaseWakeLock();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ===================== 前台通知 =====================

    private void createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || notificationManager == null) {
            return;
        }
        NotificationChannel guard = new NotificationChannel(CHANNEL_GUARD, "后台摔倒守护",
                NotificationManager.IMPORTANCE_LOW);
        guard.setDescription("守护中常驻通知，锁屏也会持续检测摔倒");
        guard.setShowBadge(false);
        guard.setSound(null, null);
        notificationManager.createNotificationChannel(guard);

        NotificationChannel alarm = new NotificationChannel(CHANNEL_ALARM, "疑似摔倒紧急提醒",
                NotificationManager.IMPORTANCE_HIGH);
        alarm.setDescription("检测到疑似摔倒时的紧急提醒，可取消或立即求助");
        alarm.enableVibration(true);
        alarm.setVibrationPattern(new long[]{0, 800, 400, 800, 400, 800});
        alarm.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        alarm.setBypassDnd(true);
        notificationManager.createNotificationChannel(alarm);

        NotificationChannel result = new NotificationChannel(CHANNEL_RESULT, "守护求助结果",
                NotificationManager.IMPORTANCE_HIGH);
        result.setDescription("自动通知社区后的结果反馈");
        result.enableVibration(true);
        result.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        notificationManager.createNotificationChannel(result);
    }

    private int pendingFlags() {
        return PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    }

    private void ensureForeground() {
        Notification notification = buildGuardNotification();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH;
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
                }
                try {
                    startForeground(NOTIFY_GUARD, notification, type);
                } catch (SecurityException se) {
                    Log.w(TAG, "相机类型前台服务受限，降级为健康类型：" + se.getMessage());
                    startForeground(NOTIFY_GUARD, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH);
                }
            } else {
                startForeground(NOTIFY_GUARD, notification);
            }
            guarding = true;
        } catch (Exception e) {
            Log.w(TAG, "startForeground 失败：" + e.getMessage());
        }
    }

    private Notification buildGuardNotification() {
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 100, open, pendingFlags());
        Intent stop = new Intent(this, FallGuardService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 101, stop, pendingFlags());

        String text = sensorAvailable
                ? "摔倒检测运行中，失重瞬间自动抓拍，锁屏也会守护"
                : "未检测到加速度传感器，请检查设备";
        return new NotificationCompat.Builder(this, CHANNEL_GUARD)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("守护中")
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text
                        + "。失重瞬间静默抓拍照片并与加速度结果交叉核验（AI 双校验）；疑似摔倒后 10 秒内可取消，未取消将自动通知社区管理员和网格员。"))
                .setOngoing(true)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(content)
                .addAction(0, "停止守护", stopPi)
                .build();
    }

    // ===================== 传感器与判定 =====================

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WarmVillage:FallGuard");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire();
            }
        } catch (Exception e) {
            Log.w(TAG, "获取唤醒锁失败：" + e.getMessage());
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Exception ignored) {
        }
        wakeLock = null;
    }

    private void registerSensor() {
        if (sensorRegistered || sensorManager == null || accelerometer == null) {
            return;
        }
        try {
            boolean ok = sensorManager.registerListener(this, accelerometer,
                    SensorManager.SENSOR_DELAY_GAME, handler);
            if (ok) {
                sensorRegistered = true;
                Log.i(TAG, "加速度传感器已注册：" + accelerometer.getName());
            }
        } catch (Exception e) {
            Log.w(TAG, "注册传感器失败：" + e.getMessage());
        }
    }

    private void unregisterSensor() {
        try {
            if (sensorManager != null && sensorRegistered) {
                sensorManager.unregisterListener(this);
            }
        } catch (Exception ignored) {
        }
        sensorRegistered = false;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.sensor == null
                || event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) {
            return;
        }
        float x = event.values[0];
        float y = event.values[1];
        float z = event.values[2];
        handleAccel(x, y, z);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    /** 核心摔倒判定：自由落体 → 撞击 → 持续静止，三步齐全才触发。 */
    private void handleAccel(double x, double y, double z) {
        if (!guarding || alerting) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (lastFallTriggerAt > 0 && now - lastFallTriggerAt < COOLDOWN_MS) {
            return;
        }
        double mag = Math.sqrt(x * x + y * y + z * z);
        double freefallTh = freefallThreshold();
        double impactTh = impactThreshold();
        double settleTol = settleTolerance();
        switch (detState) {
            case 0:
                if (mag < freefallTh) {
                    detState = 1;
                    freefallStart = now;
                    beginFallCapture(mag);
                    Log.i(TAG, String.format(java.util.Locale.CHINA,
                            "检测到下坠 mag=%.2f", mag));
                }
                break;
            case 1:
                if (mag < CAPTURE_TRIGGER_MAG && pendingPhoto == null && !capturing) {
                    startSilentCapture(captureGen);
                }
                if (mag >= impactTh) {
                    detState = 2;
                    impactTime = now;
                    settleStart = 0;
                    settleSamples = 0;
                    Log.i(TAG, String.format(java.util.Locale.CHINA,
                            "检测到撞击 mag=%.2f", mag));
                } else if (now - freefallStart > FREEFALL_WAIT_IMPACT_MS) {
                    resetDetector();
                }
                break;
            case 2:
                if (now - impactTime > IMPACT_WINDOW_MS) {
                    resetDetector();
                    break;
                }
                if (now - impactTime < IMPACT_IGNORE_MS) {
                    break;
                }
                if (Math.abs(mag - 9.8) <= settleTol) {
                    if (settleStart == 0) {
                        settleStart = now;
                    }
                    settleSamples++;
                    if (now - settleStart >= SETTLE_HOLD_MS && settleSamples >= SETTLE_MIN_SAMPLES) {
                        Log.i(TAG, "三步齐全，判定疑似摔倒");
                        resetDetector();
                        confirmFall();
                    }
                } else {
                    // 撞击后仍在明显活动（起身、走动），判定为误报
                    settleStart = 0;
                    settleSamples = 0;
                }
                break;
            default:
                resetDetector();
                break;
        }
    }

    private void resetDetector() {
        detState = 0;
        freefallStart = 0;
        impactTime = 0;
        settleStart = 0;
        settleSamples = 0;
    }

    /** 新一轮自由落体开始：清空上次抓拍，若此刻 g<2.5 立即静默抓拍一张。 */
    private void beginFallCapture(double mag) {
        clearCapture();
        if (mag < CAPTURE_TRIGGER_MAG) {
            startSilentCapture(captureGen);
        }
    }

    /** 失重瞬间静默抓拍：不弹预览、不打扰老人，成功后缓存 JPEG 供上报时做 AI 视觉核验。 */
    private void startSilentCapture(final int gen) {
        if (capturing || pendingPhoto != null) {
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Log.i(TAG, "未授予相机权限，跳过静默抓拍");
            return;
        }
        capturing = true;
        Log.i(TAG, String.format(java.util.Locale.CHINA,
                "失重瞬间 g<%.1f，开始静默抓拍", CAPTURE_TRIGGER_MAG));
        FallCameraCapture.capture(getApplicationContext(), new FallCameraCapture.Callback() {
            @Override
            public void onCaptured(byte[] jpeg) {
                if (gen != captureGen) {
                    return;
                }
                pendingPhoto = jpeg;
                capturing = false;
                Log.i(TAG, "失重瞬间静默抓拍成功，大小=" + jpeg.length + " 字节");
            }

            @Override
            public void onFailed(String reason) {
                if (gen != captureGen) {
                    return;
                }
                capturing = false;
                Log.w(TAG, "静默抓拍失败：" + reason);
            }
        });
    }

    private void clearCapture() {
        captureGen++;
        pendingPhoto = null;
        capturing = false;
    }

    // ===================== 防误报倒计时与上报 =====================

    private void confirmFall() {
        if (alerting) {
            return;
        }
        alerting = true;
        simToken++;
        final int token = ++alertToken;
        lastFallTriggerAt = SystemClock.elapsedRealtime();
        vibrateAlert();

        Intent alertIntent = new Intent(this, FallAlertActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent fullScreen = PendingIntent.getActivity(this, 102, alertIntent, pendingFlags());

        Intent cancel = new Intent(this, FallGuardService.class).setAction(ACTION_CANCEL_ALERT);
        PendingIntent cancelPi = PendingIntent.getService(this, 103, cancel, pendingFlags());
        Intent confirm = new Intent(this, FallGuardService.class).setAction(ACTION_CONFIRM_ALERT);
        PendingIntent confirmPi = PendingIntent.getService(this, 104, confirm, pendingFlags());

        Notification alarm = new NotificationCompat.Builder(this, CHANNEL_ALARM)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("检测到疑似摔倒")
                .setContentText("10 秒内可取消，否则自动通知社区求助")
                .setStyle(new NotificationCompat.BigTextStyle().bigText(
                        "检测到疑似摔倒。如您安全，请点“我没事，取消”；10 秒后未取消将自动通知社区管理员和网格员。"))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setOngoing(true)
                .setAutoCancel(false)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setFullScreenIntent(fullScreen, true)
                .setContentIntent(fullScreen)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .addAction(0, "我没事，取消", cancelPi)
                .addAction(0, "立即求助", confirmPi)
                .build();
        if (notificationManager != null) {
            notificationManager.notify(NOTIFY_ALARM, alarm);
        }
        try {
            startActivity(alertIntent);
        } catch (Exception e) {
            Log.w(TAG, "启动锁屏提醒页失败：" + e.getMessage());
        }

        alertTimeout = () -> {
            if (alerting && alertToken == token) {
                submitFallAlert();
            }
        };
        handler.postDelayed(alertTimeout, ALERT_COUNTDOWN_MS);
    }

    private void vibrateAlert() {
        try {
            Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                long[] pattern = {0, 800, 400, 800, 400, 800};
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1));
                } else {
                    vibrator.vibrate(pattern, -1);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void cancelVibration() {
        try {
            Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator != null) {
                vibrator.cancel();
            }
        } catch (Exception ignored) {
        }
    }

    private void cancelAlert() {
        if (alertTimeout != null) {
            handler.removeCallbacks(alertTimeout);
        }
        alerting = false;
        alertToken++;
        simToken++;
        if (notificationManager != null) {
            notificationManager.cancel(NOTIFY_ALARM);
        }
        cancelVibration();
        lastFallTriggerAt = SystemClock.elapsedRealtime();
        resetDetector();
        clearCapture();
        Log.i(TAG, "老人取消本次报警");
    }

    private void submitFallAlert() {
        if (!alerting) {
            return;
        }
        if (alertTimeout != null) {
            handler.removeCallbacks(alertTimeout);
        }
        alerting = false;
        alertToken++;
        simToken++;
        if (notificationManager != null) {
            notificationManager.cancel(NOTIFY_ALARM);
        }
        cancelVibration();
        lastFallTriggerAt = SystemClock.elapsedRealtime();
        resetDetector();
        notifyResult("正在通知社区…", "正在发送摔倒求助，请稍候", false);

        long elderlyId = Session.elderlyId();
        if (elderlyId > 0) {
            sendHelpRequest(elderlyId);
        } else {
            ApiClient.get("/user/profile", new ApiClient.Cb() {
                @Override
                public void ok(JSONObject res) {
                    Session.saveProfile(res.optJSONObject("data"));
                    long id = Session.elderlyId();
                    if (id > 0) {
                        sendHelpRequest(id);
                    } else {
                        notifyResult("自动求助失败", "未找到关联的老人档案，请立即打开App手动求助或拨打120", true);
                    }
                }

                @Override
                public void fail(String msg) {
                    notifyResult("自动求助失败", "网络异常（" + msg + "），请立即打开App手动求助或拨打120", true);
                }
            });
        }
    }

    /** 调用传感器版跌倒核验接口：携带失重瞬间抓拍照片，后端完成 AI 双校验并走对应处理路径。 */
    private void sendHelpRequest(final long elderlyId) {
        sendHelpRequest(elderlyId, 0);
    }

    private void sendHelpRequest(final long elderlyId, final int waitAttempt) {
        final byte[] photo = pendingPhoto;
        if (photo == null && capturing && waitAttempt < 16) {
            handler.postDelayed(() -> sendHelpRequest(elderlyId, waitAttempt + 1), 100L);
            return;
        }
        final JSONObject body = new JSONObject();
        final boolean withPhoto = photo != null && photo.length > 0;
        try {
            body.put("elderlyId", elderlyId);
            body.put("motionFall", true);
            if (withPhoto) {
                body.put("imageBase64", Base64.encodeToString(photo, Base64.NO_WRAP));
            }
        } catch (Exception ignored) {
        }
        Log.i(TAG, "上报跌倒核验：motionFall=true，抓拍照片=" + (withPhoto ? photo.length + " 字节" : "无"));
        ApiClient.post("/guardian/fall-verify-sensor", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                clearCapture();
                JSONObject data = res.optJSONObject("data");
                String msg = data == null ? "" : data.optString("message", "");
                String status = data == null ? "" : data.optString("status", "");
                boolean urgent = !"已排除".equals(status);
                if (msg.isEmpty()) {
                    msg = withPhoto
                            ? "已上传抓拍照片并完成 AI 双校验，正在通知社区管理员和网格员处理。"
                            : "传感器确认真摔倒，已通知社区管理员和网格员立即核实处理。";
                }
                notifyResult(urgent ? "已通知社区" : "守护结果", msg, urgent);
            }

            @Override
            public void fail(String msg) {
                clearCapture();
                // 传感器版接口失败时回退一键求助，确保求助一定能发出去
                sendFallbackHelp(elderlyId, msg);
            }
        });
    }

    /** 回退通道：调用居民端一键求助接口。 */
    private void sendFallbackHelp(long elderlyId, final String firstError) {
        JSONObject body = new JSONObject();
        try {
            body.put("action", "selfHelp");
            body.put("elderlyId", elderlyId);
        } catch (Exception ignored) {
        }
        ApiClient.post("/guardian/emergency-tickets", body, new ApiClient.Cb() {
            @Override
            public void ok(JSONObject res) {
                notifyResult("已通知社区", "传感器跌倒上报异常，已改用一键求助通知社区管理员和网格员，请保持电话畅通。", true);
            }

            @Override
            public void fail(String msg) {
                notifyResult("自动求助失败", "摔倒求助发送失败（" + firstError + " / " + msg
                        + "），请立即打开App手动求助或直接拨打120", true);
            }
        });
    }

    private void notifyResult(String title, String text, boolean urgent) {
        if (notificationManager == null) {
            return;
        }
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 105, open, pendingFlags());
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_RESULT)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(content)
                .setPriority(urgent ? NotificationCompat.PRIORITY_HIGH : NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setDefaults(NotificationCompat.DEFAULT_ALL);
        notificationManager.notify(NOTIFY_RESULT, b.build());
    }

    private void stopGuarding() {
        cancelAlert();
        guarding = false;
        Session.setGuardEnabled(false);
        if (notificationManager != null) {
            notificationManager.cancel(NOTIFY_ALARM);
        }
        stopForeground(true);
        stopSelf();
    }

    // ===================== 传感器序列模拟（测试用，走同一判定逻辑） =====================

    private void simulateSensorFallSequence() {
        if (alerting) {
            return;
        }
        resetDetector();
        clearCapture();
        lastFallTriggerAt = 0;
        final int token = ++simToken;
        // 9.8 静止 → 1.2/1.0/1.5 自由落体 → 撞击（随当前灵敏度调整）→ 持续 9.8 静止约 1.6 秒
        final double[] values = new double[32];
        values[0] = 9.8;
        values[1] = 1.2;
        values[2] = 1.0;
        values[3] = 1.5;
        values[4] = Math.max(24.0, impactThreshold() + 4.0);
        for (int i = 5; i < values.length; i++) {
            values[i] = 9.8 + ((i % 2 == 0) ? 0.05 : -0.05);
        }
        for (int i = 0; i < values.length; i++) {
            final double v = values[i];
            handler.postDelayed(() -> {
                if (simToken != token) {
                    return;
                }
                handleAccel(0, 0, v);
            }, i * 60L);
        }
        Log.i(TAG, "开始注入传感器测试序列");
    }
}
