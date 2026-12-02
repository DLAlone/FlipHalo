package com.fliphalo.app.engine;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;

import com.fliphalo.app.core.CameraGeometry;
import com.fliphalo.app.core.HaloConfig;

/**
 * 纯黑 OLED 外屏渲染视图（同时驱动 SystemUI 真机外屏覆盖层与设置页内 1:1 实时动态预览）：
 * - 自动绑定 CameraGeometry（MIX Flip 1 ruyi / MIX Flip 2 bixi + DisplayCutout 物理坐标，零手动校准）；
 * - 高亮核心流光（双环滚动 / 整圈高亮 / 波纹扩散 × 双摄独立 / 连体胶囊 / 单镜隐蔽）；
 * - 群消息连发强制流光切色即时重置（triggerBurstHaloReset）；
 * - 插件化透明 WebP/GIF 萌宠动图 + 陀螺仪 0/90/180/270° 正立防颠倒。
 */
public final class HaloRenderView extends View {

    public interface PlaybackListener {
        void onPlaybackComplete();
    }

    public interface ActiveActionListener {
        void onActiveActionChanged(String resolvedPos, CharacterPackManager.ActionSpec action);
    }

    private HaloConfig cfg = new HaloConfig();
    private PlaybackListener listener;
    private ActiveActionListener activeActionListener;

    private boolean miniPreviewMode = false;
    private boolean running = false;
    private boolean finishedNotified = false;

    // 播放状态机
    private long haloStartMs = 0L;
    private long haloDurationMs = 3600L;
    private long animStartMs = 0L;
    private long animDurationMs = 3800L;
    private boolean haloActive = false;
    private boolean animActive = false;
    private int activeColor = 0xFF00E5FF;
    private String badgeText = "";
    private Bitmap activeAppIcon = null;
    private int uprightDegrees = -1; // -1 = 完全跟随系统当前亮屏方向，不做额外画布旋转

    // 角色动图与 60/120Hz 超清物理编舞引擎
    private final PetChoreographyRenderer choreoRenderer = new PetChoreographyRenderer();
    private PetChoreographyRenderer.ChoreoAssets activeChoreoAssets;
    private String loadedChoreoKey = "";
    private String resolvedSpawnPos = "camera";
    /** 跨通知持久化记录上一次随机动作，确保连续来消息绝不重复播同一个动作 */
    private static volatile String sLastActionId = "";
    private CharacterPackManager.ActionSpec activeAction;
    private Bitmap previewAppIcon = null;
    private Drawable entryDrawable;
    private Drawable mainDrawable;
    private String loadedClipKey = "";

    // 防息屏唤醒首帧丢失泵（彻底根治 VRI "Not drawing due to screen off" 导致整段动画不画帧的漏触问题！）
    private boolean firstVisibleFrameAnchored = false;
    private long lastDrawUptimeMs = 0L;
    private long alertTriggeredUptimeMs = 0L;
    /** 肉眼无感的 ±1.5px 隐形防烧屏环径微抖动 */
    private float antiBurnRadiusOffsetPx = 0f;
    private static final java.util.Random sJitterRand = new java.util.Random();

    private final Runnable wakePumpRunnable = new Runnable() {
        @Override
        public void run() {
            if (!running || miniPreviewMode) return;
            long now = SystemClock.uptimeMillis();
            // 兜底超时保护：极端情况下若屏幕硬件彻底未亮起，最长 7 秒自动收尾不挂死
            long maxTotal = Math.max(haloDurationMs, animDurationMs) + 2600L;
            if (alertTriggeredUptimeMs > 0L && (now - alertTriggeredUptimeMs) > maxTotal) {
                running = false;
                if (!finishedNotified) {
                    finishedNotified = true;
                    if (listener != null) listener.onPlaybackComplete();
                }
                return;
            }
            // 若 VRI 因刚唤醒 screen-off 跳过了 onDraw，自动每 45ms 重新拉起绘制直到 OLED 点亮！
            if (now - lastDrawUptimeMs > 40L) {
                invalidate();
                postInvalidateOnAnimation();
            }
            postDelayed(this, 45L);
        }
    };

    // 复用画笔与几何对象（60fps 零 GC 抖动）
    private final Paint bloomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensBodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path capsulePath = new Path();
    private final Path capsuleSeg = new Path();
    private final PathMeasure capsuleMeasure = new PathMeasure();
    private final Matrix shaderMatrix = new Matrix();
    private final RectF tmpRect = new RectF();
    private float cachedBloomRadius = -1f;

    public HaloRenderView(Context context) {
        super(context);
        setBackgroundColor(Color.BLACK);

        bloomPaint.setStyle(Paint.Style.STROKE);
        bloomPaint.setStrokeCap(Paint.Cap.ROUND);
        corePaint.setStyle(Paint.Style.STROKE);
        corePaint.setStrokeCap(Paint.Cap.ROUND);
        sparkPaint.setStyle(Paint.Style.FILL);

        lensBodyPaint.setStyle(Paint.Style.FILL);
        lensRingPaint.setStyle(Paint.Style.STROKE);

        textPaint.setColor(0xFFE5E7EB);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textBgPaint.setStyle(Paint.Style.FILL);
        textBgPaint.setColor(0xCC11131A);
    }

    public void setConfig(HaloConfig config) {
        if (config != null) {
            this.cfg = config;
        }
        if (miniPreviewMode) {
            restartMiniPreviewLoop();
        }
        invalidate();
    }

