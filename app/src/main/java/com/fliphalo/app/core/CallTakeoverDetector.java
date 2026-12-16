package com.fliphalo.app.core;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 外屏「系统电话」来电识别与元数据提取器（v1.0.4）：
 * 仅接管运营商/系统自带电话（com.android.incallui / dialer / telecom），
 * 完整支持真实联系人姓名、头像与原生一键接听/挂断（0 权限、绝不碰微信/QQ）。
 */
public final class CallTakeoverDetector {

    public static final int TYPE_SYSTEM_PHONE = 1;

    public static final int KIND_NONE = 0;
    public static final int KIND_INCOMING_RINGING = 1;
    public static final int KIND_CALL_ENDED_OR_ACTIVE = 2;

    private static final Set<String> SYSTEM_PHONE_PKGS = new HashSet<>(Arrays.asList(
            "com.android.incallui",
            "com.android.dialer",
            "com.android.server.telecom"
    ));

    public static final class CallInfo {
        public final String sbnKey;
        public final String packageName;
        public final int callType;
        public final String sourceLabel;
        public final String callerName;
        public final String subtitle;
        public final int accentColor;
        public final boolean isVideo;
        public final PendingIntent acceptIntent;
        public final PendingIntent declineIntent;
        public final PendingIntent contentIntent;
        public final PendingIntent fullScreenIntent;
        public final Icon largeIcon;

        public CallInfo(
                String sbnKey, String packageName, int callType,
                String sourceLabel, String callerName, String subtitle,
                int accentColor, boolean isVideo,
                PendingIntent acceptIntent, PendingIntent declineIntent,
                PendingIntent contentIntent, PendingIntent fullScreenIntent,
                Icon largeIcon) {
            this.sbnKey = sbnKey;
            this.packageName = packageName;
            this.callType = callType;
            this.sourceLabel = sourceLabel;
            this.callerName = callerName;
            this.subtitle = subtitle;
            this.accentColor = accentColor;
            this.isVideo = isVideo;
            this.acceptIntent = acceptIntent;
            this.declineIntent = declineIntent;
            this.contentIntent = contentIntent;
            this.fullScreenIntent = fullScreenIntent;
            this.largeIcon = largeIcon;
        }
    }

    public static final class DetectionResult {
        public final int kind;
        public final CallInfo info;
        public final String diagSummary;

        public DetectionResult(int kind, CallInfo info, String diagSummary) {
            this.kind = kind;
            this.info = info;
            this.diagSummary = diagSummary;
        }
    }

    public static boolean isSystemPhonePackage(String pkg) {
        return pkg != null && SYSTEM_PHONE_PKGS.contains(pkg);
    }

