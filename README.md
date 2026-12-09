# FlipHalo（外屏灵光）

![FlipHalo 9 大萌宠全家福横屏 Banner](docs/media/banner_group.webp)

专为 **Xiaomi MIX Flip（HyperOS）** 打造的极简开源 **LSPosed 外屏息屏通知与来电接管模块**。
合盖息屏收到新消息或系统来电时，在纯黑 OLED 外屏点亮双摄流光与 **48fps 丝滑萌宠动画**，消息通知实时展示发来消息的**真实系统 App 图标**，系统来电自动切入**纯黑沉浸接听/挂断舞台**。

> [!TIP]
> **极致纯净安全**：**0 条 Android 系统权限声明**（0 联网、0 通知使用权、0 后台常驻服务、无已废弃 Xposed API 警告）。仅需在 LSPosed 中勾选 `系统界面 (com.android.systemui)` 即可工作，停用或卸载即彻底还原。

---

## 效果实景展示

### 1. 3 种镜头光圈流光（支持双摄独立 / 连体胶囊 / 单镜隐蔽）

| 双环滚动 | 整圈高亮 | 波纹扩散 |
| :---: | :---: | :---: |
| ![双环滚动](docs/media/halo_dual_spin.webp) | ![整圈高亮](docs/media/halo_full_ring.webp) | ![波纹扩散](docs/media/halo_ripple.webp) |

### 2. 9 位内置萌宠角色（展示原版立绘 · 共内置 17 套高清皮肤）

> 下方仅展示各角色原版立绘；在 App 设置页采用 **先选角色 → 多皮肤角色自动展开全身立绘切换** 的二级选择体验，其中 **Gemini（2 套）**、**Claude（2 套）**、**DeepSeek（5 套）**、**GPT（3 套）** 均内置多套专属皮肤可自由切换。

| Gemini（2套皮肤） | Claude（2套皮肤） | DeepSeek（5套皮肤） |
| :---: | :---: | :---: |
| ![Gemini 原版](docs/media/char_star.webp) | ![Claude 原版](docs/media/char_claude.webp) | ![DeepSeek 原版](docs/media/char_deepseek.webp) |

| GPT（3套皮肤） | Grok | Qwen |
| :---: | :---: | :---: |
| ![GPT 原版](docs/media/char_gpt.webp) | ![Grok 原版](docs/media/char_grok.webp) | ![Qwen 原版](docs/media/char_qwen.webp) |

| Kimi | Doubao | GLM |
| :---: | :---: | :---: |
| ![Kimi 原版](docs/media/char_kimi.webp) | ![Doubao 原版](docs/media/char_doubao.webp) | ![GLM 原版](docs/media/char_glm.webp) |

### 3. 全新「来电接管」实景展示（48fps 亮相 + RIFE 纯正向无缝循环）

> 合盖收到系统/运营商来电时自动切入纯黑 OLED 沉浸接听舞台；9 大角色均内置 **扒镜探头 / 举听筒 / 欢呼招手** 三套 48fps 来电秀，下方展示 3 套动作代表实景：

| Gemini · 扒镜探头（贴双摄边缘） | Claude · 举听筒（按钮居中上方） | DeepSeek · 欢呼招手（按钮居中上方） |
| :---: | :---: | :---: |
| ![Gemini 来电扒镜探头](docs/media/call_v11_peek.webp?v=3) | ![Claude 来电举听筒](docs/media/call_v11_handset.webp?v=3) | ![DeepSeek 来电欢呼招手](docs/media/call_v11_dance.webp?v=3) |

### 4. 新版 48fps 萌宠消息通知实景展示（默认推荐引擎 · 9 角色各 1 支代表作）

> 下方展示 **v1.1.0 全新 48fps 硬件 VPU 引擎** 的 9 位角色代表动作（含双摄流光圆环 + 真实系统 App 图标刚体顶层合成）；应用内共内置 70 支消息通知 48fps 动画，支持全随机轮播或按 2×3 物理边框自由指定。

| Gemini · 镜头旁扶镜高举 | Claude · 底部放大镜寻宝 | DeepSeek · 右侧鲸鱼游曳 |
| :---: | :---: | :---: |
| ![Gemini 新版扶镜高举](docs/media/v11_gemini_lift.webp?v=2) | ![Claude 新版底边寻宝](docs/media/v11_claude_bottom.webp?v=2) | ![DeepSeek 新版鲸鱼游曳](docs/media/v11_deepseek_swim.webp?v=2) |

