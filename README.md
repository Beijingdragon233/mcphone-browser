# MCphone Browser

MCphone 的独立网页浏览器插件，基于 Rinku（Chromium）在游戏内提供轻量网页浏览体验。仅需客户端安装，无需修改主模组。

## 支持版本

当前版本：**1.1.3**（**不支持 26.1 / 26.1.1**，不同版本与加载器的 JAR 不可混装）

| Minecraft | Fabric | NeoForge | Java | 所需 Rinku |
| --- | --- | --- | --- | --- |
| 1.21.11 | 0.19.5 | 21.11.48 | 21 | 3.0.4 |
| 26.1.2 | 0.19.5 | 26.1.2.100 | 25 | 3.0.4 |
| 26.2 | 0.19.5 | 26.2.0.93 | 25 | 3.0.4 |
| 26.3 | 0.19.5 | 26.3.0.95 | 25 | 3.0.5 |

> 上表为已测试的基准版本，移植与兼容细节见 [PORTING.md](PORTING.md)。

## 主要功能

- **网页浏览**：支持 HTTP/HTTPS 网页访问、地址栏搜索、前进/后退/刷新、键鼠与滚轮操作，自适应窗口大小与 GUI 缩放。
- **多标签页**：左侧垂直标签栏（最多 12 个），支持显示网站图标、自由拖动侧栏宽度或折叠为纯图标栏；重开游戏后自动恢复未关闭的标签页。
- **历史记录**：本地保存最近 1000 条主页面访问记录，支持点击重开与二次确认清空。
- **登录态保留**：使用 Rinku 默认持久化缓存（需在 Rinku 配置中开启 `use-cache=true`），可保留 Cookie、localStorage 与 IndexedDB。

### 常用快捷键

- `Ctrl+T` / `Ctrl+W`：新建 / 关闭当前标签页（也支持鼠标中键关闭）
- `Ctrl+Tab` / `Ctrl+Shift+Tab`：切换标签页
- `Ctrl+L`：聚焦地址栏
- `Ctrl+H`：打开历史记录
- `Esc`：退出历史面板或关闭浏览器

## 安装

仅需将以下对应版本的模组放入**客户端** `mods/` 文件夹（服务端无需安装）：

1. **MCphone**（最低 `1.12.0`；Fabric 需同时安装对应 Fabric API）
2. **Rinku**（见上方兼容表，注意区分 Fabric / NeoForge）
3. **本插件**：`mcphonebrowser-<Minecraft>-<加载器>-1.1.3.jar`（若下载总包，只需解压取对应的单个 JAR）

安装后手机会自动预装「网页浏览器」，也可在应用商店中管理。首次启动将由 Rinku 自动下载并初始化 Chromium 运行库；若未安装 Rinku 不会影响游戏启动，打开应用时会提示缺少前置。

## 说明与限制

- **数据位置**：标签页会话、历史记录与侧栏偏好保存在游戏目录 `mcphone/browser/`；Cookie 与缓存由 Rinku 统一管理。
- **暂不支持**：书签、下载管理、账号同步、密码自动填充，以及依赖独立弹窗上下文（如 `window.opener`）的登录/支付流程（新窗口链接默认在当前标签打开）。
- **输入法**：支持已提交的中文字符，Windows 输入法候选窗与组合输入仍在持续完善中。

## 开发与构建

插件通过 `IPhoneApp` 接口与 Java SPI 接入 MCphone（应用 ID：`mcphonebrowser:browser`）。

在各 `platforms/<目标>/libs/` 放入对应 MCphone 依赖 JAR（默认命名 `mcphone-1.12.0-<目标>.jar`，或通过 `-Pmcphone_jar=<路径>` 指定）后构建：

```powershell
# 构建单个目标（示例）
cd platforms/26.3-neoforge
./gradlew.bat build

# 从根目录全量构建（需 PowerShell 7 与 Java 25）
./tools/build-all.ps1 -JavaHome 'C:/Program Files/Zulu/zulu-25'

# 启动开发客户端（加 -Pwithout_rinku 可测试缺少前置场景）
./gradlew.bat runClient
```

## 开源协议

基于 MIT 协议开源，详见 [LICENSE](LICENSE)。浏览器图标及部分适配逻辑源自 MCphone。
