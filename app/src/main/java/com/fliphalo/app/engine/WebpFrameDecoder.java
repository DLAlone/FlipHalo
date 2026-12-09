package com.fliphalo.app.engine;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;

import java.util.ArrayList;

/**
 * 单时钟逐帧硬锁 WebP 解码器（纯 RIFF/ANMF 解包 + Android 原生 BitmapFactory 硬件解码）：
 * - 全程仅复用 1 张 ARGB_8888 画布（416x340 ≈ 0.56MB RAM），彻底满足 SystemUI <10MB 内存红线；
 * - 暴露精确整数帧号 k，让角色渲染与 track.json 图标坐标永远由同一块表驱动，从数学上消灭双时钟 1 帧抖动与果冻感！
 */
public final class WebpFrameDecoder {

    private static final class FrameChunk {
        final int x, y, w, h;
        final int startMs;
        final int durationMs;
        final boolean disposeToBg;
        final boolean noBlend;
        final int payloadOff;
        final int payloadLen;

        FrameChunk(int x, int y, int w, int h, int startMs, int durationMs,
                   boolean disposeToBg, boolean noBlend, int payloadOff, int payloadLen) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.startMs = startMs;
            this.durationMs = durationMs;
            this.disposeToBg = disposeToBg;
            this.noBlend = noBlend;
            this.payloadOff = payloadOff;
            this.payloadLen = payloadLen;
        }
    }

    private final byte[] rawBytes;
    public final int canvasWidth;
    public final int canvasHeight;
    public final long totalDurationMs;
    private final FrameChunk[] frames;

    private Bitmap canvasBitmap;
    private Canvas canvas;
    private int currentIndex = -1;
    private boolean prevDispose = false;
    private final Rect prevRect = new Rect();
    private byte[] scratchBuf = new byte[0];

    private final Paint clearPaint = new Paint();
    private final Paint srcPaint = new Paint();
    private final Paint srcOverPaint = new Paint();
    private final BitmapFactory.Options decodeOpts = new BitmapFactory.Options();

    private WebpFrameDecoder(byte[] rawBytes, int canvasW, int canvasH, long totalMs, FrameChunk[] frames) {
        this.rawBytes = rawBytes;
        this.canvasWidth = canvasW;
        this.canvasHeight = canvasH;
        this.totalDurationMs = totalMs;
        this.frames = frames;

        clearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        srcPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC));
        srcOverPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_OVER));
        decodeOpts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        decodeOpts.inScaled = false;
    }

    public static WebpFrameDecoder create(byte[] data) {
        if (data == null || data.length < 24) return null;
        if (data[0] != 'R' || data[1] != 'I' || data[2] != 'F' || data[3] != 'F') return null;
        if (data[8] != 'W' || data[9] != 'E' || data[10] != 'B' || data[11] != 'P') return null;

        int canvasW = 0;
        int canvasH = 0;
        ArrayList<FrameChunk> list = new ArrayList<>(96);
        int tAcc = 0;
        int pos = 12;
        int len = data.length;

        while (pos + 8 <= len) {
            int c0 = data[pos] & 0xFF;
            int c1 = data[pos + 1] & 0xFF;
            int c2 = data[pos + 2] & 0xFF;
            int c3 = data[pos + 3] & 0xFF;
            int chunkSize = readU32LE(data, pos + 4);
            int dataOff = pos + 8;
            if (chunkSize < 0 || dataOff + chunkSize > len) break;

            if (c0 == 'V' && c1 == 'P' && c2 == '8' && c3 == 'X' && chunkSize >= 10) {
                canvasW = readU24LE(data, dataOff + 4) + 1;
                canvasH = readU24LE(data, dataOff + 7) + 1;
            } else if (c0 == 'A' && c1 == 'N' && c2 == 'M' && c3 == 'F' && chunkSize > 16) {
                int fx = readU24LE(data, dataOff) * 2;
                int fy = readU24LE(data, dataOff + 3) * 2;
                int fw = readU24LE(data, dataOff + 6) + 1;
                int fh = readU24LE(data, dataOff + 9) + 1;
                int dur = Math.max(10, readU24LE(data, dataOff + 12));
                int flags = data[dataOff + 15] & 0xFF;
                boolean dispose = (flags & 0x01) != 0;
                boolean noBlend = (flags & 0x02) != 0;
                list.add(new FrameChunk(fx, fy, fw, fh, tAcc, dur, dispose, noBlend,
                        dataOff + 16, chunkSize - 16));
                tAcc += dur;
            }
            pos = dataOff + chunkSize + (chunkSize & 1);
        }

        if (list.isEmpty() || canvasW <= 0 || canvasH <= 0) return null;
        return new WebpFrameDecoder(data, canvasW, canvasH, Math.max(100L, tAcc),
                list.toArray(new FrameChunk[0]));
    }

    public int getFrameCount() {
        return frames.length;
    }

    public int findFrameIndexAt(long elapsedMs) {
        if (frames.length == 0) return 0;
        long ms = Math.max(0L, elapsedMs);
        if (ms >= totalDurationMs) return frames.length - 1;
        // 二分查找精确整数帧号
        int lo = 0, hi = frames.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            FrameChunk f = frames[mid];
            if (ms < f.startMs) {
                hi = mid - 1;
            } else if (ms >= f.startMs + f.durationMs) {
                lo = mid + 1;
            } else {
                return mid;
            }
        }
        return Math.max(0, Math.min(frames.length - 1, lo));
    }

    public Bitmap getFrameBitmap(int targetIndex) {
        if (frames.length == 0) return null;
        int idx = Math.max(0, Math.min(frames.length - 1, targetIndex));

        if (canvasBitmap == null || canvasBitmap.isRecycled()) {
            canvasBitmap = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888);
            canvas = new Canvas(canvasBitmap);
            currentIndex = -1;
            prevDispose = false;
        }
        if (idx == currentIndex) {
            return canvasBitmap;
        }
        if (idx < currentIndex) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            currentIndex = -1;
            prevDispose = false;
        }
        while (currentIndex < idx) {
            if (prevDispose) {
                canvas.drawRect(prevRect, clearPaint);
            }
            currentIndex++;
            FrameChunk f = frames[currentIndex];
            Bitmap sub = decodeSubFrame(f);
            if (sub != null) {
                canvas.drawBitmap(sub, f.x, f.y, f.noBlend ? srcPaint : srcOverPaint);
                sub.recycle();
            }
            prevDispose = f.disposeToBg;
            prevRect.set(f.x, f.y, f.x + f.w, f.y + f.h);
        }
        return canvasBitmap;
    }

    private Bitmap decodeSubFrame(FrameChunk f) {
        if (f.payloadLen < 8) return null;
        boolean hasAlph = (rawBytes[f.payloadOff] == 'A'
                && rawBytes[f.payloadOff + 1] == 'L'
                && rawBytes[f.payloadOff + 2] == 'P'
                && rawBytes[f.payloadOff + 3] == 'H');
        int hdrLen = hasAlph ? 30 : 12;
        int totalLen = hdrLen + f.payloadLen;
        if (scratchBuf.length < totalLen) {
            scratchBuf = new byte[Math.max(totalLen, 16384)];
        }
        // RIFF header
        scratchBuf[0] = 'R'; scratchBuf[1] = 'I'; scratchBuf[2] = 'F'; scratchBuf[3] = 'F';
        writeU32LE(scratchBuf, 4, totalLen - 8);
        scratchBuf[8] = 'W'; scratchBuf[9] = 'E'; scratchBuf[10] = 'B'; scratchBuf[11] = 'P';
        if (hasAlph) {
            // VP8X header with ALPHA flag (0x10)
            scratchBuf[12] = 'V'; scratchBuf[13] = 'P'; scratchBuf[14] = '8'; scratchBuf[15] = 'X';
            writeU32LE(scratchBuf, 16, 10);
            scratchBuf[20] = 0x10; scratchBuf[21] = 0; scratchBuf[22] = 0; scratchBuf[23] = 0;
            writeU24LE(scratchBuf, 24, f.w - 1);
            writeU24LE(scratchBuf, 27, f.h - 1);
        }
        System.arraycopy(rawBytes, f.payloadOff, scratchBuf, hdrLen, f.payloadLen);
        try {
            return BitmapFactory.decodeByteArray(scratchBuf, 0, totalLen, decodeOpts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public void reset() {
        if (canvas != null && canvasBitmap != null && !canvasBitmap.isRecycled()) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        }
        currentIndex = -1;
        prevDispose = false;
    }

    public void release() {
        if (canvasBitmap != null && !canvasBitmap.isRecycled()) {
            canvasBitmap.recycle();
        }
        canvasBitmap = null;
        canvas = null;
        currentIndex = -1;
        scratchBuf = new byte[0];
    }

    private static int readU24LE(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8) | ((b[off + 2] & 0xFF) << 16);
    }

    private static int readU32LE(byte[] b, int off) {
        return (b[off] & 0xFF)
                | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }

    private static void writeU24LE(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >> 8) & 0xFF);
        b[off + 2] = (byte) ((v >> 16) & 0xFF);
    }

    private static void writeU32LE(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >> 8) & 0xFF);
        b[off + 2] = (byte) ((v >> 16) & 0xFF);
        b[off + 3] = (byte) ((v >> 24) & 0xFF);
    }
}
