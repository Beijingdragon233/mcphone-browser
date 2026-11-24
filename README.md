# MCphone Browser

当前版本 **1.1.3**：支持下表 8 个目标，**不包含 26.1 和 26.1.1**。每个版本与加载器使用独立 JAR，不能混装。

| Minecraft | Fabric | NeoForge | Java | 对应 Rinku |
| --- | --- | --- | --- | --- |
| 1.21.11 | Loader 0.19.5 | 21.11.48 | 21 | 3.0.4 |
| 26.1.2 | Loader 0.19.5 | 26.1.2.100 | 25 | 3.0.4 |
| 26.2 | Loader 0.19.5 | 26.2.0.93 | 25 | 3.0.4 |
| 26.3 | Loader 0.19.5 | 26.3.0.95 | 25 | 3.0.5 |

这些是本次固定构建和测试的加载器版本，不表示已覆盖所有更新加载器。移植记录和验证边界见 [PORTING.md](PORTING.md)。以下 1.0.x–1.1.2 记录是原 26.3 NeoForge 的历史验收，不能代替新增目标的完整验收。

当前验证（2026-11-23）：独立构建通过；在 MCphone 1.12.0 和恢复后的 1.12.1 上验证了真实 SPI 应用目录发现、从应用打开浏览器、HTTP / HTTPS、导航、点击、滚动、已提交的中文字符、窗口和 GUI 缩放、关闭与重开。未安装 Rinku 的客户端验证了正常启动及应用商店的前置缺失提示。

1.0.1 修复网页中新窗口链接无反应：在 MCphone 1.12.1 + Rinku 3.0.5 客户端实际验证普通链接、`target="_blank"`、命名新窗口链接、`window.open(url)`、鼠标中键和 HTTPS 跳转，检查目标 URL、地址栏同步、后退/前进，并在关闭重开后重复验证。

运行检查通过启动界面调用真实应用目录完成，尚未代表完整的世界内手机操作验收。Windows 输入法组合输入、原生库下载失败情形仍需进一步验证。

独立的 MCphone 浏览器附属应用，兼容目标以根目录 `targets.json` 为准。

通过公开的 `IPhoneApp` 接口和 Java SPI 接入手机，应用 ID 为 `mcphonebrowser:browser`。无需修改 MCphone，也不依赖其内置浏览器实现。

## 安装

在客户端的 `mods/` 中安装：

1. 对应 Minecraft 版本与加载器的 MCphone，声明最低版本为 1.12.0。本次 1.21.11、26.3 使用 MCphone 1.12.1，26.1.2、26.2 使用 1.12.0 检查。Fabric 环境还需安装对应 Fabric API。
2. 本插件 `mcphonebrowser-<Minecraft>-<加载器>-1.1.3.jar`。
3. 对应同一 Minecraft 版本和加载器的 Rinku，版本见上表。例如 26.3 NeoForge 使用 Rinku 3.0.5，不能换成 Fabric 包。

八个安装包统一收集在 `dist/1.1.3/`，其中 `manifest.json` 和 `SHA256SUMS.txt` 记录文件与校验值。总包 `dist/mcphonebrowser-1.1.3-all-targets.zip` 包含全部目标，安装时只取其中一个 JAR。

手机会自动发现并预装「网页浏览器」，也可以通过应用商店管理。插件只需装在客户端，服务端无需安装插件或 Rinku。

Rinku 在首次启动时管理 Chromium 原生运行库的下载和初始化。缺少 Rinku 不会阻止游戏启动，应用会进入 MCphone 的缺少前置提示。内核尚未就绪时，打开界面会显示等待信息；失败时提示查看日志，关闭后重开可重新尝试创建浏览器。

## 基础功能

- 打开 HTTP / HTTPS 网页，输入网址或关键词搜索。
- 后退、前进、刷新、地址同步和加载提示。
- 左侧垂直标签页：新建、切换、关闭，显示页面标题和域名；最多 12 个，超出可见区域时滚动。
- 本地历史记录：标题、网址、访问时间，点击在当前标签打开，清空需要再点一次确认。
- 普通超链接及新窗口链接在当前页面打开，包含 `target="_blank"`、命名新窗口和 `window.open(url)`。
- 网页鼠标点击、滚动、键盘输入及已提交的中文字符。
- 窗口大小和 GUI 缩放变化时调整网页分辨率。
- 从手机进入，关闭后返回原界面；快捷键入口直接打开网页。
- 切换界面时释放浏览器实例，Chromium 的全局生命周期交给 Rinku。

