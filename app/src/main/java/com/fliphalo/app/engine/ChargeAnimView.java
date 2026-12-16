package com.fliphalo.app.engine;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.Surface;
import android.view.View;
import android.view.WindowInsets;

import com.fliphalo.app.core.CameraGeometry;
import com.fliphalo.app.core.HaloConfig;

/**
 * 外屏息屏充电动画视图（纯黑 OLED 48fps 单次 4 秒播放）：
 * - 纯黑透明抠底（不遮挡镜头圆环流光）；
 * - 自动排除双摄镜头与镜头下方/侧方占区，在剩余安全区域内严格居中显示，支持 4 方向自适应；
 * - 完整复用双摄镜头流光引擎（镜头形状 / 流光动效 / 保护壳贴合 / 亮度 / 充电配色）。
 */
public final class ChargeAnimView extends View {

    public interface PlaybackListener {
        void onFinished();
    }

    private HaloConfig cfg = new HaloConfig();
    private final HaloConfig haloBridgeCfg = new HaloConfig();
    private HaloRenderView haloRenderer;
    private boolean miniPreviewMode = false;
    private int uprightDegrees = -1;

    private FluidAnimClip.ChargeAnimClip clip;
    private String chargeAction = "eat";
    private int batteryPct = 68;
    private long startTimeMs = 0L;
    private boolean running = false;
    private boolean finishedNotified = false;
    private PlaybackListener playbackListener;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF dstRect = new RectF();
    private final RectF pillRect = new RectF();

    public ChargeAnimView(Context ctx) {
        super(ctx);
        init(ctx);
    }

