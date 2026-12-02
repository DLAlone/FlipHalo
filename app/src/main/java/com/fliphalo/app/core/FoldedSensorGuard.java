package com.fliphalo.app.core;

import android.content.Context;
import android.graphics.Point;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MIX Flip 硬件传感器守护器（零 Root 纯系统原生实现）：
 * 1. 合盖精准判定：优先读取 DisplayManager 活跃主屏物理分辨率（MIX Flip 合盖时 displayId=0 切换为 1208×1392），
 *    同时结合铰链角度传感器 (TYPE_HINGE_ANGLE < 30°) 双重校验；
 * 2. 口袋 / 扣桌防误亮：按需一次性探测外屏接近传感器 (33171124 RAW / 33171123 / TYPE_PROXIMITY)，平时 0 监听 0 耗电；
 * 3. 陀螺仪 0/90/180/270° 正立角度监听，防止萌宠动画上下颠倒。
 */
public final class FoldedSensorGuard {

    private static final int SENSOR_OUTER_PROX_WRAP = 33171123;
    private static final int SENSOR_OUTER_PROX_RAW = 33171124;
    private static final float RAW_NEAR_THRESHOLD = 850f;

    private static volatile float lastHingeAngle = -1f;
    private static volatile boolean hingeRegistered = false;
    /** 记忆用户放下/锁屏前最后一刻的非平放重力方向（0/90/180/270，-1 表示尚未采样） */
    private static volatile int lastKnownCoverDeg = -1;

    public static int getLastKnownCoverDeg() {
        return lastKnownCoverDeg;
    }

    /** 检查系统是否开启了方向锁定（ACCELEROMETER_ROTATION == 0 表示已锁定方向） */
    public static boolean isSystemRotationLocked(Context ctx) {
        if (ctx == null) return false;
        try {
            return android.provider.Settings.System.getInt(
                    ctx.getContentResolver(),
                    android.provider.Settings.System.ACCELEROMETER_ROTATION, 0) == 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 外屏背面视角下的重力方向换算（相对默认“双摄在左上”正立态的顺时针旋转角）：
     * - 0°：双摄左上；90°：双摄左下（逆时针横放）；180°：双摄右下（倒立）；270°：双摄右上（顺时针横放）。
     * 因为外屏位于机身背面，面向外屏时传感器 +X 轴朝左，故使用 atan2(-ax, ay)。
     */
    private static int computeCoverOrientationDeg(float ax, float ay) {
        if (Math.hypot(ax, ay) < 2.2) return -1;
        double angle = Math.toDegrees(Math.atan2(-ax, ay));
        if (angle >= -45 && angle < 45) return 0;
        if (angle >= 45 && angle < 135) return 90;
        if (angle >= -135 && angle < -45) return 270;
        return 180;
    }

    /**
     * 一次性重力方向抓拍（~220ms 即撤，0 常驻耗电）：
     * 在锁屏/息屏瞬间记录手机放平到桌面之前的真实持握方向，供后续平放桌面来消息时复现。
     */
    public static void sampleOrientationOnce(Context ctx) {
        if (ctx == null || !isFolded(ctx)) return;
        SensorManager sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return;
        Sensor accel = sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
        if (accel == null) accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accel == null) return;

        final AtomicBoolean done = new AtomicBoolean(false);
        final SensorEventListener[] holder = new SensorEventListener[1];
        holder[0] = new SensorEventListener() {
            @Override
            public void onSensorChanged(SensorEvent e) {
                if (e == null || e.values == null || e.values.length < 3) return;
                int deg = computeCoverOrientationDeg(e.values[0], e.values[1]);
                if (deg >= 0) {
                    lastKnownCoverDeg = deg;
                    if (done.compareAndSet(false, true)) {
                        try { sm.unregisterListener(this); } catch (Throwable ignored) {}
                    }
                }
            }
            @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
        };
        try {
            if (!sm.registerListener(holder[0], accel, SensorManager.SENSOR_DELAY_FASTEST)) return;
        } catch (Throwable ignored) {
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (done.compareAndSet(false, true)) {
                try { sm.unregisterListener(holder[0]); } catch (Throwable ignored) {}
            }
        }, 220L);
    }

    public interface PocketCheckCallback {
        void onResult(boolean occluded);
    }

    public interface UprightListener {
        void onUprightDegreesChanged(int degrees);
    }