    public void setPlaybackListener(PlaybackListener l) {
        this.listener = l;
    }

    public void setActiveActionListener(ActiveActionListener l) {
        this.activeActionListener = l;
    }

    /** 立即从第 0 帧重新播放当前预览（随机模式下顺带抽取下一套不重复动作） */
    public void replayPreviewNow() {
        if (miniPreviewMode) {
            restartMiniPreviewLoop();
        }
    }

    public void setUprightDegrees(int deg) {
        int norm = (deg < 0) ? -1 : (((deg % 360) + 360) % 360);
        if (this.uprightDegrees != norm) {
            this.uprightDegrees = norm;
            invalidate();
        }
    }

    /**
     * 将同源的硬件 device_orientation (Surface.ROTATION_* -> 0/90/180/270) 与当前 Display.getRotation() 做差，
     * 得出精确的观众正立画布顺时针补偿角：
     * - uprightDegrees < 0：严格跟随系统当前亮屏方向（返回 0°）；
     * - uprightDegrees >= 0：canvasRot = (targetSurfaceDeg - displaySurfaceDeg + 360) % 360。
     */
    private int resolveViewerCanvasRotation(CameraGeometry rawGeo) {
        if (miniPreviewMode || uprightDegrees < 0 || rawGeo == null) return 0;
        int displayDeg = 0;
        try {
            android.view.Display disp = getDisplay();
            if (disp != null) {
                switch (disp.getRotation()) {
                    case android.view.Surface.ROTATION_90: displayDeg = 90; break;
                    case android.view.Surface.ROTATION_180: displayDeg = 180; break;
                    case android.view.Surface.ROTATION_270: displayDeg = 270; break;
                    default: displayDeg = 0; break;
                }
            }
        } catch (Throwable ignored) {}
        return ((uprightDegrees - displayDeg) % 360 + 360) % 360;
    }

    /** 注入手机里真实的微信/QQ 图标，让设置页迷你预览也呈现 100% 真实手机图标 */
    public void setPreviewAppIcon(Bitmap icon) {
        this.previewAppIcon = icon;
        if (miniPreviewMode && icon != null) {
            this.activeAppIcon = icon;
            invalidate();
        }
    }

    /**
     * 设置为设置页顶部 1:1 实时动态预览卡片模式（自动循环演示当前配置 + 显示模拟双摄与保护壳钢圈）。
     */
    public void setMiniPreviewMode(boolean enabled) {
        this.miniPreviewMode = enabled;
        if (enabled) {
            restartMiniPreviewLoop();
        }
    }

    private void restartMiniPreviewLoop() {
        long now = SystemClock.uptimeMillis();
        this.activeColor = cfg.color;
        this.badgeText = "微信";
        if (previewAppIcon != null && !previewAppIcon.isRecycled()) {
            this.activeAppIcon = previewAppIcon;
        }
        this.haloStartMs = now;
        this.animStartMs = now;
        this.haloDurationMs = Math.max(1, cfg.cycles) * 2050L;
        this.animDurationMs = PetChoreographyRenderer.TOTAL_DURATION_MS;
        this.haloActive = (cfg.mode == HaloConfig.MODE_BOTH || cfg.mode == HaloConfig.MODE_HALO_ONLY);
        this.animActive = (cfg.mode == HaloConfig.MODE_BOTH || cfg.mode == HaloConfig.MODE_ANIM_ONLY);
        this.running = true;
        this.finishedNotified = false;
        if (animActive) {
            ensureCharacterLoaded(true);
            if (activeChoreoAssets == null) {
                this.animDurationMs = 3600L;
            }
        } else {
            stopDrawables();
        }
        postInvalidateOnAnimation();
    }

    public void startAlert(int color, String shortTag, boolean forceHalo, boolean suppressAnim) {
        startAlert(color, shortTag, null, forceHalo, suppressAnim);
    }

    /**
     * 真机启动一次完整通知提醒（附带真实来信 App 图标供萌宠怀抱或高举）。
     */
    public void startAlert(int color, String shortTag, Bitmap appIcon, boolean forceHalo, boolean suppressAnim) {
        long now = SystemClock.uptimeMillis();
        this.activeColor = color;
        this.badgeText = shortTag != null ? shortTag : "";
        this.activeAppIcon = appIcon;
        this.finishedNotified = false;
        this.running = true;
        this.firstVisibleFrameAnchored = false;
        this.lastDrawUptimeMs = 0L;
        this.alertTriggeredUptimeMs = now;
        this.antiBurnRadiusOffsetPx = (sJitterRand.nextFloat() - 0.5f) * 3.0f; // ±1.5px 隐形防像素滞留

        boolean wantHalo = forceHalo
                || cfg.mode == HaloConfig.MODE_BOTH
                || cfg.mode == HaloConfig.MODE_HALO_ONLY;
        boolean wantAnim = !suppressAnim
                && (cfg.mode == HaloConfig.MODE_BOTH || cfg.mode == HaloConfig.MODE_ANIM_ONLY);

        this.haloActive = wantHalo;
        this.haloStartMs = now;
        this.haloDurationMs = Math.max(1, cfg.cycles) * 2050L;

        this.animActive = wantAnim;
        this.animStartMs = now;
        this.animDurationMs = PetChoreographyRenderer.TOTAL_DURATION_MS;

        if (wantAnim) {
            ensureCharacterLoaded(true);
            if (activeChoreoAssets == null) {
                this.animDurationMs = 3600L;
            }
        } else {
            stopDrawables();
        }
        removeCallbacks(wakePumpRunnable);
        if (!miniPreviewMode) {
            postDelayed(wakePumpRunnable, 32L);
        }
        postInvalidateOnAnimation();
    }

