# FlipHalo（外屏灵光）

![FlipHalo 9 大萌宠全家福横屏 Banner](docs/media/banner_group.webp)

专为 **Xiaomi MIX Flip（HyperOS）** 打造的极简开源 **LSPosed 外屏息屏通知、来电接管与合盖充电动画模块**。
合盖息屏收到新消息、系统来电或插拔充电时，在纯黑 OLED 外屏点亮双摄流光与 **48fps 丝滑萌宠动画**：消息通知实时展示发来消息的**真实系统 App 图标**，系统来电切入**上滑接听/挂断纯黑舞台**，合盖充电触发 **9 位萌宠「干饭中 / 吃饱了 / 还没吃饱」专属秀**。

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

### 3. 全新「合盖充电动画」实景展示（v1.2.0 新增 · 9 角色 × 3 态 48fps 单次防烧屏）

> 仅在合盖息屏时触发（锁屏不抢占系统原生动画）；支持 **插电 / 拔电触发** 与 **自定义充满提示电量阈值**（适配 80% / 90% 智能充电），独立右侧安全区居中呈现并完整支持镜头光效：

| Gemini · 干饭中 | Grok · 吃饱了 | 豆包 · 还没吃饱 |
| :---: | :---: | :---: |
| ![Gemini 干饭中](docs/media/charge_v12_eat.webp) | ![Grok 吃饱了](docs/media/charge_v12_full.webp) | ![豆包 还没吃饱](docs/media/charge_v12_hungry.webp) |

### 4.「来电接管」实景展示（48fps 亮相 + 上滑接听/挂断）

> 合盖收到系统/运营商来电时自动切入纯黑 OLED 沉浸接听舞台；9 大角色均内置 **扒镜探头 / 举听筒 / 欢呼招手** 三套 48fps 来电秀，下方展示 3 套动作代表实景：

| Gemini · 扒镜探头（贴双摄边缘） | Claude · 举听筒（按钮居中上方） | DeepSeek · 欢呼招手（按钮居中上方） |
| :---: | :---: | :---: |
| ![Gemini 来电扒镜探头](docs/media/call_v11_peek.webp?v=3) | ![Claude 来电举听筒](docs/media/call_v11_handset.webp?v=3) | ![DeepSeek 来电欢呼招手](docs/media/call_v11_dance.webp?v=3) |

### 5. 新版 48fps 萌宠消息通知实景展示（默认推荐引擎 · 9 角色各 1 支代表作）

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

### 6. 旧版经典 2D 物理编排实景展示（支持 App 内一键切换保留）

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

## 核心功能亮点（v1.2.0）

### 1. 全新「合盖充电动画」专属工作区（v1.2.0 新增）
- **9 位萌宠 × 3 态专属 48fps 充电秀**：覆盖 DeepSeek / Gemini / GPT / Claude / Grok / 千问 (Qwen) / 豆包 (Doubao) / Kimi / 智谱清言 (GLM) 全部 9 位经典角色，每位内置 **`干饭中`** / **`吃饱了`** / **`还没吃饱`** 3 套 4 秒单次防烧屏动画（全量 27 支统一 `720×720` 纯黑 OLED 画布、`48fps` 硬件解码与平滑放大节奏）。
- **智能充电阈值 & 仅合盖生效**：支持自定义充满提示电量阈值（适配 80% / 90% 智能充电）；严格仅在合盖息屏下生效，锁屏不抢占系统原生动画，并修复了插电瞬间偶发被系统原生动画覆盖的竞态问题。
- **右侧安全区居中 + 镜头光效联动**：自动避开双摄圆环与底部电量胶囊，支持上下两方向重力/锁定自适应，并完整迁移镜头光效设置与 `全开 / 仅光效 / 仅萌宠` 显示模式。

### 2. 全新 UI 布局与独立「设置」页（v1.2.0 新增）
- **左上角大标题 + 底部短词导航栏**：底部升级为 **`通知` · `来电` · `充电` · `设置`** 短词导航，左上角大标题动态标识当前页面，支持 **`悬浮玻璃风`**（带滑动回弹胶囊动效）与 **`经典固定风`**（SSU / LSPosed 同款贴底栏）实时切换。
- **独立「设置」页**：支持底栏风格切换、界面主题切换（跟随系统 / 浅色 / 深色）、模块状态查看、一键恢复默认配置，并内置 **GitHub Releases** 与 **酷安作者主页** 直达入口。

