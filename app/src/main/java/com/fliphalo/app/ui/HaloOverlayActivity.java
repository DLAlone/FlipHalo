package com.fliphalo.app.ui;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import com.fliphalo.app.core.HaloConfig;
import com.fliphalo.app.engine.HaloRenderView;
import com.fliphalo.app.xposed.SystemUiOverlayController;

/**
 * 离线全屏效果预览兜底页（当模块尚未在 LSPosed 激活时，点预览仍可直接体验全屏黑底光效）。
 * 点击屏幕任意处立即退出。
 */
public final class HaloOverlayActivity extends Activity {

    public static final String EXTRA_BURST_DEMO = "burst_demo";

    private HaloRenderView renderView;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window w = getWindow();
        if (w != null) {
            w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            View decor = w.getDecorView();
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }

        HaloConfig cfg = HaloConfig.load(this);
        if (cfg.mode == HaloConfig.MODE_OFF) {
            cfg.mode = HaloConfig.MODE_BOTH;
        }

        renderView = new HaloRenderView(this);
        renderView.setConfig(cfg);
        renderView.setMiniPreviewMode(false);
        renderView.setOnClickListener(v -> finish());
        renderView.setPlaybackListener(() -> handler.post(this::finish));
        setContentView(renderView);

        boolean burst = getIntent().getBooleanExtra(EXTRA_BURST_DEMO, false);
        int c1 = cfg.perAppColor ? 0xFF22C55E : cfg.color;
        android.graphics.Bitmap wxIcon = cfg.showAppIcon
                ? SystemUiOverlayController.loadAppIconBitmap(this, "com.tencent.mm") : null;
        android.graphics.Bitmap qqIcon = cfg.showAppIcon
                ? SystemUiOverlayController.loadAppIconBitmap(this, "com.tencent.mobileqq") : null;
        renderView.startAlert(c1, "微信", wxIcon, false, false);

        if (burst) {
            handler.postDelayed(() -> {
                if (!isFinishing() && renderView != null) {
                    renderView.triggerBurstHaloReset(0xFF38BDF8, "QQ", qqIcon);
                }
            }, 1150L);
            handler.postDelayed(() -> {
                if (!isFinishing() && renderView != null) {
                    renderView.triggerBurstHaloReset(0xFF9B72FF, "飞书", wxIcon);
                }
            }, 2300L);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (renderView != null) renderView.stopAndRelease();
    }
}
