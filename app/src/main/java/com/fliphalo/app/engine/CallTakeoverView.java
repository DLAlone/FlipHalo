package com.fliphalo.app.engine;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowInsets;

import com.fliphalo.app.core.CallTakeoverDetector;
import com.fliphalo.app.core.CameraGeometry;
import com.fliphalo.app.core.HaloConfig;

/**
 * V3 外屏来电接管全屏沉浸舞台（v1.0.4 测试版）：
 * - 纯黑 OLED 底色 + 主题极光晕染；
 * - 双摄连体发光大胶囊 + 3 层交错扩散声波涟漪；
 * - 萌宠物理贴边锚定（edge_left_peek 紧贴双摄胶囊边缘并反向裁剪防穿帮）；
 * - 无边框来电人信息 + 实时跳动声浪频谱；
 * - 底部极简挂断（红）/ 接听（绿呼吸）双按钮（零静音键，实体音量键原生静音）。
 */
public final class CallTakeoverView extends View {

    public interface CallActionListener {
        void onAccept();
        void onDecline();
    }

    private HaloConfig cfg = new HaloConfig();
    private boolean miniPreviewMode = false;
    private CallTakeoverDetector.CallInfo callInfo;
    private CallActionListener actionListener;
    private Bitmap appIconBitmap;
    private Bitmap callerAvatarBitmap;
    private Drawable petDrawable;
    private FluidAnimClip.CallAnimBundle callBundle;
    private boolean switchedToLoop = false;

    private int uprightDegrees = -1;
    private long startTimeMs = 0L;
    private boolean running = false;

    // 交互按钮区域（viewer 坐标系）
    private float decBtnX, decBtnY, accBtnX, accBtnY, btnRadius = 92f;
    private int pressedTarget = 0; // 0=none, 1=decline, 2=accept
    private int lastViewerRot = 0;

    // 复用画笔与路径，避免 onDraw 分配
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint petBmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint namePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint subPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint hintPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path capsulePath = new Path();
    private final Path avatarClipPath = new Path();
    private final RectF tmpRect = new RectF();
    private final Rect tmpSrc = new Rect();
    private final RectF tmpDst = new RectF();

    public CallTakeoverView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(false);
        setLayerType(LAYER_TYPE_HARDWARE, null);

        titlePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        namePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        namePaint.setColor(Color.WHITE);
        subPaint.setColor(0xDCA2B0AA);
        hintPaint.setColor(0xC074807C);
    }

    public void setConfig(HaloConfig config) {
        if (config != null) this.cfg = config;
        invalidate();
    }

    public void setMiniPreviewMode(boolean enabled) {
        this.miniPreviewMode = enabled;
        setClickable(!enabled);
        invalidate();
    }

    /** 设置页 1:1 来电迷你预览热切换：切换角色/动作/配色时 0 延迟重播最新来电秀 */
    public void reloadMiniPreview(HaloConfig newCfg, String resolvedActionId) {
        if (newCfg != null) this.cfg = newCfg;
        if (callBundle != null) {
            callBundle.stopAll();
            callBundle = null;
        }
        this.switchedToLoop = false;
        this.startTimeMs = SystemClock.uptimeMillis();
        String roleId = (cfg.callRoleId != null && !cfg.callRoleId.isEmpty()) ? cfg.callRoleId : "gemini";
        String actId = (resolvedActionId != null && !resolvedActionId.isEmpty()) ? resolvedActionId : "call_peek";
        FluidAnimClip.CallAnimBundle bundle = FluidAnimClip.loadCall(getContext(), roleId, actId);
        if (bundle == null) {
            bundle = FluidAnimClip.loadCall(getContext(), "gemini", "call_peek");
        }
        CallTakeoverDetector.CallInfo mockInfo = new CallTakeoverDetector.CallInfo(
                "preview",
                "com.android.incallui",
                CallTakeoverDetector.TYPE_SYSTEM_PHONE,
                "系统电话",
                "来电预览",
                "手机来电 · 外屏沉浸接管",
                cfg.callColor,
                false,
                null, null, null, null, null
        );
        bindCall(mockInfo, null, null, null, bundle);
    }

    public void setUprightDegrees(int deg) {
        this.uprightDegrees = (deg < 0) ? -1 : (((deg % 360) + 360) % 360);
        invalidate();
    }

    public void setCallActionListener(CallActionListener listener) {
        this.actionListener = listener;
    }

    public void bindCall(
            CallTakeoverDetector.CallInfo info,
            Bitmap appIcon,
            Bitmap callerAvatar,
            Drawable peekPetDrawable) {
        bindCall(info, appIcon, callerAvatar, peekPetDrawable, null);
    }

    public void bindCall(
            CallTakeoverDetector.CallInfo info,
            Bitmap appIcon,
            Bitmap callerAvatar,
            Drawable peekPetDrawable,
            FluidAnimClip.CallAnimBundle bundle) {
        this.callInfo = info;
        if (appIcon != null && !appIcon.isRecycled()) {
            this.appIconBitmap = appIcon;
        }
        if (callerAvatar != null && !callerAvatar.isRecycled()) {
            this.callerAvatarBitmap = callerAvatar;
        }
        if (bundle != null) {
            if (this.callBundle != null && this.callBundle != bundle) {
                this.callBundle.stopAll();
            }
            this.callBundle = bundle;
            this.switchedToLoop = false;
            if (bundle.introDrawable != null) {
                bundle.introDrawable.setCallback(this);
                if (Build.VERSION.SDK_INT >= 28 && bundle.introDrawable instanceof AnimatedImageDrawable) {
                    ((AnimatedImageDrawable) bundle.introDrawable).setRepeatCount(0);
                    ((AnimatedImageDrawable) bundle.introDrawable).start();
                }
            } else if (bundle.loopDrawable != null) {
                this.switchedToLoop = true;
                startLoopDrawable(bundle.loopDrawable);
            }
        }
        if (peekPetDrawable != null && this.petDrawable == null) {
            this.petDrawable = peekPetDrawable;
            if (Build.VERSION.SDK_INT >= 28 && peekPetDrawable instanceof AnimatedImageDrawable) {
                ((AnimatedImageDrawable) peekPetDrawable).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                ((AnimatedImageDrawable) peekPetDrawable).start();
            }
        }
        if (!running) {
            running = true;
            startTimeMs = SystemClock.uptimeMillis();
        }
        postInvalidateOnAnimation();
    }

    private void startLoopDrawable(Drawable d) {
        if (d == null) return;
        d.setCallback(this);
        if (Build.VERSION.SDK_INT >= 28 && d instanceof AnimatedImageDrawable) {
            ((AnimatedImageDrawable) d).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
            ((AnimatedImageDrawable) d).start();
        }
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return super.verifyDrawable(who)
                || who == petDrawable
                || (callBundle != null && (who == callBundle.introDrawable || who == callBundle.loopDrawable));
    }

    public void stopAndRelease() {
        running = false;
        if (callBundle != null) {
            callBundle.stopAll();
            callBundle = null;
        }
        if (Build.VERSION.SDK_INT >= 28 && petDrawable instanceof AnimatedImageDrawable) {
            try { ((AnimatedImageDrawable) petDrawable).stop(); } catch (Throwable ignored) {}
        }
        petDrawable = null;
        actionListener = null;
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

    private float[] mapPointToViewer(float x, float y, int rawW, int rawH, int rot) {
        switch (rot) {
            case 90:  return new float[]{y, rawW - x};
            case 180: return new float[]{rawW - x, rawH - y};
            case 270: return new float[]{rawH - y, x};
            default:  return new float[]{x, y};
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (miniPreviewMode || event == null) return false;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return false;

        float[] vp = mapPointToViewer(event.getX(), event.getY(), w, h, lastViewerRot);
        float vx = vp[0];
        float vy = vp[1];
        float hitR = btnRadius * 1.48f;

        int hit = 0;
        if (Math.hypot(vx - decBtnX, vy - decBtnY) <= hitR) {
            hit = 1;
        } else if (Math.hypot(vx - accBtnX, vy - accBtnY) <= hitR) {
            hit = 2;
        }

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressedTarget = hit;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressedTarget != hit) {
                    pressedTarget = hit;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                int fired = (pressedTarget != 0 && pressedTarget == hit) ? pressedTarget : 0;
                pressedTarget = 0;
                invalidate();
                if (fired == 1 && actionListener != null) {
                    actionListener.onDecline();
                } else if (fired == 2 && actionListener != null) {
                    actionListener.onAccept();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressedTarget = 0;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int rawW = getWidth();
        int rawH = getHeight();
        if (rawW <= 0 || rawH <= 0) return;

        // 纯黑 OLED 背景
        canvas.drawColor(Color.BLACK);

        DisplayCutout cutout = null;
        if (!miniPreviewMode && Build.VERSION.SDK_INT >= 28) {
            WindowInsets wi = getRootWindowInsets();
            if (wi != null) cutout = wi.getDisplayCutout();
        }
        CameraGeometry rawGeo = CameraGeometry.resolve(rawW, rawH, cutout, cfg.caseFit, cfg.fineRadiusNudge);

        int rot = miniPreviewMode ? 0 : resolveViewerCanvasRotation();
        lastViewerRot = rot;

        boolean swapWH = (rot == 90 || rot == 270);
        float vw = swapWH ? rawH : rawW;
        float vh = swapWH ? rawW : rawH;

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

        // 将双摄物理中心映射到 viewer 坐标系
        float[] c1 = mapPointToViewer(rawGeo.cx1, rawGeo.cy1, rawW, rawH, rot);
        float[] c2 = mapPointToViewer(rawGeo.cx2, rawGeo.cy2, rawW, rawH, rot);
        float cx1 = c1[0], cy1 = c1[1];
        float cx2 = c2[0], cy2 = c2[1];
        float capR = rawGeo.ringRadius;

        float capMinX = Math.min(cx1, cx2) - capR;
        float capMaxX = Math.max(cx1, cx2) + capR;
        float capMinY = Math.min(cy1, cy2) - capR;
        float capMaxY = Math.max(cy1, cy2) + capR;
        float capMidX = (capMinX + capMaxX) * 0.5f;
        float capMidY = (capMinY + capMaxY) * 0.5f;
        boolean camOnLeft = capMidX < vw * 0.5f;
        boolean camOnBottom = capMidY > vh * 0.5f;

        int accent = cfg != null ? cfg.callColor : (callInfo != null ? callInfo.accentColor : 0xFF22C55E);
        int rA = Color.red(accent), gA = Color.green(accent), bA = Color.blue(accent);

        long now = SystemClock.uptimeMillis();
        float elapsedSec = (now - startTimeMs) / 1000f;
        float loopT = (elapsedSec % 2.88f) / 2.88f;
        float phase = (float) (loopT * Math.PI * 2.0);
        float s = Math.min(vw, vh) / 1208f;

        // 1. 纯黑上的局部翡翠/主题极光晕染
        paint.reset();
        paint.setAntiAlias(true);
        RadialGradient aura1 = new RadialGradient(
                capMidX, capMidY, Math.max(vw, vh) * 0.42f,
                new int[]{Color.argb(66, rA, gA, bA), Color.argb(18, rA, gA, bA), Color.TRANSPARENT},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        paint.setShader(aura1);
        canvas.drawRect(0, 0, vw, vh, paint);
        paint.setShader(null);

        // 2. 双摄连体大胶囊：3 层交错扩张声波涟漪
        paint.setStyle(Paint.Style.STROKE);
        for (int k = 0; k < 3; k++) {
            float p = (loopT + k / 3f) % 1f;
            float expand = p * 230f * s;
            int alpha = (int) (Math.pow(1f - p, 1.45) * 160f);
            paint.setColor(Color.argb(Math.max(0, Math.min(255, alpha)),
                    Math.min(255, rA + 40), Math.min(255, gA + 40), Math.min(255, bA + 40)));
            paint.setStrokeWidth(Math.max(2f, (6.5f - p * 4f) * s));
            tmpRect.set(capMinX - expand, capMinY - expand, capMaxX + expand, capMaxY + expand);
            canvas.drawRoundRect(tmpRect, capR + expand, capR + expand, paint);
        }

        // 构造双摄胶囊裁剪路径（用于把萌宠贴边裁切藏入胶囊光环后方）
        capsulePath.reset();
        tmpRect.set(capMinX, capMinY, capMaxX, capMaxY);
        capsulePath.addRoundRect(tmpRect, capR, capR, Path.Direction.CW);

        // 预先计算底部双按钮坐标（供举听筒/欢呼招手精准居中锚定在接听与拒绝键中间上方！）
        btnRadius = 94f * s;
        float btnY = vh * 0.825f;
        if (!camOnBottom) {
            decBtnX = vw * 0.27f;
            accBtnX = vw * 0.73f;
        } else if (camOnLeft) {
            decBtnX = capMaxX + (vw - capMaxX) * 0.28f;
            accBtnX = capMaxX + (vw - capMaxX) * 0.74f;
        } else {
            decBtnX = capMinX * 0.28f;
            accBtnX = capMinX * 0.74f;
        }
        float btnMidX = (decBtnX + accBtnX) * 0.5f;

        // 3. 萌宠锚定：扒镜探头贴双摄边缘；举听筒/欢呼招手居中立于接听与拒绝键中间上方！
        Drawable activePet = petDrawable;
        Bitmap activeMp4Bmp = null;
        boolean useFluidBundle = false;
        boolean centerAboveButtons = false;
        if (callBundle != null) {
            long elapsedMs = now - startTimeMs;
            if (callBundle.isMp4()) {
                activeMp4Bmp = callBundle.getFrameAt(elapsedMs);
                if (activeMp4Bmp != null && !activeMp4Bmp.isRecycled()) {
                    useFluidBundle = true;
                    centerAboveButtons = !"call_peek".equals(callBundle.actionId);
                }
            } else {
                if (!switchedToLoop && callBundle.loopDrawable != null
                        && (callBundle.introDrawable == null || elapsedMs >= callBundle.introMs)) {
                    switchedToLoop = true;
                    if (Build.VERSION.SDK_INT >= 28 && callBundle.introDrawable instanceof AnimatedImageDrawable) {
                        try { ((AnimatedImageDrawable) callBundle.introDrawable).stop(); } catch (Throwable ignored) {}
                    }
                    startLoopDrawable(callBundle.loopDrawable);
                }
                Drawable chosen = switchedToLoop ? callBundle.loopDrawable : callBundle.introDrawable;
                if (chosen != null) {
                    activePet = chosen;
                    useFluidBundle = true;
                    centerAboveButtons = !"call_peek".equals(callBundle.actionId);
                }
            }
        }

        if (activeMp4Bmp != null || activePet != null) {
            float dw = Math.max(1, useFluidBundle ? callBundle.width : activePet.getIntrinsicWidth());
            float dh = Math.max(1, useFluidBundle ? callBundle.height : activePet.getIntrinsicHeight());
            if (centerAboveButtons) {
                // 举听筒 / 欢呼招手：按真实角色身高 charExtent 统一缩放（杜绝因画布留白不同导致欢呼比举听筒小一号！），
                // 并放大至饱满比例（470*s），居中立于接听键与拒绝键中间上方！
                float charExt = (useFluidBundle && callBundle.charExtent > 10f) ? callBundle.charExtent : dh;
                float drawScale = (470f * s) / charExt;
                float maxScaleW = (vw * 0.68f) / dw;
                float maxScaleH = (vh * 0.40f) / dh;
                drawScale = Math.min(drawScale, Math.min(maxScaleW, maxScaleH));
                float targetW = dw * drawScale;
                float targetH = dh * drawScale;
                float petBottomY = btnY - btnRadius * 0.36f;
                float petTopY = petBottomY - targetH;
                canvas.save();
                canvas.clipOutPath(capsulePath);
                if (activeMp4Bmp != null) {
                    tmpSrc.set(0, 0, activeMp4Bmp.getWidth(), activeMp4Bmp.getHeight());
                    tmpDst.set(btnMidX - targetW * 0.5f, petTopY, btnMidX + targetW * 0.5f, petBottomY);
                    canvas.drawBitmap(activeMp4Bmp, tmpSrc, tmpDst, petBmpPaint);
                } else {
                    activePet.setBounds(
                            Math.round(btnMidX - targetW * 0.5f),
                            Math.round(petTopY),
                            Math.round(btnMidX + targetW * 0.5f),
                            Math.round(petBottomY));
                    activePet.draw(canvas);
                }
                canvas.restore();
            } else {
                // 扒镜探头：紧贴双摄胶囊外边缘探出
                float targetH = Math.min((capMaxY - capMinY) * 0.66f, 430f * s);
                float targetW = targetH * (dw / dh);
                float bobY = useFluidBundle ? 0f : (float) Math.sin(phase) * 9f * s;
                float tiltDeg = useFluidBundle ? 0f : (float) Math.sin(phase - 0.5) * 2.4f;

                canvas.save();
                canvas.clipOutPath(capsulePath);
                float anchorX = camOnLeft ? (capMaxX - 18f * s) : (capMinX + 18f * s);
                float anchorY = capMidY + bobY;
                canvas.translate(anchorX, anchorY);
                if (!camOnLeft) {
                    canvas.scale(-1f, 1f);
                }
                if (Math.abs(tiltDeg) > 0.05f) {
                    canvas.rotate(tiltDeg, 0f, 0f);
                }
                if (activeMp4Bmp != null) {
                    tmpSrc.set(0, 0, activeMp4Bmp.getWidth(), activeMp4Bmp.getHeight());
                    tmpDst.set(0f, -targetH * 0.5f, targetW, targetH * 0.5f);
                    canvas.drawBitmap(activeMp4Bmp, tmpSrc, tmpDst, petBmpPaint);
                } else {
                    activePet.setBounds(0, (int) (-targetH * 0.5f), (int) targetW, (int) (targetH * 0.5f));
                    activePet.draw(canvas);
                }
                canvas.restore();
            }
        }

        // 迷你预览模式下绘制逼真 MIX Flip 物理双摄黑镜与钢圈，还原真机观感
        if (miniPreviewMode) {
            paint.reset();
            paint.setAntiAlias(true);
            float[] mxs = {cx1, cx2};
            float[] mys = {cy1, cy2};
            for (int i = 0; i < 2; i++) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFF14171F);
                canvas.drawCircle(mxs[i], mys[i], rawGeo.lensRadius * 1.06f, paint);
                paint.setColor(0xFF06070A);
                canvas.drawCircle(mxs[i], mys[i], rawGeo.lensRadius * 0.82f, paint);
                paint.setColor(0xFF1E293B);
                canvas.drawCircle(mxs[i] - rawGeo.lensRadius * 0.22f, mys[i] - rawGeo.lensRadius * 0.22f,
                        rawGeo.lensRadius * 0.14f, paint);
            }
        }

        // 4. 双摄连体大胶囊发光主光环（叠画在萌宠边缘上方，物理贴合更真实）
        float glowPulse = 0.85f + 0.15f * (float) Math.sin(phase * 2f);
        glowPaint.reset();
        glowPaint.setAntiAlias(true);
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeWidth(16f * s);
        glowPaint.setColor(Color.argb((int) (135 * glowPulse), rA, gA, bA));
        tmpRect.set(capMinX, capMinY, capMaxX, capMaxY);
        canvas.drawRoundRect(tmpRect, capR, capR, glowPaint);

        glowPaint.setStrokeWidth(6.5f * s);
        glowPaint.setColor(Color.argb(255,
                Math.min(255, rA + 150), Math.min(255, gA + 150), Math.min(255, bA + 150)));
        canvas.drawRoundRect(tmpRect, capR, capR, glowPaint);

        // 5. 来电人信息列（自动落在无摄像头的宽敞半屏；底部居中站立动作时略微上提留足呼吸空间）
        float infoCx = camOnLeft ? ((capMaxX + vw) * 0.5f + 46f * s) : (capMinX * 0.5f - 46f * s);
        float topBase = vh * (centerAboveButtons ? 0.068f : 0.095f);

        // 顶部来源徽标：App 图标 + "微信语音来电"
        String srcLabel = callInfo != null ? callInfo.sourceLabel : "微信语音来电";
        titlePaint.setTextSize(46f * s);
        titlePaint.setColor(Color.rgb(
                Math.min(255, rA + 125), Math.min(255, gA + 65), Math.min(255, bA + 90)));
        float labelW = titlePaint.measureText(srcLabel);
        float iconSz = 52f * s;
        float gap = 16f * s;
        float headerTotalW = (appIconBitmap != null ? iconSz + gap : 0f) + labelW;
        float hx = infoCx - headerTotalW * 0.5f;
        if (appIconBitmap != null && !appIconBitmap.isRecycled()) {
            tmpSrc.set(0, 0, appIconBitmap.getWidth(), appIconBitmap.getHeight());
            tmpDst.set(hx, topBase - iconSz * 0.78f, hx + iconSz, topBase + iconSz * 0.22f);
            canvas.drawBitmap(appIconBitmap, tmpSrc, tmpDst, null);
            hx += iconSz + gap;
        }
        canvas.drawText(srcLabel, hx, topBase, titlePaint);

        // 发光脉冲来电头像
        float avCy = topBase + 195f * s;
        float avR = 102f * s;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        for (int k = 0; k < 2; k++) {
            float p = (loopT + k * 0.5f) % 1f;
            float rr = avR + 8f * s + p * 52f * s;
            int aa = (int) ((1f - p) * 165f);
            paint.setColor(Color.argb(Math.max(0, aa),
                    Math.min(255, rA + 40), Math.min(255, gA + 40), Math.min(255, bA + 40)));
            paint.setStrokeWidth(4f * s);
            canvas.drawCircle(infoCx, avCy, rr, paint);
        }

        // 头像底圆与内容
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF263038);
        canvas.drawCircle(infoCx, avCy, avR, paint);

        if (callerAvatarBitmap != null && !callerAvatarBitmap.isRecycled()) {
            canvas.save();
            avatarClipPath.reset();
            avatarClipPath.addCircle(infoCx, avCy, avR - 2f * s, Path.Direction.CW);
            canvas.clipPath(avatarClipPath);
            tmpSrc.set(0, 0, callerAvatarBitmap.getWidth(), callerAvatarBitmap.getHeight());
            tmpDst.set(infoCx - avR, avCy - avR, infoCx + avR, avCy + avR);
            canvas.drawBitmap(callerAvatarBitmap, tmpSrc, tmpDst, null);
            canvas.restore();
        } else {
            // 极简人形矢量剪影兜底
            paint.setColor(0xFFD6E0EA);
            canvas.drawCircle(infoCx, avCy - 18f * s, 34f * s, paint);
            canvas.save();
            avatarClipPath.reset();
            avatarClipPath.addCircle(infoCx, avCy, avR - 2f * s, Path.Direction.CW);
            canvas.clipPath(avatarClipPath);
            tmpRect.set(infoCx - 66f * s, avCy + 24f * s, infoCx + 66f * s, avCy + 132f * s);
            canvas.drawOval(tmpRect, paint);
            canvas.restore();
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4.5f * s);
        paint.setColor(Color.argb(230, Math.min(255, rA + 100), Math.min(255, gA + 65), Math.min(255, bA + 85)));
        canvas.drawCircle(infoCx, avCy, avR, paint);

        // 来电人姓名
        float maxTextW = Math.max(280f * s, (camOnLeft ? (vw - capMaxX) : capMinX) - 60f * s);
        String rawName = callInfo != null ? callInfo.callerName : "微信来电";
        namePaint.setTextSize(82f * s);
        CharSequence ellName = TextUtils.ellipsize(rawName, namePaint, maxTextW, TextUtils.TruncateAt.END);
        float nameW = namePaint.measureText(ellName, 0, ellName.length());
        float nameY = avCy + avR + 108f * s;
        canvas.drawText(ellName, 0, ellName.length(), infoCx - nameW * 0.5f, nameY, namePaint);

        // 11 柱动态声浪频谱
        float eqY = nameY + 68f * s;
        int numBars = 11;
        float barW = 10f * s;
        float barGap = 14f * s;
        float eqTotalW = numBars * barW + (numBars - 1) * barGap;
        float eqX0 = infoCx - eqTotalW * 0.5f;
        paint.setStyle(Paint.Style.FILL);
        for (int b = 0; b < numBars; b++) {
            float dist = Math.abs(b - (numBars - 1) * 0.5f) / ((numBars - 1) * 0.5f);
            float env = 1f - 0.65f * (float) Math.pow(dist, 1.4);
            float wave = 0.5f + 0.5f * (float) Math.sin(phase * 2f + b * 0.85f);
            float bh = (16f + 56f * wave) * env * s;
            float bx = eqX0 + b * (barW + barGap);
            paint.setColor((b % 2 == 0)
                    ? Color.argb(240, Math.min(255, rA + 65), Math.min(255, gA + 55), Math.min(255, bA + 60))
                    : Color.argb(215, rA, gA, bA));
            tmpRect.set(bx, eqY - bh * 0.5f, bx + barW, eqY + bh * 0.5f);
            canvas.drawRoundRect(tmpRect, barW * 0.5f, barW * 0.5f, paint);
        }

        // 副标题
        String rawSub = callInfo != null ? callInfo.subtitle : "邀请你进行语音通话...";
        subPaint.setTextSize(34f * s);
        CharSequence ellSub = TextUtils.ellipsize(rawSub, subPaint, maxTextW, TextUtils.TruncateAt.END);
        float subW = subPaint.measureText(ellSub, 0, ellSub.length());
        canvas.drawText(ellSub, 0, ellSub.length(), infoCx - subW * 0.5f, eqY + 76f * s, subPaint);

        // 6. 底部极简双按钮（坐标已于上方预先计算，直接绘制）
        decBtnY = btnY;
        accBtnY = btnY;

        // 挂断按钮（红）
        float decScale = (pressedTarget == 1) ? 0.90f : 1.0f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFEE423A);
        canvas.drawCircle(decBtnX, decBtnY, btnRadius * decScale, paint);
        drawHandsetGlyph(canvas, decBtnX, decBtnY, btnRadius * 0.48f * decScale, 0f);

        // 接听按钮（主题绿 + 双层呼吸邀请环）
        paint.setStyle(Paint.Style.STROKE);
        for (int k = 0; k < 2; k++) {
            float p = (loopT + k * 0.5f) % 1f;
            float rr = btnRadius + 6f * s + p * 52f * s;
            int aa = (int) ((1f - p) * 185f);
            paint.setColor(Color.argb(Math.max(0, aa),
                    Math.min(255, rA + 40), Math.min(255, gA + 40), Math.min(255, bA + 40)));
            paint.setStrokeWidth(4.2f * s);
            canvas.drawCircle(accBtnX, accBtnY, rr, paint);
        }
        float accBreath = 1f + 0.035f * (float) Math.sin(phase * 2f);
        float accScale = (pressedTarget == 2) ? 0.90f : accBreath;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF18C462);
        canvas.drawCircle(accBtnX, accBtnY, btnRadius * accScale, paint);
        float handsetWiggle = (float) Math.sin(phase * 2f) * 6f;
        drawHandsetGlyph(canvas, accBtnX, accBtnY, btnRadius * 0.48f * accScale, -135f + handsetWiggle);

        // 底部提示文字
        String hint = "接听后自动进入通话 · 音量键静音";
        hintPaint.setTextSize(30f * s);
        float hintW = hintPaint.measureText(hint);
        float hintCx = !camOnBottom ? vw * 0.5f : (decBtnX + accBtnX) * 0.5f;
        canvas.drawText(hint, hintCx - hintW * 0.5f, vh * 0.945f, hintPaint);

        canvas.restore();

        if (running) {
            postInvalidateOnAnimation();
        }
    }

    /** 矢量听筒图标（0°=挂断水平朝下，-135°=接听斜向上） */
    private void drawHandsetGlyph(Canvas canvas, float cx, float cy, float r, float angleDeg) {
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(angleDeg);

        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * 0.34f);
        paint.setStrokeCap(Paint.Cap.ROUND);

        tmpRect.set(-r * 0.92f, -r * 0.25f, r * 0.92f, r * 1.18f);
        canvas.drawArc(tmpRect, 208f, 124f, false, paint);

        paint.setStyle(Paint.Style.FILL);
        float earW = r * 0.42f;
        float earH = r * 0.36f;
        tmpRect.set(-r * 0.94f, -r * 0.04f, -r * 0.94f + earW, -r * 0.04f + earH);
        canvas.drawRoundRect(tmpRect, earH * 0.35f, earH * 0.35f, paint);
        tmpRect.set(r * 0.94f - earW, -r * 0.04f, r * 0.94f, -r * 0.04f + earH);
        canvas.drawRoundRect(tmpRect, earH * 0.35f, earH * 0.35f, paint);

        canvas.restore();
    }
}
