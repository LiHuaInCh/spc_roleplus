# 银城 · spc_roleplus


## 下载

- 发布页：<https://github.com/LiHuaInCh/spc_roleplus/releases/tag/v1.0.2>
- 直链：<https://github.com/LiHuaInCh/spc_roleplus/releases/download/v1.0.2/spc_roleplus-v1.0.2.zip>
适配国服《白银之城》(`com.happyelements.silverpalace`) 的 Zygisk 画质模块（原创，作者 lihua）。

基于 Zygisk（KernelSU + Zygisk Next / ReZygisk / Magisk Zygisk），在游戏进程内注入并加载 `roleplus.lua`，提供一套悬浮窗画质调节面板。

## 实机对比

### 对比 1（使用模块前 / 后）

| 使用前 | 使用后 |
|---|---|
| ![使用前](docs/screenshots/03_scene.jpg) | ![使用后](docs/screenshots/02_scene.jpg) |

### 对比 2（使用模块前 / 后）

| 使用前 | 使用后 |
|---|---|
| ![使用前](docs/screenshots/04_scene.jpg) | ![使用后](docs/screenshots/05_scene.jpg) |

### 悬浮面板

![悬浮面板](docs/screenshots/01_panel.jpg)

## 功能

- **24 项画质 / 色彩参数**：旗舰画质解锁、渲染倍率(50–200%)、贴图清晰度、阴影贴图分辨率、阴影细节等级、阴影可视距离、阴影级联层数、级联过渡宽度、太阳阴影级联、抗锯齿方式、画面锐化、帧率上限(20–145)、场景/植被可视距离、草地密度、纹理各向异性过滤、屏幕空间反射、粒子特效等级、Niagara 特效质量、灯光与泛光、NPC/车流距离、体积云、亮度、对比度、饱和度
- **三档预设**：低功耗 / 角色极致 / 省电；支持恢复原版、导入/导出配置（系统文件选择器）
- **悬浮球 + 面板**：可拖动、点击开合、长按隐藏；面板可拖标题栏移动、拖右下角手柄缩放，位置尺寸自动记忆
- **Lua 动态项**：太阳级联阴影、NPC/车流距离（`_SP.DynamicScaleSystem` 钩子）在游戏内动态生效
- **分辨率保护**：游戏加速跑/骑马时会临时把 `r.ScreenPercentage` 压到 100、`r.Mobile.DesiredResY` 设为 1080，模块每 500ms 通过游戏原生控制台把配置值打回去
- **高刷无锁**：配套系统层设置（ColorOS 高刷新率应用覆盖），让游戏窗口能跑到 120Hz

## 目录结构

```
├── module.prop               模块信息
├── customize.sh              安装脚本
├── action.sh                 模块页「执行」：切换默认隐藏悬浮窗
├── uninstall.sh              卸载清理
├── META-INF/...              模块刷入脚本
├── classes.dex               内存加载的界面（Java）
├── roleplus.lua              Lua 脚本（游戏内注入）
├── zygisk/arm64-v8a.so       Zygisk native 模块
├── spc_roleplus-v1.0.3.zip   打包好的模块 zip
└── src/
    ├── main.cpp              Zygisk + Lua hook + JNI 桥
    ├── zygisk.hpp
    ├── lua/roleplus.lua
    └── java/com/eta/spc/Main.java
```

## 安装

1. 刷入 `spc_roleplus-v1.0.3.zip`
2. 确认已启用 Zygisk（Zygisk Next / ReZygisk / Magisk 自带 Zygisk）
3. 启动游戏，屏幕出现「银」悬浮球

> 请勿与其它悬浮窗模块同时启用。

## 运行时文件（游戏私有目录 `files/`）

| 文件 | 说明 |
|---|---|
| `spc_state.cfg` | 面板状态（滑块、悬浮球/面板位置、启用开关） |
| `spc_profile.cfg` | 下发给游戏的 CVar 配置（`键=值`） |
| `spc_status.txt` | 当前生效数量 / tick |
| `spc_var.log` | 分辨率关键 CVar 变化日志 |
| `spc_ui_hidden` | 隐藏悬浮窗标记（也可放在外部 `Android/data/.../files/`） |

## 构建

- native：NDK clang++ aarch64（`--target=aarch64-linux-android35`），`-shared -o zygisk/arm64-v8a.so src/main.cpp -llog -ldl -lm`
- Java：`javac -source 11 -target 11 -cp android.jar` → `d8 --min-api 26 --output build/dex *.class`
- Lua 语法检查：`luac5.4 -p src/lua/roleplus.lua`

## 更新记录

- v1.0.2：修复部分机型（如魅族 Flyme / Android 16）进游戏即闪退：去掉 preAppSpecialize 里对 GameActivity 的 hookJniNativeMethods（会留下 NoClassDefFoundError pending exception 导致 ART postForkChild abort），改为等 Activity 出现后 dlsym 原函数 + RegisterNatives 挂钩

- v1.0.1：分辨率护栏改为 `spc_status.txt` 存在（引擎就绪）后才触发，修复部分设备进游戏闪退；版本号 versionCode 2

- 2026-12-27：预设亮度/对比度/饱和度改为 25/70/70；新增加速度/骑马降分辨率拦截（Java 500ms 护栏 + 关键 CVar 每秒校验）；`r.DynamicRes.Min/MaxScreenPercentage` 钉死渲染比例；清理诊断代码
- 2026-12-26：初版发布（24 项、三档预设、悬浮面板、导入/导出、SAF 文件选择器）