    public ChargeAnimView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        init(ctx);
    }

    private void init(Context ctx) {
        this.haloRenderer = new HaloRenderView(ctx);
    }

    public void setConfig(HaloConfig c) {
        this.cfg = (c != null) ? c : new HaloConfig();
        invalidate();
    }

    public void setMiniPreviewMode(boolean mini) {
        this.miniPreviewMode = mini;
    }

    public void setUprightDegrees(int deg) {
        this.uprightDegrees = deg;
        invalidate();
    }

    public void setPlaybackListener(PlaybackListener l) {
        this.playbackListener = l;
    }

    public void startCharge(String roleId, String actionId, int batteryPct) {
        stopAndRelease();
        this.chargeAction = (actionId != null) ? actionId : "eat";
        this.batteryPct = Math.max(0, Math.min(100, batteryPct));
        String targetRole = (roleId != null && !roleId.isEmpty()) ? roleId : "gemini";
        this.clip = FluidAnimClip.loadCharge(getContext(), targetRole, this.chargeAction);
        if (this.clip == null) {
            String[] fallbackActs = {"eat", "full", "hungry"};
            for (String fa : fallbackActs) {
                this.clip = FluidAnimClip.loadCharge(getContext(), targetRole, fa);
                if (this.clip != null) break;
            }
            if (this.clip == null) {
                this.clip = FluidAnimClip.loadCharge(getContext(), "gemini", this.chargeAction);
            }
        }
        this.startTimeMs = SystemClock.uptimeMillis();
        this.running = (this.clip != null);
        this.finishedNotified = false;
        postInvalidateOnAnimation();
    }

    public void reloadMiniPreview(HaloConfig newCfg, String actionOverride) {
        if (newCfg != null) this.cfg = newCfg;
        String roleId = (cfg.chargeRoleId != null && !cfg.chargeRoleId.isEmpty()) ? cfg.chargeRoleId : "gemini";
        String act = (actionOverride != null && !actionOverride.isEmpty()) ? actionOverride : cfg.chargeActionId;
        int pct = "full".equals(act) ? cfg.chargeFullThreshold : 68;
        startCharge(roleId, act, pct);
    }

    public void stopAndRelease() {
        running = false;
        if (clip != null) {
            clip.release();
            clip = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopAndRelease();
    }

    private int resolveViewerCanvasRotation() {
        if (uprightDegrees < 0) return 0;
        int displayDeg = 0;
        try {
            Display disp = getDisplay();
            if (disp != null) {
                switch (disp.getRotation()) {
                    case Surface.ROTATION_90: displayDeg = 90; break;
                    case Surface.ROTATION_180: displayDeg = 180; break;
                    case Surface.ROTATION_270: displayDeg = 270; break;
                    default: displayDeg = 0; break;
                }
            }
        } catch (Throwable ignored) {}
        return ((uprightDegrees - displayDeg) % 360 + 360) % 360;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int rawW = getWidth();
        int rawH = getHeight();
        if (rawW <= 0 || rawH <= 0) return;

        canvas.drawColor(Color.BLACK);

        DisplayCutout cutout = null;
        if (!miniPreviewMode && Build.VERSION.SDK_INT >= 28) {
            WindowInsets wi = getRootWindowInsets();
            if (wi != null) cutout = wi.getDisplayCutout();
        }
        CameraGeometry rawGeo = CameraGeometry.resolve(rawW, rawH, cutout, cfg.chargeCaseFit, cfg.fineRadiusNudge);
        float rawScale = Math.min(rawW / CameraGeometry.REF_W, rawH / CameraGeometry.REF_H);
        int rot = miniPreviewMode ? 0 : resolveViewerCanvasRotation();
        CameraGeometry viewGeo = rawGeo.rotatedForViewer(rawW, rawH, rot);

        boolean swapWH = (rot == 90 || rot == 270);
        float vw = swapWH ? rawH : rawW;
        float vh = swapWH ? rawW : rawH;
        float s = Math.min(vw / CameraGeometry.REF_W, vh / CameraGeometry.REF_H);

        int chargeMode = cfg != null ? cfg.chargeMode : HaloConfig.MODE_BOTH;
        boolean showHalo = (chargeMode == HaloConfig.MODE_BOTH || chargeMode == HaloConfig.MODE_HALO_ONLY);
        boolean showPet = (chargeMode == HaloConfig.MODE_BOTH || chargeMode == HaloConfig.MODE_ANIM_ONLY);

        // 实时预览及非「仅萌宠」状态下均严格响应用户选定的充电光效配色，确保切换颜色即时生效！
        int accent = cfg != null ? cfg.chargeColor : 0xFF22C55E;
        float bright = cfg != null ? cfg.chargeBrightnessAlpha() : 0.78f;

        long now = SystemClock.uptimeMillis();
        long elapsed = Math.max(0L, now - startTimeMs);
        long totalMs = (clip != null) ? clip.totalMs : 4000L;
        float progress = Math.min(1f, elapsed / (float) totalMs);

        if (chargeMode == HaloConfig.MODE_OFF && miniPreviewMode) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setTextSize(Math.max(12f, 34f * s));
            paint.setColor(0xFF6B7280);
            String offMsg = "充电动画已关闭";
            float ow = paint.measureText(offMsg);
            canvas.drawText(offMsg, (rawW - ow) * 0.5f, rawH * 0.52f, paint);
            return;
        }

        // 1. 旋转后的用户正立视角下：计算“完全排除双摄圆环及其所在列/带”的右侧/剩余安全区域
        canvas.save();
        if (rot == 90) {
            canvas.translate(rawW, 0);
            canvas.rotate(90);
        } else if (rot == 180) {
            canvas.translate(rawW, rawH);
            canvas.rotate(180);
        } else if (rot == 270) {
            canvas.translate(0, rawH);
            canvas.rotate(270);
        }

        float safeL, safeR, safeT, safeB;
        if (!viewGeo.horizontalPair) {
            // 竖屏 0°/180°：排除摄像头圆环与下方整列，只在剩余一侧大区域内居中
            float ringR = viewGeo.ringRadius;
            if (viewGeo.cameraOnRight) {
                float camEdge = Math.min(viewGeo.cutoutLeft, Math.min(viewGeo.cx1, viewGeo.cx2) - ringR);
                safeL = 20f * s;
                safeR = Math.max(safeL + 120f * s, camEdge - 14f * s);
            } else {
                float camEdge = Math.max(viewGeo.cutoutRight, Math.max(viewGeo.cx1, viewGeo.cx2) + ringR);
                safeR = vw - 20f * s;
                safeL = Math.min(safeR - 120f * s, camEdge + 14f * s);
            }
            safeT = 36f * s;
            safeB = vh - 36f * s;
        } else {
            // 横屏 90°/270°：排除摄像头所在顶部/底部整条区域，在剩余区域内居中
            float ringR = viewGeo.ringRadius;
            safeL = 28f * s;
            safeR = vw - 28f * s;
            if (viewGeo.cameraOnBottom) {
                float camEdge = Math.min(viewGeo.cutoutTop, Math.min(viewGeo.cy1, viewGeo.cy2) - ringR);
                safeT = 20f * s;
                safeB = Math.max(safeT + 120f * s, camEdge - 14f * s);
            } else {
                float camEdge = Math.max(viewGeo.cutoutBottom, Math.max(viewGeo.cy1, viewGeo.cy2) + ringR);
                safeB = vh - 20f * s;
                safeT = Math.min(safeB - 120f * s, camEdge + 14f * s);
            }
        }

        float safeW = Math.max(80f * s, safeR - safeL);
        float safeH = Math.max(80f * s, safeB - safeT);
        float safeCenterX = (safeL + safeR) * 0.5f;

        // 2. 在剩余安全区域正中央播放纯黑透明抠底的 48fps 充电萌宠视频
        if (showPet && clip != null) {
            long playMs = miniPreviewMode ? (elapsed % totalMs) : Math.min(totalMs - 1L, elapsed);
            Bitmap frame = clip.getFrameAt(playMs);
            if (frame != null && !frame.isRecycled()) {
                float boxW = safeW * 0.98f;
                float boxH = safeH * 0.78f;
                float scale = Math.min(boxW / clip.width, boxH / clip.height);
                float dw = clip.width * scale;
                float dh = clip.height * scale;
                float centerY = safeT + safeH * 0.41f;
                dstRect.set(safeCenterX - dw * 0.5f, centerY - dh * 0.5f,
                        safeCenterX + dw * 0.5f, centerY + dh * 0.5f);

                int alpha = 255;
                if (!miniPreviewMode) {
                    if (elapsed < 160L) {
                        alpha = Math.round(255f * (elapsed / 160f));
                    } else if (totalMs - elapsed < 220L) {
                        alpha = Math.max(0, Math.round(255f * ((totalMs - elapsed) / 220f)));
                    }
                }
                bmpPaint.setAlpha(alpha);
                canvas.drawBitmap(frame, null, dstRect, bmpPaint);
            }
        }

        // 3. 在剩余安全区域底部居中绘制状态胶囊
        String statusText;
        if ("full".equals(chargeAction)) {
            statusText = batteryPct >= 100
                    ? "✓ 已充满 100% · 吃饱啦！"
                    : "✓ 已达 " + batteryPct + "% · 吃饱啦！";
        } else if ("hungry".equals(chargeAction)) {
            statusText = "⚡ " + batteryPct + "% · 还没吃饱呢…";
        } else {
            statusText = "⚡ 充电中 " + batteryPct + "%";
        }
        paint.reset();
        paint.setAntiAlias(true);
        paint.setTextSize(Math.max(10f, 34f * s));
        paint.setFakeBoldText(true);
        float tw = paint.measureText(statusText);
        float padH = 28f * s;
        float pillW = Math.min(safeW * 0.96f, tw + padH * 2f);
        float pillH = 66f * s;
        float pillX = safeCenterX - pillW * 0.5f;
        float pillY = safeT + safeH * 0.85f - pillH * 0.5f;
        pillRect.set(pillX, pillY, pillX + pillW, pillY + pillH);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(210, 18, 22, 32));
        canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.2f, 2.2f * s));
        paint.setColor(Color.argb(Math.round(180 * bright), Color.red(accent), Color.green(accent), Color.blue(accent)));
        canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float textY = pillRect.centerY() - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(statusText, pillRect.centerX() - tw * 0.5f, textY, paint);

        canvas.restore();

        // 4. 最外层（物理屏坐标系）渲染与息屏通知完全一致的双摄流光（形状/动效/保护壳/亮度独立配置）
        if (showHalo && haloRenderer != null) {
            haloBridgeCfg.shape = cfg.chargeHaloShape;
            haloBridgeCfg.haloAnimStyle = cfg.chargeHaloAnimStyle;
            haloBridgeCfg.caseFit = cfg.chargeCaseFit;
            haloBridgeCfg.brightnessLevel = cfg.chargeBrightnessLevel;
            float cyclePhase = (elapsed % 2050L) / 2050f;
            float env = 1f;
            if (!miniPreviewMode) {
                if (elapsed < 260L) env = elapsed / 260f;
                else if (totalMs - elapsed < 420L) env = Math.max(0f, (totalMs - elapsed) / 420f);
            }
            haloRenderer.renderExternalHalo(
                    canvas, rawGeo, rawScale, haloBridgeCfg,
                    accent, cyclePhase, env * bright, miniPreviewMode);
        }

        if (running) {
            if (!miniPreviewMode && progress >= 1f) {
                running = false;
                if (!finishedNotified) {
                    finishedNotified = true;
                    if (playbackListener != null) {
                        playbackListener.onFinished();
                    }
                }
            } else {
                postInvalidateOnAnimation();
            }
        }
    }
}
