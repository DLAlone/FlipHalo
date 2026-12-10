package com.fliphalo.app.xposed;

import android.app.Application;
import android.app.Notification;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import com.fliphalo.app.core.CallTakeoverDetector;
import com.fliphalo.app.engine.CharacterPackManager;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * FlipHalo 外屏灵光 LSPosed 主入口：
 * - 精准识别 QQ/微信同一会话更新通知（基于时间+内容哈希短窗口去重，绝不漏触）；
 * - 挂接 com.android.systemui 的 MiuiNotificationListener，0 Root 0 权限。
 */
public final class FlipHaloHook implements IXposedHookLoadPackage, IXposedHookZygoteInit {

    private static final String TAG = "FlipHaloHook";
    private static volatile String moduleApkPath = null;

    private static final Set<String> IGNORED_PACKAGES = new HashSet<>(Arrays.asList(
            "android",
            "com.android.systemui",
            "com.android.providers.downloads",
            "com.miui.securitycenter",
            "com.miui.systemAdSolution",
            "com.miui.powerkeeper",
            "com.xiaomi.xmsf",
            "com.miui.fliphome",
            "com.miui.aod",
            "io.github.dlalone.fliphalo",
            "com.fliphalo.app"
    ));

    private static volatile String lastDedupSignature = "";
    private static volatile long lastDedupTimeMs = 0L;

    @Override
    public void initZygote(StartupParam startupParam) {
        if (startupParam != null) {
            moduleApkPath = startupParam.modulePath;
            CharacterPackManager.setModuleApkPath(moduleApkPath);
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || lpparam.packageName == null) return;

        // 1. 模块自身激活自检
        if (FlipHaloBridge.MODULE_PKG.equals(lpparam.packageName)) {
            try {
                XposedHelpers.findAndHookMethod(
                        FlipHaloBridge.class.getName(),
                        lpparam.classLoader,
                        "isModuleActive",
                        XC_MethodReplacement.returnConstant(true));
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": self-hook failed: " + t);
            }
            return;
        }

        // 2. 仅挂载系统界面 com.android.systemui
        if (!FlipHaloBridge.SYSTEMUI_PKG.equals(lpparam.packageName)) return;

        if (moduleApkPath != null) {
            CharacterPackManager.setModuleApkPath(moduleApkPath);
        }
        CharacterPackManager.setLogger(XposedBridge::log);
        XposedBridge.log(TAG + ": attaching to com.android.systemui (v" + FlipHaloBridge.MODULE_VERSION_CODE + ", apk=" + moduleApkPath + ")");

