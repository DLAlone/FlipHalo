package com.fliphalo.app.engine;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;

import com.fliphalo.app.core.HaloConfig;
import com.fliphalo.app.xposed.FlipHaloBridge;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 开源内置角色动图包引擎（纯 assets/packs/<id>/pack.json 规范）：
 * - 开发者直接将制作好的透明 Animated WebP/GIF 与 pack.json 放入 assets/packs/<pack_id>/ 即可零代码扩展；
 * - 跨进程（SystemUI）采用 3 级零失败读取：ClassLoader 流 -> APK ZipFile -> createPackageContext，
 *   并落盘至宿主 Application.getCacheDir()/fliphalo_packs 后交由原生 ImageDecoder 硬件解码。
 */
public final class CharacterPackManager {

    private static final String TAG = "FlipHaloPack";

    /** 内置已知超清角色皮肤 ID 列表（ClassLoader 模式下即使不列举 Zip 目录也能 100% 精准命中） */
    private static final String[] BUILTIN_PACK_IDS = {
            "gemini_star",
            "gemini_magician",
            "claude",
            "claude_saint",
            "deepseek",
            "deepseek_hoodie",
            "deepseek_knit",
            "deepseek_pajamas",
            "deepseek_winter",
            "gpt",
            "gpt_astra",
            "gpt_onesie",
            "grok",
            "qwen",
            "kimi",
            "doubao",
            "glm"
    };

    private static volatile String sModuleApkPath = null;
    private static volatile Context sHostAppContext = null;
    private static volatile PackLogger sLogger = null;
    private static final java.util.Random sRand = new java.util.Random();

    public interface PackLogger {
        void log(String msg);
    }

    public static final class ActionSpec {
        public String id;
        public String label;
        public String desc;
        public String choreography;
        public String entryAsset;
        public String mainAsset;
        public List<String> allowedPositions = new ArrayList<>();
    }

    public static final class ResolvedPlayback {
        public final String position;
        public final ActionSpec action;

        public ResolvedPlayback(String position, ActionSpec action) {
            this.position = position;
            this.action = action;
        }
    }

    public static final class CharacterPack {
        public String id;
        public String roleId;
        public String roleName;
        public String skinName;
        public String name;
        public String author;
        public boolean isChoreoPack;
        public String basePath; // e.g. "packs/gemini_star"
        public List<ActionSpec> actions = new ArrayList<>();
    }

    public static final class RoleGroup {
        public final String roleId;
        public final String roleName;
        public final List<CharacterPack> skins = new ArrayList<>();

        public RoleGroup(String roleId, String roleName) {
            this.roleId = roleId;
            this.roleName = roleName;
        }
    }

    public static List<RoleGroup> groupPacksByRole(List<CharacterPack> packs) {
        List<RoleGroup> groups = new ArrayList<>();
        java.util.Map<String, RoleGroup> map = new java.util.LinkedHashMap<>();
        if (packs == null) return groups;
        for (CharacterPack p : packs) {
            String rid = (p.roleId != null && !p.roleId.isEmpty()) ? p.roleId : p.id;
            String rname = (p.roleName != null && !p.roleName.isEmpty()) ? p.roleName : p.name;
            RoleGroup g = map.get(rid);
            if (g == null) {
                g = new RoleGroup(rid, rname);
                map.put(rid, g);
                groups.add(g);
            }
            g.skins.add(p);
        }
        return groups;
    }

