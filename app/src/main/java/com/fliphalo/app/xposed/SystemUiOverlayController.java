package com.fliphalo.app.xposed;

import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.hardware.SensorEventListener;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;

import com.fliphalo.app.core.CallTakeoverDetector;
import com.fliphalo.app.core.FoldedSensorGuard;
import com.fliphalo.app.core.HaloConfig;
import com.fliphalo.app.engine.CallTakeoverView;
import com.fliphalo.app.engine.ChargeAnimView;
import com.fliphalo.app.engine.CharacterPackManager;
import com.fliphalo.app.engine.FluidAnimClip;
import com.fliphalo.app.engine.HaloRenderView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import de.robv.android.xposed.XposedBridge;

/**
 * 运行在 com.android.systemui 进程内的外屏灵光核心控制器（v2.1 高可靠版）：
 *
 * 1. 免 Root 一键重启系统界面：监听 ACTION_RESTART_SYSUI，回传 ACK 后自杀交由 SystemServer 瞬间拉起新版本；
 * 2. 彻底修复偶发漏触发的 3 大竞态：
 *    - 记录到账瞬间 wasAsleepAtArrival，避免 100ms 口袋探测期间被 HyperOS 原生通知亮屏抢跑误杀；
 *    - 保护新建覆盖窗 1000ms 内不受上一轮延迟到达的 ACTION_SCREEN_OFF 广播误拆；
 *    - 播完/被拆时全链路日志可追踪；
 * 3. 绑定宿主 Application Context 给 CharacterPackManager，确保透明 WebP 萌宠在 SystemUI 100% 稳定加载。
 */
public final class SystemUiOverlayController {

    private static final String TAG = "FlipHaloSysUI";
    private static volatile SystemUiOverlayController instance;

    private final Context sysuiCtx;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile HaloConfig config;

    // 活跃外屏覆盖窗状态
    private WindowManager activeWm;
    private HaloRenderView activeView;
    private boolean weWokeScreen = false;

    // 活跃来电接管覆盖窗状态（v1.0.4 系统电话专享）
    private WindowManager activeCallWm;
    private CallTakeoverView activeCallView;
    private CallTakeoverDetector.CallInfo activeCallInfo;
    private SensorEventListener callUprightTracker = null;
    private boolean isCallPreviewSession = false;
    private long activeCallStartedAtMs = 0L;
    private Runnable callWatchdogRunnable = null;
    private Runnable callUnfoldPoller = null;

    // 活跃外屏充电动画覆盖窗状态（v1.2.0 息屏单次 4 秒干饭/吃饱）
    private WindowManager activeChargeWm;
    private ChargeAnimView activeChargeView;
    private SensorEventListener chargeUprightTracker = null;
    private boolean chargeWeWokeScreen = false;
    private boolean isChargePreviewSession = false;
    private long activeChargeStartedAtMs = 0L;
    private Runnable chargeWatchdogRunnable = null;
    private Runnable chargePendingRemoveRunnable = null;
    private int lastBatteryPct = 68;
    private boolean lastBatteryPlugged = false;
    private boolean fullTriggeredThisPlug = false;

    private boolean isPreviewSession = false;
    private long overlayStartedAtMs = 0L;
    private Runnable pendingRemoveRunnable = null;
    private Runnable hardWatchdogRunnable = null;
    private PowerManager.WakeLock triggerWakeLock = null;

    // 群消息连发状态 & 亮屏/息屏时间戳
    private long lastAnimEndMs = 0L;
    private boolean activeSessionPlayedAnim = false;
    private long lastTriggerMs = 0L;
    private long lastScreenOnMs = 0L;
    private long lastScreenOffMs = 0L;
    private long lastOurSleepMs = 0L;
    private long userDismissedUntilMs = 0L;

    /** 息屏来信由本模块主动唤醒播放光效期间，精准抑制系统人脸解锁模块通电扫描（带硬超时兜底，绝不永久拦截） */
    private static final long FACE_SUPPRESS_MAX_MS = 15000L;
    private static volatile long suppressFaceUnlockUntilMs = 0L;

    public static boolean isSuppressingFaceUnlock() {
        long until = suppressFaceUnlockUntilMs;
        if (until <= 0L) return false;
        if (SystemClock.elapsedRealtime() > until) {
            suppressFaceUnlockUntilMs = 0L;
            return false;
        }
        return true;
    }

    private static void armFaceUnlockSuppression(long durationMs) {
        suppressFaceUnlockUntilMs = SystemClock.elapsedRealtime() + durationMs;
    }

    private static void clearFaceUnlockSuppression() {
        suppressFaceUnlockUntilMs = 0L;
    }

    private final Runnable[] pendingDemoRunnables = new Runnable[2];

    private SystemUiOverlayController(Context ctx) {
        this.sysuiCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        CharacterPackManager.setHostAppContext(this.sysuiCtx);
        CharacterPackManager.setLogger(XposedBridge::log);
        initConfig();
        FoldedSensorGuard.startHingeMonitor(this.sysuiCtx);
        FoldedSensorGuard.startOrientationMonitor(this.sysuiCtx);
        if (isScreenInteractive()) {
            this.lastScreenOnMs = SystemClock.elapsedRealtime();
            this.lastScreenOffMs = 0L;
        } else {
            this.lastScreenOffMs = SystemClock.elapsedRealtime();
            this.lastScreenOnMs = 0L;
        }
        registerReceivers();
        XposedBridge.log(TAG + ": initialized in " + this.sysuiCtx.getPackageName());
    }

    public static SystemUiOverlayController ensureInit(Context ctx) {
        if (ctx == null) return instance;
        if (instance == null) {
            synchronized (SystemUiOverlayController.class) {
                if (instance == null) {
                    instance = new SystemUiOverlayController(ctx);
                }
            }
        }
        return instance;
    }

    private void initConfig() {
        reloadConfig();
    }

    private void reloadConfig() {
        HaloConfig cached = HaloConfig.loadSysUiCache(sysuiCtx);
        if (cached != null) {
            config = cached;
            return;
        }
        if (config == null) {
            config = new HaloConfig();
        }
    }

