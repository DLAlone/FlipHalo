package com.fliphalo.app.core;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.fliphalo.app.xposed.FlipHaloBridge;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * FlipHalo v2.1 极简配置模型（纯开源内置动画包架构，无手机端导入冗余字段）。
 */
public final class HaloConfig {

    public static final String PREF_NAME = "fliphalo_prefs";
    public static final String SYSUI_CACHE_PREF = "fliphalo_sysui_cache";
    private static final String KEY_JSON = "config_json";

    public static final int MODE_OFF = 0;
    public static final int MODE_BOTH = 1;       // 光效 + 萌宠
    public static final int MODE_HALO_ONLY = 2;  // 仅光效
    public static final int MODE_ANIM_ONLY = 3;  // 仅萌宠（连续消息时自动强制切光效）

    public static final int SHAPE_DUAL = 0;      // 双摄独立
    public static final int SHAPE_CAPSULE = 1;   // 连体胶囊
    public static final int SHAPE_SINGLE = 2;    // 单镜隐蔽

    public static final int HALO_DUAL_SPIN = 0;  // 双环滚动
    public static final int HALO_FULL_RING = 1;  // 整圈高亮
    public static final int HALO_RIPPLE = 2;     // 波纹扩散

    public static final int CASE_BARE = 0;       // 裸机贴合
    public static final int CASE_STEEL = 1;      // 钢圈保护壳（默认）
    public static final int CASE_THICK = 2;      // 加厚保护壳

    public static final int BRIGHT_LOW = 0;      // 柔和 (45%)
    public static final int BRIGHT_MID = 1;      // 适中 (78%)
    public static final int BRIGHT_HIGH = 2;     // 醒目 (100%)

    public static final int[] PRESET_COLORS = {
            0xFF00E5FF, 0xFF9B72FF, 0xFF22C55E, 0xFF38BDF8, 0xFFF472B6,
            0xFFFBBF24, 0xFFFF5C5C, 0xFFFFFFFF, 0xFF2DD4BF, 0xFFFF7A30
    };

    private static final Map<String, Integer> APP_COLOR_MAP = new HashMap<>();
    static {
        APP_COLOR_MAP.put("com.tencent.mm", 0xFF22C55E);
        APP_COLOR_MAP.put("com.tencent.mobileqq", 0xFF38BDF8);
        APP_COLOR_MAP.put("com.tencent.tim", 0xFF38BDF8);
        APP_COLOR_MAP.put("com.alibaba.android.rimet", 0xFF2563EB);
        APP_COLOR_MAP.put("com.ss.android.lark", 0xFF00D6B9);
        APP_COLOR_MAP.put("com.tencent.wework", 0xFF2F80ED);
        APP_COLOR_MAP.put("com.eg.android.AlipayGphone", 0xFF1677FF);
        APP_COLOR_MAP.put("com.android.mms", 0xFF00E5FF);
        APP_COLOR_MAP.put("com.android.incallui", 0xFFFF5C5C);
        APP_COLOR_MAP.put("com.xingin.xhs", 0xFFFF3B5C);
        APP_COLOR_MAP.put("com.ss.android.ugc.aweme", 0xFFEC4899);
        APP_COLOR_MAP.put("tv.danmaku.bili", 0xFFFB7299);
        APP_COLOR_MAP.put("org.telegram.messenger", 0xFF2AABEE);
    }

    public int mode = MODE_BOTH;
    public int cycles = 2;
    public int animCooldownSec = 0;
    public int shape = SHAPE_DUAL;
    public int haloAnimStyle = HALO_DUAL_SPIN;
    public int caseFit = CASE_STEEL;
    public int fineRadiusNudge = 0;
    public int brightnessLevel = BRIGHT_MID;

    public int color = 0xFF00E5FF;
    public boolean perAppColor = true;

    public String packId = "gemini_star";
    public String spawnPosition = "random";
    public String actionId = "random";
    public boolean showAppIcon = true;
    /** true = 启用新版 24fps 流畅动画（有资源时优先播新版，无资源自动回退旧版）；false = 纯旧版编排 */
    public boolean useFluidAnim = true;
    /** true = 开启系统电话外屏来电秀接管（仅新版） */
    public boolean callTakeoverEnabled = true;
    /** 来电接管显示模式：0=关闭 / 1=全开 / 2=仅光效 / 3=仅萌宠 */
    public int callMode = MODE_BOTH;
    /** 来电接管专属角色（9 大主力角色 ID：gemini/claude/deepseek/gpt/doubao/grok/kimi/qwen/glm） */
    public String callRoleId = "gemini";
    /** 来电接管专属动作：random / call_peek / call_handset / call_dance */
    public String callActionId = "random";
    /** 来电接管专属光效配色（默认翠绿，保护壳与亮度共用全局硬件设置） */
    public int callColor = 0xFF22C55E;

