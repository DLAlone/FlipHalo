package com.fliphalo.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.fliphalo.app.core.CameraGeometry;
import com.fliphalo.app.core.HaloConfig;
import com.fliphalo.app.engine.CharacterPackManager;
import com.fliphalo.app.engine.HaloRenderView;
import com.fliphalo.app.xposed.FlipHaloBridge;
import com.fliphalo.app.xposed.SystemUiOverlayController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 外屏灵光 v3.0 极简主面板（HyperOS 原生深浅色卡片风）：
 * - 顶部右上角置顶「重启界面」+ 实时激活状态胶囊（支持免 Root LSPosed 通道秒重启系统界面）；
 * - 顶部 1:1 实时外屏动态预览（加载本机真实微信/QQ 高清图标），改动即见效果；
 * - 6 套超清物理互动动作 × 5 大物理出场位置，支持全随机 / 指定位置+随机动作 / 全指定高度自定义。
 */
public final class MainActivity extends Activity {

    private static final String[] POS_KEYS = {
            "random", "camera", "right_edge", "top_edge", "bottom_edge", "left_edge"
    };
    private static final String[] POS_LABELS = {
            "全随机", "镜头旁", "右侧边框", "顶部边框", "底部边框", "左下边框"
    };
    private static final int[] COOLDOWN_VALS = {0, 1, 2, 3};
    private static final String[] COOLDOWN_LABELS = {"每次都播", "1 秒", "2 秒", "3 秒"};
    private static final Set<String> COMMON_SOCIAL_PKGS = new HashSet<>(Arrays.asList(
            "com.tencent.mm",
            "com.tencent.mobileqq",
            "com.tencent.tim",
            "com.ss.android.lark",
            "com.alibaba.android.rimet",
            "com.tencent.wework",
            "com.eg.android.AlipayGphone",
            "com.android.mms",
            "org.telegram.messenger",
            "com.xingin.xhs"
    ));

    private boolean dark;
    private int cBg, cCard, cStroke, cDivider, cTrack;
    private int cText, cSub, cAccent, cAccentText;
    private int cOk, cOkBg, cWarn, cWarnBg;

    private HaloConfig cfg;
    private boolean sysUiPongReceived = false;
    private int sysUiLoadedVersion = 0;
    private boolean rootGranted = false;
    private volatile boolean restartAckReceived = false;

    private TextView statusPill;
    private LinearLayout onboardingCard;
    private TextView step1Badge, step2Badge, step3Btn, onboardingTitle, onboardingHint;
    private LinearLayout heroPreviewCard;
    private HaloRenderView miniPreviewView;
    private TextView heroNowPlayingLabel;
    private LinearLayout stickyPreviewCard;
    private HaloRenderView stickyPreviewView;
    private TextView stickySkinLabel;
    private TextView stickyNowPlayingLabel;
    private TextView stickyReplayBtn;
    private boolean stickyDocked = false;
    private android.graphics.Bitmap cachedRealPreviewIcon;
    private LinearLayout packRowContainer;
    private LinearLayout skinSectionContainer;
    private LinearLayout skinRowContainer;
    private final java.util.Map<String, android.graphics.Bitmap> roleAvatarCache = new java.util.HashMap<>();
    private final java.util.Map<String, android.graphics.Bitmap> skinPreviewCache = new java.util.HashMap<>();
    private LinearLayout posGridContainer;
    private LinearLayout actionGridContainer;
    private TextView actionDescLabel;
    private LinearLayout notifyWorkspaceContainer;
    private LinearLayout callWorkspaceContainer;
    private LinearLayout chargeWorkspaceContainer;
    private LinearLayout settingsWorkspaceContainer;
    private int activeWorkspaceTab = 0; // 0 = 通知, 1 = 来电, 2 = 充电, 3 = 设置

    private static final String PREFS_UI = "fliphalo_ui";
    private static final String PREF_NAV_STYLE = "nav_style";   // 0 = 悬浮玻璃, 1 = 经典固定
    private static final String PREF_THEME_MODE = "theme_mode"; // 0 = 跟随系统, 1 = 浅色, 2 = 深色
    private static final String[] WORKSPACE_FULL_TITLES = {"息屏通知", "来电接管", "充电动画", "设置"};
    private static final String[] NAV_SHORT_LABELS = {"通知", "来电", "充电", "设置"};
    private int navStyle = 0;
    private int themeMode = 0;
    private int sysNavInsetBottom = 0;
    private TextView headerTitleView;
    private ScrollView mainScrollView;
    private FrameLayout bottomNavHost;
    private LinearLayout bottomNavRow;
    private View bottomNavSlidingPill;
    private final LinearLayout[] bottomNavItems = new LinearLayout[4];
    private final NavIconView[] bottomNavIcons = new NavIconView[4];
    private final TextView[] bottomNavLabels = new TextView[4];
    private final FrameLayout[] bottomNavIconWraps = new FrameLayout[4];
    private TextView settingsStatusSummary;
    private LinearLayout callHeroPreviewCard;
    private com.fliphalo.app.engine.CallTakeoverView callMiniPreviewView;
    private TextView callHeroNowPlayingLabel;
    private LinearLayout callStickyPreviewCard;
    private com.fliphalo.app.engine.CallTakeoverView callStickyPreviewView;
    private TextView callStickyNowPlayingLabel;
    private boolean callStickyDocked = false;
    private LinearLayout callRoleRowContainer;
    private final List<TextView> callColorDotViews = new ArrayList<>();
    private String lastPreviewedCallActionId = "call_peek";
    private static final String[] CALL_ACT_KEYS = {"random", "call_peek", "call_handset", "call_dance"};
    private static final String[] CALL_ACT_LABELS = {"随机", "扒镜探头", "举听筒", "欢呼招手"};

    private LinearLayout chargeHeroPreviewCard;
    private com.fliphalo.app.engine.ChargeAnimView chargeMiniPreviewView;
    private TextView chargeHeroNowPlayingLabel;
    private LinearLayout chargeStickyPreviewCard;
    private com.fliphalo.app.engine.ChargeAnimView chargeStickyPreviewView;
    private TextView chargeStickyNowPlayingLabel;
    private boolean chargeStickyDocked = false;
    private LinearLayout chargeRoleRowContainer;
    private final List<TextView> chargeColorDotViews = new ArrayList<>();
    private static final String[] CHARGE_ACT_KEYS = {"eat", "full", "hungry"};
    private static final String[] CHARGE_ACT_LABELS = {"干饭中", "吃饱了", "还没吃饱"};

    private LinearLayout petCardContainer;
    private LinearLayout fineDrawer;
    private TextView fineToggleLabel;
    private TextView fineValueLabel;
    private LinearLayout appFilterPickerRow;
    private TextView appFilterSummaryLabel;
    private final List<TextView> colorDotViews = new ArrayList<>();
    private Switch perAppColorSwitch;
    private boolean suppressPerAppSwitchCb = false;

    private BroadcastReceiver sysUiReceiver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (savedInstanceState != null) {
            activeWorkspaceTab = savedInstanceState.getInt("active_tab", 0);
        }
        SharedPreferences uiPrefs = getSharedPreferences(PREFS_UI, MODE_PRIVATE);
        navStyle = uiPrefs.getInt(PREF_NAV_STYLE, 0);
        themeMode = uiPrefs.getInt(PREF_THEME_MODE, 0);
        initThemePalette();
        cfg = HaloConfig.load(this);
        cachedRealPreviewIcon = loadRealPreviewIcon();
        setContentView(buildRootUi());
        registerSysUiReceiver();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("active_tab", activeWorkspaceTab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshModuleStatus();
        if (activeWorkspaceTab == 1) {
            setStickyDocked(false);
            setChargeStickyDocked(false);
            refreshCallMiniPreview(false);
        } else if (activeWorkspaceTab == 2) {
            setStickyDocked(false);
            setCallStickyDocked(false);
            refreshChargeMiniPreview(false);
        } else if (activeWorkspaceTab == 3) {
            setStickyDocked(false);
            setCallStickyDocked(false);
            setChargeStickyDocked(false);
            releaseAllPreviewViews();
        } else if (stickyDocked && stickyPreviewView != null) {
            stickyPreviewView.setConfig(cfg);
        } else if (miniPreviewView != null) {
            miniPreviewView.setConfig(cfg);
        }
        cfg.saveAndSync(this);
        pingSystemUi();
        checkRootAsync(false);
    }

    private void releaseAllPreviewViews() {
        if (miniPreviewView != null) {
            miniPreviewView.stopAndRelease();
        }
        if (stickyPreviewView != null) {
            stickyPreviewView.stopAndRelease();
        }
        if (callMiniPreviewView != null) {
            callMiniPreviewView.stopAndRelease();
        }
        if (callStickyPreviewView != null) {
            callStickyPreviewView.stopAndRelease();
        }
        if (chargeMiniPreviewView != null) {
            chargeMiniPreviewView.stopAndRelease();
        }
        if (chargeStickyPreviewView != null) {
            chargeStickyPreviewView.stopAndRelease();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // 退入后台或锁屏瞬间立刻释放所有预览硬件 MediaCodec 解码器，彻底杜绝夜间后台 VPU 唤醒耗电
        releaseAllPreviewViews();
    }

    @Override
    protected void onStop() {
        super.onStop();
        releaseAllPreviewViews();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (sysUiReceiver != null) {
            try { unregisterReceiver(sysUiReceiver); } catch (Throwable ignored) {}
            sysUiReceiver = null;
        }
        releaseAllPreviewViews();
        if (cachedRealPreviewIcon != null && !cachedRealPreviewIcon.isRecycled()) {
            cachedRealPreviewIcon.recycle();
            cachedRealPreviewIcon = null;
        }
    }

    private void initThemePalette() {
        int nightMask = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (themeMode == 1) {
            dark = false;
        } else if (themeMode == 2) {
            dark = true;
        } else {
            dark = (nightMask == Configuration.UI_MODE_NIGHT_YES);
        }

        cBg = dark ? 0xFF0A0C10 : 0xFFF4F5F8;
        cCard = dark ? 0xFF151822 : 0xFFFFFFFF;
        cStroke = dark ? 0xFF222736 : 0xFFE9ECF2;
        cDivider = dark ? 0xFF202432 : 0xFFF0F2F6;
        cTrack = dark ? 0xFF1F2433 : 0xFFF0F2F7;

        cText = dark ? 0xFFF3F4F6 : 0xFF111827;
        cSub = dark ? 0xFF8E96A4 : 0xFF6B7280;
        cAccent = dark ? 0xFF5B8BFF : 0xFF3B6CF5;
        cAccentText = 0xFFFFFFFF;

        cOk = dark ? 0xFF34D399 : 0xFF059669;
        cOkBg = dark ? 0xFF0A2E22 : 0xFFECFDF5;
        cWarn = dark ? 0xFFFBBF24 : 0xFFD97706;
        cWarnBg = dark ? 0xFF2E2208 : 0xFFFFFBEB;

        Window w = getWindow();
        if (w != null) {
            w.setStatusBarColor(cBg);
            w.setNavigationBarColor(navStyle == 1 ? cCard : cBg);
            View decor = w.getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (!dark) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    private View buildRootUi() {
        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(cBg);

        ScrollView scroll = new ScrollView(this);
        mainScrollView = scroll;
        scroll.setBackgroundColor(cBg);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        outer.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(120));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 顶部吸顶悬浮实时预览栏（滚动离开顶部大预览卡后自动显现，在底部改位置/动作/配色也能 0 延迟看实时效果！）
        stickyPreviewCard = buildStickyFloatingPreviewBar();
        FrameLayout.LayoutParams stickyLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        stickyLp.leftMargin = dp(12);
        stickyLp.rightMargin = dp(12);
        stickyLp.topMargin = dp(10);
        stickyPreviewCard.setLayoutParams(stickyLp);
        stickyPreviewCard.setVisibility(View.GONE);
        outer.addView(stickyPreviewCard);

        // 来电接管页专属顶部吸顶悬浮实时预览栏（滚动离开来电大预览卡后自动显现，底部选角色/动作/配色 0 延迟看实时效果！）
        callStickyPreviewCard = buildCallStickyFloatingPreviewBar();
        FrameLayout.LayoutParams callStickyLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        callStickyLp.leftMargin = dp(12);
        callStickyLp.rightMargin = dp(12);
        callStickyLp.topMargin = dp(10);
        callStickyPreviewCard.setLayoutParams(callStickyLp);
        callStickyPreviewCard.setVisibility(View.GONE);
        outer.addView(callStickyPreviewCard);

        // 充电动画页专属顶部吸顶悬浮实时预览栏
        chargeStickyPreviewCard = buildChargeStickyFloatingPreviewBar();
        FrameLayout.LayoutParams chargeStickyLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        chargeStickyLp.leftMargin = dp(12);
        chargeStickyLp.rightMargin = dp(12);
        chargeStickyLp.topMargin = dp(10);
        chargeStickyPreviewCard.setLayoutParams(chargeStickyLp);
        chargeStickyPreviewCard.setVisibility(View.GONE);
        outer.addView(chargeStickyPreviewCard);

        outer.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bot = insets.getSystemWindowInsetBottom();
            sysNavInsetBottom = bot;
            root.setPadding(dp(18), top + dp(12), dp(18), bot + dp(120));
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) stickyPreviewCard.getLayoutParams();
            lp.topMargin = top + dp(8);
            stickyPreviewCard.setLayoutParams(lp);
            FrameLayout.LayoutParams clp = (FrameLayout.LayoutParams) callStickyPreviewCard.getLayoutParams();
            clp.topMargin = top + dp(8);
            callStickyPreviewCard.setLayoutParams(clp);
            FrameLayout.LayoutParams chlp = (FrameLayout.LayoutParams) chargeStickyPreviewCard.getLayoutParams();
            chlp.topMargin = top + dp(8);
            chargeStickyPreviewCard.setLayoutParams(chlp);
            applyBottomNavStyle();
            return insets;
        });

        scroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (activeWorkspaceTab == 0) {
                setCallStickyDocked(false);
                setChargeStickyDocked(false);
                if (heroPreviewCard == null) return;
                int threshold = heroPreviewCard.getBottom() - dp(36);
                if (threshold > 0) {
                    setStickyDocked(scrollY > threshold);
                }
            } else if (activeWorkspaceTab == 1) {
                setStickyDocked(false);
                setChargeStickyDocked(false);
                if (callHeroPreviewCard == null) return;
                int threshold = callHeroPreviewCard.getBottom() - dp(36);
                if (threshold > 0) {
                    setCallStickyDocked(scrollY > threshold);
                }
            } else if (activeWorkspaceTab == 2) {
                setStickyDocked(false);
                setCallStickyDocked(false);
                if (chargeHeroPreviewCard == null) return;
                int threshold = chargeHeroPreviewCard.getBottom() - dp(36);
                if (threshold > 0) {
                    setChargeStickyDocked(scrollY > threshold);
                }
            } else {
                setStickyDocked(false);
                setCallStickyDocked(false);
                setChargeStickyDocked(false);
            }
        });

        // 1. 顶部标题区：左上角大标题（随底部导航切换动态标识当前界面），右上角置顶「状态胶囊 + 重启界面」
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = dp(14);
        header.setLayoutParams(hlp);
        root.addView(header);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(titleBox);

        headerTitleView = new TextView(this);
        headerTitleView.setText(WORKSPACE_FULL_TITLES[Math.max(0, Math.min(3, activeWorkspaceTab))]);
        headerTitleView.setTextSize(26f);
        headerTitleView.setTypeface(null, Typeface.BOLD);
        headerTitleView.setTextColor(cText);
        titleBox.addView(headerTitleView);

        TextView subtitle = new TextView(this);
        subtitle.setText("外屏灵光 · " + CameraGeometry.deviceDisplayName());
        subtitle.setTextSize(12f);
        subtitle.setTextColor(cSub);
        subtitle.setPadding(0, dp(2), 0, 0);
        titleBox.addView(subtitle);

        // 右上角动作胶囊组：状态 + 一键重启系统界面
        LinearLayout rightGroup = new LinearLayout(this);
        rightGroup.setOrientation(LinearLayout.HORIZONTAL);
        rightGroup.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(rightGroup);

        statusPill = new TextView(this);
        statusPill.setTextSize(11.5f);
        statusPill.setTypeface(null, Typeface.BOLD);
        statusPill.setPadding(dp(10), dp(6), dp(10), dp(6));
        statusPill.setOnClickListener(v -> showActivationGuide());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.rightMargin = dp(6);
        statusPill.setLayoutParams(slp);
        rightGroup.addView(statusPill);

        TextView topRestartPill = new TextView(this);
        topRestartPill.setText("↻ 重启界面");
        topRestartPill.setTextSize(11.5f);
        topRestartPill.setTypeface(null, Typeface.BOLD);
        topRestartPill.setTextColor(cAccent);
        topRestartPill.setPadding(dp(10), dp(6), dp(10), dp(6));
        topRestartPill.setBackground(pillBg(dark ? 0xFF1A2540 : 0xFFEFF4FF, 0, 14));
        topRestartPill.setOnClickListener(v -> confirmAndRestartSystemUi());
        rightGroup.addView(topRestartPill);

        // 1.5 首次启用 / 新版待加载引导卡（一旦系统界面成功加载当前最新版，整张卡片自动隐藏不占空间）
        buildOnboardingCard(root);

        // === 工作区 A：息屏消息通知 ===
        notifyWorkspaceContainer = new LinearLayout(this);
        notifyWorkspaceContainer.setOrientation(LinearLayout.VERTICAL);
        notifyWorkspaceContainer.setVisibility(activeWorkspaceTab == 0 ? View.VISIBLE : View.GONE);
        root.addView(notifyWorkspaceContainer);

        // === 工作区 B：来电接管（独立专属区域，仅新版） ===
        callWorkspaceContainer = new LinearLayout(this);
        callWorkspaceContainer.setOrientation(LinearLayout.VERTICAL);
        callWorkspaceContainer.setVisibility(activeWorkspaceTab == 1 ? View.VISIBLE : View.GONE);
        buildCallWorkspace(callWorkspaceContainer);
        root.addView(callWorkspaceContainer);

        // === 工作区 C：充电动画（48fps 单次 4 秒息屏干饭/吃饱秀） ===
        chargeWorkspaceContainer = new LinearLayout(this);
        chargeWorkspaceContainer.setOrientation(LinearLayout.VERTICAL);
        chargeWorkspaceContainer.setVisibility(activeWorkspaceTab == 2 ? View.VISIBLE : View.GONE);
        buildChargeWorkspace(chargeWorkspaceContainer);
        root.addView(chargeWorkspaceContainer);

        // === 工作区 D：设置（底栏风格 / 主题 / 模块维护 / 开源与社区） ===
        settingsWorkspaceContainer = new LinearLayout(this);
        settingsWorkspaceContainer.setOrientation(LinearLayout.VERTICAL);
        settingsWorkspaceContainer.setVisibility(activeWorkspaceTab == 3 ? View.VISIBLE : View.GONE);
        buildSettingsWorkspace(settingsWorkspaceContainer);
        root.addView(settingsWorkspaceContainer);

        // 2. 顶部 1:1 实时外屏实景预览卡（隶属消息通知工作区）
        buildLivePreviewCard(notifyWorkspaceContainer);

        // 3. 卡片一：提醒方式
        addSectionHeader(notifyWorkspaceContainer, "提醒方式");
        LinearLayout modeCard = makeCard(notifyWorkspaceContainer);

        addRowLabel(modeCard, "显示内容", "「全开」同时点亮镜头流光与萌宠动画");
        addSegmentRow(modeCard,
                new String[]{"关闭", "全开", "仅光效", "仅萌宠"},
                cfg.mode,
                idx -> {
                    cfg.mode = idx;
                    applyAndPreview();
                    refreshPetCardOpacity();
                });

        addDivider(modeCard);
        addRowLabel(modeCard, "光效亮起次数", null);
        addSegmentRow(modeCard,
                new String[]{"1 次", "2 次", "3 次"},
                Math.max(0, Math.min(2, cfg.cycles - 1)),
                idx -> {
                    cfg.cycles = idx + 1;
                    applyAndPreview();
                });

        addDivider(modeCard);
        addRowLabel(modeCard, "萌宠动画间隔", "防止群消息轰炸：动画播完后需间隔该时长才播新动画，期间新消息仅用镜头光效切色提醒");
        addSegmentRow(modeCard,
                COOLDOWN_LABELS,
                indexOfInt(COOLDOWN_VALS, cfg.animCooldownSec, 0),
                idx -> {
                    cfg.animCooldownSec = COOLDOWN_VALS[idx];
                    applyAndPreview();
                });

        addDivider(modeCard);
        addRowLabel(modeCard, "触发应用范围", "「仅指定应用」可过滤无关系统或营销通知，减少无效亮屏更省电");
        addSegmentRow(modeCard,
                new String[]{"全部应用", "仅指定应用"},
                cfg.filterEnabled ? 1 : 0,
                idx -> {
                    boolean enableFilter = (idx == 1);
                    cfg.filterEnabled = enableFilter;
                    refreshAppFilterRow();
                    cfg.saveAndSync(this);
                    if (enableFilter && (cfg.allowedPackages == null || cfg.allowedPackages.isEmpty())) {
                        showAppFilterDialog();
                    }
                });

        appFilterPickerRow = new LinearLayout(this);
        appFilterPickerRow.setOrientation(LinearLayout.HORIZONTAL);
        appFilterPickerRow.setGravity(Gravity.CENTER_VERTICAL);
        appFilterPickerRow.setBackground(pillBg(cTrack, 0, 12));
        appFilterPickerRow.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams filterLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        filterLp.topMargin = dp(10);
        appFilterPickerRow.setLayoutParams(filterLp);
        appFilterPickerRow.setOnClickListener(v -> showAppFilterDialog());

        appFilterSummaryLabel = new TextView(this);
        appFilterSummaryLabel.setTextSize(12.5f);
        appFilterSummaryLabel.setTextColor(cText);
        appFilterSummaryLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        appFilterPickerRow.addView(appFilterSummaryLabel);

        TextView filterBtn = new TextView(this);
        filterBtn.setText("选择应用 ▸");
        filterBtn.setTextSize(12f);
        filterBtn.setTypeface(null, Typeface.BOLD);
        filterBtn.setTextColor(cAccent);
        filterBtn.setPadding(dp(8), dp(2), 0, dp(2));
        appFilterPickerRow.addView(filterBtn);

        modeCard.addView(appFilterPickerRow);
        refreshAppFilterRow();

        // 4. 卡片二：镜头光效
        addSectionHeader(notifyWorkspaceContainer, "镜头光效");
        LinearLayout haloCard = makeCard(notifyWorkspaceContainer);

        addRowLabel(haloCard, "镜头形状", null);
        addSegmentRow(haloCard,
                new String[]{"双摄独立", "连体胶囊", "单镜隐藏"},
                cfg.shape,
                idx -> {
                    cfg.shape = idx;
                    applyAndPreview();
                });

        addDivider(haloCard);
        addRowLabel(haloCard, "流光动效", null);
        addSegmentRow(haloCard,
                new String[]{"双环滚动", "整圈高亮", "波纹扩散"},
                cfg.haloAnimStyle,
                idx -> {
                    cfg.haloAnimStyle = idx;
                    applyAndPreview();
                });

        addDivider(haloCard);
        addRowLabel(haloCard, "保护壳贴合", "已按机身双摄坐标自动定位，按壳厚一键切换即可");
        addSegmentRow(haloCard,
                new String[]{"裸机", "钢圈壳", "厚保护壳"},
                cfg.caseFit,
                idx -> {
                    cfg.caseFit = idx;
                    applyAndPreview();
                });

        addDivider(haloCard);
        addRowLabel(haloCard, "光效亮度", null);
        addSegmentRow(haloCard,
                new String[]{"柔和", "适中", "醒目"},
                cfg.brightnessLevel,
                idx -> {
                    cfg.brightnessLevel = idx;
                    applyAndPreview();
                });

        addDivider(haloCard);
        addRowLabel(haloCard, "光效配色", null);
        buildColorPaletteRow(haloCard);

        addDivider(haloCard);
        perAppColorSwitch = addSwitchRow(haloCard,
                "跟随应用颜色",
                "微信绿、QQ 蓝、飞书青等常见应用自动匹配专属光色（开启后上方自定义配色自动取消选中）",
                cfg.perAppColor,
                checked -> {
                    if (suppressPerAppSwitchCb) return;
                    cfg.perAppColor = checked;
                    refreshColorDots();
                    applyAndPreview();
                });

        // 5. 卡片三：萌宠动画（支持 新版 48fps 丝滑动画 / 旧版经典编排 一键切换）
        addSectionHeader(notifyWorkspaceContainer, "萌宠动画");
        petCardContainer = makeCard(notifyWorkspaceContainer);

        addRowLabel(petCardContainer, "动画版本", "新版为 48fps 丝滑硬件流畅动画；旧版为完整 9 角色 17 皮肤经典编排");
        addSegmentRow(petCardContainer,
                new String[]{"新版 48fps", "旧版经典"},
                cfg.useFluidAnim ? 0 : 1,
                idx -> {
                    cfg.useFluidAnim = (idx == 0);
                    CharacterPackManager.CharacterPack validPack =
                            CharacterPackManager.findPackForCurrentEngine(this, cfg, cfg.packId);
                    if (validPack != null) {
                        cfg.packId = validPack.id;
                        ensureActionValidForPack(validPack);
                    }
                    rebuildPackAndActionRows();
                    applyAndPreview();
                });

        addDivider(petCardContainer);
        addRowLabel(petCardContainer, "选择萌宠角色", "按当前版本展示可用萌宠角色与专属皮肤");
        HorizontalScrollView packHsv = new HorizontalScrollView(this);
        packHsv.setHorizontalScrollBarEnabled(false);
        packRowContainer = new LinearLayout(this);
        packRowContainer.setOrientation(LinearLayout.HORIZONTAL);
        packHsv.addView(packRowContainer);
        petCardContainer.addView(packHsv);

        skinSectionContainer = new LinearLayout(this);
        skinSectionContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams skinSecLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        skinSecLp.topMargin = dp(12);
        skinSectionContainer.setLayoutParams(skinSecLp);
        addRowLabel(skinSectionContainer, "角色皮肤", null);
        HorizontalScrollView skinHsv = new HorizontalScrollView(this);
        skinHsv.setHorizontalScrollBarEnabled(false);
        skinRowContainer = new LinearLayout(this);
        skinRowContainer.setOrientation(LinearLayout.HORIZONTAL);
        skinHsv.addView(skinRowContainer);
        skinSectionContainer.addView(skinHsv);
        petCardContainer.addView(skinSectionContainer);

        addDivider(petCardContainer);
        addRowLabel(petCardContainer, "出现位置", "可全屏随机出场，或指定从镜头及任意边框出现");
        posGridContainer = new LinearLayout(this);
        posGridContainer.setOrientation(LinearLayout.VERTICAL);
        petCardContainer.addView(posGridContainer);

        addDivider(petCardContainer);
        addRowLabel(petCardContainer, "动作样式", null);
        actionDescLabel = new TextView(this);
        actionDescLabel.setTextSize(12f);
        actionDescLabel.setTextColor(cSub);
        actionDescLabel.setPadding(0, 0, 0, dp(9));
        petCardContainer.addView(actionDescLabel);

        // 全展开 2 列对称网格，一眼看全全部动作，无需左右滑动！
        actionGridContainer = new LinearLayout(this);
        actionGridContainer.setOrientation(LinearLayout.VERTICAL);
        petCardContainer.addView(actionGridContainer);

        addDivider(petCardContainer);
        addSwitchRow(petCardContainer,
                "萌宠携带来信图标",
                "出场时会抱着或举起对应应用的图标",
                cfg.showAppIcon,
                checked -> {
                    cfg.showAppIcon = checked;
                    applyAndPreview();
                });

        rebuildPackAndActionRows();
        refreshPetCardOpacity();

        // 6. 卡片四：智能防打扰
        addSectionHeader(notifyWorkspaceContainer, "智能防打扰");
        LinearLayout guardCard = makeCard(notifyWorkspaceContainer);

        addSwitchRow(guardCard,
                "口袋与扣桌防误亮",
                "合盖放进口袋或屏幕朝下扣在桌面时保持熄屏",
                cfg.pocketGuard,
                checked -> {
                    cfg.pocketGuard = checked;
                    applyAndPreview();
                });

        addDivider(guardCard);
        addSwitchRow(guardCard,
                "跟随系统勿扰模式",
                "开启时系统处于勿扰或专注模式则暂停提醒；关闭后即使开启勿扰也正常播放动画",
                cfg.dndSilence,
                checked -> {
                    cfg.dndSilence = checked;
                    applyAndPreview();
                });

        addDivider(guardCard);
        final LinearLayout nightTimeRow = new LinearLayout(this);
        nightTimeRow.setOrientation(LinearLayout.HORIZONTAL);
        nightTimeRow.setGravity(Gravity.CENTER_VERTICAL);
        nightTimeRow.setPadding(0, dp(4), 0, dp(6));

        final TextView nightStartPill = new TextView(this);
        final TextView nightEndPill = new TextView(this);
        final Runnable refreshNightUi = () -> {
            nightStartPill.setText("开始  " + HaloConfig.formatMinutes(cfg.nightStartMinutes));
            nightEndPill.setText("结束  " + HaloConfig.formatMinutes(cfg.nightEndMinutes));
            nightTimeRow.setAlpha(cfg.nightModeEnabled ? 1f : 0.42f);
            nightStartPill.setEnabled(cfg.nightModeEnabled);
            nightEndPill.setEnabled(cfg.nightModeEnabled);
        };

        addSwitchRow(guardCard,
                "夜间睡眠免打扰",
                "在设定的睡眠时段内不弹出息屏动画，避免夜间睡觉误亮耗电（默认 23:00 - 07:00）",
                cfg.nightModeEnabled,
                checked -> {
                    cfg.nightModeEnabled = checked;
                    refreshNightUi.run();
                    applyAndPreview();
                });

        for (int idx = 0; idx < 2; idx++) {
            final boolean isStart = (idx == 0);
            TextView pill = isStart ? nightStartPill : nightEndPill;
            pill.setTextSize(13f);
            pill.setTypeface(null, Typeface.BOLD);
            pill.setTextColor(cText);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(dp(12), dp(10), dp(12), dp(10));
            pill.setBackground(pillBg(dark ? 0xFF1F2433 : 0xFFF2F4F8, dark ? 0xFF333B52 : 0xFFDCE1EC, 12));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            pill.setLayoutParams(plp);
            pill.setOnClickListener(v -> {
                int cur = isStart ? cfg.nightStartMinutes : cfg.nightEndMinutes;
                new android.app.TimePickerDialog(
                        MainActivity.this,
                        (picker, hourOfDay, minute) -> {
                            int total = hourOfDay * 60 + minute;
                            if (isStart) cfg.nightStartMinutes = total;
                            else cfg.nightEndMinutes = total;
                            refreshNightUi.run();
                            applyAndPreview();
                        },
                        cur / 60, cur % 60, true
                ).show();
            });
            nightTimeRow.addView(pill);
            if (isStart) {
                TextView dash = new TextView(this);
                dash.setText("—");
                dash.setTextSize(14f);
                dash.setTextColor(cSub);
                dash.setGravity(Gravity.CENTER);
                dash.setPadding(dp(10), 0, dp(10), 0);
                nightTimeRow.addView(dash);
            }
        }
        refreshNightUi.run();
        guardCard.addView(nightTimeRow);

        addDivider(guardCard);
        addSwitchRow(guardCard,
                "跟随系统方向锁定",
                "开启时若系统已锁方向则按亮屏方向播放；关闭则始终按放桌面前的重力方向适配 4 方位",
                cfg.followRotationLock,
                checked -> {
                    cfg.followRotationLock = checked;
                    applyAndPreview();
                });

        // 7. 底部极简折叠项：特殊厚壳精细微调
        buildCollapsedFineTuneFooter(notifyWorkspaceContainer);

        // 8. 底部一级导航栏（支持悬浮玻璃风 / 经典固定底栏切换）
        buildBottomNavBar(outer);

        return outer;
    }

    /** 独立「来电接管」专属工作区（与「息屏通知」1:1 视觉语言统一：顶部实时预览卡 + 接管设置 + 来电萌宠 + 来电光效） */
    private void buildCallWorkspace(LinearLayout parent) {
        // 1. 顶部 1:1 实时外屏来电预览卡（与通知页 buildLivePreviewCard 保持完全一致的尺寸、圆角与按钮排布）
        LinearLayout previewCard = makeCard(parent);
        callHeroPreviewCard = previewCard;
        previewCard.setGravity(Gravity.CENTER_HORIZONTAL);

        int previewW = dp(188);
        int previewH = Math.round(previewW * (CameraGeometry.REF_H / CameraGeometry.REF_W));

        FrameLayout frame = new FrameLayout(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(previewW, previewH);
        flp.topMargin = dp(2);
        flp.bottomMargin = dp(8);
        frame.setLayoutParams(flp);
        frame.setBackground(pillBg(0xFF000000, dark ? 0xFF2B3245 : 0xFFDCE1EC, 24));
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(24));
            }
        });
        frame.setClipToOutline(true);
        frame.setOnClickListener(v -> triggerCallLivePreview());
        previewCard.addView(frame);

        callMiniPreviewView = new com.fliphalo.app.engine.CallTakeoverView(this);
        callMiniPreviewView.setConfig(cfg);
        callMiniPreviewView.setMiniPreviewMode(true);
        frame.addView(callMiniPreviewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        callHeroNowPlayingLabel = new TextView(this);
        callHeroNowPlayingLabel.setText("正在预览：Gemini · 随机来电秀");
        callHeroNowPlayingLabel.setTextSize(12f);
        callHeroNowPlayingLabel.setTextColor(cSub);
        callHeroNowPlayingLabel.setGravity(Gravity.CENTER);
        callHeroNowPlayingLabel.setPadding(0, 0, 0, dp(10));
        previewCard.addView(callHeroNowPlayingLabel);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        previewCard.addView(btnRow);

        TextView btnFullCall = makeActionButton("全屏来电预览", cAccent, cAccentText, 0, 5);
        btnFullCall.setOnClickListener(v -> triggerCallLivePreview());
        btnRow.addView(btnFullCall);

        TextView btnNextCall = makeActionButton("↻ 换一个动作", cTrack, cText, 5, 0);
        btnNextCall.setOnClickListener(v -> refreshCallMiniPreview(true));
        btnRow.addView(btnNextCall);

        // 2. 卡片一：接管设置（对应通知页「提醒方式」）
        addSectionHeader(parent, "接管设置");
        LinearLayout callSwitchCard = makeCard(parent);

        addRowLabel(callSwitchCard, "显示内容", "「全开」同时显示极光流光与来电萌宠；选「仅萌宠」可单独关闭镜头光效");
        addSegmentRow(callSwitchCard,
                new String[]{"关闭", "全开", "仅光效", "仅萌宠"},
                cfg.callMode,
                idx -> {
                    cfg.callMode = idx;
                    cfg.callTakeoverEnabled = (idx != HaloConfig.MODE_OFF);
                    cfg.saveAndSync(this);
                    if (callMiniPreviewView != null) callMiniPreviewView.setConfig(cfg);
                    if (callStickyPreviewView != null && callStickyDocked) callStickyPreviewView.setConfig(cfg);
                });

        addDivider(callSwitchCard);
        addSwitchRow(callSwitchCard,
                "跟随系统方向锁定",
                "来电仅支持竖屏 0°/180°（绝不横屏）；开启后尊重系统方向锁，关闭时响铃期间随拿取实时翻转",
                cfg.followRotationLock,
                checked -> {
                    cfg.followRotationLock = checked;
                    cfg.saveAndSync(this);
                });

        // 3. 卡片二：来电萌宠（9 大主力角色 × 3 种来电专属 24fps 动效，与通知页完全独立）
        addSectionHeader(parent, "来电萌宠");
        LinearLayout callPetCard = makeCard(parent);

        addRowLabel(callPetCard, "选择来电角色", "9 大角色全部内置 24fps 亮相+循环双段来电秀，与通知角色互不干扰");
        HorizontalScrollView roleHsv = new HorizontalScrollView(this);
        roleHsv.setHorizontalScrollBarEnabled(false);
        callRoleRowContainer = new LinearLayout(this);
        callRoleRowContainer.setOrientation(LinearLayout.HORIZONTAL);
        callRoleRowContainer.setPadding(dp(2), dp(6), dp(2), dp(4));
        roleHsv.addView(callRoleRowContainer);
        callPetCard.addView(roleHsv);
        rebuildCallRoleRow();

        addDivider(callPetCard);
        addRowLabel(callPetCard, "来电动作", "每次来电先播 1 秒探头亮相，再无缝切入持续招手循环");
        addSegmentRow(callPetCard,
                CALL_ACT_LABELS,
                indexOfStr(CALL_ACT_KEYS, cfg.callActionId, 0),
                idx -> {
                    cfg.callActionId = CALL_ACT_KEYS[idx];
                    cfg.saveAndSync(this);
                    refreshCallMiniPreview(false);
                });

        // 4. 卡片三：来电光效（保护壳贴合与亮度共用全局硬件设置，来电专属独立配色）
        addSectionHeader(parent, "来电光效");
        LinearLayout callHaloCard = makeCard(parent);

        addRowLabel(callHaloCard, "来电光效配色", "保护壳贴合与光效亮度自动沿用全局机身设置，此处可单独区分来电光色");
        buildCallColorPaletteRow(callHaloCard);

        // 若默认进入就是来电页，立即起播预览；否则待切到该 Tab 时再起播省电
        if (activeWorkspaceTab == 1) {
            refreshCallMiniPreview(false);
        }
    }

    private void buildCommunityAboutFooter(LinearLayout parent) {
        addSectionHeader(parent, "开源与社区");
        LinearLayout aboutCard = makeCard(parent);

        addLinkActionRow(aboutCard,
                "GitHub Releases（检查更新 / 源码）",
                "https://github.com/DLAlone/FlipHalo/releases",
                "点击直达 Releases 下载页（LSPosed 仓库也可直接搜索 FlipHalo）",
                true);

        addDivider(aboutCard);

        addLinkActionRow(aboutCard,
                "酷安作者主页（BUG 反馈 / 催更 / 交流）",
                "http://www.coolapk.com/u/29910257",
                "点击跳转酷安（长按可复制主页链接）",
                false);
    }

    private void addLinkActionRow(LinearLayout card, String title, final String url, String sub, boolean primaryBadge) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(2), 0, dp(2));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        info.setPadding(0, 0, dp(10), 0);
        row.addView(info);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(14f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(cText);
        info.addView(tvTitle);

        TextView tvUrl = new TextView(this);
        tvUrl.setText(url);
        tvUrl.setTextSize(11.5f);
        tvUrl.setTextColor(cAccent);
        tvUrl.setPadding(0, dp(2), 0, dp(2));
        tvUrl.setSingleLine(true);
        tvUrl.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        info.addView(tvUrl);

        TextView tvSub = new TextView(this);
        tvSub.setText(sub);
        tvSub.setTextSize(11.5f);
        tvSub.setTextColor(cSub);
        info.addView(tvSub);

        TextView goBtn = new TextView(this);
        goBtn.setText("前往 ↗");
        goBtn.setTextSize(12f);
        goBtn.setTypeface(null, Typeface.BOLD);
        goBtn.setTextColor(primaryBadge ? cAccentText : cText);
        goBtn.setPadding(dp(12), dp(7), dp(12), dp(7));
        goBtn.setBackground(pillBg(primaryBadge ? cAccent : cTrack, 0, 10));
        row.addView(goBtn);

        row.setOnClickListener(v -> {
            try {
                Intent it = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
                startActivity(it);
            } catch (Throwable t) {
                copyTextToClipboard(url);
                toast("未找到可用浏览器，已自动复制链接");
            }
        });
        row.setOnLongClickListener(v -> {
            copyTextToClipboard(url);
            toast("已复制链接：" + url);
            return true;
        });

        card.addView(row);
    }

    private void copyTextToClipboard(String text) {
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("FlipHalo", text));
            }
        } catch (Throwable ignored) {}
    }

    /** 切换一级工作区（0=息屏通知, 1=来电接管, 2=充电动画, 3=设置）并同步左上角大标题与底部导航高亮 */
    private void switchWorkspaceTab(int idx) {
        if (idx < 0 || idx > 3) idx = 0;
        activeWorkspaceTab = idx;
        if (headerTitleView != null) {
            headerTitleView.setText(WORKSPACE_FULL_TITLES[idx]);
        }
        if (notifyWorkspaceContainer != null) {
            notifyWorkspaceContainer.setVisibility(idx == 0 ? View.VISIBLE : View.GONE);
        }
        if (callWorkspaceContainer != null) {
            callWorkspaceContainer.setVisibility(idx == 1 ? View.VISIBLE : View.GONE);
        }
        if (chargeWorkspaceContainer != null) {
            chargeWorkspaceContainer.setVisibility(idx == 2 ? View.VISIBLE : View.GONE);
        }
        if (settingsWorkspaceContainer != null) {
            settingsWorkspaceContainer.setVisibility(idx == 3 ? View.VISIBLE : View.GONE);
        }
        updateBottomNavSelection(true);
        setStickyDocked(false);
        setCallStickyDocked(false);
        setChargeStickyDocked(false);
        if (mainScrollView != null) {
            mainScrollView.scrollTo(0, 0);
        }
        if (idx == 0) {
            if (callMiniPreviewView != null) callMiniPreviewView.stopAndRelease();
            if (chargeMiniPreviewView != null) chargeMiniPreviewView.stopAndRelease();
            if (miniPreviewView != null) miniPreviewView.setConfig(cfg);
        } else if (idx == 1) {
            if (miniPreviewView != null) miniPreviewView.stopAndRelease();
            if (chargeMiniPreviewView != null) chargeMiniPreviewView.stopAndRelease();
            refreshCallMiniPreview(false);
        } else if (idx == 2) {
            if (miniPreviewView != null) miniPreviewView.stopAndRelease();
            if (callMiniPreviewView != null) callMiniPreviewView.stopAndRelease();
            refreshChargeMiniPreview(false);
        } else {
            releaseAllPreviewViews();
            updateSettingsStatusText();
        }
    }

    /** 独立「设置」页：外观与导航（悬浮玻璃 / 经典固定）、深浅主题、模块状态与维护、GitHub Releases & 酷安主页 */
    private void buildSettingsWorkspace(LinearLayout parent) {
        addSectionHeader(parent, "外观与导航");
        LinearLayout appearanceCard = makeCard(parent);
        addRowLabel(appearanceCard, "底部导航栏风格", "悬浮玻璃风可让内容从胶囊后穿过；经典固定风贴底对齐");
        addSegmentRow(appearanceCard,
                new String[]{"悬浮玻璃", "经典固定"},
                navStyle,
                idx -> {
                    if (idx == navStyle) return;
                    navStyle = idx;
                    getSharedPreferences(PREFS_UI, MODE_PRIVATE).edit().putInt(PREF_NAV_STYLE, navStyle).apply();
                    applyBottomNavStyle();
                    Window w = getWindow();
                    if (w != null) {
                        w.setNavigationBarColor(navStyle == 1 ? cCard : cBg);
                    }
                });

        addDivider(appearanceCard);
        addRowLabel(appearanceCard, "界面主题", "切换应用主界面的浅色 / 深色显示模式");
        addSegmentRow(appearanceCard,
                new String[]{"跟随系统", "浅色", "深色"},
                themeMode,
                idx -> {
                    if (idx == themeMode) return;
                    themeMode = idx;
                    getSharedPreferences(PREFS_UI, MODE_PRIVATE).edit().putInt(PREF_THEME_MODE, themeMode).apply();
                    recreate();
                });

        addSectionHeader(parent, "模块与维护");
        LinearLayout maintainCard = makeCard(parent);

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout statusInfo = new LinearLayout(this);
        statusInfo.setOrientation(LinearLayout.VERTICAL);
        statusInfo.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusInfo.setPadding(0, 0, dp(10), 0);
        TextView stTitle = new TextView(this);
        stTitle.setText("模块运行状态");
        stTitle.setTextSize(14f);
        stTitle.setTypeface(null, Typeface.BOLD);
        stTitle.setTextColor(cText);
        statusInfo.addView(stTitle);

        settingsStatusSummary = new TextView(this);
        settingsStatusSummary.setTextSize(12f);
        settingsStatusSummary.setTextColor(cSub);
        settingsStatusSummary.setPadding(0, dp(3), 0, 0);
        statusInfo.addView(settingsStatusSummary);
        updateSettingsStatusText();
        statusRow.addView(statusInfo);

        TextView guideBtn = new TextView(this);
        guideBtn.setText("激活指南");
        guideBtn.setTextSize(12f);
        guideBtn.setTypeface(null, Typeface.BOLD);
        guideBtn.setTextColor(cAccent);
        guideBtn.setPadding(dp(12), dp(7), dp(12), dp(7));
        guideBtn.setBackground(pillBg(dark ? 0xFF1A2540 : 0xFFEFF4FF, 0, 10));
        guideBtn.setOnClickListener(v -> showActivationGuide());
        statusRow.addView(guideBtn);
        maintainCard.addView(statusRow);

        addDivider(maintainCard);

        LinearLayout resetRow = new LinearLayout(this);
        resetRow.setOrientation(LinearLayout.HORIZONTAL);
        resetRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout resetInfo = new LinearLayout(this);
        resetInfo.setOrientation(LinearLayout.VERTICAL);
        resetInfo.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        resetInfo.setPadding(0, 0, dp(10), 0);
        TextView rsTitle = new TextView(this);
        rsTitle.setText("恢复默认配置");
        rsTitle.setTextSize(14f);
        rsTitle.setTypeface(null, Typeface.BOLD);
        rsTitle.setTextColor(cText);
        resetInfo.addView(rsTitle);
        TextView rsSub = new TextView(this);
        rsSub.setText("将通知、来电接管与充电动画全部恢复为推荐出厂设置");
        rsSub.setTextSize(12f);
        rsSub.setTextColor(cSub);
        rsSub.setPadding(0, dp(2), 0, 0);
        resetInfo.addView(rsSub);
        resetRow.addView(resetInfo);

        TextView resetBtn = new TextView(this);
        resetBtn.setText("重置");
        resetBtn.setTextSize(12f);
        resetBtn.setTypeface(null, Typeface.BOLD);
        resetBtn.setTextColor(cWarn);
        resetBtn.setPadding(dp(14), dp(7), dp(14), dp(7));
        resetBtn.setBackground(pillBg(cWarnBg, 0, 10));
        resetBtn.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("恢复默认配置")
                .setMessage("确定将所有光效、萌宠、来电与充电设置恢复为默认参数吗？")
                .setPositiveButton("确定恢复", (d, w) -> {
                    cfg = new HaloConfig();
                    cfg.saveAndSync(MainActivity.this);
                    toast("已恢复默认配置");
                    recreate();
                })
                .setNegativeButton("取消", null)
                .show());
        resetRow.addView(resetBtn);
        maintainCard.addView(resetRow);

        buildCommunityAboutFooter(parent);

        TextView verCaption = new TextView(this);
        String verLabel = "FlipHalo";
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            verLabel = "FlipHalo v" + pi.versionName + " (" + pi.versionCode + ") · " + CameraGeometry.deviceDisplayName();
        } catch (Throwable ignored) {}
        verCaption.setText(verLabel);
        verCaption.setTextSize(11.5f);
        verCaption.setTextColor(cSub);
        verCaption.setGravity(Gravity.CENTER_HORIZONTAL);
        verCaption.setPadding(0, dp(14), 0, dp(4));
        parent.addView(verCaption);
    }

    private void updateSettingsStatusText() {
        if (settingsStatusSummary == null) return;
        boolean lposedOn = FlipHaloBridge.isModuleActive();
        boolean upToDate = isSysUiUpToDate();
        String stateText = upToDate
                ? "系统界面已加载最新模块"
                : (sysUiPongReceived ? "系统界面需重启加载新版" : (lposedOn ? "LSPosed 已激活，待重启系统界面" : "LSPosed 尚未激活"));
        settingsStatusSummary.setText(stateText + " · Root " + (rootGranted ? "已授权" : "未授权/免Root模式"));
    }

    /** 构建底部 4 项短词导航栏（通知 · 来电 · 充电 · 设置） */
    private void buildBottomNavBar(FrameLayout outer) {
        bottomNavHost = new FrameLayout(this);
        bottomNavHost.setClipToPadding(false);
        bottomNavHost.setClipChildren(false);

        bottomNavSlidingPill = new View(this);
        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT);
        bottomNavSlidingPill.setLayoutParams(pillLp);
        bottomNavHost.addView(bottomNavSlidingPill);

        bottomNavRow = new LinearLayout(this);
        bottomNavRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomNavRow.setGravity(Gravity.CENTER_VERTICAL);
        bottomNavRow.setClipToPadding(false);
        bottomNavHost.addView(bottomNavRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        for (int i = 0; i < 4; i++) {
            final int tabIdx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            item.setPadding(dp(2), dp(7), dp(2), dp(7));

            FrameLayout iconWrap = new FrameLayout(this);
            LinearLayout.LayoutParams iwLp = new LinearLayout.LayoutParams(dp(56), dp(30));
            iwLp.bottomMargin = dp(2);
            iconWrap.setLayoutParams(iwLp);

            NavIconView icon = new NavIconView(this, i);
            FrameLayout.LayoutParams icLp = new FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER);
            icon.setLayoutParams(icLp);
            iconWrap.addView(icon);
            item.addView(iconWrap);

            TextView label = new TextView(this);
            label.setText(NAV_SHORT_LABELS[i]);
            label.setTextSize(12.5f);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            item.addView(label);

            item.setOnClickListener(v -> {
                if (activeWorkspaceTab != tabIdx) {
                    switchWorkspaceTab(tabIdx);
                } else if (mainScrollView != null) {
                    mainScrollView.smoothScrollTo(0, 0);
                }
            });

            bottomNavItems[i] = item;
            bottomNavIconWraps[i] = iconWrap;
            bottomNavIcons[i] = icon;
            bottomNavLabels[i] = label;
            bottomNavRow.addView(item);
        }

        bottomNavHost.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                updateBottomNavSelection(false);
            }
        });

        outer.addView(bottomNavHost);
        applyBottomNavStyle();
        updateBottomNavSelection(false);
    }

    /** 根据 navStyle 应用「悬浮玻璃风」或「经典固定风」外观与外边距 */
    private void applyBottomNavStyle() {
        if (bottomNavHost == null) return;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        if (navStyle == 0) {
            // 悬浮玻璃风：抬高悬浮距底栏，胶囊底色完整包裹「图标 + 汉字」并带滑动玻璃动效
            lp.leftMargin = dp(16);
            lp.rightMargin = dp(16);
            lp.bottomMargin = sysNavInsetBottom + dp(24);
            bottomNavHost.setLayoutParams(lp);
            bottomNavHost.setPadding(dp(6), dp(6), dp(6), dp(6));
            bottomNavHost.setElevation(dp(14));

            GradientDrawable glass = new GradientDrawable();
            glass.setCornerRadius(dp(32));
            glass.setColor(dark ? 0xE0161B26 : 0xF0FFFFFF);
            glass.setStroke(dp(1), dark ? 0x42FFFFFF : 0x240F172A);
            bottomNavHost.setBackground(glass);

            for (int i = 0; i < 4; i++) {
                if (bottomNavItems[i] != null) {
                    bottomNavItems[i].setPadding(dp(2), dp(7), dp(2), dp(7));
                }
            }
            if (bottomNavSlidingPill != null) {
                bottomNavSlidingPill.setVisibility(View.VISIBLE);
                GradientDrawable pill = new GradientDrawable();
                pill.setCornerRadius(dp(26));
                pill.setColor(dark ? 0x3D5B8BFF : 0x1E3B6CF5);
                pill.setStroke(dp(1), dark ? 0x527DA6FF : 0x2B3B6CF5);
                bottomNavSlidingPill.setBackground(pill);
            }
        } else {
            // 经典固定风：SSU / LSPosed 同款贴底全宽导航栏 + 顶部细分隔线
            lp.leftMargin = 0;
            lp.rightMargin = 0;
            lp.bottomMargin = 0;
            bottomNavHost.setLayoutParams(lp);
            bottomNavHost.setPadding(dp(8), dp(8), dp(8), sysNavInsetBottom + dp(8));
            bottomNavHost.setElevation(dp(8));

            GradientDrawable topHairline = new GradientDrawable();
            topHairline.setColor(cStroke);
            GradientDrawable solidBg = new GradientDrawable();
            solidBg.setColor(cCard);
            LayerDrawable barBg = new LayerDrawable(new Drawable[]{topHairline, solidBg});
            barBg.setLayerInset(1, 0, dp(1), 0, 0);
            bottomNavHost.setBackground(barBg);

            for (int i = 0; i < 4; i++) {
                if (bottomNavItems[i] != null) {
                    bottomNavItems[i].setPadding(dp(2), dp(4), dp(2), dp(4));
                }
            }
            if (bottomNavSlidingPill != null) {
                bottomNavSlidingPill.setVisibility(View.GONE);
            }
        }
        updateBottomNavSelection(false);
    }

    private void updateBottomNavSelection(boolean animate) {
        for (int i = 0; i < 4; i++) {
            boolean sel = (i == activeWorkspaceTab);
            if (bottomNavIcons[i] != null) {
                bottomNavIcons[i].setTintColor(sel ? cAccent : cSub, sel);
            }
            if (bottomNavLabels[i] != null) {
                bottomNavLabels[i].setTextColor(sel ? cAccent : cSub);
                bottomNavLabels[i].setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
            }
            if (bottomNavIconWraps[i] != null) {
                if (navStyle == 1 && sel) {
                    int pillColor = dark ? 0x335B8BFF : 0x1F3B6CF5;
                    bottomNavIconWraps[i].setBackground(pillBg(pillColor, 0, 15));
                } else {
                    bottomNavIconWraps[i].setBackground(null);
                }
            }
        }
        if (navStyle == 0 && bottomNavSlidingPill != null && bottomNavRow != null) {
            bottomNavHost.post(() -> {
                int rowW = bottomNavRow.getWidth();
                int rowH = bottomNavRow.getHeight();
                if (rowW <= 0 || rowH <= 0) return;
                int slotW = rowW / 4;
                ViewGroup.LayoutParams plp = bottomNavSlidingPill.getLayoutParams();
                if (plp.width != slotW || plp.height != rowH) {
                    plp.width = slotW;
                    plp.height = rowH;
                    bottomNavSlidingPill.setLayoutParams(plp);
                }
                float targetX = activeWorkspaceTab * (float) slotW;
                if (animate) {
                    bottomNavSlidingPill.animate().cancel();
                    bottomNavSlidingPill.animate()
                            .translationX(targetX)
                            .setDuration(240L)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(0.65f))
                            .start();
                } else {
                    bottomNavSlidingPill.animate().cancel();
                    bottomNavSlidingPill.setTranslationX(targetX);
                }
            });
        }
    }

    /** 极简矢量底部导航图标（0=通知铃铛, 1=来电听筒, 2=充电闪电, 3=设置齿轮） */
    private static final class NavIconView extends View {
        private final int kind;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private boolean active = false;

        NavIconView(Context ctx, int kind) {
            super(ctx);
            this.kind = kind;
            float d = ctx.getResources().getDisplayMetrics().density;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(2.0f * d);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            fillPaint.setStyle(Paint.Style.FILL);
        }

        void setTintColor(int color, boolean active) {
            this.active = active;
            strokePaint.setColor(color);
            fillPaint.setColor((color & 0x00FFFFFF) | 0x2E000000);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float u = Math.min(w, h) / 24f;
            path.reset();
            if (kind == 0) {
                // 通知铃铛
                path.moveTo(6f * u, 16f * u);
                path.lineTo(18f * u, 16f * u);
                path.cubicTo(16.6f * u, 14.4f * u, 16.5f * u, 11.5f * u, 16.5f * u, 9.5f * u);
                path.cubicTo(16.5f * u, 6.4f * u, 14.5f * u, 4.2f * u, 12f * u, 4.2f * u);
                path.cubicTo(9.5f * u, 4.2f * u, 7.5f * u, 6.4f * u, 7.5f * u, 9.5f * u);
                path.cubicTo(7.5f * u, 11.5f * u, 7.4f * u, 14.4f * u, 6f * u, 16f * u);
                path.close();
                if (active) c.drawPath(path, fillPaint);
                c.drawPath(path, strokePaint);
                c.drawLine(4.5f * u, 16f * u, 19.5f * u, 16f * u, strokePaint);
                rect.set(9.8f * u, 17.5f * u, 14.2f * u, 20.5f * u);
                c.drawArc(rect, 0f, 180f, false, strokePaint);
            } else if (kind == 1) {
                // 来电听筒
                path.moveTo(6.5f * u, 4.8f * u);
                path.lineTo(9.2f * u, 4.8f * u);
                path.lineTo(10.6f * u, 8.6f * u);
                path.lineTo(8.6f * u, 10.4f * u);
                path.quadTo(10.2f * u, 13.8f * u, 13.6f * u, 15.4f * u);
                path.lineTo(15.4f * u, 13.4f * u);
                path.lineTo(19.2f * u, 14.8f * u);
                path.lineTo(19.2f * u, 17.5f * u);
                path.cubicTo(19.2f * u, 18.8f * u, 18.1f * u, 19.8f * u, 16.8f * u, 19.6f * u);
                path.cubicTo(9.8f * u, 18.9f * u, 5.1f * u, 14.2f * u, 4.4f * u, 7.2f * u);
                path.cubicTo(4.2f * u, 5.9f * u, 5.2f * u, 4.8f * u, 6.5f * u, 4.8f * u);
                path.close();
                if (active) c.drawPath(path, fillPaint);
                c.drawPath(path, strokePaint);
            } else if (kind == 2) {
                // 充电闪电
                path.moveTo(13.2f * u, 3.2f * u);
                path.lineTo(6.2f * u, 13.2f * u);
                path.lineTo(11.6f * u, 13.2f * u);
                path.lineTo(10.8f * u, 20.8f * u);
                path.lineTo(17.8f * u, 10.8f * u);
                path.lineTo(12.4f * u, 10.8f * u);
                path.close();
                if (active) c.drawPath(path, fillPaint);
                c.drawPath(path, strokePaint);
            } else {
                // 设置齿轮（圆环 + 6 齿）
                float cx = 12f * u;
                float cy = 12f * u;
                if (active) c.drawCircle(cx, cy, 6.2f * u, fillPaint);
                c.drawCircle(cx, cy, 3.2f * u, strokePaint);
                c.drawCircle(cx, cy, 6.5f * u, strokePaint);
                for (int a = 0; a < 360; a += 60) {
                    double rad = Math.toRadians(a);
                    float x1 = cx + (float) Math.cos(rad) * 6.8f * u;
                    float y1 = cy + (float) Math.sin(rad) * 6.8f * u;
                    float x2 = cx + (float) Math.cos(rad) * 9.0f * u;
                    float y2 = cy + (float) Math.sin(rad) * 9.0f * u;
                    c.drawLine(x1, y1, x2, y2, strokePaint);
                }
            }
        }
    }

    private void triggerCallLivePreview() {
        cfg.saveAndSync(this);
        Intent it = new Intent(FlipHaloBridge.ACTION_PREVIEW_CALL);
        it.putExtra(FlipHaloBridge.EXTRA_CONFIG_JSON, cfg.toJson());
        sendBroadcast(it);
        Toast.makeText(MainActivity.this, "已触发外屏模拟来电（向上滑动红/绿按钮退出）", Toast.LENGTH_SHORT).show();
    }

    private void rebuildCallRoleRow() {
        if (callRoleRowContainer == null) return;
        callRoleRowContainer.removeAllViews();
        List<CharacterPackManager.CharacterPack> allPacks = CharacterPackManager.listPacks(this, cfg);
        List<CharacterPackManager.RoleGroup> roles = CharacterPackManager.groupPacksByRole(allPacks);
        String curRole = (cfg.callRoleId != null && !cfg.callRoleId.isEmpty()) ? cfg.callRoleId : "gemini";
        for (CharacterPackManager.RoleGroup role : roles) {
            boolean selected = role.roleId.equals(curRole);
            CharacterPackManager.CharacterPack defaultPack = role.skins.get(0);
            LinearLayout card = makeRoleCard(role, defaultPack, selected, false);
            card.setOnClickListener(v -> {
                if (role.roleId.equals(cfg.callRoleId)) return;
                cfg.callRoleId = role.roleId;
                cfg.saveAndSync(this);
                rebuildCallRoleRow();
                refreshCallMiniPreview(false);
            });
            callRoleRowContainer.addView(card);
        }
    }

    private void buildCallColorPaletteRow(LinearLayout card) {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(4), dp(2), dp(4));
        hsv.addView(row);
        card.addView(hsv);

        callColorDotViews.clear();
        for (int c : HaloConfig.PRESET_COLORS) {
            TextView dot = new TextView(this);
            int sz = dp(34);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sz, sz);
            lp.rightMargin = dp(10);
            dot.setLayoutParams(lp);
            dot.setGravity(Gravity.CENTER);
            dot.setTextSize(14f);
            dot.setTypeface(null, Typeface.BOLD);
            dot.setTag(c);
            dot.setOnClickListener(v -> {
                cfg.callColor = c;
                refreshCallColorDots();
                cfg.saveAndSync(this);
                if (callMiniPreviewView != null) {
                    callMiniPreviewView.setConfig(cfg);
                }
                if (callStickyPreviewView != null && callStickyDocked) {
                    callStickyPreviewView.setConfig(cfg);
                }
            });
            callColorDotViews.add(dot);
            row.addView(dot);
        }
        refreshCallColorDots();
    }

    private void refreshCallColorDots() {
        for (TextView dot : callColorDotViews) {
            int c = (Integer) dot.getTag();
            boolean sel = (c == cfg.callColor);
            boolean isLightDot = isLightColor(c);
            if (sel) {
                GradientDrawable halo = new GradientDrawable();
                halo.setShape(GradientDrawable.OVAL);
                halo.setColor(0x00000000);
                halo.setStroke(dp(2), cText);
                GradientDrawable inner = new GradientDrawable();
                inner.setShape(GradientDrawable.OVAL);
                inner.setColor(c);
                if (c == 0xFFFFFFFF && !dark) inner.setStroke(1, 0xFFD1D5DB);
                LayerDrawable ld = new LayerDrawable(new Drawable[]{halo, inner});
                int inset = dp(3);
                ld.setLayerInset(1, inset, inset, inset, inset);
                dot.setBackground(ld);
                dot.setText("✓");
                dot.setTextColor(isLightDot ? 0xFF111827 : 0xFFFFFFFF);
            } else {
                GradientDrawable inner = new GradientDrawable();
                inner.setShape(GradientDrawable.OVAL);
                inner.setColor(c);
                if (c == 0xFFFFFFFF && !dark) inner.setStroke(1, 0xFFD1D5DB);
                LayerDrawable ld = new LayerDrawable(new Drawable[]{inner});
                int inset = dp(3);
                ld.setLayerInset(0, inset, inset, inset, inset);
                dot.setBackground(ld);
                dot.setText("");
            }
        }
    }

    private void refreshCallMiniPreview(boolean forceNextAction) {
        if (callMiniPreviewView == null) return;
        String[] pool = {"call_peek", "call_handset", "call_dance"};
        String targetAct;
        if (!forceNextAction && !"random".equals(cfg.callActionId)) {
            targetAct = cfg.callActionId;
        } else {
            int curIdx = 0;
            for (int i = 0; i < pool.length; i++) {
                if (pool[i].equals(lastPreviewedCallActionId)) {
                    curIdx = i;
                    break;
                }
            }
            targetAct = pool[(curIdx + 1) % pool.length];
        }
        lastPreviewedCallActionId = targetAct;
        String actLabel = CALL_ACT_LABELS[indexOfStr(CALL_ACT_KEYS, targetAct, 1)];
        String roleName = cfg.callRoleId != null ? cfg.callRoleId.toUpperCase(java.util.Locale.US) : "GEMINI";
        if (callStickyDocked && callStickyPreviewView != null) {
            callStickyPreviewView.reloadMiniPreview(cfg, targetAct);
        } else {
            callMiniPreviewView.reloadMiniPreview(cfg, targetAct);
        }
        if (callHeroNowPlayingLabel != null) {
            callHeroNowPlayingLabel.setText("正在预览：" + roleName + " · " + actLabel);
        }
        if (callStickyNowPlayingLabel != null) {
            callStickyNowPlayingLabel.setText(roleName + " · " + actLabel);
        }
    }

    private LinearLayout buildCallStickyFloatingPreviewBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(pillBg(cCard, dark ? 0xFF333B52 : 0xFFD9E0EE, 18));
        bar.setPadding(dp(12), dp(10), dp(12), dp(10));
        bar.setElevation(dp(10));

        int pw = dp(84);
        int ph = Math.round(pw * (CameraGeometry.REF_H / CameraGeometry.REF_W));
        FrameLayout frame = new FrameLayout(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(pw, ph);
        flp.rightMargin = dp(12);
        frame.setLayoutParams(flp);
        frame.setBackground(pillBg(0xFF000000, dark ? 0xFF2B3245 : 0xFFDCE1EC, 14));
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
            }
        });
        frame.setClipToOutline(true);
        frame.setOnClickListener(v -> triggerCallLivePreview());
        bar.addView(frame);

        callStickyPreviewView = new com.fliphalo.app.engine.CallTakeoverView(this);
        callStickyPreviewView.setConfig(cfg);
        callStickyPreviewView.setMiniPreviewMode(true);
        frame.addView(callStickyPreviewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(infoCol);

        TextView head = new TextView(this);
        head.setText("来电实时预览");
        head.setTextSize(13f);
        head.setTypeface(null, Typeface.BOLD);
        head.setTextColor(cText);
        infoCol.addView(head);

        callStickyNowPlayingLabel = new TextView(this);
        callStickyNowPlayingLabel.setText("切换角色或动作即可实时播放");
        callStickyNowPlayingLabel.setTextSize(12.5f);
        callStickyNowPlayingLabel.setTypeface(null, Typeface.BOLD);
        callStickyNowPlayingLabel.setTextColor(cAccent);
        callStickyNowPlayingLabel.setSingleLine(true);
        callStickyNowPlayingLabel.setPadding(0, dp(4), 0, dp(8));
        infoCol.addView(callStickyNowPlayingLabel);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        infoCol.addView(actions);

        TextView replayBtn = new TextView(this);
        replayBtn.setText("↻ 换动作");
        replayBtn.setTextSize(12f);
        replayBtn.setTypeface(null, Typeface.BOLD);
        replayBtn.setTextColor(cText);
        replayBtn.setGravity(Gravity.CENTER);
        replayBtn.setPadding(dp(10), dp(7), dp(10), dp(7));
        replayBtn.setBackground(pillBg(cTrack, 0, 10));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rlp.rightMargin = dp(8);
        replayBtn.setLayoutParams(rlp);
        replayBtn.setOnClickListener(v -> refreshCallMiniPreview(true));
        actions.addView(replayBtn);

        TextView fullBtn = new TextView(this);
        fullBtn.setText("全屏预览");
        fullBtn.setTextSize(12f);
        fullBtn.setTypeface(null, Typeface.BOLD);
        fullBtn.setTextColor(cAccentText);
        fullBtn.setGravity(Gravity.CENTER);
        fullBtn.setPadding(dp(10), dp(7), dp(10), dp(7));
        fullBtn.setBackground(pillBg(cAccent, 0, 10));
        fullBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fullBtn.setOnClickListener(v -> triggerCallLivePreview());
        actions.addView(fullBtn);

        return bar;
    }

    private void setCallStickyDocked(boolean dock) {
        if (activeWorkspaceTab != 1) dock = false;
        if (callStickyDocked == dock || callStickyPreviewCard == null) return;
        callStickyDocked = dock;
        if (dock) {
            if (callMiniPreviewView != null) callMiniPreviewView.stopAndRelease();
            callStickyPreviewCard.setVisibility(View.VISIBLE);
            if (callStickyPreviewView != null) {
                callStickyPreviewView.reloadMiniPreview(cfg, lastPreviewedCallActionId);
            }
        } else {
            callStickyPreviewCard.setVisibility(View.GONE);
            if (callStickyPreviewView != null) callStickyPreviewView.stopAndRelease();
            if (activeWorkspaceTab == 1 && callMiniPreviewView != null) {
                callMiniPreviewView.reloadMiniPreview(cfg, lastPreviewedCallActionId);
            }
        }
    }

    // ==================== 独立「充电动画」工作区（1:1 统一视觉规范） ====================

    private void buildChargeWorkspace(LinearLayout parent) {
        LinearLayout previewCard = makeCard(parent);
        chargeHeroPreviewCard = previewCard;
        previewCard.setGravity(Gravity.CENTER_HORIZONTAL);

        int previewW = dp(188);
        int previewH = Math.round(previewW * (CameraGeometry.REF_H / CameraGeometry.REF_W));

        FrameLayout frame = new FrameLayout(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(previewW, previewH);
        flp.topMargin = dp(2);
        flp.bottomMargin = dp(8);
        frame.setLayoutParams(flp);
        frame.setBackground(pillBg(0xFF000000, dark ? 0xFF2B3245 : 0xFFDCE1EC, 24));
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(24));
            }
        });
        frame.setClipToOutline(true);
        frame.setOnClickListener(v -> triggerChargeLivePreview());
        previewCard.addView(frame);

        chargeMiniPreviewView = new com.fliphalo.app.engine.ChargeAnimView(this);
        chargeMiniPreviewView.setConfig(cfg);
        chargeMiniPreviewView.setMiniPreviewMode(true);
        frame.addView(chargeMiniPreviewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        chargeHeroNowPlayingLabel = new TextView(this);
        chargeHeroNowPlayingLabel.setText("正在预览：GEMINI · 干饭中");
        chargeHeroNowPlayingLabel.setTextSize(12f);
        chargeHeroNowPlayingLabel.setTextColor(cSub);
        chargeHeroNowPlayingLabel.setGravity(Gravity.CENTER);
        chargeHeroNowPlayingLabel.setPadding(0, 0, 0, dp(10));
        previewCard.addView(chargeHeroNowPlayingLabel);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        previewCard.addView(btnRow);

        TextView btnFullCharge = makeActionButton("全屏充电预览", cAccent, cAccentText, 0, 5);
        btnFullCharge.setOnClickListener(v -> triggerChargeLivePreview());
        btnRow.addView(btnFullCharge);

        TextView btnNextCharge = makeActionButton("↻ 换一个状态", cTrack, cText, 5, 0);
        btnNextCharge.setOnClickListener(v -> refreshChargeMiniPreview(true));
        btnRow.addView(btnNextCharge);

        addSectionHeader(parent, "充电设置");
        LinearLayout chargeSwitchCard = makeCard(parent);

        addRowLabel(chargeSwitchCard, "显示内容", "仅合盖息屏状态下生效，插电显示干饭，充满显示吃饱，未满拔电显示还没吃饱；选「仅萌宠」可关闭镜头光效");
        addSegmentRow(chargeSwitchCard,
                new String[]{"关闭", "全开", "仅光效", "仅萌宠"},
                cfg.chargeMode,
                idx -> {
                    cfg.chargeMode = idx;
                    cfg.chargeAnimEnabled = (idx != HaloConfig.MODE_OFF);
                    applyAndPreviewCharge();
                });

        addDivider(chargeSwitchCard);
        addRowLabel(chargeSwitchCard, "满电阈值（吃饱电量）", "适配系统智能充电：充到设定电量即弹出「吃饱了」动画提醒拔掉充电器");
        LinearLayout thresholdWrap = new LinearLayout(this);
        thresholdWrap.setOrientation(LinearLayout.VERTICAL);
        chargeSwitchCard.addView(thresholdWrap);

        Runnable[] rebuildThresholdRow = new Runnable[1];
        rebuildThresholdRow[0] = () -> {
            thresholdWrap.removeAllViews();
            int cur = cfg.chargeFullThreshold;
            int selIdx = (cur == 80) ? 0 : (cur == 90) ? 1 : (cur == 100) ? 2 : 3;
            String customLabel = (selIdx == 3) ? ("自定义(" + cur + "%)") : "自定义";
            addSegmentRow(thresholdWrap,
                    new String[]{"80%", "90%", "100%", customLabel},
                    selIdx,
                    idx -> {
                        if (idx == 0) {
                            cfg.chargeFullThreshold = 80;
                            cfg.saveAndSync(this);
                            rebuildThresholdRow[0].run();
                            refreshChargeMiniPreview(false);
                        } else if (idx == 1) {
                            cfg.chargeFullThreshold = 90;
                            cfg.saveAndSync(this);
                            rebuildThresholdRow[0].run();
                            refreshChargeMiniPreview(false);
                        } else if (idx == 2) {
                            cfg.chargeFullThreshold = 100;
                            cfg.saveAndSync(this);
                            rebuildThresholdRow[0].run();
                            refreshChargeMiniPreview(false);
                        } else {
                            showCustomChargeThresholdDialog(() -> {
                                rebuildThresholdRow[0].run();
                                refreshChargeMiniPreview(false);
                            });
                        }
                    });
        };
        rebuildThresholdRow[0].run();

        addDivider(chargeSwitchCard);
        addSwitchRow(chargeSwitchCard,
                "跟随系统方向锁定",
                "充电仅支持竖屏 0°/180°（绝不横屏）；开启后尊重系统方向锁，关闭时随拿取实时上下翻转",
                cfg.followRotationLock,
                checked -> {
                    cfg.followRotationLock = checked;
                    cfg.saveAndSync(this);
                });

        addSectionHeader(parent, "充电萌宠");
        LinearLayout chargePetCard = makeCard(parent);

        addRowLabel(chargePetCard, "选择充电角色", "经典原版 9 大萌宠专属吃播，支持干饭 / 吃饱 / 还没吃饱三态（部分角色待补充时自动回退）");
        HorizontalScrollView roleHsv = new HorizontalScrollView(this);
        roleHsv.setHorizontalScrollBarEnabled(false);
        chargeRoleRowContainer = new LinearLayout(this);
        chargeRoleRowContainer.setOrientation(LinearLayout.HORIZONTAL);
        chargeRoleRowContainer.setPadding(dp(2), dp(6), dp(2), dp(4));
        roleHsv.addView(chargeRoleRowContainer);
        chargePetCard.addView(roleHsv);
        rebuildChargeRoleRow();

        addDivider(chargePetCard);
        addRowLabel(chargePetCard, "预览充电状态", "真实充放电将自动对应：插电(干饭中) / 充满(吃饱了) / 未满拔电(还没吃饱)");
        addSegmentRow(chargePetCard,
                CHARGE_ACT_LABELS,
                indexOfStr(CHARGE_ACT_KEYS, cfg.chargeActionId, 0),
                idx -> {
                    cfg.chargeActionId = CHARGE_ACT_KEYS[idx];
                    cfg.saveAndSync(this);
                    refreshChargeMiniPreview(false);
                });

        addSectionHeader(parent, "充电光效");
        LinearLayout chargeHaloCard = makeCard(parent);

        addRowLabel(chargeHaloCard, "镜头形状", "自动匹配 MIX Flip 物理双摄布局");
        addSegmentRow(chargeHaloCard,
                new String[]{"双摄独立", "连体胶囊", "单镜隐蔽"},
                cfg.chargeHaloShape,
                idx -> {
                    cfg.chargeHaloShape = idx;
                    applyAndPreviewCharge();
                });

        addDivider(chargeHaloCard);
        addRowLabel(chargeHaloCard, "流光动效", null);
        addSegmentRow(chargeHaloCard,
                new String[]{"双环滚动", "整圈高亮", "波纹扩散"},
                cfg.chargeHaloAnimStyle,
                idx -> {
                    cfg.chargeHaloAnimStyle = idx;
                    applyAndPreviewCharge();
                });

        addDivider(chargeHaloCard);
        addRowLabel(chargeHaloCard, "保护壳贴合", "决定充电光环紧贴镜头金属圈外沿的精准尺寸");
        addSegmentRow(chargeHaloCard,
                new String[]{"裸机贴合", "钢圈保护壳", "加厚保护壳"},
                cfg.chargeCaseFit,
                idx -> {
                    cfg.chargeCaseFit = idx;
                    applyAndPreviewCharge();
                });

        addDivider(chargeHaloCard);
        addRowLabel(chargeHaloCard, "光效亮度", null);
        addSegmentRow(chargeHaloCard,
                new String[]{"柔和", "适中", "醒目"},
                cfg.chargeBrightnessLevel,
                idx -> {
                    cfg.chargeBrightnessLevel = idx;
                    applyAndPreviewCharge();
                });

        addDivider(chargeHaloCard);
        addRowLabel(chargeHaloCard, "充电光效配色", "充满电时自动切为翡翠绿高亮提示；其余充电/拔电状态使用此处所选光色");
        buildChargeColorPaletteRow(chargeHaloCard);

        if (activeWorkspaceTab == 2) {
            refreshChargeMiniPreview(false);
        }
    }

    private void applyAndPreviewCharge() {
        cfg.saveAndSync(this);
        if (chargeMiniPreviewView != null) {
            chargeMiniPreviewView.setConfig(cfg);
        }
        if (chargeStickyPreviewView != null && chargeStickyDocked) {
            chargeStickyPreviewView.setConfig(cfg);
        }
    }

    private void showCustomChargeThresholdDialog(Runnable onSaved) {
        android.widget.EditText et = new android.widget.EditText(this);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        et.setText(String.valueOf(cfg.chargeFullThreshold));
        et.setSelection(et.getText().length());
        et.setHint("请输入 50 ~ 100 的整数");
        int pad = dp(20);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, dp(10), pad, dp(4));
        box.addView(et);

        new AlertDialog.Builder(this)
                .setTitle("自定义满电阈值 (%)")
                .setMessage("输入 50 ~ 100 之间的电量百分比（例如智能充电设为 85% 时，充到 85% 即提示吃饱）")
                .setView(box)
                .setPositiveButton("确定", (d, w) -> {
                    try {
                        int val = Integer.parseInt(et.getText().toString().trim());
                        val = Math.max(50, Math.min(100, val));
                        cfg.chargeFullThreshold = val;
                        cfg.saveAndSync(this);
                        if (onSaved != null) onSaved.run();
                    } catch (Throwable ignored) {
                        Toast.makeText(this, "请输入 50 ~ 100 的有效数字", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", (d, w) -> {
                    if (onSaved != null) onSaved.run();
                })
                .show();
    }

    private void triggerChargeLivePreview() {
        cfg.saveAndSync(this);
        Intent it = new Intent(FlipHaloBridge.ACTION_PREVIEW_CHARGE);
        it.putExtra(FlipHaloBridge.EXTRA_CONFIG_JSON, cfg.toJson());
        it.putExtra(FlipHaloBridge.EXTRA_CHARGE_ACTION, cfg.chargeActionId);
        sendBroadcast(it);
        Toast.makeText(MainActivity.this, "已触发外屏 4 秒充电预览（点击屏幕提前退出）", Toast.LENGTH_SHORT).show();
    }

    private void rebuildChargeRoleRow() {
        if (chargeRoleRowContainer == null) return;
        chargeRoleRowContainer.removeAllViews();
        List<CharacterPackManager.CharacterPack> allPacks = CharacterPackManager.listPacks(this, cfg);
        List<CharacterPackManager.RoleGroup> roles = CharacterPackManager.groupPacksByRole(allPacks);
        String curRole = (cfg.chargeRoleId != null && !cfg.chargeRoleId.isEmpty()) ? cfg.chargeRoleId : "gemini";
        for (CharacterPackManager.RoleGroup role : roles) {
            boolean selected = role.roleId.equals(curRole);
            CharacterPackManager.CharacterPack defaultPack = role.skins.get(0);
            LinearLayout card = makeRoleCard(role, defaultPack, selected, false);
            boolean hasAny = com.fliphalo.app.engine.FluidAnimClip.hasChargeAsset(this, role.roleId, "eat")
                    || com.fliphalo.app.engine.FluidAnimClip.hasChargeAsset(this, role.roleId, "full")
                    || com.fliphalo.app.engine.FluidAnimClip.hasChargeAsset(this, role.roleId, "hungry");
            card.setAlpha(hasAny ? 1.0f : 0.45f);
            card.setOnClickListener(v -> {
                if (role.roleId.equals(cfg.chargeRoleId)) return;
                cfg.chargeRoleId = role.roleId;
                cfg.saveAndSync(this);
                rebuildChargeRoleRow();
                refreshChargeMiniPreview(false);
                if (!hasAny) {
                    Toast.makeText(MainActivity.this, role.roleName + " 充电素材待补充，暂用默认角色预览", Toast.LENGTH_SHORT).show();
                }
            });
            chargeRoleRowContainer.addView(card);
        }
    }

    private void buildChargeColorPaletteRow(LinearLayout card) {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(4), dp(2), dp(4));
        hsv.addView(row);
        card.addView(hsv);

        chargeColorDotViews.clear();
        for (int c : HaloConfig.PRESET_COLORS) {
            TextView dot = new TextView(this);
            int sz = dp(34);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sz, sz);
            lp.rightMargin = dp(10);
            dot.setLayoutParams(lp);
            dot.setGravity(Gravity.CENTER);
            dot.setTextSize(14f);
            dot.setTypeface(null, Typeface.BOLD);
            dot.setTag(c);
            dot.setOnClickListener(v -> {
                cfg.chargeColor = c;
                refreshChargeColorDots();
                cfg.saveAndSync(this);
                if (chargeMiniPreviewView != null) {
                    chargeMiniPreviewView.setConfig(cfg);
                }
                if (chargeStickyPreviewView != null && chargeStickyDocked) {
                    chargeStickyPreviewView.setConfig(cfg);
                }
            });
            chargeColorDotViews.add(dot);
            row.addView(dot);
        }
        refreshChargeColorDots();
    }

    private void refreshChargeColorDots() {
        for (TextView dot : chargeColorDotViews) {
            int c = (Integer) dot.getTag();
            boolean sel = (c == cfg.chargeColor);
            boolean isLightDot = isLightColor(c);
            if (sel) {
                GradientDrawable halo = new GradientDrawable();
                halo.setShape(GradientDrawable.OVAL);
                halo.setColor(0x00000000);
                halo.setStroke(dp(2), cText);
                GradientDrawable inner = new GradientDrawable();
                inner.setShape(GradientDrawable.OVAL);
                inner.setColor(c);
                if (c == 0xFFFFFFFF && !dark) inner.setStroke(1, 0xFFD1D5DB);
                LayerDrawable ld = new LayerDrawable(new Drawable[]{halo, inner});
                int inset = dp(3);
                ld.setLayerInset(1, inset, inset, inset, inset);
                dot.setBackground(ld);
                dot.setText("✓");
                dot.setTextColor(isLightDot ? 0xFF111827 : 0xFFFFFFFF);
            } else {
                GradientDrawable inner = new GradientDrawable();
                inner.setShape(GradientDrawable.OVAL);
                inner.setColor(c);
                if (c == 0xFFFFFFFF && !dark) inner.setStroke(1, 0xFFD1D5DB);
                LayerDrawable ld = new LayerDrawable(new Drawable[]{inner});
                int inset = dp(3);
                ld.setLayerInset(0, inset, inset, inset, inset);
                dot.setBackground(ld);
                dot.setText("");
            }
        }
    }

    private void refreshChargeMiniPreview(boolean cycleNextState) {
        if (chargeMiniPreviewView == null) return;
        if (cycleNextState) {
            int idx = indexOfStr(CHARGE_ACT_KEYS, cfg.chargeActionId, 0);
            cfg.chargeActionId = CHARGE_ACT_KEYS[(idx + 1) % CHARGE_ACT_KEYS.length];
            cfg.saveAndSync(this);
        }
        String targetAct = cfg.chargeActionId != null ? cfg.chargeActionId : "eat";
        String actLabel = CHARGE_ACT_LABELS[indexOfStr(CHARGE_ACT_KEYS, targetAct, 0)];
        String roleName = cfg.chargeRoleId != null ? cfg.chargeRoleId.toUpperCase(java.util.Locale.US) : "GEMINI";
        if (chargeStickyDocked && chargeStickyPreviewView != null) {
            chargeStickyPreviewView.reloadMiniPreview(cfg, targetAct);
        } else {
            chargeMiniPreviewView.reloadMiniPreview(cfg, targetAct);
        }
        if (chargeHeroNowPlayingLabel != null) {
            chargeHeroNowPlayingLabel.setText("正在预览：" + roleName + " · " + actLabel);
        }
        if (chargeStickyNowPlayingLabel != null) {
            chargeStickyNowPlayingLabel.setText(roleName + " · " + actLabel);
        }
    }

    private LinearLayout buildChargeStickyFloatingPreviewBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(pillBg(cCard, dark ? 0xFF333B52 : 0xFFD9E0EE, 18));
        bar.setPadding(dp(12), dp(10), dp(12), dp(10));
        bar.setElevation(dp(10));

        int pw = dp(84);
        int ph = Math.round(pw * (CameraGeometry.REF_H / CameraGeometry.REF_W));
        FrameLayout frame = new FrameLayout(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(pw, ph);
        flp.rightMargin = dp(12);
        frame.setLayoutParams(flp);
        frame.setBackground(pillBg(0xFF000000, dark ? 0xFF2B3245 : 0xFFDCE1EC, 14));
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
            }
        });
        frame.setClipToOutline(true);
        frame.setOnClickListener(v -> triggerChargeLivePreview());
        bar.addView(frame);

        chargeStickyPreviewView = new com.fliphalo.app.engine.ChargeAnimView(this);
        chargeStickyPreviewView.setConfig(cfg);
        chargeStickyPreviewView.setMiniPreviewMode(true);
        frame.addView(chargeStickyPreviewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(infoCol);

        TextView head = new TextView(this);
        head.setText("充电实时预览");
        head.setTextSize(13f);
        head.setTypeface(null, Typeface.BOLD);
        head.setTextColor(cText);
        infoCol.addView(head);

        chargeStickyNowPlayingLabel = new TextView(this);
        chargeStickyNowPlayingLabel.setText("切换角色或状态即可实时播放");
        chargeStickyNowPlayingLabel.setTextSize(12.5f);
        chargeStickyNowPlayingLabel.setTypeface(null, Typeface.BOLD);
        chargeStickyNowPlayingLabel.setTextColor(cAccent);
        chargeStickyNowPlayingLabel.setSingleLine(true);
        chargeStickyNowPlayingLabel.setPadding(0, dp(4), 0, dp(8));
        infoCol.addView(chargeStickyNowPlayingLabel);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        infoCol.addView(actions);

        TextView replayBtn = new TextView(this);
        replayBtn.setText("↻ 换状态");
        replayBtn.setTextSize(12f);
        replayBtn.setTypeface(null, Typeface.BOLD);
        replayBtn.setTextColor(cText);
        replayBtn.setGravity(Gravity.CENTER);
        replayBtn.setPadding(dp(10), dp(7), dp(10), dp(7));
        replayBtn.setBackground(pillBg(cTrack, 0, 10));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rlp.rightMargin = dp(8);
        replayBtn.setLayoutParams(rlp);
        replayBtn.setOnClickListener(v -> refreshChargeMiniPreview(true));
        actions.addView(replayBtn);

        TextView fullBtn = new TextView(this);
        fullBtn.setText("全屏预览");
        fullBtn.setTextSize(12f);
        fullBtn.setTypeface(null, Typeface.BOLD);
        fullBtn.setTextColor(cAccentText);
        fullBtn.setGravity(Gravity.CENTER);
        fullBtn.setPadding(dp(10), dp(7), dp(10), dp(7));
        fullBtn.setBackground(pillBg(cAccent, 0, 10));
        fullBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fullBtn.setOnClickListener(v -> triggerChargeLivePreview());
        actions.addView(fullBtn);

        return bar;
    }

    private void setChargeStickyDocked(boolean dock) {
        if (activeWorkspaceTab != 2) dock = false;
        if (chargeStickyDocked == dock || chargeStickyPreviewCard == null) return;
        chargeStickyDocked = dock;
        if (dock) {
            if (chargeMiniPreviewView != null) chargeMiniPreviewView.stopAndRelease();
            chargeStickyPreviewCard.setVisibility(View.VISIBLE);
            if (chargeStickyPreviewView != null) {
                chargeStickyPreviewView.reloadMiniPreview(cfg, cfg.chargeActionId);
            }
        } else {
            chargeStickyPreviewCard.setVisibility(View.GONE);
            if (chargeStickyPreviewView != null) chargeStickyPreviewView.stopAndRelease();
            if (activeWorkspaceTab == 2 && chargeMiniPreviewView != null) {
                chargeMiniPreviewView.reloadMiniPreview(cfg, cfg.chargeActionId);
            }
        }
    }

    private LinearLayout buildStickyFloatingPreviewBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(pillBg(cCard, dark ? 0xFF333B52 : 0xFFD9E0EE, 18));
        bar.setPadding(dp(12), dp(10), dp(12), dp(10));
        bar.setElevation(dp(10));

        // 左侧 1:1 真比例纯黑外屏迷你实播窗（点击直接进全屏实景预览）
        int pw = dp(84);
        int ph = Math.round(pw * (CameraGeometry.REF_H / CameraGeometry.REF_W));
        FrameLayout frame = new FrameLayout(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(pw, ph);
        flp.rightMargin = dp(12);
        frame.setLayoutParams(flp);
        frame.setBackground(pillBg(0xFF000000, dark ? 0xFF2B3245 : 0xFFDCE1EC, 14));
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
            }
        });
        frame.setClipToOutline(true);
        frame.setOnClickListener(v -> triggerLivePreview(false));
        bar.addView(frame);

        stickyPreviewView = new HaloRenderView(this);
        stickyPreviewView.setPreviewAppIcon(cachedRealPreviewIcon);
        stickyPreviewView.setActiveActionListener(this::updateNowPlayingLabels);
        stickyPreviewView.setMiniPreviewMode(true);
        stickyPreviewView.stopAndRelease(); // 默认隐藏态先休眠，滚下去时再接管播放
        frame.addView(stickyPreviewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 右侧信息 + 快捷操作按钮
        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(infoCol);

        LinearLayout topLine = new LinearLayout(this);
        topLine.setOrientation(LinearLayout.HORIZONTAL);
        topLine.setGravity(Gravity.CENTER_VERTICAL);
        infoCol.addView(topLine);

        TextView head = new TextView(this);
        head.setText("实时预览");
        head.setTextSize(13f);
        head.setTypeface(null, Typeface.BOLD);
        head.setTextColor(cText);
        topLine.addView(head);

        stickySkinLabel = new TextView(this);
        stickySkinLabel.setTextSize(11f);
        stickySkinLabel.setTextColor(cSub);
        stickySkinLabel.setPadding(dp(8), 0, 0, 0);
        stickySkinLabel.setSingleLine(true);
        topLine.addView(stickySkinLabel);

        stickyNowPlayingLabel = new TextView(this);
        stickyNowPlayingLabel.setText("切换位置或动作即可实时播放");
        stickyNowPlayingLabel.setTextSize(12.5f);
        stickyNowPlayingLabel.setTypeface(null, Typeface.BOLD);
        stickyNowPlayingLabel.setTextColor(cAccent);
        stickyNowPlayingLabel.setSingleLine(true);
        stickyNowPlayingLabel.setPadding(0, dp(4), 0, dp(8));
        infoCol.addView(stickyNowPlayingLabel);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        infoCol.addView(actions);

        stickyReplayBtn = new TextView(this);
        stickyReplayBtn.setText("↻ 换一个");
        stickyReplayBtn.setTextSize(12f);
        stickyReplayBtn.setTypeface(null, Typeface.BOLD);
        stickyReplayBtn.setTextColor(cText);
        stickyReplayBtn.setGravity(Gravity.CENTER);
        stickyReplayBtn.setPadding(dp(10), dp(7), dp(10), dp(7));
        stickyReplayBtn.setBackground(pillBg(cTrack, 0, 10));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rlp.rightMargin = dp(8);
        stickyReplayBtn.setLayoutParams(rlp);
        stickyReplayBtn.setOnClickListener(v -> {
            if (stickyPreviewView != null) stickyPreviewView.replayPreviewNow();
        });
        actions.addView(stickyReplayBtn);

        TextView fullBtn = new TextView(this);
        fullBtn.setText("全屏预览");
        fullBtn.setTextSize(12f);
        fullBtn.setTypeface(null, Typeface.BOLD);
        fullBtn.setTextColor(cAccentText);
        fullBtn.setGravity(Gravity.CENTER);
        fullBtn.setPadding(dp(10), dp(7), dp(10), dp(7));
        fullBtn.setBackground(pillBg(cAccent, 0, 10));
        fullBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fullBtn.setOnClickListener(v -> triggerLivePreview(false));
        actions.addView(fullBtn);

        return bar;
    }

    private void setStickyDocked(boolean dock) {
        if (activeWorkspaceTab != 0) dock = false;
        if (stickyDocked == dock || stickyPreviewCard == null) return;
        stickyDocked = dock;
        if (dock) {
            if (miniPreviewView != null) miniPreviewView.stopAndRelease();
            stickyPreviewCard.setVisibility(View.VISIBLE);
            if (stickyPreviewView != null) {
                stickyPreviewView.setConfig(cfg);
            }
        } else {
            stickyPreviewCard.setVisibility(View.GONE);
            if (stickyPreviewView != null) stickyPreviewView.stopAndRelease();
            if (activeWorkspaceTab == 0 && miniPreviewView != null) {
                miniPreviewView.setConfig(cfg);
            }
        }
    }

    private void updateNowPlayingLabels(String resolvedPos, CharacterPackManager.ActionSpec action) {
        runOnUiThread(() -> {
            String posName = POS_LABELS[indexOfStr(POS_KEYS, resolvedPos, 0)];
            String actName = (action != null && action.label != null) ? action.label : "";
            String line = (cfg.mode == HaloConfig.MODE_HALO_ONLY)
                    ? "当前仅显示镜头光效"
                    : (cfg.mode == HaloConfig.MODE_OFF ? "提醒已关闭" : (posName + " · " + actName));
            if (heroNowPlayingLabel != null) {
                heroNowPlayingLabel.setText("正在预览：" + line);
            }
            if (stickyNowPlayingLabel != null) {
                stickyNowPlayingLabel.setText(line);
            }
            if (stickySkinLabel != null) {
                CharacterPackManager.CharacterPack p = CharacterPackManager.findPack(this, cfg, cfg.packId);
                stickySkinLabel.setText(p != null ? p.name : "");
            }
            if (stickyReplayBtn != null) {
                boolean hasRand = "random".equals(cfg.spawnPosition) || "random".equals(cfg.actionId);
                stickyReplayBtn.setText(hasRand ? "↻ 换一个" : "↻ 重播");
            }
        });
    }

    private void buildLivePreviewCard(LinearLayout root) {
        LinearLayout wrap = makeCard(root);
        heroPreviewCard = wrap;
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);

        int previewW = dp(188);
        int previewH = Math.round(previewW * (CameraGeometry.REF_H / CameraGeometry.REF_W));

        FrameLayout frame = new FrameLayout(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(previewW, previewH);
        flp.topMargin = dp(2);
        flp.bottomMargin = dp(8);
        frame.setLayoutParams(flp);
        frame.setBackground(pillBg(0xFF000000, dark ? 0xFF2B3245 : 0xFFDCE1EC, 24));
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(24));
            }
        });
        frame.setClipToOutline(true);
        frame.setOnClickListener(v -> triggerLivePreview(false));
        wrap.addView(frame);

        miniPreviewView = new HaloRenderView(this);
        miniPreviewView.setPreviewAppIcon(cachedRealPreviewIcon);
        miniPreviewView.setActiveActionListener(this::updateNowPlayingLabels);
        miniPreviewView.setConfig(cfg);
        miniPreviewView.setMiniPreviewMode(true);
        frame.addView(miniPreviewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        heroNowPlayingLabel = new TextView(this);
        heroNowPlayingLabel.setText("正在预览：全随机轮播");
        heroNowPlayingLabel.setTextSize(12f);
        heroNowPlayingLabel.setTextColor(cSub);
        heroNowPlayingLabel.setGravity(Gravity.CENTER);
        heroNowPlayingLabel.setPadding(0, 0, 0, dp(10));
        wrap.addView(heroNowPlayingLabel);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(btnRow);

        TextView btnSingle = makeActionButton("全屏实景预览", cAccent, cAccentText, 0, 5);
        btnSingle.setOnClickListener(v -> triggerLivePreview(false));
        btnRow.addView(btnSingle);

        TextView btnBurst = makeActionButton("模拟连续消息", cTrack, cText, 5, 0);
        btnBurst.setOnClickListener(v -> triggerLivePreview(true));
        btnRow.addView(btnBurst);
    }

    private void buildColorPaletteRow(LinearLayout card) {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(4), dp(2), dp(4));
        hsv.addView(row);
        card.addView(hsv);

        colorDotViews.clear();
        for (int i = 0; i < HaloConfig.PRESET_COLORS.length; i++) {
            final int c = HaloConfig.PRESET_COLORS[i];
            TextView dot = new TextView(this);
            dot.setGravity(Gravity.CENTER);
            dot.setTextSize(13f);
            dot.setTypeface(null, Typeface.BOLD);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
            lp.rightMargin = dp(8);
            dot.setLayoutParams(lp);
            dot.setTag(c);
            dot.setOnClickListener(v -> {
                cfg.color = c;
                if (cfg.perAppColor) {
                    cfg.perAppColor = false;
                    if (perAppColorSwitch != null) {
                        suppressPerAppSwitchCb = true;
                        perAppColorSwitch.setChecked(false);
                        suppressPerAppSwitchCb = false;
                    }
                }
                refreshColorDots();
                applyAndPreview();
            });
            row.addView(dot);
            colorDotViews.add(dot);
        }
        refreshColorDots();
    }

    private void refreshColorDots() {
        for (TextView dot : colorDotViews) {
            int c = (Integer) dot.getTag();
            boolean selected = !cfg.perAppColor && (c == cfg.color);
            boolean isLightDot = isLightColor(c);

            if (selected) {
                // 同色系柔光外晕 + 实心圆 + 居中纯白/深灰对勾（彻底告别突兀蓝色外环）
                GradientDrawable halo = new GradientDrawable();
                halo.setShape(GradientDrawable.OVAL);
                int haloRgb = (c == 0xFFFFFFFF) ? (dark ? 0xFFFFFFFF : 0xFF94A3B8) : c;
                halo.setColor((haloRgb & 0x00FFFFFF) | 0x38000000);

                GradientDrawable inner = new GradientDrawable();
                inner.setShape(GradientDrawable.OVAL);
                inner.setColor(c);
                if (c == 0xFFFFFFFF && !dark) {
                    inner.setStroke(1, 0xFFD1D5DB);
                }

                LayerDrawable ld = new LayerDrawable(new Drawable[]{halo, inner});
                int inset = dp(3);
                ld.setLayerInset(1, inset, inset, inset, inset);
                dot.setBackground(ld);
                dot.setText("✓");
                dot.setTextColor(isLightDot ? 0xFF111827 : 0xFFFFFFFF);
            } else {
                GradientDrawable inner = new GradientDrawable();
                inner.setShape(GradientDrawable.OVAL);
                inner.setColor(c);
                if (c == 0xFFFFFFFF && !dark) {
                    inner.setStroke(1, 0xFFD1D5DB);
                }
                LayerDrawable ld = new LayerDrawable(new Drawable[]{inner});
                int inset = dp(3);
                ld.setLayerInset(0, inset, inset, inset, inset);
                dot.setBackground(ld);
                dot.setText("");
            }
        }
    }

    private static boolean isLightColor(int color) {
        int r = Color.red(color);
        int g = Color.green(color);
        int b = Color.blue(color);
        return (0.299 * r + 0.587 * g + 0.114 * b) > 192.0;
    }

    private android.graphics.Bitmap loadRealPreviewIcon() {
        String[] pkgs = {"com.tencent.mm", "com.tencent.mobileqq", "com.ss.android.lark", getPackageName()};
        for (String pkg : pkgs) {
            android.graphics.Bitmap bmp = SystemUiOverlayController.loadAppIconBitmap(this, pkg);
            if (bmp != null) return bmp;
        }
        return null;
    }

    private void rebuildPackAndActionRows() {
        packRowContainer.removeAllViews();
        if (skinRowContainer != null) skinRowContainer.removeAllViews();

        List<CharacterPackManager.CharacterPack> packs = CharacterPackManager.listPacksForCurrentEngine(this, cfg);
        List<CharacterPackManager.RoleGroup> roles = CharacterPackManager.groupPacksByRole(packs);
        CharacterPackManager.CharacterPack currentPack = CharacterPackManager.findPackForCurrentEngine(this, cfg, cfg.packId);
        if (currentPack != null && !currentPack.id.equals(cfg.packId)) {
            cfg.packId = currentPack.id;
        }
        String currentRoleId = (currentPack != null && currentPack.roleId != null) ? currentPack.roleId : "";

        CharacterPackManager.RoleGroup activeRole = null;
        for (CharacterPackManager.RoleGroup role : roles) {
            boolean roleSelected = role.roleId.equals(currentRoleId);
            if (roleSelected) activeRole = role;

            // 角色按钮始终固定显示默认原版居中透明头像，切换皮肤时不变更按钮图标
            CharacterPackManager.CharacterPack defaultPack = role.skins.get(0);
            LinearLayout card = makeRoleCard(role, defaultPack, roleSelected);
            card.setOnClickListener(v -> {
                if (role.roleId.equals(currentRoleId)) return;
                CharacterPackManager.CharacterPack target = role.skins.get(0);
                cfg.packId = target.id;
                ensureActionValidForPack(target);
                rebuildPackAndActionRows();
                applyAndPreview();
            });
            packRowContainer.addView(card);
        }

        // 第二层：仅当当前选中角色拥有 >= 2 套皮肤时，展开「大尺寸透明全身皮肤渲染图」选择栏
        if (skinSectionContainer != null && skinRowContainer != null) {
            if (activeRole != null && activeRole.skins.size() > 1) {
                skinSectionContainer.setVisibility(View.VISIBLE);
                for (CharacterPackManager.CharacterPack skin : activeRole.skins) {
                    boolean skinSel = skin.id.equals(cfg.packId);
                    LinearLayout skinCard = makeSkinPreviewCard(skin, skinSel);
                    skinCard.setOnClickListener(v -> {
                        if (skin.id.equals(cfg.packId)) return;
                        cfg.packId = skin.id;
                        ensureActionValidForPack(skin);
                        rebuildPackAndActionRows();
                        applyAndPreview();
                    });
                    skinRowContainer.addView(skinCard);
                }
            } else {
                skinSectionContainer.setVisibility(View.GONE);
            }
        }

        rebuildPositionGrid();
        rebuildActionRow();
    }

    private void ensureActionValidForPack(CharacterPackManager.CharacterPack pack) {
        if (pack == null || "random".equals(cfg.actionId)) return;
        for (CharacterPackManager.ActionSpec a : pack.actions) {
            if (a.id.equals(cfg.actionId)) return;
        }
        cfg.actionId = "random";
    }

    private LinearLayout makeRoleCard(
            CharacterPackManager.RoleGroup role,
            CharacterPackManager.CharacterPack defaultPack,
            boolean selected) {
        return makeRoleCard(role, defaultPack, selected, true);
    }

    private LinearLayout makeRoleCard(
            CharacterPackManager.RoleGroup role,
            CharacterPackManager.CharacterPack defaultPack,
            boolean selected,
            boolean showSkinCount) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(5), dp(7), dp(5), dp(7));
        int bgColor = selected ? ((cAccent & 0x00FFFFFF) | 0x22000000) : cTrack;
        int strokeColor = selected ? cAccent : 0;
        card.setBackground(pillBg(bgColor, strokeColor, 14));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(86), ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.rightMargin = dp(8);
        card.setLayoutParams(clp);

        android.widget.ImageView iv = new android.widget.ImageView(this);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(74), dp(82));
        ilp.bottomMargin = dp(3);
        iv.setLayoutParams(ilp);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        android.graphics.Bitmap bmp = roleAvatarCache.get(defaultPack.id);
        if (bmp == null) {
            bmp = CharacterPackManager.loadPackAvatar(this, defaultPack);
            if (bmp != null) roleAvatarCache.put(defaultPack.id, bmp);
        }
        if (bmp != null) {
            iv.setImageBitmap(bmp);
        }
        card.addView(iv);

        TextView nameTv = new TextView(this);
        nameTv.setText(role.roleName);
        nameTv.setTextSize(13f);
        nameTv.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        nameTv.setTextColor(selected ? cAccent : cText);
        nameTv.setSingleLine(true);
        nameTv.setGravity(Gravity.CENTER);
        card.addView(nameTv);

        if (showSkinCount) {
            TextView subTv = new TextView(this);
            subTv.setText(role.skins.size() > 1 ? (role.skins.size() + "套皮肤") : "原版");
            subTv.setTextSize(10.5f);
            subTv.setTextColor(cSub);
            subTv.setSingleLine(true);
            subTv.setGravity(Gravity.CENTER);
            card.addView(subTv);
        }

        return card;
    }

    /** 多皮肤角色的大图全身透明渲染卡片（清晰直观展示每套皮肤穿搭，绝无杂乱底图） */
    private LinearLayout makeSkinPreviewCard(CharacterPackManager.CharacterPack skin, boolean selected) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(6), dp(8), dp(6), dp(8));
        int bgColor = selected ? ((cAccent & 0x00FFFFFF) | 0x22000000) : cTrack;
        int strokeColor = selected ? cAccent : 0;
        card.setBackground(pillBg(bgColor, strokeColor, 14));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(106), ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.rightMargin = dp(9);
        card.setLayoutParams(clp);

        android.widget.ImageView iv = new android.widget.ImageView(this);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(92), dp(122));
        ilp.bottomMargin = dp(6);
        iv.setLayoutParams(ilp);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        android.graphics.Bitmap bmp = skinPreviewCache.get(skin.id);
        if (bmp == null) {
            bmp = CharacterPackManager.loadPackFullPreview(this, skin);
            if (bmp != null) skinPreviewCache.put(skin.id, bmp);
        }
        if (bmp != null) {
            iv.setImageBitmap(bmp);
        }
        card.addView(iv);

        String label = (skin.skinName != null && !skin.skinName.isEmpty()) ? skin.skinName : skin.name;
        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextSize(12.5f);
        labelTv.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        labelTv.setTextColor(selected ? cAccent : cText);
        labelTv.setSingleLine(true);
        labelTv.setGravity(Gravity.CENTER);
        card.addView(labelTv);

        return card;
    }

    /** 2 行 × 3 列清爽网格展示全部 6 个位置（含「全随机」），绝不挤压裁字 */
    private void rebuildPositionGrid() {
        if (posGridContainer == null) return;
        posGridContainer.removeAllViews();
        int cols = 3;
        int rows = (POS_KEYS.length + cols - 1) / cols;
        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (r > 0) rlp.topMargin = dp(8);
            row.setLayoutParams(rlp);
            posGridContainer.addView(row);

            for (int c = 0; c < cols; c++) {
                int idx = r * cols + c;
                if (idx >= POS_KEYS.length) break;
                final String posKey = POS_KEYS[idx];
                CharacterPackManager.CharacterPack curPack =
                        CharacterPackManager.findPackForCurrentEngine(this, cfg, cfg.packId);
                boolean available = CharacterPackManager.hasAllowedActionsForPosition(curPack, posKey);
                if (!available && posKey.equals(cfg.spawnPosition)) {
                    cfg.spawnPosition = "random";
                    cfg.actionId = "random";
                }
                boolean sel = available && posKey.equals(cfg.spawnPosition);
                TextView btn = new TextView(this);
                btn.setText(POS_LABELS[idx]);
                btn.setTextSize(12.5f);
                btn.setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
                btn.setTextColor(sel ? cAccentText : (available ? cText : cSub));
                btn.setAlpha(available ? 1f : 0.36f);
                btn.setGravity(Gravity.CENTER);
                btn.setSingleLine(true);
                btn.setPadding(dp(4), dp(9), dp(4), dp(9));
                btn.setBackground(pillBg(sel ? cAccent : cTrack, 0, 12));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c > 0) blp.leftMargin = dp(8);
                btn.setLayoutParams(blp);
                btn.setEnabled(available);
                btn.setClickable(available);
                if (available) {
                    btn.setOnClickListener(v -> {
                        cfg.spawnPosition = posKey;
                        // 若当前已指定了某动作，检查它在新位置下是否合法；不合法则自动切回「随机动作」
                        if (!"random".equals(cfg.actionId)) {
                            CharacterPackManager.CharacterPack pack =
                                    CharacterPackManager.findPackForCurrentEngine(this, cfg, cfg.packId);
                            List<CharacterPackManager.ActionSpec> allowed =
                                    CharacterPackManager.getAllowedActions(pack, cfg.spawnPosition);
                            boolean stillValid = false;
                            for (CharacterPackManager.ActionSpec a : allowed) {
                                if (a.id.equals(cfg.actionId)) { stillValid = true; break; }
                            }
                            if (!stillValid) {
                                cfg.actionId = "random";
                            }
                        }
                        rebuildPositionGrid();
                        rebuildActionRow();
                        applyAndPreview();
                    });
                }
                row.addView(btn);
            }
        }
    }

    /** 全展开 2 列对称网格展示全部动作，一眼看全、零横向滑动 */
    private void rebuildActionRow() {
        if (actionGridContainer == null) return;
        actionGridContainer.removeAllViews();
        CharacterPackManager.CharacterPack pack = CharacterPackManager.findPackForCurrentEngine(this, cfg, cfg.packId);
        List<CharacterPackManager.ActionSpec> allowed =
                CharacterPackManager.getAllowedActions(pack, cfg.spawnPosition);

        boolean randSelected = "random".equals(cfg.actionId);
        CharacterPackManager.ActionSpec selectedSpec = null;
        for (CharacterPackManager.ActionSpec a : allowed) {
            if (a.id.equals(cfg.actionId)) {
                selectedSpec = a;
                break;
            }
        }

        // 总项数为奇数时，「随机动作」占满首行通栏，下方全部 2 列对称排布，彻底消灭孤单半行！
        int totalCount = 1 + allowed.size();
        List<String[]> gridItems = new ArrayList<>();
        if (totalCount % 2 == 1) {
            TextView randFull = makeGridActionBtn("随机动作（轮播全部可用动作）", randSelected);
            randFull.setOnClickListener(v -> {
                cfg.actionId = "random";
                rebuildActionRow();
                applyAndPreview();
            });
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            randFull.setLayoutParams(flp);
            actionGridContainer.addView(randFull);
        } else {
            gridItems.add(new String[]{"random", "随机动作"});
        }

        for (CharacterPackManager.ActionSpec a : allowed) {
            gridItems.add(new String[]{a.id, a.label});
        }

        for (int i = 0; i < gridItems.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (actionGridContainer.getChildCount() > 0) {
                rlp.topMargin = dp(8);
            }
            row.setLayoutParams(rlp);
            actionGridContainer.addView(row);

            for (int c = 0; c < 2; c++) {
                int idx = i + c;
                if (idx >= gridItems.size()) break;
                final String actId = gridItems.get(idx)[0];
                final String label = gridItems.get(idx)[1];
                boolean sel = actId.equals(cfg.actionId);
                TextView btn = makeGridActionBtn(label, sel);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c > 0) blp.leftMargin = dp(8);
                btn.setLayoutParams(blp);
                btn.setOnClickListener(v -> {
                    cfg.actionId = actId;
                    rebuildActionRow();
                    applyAndPreview();
                });
                row.addView(btn);
            }
        }

        if (actionDescLabel != null) {
            if (randSelected) {
                if ("random".equals(cfg.spawnPosition)) {
                    actionDescLabel.setText("每次来消息自动在全屏位置与全部 " + allowed.size() + " 套动作间随机轮播");
                } else {
                    String posName = POS_LABELS[indexOfStr(POS_KEYS, cfg.spawnPosition, 0)];
                    if (allowed.size() == 1) {
                        actionDescLabel.setText("固定从「" + posName + "」出场：" + allowed.get(0).desc);
                    } else {
                        actionDescLabel.setText("固定从「" + posName + "」出场，在 " + allowed.size() + " 套专属动作间随机轮播");
                    }
                }
            } else if (selectedSpec != null) {
                String suffix = "random".equals(cfg.spawnPosition)
                        ? "（将自动从契合的位置出场）"
                        : "";
                actionDescLabel.setText(selectedSpec.desc + suffix);
            }
        }
    }

    private TextView makeGridActionBtn(String label, boolean selected) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(12.5f);
        btn.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        btn.setTextColor(selected ? cAccentText : cText);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setPadding(dp(8), dp(9), dp(8), dp(9));
        btn.setBackground(pillBg(selected ? cAccent : cTrack, 0, 12));
        return btn;
    }

    private void buildCollapsedFineTuneFooter(LinearLayout root) {
        fineToggleLabel = new TextView(this);
        fineToggleLabel.setText("特殊厚壳精细微调 ▾");
        fineToggleLabel.setTextSize(12.5f);
        fineToggleLabel.setTextColor(cSub);
        fineToggleLabel.setGravity(Gravity.CENTER);
        fineToggleLabel.setPadding(0, dp(18), 0, dp(8));
        fineToggleLabel.setOnClickListener(v -> {
            boolean open = fineDrawer.getVisibility() != View.VISIBLE;
            fineDrawer.setVisibility(open ? View.VISIBLE : View.GONE);
            fineToggleLabel.setText(open ? "收起精细微调 ▴" : "特殊厚壳精细微调 ▾");
        });
        root.addView(fineToggleLabel);

        fineDrawer = makeCard(root);
        fineDrawer.setVisibility(View.GONE);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        fineDrawer.addView(top);

        TextView lbl = new TextView(this);
        lbl.setText("光圈外扩微调");
        lbl.setTextSize(13.5f);
        lbl.setTypeface(null, Typeface.BOLD);
        lbl.setTextColor(cText);
        lbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(lbl);

        fineValueLabel = new TextView(this);
        fineValueLabel.setText((cfg.fineRadiusNudge >= 0 ? "+" : "") + cfg.fineRadiusNudge + " px");
        fineValueLabel.setTextSize(12.5f);
        fineValueLabel.setTextColor(cAccent);
        top.addView(fineValueLabel);

        SeekBar sb = new SeekBar(this);
        sb.setMax(24);
        sb.setProgress(cfg.fineRadiusNudge + 12);
        sb.setPadding(0, dp(8), 0, dp(4));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                cfg.fineRadiusNudge = progress - 12;
                fineValueLabel.setText((cfg.fineRadiusNudge >= 0 ? "+" : "") + cfg.fineRadiusNudge + " px");
                applyAndPreview();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        fineDrawer.addView(sb);
    }

    private void refreshPetCardOpacity() {
        if (petCardContainer == null) return;
        boolean petEnabled = (cfg.mode == HaloConfig.MODE_BOTH || cfg.mode == HaloConfig.MODE_ANIM_ONLY);
        petCardContainer.setAlpha(petEnabled ? 1.0f : 0.48f);
    }

    private void applyAndPreview() {
        cfg.saveAndSync(this);
        if (activeWorkspaceTab == 1) {
            setStickyDocked(false);
            setChargeStickyDocked(false);
            refreshCallMiniPreview(false);
        } else if (activeWorkspaceTab == 2) {
            setStickyDocked(false);
            setCallStickyDocked(false);
            refreshChargeMiniPreview(false);
        } else if (stickyDocked && stickyPreviewView != null) {
            stickyPreviewView.setConfig(cfg);
        } else if (miniPreviewView != null) {
            miniPreviewView.setConfig(cfg);
        }
        if (cfg.mode == HaloConfig.MODE_HALO_ONLY || cfg.mode == HaloConfig.MODE_OFF) {
            updateNowPlayingLabels(cfg.spawnPosition, null);
        }
    }

    private void triggerLivePreview(boolean burst) {
        cfg.saveAndSync(this);
        if (sysUiPongReceived) {
            Intent i = new Intent(FlipHaloBridge.ACTION_PREVIEW);
            i.setPackage(FlipHaloBridge.SYSTEMUI_PKG);
            i.putExtra(FlipHaloBridge.EXTRA_CONFIG_JSON, cfg.toJson());
            i.putExtra(FlipHaloBridge.EXTRA_BURST_DEMO, burst);
            sendBroadcast(i);
        } else {
            Intent i = new Intent(this, HaloOverlayActivity.class);
            i.putExtra(HaloOverlayActivity.EXTRA_BURST_DEMO, burst);
            startActivity(i);
        }
    }

    private boolean isSysUiUpToDate() {
        return sysUiPongReceived && (sysUiLoadedVersion == FlipHaloBridge.MODULE_VERSION_CODE);
    }

    private void buildOnboardingCard(LinearLayout root) {
        onboardingCard = new LinearLayout(this);
        onboardingCard.setOrientation(LinearLayout.VERTICAL);
        onboardingCard.setBackground(pillBg(cCard, cWarn, 18));
        onboardingCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        onboardingCard.setLayoutParams(lp);
        root.addView(onboardingCard);

        onboardingTitle = new TextView(this);
        onboardingTitle.setText("启用指南（3 步生效）");
        onboardingTitle.setTextSize(14.5f);
        onboardingTitle.setTypeface(null, Typeface.BOLD);
        onboardingTitle.setTextColor(cText);
        onboardingCard.addView(onboardingTitle);

        onboardingHint = new TextView(this);
        onboardingHint.setText("日常光效运行零联网；授予 Root 权限仅用于在本页一键重启系统界面（免整机重启）");
        onboardingHint.setTextSize(11.5f);
        onboardingHint.setTextColor(cSub);
        onboardingHint.setPadding(0, dp(3), 0, dp(10));
        onboardingCard.addView(onboardingHint);

        // Step 1: LSPosed
        step1Badge = addOnboardingStepRow(onboardingCard,
                "1. 在 LSPosed 开启「外屏灵光」",
                "作用域保持默认勾选「系统界面」即可",
                null, null);

        // Step 2: Root 权限（推荐，用于一键重启系统界面）
        step2Badge = addOnboardingStepRow(onboardingCard,
                "2. 授予超级用户 (Root) 权限",
                "用于在应用内一键重启系统界面（也可改用手动重启手机）",
                "检测/申请", v -> checkRootAsync(true));

        // Step 3: 一键重启系统界面
        step3Btn = new TextView(this);
        step3Btn.setText("3. 立即重启系统界面以生效");
        step3Btn.setTextSize(13.5f);
        step3Btn.setTypeface(null, Typeface.BOLD);
        step3Btn.setTextColor(cAccentText);
        step3Btn.setGravity(Gravity.CENTER);
        step3Btn.setPadding(dp(12), dp(10), dp(12), dp(10));
        step3Btn.setBackground(pillBg(cAccent, 0, 12));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(8);
        step3Btn.setLayoutParams(blp);
        step3Btn.setOnClickListener(v -> restartSystemUiDualChannel());
        onboardingCard.addView(step3Btn);
    }

    private TextView addOnboardingStepRow(
            LinearLayout parent, String title, String sub, String btnText, View.OnClickListener btnClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(8);
        row.setLayoutParams(rlp);
        parent.addView(row);

        TextView badge = new TextView(this);
        badge.setTextSize(11.5f);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(22), dp(22));
        blp.rightMargin = dp(10);
        badge.setLayoutParams(blp);
        row.addView(badge);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(col);

        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(13f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(cText);
        col.addView(tv);

        TextView st = new TextView(this);
        st.setText(sub);
        st.setTextSize(11.5f);
        st.setTextColor(cSub);
        col.addView(st);

        if (btnText != null && btnClick != null) {
            TextView action = new TextView(this);
            action.setText(btnText);
            action.setTextSize(11.5f);
            action.setTypeface(null, Typeface.BOLD);
            action.setTextColor(cAccent);
            action.setPadding(dp(10), dp(5), dp(10), dp(5));
            action.setBackground(pillBg(dark ? 0xFF1A2540 : 0xFFEFF4FF, 0, 10));
            action.setOnClickListener(btnClick);
            row.addView(action);
        }
        return badge;
    }

    private void styleStepBadge(TextView badge, boolean done) {
        if (badge == null) return;
        badge.setText(done ? "✓" : "!");
        badge.setTextColor(done ? cOk : cWarn);
        badge.setBackground(pillBg(done ? cOkBg : cWarnBg, 0, 11));
    }

    private void checkRootAsync(boolean userTriggered) {
        new Thread(() -> {
            boolean ok = false;
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "id"});
                ok = (p.waitFor() == 0);
            } catch (Throwable ignored) {
            }
            final boolean granted = ok;
            runOnUiThread(() -> {
                rootGranted = granted;
                refreshModuleStatus();
                if (userTriggered) {
                    toast(granted
                            ? "已获得超级用户权限，现在可直接点下方按钮重启系统界面"
                            : "尚未获得 Root 权限，请在 SukiSU / Magisk 中为「外屏灵光」开启超级用户权限（或直接重启手机）");
                }
            });
        }).start();
    }

    private void refreshModuleStatus() {
        if (statusPill == null) return;
        boolean lposedOn = FlipHaloBridge.isModuleActive();
        boolean upToDate = isSysUiUpToDate();
        boolean needReloadUpdate = sysUiPongReceived && !upToDate;

        if (upToDate) {
            statusPill.setText("● 已生效");
            statusPill.setTextColor(cOk);
            statusPill.setBackground(pillBg(cOkBg, 0, 14));
        } else if (needReloadUpdate) {
            statusPill.setText("● 待加载新版");
            statusPill.setTextColor(cWarn);
            statusPill.setBackground(pillBg(cWarnBg, 0, 14));
        } else if (lposedOn) {
            statusPill.setText("● 待重启界面");
            statusPill.setTextColor(cWarn);
            statusPill.setBackground(pillBg(cWarnBg, 0, 14));
        } else {
            statusPill.setText("● 未激活");
            statusPill.setTextColor(cWarn);
            statusPill.setBackground(pillBg(cWarnBg, 0, 14));
        }

        if (onboardingCard != null) {
            if (upToDate) {
                onboardingCard.setVisibility(View.GONE);
            } else {
                onboardingCard.setVisibility(View.VISIBLE);
                styleStepBadge(step1Badge, lposedOn);
                styleStepBadge(step2Badge, rootGranted);
                if (needReloadUpdate) {
                    onboardingTitle.setText("检测到新版本，重启系统界面即可生效");
                    onboardingHint.setText("当前系统界面仍在运行旧版代码，点击下方按钮 2 秒加载最新版（平时改配置无需重启）");
                    step3Btn.setText("立即重启系统界面加载新版");
                } else {
                    onboardingTitle.setText("首次启用标准流程（3 步生效）");
                    onboardingHint.setText("完成以下 3 步后本引导卡自动隐藏；以后日常修改颜色、光效与萌宠均即时生效，无需重启");
                    step3Btn.setText("3. 立即重启系统界面以生效");
                }
            }
        }
        updateSettingsStatusText();
    }

    private void showActivationGuide() {
        String title;
        String msg;
        if (isSysUiUpToDate()) {
            title = "外屏灵光已生效";
            msg = "系统界面已加载最新版本并接管 " + CameraGeometry.deviceDisplayName()
                    + " 的合盖息屏通知。\n\n"
                    + "• 日常改颜色、模式、壳厚：即改即生效，无需重启\n"
                    + "• 以后升级新版 APK：点右上角「↻ 重启界面」2 秒加载新版\n"
                    + "• 播放光效时点按黑屏任意处，可随时查看锁屏";
        } else {
            title = "标准启用与升级规范";
            msg = "1. 在 LSPosed 管理器开启「外屏灵光」（作用域默认已勾「系统界面」）\n"
                    + "2. 在 Root 管理器 (SukiSU / Magisk) 授予超级用户权限（仅用于应用内一键重启系统界面）\n"
                    + "3. 点击右上角「↻ 重启界面」等待 2 秒变绿即可生效\n\n"
                    + "注：若不愿授予 Root，也可在步骤 1 后手动重启一次手机；激活后平时调整任何设置均无需重启。";
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton("知道了", null)
                .show();
    }

    private void confirmAndRestartSystemUi() {
        new AlertDialog.Builder(this)
                .setTitle("重启系统界面")
                .setMessage("将重启系统界面以加载最新模块代码（锁屏会闪黑约 2 秒，不会关闭正在运行的应用）。")
                .setPositiveButton("立即重启", (d, w) -> restartSystemUiDualChannel())
                .setNegativeButton("取消", null)
                .show();
    }

    /**
     * 双通道重启系统界面：
     * 1. 优先走免 Root LSPosed 通道（向 SystemUI 内钩子发 ACTION_RESTART_SYSUI 自杀重启，0 Root 100% 成功）；
     * 2. 若首次安装尚未挂载 SystemUI（450ms 内未收到 ACK），再尝试 Root pkill/killall 兜底。
     */
    private void restartSystemUiDualChannel() {
        restartAckReceived = false;
        toast("正在重启系统界面...");
        try {
            Intent i = new Intent(FlipHaloBridge.ACTION_RESTART_SYSUI);
            i.setPackage(FlipHaloBridge.SYSTEMUI_PKG);
            sendBroadcast(i);
        } catch (Throwable ignored) {
        }

        if (statusPill != null) {
            statusPill.postDelayed(() -> {
                if (restartAckReceived) {
                    // 免 Root 通道已确认触发！等 2.5 秒后自动同步配置并点亮绿标
                    sysUiPongReceived = false;
                    sysUiLoadedVersion = 0;
                    refreshModuleStatus();
                    statusPill.postDelayed(() -> {
                        cfg.saveAndSync(MainActivity.this);
                        pingSystemUi();
                    }, 2600L);
                    return;
                }
                // 首次安装兜底：尝试 Root 重启系统界面
                tryRootRestartFallback();
            }, 450L);
        }
    }

    private void tryRootRestartFallback() {
        new Thread(() -> {
            boolean ok = false;
            try {
                String cmd = "pkill -x com.android.systemui || kill -9 $(pidof com.android.systemui) || killall com.android.systemui";
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
                ok = (p.waitFor() == 0);
            } catch (Throwable ignored) {
            }
            final boolean success = ok;
            runOnUiThread(() -> {
                if (success) {
                    sysUiPongReceived = false;
                    sysUiLoadedVersion = 0;
                    refreshModuleStatus();
                    if (statusPill != null) {
                        statusPill.postDelayed(() -> {
                            cfg.saveAndSync(MainActivity.this);
                            pingSystemUi();
                        }, 2600L);
                    }
                } else {
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("需要首次重启")
                            .setMessage("当前是首次启用（模块尚未挂载进系统界面），且本软件未授予 Root 权限。\n\n请先手动重启一次手机（或在 SSU 中临时授权一次）；挂载完成后，以后每次更新都支持直接免 Root 一键重启系统界面！")
                            .setPositiveButton("知道了", null)
                            .show();
                }
            });
        }).start();
    }

    private void registerSysUiReceiver() {
        sysUiReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || intent.getAction() == null) return;
                String act = intent.getAction();
                if (FlipHaloBridge.ACTION_PONG.equals(act)) {
                    sysUiPongReceived = intent.getBooleanExtra(FlipHaloBridge.EXTRA_SYSUI_READY, true);
                    sysUiLoadedVersion = intent.getIntExtra(FlipHaloBridge.EXTRA_LOADED_VERSION, 0);
                    refreshModuleStatus();
                } else if (FlipHaloBridge.ACTION_RESTART_ACK.equals(act)) {
                    restartAckReceived = true;
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(FlipHaloBridge.ACTION_PONG);
        f.addAction(FlipHaloBridge.ACTION_RESTART_ACK);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(sysUiReceiver, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(sysUiReceiver, f);
        }
    }

    private void pingSystemUi() {
        try {
            Intent ping = new Intent(FlipHaloBridge.ACTION_PING);
            ping.setPackage(FlipHaloBridge.SYSTEMUI_PKG);
            sendBroadcast(ping);
            if (statusPill != null) {
                statusPill.postDelayed(() -> {
                    if (!sysUiPongReceived) {
                        try {
                            Intent p2 = new Intent(FlipHaloBridge.ACTION_PING);
                            p2.setPackage(FlipHaloBridge.SYSTEMUI_PKG);
                            sendBroadcast(p2);
                        } catch (Throwable ignored) {}
                    }
                }, 450L);
            }
        } catch (Throwable ignored) {
        }
    }

    // ==================== HyperOS 原生卡片组件工厂 ====================

    private void addSectionHeader(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(cSub);
        tv.setPadding(dp(6), dp(14), dp(6), dp(6));
        parent.addView(tv);
    }

    private LinearLayout makeCard(LinearLayout parent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(pillBg(cCard, cStroke, 20));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(4);
        card.setLayoutParams(lp);
        parent.addView(card);
        return card;
    }

    private void addRowLabel(LinearLayout card, String title, String sub) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(14f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(cText);
        tv.setPadding(0, 0, 0, sub == null ? dp(8) : dp(2));
        card.addView(tv);

        if (sub != null) {
            TextView st = new TextView(this);
            st.setText(sub);
            st.setTextSize(12f);
            st.setTextColor(cSub);
            st.setPadding(0, 0, 0, dp(9));
            card.addView(st);
        }
    }

    private interface IntCallback { void onPick(int idx); }
    private interface BoolCallback { void onToggle(boolean checked); }

    private void addSegmentRow(LinearLayout parent, String[] labels, int selectedIdx, IntCallback cb) {
        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(pillBg(cTrack, 0, 12));
        track.setPadding(dp(3), dp(3), dp(3), dp(3));
        parent.addView(track);

        final TextView[] items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setTextSize(12.5f);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(2), dp(8), dp(2), dp(8));
            tv.setSingleLine(true);
            tv.setAutoSizeTextTypeUniformWithConfiguration(
                    9, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tv.setOnClickListener(v -> {
                styleSegments(items, idx);
                cb.onPick(idx);
            });
            items[i] = tv;
            track.addView(tv);
        }
        styleSegments(items, Math.max(0, Math.min(labels.length - 1, selectedIdx)));
    }

    private void styleSegments(TextView[] items, int selectedIdx) {
        for (int i = 0; i < items.length; i++) {
            boolean sel = (i == selectedIdx);
            items[i].setTextColor(sel ? cAccentText : cSub);
            items[i].setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
            items[i].setBackground(sel ? pillBg(cAccent, 0, 10) : null);
        }
    }

    private Switch addSwitchRow(LinearLayout card, String title, String sub, boolean initVal, BoolCallback cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(row);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        textCol.setPadding(0, 0, dp(12), 0);
        row.addView(textCol);

        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(14f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(cText);
        textCol.addView(tv);

        if (sub != null) {
            TextView st = new TextView(this);
            st.setText(sub);
            st.setTextSize(12f);
            st.setTextColor(cSub);
            st.setPadding(0, dp(2), 0, 0);
            textCol.addView(st);
        }

        Switch sw = new Switch(this);
        sw.setChecked(initVal);
        sw.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
        sw.setTrackTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{cAccent, dark ? 0xFF31384A : 0xFFD8DDE8}));
        sw.setOnCheckedChangeListener((b, isChecked) -> cb.onToggle(isChecked));
        row.addView(sw);
        return sw;
    }

    private TextView makeActionButton(String label, int bg, int fg, int leftDp, int rightDp) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(13.5f);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setTextColor(fg);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(12), dp(11), dp(12), dp(11));
        btn.setBackground(pillBg(bg, 0, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(leftDp);
        lp.rightMargin = dp(rightDp);
        btn.setLayoutParams(lp);
        return btn;
    }

    private TextView makeChip(String label, boolean selected) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12.5f);
        tv.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        tv.setTextColor(selected ? cAccentText : cText);
        tv.setPadding(dp(13), dp(7), dp(13), dp(7));
        tv.setBackground(pillBg(selected ? cAccent : cTrack, 0, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void addDivider(LinearLayout card) {
        View d = new View(this);
        d.setBackgroundColor(cDivider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(12);
        d.setLayoutParams(lp);
        card.addView(d);
    }

    private GradientDrawable pillBg(int fillColor, int strokeColor, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) {
            gd.setStroke(1, strokeColor);
        }
        return gd;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static int indexOfStr(String[] arr, String val, int def) {
        for (int i = 0; i < arr.length; i++) if (arr[i].equals(val)) return i;
        return def;
    }

    private static int indexOfInt(int[] arr, int val, int def) {
        for (int i = 0; i < arr.length; i++) if (arr[i] == val) return i;
        return def;
    }

    private void refreshAppFilterRow() {
        if (appFilterPickerRow == null || appFilterSummaryLabel == null) return;
        appFilterPickerRow.setVisibility(cfg.filterEnabled ? View.VISIBLE : View.GONE);
        int count = cfg.allowedPackages != null ? cfg.allowedPackages.size() : 0;
        if (count == 0) {
            appFilterSummaryLabel.setText("尚未勾选应用（当前不会触发，点击选择）");
            appFilterSummaryLabel.setTextColor(cWarn);
            return;
        }
        appFilterSummaryLabel.setTextColor(cText);
        PackageManager pm = getPackageManager();
        List<String> names = new ArrayList<>();
        for (String pkg : cfg.allowedPackages) {
            if (names.size() >= 3) break;
            String label = null;
            try {
                CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
                if (cs != null && cs.length() > 0) label = cs.toString();
            } catch (Throwable ignored) {
            }
            if (label == null || label.isEmpty()) {
                String s = HaloConfig.shortAppLabel(pkg);
                label = "新消息".equals(s) ? pkg : s;
            }
            names.add(label);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("已选 ").append(count).append(" 个应用");
        if (!names.isEmpty()) {
            sb.append("（");
            for (int i = 0; i < names.size(); i++) {
                if (i > 0) sb.append("、");
                sb.append(names.get(i));
            }
            if (count > names.size()) sb.append(" 等");
            sb.append("）");
        }
        appFilterSummaryLabel.setText(sb.toString());
    }

    private static final class AppFilterItem {
        final String pkg;
        final String label;
        final String searchKey;
        final Drawable icon;
        final boolean isCommon;

        AppFilterItem(String pkg, String label, Drawable icon, boolean isCommon) {
            this.pkg = pkg;
            this.label = label;
            this.searchKey = (label + " " + pkg).toLowerCase(Locale.ROOT);
            this.icon = icon;
            this.isCommon = isCommon;
        }
    }

    private void showAppFilterDialog() {
        final Set<String> working = new LinkedHashSet<>();
        if (cfg.allowedPackages != null) {
            working.addAll(cfg.allowedPackages);
        }

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackground(pillBg(cCard, cStroke, 20));
        container.setPadding(dp(16), dp(16), dp(16), dp(14));

        TextView heading = new TextView(this);
        heading.setText("选择允许触发的应用");
        heading.setTextSize(17f);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setTextColor(cText);
        container.addView(heading);

        TextView sub = new TextView(this);
        sub.setText("仅勾选的应用收到通知时会亮起外屏，减少无效耗电");
        sub.setTextSize(12f);
        sub.setTextColor(cSub);
        sub.setPadding(0, dp(3), 0, dp(10));
        container.addView(sub);

        EditText searchInput = new EditText(this);
        searchInput.setHint("搜索应用名称或包名...");
        searchInput.setHintTextColor(cSub);
        searchInput.setTextColor(cText);
        searchInput.setTextSize(13.5f);
        searchInput.setSingleLine(true);
        searchInput.setBackground(pillBg(cTrack, 0, 12));
        searchInput.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = dp(10);
        searchInput.setLayoutParams(slp);
        container.addView(searchInput);

        LinearLayout quickBar = new LinearLayout(this);
        quickBar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.bottomMargin = dp(10);
        quickBar.setLayoutParams(qlp);
        container.addView(quickBar);

        TextView chipCommon = makeChip("常用社交", false);
        TextView chipAll = makeChip("全选", false);
        TextView chipClear = makeChip("清空", false);
        quickBar.addView(chipCommon);
        quickBar.addView(chipAll);
        quickBar.addView(chipClear);

        TextView loadingHint = new TextView(this);
        loadingHint.setText("正在加载已安装应用...");
        loadingHint.setTextSize(13f);
        loadingHint.setTextColor(cSub);
        loadingHint.setGravity(Gravity.CENTER);
        loadingHint.setPadding(0, dp(40), 0, dp(40));
        container.addView(loadingHint);

        ListView listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(dp(4));
        listView.setVisibility(View.GONE);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(340));
        llp.bottomMargin = dp(12);
        listView.setLayoutParams(llp);
        container.addView(listView);

        LinearLayout btnBar = new LinearLayout(this);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        container.addView(btnBar);

        TextView cancelBtn = makeActionButton("取消", cTrack, cText, 0, 6);
        TextView saveBtn = makeActionButton("保存 (" + working.size() + ")", cAccent, cAccentText, 6, 0);
        btnBar.addView(cancelBtn);
        btnBar.addView(saveBtn);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(container)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        final List<AppFilterItem> allItems = new ArrayList<>();
        final List<AppFilterItem> filteredItems = new ArrayList<>();

        final Runnable updateSaveBtn = () -> saveBtn.setText("保存 (" + working.size() + ")");

        final BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return filteredItems.size();
            }

            @Override
            public AppFilterItem getItem(int position) {
                return filteredItems.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout row;
                ImageView iconView;
                TextView nameView;
                TextView pkgView;
                CheckBox cb;
                if (convertView == null) {
                    row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(8), dp(8), dp(8), dp(8));
                    row.setBackground(pillBg(dark ? 0xFF1B202E : 0xFFF7F8FB, 0, 12));

                    iconView = new ImageView(MainActivity.this);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(34), dp(34));
                    ilp.rightMargin = dp(10);
                    iconView.setLayoutParams(ilp);
                    row.addView(iconView);

                    LinearLayout col = new LinearLayout(MainActivity.this);
                    col.setOrientation(LinearLayout.VERTICAL);
                    col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    row.addView(col);

                    nameView = new TextView(MainActivity.this);
                    nameView.setTextSize(13.5f);
                    nameView.setTypeface(null, Typeface.BOLD);
                    nameView.setTextColor(cText);
                    nameView.setSingleLine(true);
                    col.addView(nameView);

                    pkgView = new TextView(MainActivity.this);
                    pkgView.setTextSize(10.5f);
                    pkgView.setTextColor(cSub);
                    pkgView.setSingleLine(true);
                    col.addView(pkgView);

                    cb = new CheckBox(MainActivity.this);
                    cb.setFocusable(false);
                    cb.setClickable(false);
                    cb.setButtonTintList(ColorStateList.valueOf(cAccent));
                    row.addView(cb);

                    row.setTag(new Object[]{iconView, nameView, pkgView, cb});
                } else {
                    row = (LinearLayout) convertView;
                    Object[] h = (Object[]) row.getTag();
                    iconView = (ImageView) h[0];
                    nameView = (TextView) h[1];
                    pkgView = (TextView) h[2];
                    cb = (CheckBox) h[3];
                }

                AppFilterItem item = getItem(position);
                iconView.setImageDrawable(item.icon);
                nameView.setText(item.label);
                pkgView.setText(item.pkg);
                cb.setChecked(working.contains(item.pkg));
                return row;
            }
        };
        listView.setAdapter(adapter);

        final Runnable applySearch = () -> {
            String q = searchInput.getText() != null
                    ? searchInput.getText().toString().trim().toLowerCase(Locale.ROOT) : "";
            filteredItems.clear();
            for (AppFilterItem it : allItems) {
                if (q.isEmpty() || it.searchKey.contains(q)) {
                    filteredItems.add(it);
                }
            }
            adapter.notifyDataSetChanged();
        };

        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= filteredItems.size()) return;
            String pkg = filteredItems.get(position).pkg;
            if (working.contains(pkg)) {
                working.remove(pkg);
            } else {
                working.add(pkg);
            }
            adapter.notifyDataSetChanged();
            updateSaveBtn.run();
        });

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { applySearch.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        chipCommon.setOnClickListener(v -> {
            int added = 0;
            for (AppFilterItem it : allItems) {
                if (it.isCommon) {
                    working.add(it.pkg);
                    added++;
                }
            }
            adapter.notifyDataSetChanged();
            updateSaveBtn.run();
            toast("已勾选 " + added + " 个常用社交应用");
        });

        chipAll.setOnClickListener(v -> {
            for (AppFilterItem it : filteredItems) {
                working.add(it.pkg);
            }
            adapter.notifyDataSetChanged();
            updateSaveBtn.run();
        });

        chipClear.setOnClickListener(v -> {
            working.clear();
            adapter.notifyDataSetChanged();
            updateSaveBtn.run();
        });

        cancelBtn.setOnClickListener(v -> dialog.dismiss());
        saveBtn.setOnClickListener(v -> {
            cfg.allowedPackages = new LinkedHashSet<>(working);
            cfg.saveAndSync(MainActivity.this);
            refreshAppFilterRow();
            dialog.dismiss();
            if (working.isEmpty()) {
                toast("未勾选任何应用，当前不会触发提醒");
            } else {
                toast("已生效：仅 " + working.size() + " 个应用触发外屏灵光");
            }
        });

        dialog.show();

        // 后台线程加载可启动应用列表（基于 <queries> LAUNCHER，0 系统权限）
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent launch = new Intent(Intent.ACTION_MAIN, null);
            launch.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(launch, 0);
            Map<String, AppFilterItem> dedup = new HashMap<>();
            if (resolved != null) {
                for (ResolveInfo ri : resolved) {
                    if (ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (pkg == null || pkg.isEmpty() || FlipHaloBridge.MODULE_PKG.equals(pkg)) continue;
                    if (dedup.containsKey(pkg)) continue;
                    CharSequence labelCs = ri.loadLabel(pm);
                    String label = (labelCs != null && labelCs.length() > 0) ? labelCs.toString() : pkg;
                    Drawable icon = null;
                    try { icon = ri.loadIcon(pm); } catch (Throwable ignored) {}
                    dedup.put(pkg, new AppFilterItem(pkg, label, icon, COMMON_SOCIAL_PKGS.contains(pkg)));
                }
            }
            List<AppFilterItem> loaded = new ArrayList<>(dedup.values());
            Collections.sort(loaded, (a, b) -> {
                boolean sa = working.contains(a.pkg);
                boolean sb = working.contains(b.pkg);
                if (sa != sb) return sa ? -1 : 1;
                if (a.isCommon != b.isCommon) return a.isCommon ? -1 : 1;
                return a.label.compareToIgnoreCase(b.label);
            });
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !dialog.isShowing()) return;
                allItems.clear();
                allItems.addAll(loaded);
                loadingHint.setVisibility(View.GONE);
                listView.setVisibility(View.VISIBLE);
                applySearch.run();
            });
        }).start();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
