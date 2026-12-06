package com.fliphalo.app.engine;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import com.fliphalo.app.core.CameraGeometry;
import com.fliphalo.app.core.HaloConfig;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * FlipHalo v3.0 — 60/120Hz 原生超清原画物理互动编舞引擎（零假手、零过曝、真手爪夹层动态 App 图标）
 *
 * 完整支持 6 套高帧率物理互动编舞（全部采用 640px 原画或 4× AI 动漫超分 544×592 锐利素材）：
 * 1. HD_CAMERA_LIFT   （双镜头旁 · 640px 扶镜圆弧探头 + 双手高举/托举真实应用图标献宝）
 * 2. HD_RIGHT_FLOAT   （右侧边框 · 640px 右框扶墙探头 + 反重力长发飘浮送图标）
 * 3. HD_BOTTOM_SEARCH （底部边框 · 640px 放大镜寻宝发现新消息 + 双手捧图标 + 星冠眨眼）
 * 4. HD_TOP_DROP      （顶部边框 · 640px 顶边框反重力飘降空降 + 甜笑献图标）
 * 5. MINI_SPRINT_CARRY（底/左/右边框 · 4×超清抱图标狂奔急刹 + 单手指图标 + 缓跑退场）
 * 6. CAT_POUNCE       （镜头/底/左边框 · 镜头光环弹射图标 + 4×超清小猫残影飞扑接图标落地）
 */
public final class PetChoreographyRenderer {

    /** 统一 4.40 秒电影节奏（快进 → 约 2.2~2.4 秒充裕图标展示 → 偏慢从容退场） */
    public static final long TOTAL_DURATION_MS = 4400L;

    public static final class IconAnchor {
        public final float cx;
        public final float cy;
        public final float size;
        public final float rotDeg;

        public IconAnchor(float cx, float cy, float size, float rotDeg) {
            this.cx = cx;
            this.cy = cy;
            this.size = size;
            this.rotDeg = rotDeg;
        }
    }

    public static final class ChoreoAssets {
        public final String packId;
        public final String choreography;
        public final Map<String, Bitmap> bitmaps = new HashMap<>();
        public IconAnchor updateAnchor = new IconAnchor(226f, 102f, 116f, 0f);
        public IconAnchor carry12Anchor = new IconAnchor(398f, 356f, 150f, -10f);
        public IconAnchor carry13Anchor = new IconAnchor(398f, 334f, 150f, -10f);
        public IconAnchor carry14Anchor = new IconAnchor(398f, 356f, 150f, -10f);
        public IconAnchor hug16Anchor = new IconAnchor(273f, 408f, 136f, 0f);

        ChoreoAssets(String packId, String choreography) {
            this.packId = packId;
            this.choreography = choreography;
        }

        public Bitmap get(String key) {
            Bitmap b = bitmaps.get(key);
            return (b != null && !b.isRecycled()) ? b : null;
        }

        public boolean isValid() {
            return !bitmaps.isEmpty();
        }

        public void recycle() {
            for (Bitmap b : bitmaps.values()) {
                if (b != null && !b.isRecycled()) {
                    b.recycle();
                }
            }
            bitmaps.clear();
        }
    }