网页使用独立的大面板显示，应用入口遵循手机的标准注册方式。当前不包含书签、下载管理、账号同步或音乐平台接入。Windows 输入法候选窗与组合输入仍需进一步验证。

Rinku 当前原生 JCEF 在离屏渲染模式会提前取消弹窗，本插件在文档创建时注入单页导航兼容脚本，并为自身浏览器使用独立的 CEF 客户端。它支持直接打开目标网址；依赖独立弹窗上下文、`window.opener`、先打开空白窗口再写入文档的登录或支付流程尚不受支持。

## 标签页与历史记录

点击左侧 `+` 新建标签，点击标签切换，点击 `×` 或鼠标中键关闭。每个标签保留独立的页面、前进后退和地址栏草稿，切换不会重新加载网页；Cookie 仍按 Rinku 默认上下文共享。关闭最后一个标签会返回打开浏览器前的界面，并清空待恢复的标签。

1.1.2 自动保存打开标签的网址、顺序和当前选中位置，存放在游戏目录的 `mcphone/browser/session.json`。按 `Esc` 退出浏览器、切换界面或正常重启游戏后，再次打开会恢复这些标签并重新加载网页。导航和标签变化时也会更新保存；尚未加载完成的网址可以恢复。主动关闭的标签不再恢复，全部关闭后下次从首页开始。仅恢复 HTTP / HTTPS 与空白页；损坏或无效的数据会被忽略。恢复不包含页面滚动位置、未提交的表单、网页 DOM、地址栏草稿或单个标签的前进后退栈；网站登录态仍由 Rinku 缓存管理。

1.1.2 客户端验证了 Esc 退出重开、多标签顺序及选中位置恢复、重定向和 URL 片段保留、主动关闭后不再恢复、原生页面创建前立即退出、空白标签恢复、关闭最后一个标签后回到首页，以及完整游戏重启后重新加载原有页面。另验证了损坏文件回退、无效 URL 过滤与 12 标签上限。首次启动出现 Rinku 原生初始化失败，关闭该次客户端后重试通过；此项运行环境问题仍可能需要重启客户端。

左侧「历史记录」显示最近访问的网页，最多 1000 条，支持滚动、点击重开和清空。记录存放在游戏目录的 `mcphone/browser/history.json`，按整合包实例保存，重启游戏后仍能查看。仅记录 HTTP / HTTPS 主页面，忽略子框架、内部空白页、失败加载及 HTTP 4xx / 5xx；连续重复页面合并为一条并更新时间。清空历史不影响 Cookie 或网站登录状态。

快捷键：`Ctrl+T` 新建、`Ctrl+W` 关闭当前标签、`Ctrl+Tab` / `Ctrl+Shift+Tab` 切换、`Ctrl+H` 历史记录、`Ctrl+L` 地址栏。历史面板中按 `Esc` 返回网页。新窗口链接暂时继续在当前标签打开，沿用 1.0.1 的兼容处理。

1.1.0 客户端验证了新建/切换/关闭、标题与地址同步、地址草稿与网页 DOM 保留、12 标签上限、列表滚动、批量关闭与重开、GUI 缩放 1/2/3、主页面记录过滤、历史跨游戏重启恢复和确认清空。快速新建后立即关闭会等待原生创建回调再执行释放，已通过连续 20 次立即关闭检查。
1.1.1 新增侧栏宽度拖动：拖住侧栏右侧分隔条向左右调整，拖到最窄自动切换为纯图标栏。点击顶部 `«` / `»` 可折叠或恢复上次展开宽度。纯图标栏悬停显示标题与域名，左键切换、中键关闭；`+` 新建、小钟查看历史。宽度受窗口大小限制以保留网页空间，GUI 缩放变化不会覆盖偏好宽度。设置保存于游戏目录的 `mcphone/browser/preferences.json`，重开浏览器和游戏后恢复。

标签支持网站提供的 PNG、GIF、JPEG 和常见 ICO 图标（包括内嵌 PNG、24/32 位 DIB）。图标在后台加载且尺寸、下载量受限，不可用或不支持时显示域名首字母。图标请求不携带网站登录 Cookie，依赖认证的图标可能使用首字母。