    public static void startHingeMonitor(Context ctx) {
        if (hingeRegistered) return;
        try {
            SensorManager sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
            if (sm == null) return;
            Sensor hinge = sm.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE);
            if (hinge == null) return;
            hingeRegistered = sm.registerListener(new SensorEventListener() {
                @Override
                public void onSensorChanged(SensorEvent event) {
                    if (event != null && event.values != null && event.values.length > 0) {
                        lastHingeAngle = event.values[0];
                    }
                }
                @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
            }, hinge, SensorManager.SENSOR_DELAY_NORMAL);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 判断 MIX Flip 当前是否处于合盖状态：
     * - 合盖时，物理外屏 (1208×1392, 短边≈1208, 长边≈1392) 挂载在 displayId=0 上；
     * - 展开时，内屏 (1224×2912, 长边=2912) 挂载在 displayId=0 上。
     */
    public static boolean isFolded(Context ctx) {
        if (lastHingeAngle >= 0f) {
            return lastHingeAngle < 32f;
        }
        try {
            DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
            if (dm != null) {
                Display d0 = dm.getDisplay(Display.DEFAULT_DISPLAY);
                if (d0 != null) {
                    Point sz = new Point();
                    d0.getRealSize(sz);
                    int maxDim = Math.max(sz.x, sz.y);
                    // 内屏高 2912px，外屏高 1392px，边界极其清晰
                    return maxDim > 0 && maxDim <= 1650;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * 一次性口袋/扣桌遮挡探测（~140ms 即撤，0 常驻耗电）。
     */
    public static void checkPocketOccludedOnce(Context ctx, PocketCheckCallback cb) {
        Handler main = new Handler(Looper.getMainLooper());
        SensorManager sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) {
            main.post(() -> cb.onResult(false));
            return;
        }

        // 优先使用小米出厂校准后的外屏接近传感器 33171123（二值 0=近/5=远，杜绝裸 raw 值受环境光/桌面反射漂移误判！）
        Sensor wrapSensor = findSensorByType(sm, SENSOR_OUTER_PROX_WRAP);
        Sensor rawSensor = wrapSensor == null ? findSensorByType(sm, SENSOR_OUTER_PROX_RAW) : null;
        Sensor stdSensor = (wrapSensor == null && rawSensor == null)
                ? sm.getDefaultSensor(Sensor.TYPE_PROXIMITY) : null;
        final Sensor target = wrapSensor != null ? wrapSensor : (rawSensor != null ? rawSensor : stdSensor);
        final boolean isRaw = (wrapSensor == null && rawSensor != null);

        if (target == null) {
            main.post(() -> cb.onResult(false));
            return;
        }

        final AtomicBoolean done = new AtomicBoolean(false);
        final SensorEventListener[] holder = new SensorEventListener[1];
        holder[0] = new SensorEventListener() {
            @Override
            public void onSensorChanged(SensorEvent event) {
                if (event == null || event.values == null || event.values.length == 0) return;
                if (!done.compareAndSet(false, true)) return;
                try { sm.unregisterListener(this); } catch (Throwable ignored) {}
                float v0 = event.values[0];
                boolean occluded;
                if (isRaw) {
                    occluded = v0 >= RAW_NEAR_THRESHOLD;
                } else {
                    float maxR = target.getMaximumRange();
                    occluded = v0 < Math.min(3.0f, maxR > 0 ? maxR : 5.0f);
                }
                main.post(() -> cb.onResult(occluded));
            }
            @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
        };

        boolean ok = false;
        try {
            ok = sm.registerListener(holder[0], target, SensorManager.SENSOR_DELAY_FASTEST);
        } catch (Throwable ignored) {}

        if (!ok) {
            main.post(() -> cb.onResult(false));
            return;
        }

        main.postDelayed(() -> {
            if (done.compareAndSet(false, true)) {
                try { sm.unregisterListener(holder[0]); } catch (Throwable ignored) {}
                cb.onResult(false);
            }
        }, 150L);
    }

    /**
     * 仅在动画播放的几秒内短暂监听重力方向，自动反向校正 0/90/180/270°，播完立即释放。
     */
    public static SensorEventListener registerUprightTracker(Context ctx, UprightListener listener) {
        SensorManager sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return null;
        Sensor accel = sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
        if (accel == null) accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accel == null) return null;

        final int[] lastDeg = {lastKnownCoverDeg};
        if (lastKnownCoverDeg >= 0) {
            listener.onUprightDegreesChanged(lastKnownCoverDeg);
        }
        SensorEventListener sel = new SensorEventListener() {
            @Override
            public void onSensorChanged(SensorEvent e) {
                if (e == null || e.values == null || e.values.length < 3) return;
                int deg = computeCoverOrientationDeg(e.values[0], e.values[1]);
                if (deg < 0) return;

                lastKnownCoverDeg = deg;
                if (deg != lastDeg[0]) {
                    lastDeg[0] = deg;
                    listener.onUprightDegreesChanged(deg);
                }
            }
            @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
        };
        try {
            sm.registerListener(sel, accel, SensorManager.SENSOR_DELAY_UI);
            return sel;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void unregisterTracker(Context ctx, SensorEventListener sel) {
        if (sel == null) return;
        try {
            SensorManager sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
            if (sm != null) sm.unregisterListener(sel);
        } catch (Throwable ignored) {}
    }

    private static Sensor findSensorByType(SensorManager sm, int type) {
        try {
            List<Sensor> all = sm.getSensorList(Sensor.TYPE_ALL);
            if (all != null) {
                for (Sensor s : all) {
                    if (s.getType() == type) return s;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
