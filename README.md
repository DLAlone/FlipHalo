# FlipHalo（外屏灵光）

![FlipHalo 9 大萌宠全家福横屏 Banner](docs/media/banner_group.webp)

专为 **Xiaomi MIX Flip（HyperOS）** 打造的极简开源 **LSPosed 外屏息屏通知提醒模块**。
合盖息屏收到新消息时，在纯黑 OLED 外屏点亮双摄流光与萌宠互动动画，并展示发来消息的**真实系统 App 图标**。

> [!TIP]
> **极致纯净安全**：**0 条 Android 系统权限声明**（0 联网、0 通知使用权、0 后台常驻服务、无已废弃 Xposed API 警告）。仅需在 LSPosed 中勾选 `系统界面 (com.android.systemui)` 即可工作，停用或卸载即彻底还原。

---

## 效果实景展示

### 1. 3 种镜头光圈流光（支持双摄独立 / 连体胶囊 / 单镜隐蔽）

| 双环滚动 | 整圈高亮 | 波纹扩散 |
| :---: | :---: | :---: |
| ![双环滚动](docs/media/halo_dual_spin.webp) | ![整圈高亮](docs/media/halo_full_ring.webp) | ![波纹扩散](docs/media/halo_ripple.webp) |

### 2. 9 位内置萌宠角色（展示原版立绘 · 共内置 17 套高清皮肤）

> 下方仅展示各角色原版立绘；在 App 设置页采用**「先选角色 → 多皮肤角色自动展开全身立绘切换」**的二级选择体验，其中 **Gemini（2 套）**、**Claude（2 套）**、**DeepSeek（5 套）**、**GPT（3 套）** 均内置多套专属皮肤可自由切换。

| Gemini（2套皮肤） | Claude（2套皮肤） | DeepSeek（5套皮肤） |
| :---: | :---: | :---: |
| <img src="docs/media/char_star.webp" width="190" alt="Gemini 原版" /> | <img src="docs/media/char_claude.webp" width="190" alt="Claude 原版" /> | <img src="docs/media/char_deepseek.webp" width="190" alt="DeepSeek 原版" /> |

| GPT（3套皮肤） | Grok | Qwen |
| :---: | :---: | :---: |
| <img src="docs/media/char_gpt.webp" width="190" alt="GPT 原版" /> | <img src="docs/media/char_grok.webp" width="190" alt="Grok 原版" /> | <img src="docs/media/char_qwen.webp" width="190" alt="Qwen 原版" /> |

| Kimi | Doubao | GLM |
| :---: | :---: | :---: |
| <img src="docs/media/char_kimi.webp" width="190" alt="Kimi 原版" /> | <img src="docs/media/char_doubao.webp" width="190" alt="Doubao 原版" /> | <img src="docs/media/char_glm.webp" width="190" alt="GLM 原版" /> |

### 3. 萌宠实景动作展示（9 位角色各展示 1 套代表动作，支持全随机 / 自由指定）

> 下方 9 位萌宠各展示 1 套互不重复的真机外屏实景动作（均含双摄流光圆环），方便直观预览运转效果；应用内各角色按自身原画适配专属动作，支持全随机轮播或自由指定出场位置与动作。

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

## 核心功能亮点（v1.0.3）

### 1. 纯黑 OLED 双摄流光（零锁屏闪屏 · 零人脸误唤醒）
- **零闪屏体验**：收到消息时先在纯黑 OLED 层挂载顶层覆盖窗口再唤起显示，彻底避免亮屏瞬间露出原厂锁屏；点击黑屏任意位置可随时退场查看锁屏，动画结束后自动无缝回息屏。
- **精准抑制人脸解锁唤醒（v1.0.3 新增）**：仅在息屏来信由模块主动亮屏播放光效期间，精准拦截 `SystemUI` 人脸认证请求与 `MiuiFaceManager` HAL 预热，彻底避免开启人脸解锁时每次通知亮屏唤醒前置摄像头耗电；点击遮罩看锁屏或正常按电源键亮屏时立即放行，绝不削弱锁屏安全。
- **60Hz 省电锁帧渲染（v1.0.3 新增）**：外屏光效覆盖窗锁定 60Hz 刷新率，匹配 60fps 物理编舞时间轴，避免在 120Hz 高刷系统上白白增加 GPU 与屏幕驱动功耗。
- **双摄物理对齐**：自动贴合 MIX Flip 双摄挖孔，提供 **双摄独立 / 连体胶囊 / 单镜隐蔽** 三种光环形态、**双环滚动 / 整圈高亮 / 波纹扩散** 三种流光动效，以及 **裸机 / 钢圈保护壳 / 加厚保护壳** 三档贴合度与精细半径微调。
- **按应用自动配色 & 隐形防烧屏**：支持微信、QQ、飞书、钉钉、支付宝、短信、小红书、B 站、Telegram 等应用自动匹配专属光色，内置人眼不可察的微像素环径抖动防烧屏。