    public static DetectionResult inspect(StatusBarNotification sbn) {
        if (sbn == null) return new DetectionResult(KIND_NONE, null, null);
        String pkg = sbn.getPackageName();
        if (!isSystemPhonePackage(pkg)) return new DetectionResult(KIND_NONE, null, null);

        Notification n = sbn.getNotification();
        if (n == null) return new DetectionResult(KIND_NONE, null, null);

        Bundle extras = n.extras != null ? n.extras : Bundle.EMPTY;
        String title = safeStr(extras.getCharSequence(Notification.EXTRA_TITLE));
        String text = safeStr(extras.getCharSequence(Notification.EXTRA_TEXT));
        String bigText = safeStr(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        String combined = (title + " " + text + " " + bigText).toLowerCase();

        boolean isCallCategory = Notification.CATEGORY_CALL.equals(n.category);
        boolean hasFullScreen = (n.fullScreenIntent != null);
        boolean isInsistent = (n.flags & Notification.FLAG_INSISTENT) != 0;
        boolean usesChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false);

        PendingIntent acceptPi = null;
        PendingIntent declinePi = null;
        Icon personIcon = null;
        String personName = "";

        int callStyleType = -1;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                callStyleType = extras.getInt("android.callType", -1);
                PendingIntent ans = extras.getParcelable(Notification.EXTRA_ANSWER_INTENT);
                if (ans != null) acceptPi = ans;
                PendingIntent dec = extras.getParcelable(Notification.EXTRA_DECLINE_INTENT);
                if (dec != null) declinePi = dec;
                Person p = extras.getParcelable(Notification.EXTRA_CALL_PERSON);
                if (p != null) {
                    if (p.getName() != null) personName = p.getName().toString().trim();
                    personIcon = p.getIcon();
                }
            } catch (Throwable ignored) {}
        }

        StringBuilder actionsLog = new StringBuilder();
        if (n.actions != null) {
            for (Notification.Action a : n.actions) {
                if (a == null) continue;
                String at = safeStr(a.title);
                if (actionsLog.length() > 0) actionsLog.append(",");
                actionsLog.append(at);
                String atl = at.toLowerCase();
                if (acceptPi == null && a.actionIntent != null && isAcceptActionTitle(atl)) {
                    acceptPi = a.actionIntent;
                } else if (declinePi == null && a.actionIntent != null && isDeclineActionTitle(atl)) {
                    declinePi = a.actionIntent;
                }
            }
        }

        boolean hasCallActions = (acceptPi != null || declinePi != null);
        boolean isCallLike = isCallCategory || hasFullScreen || isInsistent || hasCallActions
                || usesChronometer || sbn.isOngoing();
        if (!isCallLike) {
            return new DetectionResult(KIND_NONE, null, null);
        }

        String diag = "pkg=" + pkg
                + " id=" + sbn.getId()
                + " cat=" + n.category
                + " flags=0x" + Integer.toHexString(n.flags)
                + " ongoing=" + sbn.isOngoing()
                + " fsi=" + hasFullScreen
                + " chrono=" + usesChronometer
                + " actions=[" + actionsLog + "]"
                + " accept=" + (acceptPi != null)
                + " decline=" + (declinePi != null)
                + " title=" + title
                + " text=" + text;

        // 排除去电（主动拨号/呼叫中）与已接通/已结束态：
        // 1. Android 12+ CallStyle: callType == 2 (CALL_TYPE_ONGOING) 为去电或通话中，仅 1 (INCOMING) 为来电响铃；
        // 2. 真正的来电响铃必定带有接听动作 (acceptPi != null)，主动拨出电话只有挂断键没有接听键！
        boolean isEndedOrOngoingText = combined.contains("通话中")
                || combined.contains("正在通话")
                || combined.contains("正在拨号")
                || combined.contains("正在呼叫")
                || combined.contains("正在拨通")
                || combined.contains("拨号中")
                || combined.contains("呼叫中")
                || combined.contains("去电")
                || combined.contains("拨出")
                || combined.contains("未接")
                || combined.contains("已取消")
                || combined.contains("已拒绝")
                || combined.contains("通话结束")
                || combined.contains("已挂断")
                || combined.contains("dialing")
                || combined.contains("calling")
                || combined.contains("outgoing")
                || combined.contains("ongoing call")
                || combined.contains("active call")
                || combined.contains("missed call");

        if (usesChronometer || callStyleType == 2 || acceptPi == null || isEndedOrOngoingText) {
            return new DetectionResult(KIND_CALL_ENDED_OR_ACTIVE, null, diag + " -> ENDED_OR_OUTGOING");
        }

        boolean isVideo = combined.contains("视频") || combined.contains("video");
        String sourceLabel = isVideo ? "视频来电" : "系统来电";
        String caller = !personName.isEmpty() ? personName : (!title.isEmpty() ? title : "未知来电");
        String sub = !text.isEmpty() ? text : "正在来电...";
        Icon largeIcon = personIcon != null ? personIcon : n.getLargeIcon();

        CallInfo info = new CallInfo(
                sbn.getKey(),
                pkg,
                TYPE_SYSTEM_PHONE,
                sourceLabel,
                caller,
                sub,
                0xFF22C55E,
                isVideo,
                acceptPi,
                declinePi,
                n.contentIntent,
                n.fullScreenIntent,
                largeIcon
        );
        return new DetectionResult(KIND_INCOMING_RINGING, info, diag + " -> RINGING(" + sourceLabel + ")");
    }

    private static boolean isAcceptActionTitle(String t) {
        return t.contains("接听") || t.contains("同意") || t.contains("接受")
                || t.contains("answer") || t.contains("accept");
    }

    private static boolean isDeclineActionTitle(String t) {
        return t.contains("挂断") || t.contains("拒接") || t.contains("拒绝")
                || t.contains("decline") || t.contains("reject") || t.contains("hang")
                || t.contains("dismiss");
    }

    private static String safeStr(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }
}
