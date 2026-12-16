package com.fliphalo.app.engine;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

/**
 * 新版 24fps 透明动图 WebP + 逐帧刚体 OBB 图标追踪数据结构（v1.0.4）：
 * - 消息通知采用 WebpFrameDecoder 单时钟逐帧硬锁，角色帧号 k 与图标坐标 timeline[k] 100% 同源同步，0 果冻感；
 * - 支持 v2 刚体 OBB 轨道 [cx, cy, w, h, angleDeg]（向下兼容旧 3 元 [cx, cy, size]）；
 * - 来电秀保留 intro 亮相 + loop 无缝循环。
 */
public final class FluidAnimClip {

    public static final class IconFrame {
        public final int startMs;
        public final int durationMs;
        public final boolean hasIcon;
        public final float x;
        public final float y;
        public final float w;
        public final float h;
        public final float angleDeg;

        public IconFrame(int startMs, int durationMs, boolean hasIcon,
                         float x, float y, float w, float h, float angleDeg) {
            this.startMs = startMs;
            this.durationMs = durationMs;
            this.hasIcon = hasIcon;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.angleDeg = angleDeg;
        }
    }

    public final WebpFrameDecoder decoder;
    public final Mp4FrameDecoder mp4Decoder;
    public final int width;
    public final int height;
    public final long totalMs;
    public final float charExtent;
    public final boolean flushLeft;
    public final boolean flushRight;
    public final boolean flushTop;
    public final boolean flushBottom;
    public final IconFrame[] timeline;

    private FluidAnimClip(
            WebpFrameDecoder decoder, Mp4FrameDecoder mp4Decoder,
            int width, int height, long totalMs, float charExtent,
            boolean flushLeft, boolean flushRight, boolean flushTop, boolean flushBottom,
            IconFrame[] timeline) {
        this.decoder = decoder;
        this.mp4Decoder = mp4Decoder;
        this.width = width;
        this.height = height;
        this.totalMs = totalMs;
        this.charExtent = charExtent;
        this.flushLeft = flushLeft;
        this.flushRight = flushRight;
        this.flushTop = flushTop;
        this.flushBottom = flushBottom;
        this.timeline = timeline;
    }

    public boolean isReady() {
        return mp4Decoder != null || decoder != null;
    }

    /** 根据当前播放耗时返回严格统一的整数帧号 k */
    public int findFrameIndexAt(long elapsedMs) {
        if (mp4Decoder != null) {
            return mp4Decoder.findFrameIndexAt(elapsedMs);
        }
        if (decoder != null) {
            return decoder.findFrameIndexAt(elapsedMs);
        }
        return 0;
    }

    /** 获取第 k 帧角色位图（复用单块画布，0 GC） */
    public Bitmap getFrameBitmap(int frameIndex) {
        if (mp4Decoder != null) {
            return mp4Decoder.getFrameBitmap(frameIndex);
        }
        return decoder != null ? decoder.getFrameBitmap(frameIndex) : null;
    }

    /** 获取第 k 帧对应的刚体 OBB 图标坐标（与角色严格共用同一整数帧号 k，0 帧延迟） */
    public IconFrame findIconAtFrame(int frameIndex) {
        if (timeline == null || timeline.length == 0) return null;
        int idx = Math.max(0, Math.min(timeline.length - 1, frameIndex));
        IconFrame f = timeline[idx];
        return (f != null && f.hasIcon) ? f : null;
    }

    public void reset() {
        if (mp4Decoder != null) mp4Decoder.reset();
        if (decoder != null) decoder.reset();
    }

    public void release() {
        if (mp4Decoder != null) mp4Decoder.release();
        if (decoder != null) decoder.release();
    }