| GPT · 右侧振翅举牌 | Doubao · 左下抱图标冲刺 | Grok · 镜头旁亮屏核查 |
| :---: | :---: | :---: |
| ![GPT 新版振翅举牌](docs/media/v11_gpt_side.webp?v=2) | ![Doubao 新版抱图标冲刺](docs/media/v11_doubao_sprint.webp?v=2) | ![Grok 新版亮屏核查](docs/media/v11_grok_lift.webp?v=2) |

| Kimi · 右侧小提琴献曲 | Qwen · 左下迷你蹦跳接图标 | GLM · 底部探头寻宝 |
| :---: | :---: | :---: |
| ![Kimi 新版小提琴献曲](docs/media/v11_kimi_side.webp?v=2) | ![Qwen 新版迷你蹦跳](docs/media/v11_qwen_hop.webp?v=2) | ![GLM 新版底边寻宝](docs/media/v11_glm_bottom.webp?v=2) |

### 5. 旧版经典 2D 物理编排实景展示（支持 App 内一键切换保留）

> 完整保留 v1.0.3 经典的 9 位角色 2D 物理编舞引擎，喜欢原汁原味 2D 纸片交互风格的用户可在设置页一键切换回旧版：

| Gemini · 小猫残影飞扑 | DeepSeek · 右框鲸鱼游曳 | Claude · 右框抱 Clawd 亮相 |
| :---: | :---: | :---: |
| ![Gemini 小猫残影飞扑](docs/media/act_cat_pounce.webp) | ![DeepSeek 右框鲸鱼游曳](docs/media/act_deepseek_swim.webp) | ![Claude 右框抱 Clawd 亮相](docs/media/act_claude_clawd.webp) |

| GPT · 扶镜捧礼图标 | Grok · 底边放大镜寻宝 | Qwen · 迷你蹦跳接图标 |
| :---: | :---: | :---: |
| ![GPT 扶镜捧礼图标](docs/media/act_gpt_camera_lift.webp) | ![Grok 底边放大镜寻宝](docs/media/act_grok_search.webp) | ![Qwen 迷你蹦跳接图标](docs/media/act_qwen_hop.webp) |

| Kimi · 右框小提琴献曲 | Doubao · 抱图标狂奔急刹 | GLM · 右框狐狸举牌 |
| :---: | :---: | :---: |
| ![Kimi 右框小提琴献曲](docs/media/act_kimi_violin.webp) | ![Doubao 抱图标狂奔急刹](docs/media/act_doubao_sprint.webp) | ![GLM 右框狐狸举牌](docs/media/act_glm_pricetag.webp) |

---

## 核心功能亮点（v1.1.0）

### 1. 全新「来电接管」专属工作区（v1.1.0 新增）
- **系统电话纯黑 OLED 沉浸接管**：合盖收到系统/运营商来电时自动接管外屏，呈现双摄连体发光胶囊、三层扩散声波涟漪、11 柱动态声浪频谱与底部红/绿一键挂断接听按钮（无冗余静音键，实体音量键原生静音），翻盖展开或挂断瞬间零延迟退出。
- **9 大角色 × 3 套专属 48fps 来电秀**：支持 **扒镜探头 / 举听筒 / 欢呼招手**（含随机轮播），采用 **亮相（Intro）+ RIFE 纯正向无缝循环（Loop）** 双段动效，彻底无倒放鬼畜感；「扒镜探头」贴紧双摄外缘，「举听筒」与「欢呼招手」按真实身高 `charExtent` 等比居中立于接听/挂断键中间上方。
- **独立配置与 1:1 视觉统一**：顶部一级分段 Tab（`息屏通知 | 来电接管`）一键切换，来电页与通知页保持完全一致的卡片布局与 1:1 实时预览体验（含顶部大预览窗与滚动吸顶悬浮预览栏），支持独立选择来电角色、来电动作与来电光色；仅支持竖屏 `0° / 180°` 自适应，绝不横屏。

### 2. 双引擎动画系统：全新 48fps 硬件 VPU 流畅动画 + 旧版经典一键切换（v1.1.0 新增）
- **全新 48fps 丝滑动画引擎（全量 97 支）**：完整收录 9 大角色 × 17 套皮肤的 **70 支消息通知动画 + 27 支来电秀动画**，经 RIFE 2× 光流补帧升级至 **48fps**，并基于纯黑 OLED H.264 硬件 VPU 单时钟逐帧解码（`Mp4FrameDecoder`），全量 97 支素材仅 **36.8 MB**（整包仅 ~65.6 MB），功耗低于 CPU 软解且严格保持 `< 2MB` 运行内存。
- **零误差刚体图标合成**：角色位图与 `track.json` 有向包围盒（OBB 旋转 + 透视 + 刚体防抖）严格共用同一整数帧号 `k`，真实 App 图标 100% 实心绘制于顶层防猫耳/刘海穿帮、零黑边、零果冻抖动；27 支 Q 版小立绘动画自动按 `1.4×` 放大图标提升息屏辨识度。
- **双版本随时切换**：在「息屏通知 → 萌宠动画」中支持 **「新版 48fps」** 与 **「旧版经典（2D 物理编舞）」** 一键切换，两套动画风格完整保留。

