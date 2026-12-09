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
            WebpFrameDecoder decoder, int width, int height, long totalMs, float charExtent,
            boolean flushLeft, boolean flushRight, boolean flushTop, boolean flushBottom,
            IconFrame[] timeline) {
        this.decoder = decoder;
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

    /** 根据当前播放耗时返回严格统一的整数帧号 k */
    public int findFrameIndexAt(long elapsedMs) {
        if (decoder != null) {
            return decoder.findFrameIndexAt(elapsedMs);
        }
        return 0;
    }

    /** 获取第 k 帧角色透明位图（复用单块画布，0 GC） */
    public Bitmap getFrameBitmap(int frameIndex) {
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
        if (decoder != null) decoder.reset();
    }

    public void release() {
        if (decoder != null) decoder.release();
    }

    public static FluidAnimClip loadNotify(Context ctx, CharacterPackManager.CharacterPack pack, String actionId) {
        if (ctx == null || pack == null || actionId == null || actionId.isEmpty()) return null;
        String relWebp = "fluid/" + actionId + ".webp";
        String relTrack = "fluid/" + actionId + ".track.json";
        byte[] jsonBytes = CharacterPackManager.readPackFileBytes(ctx, pack, relTrack);
        if (jsonBytes == null || jsonBytes.length == 0) return null;
        byte[] webpBytes = CharacterPackManager.readPackFileBytes(ctx, pack, relWebp);
        if (webpBytes == null || webpBytes.length == 0) return null;
        WebpFrameDecoder dec = WebpFrameDecoder.create(webpBytes);
        if (dec == null) return null;

        try {
            JSONObject o = new JSONObject(new String(jsonBytes, StandardCharsets.UTF_8));
            int w = Math.max(1, o.optInt("w", dec.canvasWidth));
            int h = Math.max(1, o.optInt("h", dec.canvasHeight));
            long totalMs = Math.max(1000L, dec.totalDurationMs > 0 ? dec.totalDurationMs : o.optLong("totalMs", 4000L));
            float charExtent = (float) o.optDouble("charExtent", 280.0);
            boolean fl = o.optBoolean("flushLeft", false);
            boolean fr = o.optBoolean("flushRight", false);
            boolean ft = o.optBoolean("flushTop", false);
            boolean fb = o.optBoolean("flushBottom", false);

            JSONArray arr = o.optJSONArray("timeline");
            IconFrame[] tl = new IconFrame[arr != null ? arr.length() : 0];
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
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
            return new FluidAnimClip(dec, w, h, totalMs, charExtent, fl, fr, ft, fb, tl);
        } catch (Throwable t) {
            dec.release();
            return null;
        }
    }

    public static final class CallAnimBundle {
        public final String actionId;
        public final Drawable introDrawable;
        public final Drawable loopDrawable;
        public final int width;
        public final int height;
        public final long introMs;
        public final float charExtent;
        public final boolean flushLeft;

        public CallAnimBundle(
                String actionId,
                Drawable introDrawable, Drawable loopDrawable,
                int width, int height, long introMs, float charExtent, boolean flushLeft) {
            this.actionId = actionId != null ? actionId : "call_peek";
            this.introDrawable = introDrawable;
            this.loopDrawable = loopDrawable;
            this.width = width;
            this.height = height;
            this.introMs = introMs;
            this.charExtent = charExtent;
            this.flushLeft = flushLeft;
        }

        public void stopAll() {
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
        Drawable intro = CharacterPackManager.loadRawAssetDrawable(ctx, base + "_intro.webp");
        Drawable loop = CharacterPackManager.loadRawAssetDrawable(ctx, base + "_loop.webp");
        if (intro == null && loop == null) return null;

        int w = loop != null ? loop.getIntrinsicWidth() : intro.getIntrinsicWidth();
        int h = loop != null ? loop.getIntrinsicHeight() : intro.getIntrinsicHeight();
        long introMs = 1000L;
        float charExtent = 280f;
        boolean flushLeft = true;

        byte[] metaBytes = CharacterPackManager.readRawAssetBytes(ctx, base + ".meta.json");
        if (metaBytes != null && metaBytes.length > 0) {
            try {
                JSONObject o = new JSONObject(new String(metaBytes, StandardCharsets.UTF_8));
                w = Math.max(1, o.optInt("w", w));
                h = Math.max(1, o.optInt("h", h));
                introMs = Math.max(300L, o.optLong("introMs", 1000L));
                charExtent = (float) o.optDouble("charExtent", 280.0);
                flushLeft = o.optBoolean("flushLeft", true);
            } catch (Throwable ignored) {}
        }
        return new CallAnimBundle(actionId, intro, loop, w, h, introMs, charExtent, flushLeft);
    }
}