    public static FluidAnimClip loadNotify(Context ctx, CharacterPackManager.CharacterPack pack, String actionId) {
        if (ctx == null || pack == null || actionId == null || actionId.isEmpty()) return null;
        String relTrack = "fluid/" + actionId + ".track.json";
        byte[] jsonBytes = CharacterPackManager.readPackFileBytes(ctx, pack, relTrack);
        if (jsonBytes == null || jsonBytes.length == 0) return null;

        try {
            JSONObject o = new JSONObject(new String(jsonBytes, StandardCharsets.UTF_8));
            JSONArray arr = o.optJSONArray("timeline");
            int tlLen = arr != null ? arr.length() : 0;
            long jsonTotalMs = Math.max(1000L, o.optLong("totalMs", 4000L));

            // 优先加载 48fps 纯黑 OLED H.264 MP4（体积缩小 5.9x、硬件 VPU 解码更省电）；无 MP4 时自动兼容 WebP！
            Mp4FrameDecoder mp4Dec = null;
            WebpFrameDecoder webpDec = null;
            byte[] mp4Bytes = CharacterPackManager.readPackFileBytes(ctx, pack, "fluid/" + actionId + ".mp4");
            if (mp4Bytes != null && mp4Bytes.length > 64) {
                mp4Dec = Mp4FrameDecoder.create(mp4Bytes, tlLen, jsonTotalMs);
            }
            if (mp4Dec == null) {
                byte[] webpBytes = CharacterPackManager.readPackFileBytes(ctx, pack, "fluid/" + actionId + ".webp");
                if (webpBytes == null || webpBytes.length == 0) return null;
                webpDec = WebpFrameDecoder.create(webpBytes);
                if (webpDec == null) return null;
            }

            int defW = mp4Dec != null ? mp4Dec.width : webpDec.canvasWidth;
            int defH = mp4Dec != null ? mp4Dec.height : webpDec.canvasHeight;
            int w = Math.max(1, o.optInt("w", defW));
            int h = Math.max(1, o.optInt("h", defH));
            long totalMs = mp4Dec != null ? mp4Dec.totalDurationMs
                    : (webpDec.totalDurationMs > 0 ? webpDec.totalDurationMs : jsonTotalMs);
            float charExtent = (float) o.optDouble("charExtent", 280.0);
            boolean fl = o.optBoolean("flushLeft", false);
            boolean fr = o.optBoolean("flushRight", false);
            boolean ft = o.optBoolean("flushTop", false);
            boolean fb = o.optBoolean("flushBottom", false);

            IconFrame[] tl = new IconFrame[tlLen];
            if (arr != null) {
                for (int i = 0; i < tlLen; i++) {
                    JSONObject item = arr.optJSONObject(i);
                    if (item == null) continue;
                    int st = item.optInt("t", 0);
                    int dur = item.optInt("d", 42);
                    JSONArray ic = item.optJSONArray("i");
                    if (ic != null && ic.length() >= 5) {
                        tl[i] = new IconFrame(st, dur, true,
                                (float) ic.optDouble(0, 0),
                                (float) ic.optDouble(1, 0),
                                (float) ic.optDouble(2, 0),
                                (float) ic.optDouble(3, 0),
                                (float) ic.optDouble(4, 0));
                    } else if (ic != null && ic.length() >= 3) {
                        float sz = (float) ic.optDouble(2, 0);
                        tl[i] = new IconFrame(st, dur, true,
                                (float) ic.optDouble(0, 0),
                                (float) ic.optDouble(1, 0),
                                sz, sz, 0f);
                    } else {
                        tl[i] = new IconFrame(st, dur, false, 0f, 0f, 0f, 0f, 0f);
                    }
                }
            }
            return new FluidAnimClip(webpDec, mp4Dec, w, h, totalMs, charExtent, fl, fr, ft, fb, tl);
        } catch (Throwable t) {
            return null;
        }
    }

    public static final class CallAnimBundle {
        public final String actionId;
        public final Drawable introDrawable;
        public final Drawable loopDrawable;
        public final Mp4FrameDecoder introMp4;
        public final Mp4FrameDecoder loopMp4;
        public final int width;
        public final int height;
        public final long introMs;
        public final long loopMs;
        public final float charExtent;
        public final boolean flushLeft;