    private void registerReceivers() {
        BroadcastReceiver br = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || intent.getAction() == null) return;
                String action = intent.getAction();
                if (FlipHaloBridge.ACTION_SYNC_CONFIG.equals(action)) {
                    String json = intent.getStringExtra(FlipHaloBridge.EXTRA_CONFIG_JSON);
                    if (json != null && !json.isEmpty()) {
                        config = HaloConfig.fromJson(json);
                        HaloConfig.saveSysUiCache(sysuiCtx, json);
                    }
                } else if (FlipHaloBridge.ACTION_PING.equals(action)) {
                    Intent pong = new Intent(FlipHaloBridge.ACTION_PONG);
                    pong.setPackage(FlipHaloBridge.MODULE_PKG);
                    pong.putExtra(FlipHaloBridge.EXTRA_SYSUI_READY, true);
                    pong.putExtra(FlipHaloBridge.EXTRA_LOADED_VERSION, FlipHaloBridge.MODULE_VERSION_CODE);
                    try { sysuiCtx.sendBroadcast(pong); } catch (Throwable ignored) {}
                } else if (FlipHaloBridge.ACTION_RESTART_SYSUI.equals(action)) {
                    // 免 Root 一键重启系统界面：先发回执，120ms 后自杀，由 SystemServer 瞬间拉起加载新版模块
                    XposedBridge.log(TAG + ": received ACTION_RESTART_SYSUI, restarting SystemUI cleanly");
                    Intent ack = new Intent(FlipHaloBridge.ACTION_RESTART_ACK);
                    ack.setPackage(FlipHaloBridge.MODULE_PKG);
                    try { sysuiCtx.sendBroadcast(ack); } catch (Throwable ignored) {}
                    mainHandler.postDelayed(() -> Process.killProcess(Process.myPid()), 120L);
                } else if (FlipHaloBridge.ACTION_PREVIEW.equals(action)) {
                    String json = intent.getStringExtra(FlipHaloBridge.EXTRA_CONFIG_JSON);
                    if (json != null && !json.isEmpty()) {
                        config = HaloConfig.fromJson(json);
                        HaloConfig.saveSysUiCache(sysuiCtx, json);
                    }
                    boolean burst = intent.getBooleanExtra(FlipHaloBridge.EXTRA_BURST_DEMO, false);
                    mainHandler.post(() -> startPreviewDemo(burst));
                } else if (FlipHaloBridge.ACTION_PREVIEW_CALL.equals(action)) {
                    String json = intent.getStringExtra(FlipHaloBridge.EXTRA_CONFIG_JSON);
                    if (json != null && !json.isEmpty()) {
                        config = HaloConfig.fromJson(json);
                        HaloConfig.saveSysUiCache(sysuiCtx, json);
                    }
                    mainHandler.post(SystemUiOverlayController.this::startCallPreviewDemo);
                } else if (FlipHaloBridge.ACTION_PREVIEW_CHARGE.equals(action)) {
                    String json = intent.getStringExtra(FlipHaloBridge.EXTRA_CONFIG_JSON);
                    if (json != null && !json.isEmpty()) {
                        config = HaloConfig.fromJson(json);
                        HaloConfig.saveSysUiCache(sysuiCtx, json);
                    }
                    final String act = intent.getStringExtra(FlipHaloBridge.EXTRA_CHARGE_ACTION);
                    mainHandler.post(() -> startChargePreviewDemo(act));
                } else if (Intent.ACTION_BATTERY_CHANGED.equals(action)) {
                    int level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                    int scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                    int plugged = intent.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0);
                    if (level >= 0 && scale > 0) {
                        lastBatteryPct = Math.max(0, Math.min(100, Math.round(level * 100f / scale)));
                    }
                    boolean isPlug = plugged != 0;
                    HaloConfig cfgNow = config != null ? config : new HaloConfig();
                    int fullTh = Math.max(50, Math.min(100, cfgNow.chargeFullThreshold));
                    if (isPlug && lastBatteryPct >= fullTh && !fullTriggeredThisPlug) {
                        fullTriggeredThisPlug = true;
                        lastBatteryPlugged = true;
                        final boolean awakeNow = isUserAlreadyAwakeBeforePowerEvent();
                        mainHandler.post(() -> onRealChargeEvent("full", lastBatteryPct, awakeNow));
                    } else {
                        lastBatteryPlugged = isPlug;
                        if (!isPlug) fullTriggeredThisPlug = false;
                    }
                } else if (Intent.ACTION_POWER_CONNECTED.equals(action)) {
                    lastBatteryPlugged = true;
                    HaloConfig cfgNow = config != null ? config : new HaloConfig();
                    int fullTh = Math.max(50, Math.min(100, cfgNow.chargeFullThreshold));
                    fullTriggeredThisPlug = (lastBatteryPct >= fullTh);
                    final String act = (lastBatteryPct >= fullTh) ? "full" : "eat";
                    final boolean awakeBeforePlug = isUserAlreadyAwakeBeforePowerEvent();
                    acquireTriggerWakeLock();
                    mainHandler.post(() -> onRealChargeEvent(act, lastBatteryPct, awakeBeforePlug));
                } else if (Intent.ACTION_POWER_DISCONNECTED.equals(action)) {
                    lastBatteryPlugged = false;
                    fullTriggeredThisPlug = false;
                    HaloConfig cfgNow = config != null ? config : new HaloConfig();
                    int fullTh = Math.max(50, Math.min(100, cfgNow.chargeFullThreshold));
                    final String act = (lastBatteryPct >= fullTh) ? "full" : "hungry";
                    final boolean awakeBeforePlug = isUserAlreadyAwakeBeforePowerEvent();
                    acquireTriggerWakeLock();
                    mainHandler.post(() -> onRealChargeEvent(act, lastBatteryPct, awakeBeforePlug));
                } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    lastScreenOnMs = SystemClock.elapsedRealtime();
                } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                    // 解锁进桌面后，无条件确保任何外屏黑屏覆盖窗被彻底移除
                    mainHandler.post(() -> {
                        flushPendingRemove();
                        dismissOverlay(false);
                        dismissChargeOverlay(false);
                    });
                } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    lastScreenOffMs = SystemClock.elapsedRealtime();
                    // 息屏/放回桌面瞬间抓拍一次 220ms 重力方向，供平放桌面来消息时准确复现放下前的朝向
                    FoldedSensorGuard.sampleOrientationOnce(sysuiCtx);
                    // 关键防竞态：如果覆盖窗是在 1 秒内刚拉起的，忽略上一轮息屏延迟到达的 ACTION_SCREEN_OFF！
                    long elapsedSinceStart = SystemClock.elapsedRealtime() - overlayStartedAtMs;
                    if (activeView != null && elapsedSinceStart < 1000L) {
                        XposedBridge.log(TAG + ": ignored stale ACTION_SCREEN_OFF (" + elapsedSinceStart + "ms)");
                        return;
                    }
                    long elapsedChargeStart = SystemClock.elapsedRealtime() - activeChargeStartedAtMs;
                    if (activeChargeView != null && elapsedChargeStart < 1000L) {
                        return;
                    }
                    mainHandler.post(() -> {
                        dismissOverlay(false);
                        dismissChargeOverlay(false);
                        if (activeCallView != null && (SystemClock.elapsedRealtime() - activeCallStartedAtMs) >= 1500L) {
                            dismissCallOverlay("screen_off");
                        }
                    });
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(FlipHaloBridge.ACTION_SYNC_CONFIG);
        f.addAction(FlipHaloBridge.ACTION_PING);
        f.addAction(FlipHaloBridge.ACTION_RESTART_SYSUI);
        f.addAction(FlipHaloBridge.ACTION_PREVIEW);
        f.addAction(FlipHaloBridge.ACTION_PREVIEW_CALL);
        f.addAction(FlipHaloBridge.ACTION_PREVIEW_CHARGE);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                sysuiCtx.registerReceiver(br, f, Context.RECEIVER_EXPORTED);
            } else {
                sysuiCtx.registerReceiver(br, f);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": registerReceiver failed: " + t);
        }
    }

    public void onRealNotification(final String pkg) {
        // 息屏深度休眠 (Doze) 时，先立刻持短时 PARTIAL_WAKE_LOCK 护送异步口袋探测与亮屏唤醒，杜绝 CPU 半路睡死漏触发！
        acquireTriggerWakeLock();
        mainHandler.post(() -> handleRealNotificationOnMain(pkg));
    }

    private void acquireTriggerWakeLock() {
        try {
            if (triggerWakeLock == null) {
                PowerManager pm = (PowerManager) sysuiCtx.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    triggerWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FlipHalo:alert");
                    triggerWakeLock.setReferenceCounted(false);
                }
            }
            if (triggerWakeLock != null) {
                triggerWakeLock.acquire(7000L);
            }
        } catch (Throwable ignored) {
        }
    }

    private void releaseTriggerWakeLock() {
        try {
            if (triggerWakeLock != null && triggerWakeLock.isHeld()) {
                triggerWakeLock.release();
            }
        } catch (Throwable ignored) {
        }
    }

    private void handleRealNotificationOnMain(String pkg) {
        if (activeCallView != null) {
            releaseTriggerWakeLock();
            return;
        }
        HaloConfig cfg = this.config != null ? this.config : new HaloConfig();
        if (cfg.mode == HaloConfig.MODE_OFF) {
            releaseTriggerWakeLock();
            return;
        }

        if (!cfg.isPackageAllowed(pkg)) {
            XposedBridge.log(TAG + ": skip(filtered) pkg=" + pkg);
            releaseTriggerWakeLock();
            return;
        }

        if (cfg.dndSilence && isDoNotDisturbActive()) {
            XposedBridge.log(TAG + ": skip(dnd) pkg=" + pkg);
            releaseTriggerWakeLock();
            return;
        }

        if (cfg.nightModeEnabled) {
            java.util.Calendar cal = java.util.Calendar.getInstance();
            int nowMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE);
            if (cfg.isInNightWindow(nowMin)) {
                XposedBridge.log(TAG + ": skip(night " + HaloConfig.formatMinutes(nowMin) + ") pkg=" + pkg);
                releaseTriggerWakeLock();
                return;
            }
        }

        if (!FoldedSensorGuard.isFolded(sysuiCtx)) {
            releaseTriggerWakeLock();
            return;
        }

        long now = SystemClock.elapsedRealtime();
        boolean overlayActive = (activeView != null);
        boolean interactive = isScreenInteractive();
        boolean keyguardLocked = isKeyguardLocked();

        // 精准过滤：仅当「用户已经解锁正在使用外屏」或「用户刚主动点击关掉光效看锁屏（8 秒内）」时跳过；
        // 只要外屏处于合盖锁屏/息屏/刚熄灭过渡期，100% 稳定触发！
        if (!overlayActive && interactive) {
            if (!keyguardLocked) {
                XposedBridge.log(TAG + ": skip(unlocked) pkg=" + pkg);
                releaseTriggerWakeLock();
                return;
            }
            if (now < userDismissedUntilMs) {
                XposedBridge.log(TAG + ": skip(userDismissed) pkg=" + pkg);
                releaseTriggerWakeLock();
                return;
            }
        }

        if (now - lastTriggerMs < 150L) {
            return;
        }
        lastTriggerMs = now;

        final int color = cfg.resolveColorForPackage(pkg);
        final String tag = HaloConfig.shortAppLabel(pkg);
        final Bitmap appIcon = cfg.showAppIcon ? loadAppIconBitmap(sysuiCtx, pkg) : null;
        final boolean wasAsleepOrFading = (!interactive || (now - lastOurSleepMs < 600L) || keyguardLocked);

        XposedBridge.log(TAG + ": trigger pkg=" + pkg + " active=" + overlayActive
                + " asleep=" + !interactive + " locked=" + keyguardLocked);

        // 正在播放中收到新消息 → 立即强制流光切色重置，不打断萌宠！
        if (overlayActive && activeView != null) {
            activeView.triggerBurstHaloReset(color, tag, appIcon);
            return;
        }

        // 口袋 / 扣桌防误亮探测（全程由 PARTIAL_WAKE_LOCK 护航，0 睡死漏触）
        if (cfg.pocketGuard) {
            FoldedSensorGuard.checkPocketOccludedOnce(sysuiCtx, occluded -> {
                if (occluded) {
                    XposedBridge.log(TAG + ": skip(pocket) pkg=" + pkg);
                    releaseTriggerWakeLock();
                    return;
                }
                dispatchColdTrigger(cfg, color, tag, appIcon, wasAsleepOrFading);
            });
        } else {
            dispatchColdTrigger(cfg, color, tag, appIcon, wasAsleepOrFading);
        }
    }

    private void dispatchColdTrigger(
            HaloConfig cfg, int color, String tag, Bitmap appIcon, boolean shouldSleepOnFinish) {
        if (!FoldedSensorGuard.isFolded(sysuiCtx)) {
            releaseTriggerWakeLock();
            return;
        }
        if (isScreenInteractive() && !isKeyguardLocked()) {
            releaseTriggerWakeLock();
            return;
        }

        long now = SystemClock.elapsedRealtime();
        if (activeView != null) {
            activeView.triggerBurstHaloReset(color, tag, appIcon);
            armHardWatchdog(activeWm, activeView);
            return;
        }
        // 按「上一次萌宠动画播放结束时间」计算冷却间隔，直观匹配「播完多久后再播新动画」防群消息轰炸
        boolean inCooldown = cfg.animCooldownSec > 0
                && lastAnimEndMs > 0L
                && (now - lastAnimEndMs) < (cfg.animCooldownSec * 1000L);
        boolean forceHalo = inCooldown;
        boolean suppressAnim = inCooldown;
        activeSessionPlayedAnim = !suppressAnim
                && (cfg.mode == HaloConfig.MODE_BOTH || cfg.mode == HaloConfig.MODE_ANIM_ONLY);
        showOverlay(cfg, color, tag, appIcon, forceHalo, suppressAnim, false, shouldSleepOnFinish);
    }

    private void startPreviewDemo(boolean burst) {
        cancelPendingDemos();
        dismissOverlay(false);
        HaloConfig cfg = this.config != null ? this.config : new HaloConfig();
        if (cfg.mode == HaloConfig.MODE_OFF) {
            HaloConfig copy = HaloConfig.fromJson(cfg.toJson());
            copy.mode = HaloConfig.MODE_BOTH;
            cfg = copy;
        }
        final int c1 = cfg.perAppColor ? 0xFF22C55E : cfg.color;
        final Bitmap wxIcon = cfg.showAppIcon ? loadAppIconBitmap(sysuiCtx, "com.tencent.mm") : null;
        final Bitmap qqIcon = cfg.showAppIcon ? loadAppIconBitmap(sysuiCtx, "com.tencent.mobileqq") : null;
        Bitmap larkTry = cfg.showAppIcon ? loadAppIconBitmap(sysuiCtx, "com.ss.android.lark") : null;
        final Bitmap thirdIcon = larkTry != null ? larkTry : wxIcon;
        showOverlay(cfg, c1, "微信", wxIcon, false, false, true, false);

        if (burst) {
            // 1. 播放中段（1.4s）模拟群消息突发切色（流光瞬间切 QQ 蓝并续命，不打断当前萌宠动作）
            pendingDemoRunnables[0] = () -> {
                if (activeView != null) {
                    activeView.triggerBurstHaloReset(0xFF38BDF8, "QQ", qqIcon);
                    armHardWatchdog(activeWm, activeView);
                }
            };
            // 2. 首条动作播完（4.15s）无缝衔接第二条连续消息：萌宠立刻再次登场举起 QQ 图标 + 蓝紫流光！
            pendingDemoRunnables[1] = () -> {
                if (activeView != null) {
                    activeView.startAlert(0xFF38BDF8, "QQ", qqIcon, false, false);
                    armHardWatchdog(activeWm, activeView);
                }
            };
            mainHandler.postDelayed(pendingDemoRunnables[0], 1400L);
            mainHandler.postDelayed(pendingDemoRunnables[1], 4150L);
        }
    }

    private void cancelPendingDemos() {
        for (int i = 0; i < pendingDemoRunnables.length; i++) {
            if (pendingDemoRunnables[i] != null) {
                mainHandler.removeCallbacks(pendingDemoRunnables[i]);
                pendingDemoRunnables[i] = null;
            }
        }
    }

    private void flushPendingRemove() {
        Runnable r = pendingRemoveRunnable;
        if (r != null) {
            mainHandler.removeCallbacks(r);
            pendingRemoveRunnable = null;
            r.run();
        }
    }

    private void armHardWatchdog(final WindowManager wm, final HaloRenderView view) {
        if (hardWatchdogRunnable != null) {
            mainHandler.removeCallbacks(hardWatchdogRunnable);
            hardWatchdogRunnable = null;
        }
        hardWatchdogRunnable = () -> {
            hardWatchdogRunnable = null;
            XposedBridge.log(TAG + ": hard watchdog force-removing FlipHaloOverlay");
            if (activeView == view) {
                dismissOverlay(false);
            } else {
                safeRemoveView(wm, view);
                if (activeView == null) releaseTriggerWakeLock();
            }
        };
        // 最长绝对不超过 12 秒，任何异常/切屏/折叠展开都绝不可能让纯黑遮罩永久残留！
        mainHandler.postDelayed(hardWatchdogRunnable, 12000L);
        if (isSuppressingFaceUnlock()) {
            armFaceUnlockSuppression(FACE_SUPPRESS_MAX_MS);
        }
    }

    private void showOverlay(
            HaloConfig cfg, int color, String tag, Bitmap appIcon,
            boolean forceHalo, boolean suppressAnim, boolean preview, boolean shouldSleepOnFinish) {
        // 关键修复：绝对不能只 removeCallbacks 取消旧窗口的移除任务，必须立刻同步执行移除，杜绝孤儿黑屏遮罩永久残留！
        flushPendingRemove();
        dismissOverlay(false);

        DisplayManager dm = (DisplayManager) sysuiCtx.getSystemService(Context.DISPLAY_SERVICE);
        Display targetDisplay = dm != null ? dm.getDisplay(Display.DEFAULT_DISPLAY) : null;
        Context displayCtx = (targetDisplay != null)
                ? sysuiCtx.createDisplayContext(targetDisplay) : sysuiCtx;
        final WindowManager wm = (WindowManager) displayCtx.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) {
            releaseTriggerWakeLock();
            return;
        }

        final HaloRenderView view = new HaloRenderView(displayCtx);
        view.setConfig(cfg);
        view.setMiniPreviewMode(false);

        view.setOnClickListener(v -> {
            cancelPendingDemos();
            if (!isPreviewSession) {
                userDismissedUntilMs = SystemClock.elapsedRealtime() + 8000L;
            }
            if (activeView == view) {
                dismissOverlay(false);
            } else {
                // 即使该视图已脱离 activeView 指针，点击也必须强制立刻移除自身！
                safeRemoveView(wm, view);
                if (activeView == null) {
                    clearFaceUnlockSuppression();
                    releaseTriggerWakeLock();
                }
            }
        });

        view.setPlaybackListener(() -> mainHandler.post(() -> {
            if (activeView == view) {
                boolean shouldSleep = (!isPreviewSession && weWokeScreen);
                dismissOverlay(shouldSleep);
            } else {
                safeRemoveView(wm, view);
                if (activeView == null) releaseTriggerWakeLock();
            }
        }));

        if (!attachSystemOverlay(wm, view)) {
            XposedBridge.log(TAG + ": failed to attach overlay window");
            releaseTriggerWakeLock();
            return;
        }

        long now = SystemClock.elapsedRealtime();
        boolean recentlySlept = (now - lastOurSleepMs) < 500L;
        boolean needWakeNow = (!preview && (!isScreenInteractive() || recentlySlept));
        this.activeWm = wm;
        this.activeView = view;
        this.isPreviewSession = preview;
        this.weWokeScreen = (!preview && shouldSleepOnFinish);
        this.overlayStartedAtMs = now;
        armHardWatchdog(wm, view);

        boolean obeyRotationLock = cfg.followRotationLock && FoldedSensorGuard.isSystemRotationLocked(sysuiCtx);
        if (obeyRotationLock) {
            // 用户开启了方向锁定且勾选了「跟随系统方向锁定」：严格按系统当前亮屏方向播放，绝不额外旋转
            view.setUprightDegrees(-1);
        } else {
            // 开播快照锁定（Orientation Lock-on-Start）：仅在动画启动瞬间读取最新记忆方向，
            // 播放期间不再响应陀螺仪/重力旋转，防止拿起手机时贴边动画与双摄避让中途乱跳导致看不清消息。
            view.setUprightDegrees(FoldedSensorGuard.getLastKnownCoverDeg());
        }

        if (needWakeNow) {
            // 在真正调用 PowerManager.wakeUp() 之前挂起人脸解锁抑制，防止 SystemUI 监听到亮屏后启动前置摄像头扫描
            armFaceUnlockSuppression(FACE_SUPPRESS_MAX_MS);
            wakeUpScreenNative();
            if (recentlySlept) {
                // 若新消息刚好踩在上一轮 goToSleep 200ms 过渡尾巴上，140ms 后补一次保险唤醒！
                mainHandler.postDelayed(() -> {
                    if (activeView == view && !isScreenInteractive()) {
                        armFaceUnlockSuppression(FACE_SUPPRESS_MAX_MS);
                        wakeUpScreenNative();
                    }
                }, 140L);
            }
        }

        view.startAlert(color, tag, appIcon, forceHalo, suppressAnim);
    }

    /**
     * 提取来信 App 的真实高清圆角图标（256px，微信/QQ/飞书/任意应用），供萌宠怀抱或高举展示。
     */
    public static Bitmap loadAppIconBitmap(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return null;
        try {
            Drawable d = ctx.getPackageManager().getApplicationIcon(pkg);
            if (d == null) return null;
            int sz = 256;
            Bitmap out = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Path clip = new Path();
            clip.addRoundRect(new RectF(0, 0, sz, sz), sz * 0.24f, sz * 0.24f, Path.Direction.CW);
            c.clipPath(clip);
            d.setBounds(0, 0, sz, sz);
            d.draw(c);
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private boolean attachSystemOverlay(WindowManager wm, View view) {
        int[] types = new int[]{
                2024, // TYPE_NAVIGATION_BAR_PANEL
                2017, // TYPE_STATUS_BAR_SUB_PANEL
                2006, // TYPE_SYSTEM_OVERLAY
                2009, // TYPE_KEYGUARD_DIALOG
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        };
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;

        for (int t : types) {
            try {
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        t, flags, PixelFormat.OPAQUE);
                lp.setTitle("FlipHaloOverlay");
                lp.windowAnimations = 0;
                lp.preferredRefreshRate = 60f;
                lp.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED;
                if (Build.VERSION.SDK_INT >= 30) {
                    lp.layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
                    lp.setFitInsetsTypes(0);
                }
                applyNoAnimPrivateFlags(lp);
                wm.addView(view, lp);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static void applyNoAnimPrivateFlags(WindowManager.LayoutParams lp) {
        try {
            Field pf = WindowManager.LayoutParams.class.getField("privateFlags");
            int val = pf.getInt(lp);
            pf.setInt(lp, val | 0x00000040 | 0x20000000);
        } catch (Throwable ignored) {
        }
    }

    private void dismissOverlay(boolean goToSleepFirst) {
        cancelPendingDemos();
        if (hardWatchdogRunnable != null) {
            mainHandler.removeCallbacks(hardWatchdogRunnable);
            hardWatchdogRunnable = null;
        }
        final WindowManager wm = this.activeWm;
        final HaloRenderView view = this.activeView;
        final boolean wasRealAnim = (!this.isPreviewSession && this.activeSessionPlayedAnim);
        this.activeWm = null;
        this.activeView = null;
        this.weWokeScreen = false;
        this.isPreviewSession = false;
        this.activeSessionPlayedAnim = false;
        if (wasRealAnim) {
            this.lastAnimEndMs = SystemClock.elapsedRealtime();
        }

        if (view == null) {
            if (!goToSleepFirst) {
                clearFaceUnlockSuppression();
            }
            return;
        }

        if (goToSleepFirst) {
            // 播完瞬间立刻销毁底层硬件 MediaCodec 与解码缓存，再执行息屏和延迟拆窗，避免息屏瞬间挂起残留 VPU 会话
            try { view.stopAndRelease(); } catch (Throwable ignored) {}
            lastOurSleepMs = SystemClock.elapsedRealtime();
            goToSleepNative();
            pendingRemoveRunnable = () -> {
                pendingRemoveRunnable = null;
                safeRemoveView(wm, view);
                if (activeView == null) {
                    clearFaceUnlockSuppression();
                    releaseTriggerWakeLock();
                }
            };
            mainHandler.postDelayed(pendingRemoveRunnable, 180L);
        } else {
            clearFaceUnlockSuppression();
            safeRemoveView(wm, view);
            if (activeView == null) releaseTriggerWakeLock();
        }
    }

    private void safeRemoveView(WindowManager wm, HaloRenderView view) {
        try { view.stopAndRelease(); } catch (Throwable ignored) {}
        if (wm != null) {
            try { wm.removeViewImmediate(view); } catch (Throwable ignored) {}
        }
    }

    private boolean isDoNotDisturbActive() {
        try {
            NotificationManager nm = (NotificationManager) sysuiCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                int f = nm.getCurrentInterruptionFilter();
                if (f != NotificationManager.INTERRUPTION_FILTER_ALL
                        && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        try {
            return android.provider.Settings.Global.getInt(sysuiCtx.getContentResolver(), "zen_mode", 0) != 0;
        } catch (Throwable ignored) {}
        return false;
    }

    private boolean isScreenInteractive() {
        try {
            PowerManager pm = (PowerManager) sysuiCtx.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isInteractive();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isKeyguardLocked() {
        try {
            KeyguardManager km = (KeyguardManager) sysuiCtx.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void wakeUpScreenNative() {
        try {
            PowerManager pm = (PowerManager) sysuiCtx.getSystemService(Context.POWER_SERVICE);
            if (pm == null) return;
            long now = SystemClock.uptimeMillis();
            try {
                Method m = PowerManager.class.getMethod("wakeUp", long.class, int.class, String.class);
                m.invoke(pm, now, 2, "fliphalo:notify");
                return;
            } catch (NoSuchMethodException ignored) {
            }
            Method m2 = PowerManager.class.getMethod("wakeUp", long.class, String.class);
            m2.invoke(pm, now, "fliphalo:notify");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": wakeUp failed: " + t);
        }
    }

    private void goToSleepNative() {
        try {
            PowerManager pm = (PowerManager) sysuiCtx.getSystemService(Context.POWER_SERVICE);
            if (pm == null) return;
            long now = SystemClock.uptimeMillis();
            try {
                Method m = PowerManager.class.getMethod("goToSleep", long.class, int.class, int.class);
                m.invoke(pm, now, 0, 0);
                return;
            } catch (NoSuchMethodException ignored) {
            }
            Method m2 = PowerManager.class.getMethod("goToSleep", long.class);
            m2.invoke(pm, now);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": goToSleep failed: " + t);
        }
    }

    // ==================== v1.0.4 外屏来电接管（测试版） ====================

    public void startCallPreviewDemo() {
        CallTakeoverDetector.CallInfo demo = new CallTakeoverDetector.CallInfo(
                "fliphalo:preview_call",
                "com.android.incallui",
                CallTakeoverDetector.TYPE_SYSTEM_PHONE,
                "系统来电（模拟预览）",
                "林小夏",
                "上海 移动 · 卡1",
                0xFF22C55E,
                false,
                null, null, null, null, null
        );
        showCallTakeoverOnMain(demo, true);
    }

    public void onIncomingCall(final CallTakeoverDetector.CallInfo info) {
        if (info == null) return;
        mainHandler.post(() -> showCallTakeoverOnMain(info, false));
    }

    public void onCallEnded(final String sbnKey, final String reason) {
        mainHandler.post(() -> {
            if (activeCallView == null || activeCallInfo == null || isCallPreviewSession) return;
            if (sbnKey == null || sbnKey.equals(activeCallInfo.sbnKey)) {
                dismissCallOverlay(reason != null ? reason : "ended");
            }
        });
    }

    private static int toVerticalCallDeg(int deg) {
        return (deg == 180) ? 180 : 0;
    }

    private void showCallTakeoverOnMain(final CallTakeoverDetector.CallInfo info, final boolean isPreview) {
        HaloConfig cfg = this.config != null ? this.config : new HaloConfig();
        if (!isPreview && (cfg.callMode == HaloConfig.MODE_OFF || !cfg.callTakeoverEnabled)) {
            return;
        }
        if (!isPreview && !FoldedSensorGuard.isFolded(sysuiCtx)) {
            XposedBridge.log(TAG + ": [CALL] skipped (phone unfolded) " + info.sourceLabel);
            return;
        }
        if (!isPreview) {
            int cs = queryTelephonyCallState();
            if (cs >= 0 && cs != TelephonyManager.CALL_STATE_RINGING) {
                XposedBridge.log(TAG + ": [CALL] skipped (not ringing, state=" + cs + ") " + info.sourceLabel);
                return;
            }
        }

        // 若同一来电通知刷新，原地更新信息，避免闪烁
        if (activeCallView != null && activeCallInfo != null && info.sbnKey.equals(activeCallInfo.sbnKey)) {
            activeCallInfo = info;
            Bitmap av = loadIconBitmapSafely(info.largeIcon);
            activeCallView.bindCall(info, null, av, null, null);
            return;
        }

        // 优先清理普通消息光效窗或旧来电窗
        if (activeView != null) {
            dismissOverlay(false);
        }
        if (activeCallView != null) {
            dismissCallOverlay("replaced_by_new_call");
        }

        WindowManager wm = (WindowManager) sysuiCtx.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;

        CallTakeoverView callView = new CallTakeoverView(sysuiCtx);
        callView.setConfig(cfg);

        // 来电方向规则（与消息通知区分）：
        // 1. 仅支持上下两向（0° / 180°），绝不横屏 90°/270°；
        // 2. 开启系统方向锁定 -> 严格跟随系统方向；
        // 3. 未开启方向锁定 -> 初始读最后一次放下方向（夹紧到 0°/180°），且响铃期间随拿手机习惯实时上下自适应翻转！
        boolean obeyRotationLock = cfg.followRotationLock && FoldedSensorGuard.isSystemRotationLocked(sysuiCtx);
        if (obeyRotationLock) {
            callView.setUprightDegrees(-1);
        } else {
            int initDeg = FoldedSensorGuard.getLastKnownCoverDeg();
            callView.setUprightDegrees(initDeg < 0 ? 0 : toVerticalCallDeg(initDeg));
            callUprightTracker = FoldedSensorGuard.registerUprightTracker(sysuiCtx, deg -> {
                if (deg == 0 || deg == 180) {
                    mainHandler.post(() -> {
                        if (activeCallView != null) activeCallView.setUprightDegrees(deg);
                    });
                }
            });
        }

        Bitmap appIcon = loadAppIconBitmap(sysuiCtx, info.packageName);
        Bitmap callerAvatar = loadIconBitmapSafely(info.largeIcon);
        Drawable peekPet = loadCallPeekPet(cfg);
        FluidAnimClip.CallAnimBundle callBundle = loadCallAnimBundle(cfg);

        callView.setCallActionListener(new CallTakeoverView.CallActionListener() {
            @Override
            public void onAccept() {
                if (isPreview) {
                    dismissCallOverlay("preview_accept");
                } else {
                    handleCallAccept(info);
                }
            }

            @Override
            public void onDecline() {
                if (isPreview) {
                    dismissCallOverlay("preview_decline");
                } else {
                    handleCallDecline(info);
                }
            }
        });
        callView.bindCall(info, appIcon, callerAvatar, peekPet, callBundle);

        if (!attachSystemOverlay(wm, callView)) {
            XposedBridge.log(TAG + ": [CALL] failed to attach CallTakeoverView");
            callView.stopAndRelease();
            if (callUprightTracker != null) {
                FoldedSensorGuard.unregisterTracker(sysuiCtx, callUprightTracker);
                callUprightTracker = null;
            }
            return;
        }

        this.activeCallWm = wm;
        this.activeCallView = callView;
        this.activeCallInfo = info;
        this.isCallPreviewSession = isPreview;
        this.activeCallStartedAtMs = SystemClock.elapsedRealtime();

        // 65 秒硬超时兜底（预览模式 25 秒自动退出）
        callWatchdogRunnable = () -> dismissCallOverlay(isPreview ? "preview_timeout" : "watchdog_65s");
        mainHandler.postDelayed(callWatchdogRunnable, isPreview ? 25_000L : 65_000L);

        if (!isPreview) {
            // 翻盖展开 & 系统通话状态监控（400ms 轻量轮询：展开内屏或接通/挂断瞬间 0 延迟撤罩）
            callUnfoldPoller = new Runnable() {
                @Override
                public void run() {
                    if (activeCallView == null) return;
                    if (!FoldedSensorGuard.isFolded(sysuiCtx)) {
                        dismissCallOverlay("unfolded_to_inner_screen");
                        return;
                    }
                    if ((SystemClock.elapsedRealtime() - activeCallStartedAtMs) >= 1200L) {
                        int cs = queryTelephonyCallState();
                        if (cs >= 0 && cs != TelephonyManager.CALL_STATE_RINGING) {
                            dismissCallOverlay("telephony_state_" + cs);
                            return;
                        }
                    }
                    mainHandler.postDelayed(this, 400L);
                }
            };
            mainHandler.postDelayed(callUnfoldPoller, 400L);

            // 响铃期间抑制人脸解锁，并确保亮屏
            armFaceUnlockSuppression(65_000L);
            if (!isScreenInteractive()) {
                wakeUpScreenNative();
            }
        }
        XposedBridge.log(TAG + ": [CALL] CallTakeoverView attached (preview=" + isPreview
                + ", fluid=" + (callBundle != null) + ") for " + info.sourceLabel);
    }

    private static final String[] CALL_ACTION_IDS = {"call_peek", "call_handset", "call_dance"};
    private static final java.util.Random sCallRand = new java.util.Random();

    private FluidAnimClip.CallAnimBundle loadCallAnimBundle(HaloConfig cfg) {
        try {
            String roleId = "gemini";
            String actId = "random";
            if (cfg != null) {
                if (cfg.callRoleId != null && !cfg.callRoleId.isEmpty()) {
                    roleId = cfg.callRoleId;
                } else if (cfg.packId != null && !cfg.packId.isEmpty()) {
                    int idx = cfg.packId.indexOf('_');
                    roleId = idx > 0 ? cfg.packId.substring(0, idx) : cfg.packId;
                }
                if (cfg.callActionId != null && !cfg.callActionId.isEmpty()) {
                    actId = cfg.callActionId;
                }
            }
            if ("random".equals(actId)) {
                actId = CALL_ACTION_IDS[sCallRand.nextInt(CALL_ACTION_IDS.length)];
            }
            FluidAnimClip.CallAnimBundle b = FluidAnimClip.loadCall(sysuiCtx, roleId, actId);
            if (b != null) return b;
            return FluidAnimClip.loadCall(sysuiCtx, "gemini", "call_peek");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private int queryTelephonyCallState() {
        try {
            TelephonyManager tm = (TelephonyManager) sysuiCtx.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm == null) return -1;
            return tm.getCallState();
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private void handleCallAccept(CallTakeoverDetector.CallInfo info) {
        XposedBridge.log(TAG + ": [CALL] user tapped ACCEPT (" + info.sourceLabel + ")");
        dismissCallOverlay("user_accept");
        if (info.acceptIntent != null) {
            sendPendingIntentSafely(info.acceptIntent, "acceptIntent");
        } else if (info.callType == CallTakeoverDetector.TYPE_SYSTEM_PHONE) {
            invokeTelecomMethod("acceptRingingCall");
        } else if (info.contentIntent != null) {
            sendPendingIntentSafely(info.contentIntent, "contentIntent_fallback");
        } else if (info.fullScreenIntent != null) {
            sendPendingIntentSafely(info.fullScreenIntent, "fullScreenIntent_fallback");
        } else {
            XposedBridge.log(TAG + ": [CALL] WARN no accept/content PendingIntent available");
        }
    }

    private void handleCallDecline(CallTakeoverDetector.CallInfo info) {
        XposedBridge.log(TAG + ": [CALL] user tapped DECLINE (" + info.sourceLabel + ")");
        dismissCallOverlay("user_decline");
        if (info.declineIntent != null) {
            sendPendingIntentSafely(info.declineIntent, "declineIntent");
        } else if (info.callType == CallTakeoverDetector.TYPE_SYSTEM_PHONE) {
            invokeTelecomMethod("endCall");
        } else if (info.contentIntent != null) {
            sendPendingIntentSafely(info.contentIntent, "decline_open_native");
        } else if (info.fullScreenIntent != null) {
            sendPendingIntentSafely(info.fullScreenIntent, "decline_open_fsi");
        }
    }

    private void dismissCallOverlay(String reason) {
        if (callWatchdogRunnable != null) {
            mainHandler.removeCallbacks(callWatchdogRunnable);
            callWatchdogRunnable = null;
        }
        if (callUnfoldPoller != null) {
            mainHandler.removeCallbacks(callUnfoldPoller);
            callUnfoldPoller = null;
        }
        if (callUprightTracker != null) {
            FoldedSensorGuard.unregisterTracker(sysuiCtx, callUprightTracker);
            callUprightTracker = null;
        }
        final WindowManager wm = this.activeCallWm;
        final CallTakeoverView view = this.activeCallView;
        this.activeCallWm = null;
        this.activeCallView = null;
        this.activeCallInfo = null;
        this.isCallPreviewSession = false;
        this.activeCallStartedAtMs = 0L;
        clearFaceUnlockSuppression();

        if (view != null) {
            XposedBridge.log(TAG + ": [CALL] dismissing CallTakeoverView reason=" + reason);
            try { view.stopAndRelease(); } catch (Throwable ignored) {}
            if (wm != null) {
                try { wm.removeViewImmediate(view); } catch (Throwable ignored) {}
            }
        }
    }

    private void sendPendingIntentSafely(PendingIntent pi, String label) {
        if (pi == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions opts = ActivityOptions.makeBasic();
                try {
                    Method m = ActivityOptions.class.getMethod("setPendingIntentBackgroundActivityStartMode", int.class);
                    m.invoke(opts, 1); // MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                } catch (Throwable ignored) {}
                pi.send(sysuiCtx, 0, null, null, null, null, opts.toBundle());
            } else {
                pi.send();
            }
            XposedBridge.log(TAG + ": [CALL] sent " + label + " OK");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": [CALL] send " + label + " failed: " + t);
            try { pi.send(); } catch (Throwable ignored) {}
        }
    }

    private void invokeTelecomMethod(String methodName) {
        try {
            TelecomManager tm = (TelecomManager) sysuiCtx.getSystemService(Context.TELECOM_SERVICE);
            if (tm == null) return;
            Method m = TelecomManager.class.getMethod(methodName);
            m.invoke(tm);
            XposedBridge.log(TAG + ": [CALL] TelecomManager." + methodName + " OK");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": [CALL] TelecomManager." + methodName + " failed: " + t);
        }
    }

    private Drawable loadCallPeekPet(HaloConfig cfg) {
        try {
            CharacterPackManager.CharacterPack pack = CharacterPackManager.findPack(
                    sysuiCtx, cfg, cfg != null ? cfg.packId : null);
            if (pack != null) {
                Drawable d = CharacterPackManager.loadAnimatedDrawable(sysuiCtx, pack, "edge_left_peek.webp");
                if (d != null) return d;
            }
            CharacterPackManager.CharacterPack fallback = CharacterPackManager.findPack(sysuiCtx, cfg, "gemini_star");
            if (fallback != null) {
                return CharacterPackManager.loadAnimatedDrawable(sysuiCtx, fallback, "edge_left_peek.webp");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": [CALL] loadCallPeekPet failed: " + t);
        }
        return null;
    }

    private Bitmap loadIconBitmapSafely(Icon icon) {
        if (icon == null) return null;
        try {
            Drawable d = icon.loadDrawable(sysuiCtx);
            if (d == null) return null;
            if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {
                return ((BitmapDrawable) d).getBitmap();
            }
            int w = Math.max(128, d.getIntrinsicWidth());
            int h = Math.max(128, d.getIntrinsicHeight());
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            d.setBounds(0, 0, w, h);
            d.draw(c);
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ==================== v1.2.0 外屏息屏充电动画（单次 4 秒） ====================

    private void startChargePreviewDemo(String actionOverride) {
        HaloConfig cfg = this.config != null ? this.config : new HaloConfig();
        String act = (actionOverride != null && !actionOverride.isEmpty()) ? actionOverride : cfg.chargeActionId;
        int pct = "full".equals(act) ? cfg.chargeFullThreshold : Math.max(15, lastBatteryPct);
        showChargeOverlayOnMain(cfg, act, pct, true, false);
    }

    /**
     * 精准判断在插拔充电线/满电事件到来前，用户是否早已自主亮屏（看锁屏或解锁使用中）：
     * - 仅当屏幕交互为 true，且最近一次真亮屏严格晚于最近一次息屏，且亮屏已持续 >= 900ms 时，才判定为用户本来就亮着屏；
     * - 彻底消除插电瞬间系统抢先亮屏、但 ACTION_SCREEN_ON 广播尚未抵达导致误拦截插电动画的竞态 Bug！
     */
    private boolean isUserAlreadyAwakeBeforePowerEvent() {
        if (!isScreenInteractive()) return false;
        long now = SystemClock.elapsedRealtime();
        return lastScreenOnMs > lastScreenOffMs && (now - lastScreenOnMs) >= 900L;
    }

    private void onRealChargeEvent(final String chargeAction, final int pct, final boolean awakeBeforeEvent) {
        HaloConfig cfg = this.config != null ? this.config : new HaloConfig();
        if (cfg.chargeMode == HaloConfig.MODE_OFF || !cfg.chargeAnimEnabled || activeCallView != null) {
            releaseTriggerWakeLock();
            return;
        }
        if (!FoldedSensorGuard.isFolded(sysuiCtx)) {
            releaseTriggerWakeLock();
            return;
        }
        // 仅在合盖息屏状态下生效（原本已在锁屏/亮屏状态时不抢占系统原生充电动画）
        if (awakeBeforeEvent) {
            releaseTriggerWakeLock();
            return;
        }
        final boolean shouldSleep = true;
        if (cfg.pocketGuard) {
            FoldedSensorGuard.checkPocketOccludedOnce(sysuiCtx, occluded -> {
                if (occluded) {
                    releaseTriggerWakeLock();
                    return;
                }
                showChargeOverlayOnMain(cfg, chargeAction, pct, false, shouldSleep);
            });
        } else {
            showChargeOverlayOnMain(cfg, chargeAction, pct, false, shouldSleep);
        }
    }

    private void showChargeOverlayOnMain(
            HaloConfig cfg, String chargeAction, int pct, boolean isPreview, boolean shouldSleepOnFinish) {
        if (chargePendingRemoveRunnable != null) {
            mainHandler.removeCallbacks(chargePendingRemoveRunnable);
            chargePendingRemoveRunnable.run();
            chargePendingRemoveRunnable = null;
        }
        dismissChargeOverlay(false);
        if (activeView != null) dismissOverlay(false);

        DisplayManager dm = (DisplayManager) sysuiCtx.getSystemService(Context.DISPLAY_SERVICE);
        Display targetDisplay = dm != null ? dm.getDisplay(Display.DEFAULT_DISPLAY) : null;
        Context displayCtx = (targetDisplay != null) ? sysuiCtx.createDisplayContext(targetDisplay) : sysuiCtx;
        final WindowManager wm = (WindowManager) displayCtx.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) {
            releaseTriggerWakeLock();
            return;
        }

        final ChargeAnimView view = new ChargeAnimView(displayCtx);
        view.setConfig(cfg);
        view.setMiniPreviewMode(false);
        boolean obeyRotationLock = cfg.followRotationLock && FoldedSensorGuard.isSystemRotationLocked(sysuiCtx);
        if (obeyRotationLock) {
            view.setUprightDegrees(-1);
        } else {
            int initDeg = FoldedSensorGuard.getLastKnownCoverDeg();
            view.setUprightDegrees(initDeg < 0 ? 0 : toVerticalCallDeg(initDeg));
            chargeUprightTracker = FoldedSensorGuard.registerUprightTracker(sysuiCtx, deg -> {
                if (deg == 0 || deg == 180) {
                    mainHandler.post(() -> {
                        if (activeChargeView != null) activeChargeView.setUprightDegrees(deg);
                    });
                }
            });
        }

        view.setOnClickListener(v -> {
            if (activeChargeView == view) {
                dismissChargeOverlay(false);
            } else {
                try { view.stopAndRelease(); } catch (Throwable ignored) {}
                try { wm.removeViewImmediate(view); } catch (Throwable ignored) {}
            }
        });
        view.setPlaybackListener(() -> mainHandler.post(() -> {
            if (activeChargeView == view) {
                dismissChargeOverlay(!isPreview && chargeWeWokeScreen);
            } else {
                try { view.stopAndRelease(); } catch (Throwable ignored) {}
                try { wm.removeViewImmediate(view); } catch (Throwable ignored) {}
            }
        }));

        if (!attachSystemOverlay(wm, view)) {
            view.stopAndRelease();
            releaseTriggerWakeLock();
            return;
        }
        if (!isPreview) {
            // 插电瞬间若澎湃 OS 原生充电动效延迟弹出叠加，240ms 后刷新布局序确保萌宠保持在最顶层
            mainHandler.postDelayed(() -> {
                if (activeChargeView == view && view.isAttachedToWindow()) {
                    try { wm.updateViewLayout(view, view.getLayoutParams()); } catch (Throwable ignored) {}
                }
            }, 240L);
        }

        this.activeChargeWm = wm;
        this.activeChargeView = view;
        this.isChargePreviewSession = isPreview;
        this.chargeWeWokeScreen = (!isPreview && shouldSleepOnFinish);
        this.activeChargeStartedAtMs = SystemClock.elapsedRealtime();

        chargeWatchdogRunnable = () -> {
            chargeWatchdogRunnable = null;
            if (activeChargeView == view) {
                dismissChargeOverlay(!isPreview && chargeWeWokeScreen);
            }
        };
        mainHandler.postDelayed(chargeWatchdogRunnable, 6000L);

        if (!isPreview && !isScreenInteractive()) {
            armFaceUnlockSuppression(FACE_SUPPRESS_MAX_MS);
            wakeUpScreenNative();
        }
        String roleId = (cfg.chargeRoleId != null && !cfg.chargeRoleId.isEmpty()) ? cfg.chargeRoleId : "gemini";
        view.startCharge(roleId, chargeAction, pct);
    }

    private void dismissChargeOverlay(boolean goToSleepFirst) {
        if (chargeWatchdogRunnable != null) {
            mainHandler.removeCallbacks(chargeWatchdogRunnable);
            chargeWatchdogRunnable = null;
        }
        if (chargeUprightTracker != null) {
            FoldedSensorGuard.unregisterTracker(sysuiCtx, chargeUprightTracker);
            chargeUprightTracker = null;
        }
        final WindowManager wm = this.activeChargeWm;
        final ChargeAnimView view = this.activeChargeView;
        this.activeChargeWm = null;
        this.activeChargeView = null;
        this.isChargePreviewSession = false;
        this.chargeWeWokeScreen = false;
        if (view == null) {
            if (!goToSleepFirst) clearFaceUnlockSuppression();
            return;
        }
        // 播完瞬间立刻销毁硬件 MediaCodec
        try { view.stopAndRelease(); } catch (Throwable ignored) {}
        if (goToSleepFirst) {
            lastOurSleepMs = SystemClock.elapsedRealtime();
            goToSleepNative();
            chargePendingRemoveRunnable = () -> {
                chargePendingRemoveRunnable = null;
                if (wm != null) {
                    try { wm.removeViewImmediate(view); } catch (Throwable ignored) {}
                }
                if (activeChargeView == null && activeView == null) {
                    clearFaceUnlockSuppression();
                    releaseTriggerWakeLock();
                }
            };
            mainHandler.postDelayed(chargePendingRemoveRunnable, 180L);
        } else {
            clearFaceUnlockSuppression();
            if (wm != null) {
                try { wm.removeViewImmediate(view); } catch (Throwable ignored) {}
            }
            if (activeChargeView == null && activeView == null) releaseTriggerWakeLock();
        }
    }
}
