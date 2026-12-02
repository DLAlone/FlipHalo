package com.fliphalo.app.core;

import android.graphics.Rect;
import android.os.Build;
import android.view.DisplayCutout;

import java.util.List;

/**
 * MIX Flip 1 (ruyi) / MIX Flip 2 (bixi) 物理双摄自动几何解析器。
 *
 * 实测物理参数（外屏 1208 × 1392，系统 DisplayCutout 398 × 728）：
 * - MIX Flip 1 (ruyi)：双摄圆心 X=199px, 上摄 Y=182px, 下摄 Y=546px, 光学镜孔 R≈138px, 标准环 R=166px
 * - MIX Flip 2 (bixi)：双摄圆心 X=201px, 上摄 Y=199.25px, 下摄 Y=560px, 标准环 R=166px
 *
 * 运行时优先直接读取系统 DisplayCutout 实时挖孔矩形，并自动适配当前旋转方向与 3 档保护壳贴合预设，
 * 实现零手动校准、开箱精准套合双摄。
 */
public final class CameraGeometry {

    public static final float REF_W = 1208f;
    public static final float REF_H = 1392f;
    public static final float REF_CUTOUT_W = 398f;
    public static final float REF_CUTOUT_H = 728f;
    public static final float REF_BASE_RING_R = 166f;
    public static final float REF_OPTICAL_LENS_R = 136f;

    public final float cx1;
    public final float cy1;
    public final float cx2;
    public final float cy2;
    public final float lensRadius;
    public final float ringRadius;
    public final float cutoutLeft;
    public final float cutoutTop;
    public final float cutoutRight;
    public final float cutoutBottom;
    public final boolean cameraOnRight;
    public final boolean cameraOnBottom;
    public final boolean horizontalPair;

    private CameraGeometry(
            float cx1, float cy1,
            float cx2, float cy2,
            float lensRadius, float ringRadius,
            float cutoutLeft, float cutoutTop, float cutoutRight, float cutoutBottom,
            boolean cameraOnRight, boolean cameraOnBottom, boolean horizontalPair) {
        this.cx1 = cx1;
        this.cy1 = cy1;
        this.cx2 = cx2;
        this.cy2 = cy2;
        this.lensRadius = lensRadius;
        this.ringRadius = ringRadius;
        this.cutoutLeft = cutoutLeft;
        this.cutoutTop = cutoutTop;
        this.cutoutRight = cutoutRight;
        this.cutoutBottom = cutoutBottom;
        this.cameraOnRight = cameraOnRight;
        this.cameraOnBottom = cameraOnBottom;
        this.horizontalPair = horizontalPair;
    }

    public static boolean isBixi() {
        String dev = Build.DEVICE != null ? Build.DEVICE : "";
        return "bixi".equalsIgnoreCase(dev);
    }

    public static String deviceDisplayName() {
        String dev = Build.DEVICE != null ? Build.DEVICE : "";
        if ("bixi".equalsIgnoreCase(dev)) return "MIX Flip 2";
        return "MIX Flip";
    }

