package com.fliphalo.app.xposed;

/**
 * App 设置页与 LSPosed SystemUI 宿主之间的通信契约与自检桥。
 */
public final class FlipHaloBridge {

    public static final String MODULE_PKG = "io.github.dlalone.fliphalo";
    public static final String SYSTEMUI_PKG = "com.android.systemui";

    /** 与 AndroidManifest.xml versionCode 保持同步，用于精确核对系统界面已加载的代码版本 */
    public static final int MODULE_VERSION_CODE = 120;

    public static final String ACTION_SYNC_CONFIG = "com.fliphalo.ACTION_SYNC_CONFIG";
    public static final String ACTION_PREVIEW = "com.fliphalo.ACTION_PREVIEW";
    public static final String ACTION_PREVIEW_CALL = "com.fliphalo.ACTION_PREVIEW_CALL";
    public static final String ACTION_PREVIEW_CHARGE = "com.fliphalo.ACTION_PREVIEW_CHARGE";
    public static final String ACTION_PING = "com.fliphalo.ACTION_PING";
    public static final String ACTION_PONG = "com.fliphalo.ACTION_PONG";
    public static final String ACTION_RESTART_SYSUI = "com.fliphalo.ACTION_RESTART_SYSUI";
    public static final String ACTION_RESTART_ACK = "com.fliphalo.ACTION_RESTART_ACK";

    public static final String EXTRA_CONFIG_JSON = "config_json";
    public static final String EXTRA_BURST_DEMO = "burst_demo";
    public static final String EXTRA_CHARGE_ACTION = "charge_action";
    public static final String EXTRA_SYSUI_READY = "sysui_ready";
    public static final String EXTRA_LOADED_VERSION = "loaded_version_code";

    public static boolean isModuleActive() {
        return false;
    }
}