### 3.「来电接管」专属工作区（v1.2.0 升级上滑手势）
- **系统电话纯黑 OLED 沉浸接管**：合盖收到系统/运营商来电时自动接管外屏，呈现双摄连体发光胶囊、三层扩散声波涟漪、11 柱动态声浪频谱与**向上滑动接听/挂断**交互手势（与小米官方外屏来电手势一致），翻盖展开或挂断瞬间零延迟退出；已修复主动去电时误触发接管的 Bug。
- **9 大角色 × 3 套专属 48fps 来电秀**：支持 **扒镜探头 / 举听筒 / 欢呼招手**（含随机轮播），采用 **亮相（Intro）+ RIFE 纯正向无缝循环（Loop）** 双段动效；支持 `全开 / 仅光效 / 仅萌宠` 模式与独立光色选择，仅竖屏 `0° / 180°` 自适应。

### 4. 双引擎动画系统：124 支 48fps 硬件 VPU 流畅动画 + 旧版经典一键切换
- **全量 124 支 48fps 丝滑动画**：完整收录 **70 支消息通知 + 27 支来电秀 + 27 支合盖充电动画**，经 RIFE 2× 光流补帧升级至 **48fps**，基于纯黑 OLED H.264 硬件 VPU 单时钟逐帧解码（`Mp4FrameDecoder`），功耗低于 CPU 软解且严格保持低运行内存。
- **零误差刚体图标合成**：角色位图与 `track.json` 有向包围盒严格共用同一整数帧号 `k`，真实 App 图标 100% 实心绘制于顶层防猫耳/刘海穿帮、零黑边、零果冻抖动。
- **双版本随时切换**：在「通知 → 萌宠动画」中支持 **「新版 48fps」** 与 **「旧版经典（2D 物理编舞）」** 一键切换。

### 5. 纯黑 OLED 双摄流光（零锁屏闪屏 · 零人脸误唤醒）
- **零闪屏体验**：收到消息时先在纯黑 OLED 层挂载顶层覆盖窗口再唤起显示，彻底避免亮屏瞬间露出原厂锁屏；点击黑屏任意位置可随时退场查看锁屏，动画结束后自动无缝回息屏。
- **精准抑制人脸解锁唤醒**：仅在息屏来信由模块主动亮屏播放光效期间，精准拦截 `SystemUI` 人脸认证请求与 `MiuiFaceManager` HAL 预热，彻底避免开启人脸解锁时每次通知亮屏唤醒前置摄像头耗电；点击遮罩看锁屏或正常按电源键亮屏时立即放行，绝不削弱锁屏安全。
- **双摄物理对齐 & 配色互斥**：自动贴合 MIX Flip 双摄挖孔，提供 **双摄独立 / 连体胶囊 / 单镜隐蔽** 三种光环形态、**双环滚动 / 整圈高亮 / 波纹扩散** 三种流光动效，以及 **裸机 / 钢圈保护壳 / 加厚保护壳** 三档贴合度；自定义「光效配色」与「跟随应用颜色」智能双向互斥。

### 6. 4 方位防双摄遮挡、智能防打扰与极低功耗
- **4 方位物理边框避让 & 开播方向锁定**：全部 5 大物理位置（镜头旁 / 右侧边框 / 顶部边框 / 底部边框 / 左下边框）在竖屏、倒立与横屏下均自动避让双摄挖孔，绝不从双摄中间穿出或悬空在屏幕中央；消息通知在开播瞬间锁定朝向，拿起手机阅读时不中途乱转。
- **应用通知筛选（0 权限）**：支持 **「全部应用」** 一键全开，或切换 **「仅指定应用」** 自定义勾选（内置实时搜索、已选置顶与「常用社交」一键勾选），精准过滤无关系统或营销通知。
- **群消息防轰炸（萌宠动画间隔）**：支持 **每次都播 / 1 秒 / 2 秒 / 3 秒**（按上一次动画播完时间精准计冷），冷却期内连发新消息只用镜头光效切色提醒、不重复重播萌宠。
- **口袋与扣桌防误亮 + 夜间免打扰**：接入外屏后置接近传感器防口袋误亮；默认开启跟随系统勿扰与 23:00–07:00 跨午夜睡眠免打扰。

---

## 安装与启用（仅需 3 步）

1. 在 **LSPosed 仓库**直接搜索 **`FlipHalo`** 安装（支持后续新版本自动更新提醒），或前往 [GitHub Releases 最新版页面](https://github.com/DLAlone/FlipHalo/releases/latest) 下载安装 APK（若从 `v1.1.0` 及更早旧包名升级，因包名已变更为 `io.github.dlalone.fliphalo`，请先卸载旧版再装新版，避免系统中同时存在两个模块）；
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
