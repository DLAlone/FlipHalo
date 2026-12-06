package com.fliphalo.app.xposed;

import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.hardware.SensorEventListener;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;

import com.fliphalo.app.core.FoldedSensorGuard;
import com.fliphalo.app.core.HaloConfig;
import com.fliphalo.app.engine.CharacterPackManager;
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
    private SensorEventListener uprightTracker;
    private boolean weWokeScreen = false;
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
                } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    lastScreenOnMs = SystemClock.elapsedRealtime();
                } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                    // 解锁进桌面后，无条件确保任何外屏黑屏覆盖窗被彻底移除
                    mainHandler.post(() -> {
                        flushPendingRemove();
                        dismissOverlay(false);
                    });
                } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    // 息屏/放回桌面瞬间抓拍一次 220ms 重力方向，供平放桌面来消息时准确复现放下前的朝向
                    FoldedSensorGuard.sampleOrientationOnce(sysuiCtx);
                    // 关键防竞态：如果覆盖窗是在 1 秒内刚拉起的，忽略上一轮息屏延迟到达的 ACTION_SCREEN_OFF！
                    long elapsedSinceStart = SystemClock.elapsedRealtime() - overlayStartedAtMs;
                    if (activeView != null && elapsedSinceStart < 1000L) {
                        XposedBridge.log(TAG + ": ignored stale ACTION_SCREEN_OFF (" + elapsedSinceStart + "ms)");
                        return;
                    }
                    mainHandler.post(() -> dismissOverlay(false));
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(FlipHaloBridge.ACTION_SYNC_CONFIG);
        f.addAction(FlipHaloBridge.ACTION_PING);
        f.addAction(FlipHaloBridge.ACTION_RESTART_SYSUI);
        f.addAction(FlipHaloBridge.ACTION_PREVIEW);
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
            pendingDemoRunnables[0] = () -> {
                if (activeView != null) {
                    activeView.triggerBurstHaloReset(0xFF38BDF8, "QQ", qqIcon);
                }
            };
            pendingDemoRunnables[1] = () -> {
                if (activeView != null) {
                    activeView.triggerBurstHaloReset(0xFF9B72FF, "飞书", thirdIcon);
                }
            };
            mainHandler.postDelayed(pendingDemoRunnables[0], 1150L);
            mainHandler.postDelayed(pendingDemoRunnables[1], 2300L);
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
            // 使用放下前记忆的方向（平放桌面时立刻生效），同时在播动画期间响应实时倾斜
            view.setUprightDegrees(FoldedSensorGuard.getLastKnownCoverDeg());
            uprightTracker = FoldedSensorGuard.registerUprightTracker(sysuiCtx, deg ->
                    mainHandler.post(() -> {
                        if (activeView != null) activeView.setUprightDegrees(deg);
                    }));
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

        if (uprightTracker != null) {
            FoldedSensorGuard.unregisterTracker(sysuiCtx, uprightTracker);
            uprightTracker = null;
        }
        if (view == null) {
            if (!goToSleepFirst) {
                clearFaceUnlockSuppression();
            }
            return;
        }

        if (goToSleepFirst) {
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
}