    /**
     * 自动解析双摄物理几何位置。
     *
     * @param viewW          当前画布宽（px）
     * @param viewH          当前画布高（px）
     * @param cutout         系统 WindowInsets 中的真实 DisplayCutout（迷你预览模式下传 null）
     * @param caseFit        保护壳档位：0=裸机贴合 / 1=钢圈保护壳(默认) / 2=加厚保护壳
     * @param fineRadiusPx   隐藏级微调（基于 1208 基准宽度的像素偏移 -12..+12，默认 0）
     */
    public static CameraGeometry resolve(
            int viewW, int viewH, DisplayCutout cutout, int caseFit, int fineRadiusPx) {
        float w = Math.max(1f, viewW);
        float h = Math.max(1f, viewH);
        boolean bixi = isBixi();

        // 优先从系统 DisplayCutout 中定位外屏双摄挖孔区
        Rect bestCutout = findDualCameraCutout(cutout, viewW, viewH);

        float cx1, cy1, cx2, cy2, lensR, baseRingR;
        float cL, cT, cR, cB;
        boolean horizPair = false;

        if (bestCutout != null) {
            cL = bestCutout.left;
            cT = bestCutout.top;
            cR = bestCutout.right;
            cB = bestCutout.bottom;
            float cw = Math.max(1f, cR - cL);
            float ch = Math.max(1f, cB - cT);

            if (ch >= cw) {
                // 竖排双摄（外屏自然正立 0° 或倒立 180°）
                horizPair = false;
                boolean onTopLeft = (cL + cR) * 0.5f < w * 0.5f && (cT + cB) * 0.5f < h * 0.5f;
                float scaleX = cw / REF_CUTOUT_W;
                float scaleY = ch / REF_CUTOUT_H;
                if (bixi && onTopLeft) {
                    cx1 = cx2 = cL + (REF_W - 1007f) * scaleX;
                    cy1 = cT + (REF_H - 1192.75f) * scaleY;
                    cy2 = cT + (REF_H - 832f) * scaleY;
                } else if (bixi && !onTopLeft) {
                    cx1 = cx2 = cR - (REF_W - 1007f) * scaleX;
                    cy1 = cT + (832f - 664f) * scaleY;
                    cy2 = cT + (1192.75f - 664f) * scaleY;
                } else {
                    float q = ch * 0.25f;
                    cx1 = cx2 = (cL + cR) * 0.5f;
                    cy1 = cT + q;
                    cy2 = cB - q;
                }
                lensR = cw * (REF_OPTICAL_LENS_R / REF_CUTOUT_W);
                baseRingR = cw * (REF_BASE_RING_R / REF_CUTOUT_W);
            } else {
                // 横排双摄（横屏 90° / 270° 旋转态）
                horizPair = true;
                float q = cw * 0.25f;
                cy1 = cy2 = (cT + cB) * 0.5f;
                cx1 = cL + q;
                cx2 = cR - q;
                lensR = ch * (REF_OPTICAL_LENS_R / REF_CUTOUT_W);
                baseRingR = ch * (REF_BASE_RING_R / REF_CUTOUT_W);
            }
        } else {
            // 预览卡片或无 Cutout 时，直接采用 MIX Flip 实测 1208×1392 标准几何按比例映射
            float sx = w / REF_W;
            float sy = h / REF_H;
            cL = 0f;
            cT = 0f;
            cR = REF_CUTOUT_W * sx;
            cB = REF_CUTOUT_H * sy;
            if (bixi) {
                cx1 = cx2 = (REF_W - 1007f) * sx;       // 201px
                cy1 = (REF_H - 1192.75f) * sy;          // 199.25px
                cy2 = (REF_H - 832f) * sy;              // 560px
            } else {
                cx1 = cx2 = 199f * sx;                  // 199px (398 / 2)
                cy1 = 182f * sy;                        // 182px (728 / 4)
                cy2 = 546f * sy;                        // 546px (728 * 3 / 4)
            }
            float sMin = Math.min(sx, sy);
            lensR = REF_OPTICAL_LENS_R * sMin;
            baseRingR = REF_BASE_RING_R * sMin;
        }

        // 3 档保护壳贴合预设（基于实测 166px 基准环安全缩放，兼顾钢圈露光与双镜间距）
        float fitFactor;
        switch (caseFit) {
            case HaloConfig.CASE_BARE:
                fitFactor = 0.945f; // ~157px：紧贴裸机镜头金属圈
                break;
            case HaloConfig.CASE_THICK:
                fitFactor = 1.055f; // ~175px：适配厚钢圈/加高保护壳，仍保留安全边距不裁切
                break;
            case HaloConfig.CASE_STEEL:
            default:
                fitFactor = 1.015f; // ~168.5px：默认精准绕开常见金属钢圈外沿
                break;
        }

        float scaleForFine = Math.min(w / REF_W, h / REF_H);
        float targetR = baseRingR * fitFactor + fineRadiusPx * scaleForFine;

        // 物理安全钳位：确保光环既不被镜头玻璃吞没，也不会超出屏幕外边或两镜紧贴挤压
        float distHalf = (float) (Math.hypot(cx2 - cx1, cy2 - cy1) * 0.5);
        float edgeLimit = Math.min(
                Math.min(cx1, w - cx1),
                Math.min(cy1, h - cy2));
        float safeGap = 8f * scaleForFine;
        float maxSafeR = Math.min(distHalf - safeGap, Math.max(lensR + 6f, edgeLimit - safeGap * 0.5f));
        float minSafeR = lensR + 3f;
        if (maxSafeR < minSafeR) maxSafeR = minSafeR;
        float finalR = Math.max(minSafeR, Math.min(maxSafeR, targetR));

        boolean onRight = ((cx1 + cx2) * 0.5f) > (w * 0.5f);
        boolean onBottom = ((cy1 + cy2) * 0.5f) > (h * 0.5f);
        return new CameraGeometry(
                cx1, cy1, cx2, cy2,
                lensR, finalR,
                cL, cT, cR, cB,
                onRight, onBottom, horizPair);
    }

