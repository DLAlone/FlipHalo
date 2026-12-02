# FlipHalo（外屏灵光）

专为 **Xiaomi MIX Flip（HyperOS）** 打造的极简开源 **LSPosed 外屏息屏通知提醒模块**。
合盖息屏收到新消息时，在纯黑 OLED 外屏点亮双摄流光与 萌宠互动动画，并展示发来消息的**真实系统 App 图标**。

> [!TIP]
> **极致纯净安全**：**0 条 Android 系统权限声明**（0 联网、0 通知使用权、0 后台常驻服务、无已废弃 Xposed API 警告）。仅需在 LSPosed 中勾选 `系统界面 (com.android.systemui)` 即可工作，停用或卸载即彻底还原。

---

## 效果实景展示

### 1. 3 种镜头光圈流光（支持双摄独立 / 连体胶囊 / 单镜隐蔽）

| 双环滚动 | 整圈高亮 | 波纹扩散 |
| :---: | :---: | :---: |
| ![双环滚动](docs/media/halo_dual_spin.webp) | ![整圈高亮](docs/media/halo_full_ring.webp) | ![波纹扩散](docs/media/halo_ripple.webp) |

### 2. 2 套内置高清角色立绘（怀抱 / 高举真实系统 App 图标）

| 星双子（原版） | 星双子（魔术师） |
| :---: | :---: |
| <img src="docs/media/char_star.webp" width="240" alt="星双子原版" /> | <img src="docs/media/char_magician.webp" width="240" alt="星双子魔术师" /> |

### 3. 6 套萌宠物理互动动作（支持全随机 / 自由指定）

| 镜头高举 | 右侧浮现 | 底部探头 |
| :---: | :---: | :---: |
| ![镜头高举](docs/media/act_camera_lift.webp) | ![右侧浮现](docs/media/act_right_float.webp) | ![底部探头](docs/media/act_bottom_search.webp) |

| 顶部空降 | 抱图标狂奔 | 猫咪扑击 |
| :---: | :---: | :---: |
| ![顶部空降](docs/media/act_top_drop.webp) | ![抱图标狂奔](docs/media/act_sprint_carry.webp) | ![猫咪扑击](docs/media/act_cat_pounce.webp) |

---

## 核心功能亮点（v1.0.1）

### 1. 纯黑 OLED 双摄流光（零锁屏闪屏）
- **零闪屏体验**：收到消息时先在纯黑 OLED 层挂载顶层覆盖窗口再唤起显示，彻底避免亮屏瞬间露出原厂锁屏；点击黑屏任意位置可随时退场查看锁屏，动画结束后自动无缝回息屏。
- **双摄物理对齐**：自动贴合 MIX Flip 双摄挖孔，提供 **双摄独立 / 连体胶囊 / 单镜隐蔽** 三种光环形态、**双环滚动 / 整圈高亮 / 波纹扩散** 三种流光动效，以及 **裸机 / 钢圈保护壳 / 加厚保护壳** 三档贴合度与精细半径微调。
- **按应用自动配色**：支持为微信、QQ、飞书、钉钉、支付宝、短信、小红书、B 站、Telegram 等常用应用自动匹配专属光效颜色，也可自定义主题色盘与三档亮度。
- **隐形防烧屏**：内置人眼不可察的微像素环径抖动，配合纯黑 OLED 极短点亮时长，日常使用无烧屏隐患。

### 2. 萌宠互动引擎
- **内置双皮肤 × 6 套方位动作**：内置 **星双子（原版）** 与 **星双子（魔术师）** 两套高清角色皮肤，搭配 6 套物理互动动作（镜头高举、右侧浮现、底部探头、顶部空降、冲刺搬运、猫咪扑击），默认位置与动作**全随机**，也支持在设置页自由指定出现位置与动作样式。
- **怀抱/高举真实 App 图标**：萌宠会抱着或高举发来消息的**真实系统 App 图标**（微信/QQ/飞书等），单次动画全程锁定图标一致不跳变；内置陀螺仪 **0° / 90° / 180° / 270° 防颠倒**，怎么拿手机萌宠和图标都永远正立。
- **设置页实时预览**：支持顶部 1:1 实景预览、滚动自动吸顶悬浮预览栏、以及「全屏实景预览 / 连续消息模拟」。

### 3. 智能防打扰、应用筛选与低功耗
- **应用通知筛选（0 权限）**：支持 **「全部应用」** 一键全开，或切换 **「仅指定应用」** 自定义勾选（内置实时搜索、已选置顶、以及「常用社交」一键勾选），精准过滤无关系统或营销通知，减少无效亮屏更省电。
- **群消息防轰炸（萌宠动画间隔）**：支持 **每次都播 / 1 秒 / 2 秒 / 3 秒**（按上一次动画播完时间精准计冷），冷却期内连发新消息只用镜头光效切色提醒、不重复鬼畜重播萌宠。
- **口袋与扣桌防误亮**：接入外屏后置接近传感器，合盖放口袋或屏幕朝下扣桌时保持熄屏不误亮；自动遵循系统勿扰 / 专注模式（DND）。
- **极低额外耗电**：纯事件驱动、无后台常驻进程，日常仅在来消息的几秒内点亮局部 OLED 像素。

---

## 安装与启用（仅需 3 步）

1. 前往 [Releases 页面](https://github.com/DLAlone/FlipHalo/releases) 下载并安装 **`FlipHalo_v1.0.1.apk`**；
2. 打开 **LSPosed**，启用「外屏灵光」，作用域 **仅需勾选 `系统界面 (com.android.systemui)`**；
3. 重启一次系统界面（或重启手机），打开「外屏灵光」App 即可在设置页内实时预览并自定义效果。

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

## 致谢

- 萌宠角色造型与桌宠互动灵感参考自 [@lokicorvus](https://github.com/lokicorvus) 开源的 **[CrossPet](https://github.com/lokicorvus/crosspet)** 项目，特此致谢！