    public void triggerBurstHaloReset(int newColor, String newTag) {
        triggerBurstHaloReset(newColor, newTag, null);
    }

    /**
     * 群消息连发接管：
     * - 强制点亮/保持镜头流光（即使原本选了「仅萌宠」也立刻激活流光）并即时切为最新 App 配色；
     * - 单次萌宠动画播放期间锁定当前手持图标，绝不中途突变（仅在无萌宠播放时才更新图标）！
     */
    public void triggerBurstHaloReset(int newColor, String newTag, Bitmap newAppIcon) {
        long now = SystemClock.uptimeMillis();
        this.activeColor = newColor;
        if (newTag != null && !newTag.isEmpty()) {
            this.badgeText = newTag;
        }
        boolean petStillPlaying = this.animActive && (now - this.animStartMs) < this.animDurationMs;
        if (newAppIcon != null && !petStillPlaying) {
            this.activeAppIcon = newAppIcon;
        }
        this.haloActive = true;
        this.haloStartMs = now;
        this.haloDurationMs = Math.max(1, cfg.cycles) * 2050L;
        this.running = true;
        this.finishedNotified = false;
        postInvalidateOnAnimation();
    }

    public void stopAndRelease() {
        running = false;
        removeCallbacks(wakePumpRunnable);
        stopDrawables();
    }

    private void ensureCharacterLoaded(boolean allowReselectRandom) {
        CharacterPackManager.CharacterPack pack = CharacterPackManager.findPack(getContext(), cfg, cfg.packId);
        if (pack == null) {
            releaseChoreo();
            stopLegacyDrawablesOnly();
            return;
        }

        boolean hasRandom = "random".equals(cfg.spawnPosition) || "random".equals(cfg.actionId);
        CharacterPackManager.ResolvedPlayback sel;
        if (allowReselectRandom || activeAction == null || !loadedClipKey.startsWith(pack.id + "|")) {
            sel = CharacterPackManager.pickPlaybackSelection(pack, cfg.spawnPosition, cfg.actionId, sLastActionId);
        } else {
            sel = new CharacterPackManager.ResolvedPlayback(resolvedSpawnPos, activeAction);
        }
        if (sel == null || sel.action == null) return;

        activeAction = sel.action;
        resolvedSpawnPos = sel.position;
        sLastActionId = activeAction.id;
        String choreoKey = pack.id + "|" + activeAction.choreography;
        loadedClipKey = pack.id + "|" + resolvedSpawnPos + "|" + activeAction.id + (hasRandom ? "|R" : "");

        if (activeActionListener != null) {
            activeActionListener.onActiveActionChanged(resolvedSpawnPos, activeAction);
        }

        CharacterPackManager.logDiag("ensureLoaded pack=" + pack.id
                + " pos=" + resolvedSpawnPos + " act=" + activeAction.id
                + " choreo=" + activeAction.choreography);

        if (pack.isChoreoPack) {
            stopLegacyDrawablesOnly();
            if (activeChoreoAssets == null || !activeChoreoAssets.isValid() || !choreoKey.equals(loadedChoreoKey)) {
                releaseChoreo();
                activeChoreoAssets = PetChoreographyRenderer.loadForChoreography(
                        getContext(), pack, activeAction.choreography);
                loadedChoreoKey = (activeChoreoAssets != null) ? choreoKey : "";
            }
            return;
        }

        releaseChoreo();
        stopLegacyDrawablesOnly();
        if (activeAction.entryAsset != null && !activeAction.entryAsset.isEmpty()) {
            entryDrawable = CharacterPackManager.loadAnimatedDrawable(getContext(), pack, activeAction.entryAsset);
        }
        mainDrawable = CharacterPackManager.loadAnimatedDrawable(getContext(), pack, activeAction.mainAsset);
        startDrawable(entryDrawable);
        startDrawable(mainDrawable);
    }

    private void startDrawable(Drawable d) {
        if (d == null) return;
        d.setCallback(this);
        if (d instanceof Animatable) {
            try { ((Animatable) d).start(); } catch (Throwable ignored) {}
        }
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return super.verifyDrawable(who) || who == entryDrawable || who == mainDrawable;
    }

    private void stopLegacyDrawablesOnly() {
        if (entryDrawable instanceof Animatable) {
            try { ((Animatable) entryDrawable).stop(); } catch (Throwable ignored) {}
        }
        if (mainDrawable instanceof Animatable) {
            try { ((Animatable) mainDrawable).stop(); } catch (Throwable ignored) {}
        }
        entryDrawable = null;
        mainDrawable = null;
    }

    private void releaseChoreo() {
        if (activeChoreoAssets != null) {
            activeChoreoAssets.recycle();
            activeChoreoAssets = null;
        }
        loadedChoreoKey = "";
    }