### 2. 9 大萌宠 × 17 套高清皮肤 & 专属物理编舞引擎
- **全系列角色与二级选肤（v1.0.3 新增）**：内置 **Gemini、Claude、DeepSeek、GPT、Grok、Qwen、Kimi、Doubao、GLM** 共 9 位角色、17 套高清皮肤；设置页支持第一层 Q 版招手角色选择、第二层多皮肤透明全身大立绘直观切换。
- **4× AI 动漫超清 + 差异化编舞**：所有主立绘采用 640px 原画，全部迷你动作帧均经 4× AI 动漫超分（`544×592`）并按 `0.76×` 超采样降绘，锐利无锯齿；按角色真实姿态定制专属动作（如 DeepSeek 鲸鱼游曳与顶边轻潜、Claude 抱 Clawd、GPT 振翅举牌、Grok 亮屏核查、Qwen 扶扇献礼、Kimi 小提琴献曲、GLM 狐狸举牌、迷你蹦跳接图标等）。
- **怀抱/高举真实 App 图标**：萌宠会抱着或高举发来消息的**真实系统 App 图标**（微信/QQ/飞书等），单次动画全程锁定图标一致不跳变。
- **4 方位正立适配与双摄避让**：光环始终锁死物理双摄孔位，而全部编舞均针对 **左上 / 右下 / 右上 / 左下** 4 个摄像头角落自动重算探头锚点、开阔出场边与图标安全区，绝不简单镜像，无论竖拿、倒拿还是横放，角色和图标都对人眼保持正立且彻底避开镜头遮挡。
- **平放桌面方向记忆 & 跟随系统方向锁定**：接入硬件级 `device_orientation (Non-wakeup)` 传感中枢（放桌上 0 耗电、不唤醒屏幕），即使熄屏状态下反复拿起换向再平放回桌面，也能准确记住最后一次放下前的朝向；支持在系统开启方向锁定时自由选择严格跟随或自动适配 4 方位。

### 3. 智能防打扰、应用筛选与低功耗
- **应用通知筛选（0 权限）**：支持 **「全部应用」** 一键全开，或切换 **「仅指定应用」** 自定义勾选（内置实时搜索、已选置顶与「常用社交」一键勾选），精准过滤无关系统或营销通知。
- **群消息防轰炸（萌宠动画间隔）**：支持 **每次都播 / 1 秒 / 2 秒 / 3 秒**（按上一次动画播完时间精准计冷），冷却期内连发新消息只用镜头光效切色提醒、不重复重播萌宠。
- **口袋与扣桌防误亮**：接入外屏后置接近传感器，合盖放口袋或屏幕朝下扣桌时保持熄屏不误亮。
- **跟随系统勿扰模式 & 夜间睡眠免打扰**：默认开启跟随系统勿扰与 23:00–07:00 跨午夜睡眠免打扰，可按需自定义。
- **极低额外耗电与严格内存红线**：纯事件驱动、无后台常驻进程，SystemUI 内按当前动作按需解码精灵图（单次 `< 10MB`），播完立即释放位图。

---

## 更新日志（Changelog）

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

1. 前往 [Releases 页面](https://github.com/DLAlone/FlipHalo/releases) 下载并安装 **`FlipHalo_v1.0.3.apk`**；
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
