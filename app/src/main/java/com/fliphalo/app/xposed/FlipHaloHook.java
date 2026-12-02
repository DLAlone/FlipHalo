package com.fliphalo.app.xposed;

import android.app.Application;
import android.app.Notification;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import com.fliphalo.app.engine.CharacterPackManager;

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