    private void stopDrawables() {
        stopLegacyDrawablesOnly();
        releaseChoreo();
        loadedClipKey = "";
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopAndRelease();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        // 100% 纯黑 OLED 基底
        canvas.drawColor(Color.BLACK);

        DisplayCutout cutout = null;
        if (!miniPreviewMode) {
            WindowInsets insets = getRootWindowInsets();
            if (insets != null) {
                cutout = insets.getDisplayCutout();
            }
        }

        CameraGeometry geo = CameraGeometry.resolve(w, h, cutout, cfg.caseFit, cfg.fineRadiusNudge);
        float scale = Math.min(w / CameraGeometry.REF_W, h / CameraGeometry.REF_H);

        long now = SystemClock.uptimeMillis();
        lastDrawUptimeMs = now;

        // 关键抗漏帧：外屏从熄屏唤醒耗时 ~120~250ms；锚定在硬件真正亮屏后的第一帧重算起点，保证每次都从第 0 帧完整播放！
        if (!miniPreviewMode && running && !firstVisibleFrameAnchored) {
            android.view.Display disp = getDisplay();
            boolean panelOn = (disp == null || disp.getState() == android.view.Display.STATE_ON);
            if (panelOn) {
                firstVisibleFrameAnchored = true;
                haloStartMs = now;
                animStartMs = now;
            } else {
                // 屏幕硬件尚在点亮过渡中：保持纯黑占位等待下一帧，不提前吞掉动画时长
                postInvalidateOnAnimation();
                return;
            }
        }

        boolean haloDone = true;
        boolean animDone = true;

        // 1. 先绘制萌宠动画层（这样从双摄圆弧背后钻出时，真实镜头钢圈与环绕灵光自然压在前景！）
        if (animActive && cfg.mode != HaloConfig.MODE_OFF) {
            long elapsed = now - animStartMs;
            if (elapsed >= animDurationMs) {
                if (miniPreviewMode) {
                    animStartMs = now;
                    elapsed = 0L;
                    animDone = false;
                    // 随机模式下，设置页预览每轮播完自动抽取下一套随机位置与动作！
                    if ("random".equals(cfg.spawnPosition) || "random".equals(cfg.actionId)) {
                        ensureCharacterLoaded(true);
                    }
                } else {
                    animDone = true;
                }
            } else {
                animDone = false;
            }
            if (!animDone) {
                float progress = Math.min(1f, Math.max(0f, elapsed / (float) animDurationMs));
                int canvasRot = resolveViewerCanvasRotation(geo);
                int vw = (canvasRot == 90 || canvasRot == 270) ? h : w;
                int vh = (canvasRot == 90 || canvasRot == 270) ? w : h;
                float viewScale = Math.min(vw / CameraGeometry.REF_W, vh / CameraGeometry.REF_H);
                CameraGeometry viewGeo = geo.rotatedForViewer(w, h, canvasRot);
                canvas.save();
                if (canvasRot == 180) {
                    canvas.translate(w, h);
                    canvas.rotate(180f);
                } else if (canvasRot == 90) {
                    canvas.translate(w, 0f);
                    canvas.rotate(90f);
                } else if (canvasRot == 270) {
                    canvas.translate(0f, h);
                    canvas.rotate(270f);
                }
                drawCharacterAnimation(canvas, viewGeo, vw, vh, viewScale, progress);
                canvas.restore();
            }
        }

        // 2. 迷你预览模式下绘制逼真 MIX Flip 物理双摄镜头与钢圈保护壳轮廓（盖在探头萌宠前景，还原真实物理遮挡）
        if (miniPreviewMode) {
            drawMockCameraHardware(canvas, geo, scale);
        }

        // 3. 最外层绘制高亮双摄环绕流光
        if (haloActive && cfg.mode != HaloConfig.MODE_OFF) {
            long elapsed = now - haloStartMs;
            if (elapsed >= haloDurationMs) {
                if (miniPreviewMode) {
                    haloStartMs = now;
                    elapsed = 0L;
                    haloDone = false;
                } else {
                    haloDone = true;
                }
            } else {
                haloDone = false;
            }
            if (!haloDone) {
                float cyclePhase = (elapsed % 2050L) / 2050f;
                float env = computeEnvelope(elapsed, haloDurationMs, 260L, 420L);
                float alpha = env * cfg.brightnessAlpha();
                drawCameraHalo(canvas, geo, scale, cyclePhase, alpha);
            }
        }

        if (cfg.mode == HaloConfig.MODE_OFF && miniPreviewMode) {
            textPaint.setTextSize(Math.max(12f, 34f * scale));
            textPaint.setColor(0xFF6B7280);
            canvas.drawText("提醒已关闭", w * 0.62f, h * 0.52f, textPaint);
            return;
        }

        if (running) {
            if (!miniPreviewMode && haloDone && animDone) {
                running = false;
                if (!finishedNotified) {
                    finishedNotified = true;
                    if (listener != null) listener.onPlaybackComplete();
                }
            } else {
                postInvalidateOnAnimation();
            }
        }
    }