    public static Bitmap loadPackAvatar(Context ctx, CharacterPack pack) {
        if (ctx == null || pack == null) return null;
        try {
            byte[] bytes = readPackFileBytes(ctx, pack, "avatar.webp");
            if (bytes != null && bytes.length > 0) {
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 加载角色完整透明全身立绘缩略图（~320px 高），供设置页皮肤大图预览卡片使用 */
    public static Bitmap loadPackFullPreview(Context ctx, CharacterPack pack) {
        if (ctx == null || pack == null) return null;
        try {
            byte[] bytes = readPackFileBytes(ctx, pack, "happy.webp");
            if (bytes == null || bytes.length == 0) {
                bytes = readPackFileBytes(ctx, pack, "update_bg.webp");
            }
            if (bytes != null && bytes.length > 0) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = 2;
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private CharacterPackManager() {
    }

    public static void setModuleApkPath(String path) {
        if (path != null && !path.isEmpty()) {
            sModuleApkPath = path;
        }
    }

    public static void setHostAppContext(Context appCtx) {
        if (appCtx != null) {
            sHostAppContext = appCtx.getApplicationContext() != null
                    ? appCtx.getApplicationContext() : appCtx;
        }
    }

    public static void setLogger(PackLogger logger) {
        sLogger = logger;
    }

    public static void logDiag(String msg) {
        Log.i(TAG, msg);
        if (sLogger != null) {
            try { sLogger.log(TAG + ": " + msg); } catch (Throwable ignored) {}
        }
    }

    private static String resolveModuleApkPath(Context ctx) {
        if (sModuleApkPath != null && new File(sModuleApkPath).canRead()) {
            return sModuleApkPath;
        }
        Context c = sHostAppContext != null ? sHostAppContext : ctx;
        if (c != null) {
            try {
                ApplicationInfo ai = c.getPackageManager().getApplicationInfo(FlipHaloBridge.MODULE_PKG, 0);
                if (ai != null && ai.sourceDir != null) {
                    sModuleApkPath = ai.sourceDir;
                    return sModuleApkPath;
                }
            } catch (Throwable ignored) {
            }
        }
        return sModuleApkPath;
    }

    public static List<CharacterPack> listPacks(Context ctx, HaloConfig cfg) {
        List<CharacterPack> result = new ArrayList<>();
        Set<String> seenIds = new LinkedHashSet<>();
        boolean inModuleApp = (ctx != null && FlipHaloBridge.MODULE_PKG.equals(ctx.getPackageName()));

        if (inModuleApp) {
            try {
                AssetManager am = ctx.getAssets();
                // 优先按 BUILTIN_PACK_IDS 固定顺序展示（迷你猫娘 -> 少女原版 -> 女仆 -> 校服），再自动补充其余扩展包
                for (String id : BUILTIN_PACK_IDS) {
                    CharacterPack p = loadPackFromAssets(am, "packs/" + id);
                    if (p != null && seenIds.add(p.id)) {
                        result.add(p);
                    }
                }
                String[] dirs = am.list("packs");
                if (dirs != null) {
                    for (String dir : dirs) {
                        CharacterPack p = loadPackFromAssets(am, "packs/" + dir);
                        if (p != null && seenIds.add(p.id)) {
                            result.add(p);
                        }
                    }
                }
            } catch (Throwable t) {
                logDiag("listPacks(app) err: " + t);
            }
            return result;
        }

        // SystemUI 跨进程：1) 优先按固定顺序通过 ClassLoader 零权限读取内置包
        for (String id : BUILTIN_PACK_IDS) {
            if (seenIds.contains(id)) continue;
            byte[] jsonBytes = readModuleAssetBytes(ctx, "packs/" + id + "/pack.json");
            if (jsonBytes != null) {
                CharacterPack p = parsePackJson(new String(jsonBytes, StandardCharsets.UTF_8));
                if (p != null && seenIds.add(p.id)) {
                    p.basePath = "packs/" + id;
                    result.add(p);
                }
            }
        }

        // 2) APK Zip 补充扫描（自动发现开源社区新增的扩展包）
        String apk = resolveModuleApkPath(ctx);
        if (apk != null) {
            loadPacksFromApkZip(apk, result, seenIds);
        }
        return result;
    }

    public static CharacterPack findPack(Context ctx, HaloConfig cfg, String packId) {
        List<CharacterPack> packs = listPacks(ctx, cfg);
        for (CharacterPack p : packs) {
            if (p.id.equals(packId)) return p;
        }
        return packs.isEmpty() ? null : packs.get(0);
    }

    /** 检查指定角色包的指定动作是否已内置新版 24fps 流畅动画资源 */
    public static boolean hasFluidNotifyAsset(Context ctx, CharacterPack pack, String actionId) {
        if (ctx == null || pack == null || actionId == null || actionId.isEmpty()) return false;
        byte[] b = readPackFileBytes(ctx, pack, "fluid/" + actionId + ".track.json");
        return b != null && b.length > 0;
    }

    /** 新版 24fps 动作真实物理边框归属（杜绝如小猫飞扑被强塞到镜头旁/底部边框等穿帮重复） */
    private static List<String> resolveFluidAllowedPositions(ActionSpec a) {
        String id = a != null && a.id != null ? a.id : "";
        if ("hd_camera_lift".equals(id)) {
            return Collections.singletonList("camera");
        }
        if ("hd_right_float".equals(id) || "hd_side_signature".equals(id) || "hd_swim_glide".equals(id)) {
            return Collections.singletonList("right_edge");
        }
        if ("hd_top_drop".equals(id) || "hd_top_swim_drop".equals(id)) {
            return Collections.singletonList("top_edge");
        }
        if ("hd_bottom_search".equals(id)) {
            return Collections.singletonList("bottom_edge");
        }
        if ("mini_sprint_carry".equals(id) || "mini_hop_catch".equals(id) || "cat_pounce".equals(id)) {
            return Collections.singletonList("left_edge");
        }
        return a != null ? new ArrayList<>(a.allowedPositions) : Collections.emptyList();
    }

    /**
     * 按当前「新版 / 旧版」引擎返回可用角色包列表：
     * - 旧版（!useFluidAnim）：返回全部 9 角色 × 17 套皮肤 × 全部旧版动作；
     * - 新版（useFluidAnim）：仅返回实际包含新版 24fps 流畅动画资源的皮肤与动作，并按真实物理边框严格归属位置。
     */
    public static List<CharacterPack> listPacksForCurrentEngine(Context ctx, HaloConfig cfg) {
        List<CharacterPack> all = listPacks(ctx, cfg);
        if (cfg == null || !cfg.useFluidAnim) return all;
        List<CharacterPack> fluidOnly = new ArrayList<>();
        for (CharacterPack p : all) {
            List<ActionSpec> kept = new ArrayList<>();
            for (ActionSpec a : p.actions) {
                if (hasFluidNotifyAsset(ctx, p, a.id)) {
                    ActionSpec cloned = new ActionSpec();
                    cloned.id = a.id;
                    cloned.label = a.label;
                    cloned.desc = a.desc;
                    cloned.choreography = a.choreography;
                    cloned.entryAsset = a.entryAsset;
                    cloned.mainAsset = a.mainAsset;
                    cloned.allowedPositions.addAll(resolveFluidAllowedPositions(a));
                    kept.add(cloned);
                }
            }
            if (!kept.isEmpty()) {
                CharacterPack copy = new CharacterPack();
                copy.id = p.id;
                copy.roleId = p.roleId;
                copy.roleName = p.roleName;
                copy.skinName = p.skinName;
                copy.name = p.name;
                copy.author = p.author;
                copy.isChoreoPack = p.isChoreoPack;
                copy.basePath = p.basePath;
                copy.actions = kept;
                fluidOnly.add(copy);
            }
        }
        return fluidOnly.isEmpty() ? all : fluidOnly;
    }

    /** 检查当前角色包在指定位置下是否真的存在可用动作（不做兜底强塞，用于置灰无动作的位置按钮） */
    public static boolean hasAllowedActionsForPosition(CharacterPack pack, String spawnPos) {
        if (pack == null || pack.actions.isEmpty()) return false;
        if (spawnPos == null || spawnPos.isEmpty() || "random".equals(spawnPos)) return true;
        for (ActionSpec a : pack.actions) {
            if (a.allowedPositions.isEmpty() || a.allowedPositions.contains(spawnPos)) {
                return true;
            }
        }
        return false;
    }

    public static CharacterPack findPackForCurrentEngine(Context ctx, HaloConfig cfg, String packId) {
        List<CharacterPack> packs = listPacksForCurrentEngine(ctx, cfg);
        for (CharacterPack p : packs) {
            if (p.id.equals(packId)) return p;
        }
        return packs.isEmpty() ? null : packs.get(0);
    }

    public static List<ActionSpec> getAllowedActions(CharacterPack pack, String spawnPos) {
        if (pack == null) return Collections.emptyList();
        if (spawnPos == null || spawnPos.isEmpty() || "random".equals(spawnPos)) {
            return new ArrayList<>(pack.actions);
        }
        List<ActionSpec> out = new ArrayList<>();
        for (ActionSpec a : pack.actions) {
            if (a.allowedPositions.isEmpty() || a.allowedPositions.contains(spawnPos)) {
                out.add(a);
            }
        }
        if (out.isEmpty() && !pack.actions.isEmpty()) {
            out.add(pack.actions.get(0));
        }
        return out;
    }

    public static ActionSpec resolveAction(CharacterPack pack, String spawnPos, String desiredActionId) {
        List<ActionSpec> allowed = getAllowedActions(pack, spawnPos);
        if (allowed.isEmpty()) return null;
        if (desiredActionId != null && !"random".equals(desiredActionId)) {
            for (ActionSpec a : allowed) {
                if (a.id.equals(desiredActionId)) return a;
            }
        }
        return allowed.get(0);
    }

    /**
     * 核心位置 × 动作智能调度器（支持「全位置全动作全随机」「指定位置+随机动作」「全位置随机+指定动作」「全指定」）：
     * - 永远确保抽中的位置与动作物理兼容（绝不穿模）；
     * - 候选动作 >= 2 个时自动规避连续两次重复播放同一个动作。
     */
    public static ResolvedPlayback pickPlaybackSelection(
            CharacterPack pack, String desiredPos, String desiredActionId, String lastActionId) {
        if (pack == null || pack.actions.isEmpty()) return null;

        boolean posRandom = (desiredPos == null || desiredPos.isEmpty() || "random".equals(desiredPos));
        boolean actRandom = (desiredActionId == null || desiredActionId.isEmpty() || "random".equals(desiredActionId));

        ActionSpec chosen = null;
        if (!actRandom) {
            List<ActionSpec> pool = getAllowedActions(pack, desiredPos);
            for (ActionSpec a : pool) {
                if (a.id.equals(desiredActionId)) {
                    chosen = a;
                    break;
                }
            }
        }

        if (chosen == null) {
            List<ActionSpec> pool = getAllowedActions(pack, desiredPos);
            if (pool.size() > 1 && lastActionId != null && !lastActionId.isEmpty()) {
                List<ActionSpec> filtered = new ArrayList<>();
                for (ActionSpec a : pool) {
                    if (!a.id.equals(lastActionId)) filtered.add(a);
                }
                if (!filtered.isEmpty()) pool = filtered;
            }
            chosen = pool.get(sRand.nextInt(pool.size()));
        }

        String resolvedPos;
        if (!posRandom && (chosen.allowedPositions.isEmpty() || chosen.allowedPositions.contains(desiredPos))) {
            resolvedPos = desiredPos;
        } else if (!chosen.allowedPositions.isEmpty()) {
            resolvedPos = chosen.allowedPositions.get(sRand.nextInt(chosen.allowedPositions.size()));
        } else {
            resolvedPos = "camera";
        }
        return new ResolvedPlayback(resolvedPos, chosen);
    }

    /**
     * 读取指定角色包内的任意二进制文件（rig.json / head_open.webp 等），
     * 同时兼容模块自身 App 进程与 SystemUI 跨进程 3 级零失败读取。
     */
    public static byte[] readPackFileBytes(Context ctx, CharacterPack pack, String relativeFile) {
        if (ctx == null || pack == null || relativeFile == null || relativeFile.isEmpty()) {
            return null;
        }
        return readRawAssetBytes(ctx, pack.basePath + "/" + relativeFile);
    }

    /** 通用跨进程读取 assets 下任意相对路径文件（例如 call/gemini/call_peek.meta.json） */
    public static byte[] readRawAssetBytes(Context ctx, String assetRel) {
        if (ctx == null || assetRel == null || assetRel.isEmpty()) return null;
        boolean inModuleApp = FlipHaloBridge.MODULE_PKG.equals(ctx.getPackageName());
        if (inModuleApp) {
            try (InputStream is = ctx.getAssets().open(assetRel)) {
                return readAllBytes(is);
            } catch (Throwable ignored) {
                return null;
            }
        }
        return readModuleAssetBytes(ctx, assetRel);
    }

    /** 通用跨进程加载 assets 下任意透明 Animated WebP（如来电秀 intro/loop 或消息 fluid 动画） */
    public static Drawable loadRawAssetDrawable(Context ctx, String assetRel) {
        if (ctx == null || assetRel == null || assetRel.isEmpty()) return null;
        boolean inModuleApp = FlipHaloBridge.MODULE_PKG.equals(ctx.getPackageName());
        if (inModuleApp) {
            try {
                ImageDecoder.Source src = ImageDecoder.createSource(ctx.getAssets(), assetRel);
                Drawable d = ImageDecoder.decodeDrawable(src);
                if (d instanceof AnimatedImageDrawable) {
                    ((AnimatedImageDrawable) d).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                }
                return d;
            } catch (Throwable ignored) {
                return null;
            }
        }
        byte[] bytes = readModuleAssetBytes(ctx, assetRel);
        if (bytes == null || bytes.length == 0) return null;
        Context cacheOwner = sHostAppContext != null ? sHostAppContext : ctx;
        try {
            File cacheDir = new File(cacheOwner.getCacheDir(), "fliphalo_packs");
            if (!cacheDir.exists()) cacheDir.mkdirs();
            String safeName = (assetRel + "_" + bytes.length).replace('/', '_');
            File outFile = new File(cacheDir, safeName);
            if (!outFile.exists() || outFile.length() != bytes.length) {
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(bytes);
                }
            }
            ImageDecoder.Source src = ImageDecoder.createSource(outFile);
            Drawable d = ImageDecoder.decodeDrawable(src);
            if (d instanceof AnimatedImageDrawable) {
                ((AnimatedImageDrawable) d).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
            }
            return d;
        } catch (Throwable t) {
            logDiag("loadRawAssetDrawable err (" + assetRel + "): " + t);
            return null;
        }
    }

    /**
     * 加载内置透明 Animated WebP / GIF。
     * SystemUI 跨进程将资源提取至宿主 Application cacheDir 后用原生 File 解码，杜绝黑屏/空图。
     */
    public static Drawable loadAnimatedDrawable(Context ctx, CharacterPack pack, String relativeAsset) {
        if (ctx == null || pack == null || relativeAsset == null || relativeAsset.isEmpty()) {
            return null;
        }
        String assetRel = pack.basePath + "/" + relativeAsset;
        boolean inModuleApp = FlipHaloBridge.MODULE_PKG.equals(ctx.getPackageName());

        if (inModuleApp) {
            try {
                ImageDecoder.Source src = ImageDecoder.createSource(ctx.getAssets(), assetRel);
                Drawable d = ImageDecoder.decodeDrawable(src);
                if (d instanceof AnimatedImageDrawable) {
                    ((AnimatedImageDrawable) d).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                }
                return d;
            } catch (Throwable t) {
                logDiag("app decode err (" + assetRel + "): " + t);
                return null;
            }
        }

        // SystemUI 跨进程：3 级字节流读取 + 落盘到 SystemUI 宿主 Application CacheDir 后 File 解码
        byte[] bytes = readModuleAssetBytes(ctx, assetRel);
        if (bytes == null || bytes.length == 0) {
            logDiag("sysui asset bytes null: " + assetRel);
            return null;
        }

        Context cacheOwner = sHostAppContext != null ? sHostAppContext : ctx;
        try {
            File cacheDir = new File(cacheOwner.getCacheDir(), "fliphalo_packs");
            if (!cacheDir.exists()) cacheDir.mkdirs();
            String safeName = (pack.id + "_" + relativeAsset + "_" + bytes.length).replace('/', '_');
            File outFile = new File(cacheDir, safeName);
            if (!outFile.exists() || outFile.length() != bytes.length) {
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(bytes);
                }
            }
            ImageDecoder.Source src = ImageDecoder.createSource(outFile);
            Drawable d = ImageDecoder.decodeDrawable(src);
            if (d instanceof AnimatedImageDrawable) {
                ((AnimatedImageDrawable) d).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
            }
            logDiag("loaded anim ok: " + assetRel + " -> " + d.getClass().getSimpleName()
                    + " (" + d.getIntrinsicWidth() + "x" + d.getIntrinsicHeight() + ")");
            return d;
        } catch (Throwable t) {
            logDiag("sysui ImageDecoder(File) err (" + assetRel + "): " + t + ", trying Bitmap fallback");
            try {
                Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bmp != null) {
                    return new BitmapDrawable(cacheOwner.getResources(), bmp);
                }
            } catch (Throwable ignored) {
            }
            return null;
        }
    }

    private static AssetManager resolveModuleAssetManager(Context ctx) {
        Context host = sHostAppContext != null ? sHostAppContext : ctx;
        if (host != null) {
            try {
                return host.getPackageManager()
                        .getResourcesForApplication(FlipHaloBridge.MODULE_PKG)
                        .getAssets();
            } catch (Throwable t) {
                logDiag("getResourcesForApplication err: " + t);
            }
            try {
                Context modCtx = host.createPackageContext(
                        FlipHaloBridge.MODULE_PKG, Context.CONTEXT_IGNORE_SECURITY);
                return modCtx.getAssets();
            } catch (Throwable t) {
                logDiag("createPackageContext err: " + t);
            }
        }
        return null;
    }

    /**
     * 4 级零失败读取模块自身 assets/<assetRel> 字节数组：
     * 0) PackageManager.getResourcesForApplication(MODULE_PKG).getAssets() (原生 C++ AssetManager，零路径/SELinux问题)
     * 1) ClassLoader.getResourceAsStream("assets/" + assetRel)
     * 2) ZipFile(moduleApkPath)
     * 3) createPackageContext("com.fliphalo.app").getAssets()
     */
    private static byte[] readModuleAssetBytes(Context ctx, String assetRel) {
        // Tier 0: 原生 PackageManager Resources AssetManager（SystemUI uid=1000 最稳最快）
        AssetManager modAm = resolveModuleAssetManager(ctx);
        if (modAm != null) {
            try (InputStream is = modAm.open(assetRel)) {
                return readAllBytes(is);
            } catch (Throwable t) {
                logDiag("Tier0 AssetManager err (" + assetRel + "): " + t);
            }
        }

        String zipEntry = "assets/" + assetRel;

        // Tier 1: ClassLoader（已在进程内打开，免文件权限）
        try {
            ClassLoader cl = CharacterPackManager.class.getClassLoader();
            if (cl != null) {
                try (InputStream is = cl.getResourceAsStream(zipEntry)) {
                    if (is != null) return readAllBytes(is);
                }
            }
        } catch (Throwable t) {
            logDiag("Tier1 ClassLoader err (" + assetRel + "): " + t);
        }

        // Tier 2: ZipFile(moduleApkPath)
        String apk = resolveModuleApkPath(ctx);
        if (apk != null) {
            try (ZipFile zf = new ZipFile(apk)) {
                ZipEntry e = zf.getEntry(zipEntry);
                if (e != null) {
                    try (InputStream is = zf.getInputStream(e)) {
                        return readAllBytes(is);
                    }
                }
            } catch (Throwable t) {
                logDiag("Tier2 ZipFile err (" + assetRel + ", apk=" + apk + "): " + t);
            }
        }
        return null;
    }

    private static void loadPacksFromApkZip(String apkPath, List<CharacterPack> out, Set<String> seenIds) {
        try (ZipFile zf = new ZipFile(apkPath)) {
            Set<String> packDirs = new LinkedHashSet<>();
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String name = e.getName();
                if (name.startsWith("assets/packs/") && name.endsWith("/pack.json")) {
                    String relDir = name.substring("assets/".length(), name.length() - "/pack.json".length());
                    packDirs.add(relDir);
                }
            }
            for (String relDir : packDirs) {
                ZipEntry meta = zf.getEntry("assets/" + relDir + "/pack.json");
                if (meta == null) continue;
                try (InputStream is = zf.getInputStream(meta)) {
                    CharacterPack p = parsePackJson(new String(readAllBytes(is), StandardCharsets.UTF_8));
                    if (p != null && seenIds.add(p.id)) {
                        p.basePath = relDir;
                        out.add(p);
                    }
                }
            }
        } catch (Throwable t) {
            logDiag("loadPacksFromApkZip err: " + t);
        }
    }

    private static CharacterPack loadPackFromAssets(AssetManager am, String assetDir) {
        try (InputStream is = am.open(assetDir + "/pack.json")) {
            CharacterPack p = parsePackJson(new String(readAllBytes(is), StandardCharsets.UTF_8));
            if (p != null) {
                p.basePath = assetDir;
            }
            return p;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static CharacterPack parsePackJson(String json) {
        try {
            JSONObject obj = new JSONObject(json);
            CharacterPack p = new CharacterPack();
            p.id = obj.getString("id");
            p.name = obj.optString("name", p.id);
            p.roleId = obj.optString("roleId", p.id);
            p.roleName = obj.optString("roleName", p.name);
            p.skinName = obj.optString("skinName", "原版");
            p.author = obj.optString("author", "");
            p.isChoreoPack = obj.optBoolean("isChoreoPack", true);
            JSONArray arr = obj.optJSONArray("actions");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject ao = arr.getJSONObject(i);
                    ActionSpec a = new ActionSpec();
                    a.id = ao.getString("id");
                    a.label = ao.optString("label", a.id);
                    a.desc = ao.optString("desc", "");
                    a.choreography = ao.optString("choreography", "HD_CAMERA_LIFT");
                    a.entryAsset = ao.optString("entryAsset", "");
                    a.mainAsset = ao.optString("mainAsset", "");
                    JSONArray posArr = ao.optJSONArray("allowedPositions");
                    if (posArr != null) {
                        for (int j = 0; j < posArr.length(); j++) {
                            a.allowedPositions.add(posArr.getString(j));
                        }
                    }
                    p.actions.add(a);
                }
            }
            return p.actions.isEmpty() ? null : p;
        } catch (Throwable t) {
            logDiag("parsePackJson err: " + t);
            return null;
        }
    }

    private static byte[] readAllBytes(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}