    /** true = 开启外屏息屏充电动画（仅合盖息屏生效，单次 4 秒） */
    public boolean chargeAnimEnabled = true;
    /** 充电动画显示模式：0=关闭 / 1=全开 / 2=仅光效 / 3=仅萌宠 */
    public int chargeMode = MODE_BOTH;
    /** 充电动画专属角色（9 大经典角色 ID） */
    public String chargeRoleId = "gemini";
    /** 充电预览默认动作：eat / full / hungry */
    public String chargeActionId = "eat";
    /** 充电动画专属光效配色 */
    public int chargeColor = 0xFF22C55E;
    /** 充电动画专属镜头光效形状、动效、保护壳贴合与亮度 */
    public int chargeHaloShape = SHAPE_DUAL;
    public int chargeHaloAnimStyle = HALO_DUAL_SPIN;
    public int chargeCaseFit = CASE_STEEL;
    public int chargeBrightnessLevel = BRIGHT_MID;
    /** 充电满电阈值（默认 100%，可设为 80/90/自定义以适配智能充电） */
    public int chargeFullThreshold = 100;

    public boolean pocketGuard = true;
    public boolean dndSilence = true;
    public boolean nightModeEnabled = true;
    /** 夜间睡眠免打扰开始时间（距 00:00 的分钟数，默认 23:00 = 1380） */
    public int nightStartMinutes = 23 * 60;
    /** 夜间睡眠免打扰结束时间（距 00:00 的分钟数，默认 07:00 = 420） */
    public int nightEndMinutes = 7 * 60;
    public boolean followRotationLock = true;

    public boolean filterEnabled = false;
    public Set<String> allowedPackages = new LinkedHashSet<>();

    public boolean isInNightWindow(int nowMinutes) {
        if (!nightModeEnabled) return false;
        int start = clamp(nightStartMinutes, 0, 1439);
        int end = clamp(nightEndMinutes, 0, 1439);
        if (start == end) return false;
        int cur = ((nowMinutes % 1440) + 1440) % 1440;
        if (start < end) {
            return cur >= start && cur < end;
        }
        // 跨午夜时段（例如 23:00 ~ 次日 07:00）
        return cur >= start || cur < end;
    }