### 3. 纯黑 OLED 双摄流光（零锁屏闪屏 · 零人脸误唤醒）
- **零闪屏体验**：收到消息时先在纯黑 OLED 层挂载顶层覆盖窗口再唤起显示，彻底避免亮屏瞬间露出原厂锁屏；点击黑屏任意位置可随时退场查看锁屏，动画结束后自动无缝回息屏。
- **精准抑制人脸解锁唤醒**：仅在息屏来信由模块主动亮屏播放光效期间，精准拦截 `SystemUI` 人脸认证请求与 `MiuiFaceManager` HAL 预热，彻底避免开启人脸解锁时每次通知亮屏唤醒前置摄像头耗电；点击遮罩看锁屏或正常按电源键亮屏时立即放行，绝不削弱锁屏安全。
- **双摄物理对齐 & 配色互斥**：自动贴合 MIX Flip 双摄挖孔，提供 **双摄独立 / 连体胶囊 / 单镜隐蔽** 三种光环形态、**双环滚动 / 整圈高亮 / 波纹扩散** 三种流光动效，以及 **裸机 / 钢圈保护壳 / 加厚保护壳** 三档贴合度；自定义「光效配色」与「跟随应用颜色」智能双向互斥。

### 4. 4 方位防双摄遮挡、智能防打扰与极低功耗
- **4 方位物理边框避让 & 开播方向锁定**：全部 5 大物理位置（镜头旁 / 右侧边框 / 顶部边框 / 底部边框 / 左下边框）在竖屏、倒立与横屏下均自动避让双摄挖孔，绝不从双摄中间穿出或悬空在屏幕中央；消息通知在开播瞬间锁定朝向，拿起手机阅读时不中途乱转。
- **应用通知筛选（0 权限）**：支持 **「全部应用」** 一键全开，或切换 **「仅指定应用」** 自定义勾选（内置实时搜索、已选置顶与「常用社交」一键勾选），精准过滤无关系统或营销通知。
- **群消息防轰炸（萌宠动画间隔）**：支持 **每次都播 / 1 秒 / 2 秒 / 3 秒**（按上一次动画播完时间精准计冷），冷却期内连发新消息只用镜头光效切色提醒、不重复重播萌宠。
- **口袋与扣桌防误亮 + 夜间免打扰**：接入外屏后置接近传感器防口袋误亮；默认开启跟随系统勿扰与 23:00–07:00 跨午夜睡眠免打扰。

---

## 更新日志（Changelog）

### v1.1.0（正式版）
- **新增「来电接管」功能与专属工作区**：
  - 支持合盖系统/运营商来电纯黑 OLED 沉浸接管（双摄胶囊极光 + 三层声波涟漪 + 11 柱声浪频谱 + 红/绿一键接挂）；
  - 内置 9 大角色 × 3 套专属来电动作（扒镜探头 / 举听筒 / 欢呼招手），支持亮相 + RIFE 纯正向无缝循环；
  - 新增顶部一级切换栏（`息屏通知 | 来电接管`），来电页与通知页视觉 1:1 统一，内置 1:1 实时预览窗、吸顶悬浮预览栏及独立来电角色/动作/光色配置；
  - 来电界面严格遵守 `0° / 180°` 竖屏两向自适应，绝不横屏，翻盖展开或接挂瞬间零延迟退出。
- **新增全量 48fps 丝滑动画引擎（双版本自由切换）**：
  - 全量上线 9 大角色 × 17 套皮肤共 **97 支 48fps 新版流畅动画**（70 支消息通知 + 27 支来电秀），并完整保留 **旧版 2D 经典编排** 一键切换；
  - 自研单时钟硬件 VPU 解码引擎 `Mp4FrameDecoder`（基于 Android 原生 `MediaCodec` + 纯黑 OLED H.264），整包体积大幅瘦身至 **~65.6 MB**，48fps 流畅度翻倍且更省电；
  - 升级 `v7` 零黑边刚体 OBB 图标合成（角色与图标共用同一整数帧号 `k`，彻底消除果冻晃动、猫耳遮挡与抠图黑边），27 支 Q 版小立绘动画自动按 `1.4×` 放大图标。