        public CallAnimBundle(
                String actionId,
                Drawable introDrawable, Drawable loopDrawable,
                Mp4FrameDecoder introMp4, Mp4FrameDecoder loopMp4,
                int width, int height, long introMs, long loopMs, float charExtent, boolean flushLeft) {
            this.actionId = actionId != null ? actionId : "call_peek";
            this.introDrawable = introDrawable;
            this.loopDrawable = loopDrawable;
            this.introMp4 = introMp4;
            this.loopMp4 = loopMp4;
            this.width = width;
            this.height = height;
            this.introMs = introMs;
            this.loopMs = Math.max(500L, loopMs);
            this.charExtent = charExtent;
            this.flushLeft = flushLeft;
        }

        public boolean isMp4() {
            return introMp4 != null || loopMp4 != null;
        }

        private boolean introReleased = false;

        public Bitmap getFrameAt(long elapsedMs) {
            if (!isMp4()) return null;
            if (introMp4 != null && !introReleased && elapsedMs < introMs) {
                int idx = introMp4.findFrameIndexAt(elapsedMs);
                return introMp4.getFrameBitmap(idx);
            }
            if (introMp4 != null && !introReleased) {
                introReleased = true;
                try { introMp4.release(); } catch (Throwable ignored) {}
            }
            if (loopMp4 != null) {
                long loopElapsed = Math.max(0L, elapsedMs - (introMp4 != null ? introMs : 0L));
                long mod = loopElapsed % Math.max(200L, loopMp4.totalDurationMs);
                int idx = loopMp4.findFrameIndexAt(mod);
                return loopMp4.getFrameBitmap(idx);
            }
            return null;
        }

        public void stopAll() {
            if (introMp4 != null) {
                try { introMp4.release(); } catch (Throwable ignored) {}
            }
            if (loopMp4 != null) {
                try { loopMp4.release(); } catch (Throwable ignored) {}
            }
            if (introDrawable instanceof Animatable) {
                try { ((Animatable) introDrawable).stop(); } catch (Throwable ignored) {}
            }
            if (loopDrawable instanceof Animatable) {
                try { ((Animatable) loopDrawable).stop(); } catch (Throwable ignored) {}
            }
        }
    }

    public static CallAnimBundle loadCall(Context ctx, String roleId, String actionId) {
        if (ctx == null || roleId == null || actionId == null) return null;
        String base = "call/" + roleId + "/" + actionId;

        int w = 400;
        int h = 400;
        int introFrames = 0;
        int loopFrames = 0;
        long introMs = 1000L;
        long loopMs = 2400L;
        float charExtent = 280f;
        boolean flushLeft = true;

        byte[] metaBytes = CharacterPackManager.readRawAssetBytes(ctx, base + ".meta.json");
        if (metaBytes != null && metaBytes.length > 0) {
            try {
                JSONObject o = new JSONObject(new String(metaBytes, StandardCharsets.UTF_8));
                w = Math.max(1, o.optInt("w", w));
                h = Math.max(1, o.optInt("h", h));
                introFrames = o.optInt("introFrames", 0);
                loopFrames = o.optInt("loopFrames", 0);
                introMs = Math.max(300L, o.optLong("introMs", 1000L));
                loopMs = Math.max(500L, o.optLong("loopMs", 2400L));
                charExtent = (float) o.optDouble("charExtent", 280.0);
                flushLeft = o.optBoolean("flushLeft", true);
            } catch (Throwable ignored) {}
        }

        // 优先加载 48fps 纯黑 OLED H.264 MP4（keyPureBlack=true 无缝融入来电极光！）
        byte[] inMp4Bytes = CharacterPackManager.readRawAssetBytes(ctx, base + "_intro.mp4");
        byte[] lpMp4Bytes = CharacterPackManager.readRawAssetBytes(ctx, base + "_loop.mp4");
        Mp4FrameDecoder inMp4 = inMp4Bytes != null ? Mp4FrameDecoder.create(inMp4Bytes, introFrames, introMs, true) : null;
        Mp4FrameDecoder lpMp4 = lpMp4Bytes != null ? Mp4FrameDecoder.create(lpMp4Bytes, loopFrames, loopMs, true) : null;
        if (inMp4 != null || lpMp4 != null) {
            int dw = lpMp4 != null ? lpMp4.width : inMp4.width;
            int dh = lpMp4 != null ? lpMp4.height : inMp4.height;
            return new CallAnimBundle(actionId, null, null, inMp4, lpMp4, dw, dh, introMs, loopMs, charExtent, flushLeft);
        }

        // 向下兼容 24fps WebP
        Drawable intro = CharacterPackManager.loadRawAssetDrawable(ctx, base + "_intro.webp");
        Drawable loop = CharacterPackManager.loadRawAssetDrawable(ctx, base + "_loop.webp");
        if (intro == null && loop == null) return null;
        int dw = loop != null ? loop.getIntrinsicWidth() : intro.getIntrinsicWidth();
        int dh = loop != null ? loop.getIntrinsicHeight() : intro.getIntrinsicHeight();
        return new CallAnimBundle(actionId, intro, loop, null, null, Math.max(1, w > 1 ? w : dw),
                Math.max(1, h > 1 ? h : dh), introMs, loopMs, charExtent, flushLeft);
    }