        try {
            XposedHelpers.findAndHookMethod(
                    Application.class,
                    "onCreate",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Context appCtx = (Context) param.thisObject;
                            if (appCtx != null && FlipHaloBridge.SYSTEMUI_PKG.equals(appCtx.getPackageName())) {
                                SystemUiOverlayController.ensureInit(appCtx);
                            }
                        }
                    });
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": Application.onCreate hook failed: " + t);
        }

        boolean hookedMiui = hookListenerClass(
                "com.android.systemui.statusbar.notification.MiuiNotificationListener",
                lpparam.classLoader);
        if (!hookedMiui) {
            hookListenerClass(
                    "com.android.systemui.statusbar.NotificationListener",
                    lpparam.classLoader);
        }

        hookFaceUnlockSuppression(lpparam.classLoader);
    }

    /**
     * 精准抑制息屏光效亮屏期间的人脸解锁唤醒（省电且不削弱锁屏安全）：
     * - 覆盖 HyperOS 3/4 (Android 15-17) 的 DeviceEntryFaceAuth 架构及小米 BaseMiuiFaceManager 预热入口；
     * - 兼容旧版 KeyguardUpdateMonitor.shouldListenForFace()；
     * - 仅在 SystemUiOverlayController.isSuppressingFaceUnlock() 为 true 时生效，用户点屏/解锁/息屏后立即放行。
     */
    private void hookFaceUnlockSuppression(ClassLoader cl) {
        hookVoidSuppress(
                "com.android.systemui.deviceentry.domain.interactor.SystemUIDeviceEntryFaceAuthInteractor",
                "runFaceAuth", cl);
        hookBooleanFalseSuppress(
                "com.android.systemui.deviceentry.domain.interactor.SystemUIDeviceEntryFaceAuthInteractor",
                "canFaceAuthRun", cl);
        hookVoidSuppress(
                "com.android.systemui.deviceentry.data.repository.DeviceEntryFaceAuthRepositoryImpl",
                "requestAuthenticate", cl);
        hookVoidSuppress(
                "android.hardware.face.MiuiFaceManagerImpl",
                "preInitAuthen", cl);
        hookVoidSuppress(
                "android.hardware.face.MiuiFaceManager",
                "preInitAuthen", cl);
        hookBooleanFalseSuppress(
                "com.android.keyguard.KeyguardUpdateMonitor",
                "shouldListenForFace", cl);

        // 诊断观察：若存在绕过上层入口直接触发底层人脸认证的路径，在日志中打点以便定位
        hookFaceAuthDiagnostic("android.hardware.face.MiuiFaceManagerImpl", "authenticate", cl);
        hookFaceAuthDiagnostic("android.hardware.face.MiuiFaceManagerImpl", "detectFace", cl);
        hookFaceAuthDiagnostic("android.hardware.face.FaceManager", "authenticate", cl);
        hookFaceAuthDiagnostic("android.hardware.face.FaceManager", "detectFace", cl);
    }

    private void hookVoidSuppress(String className, final String methodName, ClassLoader cl) {
        try {
            Class<?> cls = XposedHelpers.findClassIfExists(className, cl);
            if (cls == null) return;
            int count = 0;
            for (Method m : cls.getDeclaredMethods()) {
                if (!methodName.equals(m.getName()) || Modifier.isAbstract(m.getModifiers())) continue;
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (SystemUiOverlayController.isSuppressingFaceUnlock()) {
                            XposedBridge.log(TAG + ": suppressed " + cls.getSimpleName() + "." + methodName);
                            param.setResult(null);
                        }
                    }
                });
                count++;
            }
            if (count > 0) {
                XposedBridge.log(TAG + ": hooked " + cls.getSimpleName() + "." + methodName + " (" + count + ")");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook " + className + "." + methodName + " failed: " + t);
        }
    }

    private void hookBooleanFalseSuppress(String className, final String methodName, ClassLoader cl) {
        try {
            Class<?> cls = XposedHelpers.findClassIfExists(className, cl);
            if (cls == null) return;
            int count = 0;
            for (Method m : cls.getDeclaredMethods()) {
                if (!methodName.equals(m.getName()) || Modifier.isAbstract(m.getModifiers())) continue;
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (SystemUiOverlayController.isSuppressingFaceUnlock()) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
                count++;
            }
            if (count > 0) {
                XposedBridge.log(TAG + ": hooked " + cls.getSimpleName() + "." + methodName + " (" + count + ")");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook " + className + "." + methodName + " failed: " + t);
        }
    }

    private void hookFaceAuthDiagnostic(String className, final String methodName, ClassLoader cl) {
        try {
            Class<?> cls = XposedHelpers.findClassIfExists(className, cl);
            if (cls == null) return;
            for (Method m : cls.getDeclaredMethods()) {
                if (!methodName.equals(m.getName()) || Modifier.isAbstract(m.getModifiers())) continue;
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (SystemUiOverlayController.isSuppressingFaceUnlock()) {
                            XposedBridge.log(TAG + ": WARN " + cls.getSimpleName() + "." + methodName + " reached during suppression");
                        }
                    }
                });
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean hookListenerClass(String className, ClassLoader cl) {
        try {
            Class<?> cls = XposedHelpers.findClassIfExists(className, cl);
            if (cls == null) return false;

            XposedHelpers.findAndHookMethod(
                    cls,
                    "onNotificationPosted",
                    StatusBarNotification.class,
                    NotificationListenerService.RankingMap.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                StatusBarNotification sbn = (StatusBarNotification) param.args[0];
                                if (sbn == null) return;
                                Context ctx = extractContext(param.thisObject);
                                if (ctx == null) return;
                                SystemUiOverlayController ctrl = SystemUiOverlayController.ensureInit(ctx);
                                if (ctrl == null) return;
                                handlePostedSbn(ctrl, sbn);
                            } catch (Throwable t) {
                                XposedBridge.log(TAG + ": onNotificationPosted err: " + t);
                            }
                        }
                    });
            XposedBridge.log(TAG + ": hooked " + className + ".onNotificationPosted");

            // 同步挂接 onNotificationRemoved，确保对方挂断/超时未接/其他设备接听时 0 延迟撤掉来电接管层
            int removedHooked = 0;
            for (Method m : cls.getDeclaredMethods()) {
                if (!"onNotificationRemoved".equals(m.getName()) || Modifier.isAbstract(m.getModifiers())) continue;
                Class<?>[] pTypes = m.getParameterTypes();
                if (pTypes.length >= 1 && StatusBarNotification.class.isAssignableFrom(pTypes[0])) {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                StatusBarNotification sbn = (StatusBarNotification) param.args[0];
                                if (sbn == null) return;
                                String key = sbn.getKey();
                                if (key == null) return;
                                Context ctx = extractContext(param.thisObject);
                                if (ctx == null) return;
                                SystemUiOverlayController ctrl = SystemUiOverlayController.ensureInit(ctx);
                                if (ctrl != null) {
                                    ctrl.onCallEnded(key, "notification_removed");
                                }
                            } catch (Throwable t) {
                                XposedBridge.log(TAG + ": onNotificationRemoved err: " + t);
                            }
                        }
                    });
                    removedHooked++;
                }
            }
            if (removedHooked > 0) {
                XposedBridge.log(TAG + ": hooked " + className + ".onNotificationRemoved (" + removedHooked + ")");
            }
            return true;
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook " + className + " failed: " + t);
            return false;
        }
    }

    private static Context extractContext(Object listenerObj) {
        if (listenerObj instanceof Context) return (Context) listenerObj;
        try {
            Object f = XposedHelpers.getObjectField(listenerObj, "mContext");
            if (f instanceof Context) return (Context) f;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void handlePostedSbn(SystemUiOverlayController ctrl, StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (pkg == null || IGNORED_PACKAGES.contains(pkg)) return;

        Notification n = sbn.getNotification();
        if (n == null) return;

        // 来电接管分流：必须在过滤 FLAG_ONGOING_EVENT / isOngoing() 之前执行！
        CallTakeoverDetector.DetectionResult callRes = CallTakeoverDetector.inspect(sbn);
        if (callRes.kind == CallTakeoverDetector.KIND_INCOMING_RINGING && callRes.info != null) {
            if (callRes.diagSummary != null) {
                XposedBridge.log(TAG + ": [CALL] " + callRes.diagSummary);
            }
            ctrl.onIncomingCall(callRes.info);
            return;
        } else if (callRes.kind == CallTakeoverDetector.KIND_CALL_ENDED_OR_ACTIVE) {
            if (callRes.diagSummary != null) {
                XposedBridge.log(TAG + ": [CALL] " + callRes.diagSummary);
            }
            ctrl.onCallEnded(sbn.getKey(), "state_changed");
            return;
        }

        int flags = n.flags;
        if ((flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
        if ((flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if ((flags & Notification.FLAG_FOREGROUND_SERVICE) != 0) return;
        if (sbn.isOngoing()) return;

        // 结合 postTime + when + number + 标题/正文哈希做 650ms 瞬时去重：
        // 既避免单条消息多次内部回调重复抖动，又保证 QQ/微信复用同一通知 ID 更新内容时 100% 触发！
        int contentHash = 0;
        Bundle extras = n.extras;
        if (extras != null) {
            CharSequence t = extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence txt = extras.getCharSequence(Notification.EXTRA_TEXT);
            contentHash = (t != null ? t.toString().hashCode() : 0) * 31
                    + (txt != null ? txt.toString().hashCode() : 0);
        }
        String sig = sbn.getKey() + "#" + sbn.getId() + "#" + sbn.getPostTime() + "#" + n.when + "#" + n.number + "#" + contentHash;
        long now = SystemClock.elapsedRealtime();
        if (sig.equals(lastDedupSignature) && (now - lastDedupTimeMs) < 250L) {
            return;
        }
        lastDedupSignature = sig;
        lastDedupTimeMs = now;

        ctrl.onRealNotification(pkg);
    }
}