    /**
     * 将物理屏幕坐标系下的双摄几何，映射到“观众正立视角画布”（经 canvasRotDeg 顺时针旋转后的逻辑画布）。
     * 这样角色永远对人眼正立，同时能精确感知物理双摄当前落在左上 / 右下 / 右上 / 左下哪一个角落。
     */
    public CameraGeometry rotatedForViewer(int rawW, int rawH, int canvasRotDeg) {
        int rot = ((canvasRotDeg % 360) + 360) % 360;
        if (rot == 0) return this;

        float ncx1, ncy1, ncx2, ncy2;
        float rL, rT, rR, rB;
        float vw, vh;

        if (rot == 180) {
            vw = rawW;
            vh = rawH;
            ncx1 = rawW - cx1;
            ncy1 = rawH - cy1;
            ncx2 = rawW - cx2;
            ncy2 = rawH - cy2;
            rL = rawW - cutoutRight;
            rT = rawH - cutoutBottom;
            rR = rawW - cutoutLeft;
            rB = rawH - cutoutTop;
        } else if (rot == 90) {
            // Canvas: translate(rawW, 0) + rotate(90) => dx = rawW - vy, dy = vx => vx = dy, vy = rawW - dx
            vw = rawH;
            vh = rawW;
            ncx1 = cy1;
            ncy1 = rawW - cx1;
            ncx2 = cy2;
            ncy2 = rawW - cx2;
            rL = cutoutTop;
            rT = rawW - cutoutRight;
            rR = cutoutBottom;
            rB = rawW - cutoutLeft;
        } else {
            // rot == 270: Canvas: translate(0, rawH) + rotate(270) => dx = vy, dy = rawH - vx => vx = rawH - dy, vy = dx
            vw = rawH;
            vh = rawW;
            ncx1 = rawH - cy1;
            ncy1 = cx1;
            ncx2 = rawH - cy2;
            ncy2 = cx2;
            rL = rawH - cutoutBottom;
            rT = cutoutLeft;
            rR = rawH - cutoutTop;
            rB = cutoutRight;
        }

        boolean horiz = Math.abs(ncx2 - ncx1) >= Math.abs(ncy2 - ncy1);
        // 规范化镜头顺序：横排时保证 (cx1,cy1) 在左、(cx2,cy2) 在右；竖排时保证 (cx1,cy1) 在上、(cx2,cy2) 在下
        if ((horiz && ncx1 > ncx2) || (!horiz && ncy1 > ncy2)) {
            float tx = ncx1; ncx1 = ncx2; ncx2 = tx;
            float ty = ncy1; ncy1 = ncy2; ncy2 = ty;
        }

        boolean onRight = ((ncx1 + ncx2) * 0.5f) > (vw * 0.5f);
        boolean onBottom = ((ncy1 + ncy2) * 0.5f) > (vh * 0.5f);
        return new CameraGeometry(
                ncx1, ncy1, ncx2, ncy2,
                lensRadius, ringRadius,
                Math.min(rL, rR), Math.min(rT, rB), Math.max(rL, rR), Math.max(rT, rB),
                onRight, onBottom, horiz);
    }

    private static Rect findDualCameraCutout(DisplayCutout cutout, int viewW, int viewH) {
        if (cutout == null) return null;
        List<Rect> rects = cutout.getBoundingRects();
        if (rects == null || rects.isEmpty()) return null;
        Rect best = null;
        long bestArea = 0L;
        for (Rect r : rects) {
            if (r == null || r.isEmpty()) continue;
            long area = (long) r.width() * r.height();
            // 过滤掉内屏顶部小圆孔（内屏挖孔仅 ~86×146，而外屏双摄挖孔为 398×728 占宽 > 22%）
            float minDim = Math.min(r.width(), r.height());
            float maxDim = Math.max(r.width(), r.height());
            boolean looksLikeDualCamera = (minDim >= viewW * 0.20f) && (maxDim >= viewH * 0.30f);
            if (looksLikeDualCamera && area > bestArea) {
                bestArea = area;
                best = r;
            }
        }
        return best;
    }
}