    private void drawMockCameraHardware(Canvas canvas, CameraGeometry geo, float scale) {
        // 绘制两枚真实比例的暗黑镜片 + 外圈金属/钢圈环
        float[] ys = new float[]{geo.cy1, geo.cy2};
        float[] xs = new float[]{geo.cx1, geo.cx2};
        for (int i = 0; i < 2; i++) {
            float cx = xs[i];
            float cy = ys[i];
            // 物理钢圈 / 镜头金属底座
            float bezelR = geo.lensRadius * (cfg.caseFit == HaloConfig.CASE_THICK ? 1.15f
                    : (cfg.caseFit == HaloConfig.CASE_STEEL ? 1.09f : 1.02f));
            lensBodyPaint.setShader(null);
            lensBodyPaint.setColor(0xFF14171F);
            canvas.drawCircle(cx, cy, bezelR, lensBodyPaint);

            lensRingPaint.setStrokeWidth(Math.max(1.2f, 4f * scale));
            lensRingPaint.setColor(cfg.caseFit == HaloConfig.CASE_BARE ? 0xFF2D3342 : 0xFF475066);
            canvas.drawCircle(cx, cy, bezelR, lensRingPaint);

            // 深黑光学玻璃
            lensBodyPaint.setColor(0xFF06070A);
            canvas.drawCircle(cx, cy, geo.lensRadius * 0.84f, lensBodyPaint);

            // 淡淡镀膜反光点
            lensBodyPaint.setColor(0xFF1E293B);
            canvas.drawCircle(cx - geo.lensRadius * 0.24f, cy - geo.lensRadius * 0.24f,
                    geo.lensRadius * 0.14f, lensBodyPaint);
        }
    }

    private void drawCameraHalo(Canvas canvas, CameraGeometry geo, float scale, float phase, float alpha) {
        if (alpha <= 0.01f) return;

        // 精细比例参数（随屏幕/缩略图等比自适应）
        float coreStroke = Math.max(2.0f, 11.5f * scale);
        float bloomStroke = coreStroke * 2.6f;
        float blurRadius = Math.max(2.5f, 22f * scale);

        if (Math.abs(blurRadius - cachedBloomRadius) > 0.5f) {
            cachedBloomRadius = blurRadius;
            bloomPaint.setMaskFilter(new BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL));
        }

        int coreRgb = blendWithWhite(activeColor, 0.38f);
        int tipRgb = blendWithWhite(activeColor, 0.85f);

        if (cfg.shape == HaloConfig.SHAPE_CAPSULE) {
            drawCapsuleHalo(canvas, geo, phase, alpha, coreStroke, bloomStroke, coreRgb, tipRgb);
            return;
        }