    public static String formatMinutes(int minutes) {
        int m = ((minutes % 1440) + 1440) % 1440;
        return String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    public boolean isPackageAllowed(String pkg) {
        if (!filterEnabled) return true;
        return pkg != null && allowedPackages != null && allowedPackages.contains(pkg);
    }

    public float brightnessAlpha() {
        switch (brightnessLevel) {
            case BRIGHT_LOW: return 0.45f;
            case BRIGHT_HIGH: return 1.00f;
            case BRIGHT_MID:
            default: return 0.78f;
        }
    }

    public float chargeBrightnessAlpha() {
        switch (chargeBrightnessLevel) {
            case BRIGHT_LOW: return 0.45f;
            case BRIGHT_HIGH: return 1.00f;
            case BRIGHT_MID:
            default: return 0.78f;
        }
    }

    public int resolveColorForPackage(String pkg) {
        if (perAppColor && pkg != null) {
            Integer c = APP_COLOR_MAP.get(pkg);
            if (c != null) return c;
        }
        return color;
    }

    public static String shortAppLabel(String pkg) {
        if (pkg == null) return "";
        if ("com.tencent.mm".equals(pkg)) return "微信";
        if ("com.tencent.mobileqq".equals(pkg)) return "QQ";
        if ("com.alibaba.android.rimet".equals(pkg)) return "钉钉";
        if ("com.ss.android.lark".equals(pkg)) return "飞书";
        if ("com.tencent.wework".equals(pkg)) return "企微";
        if ("com.eg.android.AlipayGphone".equals(pkg)) return "支付宝";
        if ("com.android.mms".equals(pkg)) return "短信";
        if ("tv.danmaku.bili".equals(pkg)) return "B站";
        if ("com.xingin.xhs".equals(pkg)) return "小红书";
        return "新消息";
    }

    public String toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("mode", mode);
            o.put("cycles", cycles);
            o.put("animCooldownSec", animCooldownSec);
            o.put("shape", shape);
            o.put("haloAnimStyle", haloAnimStyle);
            o.put("caseFit", caseFit);
            o.put("fineRadiusNudge", fineRadiusNudge);
            o.put("brightnessLevel", brightnessLevel);
            o.put("color", color);
            o.put("perAppColor", perAppColor);
            o.put("packId", packId != null ? packId : "gemini_star");
            o.put("spawnPosition", spawnPosition != null ? spawnPosition : "random");
            o.put("actionId", actionId != null ? actionId : "random");
            o.put("showAppIcon", showAppIcon);
            o.put("useFluidAnim", useFluidAnim);
            o.put("callTakeoverEnabled", callTakeoverEnabled);
            o.put("callMode", callMode);
            o.put("callRoleId", callRoleId != null ? callRoleId : "gemini");
            o.put("callActionId", callActionId != null ? callActionId : "random");
            o.put("callColor", callColor);
            o.put("chargeAnimEnabled", chargeAnimEnabled);
            o.put("chargeMode", chargeMode);
            o.put("chargeRoleId", chargeRoleId != null ? chargeRoleId : "gemini");
            o.put("chargeActionId", chargeActionId != null ? chargeActionId : "eat");
            o.put("chargeColor", chargeColor);
            o.put("chargeHaloShape", chargeHaloShape);
            o.put("chargeHaloAnimStyle", chargeHaloAnimStyle);
            o.put("chargeCaseFit", chargeCaseFit);
            o.put("chargeBrightnessLevel", chargeBrightnessLevel);
            o.put("chargeFullThreshold", chargeFullThreshold);
            o.put("pocketGuard", pocketGuard);
            o.put("dndSilence", dndSilence);
            o.put("nightModeEnabled", nightModeEnabled);
            o.put("nightStartMinutes", nightStartMinutes);
            o.put("nightEndMinutes", nightEndMinutes);
            o.put("followRotationLock", followRotationLock);
            o.put("filterEnabled", filterEnabled);
            JSONArray arr = new JSONArray();
            if (allowedPackages != null) {
                for (String p : allowedPackages) {
                    if (p != null && !p.isEmpty()) arr.put(p);
                }
            }
            o.put("allowedPackages", arr);
            return o.toString();
        } catch (Throwable t) {
            return "{}";
        }
    }

    public static HaloConfig fromJson(String json) {
        HaloConfig c = new HaloConfig();
        if (json == null || json.isEmpty()) return c;
        try {
            JSONObject o = new JSONObject(json);
            c.mode = o.optInt("mode", MODE_BOTH);
            c.cycles = clamp(o.optInt("cycles", 2), 1, 3);
            c.animCooldownSec = clamp(o.optInt("animCooldownSec", 0), 0, 30);
            c.shape = o.optInt("shape", SHAPE_DUAL);
            c.haloAnimStyle = o.optInt("haloAnimStyle", HALO_DUAL_SPIN);
            c.caseFit = clamp(o.optInt("caseFit", CASE_STEEL), CASE_BARE, CASE_THICK);
            c.fineRadiusNudge = clamp(o.optInt("fineRadiusNudge", 0), -12, 12);
            c.brightnessLevel = clamp(o.optInt("brightnessLevel", BRIGHT_MID), BRIGHT_LOW, BRIGHT_HIGH);
            c.color = o.optInt("color", 0xFF00E5FF);
            c.perAppColor = o.optBoolean("perAppColor", true);
            c.packId = migratePackId(o.optString("packId", "gemini_star"));
            c.spawnPosition = migratePosition(o.optString("spawnPosition", "random"));
            c.actionId = migrateActionId(o.optString("actionId", "random"));
            c.showAppIcon = o.optBoolean("showAppIcon", true);
            c.useFluidAnim = o.optBoolean("useFluidAnim", true);
            c.callTakeoverEnabled = o.optBoolean("callTakeoverEnabled", true);
            c.callMode = o.has("callMode")
                    ? clamp(o.optInt("callMode", MODE_BOTH), MODE_OFF, MODE_ANIM_ONLY)
                    : (c.callTakeoverEnabled ? MODE_BOTH : MODE_OFF);
            c.callTakeoverEnabled = (c.callMode != MODE_OFF);
            c.callRoleId = o.optString("callRoleId", "gemini");
            c.callActionId = o.optString("callActionId", "random");
            c.callColor = o.optInt("callColor", 0xFF22C55E);
            c.chargeAnimEnabled = o.optBoolean("chargeAnimEnabled", true);
            c.chargeMode = o.has("chargeMode")
                    ? clamp(o.optInt("chargeMode", MODE_BOTH), MODE_OFF, MODE_ANIM_ONLY)
                    : (c.chargeAnimEnabled ? MODE_BOTH : MODE_OFF);
            c.chargeAnimEnabled = (c.chargeMode != MODE_OFF);
            c.chargeRoleId = o.optString("chargeRoleId", "gemini");
            c.chargeActionId = o.optString("chargeActionId", "eat");
            c.chargeColor = o.optInt("chargeColor", 0xFF22C55E);
            c.chargeHaloShape = clamp(o.optInt("chargeHaloShape", SHAPE_DUAL), SHAPE_DUAL, SHAPE_SINGLE);
            c.chargeHaloAnimStyle = clamp(o.optInt("chargeHaloAnimStyle", HALO_DUAL_SPIN), HALO_DUAL_SPIN, HALO_RIPPLE);
            c.chargeCaseFit = clamp(o.optInt("chargeCaseFit", CASE_STEEL), CASE_BARE, CASE_THICK);
            c.chargeBrightnessLevel = clamp(o.optInt("chargeBrightnessLevel", BRIGHT_MID), BRIGHT_LOW, BRIGHT_HIGH);
            c.chargeFullThreshold = clamp(o.optInt("chargeFullThreshold", 100), 50, 100);
            c.pocketGuard = o.optBoolean("pocketGuard", true);
            c.dndSilence = o.optBoolean("dndSilence", true);
            c.nightModeEnabled = o.optBoolean("nightModeEnabled", true);
            c.nightStartMinutes = clamp(o.optInt("nightStartMinutes", 23 * 60), 0, 1439);
            c.nightEndMinutes = clamp(o.optInt("nightEndMinutes", 7 * 60), 0, 1439);
            c.followRotationLock = o.optBoolean("followRotationLock", true);
            c.filterEnabled = o.optBoolean("filterEnabled", false);
            c.allowedPackages = new LinkedHashSet<>();
            JSONArray arr = o.optJSONArray("allowedPackages");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    String p = arr.optString(i, null);
                    if (p != null && !p.isEmpty()) c.allowedPackages.add(p);
                }
            }
        } catch (Throwable ignored) {
        }
        return c;
    }

    private static String migratePackId(String id) {
        if (id == null || id.isEmpty() || "gemini_mini".equals(id) || id.startsWith("gemini_teen")) {
            return "gemini_star";
        }
        return id;
    }

    private static String migratePosition(String pos) {
        if (pos == null || pos.isEmpty()) return "random";
        if ("bottom_left".equals(pos)) return "left_edge";
        if ("bottom_right".equals(pos)) return "right_edge";
        if ("bottom_center".equals(pos)) return "bottom_edge";
        if ("top_center".equals(pos)) return "top_edge";
        return pos;
    }

    private static String migrateActionId(String act) {
        if (act == null || act.isEmpty() || "run_hug_present".equals(act) || "camera_peek_hug".equals(act)
                || "pop_hug_present".equals(act) || "top_drop_present".equals(act)) {
            return "random";
        }
        return act;
    }

    public static SharedPreferences openAppPrefs(Context ctx) {
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static HaloConfig load(Context ctx) {
        SharedPreferences sp = openAppPrefs(ctx);
        return fromJson(sp.getString(KEY_JSON, null));
    }

    public void saveAndSync(Context ctx) {
        String json = toJson();
        openAppPrefs(ctx).edit().putString(KEY_JSON, json).apply();
        try {
            Intent intent = new Intent(FlipHaloBridge.ACTION_SYNC_CONFIG);
            intent.setPackage(FlipHaloBridge.SYSTEMUI_PKG);
            intent.putExtra(FlipHaloBridge.EXTRA_CONFIG_JSON, json);
            ctx.sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }

    public static HaloConfig loadSysUiCache(Context sysuiCtx) {
        try {
            SharedPreferences sp = sysuiCtx.getSharedPreferences(SYSUI_CACHE_PREF, Context.MODE_PRIVATE);
            String json = sp.getString(KEY_JSON, null);
            if (json != null && !json.isEmpty()) return fromJson(json);
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static void saveSysUiCache(Context sysuiCtx, String json) {
        if (json == null || json.isEmpty()) return;
        try {
            sysuiCtx.getSharedPreferences(SYSUI_CACHE_PREF, Context.MODE_PRIVATE)
                    .edit().putString(KEY_JSON, json).apply();
        } catch (Throwable ignored) {
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
