# 1.1.3 双加载器适配记录

日期：2026-11-24。范围为 1.21.11、26.1.2、26.2、26.3 的 Fabric / NeoForge，共 8 个目标；排除 26.1、26.1.1。

## 实现

- 保留公开 IPhoneApp / Java SPI 入口，不修改 MCphone 本体。标签、历史、侧栏、图标和会话恢复共用同一份源码。
- Fabric 的可选前置检测使用 FabricLoader；NeoForge 使用 ModList。
- 1.21.11 使用 GuiGraphics/render/drawString；26.x 使用 GuiGraphicsExtractor/extractRenderState。
- 1.21.11 与 26.1.2 使用 Minecraft.screen；26.2/26.3 使用 Minecraft.gui.screen()。
- 26.3 使用 SDL 按键与修饰键，其余目标使用 GLFW。转换网页按键、鼠标按钮和滚轮参数。1.21.11 的零起始鼠标按钮仅在入口归一化，传给父界面的事件保持原样。
- Rinku 3.0.4 的 1.21.11/26.1.2 NeoForge 包将 API 放入嵌套 JAR，编译阶段提取；发行插件不内嵌 Rinku、JCEF 或 MCphone。
- Gradle 构建及依赖版本固定在各目标目录，完整清单为 targets.json。

## 验证结果

| 目标 | 干净构建 | 开发客户端浏览器流程 |
| --- | --- | --- |
| 1.21.11 Fabric | 通过 | 通过，另见下述本体重映射异常 |
| 1.21.11 NeoForge | 通过 | 通过 |
| 26.1.2 Fabric | 通过 | 重启后通过 |
| 26.1.2 NeoForge | 通过 | 通过 |
| 26.2 Fabric | 通过 | 通过 |
| 26.2 NeoForge | 通过 | 通过 |
| 26.3 Fabric | 通过 | 通过 |
| 26.3 NeoForge | 通过 | 通过 |

实际启动以上 8 个客户端，测试桥从 Java ServiceLoader 找到 BrowserApp，再调用公开 onPress 打开界面；本体日志确认应用登记。验证地址栏回车、页面加载、网页纹理、英文、已提交中文字符及退格、target=_blank 转当前页跳转、后退、Ctrl+T/W、关闭重开恢复。

本地 HTTP 测试页在 127.0.0.1:25605 收到 a、a中、退格后 a，以及 /next 请求。滚轮验证了事件传递，未断言页面实际滚动距离。1.21.11 NeoForge 的纹理对象经过包装，旧式 getTextureID 返回 0，因此测试改用 Rinku isTextureReady 判断，浏览器绘制始终使用纹理标识符。

26.3 Fabric、NeoForge 另以 without_rinku 启动，通过 SPI 发现、前置声明、安全打开与缺少内核提示检查。该检查没有覆盖其余六个目标。

最后脱离测试 init 脚本执行全部 clean build，检查发行 JAR 的 SPI、目标元数据、Java class 版本、无探针与无依赖类混入。1.21.11 字节码为 Java 21，其余为 Java 25。最终文件和 SHA-256 见 dist/1.1.3/manifest.json。

## 依赖及限制

1.21.11 编译依赖本次在本地 mcphone-1182-publish（提交 d73b4e3fc87a759da4029800e6fb523c10998c08）构建。26.x 从 port262-dual-wt 的既有平台产物复制；该工作区当前 HEAD 为 0d8e4cfa10fb3ece5dd26ed64778237434de5195，但未据此推定旧产物构建提交。JAR 元数据确认：1.21.11、26.3 使用 MCphone 1.12.1，26.1.2、26.2 使用 1.12.0。依赖 SHA-256 记录于验证摘要；libs 名称中的 1.12.0 是最低 API 版本约定。两个本体工作区保持源码无改动。

1.21.11 Fabric 开发启动中，MCphoneClient$1 的资源回调经 Loom 重映射后仍叫 method_14491，而开发环境接口要求 onResourceManagerReload，导致资源重载 AbstractMethodError。浏览器流程检查随后通过，但这不是整个本体客户端无错误的验收。已核对本体开发 JAR 的原方法和发行 JAR 的 intermediary 方法；本次未修改本体，未独立验收生产启动器下此问题是否出现。

Rinku 原生初始化曾失败，关闭相关客户端后重启通过；其默认缓存目录可能由同一系统用户的多个实例共享，避免同时运行原生浏览器测试。本次 Windows amd64 检查不代表其他操作系统验收。

本次未完整验收世界内手机操作、Windows 输入法组合过程与候选窗、真实网站登录、复杂弹窗、所有 GUI 缩放组合、原生库下载失败恢复和所有加载器后续版本。历史 26.3 NeoForge 验收记录不自动扩展到其他目标。生产启动器安装最终 JAR 后仍需正常游戏验收。

开发测试脚本与原始日志保留在本机 Y:/mcmod/.codex-temp/browser-port-smoke/；验证摘要见 docs/validation/1.1.3/results.json。安装步骤及构建命令见 README.md。