        int count = (cfg.shape == HaloConfig.SHAPE_SINGLE) ? 1 : 2;
        float jitterR = miniPreviewMode ? 0f : (antiBurnRadiusOffsetPx * scale);
        for (int i = 0; i < count; i++) {
            float cx = (i == 0) ? geo.cx1 : geo.cx2;
            float cy = (i == 0) ? geo.cy1 : geo.cy2;
            float p = (i == 1) ? (phase + 0.5f) % 1f : phase;
            drawCircleHalo(canvas, cx, cy, geo.ringRadius + jitterR, p, alpha, coreStroke, bloomStroke, coreRgb, tipRgb);
        }
    }

    private void drawCircleHalo(
            Canvas canvas, float cx, float cy, float radius,
            float phase, float alpha, float coreStroke, float bloomStroke,
            int coreRgb, int tipRgb) {

        if (cfg.haloAnimStyle == HaloConfig.HALO_FULL_RING) {
            float pulse = 0.35f + 0.65f * (float) Math.sin(phase * Math.PI);
            float a = alpha * pulse;

            bloomPaint.setShader(null);
            bloomPaint.setColor(withAlpha(activeColor, a * 0.72f));
            bloomPaint.setStrokeWidth(bloomStroke);
            canvas.drawCircle(cx, cy, radius, bloomPaint);

            corePaint.setShader(null);
            corePaint.setColor(withAlpha(coreRgb, a));
            corePaint.setStrokeWidth(coreStroke);
            canvas.drawCircle(cx, cy, radius, corePaint);

            // 内圈极细高光白丝，显著增强开盖级立体高光感
            corePaint.setColor(withAlpha(tipRgb, a * 0.72f));
            corePaint.setStrokeWidth(coreStroke * 0.36f);
            canvas.drawCircle(cx, cy, radius, corePaint);
            return;
        }

        if (cfg.haloAnimStyle == HaloConfig.HALO_RIPPLE) {
            float expand = (float) (1.0 - Math.pow(1.0 - phase, 2.2));
            float rNow = radius + expand * (coreStroke * 4.8f);
            float a = alpha * (float) Math.sin(phase * Math.PI);

            bloomPaint.setShader(null);
            bloomPaint.setColor(withAlpha(activeColor, a * 0.65f));
            bloomPaint.setStrokeWidth(bloomStroke * (1.05f - 0.35f * expand));
            canvas.drawCircle(cx, cy, rNow, bloomPaint);

            corePaint.setShader(null);
            corePaint.setColor(withAlpha(coreRgb, a));
            corePaint.setStrokeWidth(coreStroke * (1.15f - 0.45f * expand));
            canvas.drawCircle(cx, cy, rNow, corePaint);

            // 底座微光锚定镜头
            corePaint.setColor(withAlpha(activeColor, alpha * 0.32f));
            corePaint.setStrokeWidth(coreStroke * 0.55f);
            canvas.drawCircle(cx, cy, radius, corePaint);
            return;
        }

        // 默认：双环高亮滚动流光（双彗星对向扫光 + 柔和头部羽化 + 极亮纯白星芒）
        int[] colors = new int[]{
                withAlpha(activeColor, 0.06f),
                withAlpha(activeColor, alpha * 0.28f),
                withAlpha(coreRgb, alpha * 0.94f),
                withAlpha(tipRgb, alpha),
                withAlpha(activeColor, alpha * 0.35f),
                withAlpha(activeColor, 0.06f),
                withAlpha(activeColor, alpha * 0.28f),
                withAlpha(coreRgb, alpha * 0.94f),
                withAlpha(tipRgb, alpha),
                withAlpha(activeColor, alpha * 0.35f),
                withAlpha(activeColor, 0.06f)
        };
        float[] pos = new float[]{0f, 0.14f, 0.36f, 0.445f, 0.482f, 0.50f, 0.64f, 0.86f, 0.945f, 0.982f, 1f};
        SweepGradient sg = new SweepGradient(cx, cy, colors, pos);
        shaderMatrix.reset();
        shaderMatrix.setRotate(phase * 360f - 90f, cx, cy);
        sg.setLocalMatrix(shaderMatrix);

        // 柔和底座轮廓 + 外扩霓虹柔光
        bloomPaint.setShader(sg);
        bloomPaint.setStrokeWidth(bloomStroke);
        canvas.drawCircle(cx, cy, radius, bloomPaint);

        // 高亮核心流光带
        corePaint.setShader(sg);
        corePaint.setStrokeWidth(coreStroke);
        canvas.drawCircle(cx, cy, radius, corePaint);

        // 彗星头部高光星芒
        for (int k = 0; k < 2; k++) {
            double rad = Math.toRadians(phase * 360f - 90f + (k == 0 ? 162f : 342f));
            float sx = cx + (float) Math.cos(rad) * radius;
            float sy = cy + (float) Math.sin(rad) * radius;
            float spR = coreStroke * 1.45f;
            sparkPaint.setShader(new RadialGradient(
                    sx, sy, spR,
                    new int[]{withAlpha(Color.WHITE, alpha), withAlpha(activeColor, alpha * 0.45f), 0x00000000},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(sx, sy, spR, sparkPaint);
        }
    }

    private void drawCapsuleHalo(
            Canvas canvas, CameraGeometry geo, float phase, float alpha,
            float coreStroke, float bloomStroke, int coreRgb, int tipRgb) {
        capsulePath.reset();
        float r = geo.ringRadius;
        if (geo.horizontalPair) {
            float left = Math.min(geo.cx1, geo.cx2) - r;
            float right = Math.max(geo.cx1, geo.cx2) + r;
            tmpRect.set(left, geo.cy1 - r, right, geo.cy1 + r);
        } else {
            float top = Math.min(geo.cy1, geo.cy2) - r;
            float bottom = Math.max(geo.cy1, geo.cy2) + r;
            tmpRect.set(geo.cx1 - r, top, geo.cx1 + r, bottom);
        }
        capsulePath.addRoundRect(tmpRect, r, r, Path.Direction.CW);

        if (cfg.haloAnimStyle == HaloConfig.HALO_FULL_RING || cfg.haloAnimStyle == HaloConfig.HALO_RIPPLE) {
            float pulse = (cfg.haloAnimStyle == HaloConfig.HALO_RIPPLE)
                    ? (float) Math.sin(phase * Math.PI)
                    : (0.35f + 0.65f * (float) Math.sin(phase * Math.PI));
            float a = alpha * pulse;
            if (cfg.haloAnimStyle == HaloConfig.HALO_RIPPLE) {
                float grow = phase * coreStroke * 3.8f;
                tmpRect.inset(-grow, -grow);
                capsulePath.reset();
                capsulePath.addRoundRect(tmpRect, r + grow, r + grow, Path.Direction.CW);
            }
            bloomPaint.setShader(null);
            bloomPaint.setColor(withAlpha(activeColor, a * 0.72f));
            bloomPaint.setStrokeWidth(bloomStroke);
            canvas.drawPath(capsulePath, bloomPaint);

            corePaint.setShader(null);
            corePaint.setColor(withAlpha(coreRgb, a));
            corePaint.setStrokeWidth(coreStroke);
            canvas.drawPath(capsulePath, corePaint);
            return;
        }

        // 双流光沿连体胶囊跑道高速追逐
        capsuleMeasure.setPath(capsulePath, true);
        float len = capsuleMeasure.getLength();
        if (len <= 1f) return;

        // 微弱底环
        corePaint.setShader(null);
        corePaint.setColor(withAlpha(activeColor, alpha * 0.22f));
        corePaint.setStrokeWidth(coreStroke * 0.55f);
        canvas.drawPath(capsulePath, corePaint);

        float segLen = len * 0.34f;
        for (int k = 0; k < 2; k++) {
            float start = ((phase + k * 0.5f) % 1f) * len;
            drawWrappedSegment(canvas, capsuleMeasure, len, start, segLen,
                    bloomPaint, withAlpha(activeColor, alpha * 0.78f), bloomStroke);
            drawWrappedSegment(canvas, capsuleMeasure, len, start + segLen * 0.15f, segLen * 0.85f,
                    corePaint, withAlpha(coreRgb, alpha), coreStroke);
            drawWrappedSegment(canvas, capsuleMeasure, len, start + segLen * 0.72f, segLen * 0.28f,
                    corePaint, withAlpha(tipRgb, alpha), coreStroke * 0.75f);
        }
    }

    private void drawWrappedSegment(
            Canvas canvas, PathMeasure pm, float totalLen,
            float start, float length, Paint paint, int color, float strokeW) {
        paint.setShader(null);
        paint.setColor(color);
        paint.setStrokeWidth(strokeW);
        float s = start % totalLen;
        float e = s + length;
        capsuleSeg.reset();
        if (e <= totalLen) {
            pm.getSegment(s, e, capsuleSeg, true);
            canvas.drawPath(capsuleSeg, paint);
        } else {
            pm.getSegment(s, totalLen, capsuleSeg, true);
            canvas.drawPath(capsuleSeg, paint);
            capsuleSeg.reset();
            pm.getSegment(0f, e - totalLen, capsuleSeg, true);
            canvas.drawPath(capsuleSeg, paint);
        }
    }

    private void drawCharacterAnimation(
            Canvas canvas, CameraGeometry geo, int w, int h, float scale, float t) {
        // 优先走 FlipHalo v3.0 60/120Hz 超清原画物理互动编舞引擎
        if (activeChoreoAssets != null && activeChoreoAssets.isValid()) {
            String choreo = activeAction != null ? activeAction.choreography : "HD_CAMERA_LIFT";
            choreoRenderer.draw(
                    canvas, activeChoreoAssets, cfg, geo, resolvedSpawnPos, choreo, w, h, scale,
                    t, activeColor, activeAppIcon, miniPreviewMode);
            return;
        }
        if (mainDrawable == null && entryDrawable == null) return;

        String pos = cfg.spawnPosition != null ? cfg.spawnPosition : "camera";
        String choreo = activeAction != null ? activeAction.choreography : "RUN_WAVE";

        float size = Math.max(46f, 228f * scale);
        float targetX, targetY, startX, startY;
        boolean mirror = false;

        if ("bottom_left".equals(pos)) {
            startX = -size * 0.55f;
            targetX = size * 0.68f;
            startY = targetY = h - size * 0.66f;
        } else if ("bottom_right".equals(pos)) {
            startX = w + size * 0.55f;
            targetX = w - size * 0.68f;
            startY = targetY = h - size * 0.66f;
            mirror = true;
        } else if ("bottom_center".equals(pos)) {
            startX = targetX = w * 0.55f;
            startY = h + size * 0.55f;
            targetY = h - size * 0.60f;
        } else if ("top_center".equals(pos)) {
            startX = targetX = w * 0.66f;
            startY = -size * 0.55f;
            targetY = size * 0.72f;
        } else {
            // camera：自动从双摄右侧开阔区探出（若倒立镜头在右则自动镜像向左）
            if (geo.cameraOnRight) {
                startX = geo.cutoutLeft + size * 0.25f;
                targetX = Math.max(size * 0.65f, geo.cutoutLeft - size * 0.52f);
                mirror = true;
            } else {
                startX = geo.cutoutRight - size * 0.25f;
                targetX = Math.min(w - size * 0.65f, geo.cutoutRight + size * 0.52f);
            }
            startY = targetY = (geo.cy1 + geo.cy2) * 0.52f;
        }

        float curX, curY, alpha = 1f;
        Drawable active = mainDrawable != null ? mainDrawable : entryDrawable;
        boolean movingBack = false;

        if ("RUN_WAVE".equals(choreo)) {
            if (t < 0.22f) {
                float p = easeOutCubic(t / 0.22f);
                curX = lerp(startX, targetX, p);
                curY = lerp(startY, targetY, p) - (float) Math.abs(Math.sin(p * Math.PI * 3f)) * (14f * scale);
                if (entryDrawable != null) active = entryDrawable;
            } else if (t < 0.78f) {
                curX = targetX;
                curY = targetY;
                active = mainDrawable != null ? mainDrawable : entryDrawable;
            } else {
                float p = easeInCubic((t - 0.78f) / 0.22f);
                curX = lerp(targetX, startX, p);
                curY = lerp(targetY, startY, p) - (float) Math.abs(Math.sin(p * Math.PI * 3f)) * (12f * scale);
                alpha = 1f - p * 0.85f;
                movingBack = true;
                if (entryDrawable != null) active = entryDrawable;
            }
        } else if ("TOP_DROP".equals(choreo)) {
            if (t < 0.24f) {
                float p = easeOutBack(t / 0.24f);
                curX = targetX;
                curY = lerp(startY, targetY, p);
            } else if (t < 0.80f) {
                float swing = (float) Math.sin((t - 0.24f) * 18f) * (10f * scale);
                curX = targetX + swing;
                curY = targetY;
            } else {
                float p = easeInCubic((t - 0.80f) / 0.20f);
                curX = targetX;
                curY = lerp(targetY, startY, p);
                alpha = 1f - p;
            }
            // 顶部垂降细星丝
            corePaint.setShader(null);
            corePaint.setColor(withAlpha(activeColor, alpha * 0.55f));
            corePaint.setStrokeWidth(Math.max(1.2f, 3f * scale));
            canvas.drawLine(curX, 0f, curX, Math.max(0f, curY - size * 0.35f), corePaint);
        } else {
            // EDGE_PEEK / POP_UP / HOP_UP / CUSTOM_LOOP
            if (t < 0.20f) {
                float p = easeOutBack(t / 0.20f);
                curX = lerp(startX, targetX, p);
                curY = lerp(startY, targetY, p);
                alpha = Math.min(1f, t / 0.10f);
            } else if (t < 0.82f) {
                curX = targetX;
                curY = targetY;
            } else {
                float p = easeInCubic((t - 0.82f) / 0.18f);
                curX = lerp(targetX, startX, p);
                curY = lerp(targetY, startY, p);
                alpha = 1f - p;
            }
        }

        if (active == null || alpha <= 0.02f) return;

        // 横向镜像（画布已在 onDraw 统一旋转到观众正立视角，这里无需重复旋转）
        canvas.save();
        canvas.translate(curX, curY);
        boolean flipX = movingBack ? !mirror : mirror;
        if (flipX) {
            canvas.scale(-1f, 1f);
        }
        int sz = Math.max(16, Math.round(size));
        int half = sz / 2;
        canvas.translate(-half, -half);
        active.setBounds(0, 0, sz, sz);
        active.setAlpha(Math.round(Math.max(0f, Math.min(1f, alpha)) * cfg.brightnessAlpha() * 255f));
        active.draw(canvas);
        canvas.restore();

        // 萌宠随身怀抱/举起真实 App 图标（微信/QQ/飞书等随动作同步微颠与轻摇展示）
        if (cfg.showAppIcon) {
            drawCarriedAppIcon(canvas, curX, curY, size, scale, t, alpha, flipX);
        }
    }

    private void drawCarriedAppIcon(
            Canvas canvas, float curX, float curY, float charSize, float scale,
            float t, float alpha, boolean facingLeft) {
        if (alpha <= 0.03f) return;

        // 停下招手阶段 (0.22..0.78) 轻轻举高并俏皮左右摇晃，跑动阶段稳稳抱在身侧
        float presentLift = 0f;
        float tiltDeg = 0f;
        float popScale = 1f;
        if (t >= 0.20f && t <= 0.80f) {
            float local = (t - 0.20f) / 0.60f;
            float env = (float) Math.sin(local * Math.PI);
            presentLift = charSize * 0.09f * env;
            tiltDeg = (float) Math.sin(local * Math.PI * 4f) * 8f;
            popScale = 1f + 0.10f * env;
        } else {
            // 跑动期随步伐轻微上下颠动
            presentLift = (float) Math.abs(Math.sin(t * Math.PI * 12f)) * (charSize * 0.04f);
            tiltDeg = facingLeft ? -6f : 6f;
        }

        float dir = facingLeft ? -1f : 1f;
        float anchorX = curX + dir * (charSize * 0.34f);
        float anchorY = curY + charSize * 0.06f - presentLift;
        float iconSz = Math.max(18f, charSize * 0.36f * popScale);
        float half = iconSz * 0.5f;
        float corner = iconSz * 0.28f;

        canvas.save();
        canvas.translate(anchorX, anchorY);
        canvas.rotate(tiltDeg);

        float finalAlpha = Math.max(0f, Math.min(1f, alpha)) * cfg.brightnessAlpha();
        int ia = Math.round(finalAlpha * 255f);

        // 柔和发光底晕，把图标自然融进暗黑 OLED 屏幕
        tmpRect.set(-half - 2f * scale, -half - 2f * scale, half + 2f * scale, half + 2f * scale);
        textBgPaint.setColor(withAlpha(activeColor, finalAlpha * 0.35f));
        canvas.drawRoundRect(tmpRect, corner + 2f * scale, corner + 2f * scale, textBgPaint);

        tmpRect.set(-half, -half, half, half);
        if (activeAppIcon != null && !activeAppIcon.isRecycled()) {
            sparkPaint.setShader(null);
            sparkPaint.setAlpha(ia);
            canvas.drawBitmap(activeAppIcon, null, tmpRect, sparkPaint);
            sparkPaint.setAlpha(255);
        } else {
            // 迷你预览 / 兜底态：绘制精致圆角来信徽章（呈现怀抱图标视觉比例）
            textBgPaint.setColor(withAlpha(0xFF22C55E, finalAlpha));
            canvas.drawRoundRect(tmpRect, corner, corner, textBgPaint);
            lensBodyPaint.setShader(null);
            lensBodyPaint.setColor(withAlpha(Color.WHITE, finalAlpha));
            canvas.drawCircle(-iconSz * 0.14f, -iconSz * 0.04f, iconSz * 0.18f, lensBodyPaint);
            canvas.drawCircle(iconSz * 0.14f, iconSz * 0.08f, iconSz * 0.14f, lensBodyPaint);
        }

        // 极细柔白描边，让图标像萌宠抱在怀里的小抱枕挂件
        lensRingPaint.setStrokeWidth(Math.max(1f, 2.6f * scale));
        lensRingPaint.setColor(withAlpha(Color.WHITE, finalAlpha * 0.80f));
        canvas.drawRoundRect(tmpRect, corner, corner, lensRingPaint);
        canvas.restore();
    }

    private static float computeEnvelope(long elapsed, long total, long fadeIn, long fadeOut) {
        if (elapsed < fadeIn) return Math.max(0f, elapsed / (float) fadeIn);
        if (elapsed > total - fadeOut) return Math.max(0f, (total - elapsed) / (float) fadeOut);
        return 1f;
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static float easeOutCubic(float t) { float u = 1f - t; return 1f - u * u * u; }
    private static float easeInCubic(float t) { return t * t * t; }
    private static float easeOutBack(float t) {
        float c1 = 1.45f;
        float c3 = c1 + 1f;
        float u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }

    private static int withAlpha(int rgb, float a) {
        int ia = Math.round(Math.max(0f, Math.min(1f, a)) * 255f);
        return (rgb & 0x00FFFFFF) | (ia << 24);
    }

    private static int blendWithWhite(int rgb, float ratio) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int nr = Math.min(255, Math.round(r + (255 - r) * ratio));
        int ng = Math.min(255, Math.round(g + (255 - g) * ratio));
        int nb = Math.min(255, Math.round(b + (255 - b) * ratio));
        return 0xFF000000 | (nr << 16) | (ng << 8) | nb;
    }
}