    public static final class ChargeAnimClip {
        public final String roleId;
        public final String actionId;
        public final Mp4FrameDecoder mp4Decoder;
        public final int width;
        public final int height;
        public final long totalMs;

        public ChargeAnimClip(String roleId, String actionId, Mp4FrameDecoder mp4Decoder,
                              int width, int height, long totalMs) {
            this.roleId = roleId;
            this.actionId = actionId;
            this.mp4Decoder = mp4Decoder;
            this.width = Math.max(1, width);
            this.height = Math.max(1, height);
            this.totalMs = Math.max(1000L, totalMs);
        }

        public Bitmap getFrameAt(long elapsedMs) {
            if (mp4Decoder == null) return null;
            int idx = mp4Decoder.findFrameIndexAt(elapsedMs);
            return mp4Decoder.getFrameBitmap(idx);
        }

        public void reset() {
            if (mp4Decoder != null) mp4Decoder.reset();
        }

        public void release() {
            if (mp4Decoder != null) mp4Decoder.release();
        }
    }

    public static boolean hasChargeAsset(Context ctx, String roleId, String actionId) {
        if (ctx == null || roleId == null || actionId == null) return false;
        byte[] b = CharacterPackManager.readRawAssetBytes(ctx, "charge/" + roleId + "/" + actionId + ".mp4");
        return b != null && b.length > 64;
    }

    public static ChargeAnimClip loadCharge(Context ctx, String roleId, String actionId) {
        if (ctx == null || roleId == null || actionId == null) return null;
        String base = "charge/" + roleId + "/" + actionId;
        int w = 400;
        int h = 400;
        int frames = 191;
        long totalMs = 3980L;

        byte[] metaBytes = CharacterPackManager.readRawAssetBytes(ctx, base + ".meta.json");
        if (metaBytes != null && metaBytes.length > 0) {
            try {
                JSONObject o = new JSONObject(new String(metaBytes, StandardCharsets.UTF_8));
                w = Math.max(1, o.optInt("width", w));
                h = Math.max(1, o.optInt("height", h));
                frames = Math.max(1, o.optInt("frames", frames));
                totalMs = Math.max(1000L, o.optLong("totalMs", totalMs));
            } catch (Throwable ignored) {}
        }

        byte[] mp4Bytes = CharacterPackManager.readRawAssetBytes(ctx, base + ".mp4");
        if (mp4Bytes == null || mp4Bytes.length < 64) return null;
        Mp4FrameDecoder dec = Mp4FrameDecoder.create(mp4Bytes, frames, totalMs, true);
        if (dec == null) return null;
        return new ChargeAnimClip(roleId, actionId, dec, dec.width > 1 ? dec.width : w,
                dec.height > 1 ? dec.height : h, totalMs);
    }
}