1.1.1 客户端验证了拖宽/缩窄/越界限制、折叠和恢复、纯图标栏标签操作、真实 PNG/ICO 颜色、图标缺失回退、网页状态保留、GUI 缩放与设置跨游戏重启恢复。
## Cookie 与登录态

当前插件使用 Rinku 的默认浏览器数据上下文。Rinku 3.0.5 在 `config/rinku/rinku.properties` 中设置 `use-cache=true` 时，会保存 Cookie（包括会话 Cookie）及网页的 localStorage / IndexedDB。Windows 下的数据目录为 `%LOCALAPPDATA%/Rinku/cef-cache`，以启动日志中的 `Using persistent Rinku browser data directory` 为准。这个目录由 Rinku 管理，同一系统用户下使用该默认上下文的其他 Rinku 应用也会共享它；它不是按存档或服务器隔离的插件专属目录。

2026-11-23 使用本地测试站点验证：持久 HttpOnly Cookie、会话 HttpOnly Cookie、JavaScript Cookie、localStorage 和 IndexedDB 均能在关闭重开浏览器、正常退出游戏再启动后恢复。第二次启动只读取第一轮写入的数据，没有重新设置这些数据。无需为此升级插件，1.0.1 已具备上述能力。

网站仍可通过凭据到期、主动退出、服务端失效或风控要求重新登录。sessionStorage、自动填充密码、系统浏览器账号同步不在此次验证范围内；真实音乐平台登录流程尚未验收。复杂弹窗登录的限制见上文。关闭缓存或数据目录创建失败时，不应预期跨游戏重启保留登录态。

## 构建与开发

Gradle 启动使用 Java 25；1.21.11 目标通过工具链使用 Java 21 编译，26.x 使用 Java 25。在各 `platforms/<目标>/libs/` 放入对应 MCphone 编译依赖，默认文件名为 `mcphone-1.12.0-<目标>.jar`。该文件名是最低 API 版本约定，实际依赖版本以 JAR 元数据为准，见上述测试版本。然后运行单个目标，例如：

```powershell
cd platforms/26.3-neoforge
./gradlew.bat build
```

也可以通过 `-Pmcphone_jar=绝对路径` 指向其他兼容的 MCphone JAR。MCphone 和 Rinku 都不会打包进插件。

产物位于 `platforms/26.3-neoforge/build/libs/mcphonebrowser-26.3-neoforge-1.1.3.jar`。Fabric 1.21.11 的 `build` 自动生成已重映射的发行 JAR，请勿分发 `build/devlibs/` 中的开发包。

从项目根目录用 PowerShell 7 执行全部目标的干净构建、SPI/元数据/字节码与测试残留检查，并收集产物：

```powershell
./tools/build-all.ps1 -JavaHome 'C:/Program Files/Zulu/zulu-25'
# 也可只构建指定目标（不重写完整产物清单）：
./tools/build-all.ps1 -Target '1.21.11-fabric','26.3-neoforge'
```

共用源码保留 26.3 接口，`gradle/browser-common.gradle` 的 `prepareBrowserSources` 为旧版生成渲染、输入与加载器兼容源码。不要手工修改 `build/generated/`。Rinku 3.0.4 的部分 NeoForge 包将 API 放在嵌套 JAR 中，编译期提取由 `gradle/rinku-nested-api.gradle` 处理；发行插件不嵌入这些依赖。

```powershell
./gradlew.bat runClient
./gradlew.bat runClient -Pwithout_rinku
```

开发客户端默认附带 Rinku；`-Pwithout_rinku` 用于验证缺少内核的启动路径。

## 结构

- `BrowserApp`：唯一引用 MCphone API 的入口，通过 SPI 被手机发现。
- `BrowserScreen`：独立的 Minecraft 界面，处理地址栏、导航和输入。
- `IBrowserBackend` / `IBrowser`：插件内部的内核接口。
- `RinkuBackend`：Rinku 适配及 Chromium 纹理绘制。

应用自己的文本和图标都位于 `assets/mcphonebrowser/`，独立于主模组的资源。浏览器图标和部分浏览器适配逻辑源自 MCphone（MIT），原许可保存在 LICENSE 中。