    /** 按需仅加载当前动作所需的 5~11 张精灵图，严格控制 SystemUI 内存占用 (<10MB) 且首帧 <25ms */
    public static ChoreoAssets loadForChoreography(
            Context ctx, CharacterPackManager.CharacterPack pack, String choreography) {
        if (ctx == null || pack == null || choreography == null) return null;
        ChoreoAssets assets = new ChoreoAssets(pack.id, choreography);

        // 读取 pack.json 中的皮肤专属锚点（兼容原版头顶举起 & 魔术师胸前托举）
        try {
            byte[] pj = CharacterPackManager.readPackFileBytes(ctx, pack, "pack.json");
            if (pj != null) {
                JSONObject root = new JSONObject(new String(pj, StandardCharsets.UTF_8));
                JSONObject anc = root.optJSONObject("anchors");
                if (anc != null) {
                    assets.updateAnchor = parseAnchor(anc.optJSONObject("update"), assets.updateAnchor);
                    assets.carry12Anchor = parseAnchor(anc.optJSONObject("carry12"), assets.carry12Anchor);
                    assets.carry13Anchor = parseAnchor(anc.optJSONObject("carry13"), assets.carry13Anchor);
                    assets.carry14Anchor = parseAnchor(anc.optJSONObject("carry14"), assets.carry14Anchor);
                    assets.hug16Anchor = parseAnchor(anc.optJSONObject("hug16"), assets.hug16Anchor);
                }
            }
        } catch (Throwable ignored) {
        }

        String[] needed = requiredSpritesFor(choreography);
        for (String name : needed) {
            byte[] bytes = CharacterPackManager.readPackFileBytes(ctx, pack, name + ".webp");
            if (bytes != null && bytes.length > 0) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
                if (bmp != null) {
                    assets.bitmaps.put(name, bmp);
                }
            }
        }
        return assets.isValid() ? assets : null;
    }

    private static IconAnchor parseAnchor(JSONObject o, IconAnchor fallback) {
        if (o == null) return fallback;
        return new IconAnchor(
                (float) o.optDouble("cx", fallback.cx),
                (float) o.optDouble("cy", fallback.cy),
                (float) o.optDouble("size", fallback.size),
                (float) o.optDouble("rotDeg", fallback.rotDeg));
    }

    private static String[] requiredSpritesFor(String choreo) {
        if ("HD_RIGHT_FLOAT".equals(choreo)) {
            return new String[]{"edge_right", "edge_right_peek", "edge_left", "edge_left_peek", "float", "greet_evening", "happy", "bye"};
        }
        if ("HD_SIDE_SIGNATURE".equals(choreo)) {
            return new String[]{"edge_right", "edge_right_peek", "edge_left", "edge_left_peek", "signature", "signature2", "happy", "bye"};
        }
        if ("HD_SWIM_GLIDE".equals(choreo)) {
            return new String[]{"edge_right", "edge_right_peek", "edge_left", "edge_left_peek", "swim", "greet_evening", "happy", "bye"};
        }
        if ("HD_BOTTOM_SEARCH".equals(choreo)) {
            return new String[]{"searching", "surprised", "asking", "proud", "bye"};
        }
        if ("HD_TOP_DROP".equals(choreo)) {
            return new String[]{"float", "pat", "hum", "happy", "bye"};
        }
        if ("HD_TOP_SWIM_DROP".equals(choreo)) {
            return new String[]{"swim", "pat", "hum", "happy", "bye"};
        }
        if ("MINI_SPRINT_CARRY".equals(choreo)) {
            return new String[]{
                    "mini_12_bg", "mini_12_fg",
                    "mini_13_bg", "mini_13_fg",
                    "mini_14_bg", "mini_14_fg",
                    "mini_16_bg", "mini_16_fg",
                    "mini_06", "mini_15",
                    "mini_03", "mini_04", "mini_05"
            };
        }
        if ("CAT_POUNCE".equals(choreo)) {
            return new String[]{
                    "mini_17", "mini_18", "mini_19",
                    "mini_16_bg", "mini_16_fg", "mini_06"
            };
        }
        if ("MINI_HOP_CATCH".equals(choreo)) {
            return new String[]{
                    "mini_03", "mini_04", "mini_05", "mini_06", "mini_15",
                    "mini_17", "mini_18", "mini_19",
                    "mini_16_bg", "mini_16_fg"
            };
        }
        // 默认 HD_CAMERA_LIFT
        return new String[]{"edge_left", "edge_left_peek", "roll_call", "update_bg", "update_fg", "happy", "bye"};
    }

    // 复用画笔与路径，避免 60/120Hz 渲染循环内产生 GC 抖动
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tmpPath = new Path();
    private final Path clipPath = new Path();
    private final RectF tmpRect = new RectF();
    private final RectF iconRect = new RectF();

    public PetChoreographyRenderer() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        fxPaint.setStyle(Paint.Style.FILL);
    }

    public void draw(
            Canvas canvas,
            ChoreoAssets assets,
            HaloConfig cfg,
            CameraGeometry geo,
            String resolvedPos,
            String choreo,
            int w,
            int h,
            float scale,
            float t,
            int activeColor,
            Bitmap appIcon,
            boolean miniPreview) {
        if (assets == null || !assets.isValid()) return;
        float brightness = cfg.brightnessAlpha();
        boolean showIcon = cfg.showAppIcon;

        if ("HD_RIGHT_FLOAT".equals(choreo)) {
            drawHdRightFloat(canvas, assets, geo, w, h, scale, t, activeColor, appIcon, showIcon, brightness);
        } else if ("HD_SIDE_SIGNATURE".equals(choreo)) {
            drawHdSideSignature(canvas, assets, geo, w, h, scale, t, activeColor, appIcon, showIcon, brightness);
        } else if ("HD_SWIM_GLIDE".equals(choreo)) {
            drawHdSwimGlide(canvas, assets, geo, w, h, scale, t, activeColor, appIcon, showIcon, brightness);
        } else if ("HD_BOTTOM_SEARCH".equals(choreo)) {
            drawHdBottomSearch(canvas, assets, geo, w, h, scale, t, activeColor, appIcon, showIcon, brightness);
        } else if ("HD_TOP_DROP".equals(choreo)) {
            drawHdTopDrop(canvas, assets, geo, w, h, scale, t, activeColor, appIcon, showIcon, brightness);
        } else if ("HD_TOP_SWIM_DROP".equals(choreo)) {
            drawHdTopSwimDrop(canvas, assets, geo, w, h, scale, t, activeColor, appIcon, showIcon, brightness);
        } else if ("MINI_SPRINT_CARRY".equals(choreo)) {
            boolean fromRight = "right_edge".equals(resolvedPos);
            drawMiniSprintCarry(canvas, assets, geo, w, h, scale, t, activeColor, appIcon, showIcon, brightness, fromRight);
        } else if ("CAT_POUNCE".equals(choreo)) {
            drawCatPounce(canvas, assets, geo, w, h, scale, t, activeColor, appIcon, showIcon, brightness);
        } else if ("MINI_HOP_CATCH".equals(choreo)) {
            drawMiniHopCatch(canvas, assets, geo, w, h, scale, t, activeColor, appIcon, showIcon, brightness);
        } else {
            drawHdCameraLift(canvas, assets, geo, w, h, scale, t, activeColor, appIcon, showIcon, brightness);
        }
    }

    // =========================================================================
    // 动作 1：HD_CAMERA_LIFT（640px 超清 · 双摄 8 字圆弧扶边探头 + 双手高举/托举图标）
    // =========================================================================
    private void drawHdCameraLift(
            Canvas canvas, ChoreoAssets a, CameraGeometry geo,
            int w, int h, float scale, float t,
            int accent, Bitmap appIcon, boolean showIcon, float bright) {
        float frame = t * 264f;
        float bezelR = geo.lensRadius * 1.12f;
        boolean onRight = geo.cameraOnRight;
        boolean onBottom = geo.cameraOnBottom;
        float dir = onRight ? -1f : 1f;
        // 选取最靠近屏幕内侧的那枚镜头作为探头锚点（避免倒立/横屏时贴在屏幕最外角被裁切）
        float anchorCx = geo.horizontalPair ? (onRight ? geo.cx1 : geo.cx2) : geo.cx1;
        float anchorCy = geo.horizontalPair ? geo.cy1 : (onBottom ? geo.cy1 : geo.cy2);
        float lensRimX = onRight ? (anchorCx - bezelR) : (anchorCx + bezelR);
        float peekY = clamp(anchorCy, 220f * scale, h - 220f * scale);
        float showCx = onRight
                ? (geo.horizontalPair ? w * 0.34f : w * 0.38f)
                : (geo.horizontalPair ? w * 0.68f : w * 0.56f);
        float showBottomY = onBottom
                ? Math.min(h - 90f * scale, Math.max(h * 0.72f, anchorCy + 240f * scale))
                : Math.min(h - 140f * scale, anchorCy + 345f * scale);
        float hdScale = 0.94f * scale;

        // 柔和空间底晕（绝不叠亮脸部）
        float auraA = env4(frame, 45f, 70f, 215f, 250f) * 0.22f * bright;
        if (auraA > 0.01f) {
            drawSoftAura(canvas, showCx, showBottomY - 300f * scale, 380f * scale, accent, auraA);
        }

        // 双圆 8 字镜筒实体遮挡裁切
        canvas.save();
        clipOutDualCameras(canvas, geo, bezelR - 2f * scale);

        if (frame < 46f) {
            float s1 = springEval(Math.max(0f, frame - 2f), 12f, 155f, 0.8f);
            if (frame < 24f) {
                float edgeX = lensRimX + dir * lerp(-210f * scale, -30f * scale, s1);
                float rot = dir * lerp(-8f, 2.5f, s1);
                drawEdgeAlignedSprite(canvas, a.get("edge_left"), edgeX, peekY - 10f * scale,
                        0.86f * scale, 1f, rot, onRight, bright);
            } else {
                float s2 = springEval(frame - 24f, 11f, 190f, 0.72f);
                float edgeX = lensRimX + dir * lerp(-36f * scale, -10f * scale, s2);
                float rot = dir * lerp(1.5f, 4.3f, s2);
                float sq = 1f + (1f - s2) * 0.08f;
                drawEdgeAlignedSprite(canvas, a.get("edge_left_peek"), edgeX, peekY - 4f * scale,
                        0.88f * scale, sq, rot, onRight, bright);
            }
        } else if (frame < 72f) {
            float fl = frame - 46f;
            float leapS = springEval(fl, 11f, 165f, 0.78f);
            float cx = lerp(lensRimX + dir * 88f * scale, showCx, leapS);
            float hop = (float) Math.sin(clamp01(fl / 16f) * Math.PI) * 58f * scale;
            float sq = (fl < 14f) ? 0.92f
                    : 1f + (1f - springEval(fl - 14f, 9f, 230f, 0.65f)) * 0.13f;
            float rot = dir * lerp(-5.5f, 1.2f, leapS) + (float) Math.sin(fl * 0.14f) * 1.1f;
            drawBottomCenteredSprite(canvas, a.get("roll_call"), cx, showBottomY - hop,
                    hdScale, sq, rot, false, bright, null, null, null, accent, showIcon);
        } else if (frame < 162f) {
            float fl = frame - 72f;
            float sq;
            float liftY = 0f;
            if (fl < 6f) {
                sq = 1f + (float) Math.sin((fl / 6f) * Math.PI) * 0.14f;
            } else {
                float upS = springEval(fl - 6f, 9f, 210f, 0.70f);
                sq = 1f - (1f - upS) * 0.12f + (float) Math.sin((fl - 6f) * 0.11f) * 0.025f;
                liftY = (float) Math.sin(clamp01((fl - 6f) / 14f) * Math.PI) * 34f * scale;
            }
            float sway = (float) Math.sin(fl * 0.085f) * 1.9f;

            // 计算头顶/胸前图标的世界坐标以绽放涟漪与星芒
            Bitmap updBg = a.get("update_bg");
            float uw = updBg != null ? updBg.getWidth() : 482f;
            float uh = updBg != null ? updBg.getHeight() : 640f;
            float iconWorldX = showCx + (a.updateAnchor.cx - uw * 0.5f) * hdScale;
            float iconWorldY = (showBottomY - liftY) - (uh - a.updateAnchor.cy) * hdScale;

            if (showIcon) {
                for (float trig : new float[]{8f, 44f}) {
                    float rp = (fl - trig) / 34f;
                    if (rp > 0f && rp < 1f) {
                        drawPulseRing(canvas, iconWorldX, iconWorldY, rp, accent, 235f * scale, bright);
                    }
                }
            }

            float popS = springEval(Math.max(0f, fl - 4f), 10f, 195f, 0.65f);
            float dynSz = lerp(48f, a.updateAnchor.size, popS) + (float) Math.sin(fl * 0.15f) * 3f;
            IconAnchor dynAnchor = new IconAnchor(a.updateAnchor.cx, a.updateAnchor.cy, dynSz, a.updateAnchor.rotDeg);

            drawBottomCenteredSprite(canvas, updBg, showCx, showBottomY - liftY,
                    hdScale, sq, sway, false, bright, appIcon, dynAnchor, a.get("update_fg"), accent, showIcon);

            float starEnv = env4(fl, 6f, 18f, 80f, 90f) * bright;
            drawOrbitStars(canvas, iconWorldX, iconWorldY, 145f * scale, fl, accent, starEnv);
        } else if (frame < 208f) {
            float fl = frame - 162f;
            float hop = (float) Math.sin(clamp01(fl / 14f) * Math.PI) * 44f * scale;
            float sq = (fl < 14f) ? 0.92f : 1f + (float) Math.sin((fl - 14f) * 0.18f) * 0.03f;
            float sway = (float) Math.sin(fl * 0.12f) * 1.8f;

            drawBottomCenteredSprite(canvas, a.get("happy"), showCx, showBottomY - hop,
                    hdScale, sq, sway, false, bright, null, null, null, accent, false);

            if (showIcon) {
                float floatS = springEval(fl, 12f, 160f, 0.75f);
                float targetIx = clamp(showCx + dir * 230f * scale, 130f * scale, w - 130f * scale);
                float targetIy = onBottom
                        ? Math.min(showBottomY - 455f * scale, geo.cutoutTop - 130f * scale)
                        : (showBottomY - 455f * scale);
                float ix = lerp(showCx - 12f * scale, targetIx, floatS);
                float iy = lerp(showBottomY - 490f * scale, targetIy, floatS)
                        + (float) Math.sin(fl * 0.12f) * 10f * scale;
                float isz = lerp(115f, 166f, floatS) * scale;
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, isz,
                        (float) Math.sin(fl * 0.09f) * 4f, 0.9f, bright);
                drawStar(canvas, ix + 102f * scale, iy - 76f * scale, 19f * scale, 0xFFFFF5B8, 0.9f * bright, fl * 2f);
                drawStar(canvas, ix - 94f * scale, iy + 78f * scale, 15f * scale, blendWhite(accent, 0.45f), 0.85f * bright, -fl * 2f);
            }
        } else {
            float fl = frame - 208f;
            float wavePause = clamp01(fl / 16f);
            float slideT = easeInOutCubic(clamp01((fl - 14f) / 40f));
            float cx = lerp(showCx, anchorCx - dir * 130f * scale, slideT);
            float by = lerp(showBottomY, peekY + 250f * scale, slideT);
            float rot = -dir * 3f * slideT + (float) Math.sin(fl * 0.24f) * 1.8f * (1f - slideT * 0.5f);
            float alpha = (1f - clamp01((fl - 42f) / 13f)) * bright;

            drawBottomCenteredSprite(canvas, a.get("bye"), cx, by,
                    hdScale * (1f - slideT * 0.12f),
                    1f + (float) Math.sin(wavePause * Math.PI) * 0.03f,
                    rot, onRight, alpha, null, null, null, accent, false);

            if (showIcon) {
                float fade = 1f - clamp01(fl / 22f);
                if (fade > 0.01f) {
                    float targetIx = clamp(showCx + dir * 230f * scale, 130f * scale, w - 130f * scale);
                    float targetIy = onBottom
                            ? Math.min(showBottomY - 455f * scale, geo.cutoutTop - 130f * scale)
                            : (showBottomY - 455f * scale);
                    float ix = lerp(targetIx, showCx + dir * 40f * scale, 1f - fade);
                    float iy = lerp(targetIy, showBottomY - 375f * scale, 1f - fade);
                    drawRealAppIcon(canvas, appIcon, accent, ix, iy,
                            166f * scale * (0.25f + 0.75f * fade), (1f - fade) * 24f, 0.65f, fade * bright);
                }
            }
        }

        canvas.restore(); // 结束双摄圆弧裁切

        // 扶镜触碰光环涟漪（绘制在镜头边缘处）
        if (frame >= 8f && frame <= 38f) {
            drawPulseRing(canvas, lensRimX - dir * 4f * scale, peekY - 36f * scale,
                    (frame - 8f) / 30f, accent, 95f * scale, bright);
        }
    }

    // =========================================================================
    // 动作 2：HD_RIGHT_FLOAT（640px 超清 · 右边框扶墙探头 + 反重力长发飘浮送图标）
    // =========================================================================
    private void drawHdRightFloat(
            Canvas canvas, ChoreoAssets a, CameraGeometry geo,
            int w, int h, float scale, float t,
            int accent, Bitmap appIcon, boolean showIcon, float bright) {
        float frame = t * 264f;
        float hdScale = 0.92f * scale;
        // 若双摄在右侧（倒立右下 / 横屏右上），自动镜像改从左侧开阔边框扶墙探出，绝不被镜头遮挡！
        boolean useLeftEdge = geo.cameraOnRight;
        float sideDir = useLeftEdge ? 1f : -1f; // 出场与图标偏移方向：左边出则向右(+1)，右边出则向左(-1)
        float peekY = geo.cameraOnBottom ? (h * 0.44f) : (h * 0.58f);
        float showCx = useLeftEdge ? (w * 0.37f) : (w * 0.63f);
        float showCy = geo.cameraOnBottom ? (h * 0.48f) : (h * 0.60f);
        float iconYBase = geo.cameraOnBottom
                ? Math.min(showCy - 45f * scale, geo.cutoutTop - 135f * scale)
                : (showCy - 45f * scale);

        canvas.save();
        clipOutDualCameras(canvas, geo, geo.lensRadius * 1.12f - 2f * scale);

        if (frame < 46f) {
            // 开阔侧边框扶墙探头
            float s1 = springEval(Math.max(0f, frame - 2f), 12f, 155f, 0.8f);
            if (frame < 24f) {
                if (useLeftEdge) {
                    float leftX = -lerp(210f * scale, 26f * scale, s1);
                    drawEdgeAlignedSprite(canvas, a.get("edge_left"), leftX, peekY,
                            0.88f * scale, 1f, lerp(-7f, 2.5f, s1), false, bright);
                } else {
                    float rightX = w + lerp(210f * scale, 26f * scale, s1);
                    drawRightEdgeSprite(canvas, a.get("edge_right"), rightX, peekY,
                            0.88f * scale, 1f, lerp(7f, -2.5f, s1), bright);
                }
            } else {
                float s2 = springEval(frame - 24f, 11f, 190f, 0.72f);
                if (useLeftEdge) {
                    float leftX = -lerp(32f * scale, 8f * scale, s2);
                    drawEdgeAlignedSprite(canvas, a.get("edge_left_peek"), leftX, peekY,
                            0.90f * scale, 1f + (1f - s2) * 0.08f, lerp(1.5f, 4.5f, s2), false, bright);
                } else {
                    float rightX = w + lerp(32f * scale, 8f * scale, s2);
                    drawRightEdgeSprite(canvas, a.get("edge_right_peek"), rightX, peekY,
                            0.90f * scale, 1f + (1f - s2) * 0.08f, lerp(-1.5f, -4.5f, s2), bright);
                }
            }
            if (frame >= 10f && frame <= 40f) {
                float rimX = useLeftEdge ? (12f * scale) : (w - 12f * scale);
                drawPulseRing(canvas, rimX, peekY - 30f * scale, (frame - 10f) / 30f, accent, 100f * scale, bright);
            }
        } else if (frame < 152f) {
            // 蹬开边框开启反重力飘浮（float 长发向上飞舞！）托着 App 图标滑至黄金视野
            float fl = frame - 46f;
            float glideS = springEval(fl, 13f, 120f, 0.9f);
            float startCx = useLeftEdge ? (110f * scale) : (w - 110f * scale);
            float cx = lerp(startCx, showCx, glideS);
            float bobY = (float) Math.sin(fl * 0.085f) * 24f * scale;
            float cy = lerp(peekY + 40f * scale, showCy, glideS) + bobY;
            float tilt = (float) Math.sin(fl * 0.07f) * 5.5f + lerp(sideDir * 12f, 0f, glideS);

            drawSoftAura(canvas, cx, cy, 360f * scale, accent, 0.24f * glideS * bright);

            // 飘浮星光拖尾
            for (int i = 0; i < 4; i++) {
                float p = ((fl * 0.025f) + i * 0.25f) % 1f;
                float sx = cx - sideDir * (120f + p * 180f) * scale;
                float sy = cy + (float) Math.sin(p * 6f + i) * 70f * scale;
                drawStar(canvas, sx, sy, (16f * (1f - p)) * scale,
                        (i % 2 == 0) ? 0xFFFFF5B8 : blendWhite(accent, 0.4f),
                        (1f - p) * 0.85f * bright, fl * 2.5f);
            }

            // 绘制反重力飘浮原画
            drawCenteredSprite(canvas, a.get("float"), cx, cy, hdScale,
                    1f + (float) Math.sin(fl * 0.1f) * 0.025f, tilt, useLeftEdge, bright);

            if (showIcon) {
                float popS = springEval(Math.max(0f, fl - 8f), 11f, 175f, 0.72f);
                float ix = cx + sideDir * lerp(60f, 255f, popS) * scale;
                float iy = iconYBase + (float) Math.sin(fl * 0.11f - 0.8f) * 14f * scale;
                float isz = lerp(42f, 178f, popS) * scale;
                for (float trig : new float[]{14f, 56f}) {
                    float rp = (fl - trig) / 34f;
                    if (rp > 0f && rp < 1f) {
                        drawPulseRing(canvas, ix, iy, rp, accent, 220f * scale, bright);
                    }
                }
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, isz,
                        (float) Math.sin(fl * 0.09f) * 5f, 0.9f, bright);
                drawOrbitStars(canvas, ix, iy, 122f * scale, fl, accent, bright * popS);
            }
        } else if (frame < 210f) {
            // 悬停轻点展示（greet_evening 俏皮指点图标！）
            float fl = frame - 152f;
            float hop = (float) Math.sin(clamp01(fl / 14f) * Math.PI) * 38f * scale;
            float bottomY = showCy + 285f * scale;
            float sq = (fl < 14f) ? 0.93f : 1f + (float) Math.sin((fl - 14f) * 0.14f) * 0.026f;

            drawSoftAura(canvas, showCx, showCy, 340f * scale, accent, 0.22f * bright);
            drawBottomCenteredSprite(canvas, a.get("greet_evening"), showCx, bottomY - hop,
                    hdScale, sq, (float) Math.sin(fl * 0.1f) * 2f, !useLeftEdge, bright,
                    null, null, null, accent, false);

            if (showIcon) {
                float ix = showCx + sideDir * 255f * scale;
                float iy = iconYBase + (float) Math.sin(fl * 0.11f) * 10f * scale;
                if (fl < 28f) {
                    drawPulseRing(canvas, ix, iy, fl / 28f, accent, 215f * scale, bright);
                }
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, 182f * scale,
                        (float) Math.sin(fl * 0.09f) * 4.5f, 0.92f, bright);
                drawOrbitStars(canvas, ix, iy, 126f * scale, fl + 90f, accent, bright);
            }
        } else {
            // 回头挥手，缓缓飘回原边框背后藏起
            float fl = frame - 210f;
            float slideT = easeInOutCubic(clamp01((fl - 10f) / 42f));
            float exitX = useLeftEdge ? (-250f * scale) : (w + 250f * scale);
            float cx = lerp(showCx, exitX, slideT);
            float bottomY = showCy + 285f * scale - (float) Math.sin(fl * 0.12f) * 14f * scale;
            float alpha = (1f - clamp01((fl - 40f) / 14f)) * bright;

            drawBottomCenteredSprite(canvas, a.get("bye"), cx, bottomY, hdScale,
                    1f, -sideDir * 3f * slideT, useLeftEdge, alpha, null, null, null, accent, false);

            if (showIcon) {
                float fade = 1f - clamp01(fl / 22f);
                if (fade > 0.01f) {
                    float ix = lerp(showCx + sideDir * 255f * scale, showCx + sideDir * 40f * scale, 1f - fade);
                    float iy = iconYBase;
                    drawRealAppIcon(canvas, appIcon, accent, ix, iy,
                            182f * scale * (0.25f + 0.75f * fade), (1f - fade) * 25f, 0.6f, fade * bright);
                }
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // 动作 3：HD_BOTTOM_SEARCH（640px 超清 · 底边框放大镜寻宝 → 惊喜发现 → 捧出图标 → 星冠眨眼）
    // =========================================================================
    private void drawHdBottomSearch(
            Canvas canvas, ChoreoAssets a, CameraGeometry geo,
            int w, int h, float scale, float t,
            int accent, Bitmap appIcon, boolean showIcon, float bright) {
        float frame = t * 264f;
        float floorY = h - 26f * scale;
        float hdScale = 0.92f * scale;
        // 按 4 方位避开底部双摄区域：右下摄→站左下、左下摄→站右下、右上摄→站左下、左上摄→默认右下
        boolean flipChar = geo.cameraOnRight;
        float showCx;
        float iconX;
        float iconY;
        if (geo.cameraOnBottom && geo.cameraOnRight) {
            showCx = w * 0.34f;
            iconX = w * 0.66f;
            iconY = Math.min(floorY - 460f * scale, geo.cutoutTop - 140f * scale);
        } else if (geo.cameraOnBottom) {
            showCx = w * 0.76f;
            iconX = w * 0.38f;
            iconY = Math.min(floorY - 360f * scale, geo.cutoutTop - 140f * scale);
        } else if (geo.cameraOnRight) {
            showCx = w * 0.38f;
            iconX = showCx + 295f * scale;
            iconY = floorY - 340f * scale;
        } else {
            showCx = w * 0.62f;
            iconX = showCx - 295f * scale;
            iconY = floorY - 340f * scale;
        }

        drawFloorReflection(canvas, floorY, w, h, accent, env4(frame, 0f, 18f, 240f, 263f) * bright);
        canvas.save();
        clipOutDualCameras(canvas, geo, geo.lensRadius * 1.12f - 2f * scale);

        if (frame < 58f) {
            // 从底边框探出拿放大镜左右张望寻找新消息（searching）
            float riseS = springEval(frame, 13f, 150f, 0.85f);
            float bottomY = lerp(h + 520f * scale, floorY, riseS);
            float scanX = showCx + (float) Math.sin(clamp01((frame - 16f) / 40f) * Math.PI * 1.6f) * 52f * scale;
            float tilt = (float) Math.cos(clamp01((frame - 16f) / 40f) * Math.PI * 1.6f) * 5.5f;

            drawFloorShadow(canvas, scanX, floorY, 150f * scale, Math.max(0f, bottomY - floorY), accent, bright);
            drawBottomCenteredSprite(canvas, a.get("searching"), scanX, bottomY, hdScale,
                    1f + (1f - riseS) * 0.08f, tilt, flipChar, bright, null, null, null, accent, false);
        } else if (frame < 90f) {
            // 突然发现新消息！惊喜一跳（surprised）+ 图标从光环闪现弹出！
            float fl = frame - 58f;
            float hop = (float) Math.sin(clamp01(fl / 16f) * Math.PI) * 72f * scale;
            float sq = (fl < 16f) ? 0.89f : 1f + (1f - springEval(fl - 16f, 9f, 230f, 0.65f)) * 0.14f;

            drawFloorShadow(canvas, showCx, floorY, 150f * scale, hop, accent, bright);
            drawBottomCenteredSprite(canvas, a.get("surprised"), showCx, floorY - hop, hdScale,
                    sq, 0f, flipChar, bright, null, null, null, accent, false);

            // 头顶金色惊喜双星
            float sp = clamp01(fl / 22f);
            drawStar(canvas, showCx + (flipChar ? 130f : -130f) * scale, floorY - 560f * scale - sp * 28f * scale,
                    24f * (float) Math.sin(sp * Math.PI) * scale, 0xFFFFF5B8, bright, fl * 3f);

            if (showIcon) {
                float popS = springEval(Math.max(0f, fl - 4f), 10f, 190f, 0.68f);
                float iy = iconY - (1f - popS) * 40f * scale;
                drawPulseRing(canvas, iconX, iy, clamp01(fl / 28f), accent, 225f * scale, bright);
                drawRealAppIcon(canvas, appIcon, accent, iconX, iy, lerp(28f, 184f, popS) * scale,
                        lerp(-18f, 0f, popS), 0.9f, bright);
            }
        } else if (frame < 160f) {
            // 热情双手捧出呈现（asking）+ 图标稳定清晰展示
            float fl = frame - 90f;
            float sq = (fl < 10f) ? 1f + (float) Math.sin((fl / 10f) * Math.PI) * 0.08f
                    : 1f + (float) Math.sin((fl - 10f) * 0.12f) * 0.025f;
            float sway = (float) Math.sin(fl * 0.09f) * 2.1f;

            drawFloorShadow(canvas, showCx, floorY, 155f * scale, 0f, accent, bright);
            drawBottomCenteredSprite(canvas, a.get("asking"), showCx, floorY, hdScale,
                    sq, sway, flipChar, bright, null, null, null, accent, false);

            if (showIcon) {
                float iy = iconY + (float) Math.sin(fl * 0.11f) * 11f * scale;
                if (fl >= 16f && fl <= 48f) {
                    drawPulseRing(canvas, iconX, iy, (fl - 16f) / 32f, accent, 220f * scale, bright);
                }
                drawRealAppIcon(canvas, appIcon, accent, iconX, iy, 186f * scale,
                        (float) Math.sin(fl * 0.085f) * 4.5f, 0.92f, bright);
                drawOrbitStars(canvas, iconX, iy, 128f * scale, fl, accent, bright);
            }
        } else if (frame < 214f) {
            // 戴上星冠傲娇眨眼 WINK（proud）炫耀展示！
            float fl = frame - 160f;
            float hop = (float) Math.sin(clamp01(fl / 12f) * Math.PI) * 34f * scale;
            float sq = (fl < 12f) ? 0.93f : 1f + (float) Math.sin((fl - 12f) * 0.14f) * 0.025f;

            drawFloorShadow(canvas, showCx, floorY, 150f * scale, hop, accent, bright);
            drawBottomCenteredSprite(canvas, a.get("proud"), showCx, floorY - hop, hdScale,
                    sq, (float) Math.sin(fl * 0.1f) * 1.8f, flipChar, bright, null, null, null, accent, false);

            if (showIcon) {
                float iy = iconY + (float) Math.sin((fl + 70f) * 0.11f) * 11f * scale;
                drawRealAppIcon(canvas, appIcon, accent, iconX, iy, 186f * scale,
                        (float) Math.sin((fl + 70f) * 0.085f) * 4.5f, 0.92f, bright);
                drawOrbitStars(canvas, iconX, iy, 128f * scale, fl + 70f, accent, bright);
            }
        } else {
            // 挥手再见并缓缓缩回底边框下
            float fl = frame - 214f;
            float sinkT = easeInOutCubic(clamp01((fl - 12f) / 38f));
            float bottomY = lerp(floorY, h + 580f * scale, sinkT);
            float alpha = (1f - clamp01((fl - 38f) / 12f)) * bright;

            drawFloorShadow(canvas, showCx, floorY, 145f * scale * (1f - sinkT), 0f, accent, alpha);
            drawBottomCenteredSprite(canvas, a.get("bye"), showCx, bottomY, hdScale,
                    1f, (float) Math.sin(fl * 0.22f) * 2.2f, flipChar, alpha, null, null, null, accent, false);

            if (showIcon) {
                float fade = 1f - clamp01(fl / 20f);
                if (fade > 0.01f) {
                    float ix = lerp(iconX, showCx, 1f - fade);
                    float iy = lerp(iconY, floorY - 120f * scale, 1f - fade);
                    drawRealAppIcon(canvas, appIcon, accent, ix, iy,
                            186f * scale * (0.25f + 0.75f * fade), (1f - fade) * 22f, 0.6f, fade * bright);
                }
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // 动作 4：HD_TOP_DROP（640px 超清 · 顶边框反重力空降 + 甜笑献图标 + 轻盈溜走）
    // =========================================================================
    private void drawHdTopDrop(
            Canvas canvas, ChoreoAssets a, CameraGeometry geo,
            int w, int h, float scale, float t,
            int accent, Bitmap appIcon, boolean showIcon, float bright) {
        float frame = t * 264f;
        float hdScale = 0.92f * scale;
        // 自动避开双摄所在半边，从另一半顶边优雅空降！
        float dropCx = geo.cameraOnRight ? (w * 0.36f) : (geo.cameraOnBottom ? w * 0.74f : w * 0.68f);
        float iconSideDir = geo.cameraOnRight ? 1f : -1f;
        float landBottomY = geo.cameraOnBottom ? (h * 0.88f) : (h * 0.78f);
        float iconRestY = geo.cameraOnBottom
                ? Math.min(landBottomY - 285f * scale, geo.cutoutTop - 135f * scale)
                : (landBottomY - 285f * scale);

        canvas.save();
        clipOutDualCameras(canvas, geo, geo.lensRadius * 1.12f - 2f * scale);

        if (frame < 68f) {
            // 顶部圆角边框反重力飘降（float 长发向上飞舞，超契合空降风压！）
            float dropT = easeOutCubic(clamp01(frame / 62f));
            float cy = lerp(-260f * scale, landBottomY - 310f * scale, dropT);
            float swayX = (float) Math.sin(dropT * Math.PI * 2.2f) * 44f * scale * (1f - dropT * 0.55f);
            float tilt = (float) Math.cos(dropT * Math.PI * 2.2f) * 7f * (1f - dropT * 0.5f);

            // 坠落星尘轨迹
            for (int i = 0; i < 5; i++) {
                float p = ((frame * 0.03f) + i * 0.2f) % 1f;
                float sx = dropCx + swayX + (float) Math.sin(i * 2.3f) * 110f * scale;
                float sy = cy - (80f + p * 260f) * scale;
                drawStar(canvas, sx, sy, (16f * (1f - p)) * scale,
                        (i % 2 == 0) ? 0xFFFFF5B8 : blendWhite(accent, 0.45f),
                        (1f - p) * 0.85f * bright, frame * 2f);
            }

            drawCenteredSprite(canvas, a.get("float"), dropCx + swayX, cy, hdScale,
                    0.96f + dropT * 0.04f, tilt, false, bright);

            if (showIcon) {
                float ix = dropCx + swayX + iconSideDir * lerp(90f, 260f, dropT) * scale;
                float iy = cy + 30f * scale;
                drawRealAppIcon(canvas, appIcon, accent, ix, iy,
                        lerp(64f, 178f, dropT) * scale, tilt * 0.7f, 0.8f, bright);
            }
        } else if (frame < 154f) {
            // 轻盈悬停缓冲 → 闭眼甜笑捧心（pat -> hum）展示发光图标
            float fl = frame - 68f;
            float landS = springEval(fl, 10f, 200f, 0.72f);
            float sq = (fl < 22f) ? 1f + (1f - landS) * 0.14f : 1f + (float) Math.sin(fl * 0.12f) * 0.025f;
            float sway = (float) Math.sin(fl * 0.10f) * 2.4f;
            Bitmap spr = (fl < 42f) ? a.get("pat") : a.get("hum");

            drawSoftAura(canvas, dropCx, landBottomY - 300f * scale, 350f * scale, accent, 0.22f * bright);
            if (fl < 22f) {
                drawDustPuff(canvas, dropCx - 70f * scale, landBottomY, fl / 22f, -1f, accent, scale, bright);
                drawDustPuff(canvas, dropCx + 70f * scale, landBottomY, fl / 22f, 1f, accent, scale, bright);
            }
            drawBottomCenteredSprite(canvas, spr, dropCx, landBottomY, hdScale,
                    sq, sway, false, bright, null, null, null, accent, false);

            if (showIcon) {
                float ix = dropCx + iconSideDir * 265f * scale;
                float iy = iconRestY + (float) Math.sin(fl * 0.11f) * 11f * scale;
                for (float trig : new float[]{4f, 44f}) {
                    float rp = (fl - trig) / 34f;
                    if (rp > 0f && rp < 1f) {
                        drawPulseRing(canvas, ix, iy, rp, accent, 225f * scale, bright);
                    }
                }
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, 184f * scale,
                        (float) Math.sin(fl * 0.09f) * 4.5f, 0.92f, bright);
                drawOrbitStars(canvas, ix, iy, 128f * scale, fl, accent, bright);
            }
        } else if (frame < 208f) {
            // 欢呼弯眼笑（happy）
            float fl = frame - 154f;
            float hop = (float) Math.sin(clamp01(fl / 14f) * Math.PI) * 46f * scale;
            float sq = (fl < 14f) ? 0.92f : 1f + (float) Math.sin((fl - 14f) * 0.16f) * 0.028f;

            drawBottomCenteredSprite(canvas, a.get("happy"), dropCx, landBottomY - hop, hdScale,
                    sq, (float) Math.sin(fl * 0.11f) * 2f, false, bright, null, null, null, accent, false);

            if (showIcon) {
                float ix = dropCx + iconSideDir * 265f * scale;
                float iy = iconRestY + (float) Math.sin((fl + 86f) * 0.11f) * 11f * scale;
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, 184f * scale,
                        (float) Math.sin((fl + 86f) * 0.09f) * 4.5f, 0.92f, bright);
                drawOrbitStars(canvas, ix, iy, 128f * scale, fl + 86f, accent, bright);
            }
        } else {
            // 回头挥手，向顶边缓缓飘升退场
            float fl = frame - 208f;
            float upT = easeInOutCubic(clamp01((fl - 12f) / 42f));
            float by = lerp(landBottomY, -120f * scale, upT);
            float alpha = (1f - clamp01((fl - 40f) / 14f)) * bright;

            drawBottomCenteredSprite(canvas, a.get("bye"), dropCx, by, hdScale * (1f - upT * 0.08f),
                    1f, (float) Math.sin(fl * 0.22f) * 2.2f, false, alpha, null, null, null, accent, false);

            if (showIcon) {
                float fade = 1f - clamp01(fl / 22f);
                if (fade > 0.01f) {
                    float ix = lerp(dropCx + iconSideDir * 265f * scale, dropCx, 1f - fade);
                    float iy = lerp(iconRestY, iconRestY - 135f * scale, 1f - fade);
                    drawRealAppIcon(canvas, appIcon, accent, ix, iy,
                            184f * scale * (0.25f + 0.75f * fade), (1f - fade) * 26f, 0.6f, fade * bright);
                }
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // 动作 5：MINI_SPRINT_CARRY（4× AI 超清 544×592 降采样锐化 · 抱图标狂奔急刹 + 单手指图标 + 缓跑退场）
    // =========================================================================
    private void drawMiniSprintCarry(
            Canvas canvas, ChoreoAssets a, CameraGeometry geo,
            int w, int h, float scale, float t,
            int accent, Bitmap appIcon, boolean showIcon, float bright, boolean fromRight) {
        float frame = t * 264f;
        float floorY = h - 38f * scale;
        // 从 544×592 4×超清原图按 0.76x 超采样绘制（~450px 高，刀锋锐利无任何锯齿模糊！）
        float charScale = 0.76f * scale;
        // 当摄像头在底部时，强制从无遮挡的另一侧冲出并急停在开阔半区，图标悬停在摄像头上方！
        if (geo.cameraOnBottom) {
            fromRight = !geo.cameraOnRight;
        }
        float dir = fromRight ? -1f : 1f;
        float startX = fromRight ? (w + 165f * scale) : (-165f * scale);
        float stopX, showcaseCharX, floatIconX, floatIconY;
        if (geo.cameraOnBottom && geo.cameraOnRight) {
            stopX = w * 0.34f;
            showcaseCharX = w * 0.32f;
            floatIconX = w * 0.65f;
            floatIconY = Math.min(floorY - 325f * scale, geo.cutoutTop - 145f * scale);
        } else if (geo.cameraOnBottom) {
            stopX = w * 0.76f;
            showcaseCharX = w * 0.78f;
            floatIconX = w * 0.40f;
            floatIconY = Math.min(floorY - 325f * scale, geo.cutoutTop - 145f * scale);
        } else {
            stopX = fromRight ? (w * 0.38f) : (w * 0.62f);
            showcaseCharX = fromRight ? (w * 0.34f) : (w * 0.66f);
            floatIconX = fromRight ? (w * 0.64f) : (w * 0.39f);
            floatIconY = floorY - 325f * scale;
        }

        drawFloorReflection(canvas, floorY, w, h, accent, env4(frame, 0f, 18f, 240f, 263f) * bright);
        canvas.save();
        clipOutDualCameras(canvas, geo, geo.lensRadius * 1.12f - 2f * scale);

        if (frame < 58f) {
            // PHASE 1: 快进抱真实 App 图标狂奔（mini_12/13/14 + 真前爪压在图标左下角！）
            float runT = easeOutCubic(clamp01(frame / 56f));
            float footX = lerp(startX, stopX - dir * 24f * scale, runT);
            float stepPhase = (frame / 15f) * (float) (Math.PI * 2.0);
            float bounce = Math.abs((float) Math.sin(stepPhase));
            float footY = floorY - bounce * 26f * scale;
            float sq = 1f + (0.5f - bounce) * 0.11f;
            float rot = dir * lerp(5.2f, -1.0f, clamp01((frame - 44f) / 13f));

            float speedA = env4(frame, 2f, 16f, 44f, 57f) * 0.72f * bright;
            drawSpeedLines(canvas, footX - dir * 155f * scale, footY - 210f * scale, -dir,
                    speedA, accent, frame / 18f, scale);

            for (float trig : new float[]{12f, 26f, 40f}) {
                float dp = (frame - trig) / 18f;
                if (dp > 0f && dp < 1f) {
                    float dx = lerp(startX, stopX - dir * 24f * scale, easeOutCubic(clamp01(trig / 56f)));
                    drawDustPuff(canvas, dx - dir * 32f * scale, floorY - 4f * scale, dp, -dir, accent, scale, bright);
                }
            }

            drawFloorShadow(canvas, footX, floorY, 130f * scale, floorY - footY, accent, bright);

            int cIdx = ((int) (frame / 5f)) % 3;
            String bgKey = (cIdx == 0) ? "mini_12_bg" : (cIdx == 1 ? "mini_13_bg" : "mini_14_bg");
            String fgKey = (cIdx == 0) ? "mini_12_fg" : (cIdx == 1 ? "mini_13_fg" : "mini_14_fg");
            IconAnchor baseAnc = (cIdx == 0) ? a.carry12Anchor : (cIdx == 1 ? a.carry13Anchor : a.carry14Anchor);
            float jiggleY = (float) Math.sin(stepPhase - 0.6f) * 6f;
            float tiltDeg = baseAnc.rotDeg + (float) Math.sin(stepPhase) * 3.5f;
            IconAnchor dynAnc = new IconAnchor(baseAnc.cx, baseAnc.cy + jiggleY, baseAnc.size, tiltDeg);

            drawMiniFootSprite(canvas, a.get(bgKey), footX, footY, charScale, sq, rot, fromRight, bright,
                    appIcon, dynAnc, a.get(fgKey), accent, showIcon);
        } else if (frame < 126f) {
            // PHASE 2: 急刹滑步压扁回弹 + 双手抱紧真实 App 图标眯眼甜笑（mini_16）
            float fl = frame - 58f;
            float slideT = easeOutQuad(clamp01(fl / 14f));
            float footX = lerp(stopX - dir * 24f * scale, stopX, slideT);
            float brakeS = springEval(fl, 9f, 210f, 0.70f);
            float sq, rot;
            if (fl < 18f) {
                sq = 1f + (1f - brakeS) * 0.16f;
                rot = -dir * lerp(6.2f, 0f, clamp01(fl / 16f));
            } else {
                float swayP = (fl - 18f) / 22f;
                rot = (float) Math.sin(swayP * Math.PI) * 2.5f;
                sq = 1f + (float) Math.sin(swayP * Math.PI * 2f) * 0.028f;
            }

            if (fl < 24f) {
                drawDustPuff(canvas, footX + dir * 56f * scale, floorY - 4f * scale, fl / 24f, dir, accent, scale, bright);
            }
            if (showIcon && fl >= 6f && fl <= 40f) {
                drawPulseRing(canvas, footX, floorY - 150f * scale, (fl - 6f) / 34f, accent, 210f * scale, bright);
            }

            drawFloorShadow(canvas, footX, floorY, 136f * scale, 0f, accent, bright);

            float iconPulse = a.hug16Anchor.size + (float) Math.sin(fl * 0.14f) * 5f;
            IconAnchor dynHug = new IconAnchor(a.hug16Anchor.cx, a.hug16Anchor.cy, iconPulse, 0f);
            drawMiniFootSprite(canvas, a.get("mini_16_bg"), footX, floorY, charScale, sq, rot, false, bright,
                    appIcon, dynHug, a.get("mini_16_fg"), accent, showIcon);

            drawOrbitStars(canvas, footX, floorY - 265f * scale, 165f * scale, fl, accent,
                    env4(fl, 6f, 18f, 56f, 68f) * bright);
        } else if (frame < 204f) {
            // PHASE 3: 弹起挥手（mini_06）→ 单手直指高亮悬浮图标（mini_15）
            float fl = frame - 126f;
            boolean pointing = frame >= 166f;
            float subF = pointing ? (frame - 166f) : fl;
            float hop = (subF < 14f) ? (float) Math.sin((subF / 14f) * Math.PI) * (pointing ? 34f : 58f) * scale : 0f;
            float footY = floorY - hop;

            float sq;
            if (subF < 4f) {
                sq = 1f + (1f - subF / 4f) * 0.12f;
            } else if (subF < 14f) {
                sq = 0.91f;
            } else if (subF < 26f) {
                sq = 1f + (1f - springEval(subF - 14f, 10f, 240f, 0.65f)) * 0.13f;
            } else {
                sq = 1f + (float) Math.sin((subF - 26f) * 0.13f) * 0.025f;
            }
            float rot = (float) Math.sin(fl * 0.10f) * 1.6f;
            float footX = lerp(stopX, showcaseCharX, easeOutQuad(clamp01(fl / 16f)));

            drawFloorShadow(canvas, footX, floorY, 130f * scale, hop, accent, bright);

            // mini_15 默认朝左指，如果图标在右侧（fromRight=true）就水平镜像朝右指！
            String key = pointing ? "mini_15" : "mini_06";
            drawMiniFootSprite(canvas, a.get(key), footX, footY, charScale, sq, rot, fromRight, bright,
                    null, null, null, accent, false);

            if (showIcon) {
                float popS = springEval(fl, 11f, 170f, 0.75f);
                float ix = lerp(stopX, floatIconX, popS);
                float iy = lerp(floorY - 150f * scale, floatIconY, popS) + (float) Math.sin(fl * 0.11f) * 10f * scale;
                float isz = lerp(112f, 188f, popS) * scale;
                if (fl < 32f) {
                    drawPulseRing(canvas, ix, iy, fl / 32f, accent, 230f * scale, bright);
                }
                if (pointing && subF < 30f) {
                    drawPulseRing(canvas, ix, iy, subF / 30f, accent, 210f * scale, bright);
                }
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, isz,
                        (float) Math.sin(fl * 0.09f) * 3.5f, 0.9f, bright);
                drawOrbitStars(canvas, ix, iy, 125f * scale, fl, accent, bright);
            }
        } else {
            // PHASE 4: 偏慢从容小跑退场（mini_03/04/05）
            float fl = frame - 204f;
            if (fl < 10f) {
                float crouch = (float) Math.sin((fl / 10f) * Math.PI);
                drawFloorShadow(canvas, showcaseCharX, floorY, 130f * scale, 0f, accent, bright);
                drawMiniFootSprite(canvas, a.get("mini_06"), showcaseCharX, floorY, charScale,
                        1f + crouch * 0.13f, 0f, fromRight, bright, null, null, null, accent, false);
                if (showIcon) {
                    float shrink = fl / 10f;
                    float ix = lerp(floatIconX, showcaseCharX, shrink);
                    float iy = lerp(floatIconY, floorY - 220f * scale, shrink);
                    drawRealAppIcon(canvas, appIcon, accent, ix, iy,
                            lerp(188f, 34f, shrink) * scale, shrink * 28f, 0.6f, (1f - shrink) * bright);
                }
            } else {
                float runF = fl - 10f;
                float rt = easeInOutSin(clamp01(runF / 50f));
                float footX = lerp(showcaseCharX, startX, rt);
                float stepPhase = (runF / 18f) * (float) (Math.PI * 2.0);
                float bounce = Math.abs((float) Math.sin(stepPhase));
                float footY = floorY - bounce * 20f * scale;
                float sq = 1f + (0.5f - bounce) * 0.09f;
                float rot = -dir * 3.5f;
                // 跑回原出场边界（如果从左来就翻转面朝左跑；如果从右来就面朝右跑）
                boolean flipBack = !fromRight;

                drawFloorShadow(canvas, footX, floorY, 122f * scale, floorY - footY, accent, bright);
                for (float trig : new float[]{4f, 20f, 36f}) {
                    float dp = (runF - trig) / 18f;
                    if (dp > 0f && dp < 1f) {
                        float dx = lerp(showcaseCharX, startX, easeInOutSin(clamp01(trig / 50f)));
                        drawDustPuff(canvas, dx + dir * 35f * scale, floorY - 4f * scale, dp, dir, accent, scale, bright);
                    }
                }
                int rIdx = ((int) (runF / 6f)) % 3;
                String rk = (rIdx == 0) ? "mini_03" : (rIdx == 1 ? "mini_04" : "mini_05");
                drawMiniFootSprite(canvas, a.get(rk), footX, footY, charScale, sq, rot, flipBack, bright,
                        null, null, null, accent, false);
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // 动作 6：CAT_POUNCE（4× AI 超清 544×592 · 镜头光环弹射图标 + 小猫残影飞扑落地抱紧）
    // =========================================================================
    private void drawCatPounce(
            Canvas canvas, ChoreoAssets a, CameraGeometry geo,
            int w, int h, float scale, float t,
            int accent, Bitmap appIcon, boolean showIcon, float bright) {
        float frame = t * 264f;
        float floorY = h - 38f * scale;
        float charScale = 0.78f * scale;
        float bezelR = geo.lensRadius * 1.12f;
        // 当双摄在右侧（右下/右上）时水平镜像向左飞扑；当双摄在左下时也从右侧开阔区蓄力起跳，彻底避开镜头！
        boolean mirror = geo.cameraOnRight || geo.cameraOnBottom;
        float dir = mirror ? -1f : 1f;
        float enterX, launchX, landX, exitX, catchX, catchY, showcaseIconX, showcaseIconY;
        float camAnchorX, camAnchorY, camEmitDx, camEmitDy;

        if (!geo.cameraOnRight && !geo.cameraOnBottom) {
            // 左上双摄（默认）
            enterX = -145f * scale;
            launchX = w * 0.23f;
            landX = w * 0.675f;
            exitX = w + 215f * scale;
            catchX = w * 0.63f;
            catchY = floorY - 312f * scale;
            showcaseIconX = w * 0.42f;
            showcaseIconY = floorY - 332f * scale;
            camAnchorX = geo.cx2; camAnchorY = geo.cy2;
            camEmitDx = bezelR * 0.75f; camEmitDy = bezelR * 0.50f;
        } else if (geo.cameraOnRight && !geo.cameraOnBottom) {
            // 右上双摄（横屏 270°）：镜像向左飞扑
            enterX = w + 145f * scale;
            launchX = w * 0.77f;
            landX = w * 0.325f;
            exitX = -215f * scale;
            catchX = w * 0.37f;
            catchY = floorY - 312f * scale;
            showcaseIconX = w * 0.58f;
            showcaseIconY = floorY - 332f * scale;
            camAnchorX = geo.cx1; camAnchorY = geo.cy1;
            camEmitDx = -bezelR * 0.75f; camEmitDy = bezelR * 0.50f;
        } else if (geo.cameraOnRight) {
            // 右下双摄（倒立 180°）：在左侧开阔区飞扑，图标从上镜向左上弹射并展示在镜头上方
            enterX = w * 0.72f;
            launchX = w * 0.56f;
            landX = w * 0.28f;
            exitX = -215f * scale;
            catchX = w * 0.34f;
            catchY = Math.min(floorY - 312f * scale, geo.cutoutTop - 110f * scale);
            showcaseIconX = w * 0.64f;
            showcaseIconY = Math.min(floorY - 360f * scale, geo.cutoutTop - 140f * scale);
            camAnchorX = geo.cx1; camAnchorY = geo.cy1;
            camEmitDx = -bezelR * 0.75f; camEmitDy = -bezelR * 0.45f;
        } else {
            // 左下双摄（横屏 90°）：从右侧开阔底边进场向左微扑并退出右侧，图标展示在左下镜头正上方
            enterX = w + 145f * scale;
            launchX = w * 0.88f;
            landX = w * 0.72f;
            exitX = w + 215f * scale;
            catchX = w * 0.68f;
            catchY = Math.min(floorY - 312f * scale, geo.cutoutTop - 110f * scale);
            showcaseIconX = w * 0.40f;
            showcaseIconY = Math.min(floorY - 340f * scale, geo.cutoutTop - 140f * scale);
            camAnchorX = geo.cx2; camAnchorY = geo.cy2;
            camEmitDx = bezelR * 0.75f; camEmitDy = -bezelR * 0.45f;
        }

        drawFloorReflection(canvas, floorY, w, h, accent, env4(frame, 0f, 16f, 240f, 263f) * bright);
        canvas.save();
        clipOutDualCameras(canvas, geo, bezelR - 2f * scale);

        // 镜头弧光弹射涟漪
        if (showIcon && frame >= 2f && frame <= 32f) {
            drawPulseRing(canvas, camAnchorX + camEmitDx * 1.08f, camAnchorY + camEmitDy * 1.10f,
                    (frame - 2f) / 30f, accent, 105f * scale, bright);
        }

        // 独立弹射/展示中的 App 图标
        boolean drawFloatIcon = false;
        float floatIX = catchX, floatIY = catchY, floatISz = 152f * scale, floatIRot = 0f, floatIA = bright;
        if (showIcon && frame < 67f) {
            drawFloatIcon = true;
            float lt = easeOutCubic(clamp01((frame - 2f) / 32f));
            float sx = camAnchorX + camEmitDx;
            float sy = camAnchorY + camEmitDy;
            floatIX = lerp(sx, catchX, lt);
            floatIY = lerp(sy, catchY, lt) - (float) Math.sin(lt * Math.PI) * 190f * scale
                    + (frame > 34f ? (float) Math.sin((frame - 34f) * 0.22f) * 12f * scale : 0f);
            floatISz = lerp(34f, 152f, clamp01((frame - 2f) / 22f)) * scale;
            if (frame > 62f) {
                floatISz = lerp(152f, 124f, (frame - 62f) / 4f) * scale;
            }
            floatIRot = lerp(-26f * dir, 4.5f * dir, lt) + (frame > 34f ? (float) Math.sin((frame - 34f) * 0.18f) * 4.5f : 0f);
            floatIA = clamp01(frame / 8f) * bright;
        } else if (showIcon && frame >= 154f && frame < 236f) {
            drawFloatIcon = true;
            float fs = frame - 154f;
            float popS = springEval(fs, 11f, 175f, 0.75f);
            float exitFade = 1f - clamp01((frame - 216f) / 18f);
            floatIX = lerp(landX + dir * 20f * scale, showcaseIconX, popS);
            floatIY = lerp(floorY - 155f * scale, showcaseIconY, popS)
                    + (float) Math.sin(fs * 0.11f) * 10f * scale;
            floatISz = lerp(110f, 188f, popS) * scale * (0.35f + 0.65f * exitFade);
            floatIRot = (float) Math.sin(fs * 0.09f) * 3.5f;
            floatIA = exitFade * bright;
        }

        if (frame < 44f) {
            // PHASE 1: 滑出并四爪伏地深度蓄力（mini_17）
            float enterT = easeOutBack(clamp01((frame - 4f) / 20f));
            float footX = lerp(enterX, launchX, enterT);
            float charge = easeInOutQuad(clamp01((frame - 24f) / 19f));
            float sq = 1f + charge * 0.18f;
            float shake = (frame >= 30f) ? (float) Math.sin(frame * 1.9f) * 3.5f * charge * scale : 0f;

            drawFloorShadow(canvas, footX + shake, floorY, 138f * scale, 0f, accent, bright);
            if (frame >= 26f) {
                float sp = (frame - 26f) / 18f;
                drawStar(canvas, footX + dir * 95f * scale, floorY - 220f * scale - sp * 20f * scale,
                        20f * (float) Math.sin(sp * Math.PI) * scale, 0xFFFFF5B8, bright, sp * 70f);
                drawStar(canvas, footX + dir * 130f * scale, floorY - 175f * scale,
                        14f * (float) Math.sin(sp * Math.PI) * scale, blendWhite(accent, 0.45f), bright, -sp * 58f);
            }
            drawMiniFootSprite(canvas, a.get("mini_17"), footX + shake, floorY, charScale,
                    sq, -1.8f * dir * charge, mirror, bright, null, null, null, accent, false);
        } else if (frame < 78f) {
            // PHASE 2: 腾空飞扑（mini_18）+ 3 道半透明残影 + 速度线 + 半空精准扑住图标！
            float fl = frame - 44f;
            float lt = fl / 34f;
            float[] pos = leapArc(lt, launchX, floorY, landX, floorY, 390f * scale);

            if (fl < 22f) {
                drawDustPuff(canvas, launchX - dir * 35f * scale, floorY - 4f * scale, fl / 22f, -dir, accent, scale, bright);
            }
            drawSpeedLines(canvas, pos[0] - dir * 165f * scale, pos[1] - 165f * scale, -dir,
                    0.78f * (float) Math.sin(lt * Math.PI) * bright, accent, fl / 14f, scale);

            for (int lag : new int[]{6, 4, 2}) {
                if (fl >= lag) {
                    float[] gp = leapArc(Math.max(0f, (fl - lag) / 34f), launchX, floorY, landX, floorY, 390f * scale);
                    float gRot = clamp(gp[2] * 0.55f, -24f, 18f);
                    drawMiniFootSprite(canvas, a.get("mini_18"), gp[0], gp[1], charScale,
                            0.90f, gRot, mirror, (0.22f - lag * 0.025f) * bright, null, null, null, accent, false);
                }
            }

            drawFloorShadow(canvas, pos[0], floorY, 130f * scale, floorY - pos[1], accent, bright);
            float rot = clamp(pos[2] * 0.55f, -24f, 18f);
            float stretch = 0.88f + Math.abs(lt - 0.5f) * 0.14f;
            drawMiniFootSprite(canvas, a.get("mini_18"), pos[0], pos[1], charScale,
                    stretch, rot, mirror, bright, null, null, null, accent, false);

            if (showIcon && frame >= 67f) {
                drawRealAppIcon(canvas, appIcon, accent, pos[0] + dir * 204f * scale, pos[1] - 96f * scale,
                        108f * scale, rot + 7f * dir, 0.95f, bright);
                drawPulseRing(canvas, pos[0] + dir * 200f * scale, pos[1] - 96f * scale,
                        Math.min(0.99f, (frame - 67f) / 18f), accent, 210f * scale, bright);
            }
        } else if (frame < 98f) {
            // PHASE 3: 实体底边框落地缓冲滑行（mini_19 + 双向尘烟 + 图标护在前爪正前方不挡脸）
            float fl = frame - 78f;
            float slideT = easeOutQuad(clamp01(fl / 14f));
            float footX = landX + dir * 32f * scale * slideT;
            float landS = springEval(fl, 9f, 220f, 0.68f);
            float sq = 1f + (1f - landS) * 0.18f;

            float dp = fl / 20f;
            if (dp > 0f && dp < 1f) {
                drawDustPuff(canvas, footX - 75f * scale, floorY - 4f * scale, dp, -1f, accent, scale, bright);
                drawDustPuff(canvas, footX + 75f * scale, floorY - 4f * scale, dp, 1f, accent, scale, bright);
            }
            drawFloorShadow(canvas, footX, floorY, 150f * scale, 0f, accent, bright);
            drawMiniFootSprite(canvas, a.get("mini_19"), footX, floorY, charScale, sq, 0f, mirror, bright,
                    null, null, null, accent, false);
            if (showIcon) {
                drawRealAppIcon(canvas, appIcon, accent,
                        footX + dir * 166f * scale, floorY - 62f * scale + (1f - landS) * 14f * scale,
                        106f * scale, 6f * dir * (1f - landS), 0.85f, bright);
            }
        } else if (frame < 154f) {
            // PHASE 4: 弹起双手抱牢图标闭眼满足笑（mini_16）
            float fl = frame - 98f;
            float footX = landX + dir * 32f * scale;
            float hop = (fl < 12f) ? (float) Math.sin((fl / 12f) * Math.PI) * 34f * scale : 0f;
            float sway = (fl >= 12f) ? (float) Math.sin((fl - 12f) * 0.14f) * 2.6f : 0f;
            float sq = (fl < 12f) ? 0.94f : 1f + (float) Math.sin((fl - 12f) * 0.24f) * 0.03f;

            if (showIcon && fl < 32f) {
                drawPulseRing(canvas, footX, floorY - 155f * scale, fl / 32f, accent, 215f * scale, bright);
            }
            drawFloorShadow(canvas, footX, floorY, 136f * scale, hop, accent, bright);
            IconAnchor dynHug = new IconAnchor(a.hug16Anchor.cx, a.hug16Anchor.cy,
                    a.hug16Anchor.size + (float) Math.sin(fl * 0.16f) * 5f, 0f);
            drawMiniFootSprite(canvas, a.get("mini_16_bg"), footX, floorY - hop, charScale, sq, sway, false, bright,
                    appIcon, dynHug, a.get("mini_16_fg"), accent, showIcon);
            drawOrbitStars(canvas, footX, floorY - 265f * scale, 160f * scale, fl, accent, bright);
        } else if (frame < 210f) {
            // PHASE 5: 开心招手（mini_06），图标悬浮前方清晰展示
            float fl = frame - 154f;
            float footX = landX + dir * 32f * scale;
            float hop = (fl < 14f) ? (float) Math.sin((fl / 14f) * Math.PI) * 50f * scale : 0f;
            float sq = (fl < 14f) ? 0.92f : 1f + (float) Math.sin((fl - 14f) * 0.16f) * 0.028f;

            if (showIcon && fl < 30f) {
                drawPulseRing(canvas, showcaseIconX, showcaseIconY, fl / 30f, accent, 230f * scale, bright);
            }
            drawFloorShadow(canvas, footX, floorY, 134f * scale, hop, accent, bright);
            drawMiniFootSprite(canvas, a.get("mini_06"), footX, floorY - hop, charScale,
                    sq, (float) Math.sin(fl * 0.12f) * 1.8f, mirror, bright, null, null, null, accent, false);
            if (showIcon) {
                drawOrbitStars(canvas, showcaseIconX, showcaseIconY, 122f * scale, fl, accent, bright);
            }
        } else {
            // PHASE 6: 短蓄力（mini_17）→ 舒展猫跳跃出开阔侧边框消失（mini_18）
            float fl = frame - 210f;
            float startX = landX + dir * 32f * scale;
            boolean exitFlip = exitX < startX;
            float exitDir = exitFlip ? -1f : 1f;
            if (fl < 16f) {
                float charge = clamp01(fl / 15f);
                drawFloorShadow(canvas, startX, floorY, 136f * scale, 0f, accent, bright);
                drawMiniFootSprite(canvas, a.get("mini_17"), startX, floorY, charScale,
                        1f + charge * 0.15f, 0f, exitFlip, bright, null, null, null, accent, false);
            } else {
                float lf = fl - 16f;
                float lt = easeInOutSin(clamp01(lf / 38f));
                float[] pos = leapArc(lt, startX, floorY, exitX, floorY - 80f * scale, 240f * scale);
                if (lf < 18f) {
                    drawDustPuff(canvas, startX - exitDir * 30f * scale, floorY - 4f * scale, lf / 18f, -exitDir, accent, scale, bright);
                }
                drawFloorShadow(canvas, pos[0], floorY, 120f * scale, Math.max(0f, floorY - pos[1]), accent, bright);
                drawMiniFootSprite(canvas, a.get("mini_18"), pos[0], pos[1], charScale,
                        0.92f, clamp(pos[2] * 0.50f, -20f, 14f), exitFlip, bright, null, null, null, accent, false);
            }
        }

        if (drawFloatIcon && floatIA > 0.01f) {
            drawRealAppIcon(canvas, appIcon, accent, floatIX, floatIY, floatISz, floatIRot, 0.85f, floatIA);
        }
        canvas.restore();
    }

    // =========================================================================
    // 动作 7：HD_SIDE_SIGNATURE（640px 超清 · 开阔侧边探头 + 角色专属招牌立绘送图标，严格 4 方位双摄避让）
    // =========================================================================
    private void drawHdSideSignature(
            Canvas canvas, ChoreoAssets a, CameraGeometry geo,
            int w, int h, float scale, float t,
            int accent, Bitmap appIcon, boolean showIcon, float bright) {
        float frame = t * 264f;
        float hdScale = 0.90f * scale;
        boolean useLeftEdge = geo.cameraOnRight;
        float sideDir = useLeftEdge ? 1f : -1f;
        float peekY = geo.cameraOnBottom ? (h * 0.44f) : (h * 0.58f);
        float showCx = useLeftEdge ? (w * 0.36f) : (w * 0.64f);
        float showBottomY = geo.cameraOnBottom ? (h * 0.82f) : (h * 0.88f);
        float iconYBase = geo.cameraOnBottom
                ? Math.min(showBottomY - 320f * scale, geo.cutoutTop - 135f * scale)
                : (showBottomY - 335f * scale);

        canvas.save();
        clipOutDualCameras(canvas, geo, geo.lensRadius * 1.12f - 2f * scale);

        if (frame < 46f) {
            float s1 = springEval(Math.max(0f, frame - 2f), 12f, 155f, 0.8f);
            if (frame < 24f) {
                if (useLeftEdge) {
                    float leftX = -lerp(210f * scale, 26f * scale, s1);
                    drawEdgeAlignedSprite(canvas, a.get("edge_left"), leftX, peekY,
                            0.86f * scale, 1f, lerp(-7f, 2.5f, s1), false, bright);
                } else {
                    float rightX = w + lerp(210f * scale, 26f * scale, s1);
                    drawRightEdgeSprite(canvas, a.get("edge_right"), rightX, peekY,
                            0.86f * scale, 1f, lerp(7f, -2.5f, s1), bright);
                }
            } else {
                float s2 = springEval(frame - 24f, 11f, 190f, 0.72f);
                if (useLeftEdge) {
                    float leftX = -lerp(32f * scale, 8f * scale, s2);
                    drawEdgeAlignedSprite(canvas, a.get("edge_left_peek"), leftX, peekY,
                            0.88f * scale, 1f + (1f - s2) * 0.08f, lerp(1.5f, 4.5f, s2), false, bright);
                } else {
                    float rightX = w + lerp(32f * scale, 8f * scale, s2);
                    drawRightEdgeSprite(canvas, a.get("edge_right_peek"), rightX, peekY,
                            0.88f * scale, 1f + (1f - s2) * 0.08f, lerp(-1.5f, -4.5f, s2), bright);
                }
            }
            if (frame >= 10f && frame <= 40f) {
                float rimX = useLeftEdge ? (12f * scale) : (w - 12f * scale);
                drawPulseRing(canvas, rimX, peekY - 30f * scale, (frame - 10f) / 30f, accent, 100f * scale, bright);
            }
        } else if (frame < 154f) {
            float fl = frame - 46f;
            float hopS = springEval(fl, 11f, 155f, 0.78f);
            float startCx = useLeftEdge ? (105f * scale) : (w - 105f * scale);
            float cx = lerp(startCx, showCx, hopS);
            float hop = (fl < 18f) ? (float) Math.sin(clamp01(fl / 18f) * Math.PI) * 54f * scale : 0f;
            float sq = (fl < 18f) ? 0.93f : 1f + (float) Math.sin((fl - 18f) * 0.11f) * 0.025f;
            float sway = (float) Math.sin(fl * 0.09f) * 2.2f;

            drawSoftAura(canvas, cx, showBottomY - 290f * scale, 355f * scale, accent, 0.24f * hopS * bright);
            Bitmap sig = a.get("signature");
            if (sig == null) sig = a.get("happy");
            drawBottomCenteredSprite(canvas, sig, cx, showBottomY - hop, hdScale,
                    sq, sway, false, bright, null, null, null, accent, false);

            if (showIcon) {
                float popS = springEval(Math.max(0f, fl - 8f), 11f, 175f, 0.72f);
                float ix = clamp(cx + sideDir * lerp(55f, 265f, popS) * scale, 130f * scale, w - 130f * scale);
                float iy = iconYBase + (float) Math.sin(fl * 0.11f - 0.8f) * 12f * scale;
                float isz = lerp(42f, 180f, popS) * scale;
                for (float trig : new float[]{12f, 54f}) {
                    float rp = (fl - trig) / 34f;
                    if (rp > 0f && rp < 1f) {
                        drawPulseRing(canvas, ix, iy, rp, accent, 220f * scale, bright);
                    }
                }
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, isz,
                        (float) Math.sin(fl * 0.09f) * 4.5f, 0.92f, bright);
                drawOrbitStars(canvas, ix, iy, 124f * scale, fl, accent, bright * popS);
            }
        } else if (frame < 210f) {
            float fl = frame - 154f;
            float hop = (float) Math.sin(clamp01(fl / 14f) * Math.PI) * 38f * scale;
            float sq = (fl < 14f) ? 0.93f : 1f + (float) Math.sin((fl - 14f) * 0.14f) * 0.025f;
            Bitmap sig2 = a.get("signature2");
            if (sig2 == null) sig2 = a.get("happy");

            drawSoftAura(canvas, showCx, showBottomY - 290f * scale, 340f * scale, accent, 0.22f * bright);
            drawBottomCenteredSprite(canvas, sig2, showCx, showBottomY - hop, hdScale,
                    sq, (float) Math.sin(fl * 0.10f) * 2f, false, bright, null, null, null, accent, false);

            if (showIcon) {
                float ix = clamp(showCx + sideDir * 265f * scale, 130f * scale, w - 130f * scale);
                float iy = iconYBase + (float) Math.sin(fl * 0.11f) * 10f * scale;
                if (fl < 28f) {
                    drawPulseRing(canvas, ix, iy, fl / 28f, accent, 215f * scale, bright);
                }
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, 182f * scale,
                        (float) Math.sin(fl * 0.09f) * 4.5f, 0.92f, bright);
                drawOrbitStars(canvas, ix, iy, 126f * scale, fl + 90f, accent, bright);
            }
        } else {
            float fl = frame - 210f;
            float slideT = easeInOutCubic(clamp01((fl - 10f) / 42f));
            float exitX = useLeftEdge ? (-250f * scale) : (w + 250f * scale);
            float cx = lerp(showCx, exitX, slideT);
            float alpha = (1f - clamp01((fl - 40f) / 14f)) * bright;

            drawBottomCenteredSprite(canvas, a.get("bye"), cx, showBottomY, hdScale,
                    1f, -sideDir * 3f * slideT, useLeftEdge, alpha, null, null, null, accent, false);

            if (showIcon) {
                float fade = 1f - clamp01(fl / 22f);
                if (fade > 0.01f) {
                    float ix = lerp(clamp(showCx + sideDir * 265f * scale, 130f * scale, w - 130f * scale),
                            showCx + sideDir * 40f * scale, 1f - fade);
                    drawRealAppIcon(canvas, appIcon, accent, ix, iconYBase,
                            182f * scale * (0.25f + 0.75f * fade), (1f - fade) * 25f, 0.6f, fade * bright);
                }
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // 动作 8：HD_SWIM_GLIDE（DeepSeek 专属 · 开阔侧边鲸鱼娘半空游曳吐泡送图标）
    // =========================================================================
    private void drawHdSwimGlide(
            Canvas canvas, ChoreoAssets a, CameraGeometry geo,
            int w, int h, float scale, float t,
            int accent, Bitmap appIcon, boolean showIcon, float bright) {
        float frame = t * 264f;
        float hdScale = 0.90f * scale;
        boolean useLeftEdge = geo.cameraOnRight;
        float sideDir = useLeftEdge ? 1f : -1f;
        float peekY = geo.cameraOnBottom ? (h * 0.44f) : (h * 0.58f);
        float showCx = useLeftEdge ? (w * 0.37f) : (w * 0.63f);
        float showCy = geo.cameraOnBottom ? (h * 0.48f) : (h * 0.59f);
        float iconYBase = geo.cameraOnBottom
                ? Math.min(showCy - 45f * scale, geo.cutoutTop - 135f * scale)
                : (showCy - 45f * scale);

        canvas.save();
        clipOutDualCameras(canvas, geo, geo.lensRadius * 1.12f - 2f * scale);

        if (frame < 46f) {
            float s1 = springEval(Math.max(0f, frame - 2f), 12f, 155f, 0.8f);
            if (frame < 24f) {
                if (useLeftEdge) {
                    drawEdgeAlignedSprite(canvas, a.get("edge_left"), -lerp(210f * scale, 26f * scale, s1), peekY,
                            0.86f * scale, 1f, lerp(-7f, 2.5f, s1), false, bright);
                } else {
                    drawRightEdgeSprite(canvas, a.get("edge_right"), w + lerp(210f * scale, 26f * scale, s1), peekY,
                            0.86f * scale, 1f, lerp(7f, -2.5f, s1), bright);
                }
            } else {
                float s2 = springEval(frame - 24f, 11f, 190f, 0.72f);
                if (useLeftEdge) {
                    drawEdgeAlignedSprite(canvas, a.get("edge_left_peek"), -lerp(32f * scale, 8f * scale, s2), peekY,
                            0.88f * scale, 1f + (1f - s2) * 0.08f, lerp(1.5f, 4.5f, s2), false, bright);
                } else {
                    drawRightEdgeSprite(canvas, a.get("edge_right_peek"), w + lerp(32f * scale, 8f * scale, s2), peekY,
                            0.88f * scale, 1f + (1f - s2) * 0.08f, lerp(-1.5f, -4.5f, s2), bright);
                }
            }
        } else if (frame < 154f) {
            float fl = frame - 46f;
            float glideS = springEval(fl, 13f, 115f, 0.9f);
            float startCx = useLeftEdge ? (110f * scale) : (w - 110f * scale);
            float cx = lerp(startCx, showCx, glideS);
            float swimY = (float) Math.sin(fl * 0.11f) * 28f * scale;
            float cy = lerp(peekY + 30f * scale, showCy, glideS) + swimY;
            float tilt = (float) Math.cos(fl * 0.11f) * 6.5f + lerp(sideDir * 10f, 0f, glideS);

            drawSoftAura(canvas, cx, cy, 360f * scale, accent, 0.24f * glideS * bright);

            // 鲸鱼游曳气泡拖尾
            for (int i = 0; i < 5; i++) {
                float p = ((fl * 0.028f) + i * 0.2f) % 1f;
                float bx = cx - sideDir * (100f + p * 190f) * scale;
                float by = cy + (float) Math.sin(p * 6f + i * 1.4f) * 50f * scale - p * 95f * scale;
                float br = (10f + (i % 3) * 5f) * (1f - p * 0.4f) * scale;
                strokePaint.setColor(withAlpha(blendWhite(accent, 0.55f), (1f - p) * 0.78f * bright));
                strokePaint.setStrokeWidth(2.6f * scale);
                canvas.drawCircle(bx, by, br, strokePaint);
            }

            drawCenteredSprite(canvas, a.get("swim"), cx, cy, hdScale,
                    1f + (float) Math.sin(fl * 0.12f) * 0.03f, tilt, useLeftEdge, bright);

            if (showIcon) {
                float popS = springEval(Math.max(0f, fl - 8f), 11f, 175f, 0.72f);
                float ix = clamp(cx + sideDir * lerp(60f, 255f, popS) * scale, 130f * scale, w - 130f * scale);
                float iy = iconYBase + (float) Math.sin(fl * 0.11f - 0.8f) * 14f * scale;
                float isz = lerp(42f, 178f, popS) * scale;
                for (float trig : new float[]{14f, 56f}) {
                    float rp = (fl - trig) / 34f;
                    if (rp > 0f && rp < 1f) {
                        drawPulseRing(canvas, ix, iy, rp, accent, 220f * scale, bright);
                    }
                }
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, isz,
                        (float) Math.sin(fl * 0.09f) * 5f, 0.9f, bright);
                drawOrbitStars(canvas, ix, iy, 122f * scale, fl, accent, bright * popS);
            }
        } else if (frame < 210f) {
            float fl = frame - 154f;
            float hop = (float) Math.sin(clamp01(fl / 14f) * Math.PI) * 36f * scale;
            float bottomY = showCy + 285f * scale;
            float sq = (fl < 14f) ? 0.93f : 1f + (float) Math.sin((fl - 14f) * 0.14f) * 0.026f;
            Bitmap sp2 = a.get("greet_evening");
            if (sp2 == null) sp2 = a.get("happy");

            drawSoftAura(canvas, showCx, showCy, 340f * scale, accent, 0.22f * bright);
            drawBottomCenteredSprite(canvas, sp2, showCx, bottomY - hop, hdScale,
                    sq, (float) Math.sin(fl * 0.1f) * 2f, false, bright, null, null, null, accent, false);

            if (showIcon) {
                float ix = clamp(showCx + sideDir * 255f * scale, 130f * scale, w - 130f * scale);
                float iy = iconYBase + (float) Math.sin(fl * 0.11f) * 10f * scale;
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, 182f * scale,
                        (float) Math.sin(fl * 0.09f) * 4.5f, 0.92f, bright);
                drawOrbitStars(canvas, ix, iy, 126f * scale, fl + 90f, accent, bright);
            }
        } else {
            float fl = frame - 210f;
            float slideT = easeInOutCubic(clamp01((fl - 10f) / 42f));
            float exitX = useLeftEdge ? (-250f * scale) : (w + 250f * scale);
            float cx = lerp(showCx, exitX, slideT);
            float bottomY = showCy + 285f * scale - (float) Math.sin(fl * 0.12f) * 14f * scale;
            float alpha = (1f - clamp01((fl - 40f) / 14f)) * bright;
            drawBottomCenteredSprite(canvas, a.get("bye"), cx, bottomY, hdScale,
                    1f, -sideDir * 3f * slideT, useLeftEdge, alpha, null, null, null, accent, false);
            if (showIcon) {
                float fade = 1f - clamp01(fl / 22f);
                if (fade > 0.01f) {
                    float ix = lerp(clamp(showCx + sideDir * 255f * scale, 130f * scale, w - 130f * scale),
                            showCx + sideDir * 40f * scale, 1f - fade);
                    drawRealAppIcon(canvas, appIcon, accent, ix, iconYBase,
                            182f * scale * (0.25f + 0.75f * fade), (1f - fade) * 25f, 0.6f, fade * bright);
                }
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // 动作 9：HD_TOP_SWIM_DROP（DeepSeek 专属 · 顶边轻潜空降 + 甜笑献图标）
    // =========================================================================
    private void drawHdTopSwimDrop(
            Canvas canvas, ChoreoAssets a, CameraGeometry geo,
            int w, int h, float scale, float t,
            int accent, Bitmap appIcon, boolean showIcon, float bright) {
        float frame = t * 264f;
        float hdScale = 0.90f * scale;
        float dropCx = geo.cameraOnRight ? (w * 0.36f) : (geo.cameraOnBottom ? w * 0.74f : w * 0.68f);
        float iconSideDir = geo.cameraOnRight ? 1f : -1f;
        float landBottomY = geo.cameraOnBottom ? (h * 0.88f) : (h * 0.78f);
        float iconRestY = geo.cameraOnBottom
                ? Math.min(landBottomY - 285f * scale, geo.cutoutTop - 135f * scale)
                : (landBottomY - 285f * scale);

        canvas.save();
        clipOutDualCameras(canvas, geo, geo.lensRadius * 1.12f - 2f * scale);

        if (frame < 68f) {
            float dropT = easeOutCubic(clamp01(frame / 62f));
            float cy = lerp(-260f * scale, landBottomY - 310f * scale, dropT);
            float swayX = (float) Math.sin(dropT * Math.PI * 2.2f) * 44f * scale * (1f - dropT * 0.55f);
            float tilt = (float) Math.cos(dropT * Math.PI * 2.2f) * 7f * (1f - dropT * 0.5f);

            for (int i = 0; i < 5; i++) {
                float p = ((frame * 0.03f) + i * 0.2f) % 1f;
                float bx = dropCx + swayX + (float) Math.sin(i * 2.3f) * 105f * scale;
                float by = cy - (70f + p * 240f) * scale;
                strokePaint.setColor(withAlpha(blendWhite(accent, 0.55f), (1f - p) * 0.75f * bright));
                strokePaint.setStrokeWidth(2.6f * scale);
                canvas.drawCircle(bx, by, (10f + (i % 3) * 4f) * (1f - p * 0.4f) * scale, strokePaint);
            }

            drawCenteredSprite(canvas, a.get("swim"), dropCx + swayX, cy, hdScale,
                    0.96f + dropT * 0.04f, tilt, false, bright);

            if (showIcon) {
                float ix = clamp(dropCx + swayX + iconSideDir * lerp(90f, 260f, dropT) * scale, 130f * scale, w - 130f * scale);
                drawRealAppIcon(canvas, appIcon, accent, ix, cy + 30f * scale,
                        lerp(64f, 178f, dropT) * scale, tilt * 0.7f, 0.8f, bright);
            }
        } else if (frame < 154f) {
            float fl = frame - 68f;
            float landS = springEval(fl, 10f, 200f, 0.72f);
            float sq = (fl < 22f) ? 1f + (1f - landS) * 0.14f : 1f + (float) Math.sin(fl * 0.12f) * 0.025f;
            float sway = (float) Math.sin(fl * 0.10f) * 2.4f;
            Bitmap spr = (fl < 42f) ? a.get("pat") : a.get("hum");
            if (spr == null) spr = a.get("happy");

            drawSoftAura(canvas, dropCx, landBottomY - 300f * scale, 350f * scale, accent, 0.22f * bright);
            drawBottomCenteredSprite(canvas, spr, dropCx, landBottomY, hdScale,
                    sq, sway, false, bright, null, null, null, accent, false);

            if (showIcon) {
                float ix = clamp(dropCx + iconSideDir * 265f * scale, 130f * scale, w - 130f * scale);
                float iy = iconRestY + (float) Math.sin(fl * 0.11f) * 11f * scale;
                for (float trig : new float[]{4f, 44f}) {
                    float rp = (fl - trig) / 34f;
                    if (rp > 0f && rp < 1f) drawPulseRing(canvas, ix, iy, rp, accent, 225f * scale, bright);
                }
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, 184f * scale,
                        (float) Math.sin(fl * 0.09f) * 4.5f, 0.92f, bright);
                drawOrbitStars(canvas, ix, iy, 128f * scale, fl, accent, bright);
            }
        } else if (frame < 208f) {
            float fl = frame - 154f;
            float hop = (float) Math.sin(clamp01(fl / 14f) * Math.PI) * 46f * scale;
            float sq = (fl < 14f) ? 0.92f : 1f + (float) Math.sin((fl - 14f) * 0.16f) * 0.028f;
            drawBottomCenteredSprite(canvas, a.get("happy"), dropCx, landBottomY - hop, hdScale,
                    sq, (float) Math.sin(fl * 0.11f) * 2f, false, bright, null, null, null, accent, false);
            if (showIcon) {
                float ix = clamp(dropCx + iconSideDir * 265f * scale, 130f * scale, w - 130f * scale);
                float iy = iconRestY + (float) Math.sin((fl + 86f) * 0.11f) * 11f * scale;
                drawRealAppIcon(canvas, appIcon, accent, ix, iy, 184f * scale,
                        (float) Math.sin((fl + 86f) * 0.09f) * 4.5f, 0.92f, bright);
                drawOrbitStars(canvas, ix, iy, 128f * scale, fl + 86f, accent, bright);
            }
        } else {
            float fl = frame - 208f;
            float upT = easeInOutCubic(clamp01((fl - 12f) / 42f));
            float by = lerp(landBottomY, -120f * scale, upT);
            float alpha = (1f - clamp01((fl - 40f) / 14f)) * bright;
            drawBottomCenteredSprite(canvas, a.get("bye"), dropCx, by, hdScale * (1f - upT * 0.08f),
                    1f, (float) Math.sin(fl * 0.22f) * 2.2f, false, alpha, null, null, null, accent, false);
            if (showIcon) {
                float fade = 1f - clamp01(fl / 22f);
                if (fade > 0.01f) {
                    float ix = lerp(clamp(dropCx + iconSideDir * 265f * scale, 130f * scale, w - 130f * scale), dropCx, 1f - fade);
                    float iy = lerp(iconRestY, iconRestY - 135f * scale, 1f - fade);
                    drawRealAppIcon(canvas, appIcon, accent, ix, iy,
                            184f * scale * (0.25f + 0.75f * fade), (1f - fade) * 26f, 0.6f, fade * bright);
                }
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // 动作 10：MINI_HOP_CATCH（4× AI 超清 544×592 0.76x 降绘 · 迷你萌宠雀跃连跳接图标，严格 4 方位避让）
    // =========================================================================
    private void drawMiniHopCatch(
            Canvas canvas, ChoreoAssets a, CameraGeometry geo,
            int w, int h, float scale, float t,
            int accent, Bitmap appIcon, boolean showIcon, float bright) {
        float frame = t * 264f;
        float floorY = h - 38f * scale;
        float charScale = 0.76f * scale;
        float bezelR = geo.lensRadius * 1.12f;
        boolean mirror = geo.cameraOnRight || geo.cameraOnBottom;
        float dir = mirror ? -1f : 1f;
        float enterX, hopStartX, landX, exitX, catchX, catchY, showcaseIconX, showcaseIconY;
        float camAnchorX, camAnchorY, camEmitDx, camEmitDy;

        if (!geo.cameraOnRight && !geo.cameraOnBottom) {
            enterX = -150f * scale;
            hopStartX = w * 0.30f;
            landX = w * 0.66f;
            exitX = w + 185f * scale;
            catchX = w * 0.64f;
            catchY = floorY - 305f * scale;
            showcaseIconX = w * 0.40f;
            showcaseIconY = floorY - 330f * scale;
            camAnchorX = geo.cx2; camAnchorY = geo.cy2;
            camEmitDx = bezelR * 0.75f; camEmitDy = bezelR * 0.50f;
        } else if (geo.cameraOnRight && !geo.cameraOnBottom) {
            enterX = w + 150f * scale;
            hopStartX = w * 0.70f;
            landX = w * 0.34f;
            exitX = -185f * scale;
            catchX = w * 0.36f;
            catchY = floorY - 305f * scale;
            showcaseIconX = w * 0.60f;
            showcaseIconY = floorY - 330f * scale;
            camAnchorX = geo.cx1; camAnchorY = geo.cy1;
            camEmitDx = -bezelR * 0.75f; camEmitDy = bezelR * 0.50f;
        } else if (geo.cameraOnRight) {
            enterX = -150f * scale;
            hopStartX = w * 0.24f;
            landX = w * 0.34f;
            exitX = -185f * scale;
            catchX = w * 0.36f;
            catchY = Math.min(floorY - 305f * scale, geo.cutoutTop - 110f * scale);
            showcaseIconX = w * 0.64f;
            showcaseIconY = Math.min(floorY - 355f * scale, geo.cutoutTop - 140f * scale);
            camAnchorX = geo.cx1; camAnchorY = geo.cy1;
            camEmitDx = -bezelR * 0.75f; camEmitDy = -bezelR * 0.45f;
        } else {
            enterX = w + 150f * scale;
            hopStartX = w * 0.84f;
            landX = w * 0.72f;
            exitX = w + 185f * scale;
            catchX = w * 0.70f;
            catchY = Math.min(floorY - 305f * scale, geo.cutoutTop - 110f * scale);
            showcaseIconX = w * 0.40f;
            showcaseIconY = Math.min(floorY - 340f * scale, geo.cutoutTop - 140f * scale);
            camAnchorX = geo.cx2; camAnchorY = geo.cy2;
            camEmitDx = bezelR * 0.75f; camEmitDy = -bezelR * 0.45f;
        }

        drawFloorReflection(canvas, floorY, w, h, accent, env4(frame, 0f, 16f, 240f, 263f) * bright);
        canvas.save();
        clipOutDualCameras(canvas, geo, bezelR - 2f * scale);

        if (showIcon && frame >= 2f && frame <= 32f) {
            drawPulseRing(canvas, camAnchorX + camEmitDx * 1.08f, camAnchorY + camEmitDy * 1.10f,
                    (frame - 2f) / 30f, accent, 105f * scale, bright);
        }

        // 镜头弹射 & 展示中的悬浮图标
        boolean drawFloatIcon = false;
        float floatIX = catchX, floatIY = catchY, floatISz = 152f * scale, floatIRot = 0f, floatIA = bright;
        if (showIcon && frame < 86f) {
            drawFloatIcon = true;
            float lt = easeOutCubic(clamp01((frame - 2f) / 34f));
            float sx = camAnchorX + camEmitDx;
            float sy = camAnchorY + camEmitDy;
            floatIX = lerp(sx, catchX, lt);
            floatIY = lerp(sy, catchY, lt) - (float) Math.sin(lt * Math.PI) * 180f * scale
                    + (frame > 36f ? (float) Math.sin((frame - 36f) * 0.22f) * 12f * scale : 0f);
            floatISz = lerp(34f, 152f, clamp01((frame - 2f) / 22f)) * scale;
            floatIRot = lerp(-24f * dir, 4f * dir, lt);
            floatIA = clamp01(frame / 8f) * bright;
        } else if (showIcon && frame >= 158f && frame < 236f) {
            drawFloatIcon = true;
            float fs = frame - 158f;
            float popS = springEval(fs, 11f, 175f, 0.75f);
            float exitFade = 1f - clamp01((frame - 216f) / 18f);
            floatIX = lerp(landX, showcaseIconX, popS);
            floatIY = lerp(floorY - 160f * scale, showcaseIconY, popS)
                    + (float) Math.sin(fs * 0.11f) * 10f * scale;
            floatISz = lerp(110f, 188f, popS) * scale * (0.35f + 0.65f * exitFade);
            floatIRot = (float) Math.sin(fs * 0.09f) * 4f;
            floatIA = exitFade * bright;
        }

        if (frame < 50f) {
            // PHASE 1: 小跑入场
            float rt = easeOutCubic(clamp01(frame / 48f));
            float footX = lerp(enterX, hopStartX, rt);
            float stepP = (frame / 14f) * (float) (Math.PI * 2.0);
            float bounce = Math.abs((float) Math.sin(stepP));
            int rIdx = ((int) (frame / 5f)) % 3;
            String rk = (rIdx == 0) ? "mini_03" : (rIdx == 1 ? "mini_04" : "mini_05");
            boolean faceLeft = hopStartX < enterX;
            drawFloorShadow(canvas, footX, floorY, 122f * scale, bounce * 22f * scale, accent, bright);
            drawMiniFootSprite(canvas, a.get(rk), footX, floorY - bounce * 22f * scale, charScale,
                    1f + (0.5f - bounce) * 0.10f, 0f, faceLeft, bright, null, null, null, accent, false);
        } else if (frame < 88f) {
            // PHASE 2: 雀跃高跳接图标（mini_17 起跳 → mini_18 滞空 → mini_19 欢呼接住）
            float fl = frame - 50f;
            float jt = clamp01(fl / 36f);
            float footX = lerp(hopStartX, landX, easeInOutSin(jt));
            float arcH = (float) Math.sin(jt * Math.PI) * 195f * scale;
            String key = (fl < 11f) ? "mini_17" : (fl < 25f ? "mini_18" : "mini_19");
            boolean faceLeft = landX < hopStartX;
            drawFloorShadow(canvas, footX, floorY, 125f * scale, arcH, accent, bright);
            drawMiniFootSprite(canvas, a.get(key), footX, floorY - arcH, charScale,
                    fl < 11f ? 1.08f : 0.94f, (float) Math.sin(jt * Math.PI) * (faceLeft ? -5f : 5f),
                    faceLeft, bright, null, null, null, accent, false);
        } else if (frame < 158f) {
            // PHASE 3: 落地抱紧图标甜笑（mini_16_bg）
            float fl = frame - 88f;
            float hop = (fl < 12f) ? (float) Math.sin((fl / 12f) * Math.PI) * 30f * scale : 0f;
            float sq = (fl < 12f) ? 1.08f : 1f + (float) Math.sin((fl - 12f) * 0.2f) * 0.03f;
            float sway = (fl >= 12f) ? (float) Math.sin((fl - 12f) * 0.14f) * 2.4f : 0f;
            if (showIcon && fl < 32f) {
                drawPulseRing(canvas, landX, floorY - 155f * scale, fl / 32f, accent, 215f * scale, bright);
            }
            drawFloorShadow(canvas, landX, floorY, 134f * scale, hop, accent, bright);
            IconAnchor dynHug = new IconAnchor(a.hug16Anchor.cx, a.hug16Anchor.cy,
                    a.hug16Anchor.size + (float) Math.sin(fl * 0.16f) * 5f, 0f);
            drawMiniFootSprite(canvas, a.get("mini_16_bg"), landX, floorY - hop, charScale, sq, sway, false, bright,
                    appIcon, dynHug, a.get("mini_16_fg"), accent, showIcon);
            drawOrbitStars(canvas, landX, floorY - 260f * scale, 155f * scale, fl, accent, bright);
        } else if (frame < 214f) {
            // PHASE 4: 招手（mini_06）→ 指向悬浮图标（mini_15）
            float fl = frame - 158f;
            boolean pointing = fl >= 26f;
            float hop = (fl < 14f) ? (float) Math.sin((fl / 14f) * Math.PI) * 44f * scale : 0f;
            if (showIcon && fl < 30f) {
                drawPulseRing(canvas, showcaseIconX, showcaseIconY, fl / 30f, accent, 225f * scale, bright);
            }
            drawFloorShadow(canvas, landX, floorY, 132f * scale, hop, accent, bright);
            boolean faceRight = showcaseIconX > landX;
            drawMiniFootSprite(canvas, a.get(pointing ? "mini_15" : "mini_06"), landX, floorY - hop, charScale,
                    1f + (float) Math.sin(fl * 0.14f) * 0.025f, (float) Math.sin(fl * 0.11f) * 1.8f,
                    faceRight, bright, null, null, null, accent, false);
            if (showIcon) {
                drawOrbitStars(canvas, showcaseIconX, showcaseIconY, 122f * scale, fl, accent, bright);
            }
        } else {
            // PHASE 5: 轻快小跑退场
            float fl = frame - 214f;
            float rt = easeInOutSin(clamp01(fl / 48f));
            float footX = lerp(landX, exitX, rt);
            float stepP = (fl / 15f) * (float) (Math.PI * 2.0);
            float bounce = Math.abs((float) Math.sin(stepP));
            int rIdx = ((int) (fl / 5f)) % 3;
            String rk = (rIdx == 0) ? "mini_03" : (rIdx == 1 ? "mini_04" : "mini_05");
            boolean faceLeft = exitX < landX;
            drawFloorShadow(canvas, footX, floorY, 120f * scale, bounce * 20f * scale, accent, bright);
            drawMiniFootSprite(canvas, a.get(rk), footX, floorY - bounce * 20f * scale, charScale,
                    1f + (0.5f - bounce) * 0.09f, 0f, faceLeft, bright, null, null, null, accent, false);
        }

        if (drawFloatIcon && floatIA > 0.01f) {
            drawRealAppIcon(canvas, appIcon, accent, floatIX, floatIY, floatISz, floatIRot, 0.85f, floatIA);
        }
        canvas.restore();
    }

    // =========================================================================
    // 核心精灵绘制与真手爪动态图标夹层合成
    // =========================================================================

    private void drawMiniFootSprite(
            Canvas canvas, Bitmap bg, float footX, float footY,
            float scale, float squashX, float rotDeg, boolean flipX, float alpha,
            Bitmap appIcon, IconAnchor iconAnchor, Bitmap fgHands, int accent, boolean showIcon) {
        if (bg == null || alpha <= 0.01f) return;
        float sx = clamp(squashX, 0.72f, 1.35f);
        float sy = 1f / sx;
        float w = bg.getWidth();
        float h = bg.getHeight();
        float footAnchorY = h * 0.962f;

        canvas.save();
        canvas.translate(footX, footY);
        canvas.rotate(rotDeg);
        canvas.scale((flipX ? -1f : 1f) * scale * sx, scale * sy);
        canvas.translate(-w * 0.5f, -footAnchorY);

        bmpPaint.setAlpha(Math.round(clamp01(alpha) * 255f));
        canvas.drawBitmap(bg, 0f, 0f, bmpPaint);

        if (showIcon && iconAnchor != null) {
            // 镜像角色时，把真实手机图标反向翻转回正向，防止微信/QQ 图标左右倒置！
            canvas.save();
            canvas.translate(iconAnchor.cx, iconAnchor.cy);
            canvas.rotate(iconAnchor.rotDeg);
            if (flipX) {
                canvas.scale(-1f, 1f);
            }
            drawRealAppIcon(canvas, appIcon, accent, 0f, 0f, iconAnchor.size, 0f, 0.65f, alpha);
            canvas.restore();
        }
        if (fgHands != null) {
            bmpPaint.setAlpha(Math.round(clamp01(alpha) * 255f));
            canvas.drawBitmap(fgHands, 0f, 0f, bmpPaint);
        }
        canvas.restore();
    }

    private void drawBottomCenteredSprite(
            Canvas canvas, Bitmap bg, float cx, float bottomY,
            float scale, float squashX, float rotDeg, boolean flipX, float alpha,
            Bitmap appIcon, IconAnchor iconAnchor, Bitmap fgHands, int accent, boolean showIcon) {
        if (bg == null || alpha <= 0.01f) return;
        float sx = clamp(squashX, 0.72f, 1.35f);
        float sy = 1f / sx;
        float w = bg.getWidth();
        float h = bg.getHeight();

        canvas.save();
        canvas.translate(cx, bottomY);
        canvas.rotate(rotDeg);
        canvas.scale((flipX ? -1f : 1f) * scale * sx, scale * sy);
        canvas.translate(-w * 0.5f, -h);

        bmpPaint.setAlpha(Math.round(clamp01(alpha) * 255f));
        canvas.drawBitmap(bg, 0f, 0f, bmpPaint);

        if (showIcon && iconAnchor != null) {
            canvas.save();
            canvas.translate(iconAnchor.cx, iconAnchor.cy);
            canvas.rotate(iconAnchor.rotDeg);
            if (flipX) canvas.scale(-1f, 1f);
            drawRealAppIcon(canvas, appIcon, accent, 0f, 0f, iconAnchor.size, 0f, 0.85f, alpha);
            canvas.restore();
        }
        if (fgHands != null) {
            bmpPaint.setAlpha(Math.round(clamp01(alpha) * 255f));
            canvas.drawBitmap(fgHands, 0f, 0f, bmpPaint);
        }
        canvas.restore();
    }

    private void drawCenteredSprite(
            Canvas canvas, Bitmap bmp, float cx, float cy,
            float scale, float squashX, float rotDeg, boolean flipX, float alpha) {
        if (bmp == null || alpha <= 0.01f) return;
        float sx = clamp(squashX, 0.72f, 1.35f);
        float sy = 1f / sx;
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(rotDeg);
        canvas.scale((flipX ? -1f : 1f) * scale * sx, scale * sy);
        canvas.translate(-bmp.getWidth() * 0.5f, -bmp.getHeight() * 0.5f);
        bmpPaint.setAlpha(Math.round(clamp01(alpha) * 255f));
        canvas.drawBitmap(bmp, 0f, 0f, bmpPaint);
        canvas.restore();
    }

    private void drawEdgeAlignedSprite(
            Canvas canvas, Bitmap bmp, float edgeX, float centerY,
            float scale, float squashX, float rotDeg, boolean flipToLeft, float alpha) {
        if (bmp == null || alpha <= 0.01f) return;
        float sx = clamp(squashX, 0.75f, 1.3f);
        float sy = 1f / sx;
        canvas.save();
        canvas.translate(edgeX, centerY);
        canvas.rotate(rotDeg);
        canvas.scale((flipToLeft ? -1f : 1f) * scale * sx, scale * sy);
        canvas.translate(0f, -bmp.getHeight() * 0.5f);
        bmpPaint.setAlpha(Math.round(clamp01(alpha) * 255f));
        canvas.drawBitmap(bmp, 0f, 0f, bmpPaint);
        canvas.restore();
    }

    private void drawRightEdgeSprite(
            Canvas canvas, Bitmap bmp, float rightEdgeX, float centerY,
            float scale, float squashX, float rotDeg, float alpha) {
        if (bmp == null || alpha <= 0.01f) return;
        float sx = clamp(squashX, 0.75f, 1.3f);
        float sy = 1f / sx;
        canvas.save();
        canvas.translate(rightEdgeX, centerY);
        canvas.rotate(rotDeg);
        canvas.scale(scale * sx, scale * sy);
        canvas.translate(-bmp.getWidth(), -bmp.getHeight() * 0.5f);
        bmpPaint.setAlpha(Math.round(clamp01(alpha) * 255f));
        canvas.drawBitmap(bmp, 0f, 0f, bmpPaint);
        canvas.restore();
    }

    /** 绘制来自手机系统的真实高清 App 图标（自动带应用同色微光、圆角玻璃高光与兜底精致气泡） */
    private void drawRealAppIcon(
            Canvas canvas, Bitmap appIcon, int accent,
            float cx, float cy, float size, float rotDeg, float glowStrength, float alpha) {
        if (size <= 4f || alpha <= 0.01f) return;
        float half = size * 0.5f;
        float corner = size * 0.24f;
        float a = clamp01(alpha);

        canvas.save();
        canvas.translate(cx, cy);
        if (rotDeg != 0f) canvas.rotate(rotDeg);

        // 1. 柔和同色系底光
        if (glowStrength > 0.02f) {
            float gr = size * 0.82f;
            fxPaint.setShader(new RadialGradient(0f, 0f, gr,
                    new int[]{withAlpha(accent, 0.42f * glowStrength * a), 0x00000000},
                    new float[]{0.25f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(0f, 0f, gr, fxPaint);
            fxPaint.setShader(null);
        }

        // 2. 轻微立体底影
        iconRect.set(-half, -half + size * 0.04f, half, half + size * 0.04f);
        fxPaint.setColor(withAlpha(Color.BLACK, 0.48f * a));
        canvas.drawRoundRect(iconRect, corner, corner, fxPaint);

        // 3. 裁剪绘制手机真实 App 图标（若系统未提供则绘高质感同色消息徽章兜底）
        iconRect.set(-half, -half, half, half);
        if (appIcon != null && !appIcon.isRecycled()) {
            canvas.save();
            clipPath.reset();
            clipPath.addRoundRect(iconRect, corner, corner, Path.Direction.CW);
            canvas.clipPath(clipPath);
            bmpPaint.setAlpha(Math.round(a * 255f));
            canvas.drawBitmap(appIcon, null, iconRect, bmpPaint);
            // 极轻微顶部玻璃高光
            fxPaint.setShader(new LinearGradient(0f, -half, 0f, 0f,
                    withAlpha(Color.WHITE, 0.22f * a), 0x00FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawRect(-half, -half, half, 0f, fxPaint);
            fxPaint.setShader(null);
            canvas.restore();
        } else {
            // 兜底高质感消息气泡图标
            fxPaint.setShader(new LinearGradient(-half, -half, half, half,
                    blendWhite(accent, 0.22f), accent, Shader.TileMode.CLAMP));
            fxPaint.setAlpha(Math.round(a * 255f));
            canvas.drawRoundRect(iconRect, corner, corner, fxPaint);
            fxPaint.setShader(null);
            fxPaint.setColor(withAlpha(Color.WHITE, 0.96f * a));
            canvas.drawOval(-size * 0.26f, -size * 0.20f, size * 0.26f, size * 0.18f, fxPaint);
            tmpPath.reset();
            tmpPath.moveTo(-size * 0.14f, size * 0.12f);
            tmpPath.lineTo(-size * 0.24f, size * 0.26f);
            tmpPath.lineTo(-size * 0.02f, size * 0.16f);
            tmpPath.close();
            canvas.drawPath(tmpPath, fxPaint);
        }

        // 4. 细腻亮边勾勒，在纯黑 OLED 上立体通透
        strokePaint.setShader(null);
        strokePaint.setColor(withAlpha(Color.WHITE, 0.42f * a));
        strokePaint.setStrokeWidth(Math.max(1.5f, size * 0.024f));
        canvas.drawRoundRect(iconRect, corner, corner, strokePaint);

        canvas.restore();
    }

    // =========================================================================
    // 物理实体遮挡与 60fps 粒子特效工具
    // =========================================================================

    private void clipOutDualCameras(Canvas canvas, CameraGeometry geo, float r) {
        clipPath.reset();
        clipPath.addCircle(geo.cx1, geo.cy1, r, Path.Direction.CW);
        clipPath.addCircle(geo.cx2, geo.cy2, r, Path.Direction.CW);
        canvas.clipOutPath(clipPath);
    }

    private void drawSoftAura(Canvas canvas, float cx, float cy, float radius, int accent, float alpha) {
        if (alpha <= 0.01f || radius <= 2f) return;
        fxPaint.setShader(new RadialGradient(cx, cy, radius,
                new int[]{withAlpha(accent, alpha), withAlpha(0xFF8260FF, alpha * 0.42f), 0x00000000},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, fxPaint);
        fxPaint.setShader(null);
    }

    private void drawFloorReflection(Canvas canvas, float floorY, int w, int h, int accent, float alpha) {
        if (alpha <= 0.01f) return;
        fxPaint.setShader(new LinearGradient(0f, floorY - 12f, 0f, h,
                new int[]{0x00000000, withAlpha(accent, 0.09f * alpha), 0x00000000},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(w * 0.08f, floorY - 12f, w * 0.92f, h, fxPaint);
        fxPaint.setShader(null);
    }

    private void drawFloorShadow(
            Canvas canvas, float cx, float floorY, float radiusX, float heightAbove, int accent, float alpha) {
        if (alpha <= 0.01f || radiusX <= 2f) return;
        float hFade = Math.max(0.15f, 1f - heightAbove / (radiusX * 3.2f));
        float rx = radiusX * (0.55f + 0.45f * hFade);
        float ry = Math.max(4f, rx * 0.16f);
        canvas.save();
        canvas.translate(cx, floorY);
        canvas.scale(1f, ry / rx);
        fxPaint.setShader(new RadialGradient(0f, 0f, rx,
                new int[]{withAlpha(accent, 0.34f * hFade * alpha), withAlpha(0xFF8C6EFF, 0.13f * hFade * alpha), 0x00000000},
                new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, rx, fxPaint);
        fxPaint.setShader(null);
        canvas.restore();
    }

    private void drawPulseRing(Canvas canvas, float cx, float cy, float progress, int accent, float maxR, float alpha) {
        if (progress <= 0f || progress >= 1f || alpha <= 0.01f) return;
        float r = maxR * 0.22f + progress * (maxR * 0.78f);
        float a = (float) Math.pow(1f - progress, 1.35f) * 0.78f * alpha;
        strokePaint.setShader(null);
        strokePaint.setColor(withAlpha(accent, a));
        strokePaint.setStrokeWidth(Math.max(1.8f, 8f * (maxR / 220f) * (1f - progress)));
        canvas.drawCircle(cx, cy, r, strokePaint);
    }

    private void drawStar(Canvas canvas, float cx, float cy, float r, int color, float alpha, float rotDeg) {
        if (r < 1.2f || alpha <= 0.01f) return;
        float ir = r * 0.28f;
        canvas.save();
        canvas.translate(cx, cy);
        if (rotDeg != 0f) canvas.rotate(rotDeg);
        tmpPath.reset();
        tmpPath.moveTo(0f, -r);
        tmpPath.lineTo(ir, -ir);
        tmpPath.lineTo(r, 0f);
        tmpPath.lineTo(ir, ir);
        tmpPath.lineTo(0f, r);
        tmpPath.lineTo(-ir, ir);
        tmpPath.lineTo(-r, 0f);
        tmpPath.lineTo(-ir, -ir);
        tmpPath.close();
        fxPaint.setShader(null);
        fxPaint.setColor(withAlpha(color, alpha));
        canvas.drawPath(tmpPath, fxPaint);
        canvas.restore();
    }

    private void drawOrbitStars(Canvas canvas, float cx, float cy, float radius, float fl, int accent, float alpha) {
        if (alpha <= 0.02f) return;
        float[][] cfg = {
                {-0.92f, -0.68f, 0.00f, 0.145f},
                {0.94f, -0.60f, 0.32f, 0.135f},
                {-0.82f, 0.72f, 0.64f, 0.115f},
                {0.88f, 0.68f, 0.86f, 0.125f}
        };
        int[] cols = {0xFFFFF5B8, blendWhite(accent, 0.45f), 0xFFD6A6FF, 0xFFFFFFFF};
        for (int i = 0; i < cfg.length; i++) {
            float p = 0.5f + 0.5f * (float) Math.sin(fl * 0.15f + cfg[i][2] * Math.PI * 2.0);
            float sx = cx + cfg[i][0] * radius;
            float sy = cy + cfg[i][1] * radius - (float) Math.sin(fl * 0.08f + cfg[i][2]) * (radius * 0.07f);
            drawStar(canvas, sx, sy, radius * cfg[i][3] * p, cols[i], alpha * p, fl * 2.2f);
        }
    }

    private void drawDustPuff(
            Canvas canvas, float ox, float oy, float progress, float dirX, int accent, float scale, float alpha) {
        if (progress <= 0f || progress >= 1f || alpha <= 0.01f) return;
        float[][] puffs = {
                {12f, -6f, 11f, 28f, 1.00f},
                {30f, -16f, 8f, 22f, 1.25f},
                {48f, -9f, 6f, 16f, 0.88f}
        };
        float fade = (float) Math.sin(progress * Math.PI) * alpha;
        for (float[] p : puffs) {
            float px = ox + dirX * p[0] * scale * (0.4f + progress * 1.45f * p[4]);
            float py = oy + p[1] * scale * (0.5f + progress * 1.15f);
            float r = (p[2] + (p[3] - p[2]) * progress) * scale;
            fxPaint.setShader(new RadialGradient(px, py, Math.max(1f, r),
                    new int[]{withAlpha(Color.WHITE, 0.52f * fade), withAlpha(accent, 0.28f * fade), 0x00000000},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(px, py, r, fxPaint);
        }
        fxPaint.setShader(null);
    }

    private void drawSpeedLines(
            Canvas canvas, float tailX, float centerY, float dirX, float alpha, int accent, float phase, float scale) {
        if (alpha <= 0.02f) return;
        float[][] lines = {
                {-74f, 125f, 4.5f, 0.00f},
                {-22f, 165f, 5.5f, 0.37f},
                {34f, 140f, 4.0f, 0.71f},
                {82f, 105f, 3.2f, 0.19f}
        };
        for (float[] ln : lines) {
            float wave = (phase * 1.7f + ln[3]) % 1f;
            float x0 = tailX + dirX * (12f + wave * 42f) * scale;
            float x1 = x0 + dirX * ln[1] * scale * (0.7f + 0.3f * (float) Math.sin(wave * Math.PI));
            float y = centerY + ln[0] * scale;
            strokePaint.setShader(new LinearGradient(x0, y, x1, y,
                    new int[]{withAlpha(Color.WHITE, 0.65f * alpha), withAlpha(accent, 0.55f * alpha), 0x00000000},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            strokePaint.setStrokeWidth(Math.max(1.2f, ln[2] * scale));
            canvas.drawLine(x0, y, x1, y, strokePaint);
        }
        strokePaint.setShader(null);
    }

    // =========================================================================
    // 60fps 物理弹簧与插值数学函数（与 Remotion 弹簧曲线 1:1 对齐）
    // =========================================================================

    private static float[] leapArc(float t, float x0, float y0, float x1, float y1, float lift) {
        float x = x0 + (x1 - x0) * t;
        float y = y0 + (y1 - y0) * t - 4f * lift * t * (1f - t);
        float dx = x1 - x0;
        float dy = (y1 - y0) - 4f * lift * (1f - 2f * t);
        float angleDeg = (float) Math.toDegrees(Math.atan2(dy, dx));
        return new float[]{x, y, angleDeg};
    }

    /** 欠阻尼弹簧解析解（与 Remotion spring() 同构，按 60fps 帧号求值） */
    private static float springEval(float frame60, float damping, float stiffness, float mass) {
        if (frame60 <= 0f) return 0f;
        float t = frame60 / 60f;
        float omega0 = (float) Math.sqrt(stiffness / mass);
        float zeta = damping / (2f * (float) Math.sqrt(stiffness * mass));
        if (zeta < 1f) {
            float omegaD = omega0 * (float) Math.sqrt(1f - zeta * zeta);
            float env = (float) Math.exp(-zeta * omega0 * t);
            return 1f - env * ((float) Math.cos(omegaD * t)
                    + (zeta * omega0 / omegaD) * (float) Math.sin(omegaD * t));
        }
        float env = (float) Math.exp(-omega0 * t);
        return 1f - env * (1f + omega0 * t);
    }

    private static float env4(float v, float a, float b, float c, float d) {
        if (v <= a || v >= d) return 0f;
        if (v < b) return (v - a) / Math.max(0.001f, b - a);
        if (v > c) return (d - v) / Math.max(0.001f, d - c);
        return 1f;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float easeOutQuad(float t) {
        return 1f - (1f - t) * (1f - t);
    }

    private static float easeInOutQuad(float t) {
        return t < 0.5f ? 2f * t * t : 1f - (float) Math.pow(-2f * t + 2f, 2.0) * 0.5f;
    }

    private static float easeOutCubic(float t) {
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    private static float easeInOutCubic(float t) {
        return t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3.0) * 0.5f;
    }

    private static float easeInOutSin(float t) {
        return (float) (-(Math.cos(Math.PI * t) - 1.0) * 0.5);
    }

    private static float easeOutBack(float t) {
        float c1 = 1.2f;
        float c3 = c1 + 1f;
        float d = t - 1f;
        return 1f + c3 * d * d * d + c1 * d * d;
    }

    private static int withAlpha(int color, float a) {
        int ia = Math.round(clamp01(a) * 255f);
        return (color & 0x00FFFFFF) | (ia << 24);
    }

    private static int blendWhite(int color, float ratio) {
        int r = Color.red(color);
        int g = Color.green(color);
        int b = Color.blue(color);
        return Color.rgb(
                Math.min(255, Math.round(r + (255 - r) * ratio)),
                Math.min(255, Math.round(g + (255 - g) * ratio)),
                Math.min(255, Math.round(b + (255 - b) * ratio)));
    }
}