- **多项体验细节修复与打磨**：
  - 修复横屏/倒立下部分动画从双摄中间穿出或悬空在屏幕中央的问题，全方向严格贴合真实物理边框并自动避让双摄；
  - 优化「顶部边框」动作视觉重心，新增前段贴顶钻出 + 后段 `easeOutQuad` 柔和减速着陆曲线，彻底消除半空切边线与头重脚轻感；
  - 重排「出现位置」为固定 2×3 网格（`全随机 / 镜头旁 / 右侧边框` 与 `顶部边框 / 底部边框 / 左下边框`），当前角色无动画的位置自动置灰不可选；
  - 修复亮度调节导致顶层图标半透明透出手掌的透叠 Bug（改用 `LightingColorFilter` RGB 控亮保持 100% 实心）；
  - 实现「光效配色」与「跟随应用颜色」双向互斥联动，优化「模拟连续消息」为真实无缝连发演示，通知动画改为开播瞬间锁定朝向防止拿起手机中途乱转。

### v1.0.3
- **修复高耗电 Bug**：精准拦截息屏通知光效亮屏期间的 `SystemUI` 人脸解锁认证与 `MiuiFaceManager` HAL 预热，彻底解决开启人脸解锁时每次通知亮屏误唤醒前置摄像头耗电的问题；
- **60Hz 省电锁帧**：外屏光效悬浮窗锁定 60Hz 刷新率，避免在 120Hz 模式下额外耗电；
- **全量扩充 9 大萌宠 × 17 套高清皮肤**：完整收录 Gemini（2 套）、Claude（2 套）、DeepSeek（5 套）、GPT（3 套）、Grok、Qwen、Kimi、Doubao、GLM，全部迷你帧经 4× AI 动漫超分处理；
- **新增多套角色专属编舞**：按角色立绘定制鲸鱼游曳、顶边轻潜、抱 Clawd、振翅举牌、亮屏核查、扶扇献礼、小提琴献曲、狐狸举牌与迷你蹦跳接图标，全面适配 4 方位双摄避让；
- **全新二级「角色 → 皮肤」选择器**：角色栏采用 Q 版招手透明小人 + 统一英文短名，选中多皮肤角色后自动展开高清全身大立绘皮肤切换栏。

### v1.0.2
- 新增夜间睡眠免打扰（默认 23:00–07:00，支持跨午夜）与跟随系统勿扰模式开关；
- 切换高通/小米硬件 `device_orientation (type=27)`，支持 4 方位正立适配、双摄角落避让与平放桌面方向记忆。

---

## 安装与启用（仅需 3 步）

1. 前往 [Releases 页面](https://github.com/DLAlone/FlipHalo/releases) 下载并安装 **`FlipHalo_v1.1.0.apk`**；
2. 打开 **LSPosed**，启用「外屏灵光」，作用域 **仅需勾选 `系统界面 (com.android.systemui)`**；
3. 重启一次系统界面（或直接在 App 内免 Root 一键重启系统界面），打开「外屏灵光」App 即可实时预览并自定义效果。

---

## 从源码构建

本仓库使用纯 Android SDK 工具链（`aapt2` + `javac` + `d8` + `zipalign` + `apksigner`）一键构建，无需重型 Gradle 依赖：

1. 安装 JDK 11+ 与 Android SDK（API 36 + Build-Tools 36.1.0），配置 `JAVA_HOME` 与 `ANDROID_HOME` 环境变量；
2. 准备自己的签名密钥，并通过环境变量传入 `FLIPHALO_KS`、`FLIPHALO_KS_PASS`、`FLIPHALO_KEY_ALIAS`、`FLIPHALO_KEY_PASS`；
3. 运行：
   ```powershell
   powershell -ExecutionPolicy Bypass -File build.ps1
   ```
   编译产物将生成在 `release/<versionCode>-<versionName>/FlipHalo_v<versionName>.apk`。

---

## 致谢与协议

- 萌宠角色立绘与桌宠互动灵感源自 [@lokicorvus](https://github.com/lokicorvus) 开源的 **[CrossPet](https://github.com/lokicorvus/crosspet)** 项目，特此致谢！
- 本项目源代码遵循 [LICENSE](LICENSE)（MIT）开源协议；内置的 CrossPet 角色立绘资产遵循 **[CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/deed.zh-hans)**（署名-非商业性使用-相同方式共享，原作者含上善无形、B 站 ZipZipPipe 及 CrossPet 社区贡献者），仅用于免费非商业开源展示与学习。
