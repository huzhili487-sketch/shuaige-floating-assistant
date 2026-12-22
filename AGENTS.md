# AGENTS.md — 帅哥悬浮助手交接手册

> 给接手的 Agent（Antigravity / Muse / 其他）：只看这个仓库就能接手。
> 先读完本文件，再读 `README.md`（用户向介绍）和 `docs/DEVLOG.md`
> （逐版开发日志，含每个 bug 的根因）。动手前先跑 `./selfcheck.sh`，
> 82 项必须全 PASS；改完再跑一遍，任何一项变红都不许交付。
> 例外：刚克隆时精灵图 PNG 不在仓库（见「构建」节补齐方法），
> I11/I13 会红，补齐 6 张 PNG 后应全绿。

## 项目是什么

Android 悬浮助手，包名 `com.shuaige.floating`，纯 Java + Android 框架
API，无 Gradle / AndroidX，minSdk 29 / targetSdk 34，APK 约 2.1MB。
目标机型：OPPO Reno14 Pro / ColorOS（很多坑是 ColorOS 特有的，见下）。

形态：平时收缩成状态栏一行的小药丸（ColorOS 流体云同款），点一下
键盘上方弹出一条细长椭圆聊天框，打字/语音提问；提问那一刻截一张
当前屏幕发给 DeepSeek 理解，回复以流体云小卡片浮出、约 8 秒缩回。
第二阶段代操作（无障碍点按/滑动/打字）已实现但**默认关闭**。

## 当前状态（2026-12-22）

- 最新版 **v3.7**（versionCode 28），已通过应用内更新发布到本仓库。
- 代操作未真机验证：无障碍手势、坐标命中率、小窗拖动贴边手感待
  机主实测。机主说过「先别着急操作」，不要替他启用或实际操作。
- 大脑：DeepSeek `deepseek-flash`（V4.1-Flash-1214），
  `reasoning_effort="high"` 写死锁定（见 DeepSeekClient.java）。
  API Key 由机主单独建、只填进 App（AndroidKeyStore AES-GCM 加密
  存本机），**永远不进仓库、不进聊天、不截图**。
- 外部主机只有两个：`api.deepseek.com`（问答）和
  `raw.githubusercontent.com`（检查更新）。新增任何主机先问机主。

## 代码地图

| 文件 | 职责 |
| --- | --- |
| `src/com/shuaige/floating/OverlayService.java` | 核心：小药丸、椭圆聊天框、云朵回复卡、确认卡、彩虹预览小窗、黑名单巡检、看门狗（约 2900 行，改动最小化） |
| `MainActivity.java` | 设置页：权限清单、Key 录入、黑名单编辑、代操作开关、检查更新、测试展开（诊断） |
| `CaptureService.java` / `CaptureConsentActivity.java` | MediaProjection 看屏（每次会话需机主亲手授权） |
| `ControlService.java` | 无障碍代操作：tap/swipe/type/wait/back/home，坐标千分比 |
| `DeepSeekClient.java` | DeepSeek 调用（画面 JPEG + 问题 + 短历史 + 人设提示词） |
| `Updater.java` / `ApkProvider.java` | 应用内更新：读 version.json、下载 .apk.b64 解码、校验后交系统安装器 |
| `Prefs.java` | 偏好与敏感 App 黑名单（默认银行/支付/密码类 + 包名关键词） |
| `AndroidManifest.xml` / `res/` | 清单与资源（精灵图 PNG 不在仓库，见下） |
| `build.sh` / `selfcheck.sh` / `make_sprites.py` | 构建 / 不变量自检 / 精灵图生成 |
| `version.json` / `*.apk.b64` / `RELEASE-vX.Y.md` | 应用内更新发布物（仓库根目录） |
| `docs/DEVLOG.md` | 逐版日志：每版改了什么、根因、机主原话反馈 |

## 铁律不变量（违反任何一条 = 交付不合格）

这些都是真机踩过的坑，每条在 `selfcheck.sh` 里有对应检查：

1. **点药丸必展开**：药丸视觉 112×32dp 在状态栏一行，触摸窗
   112×64dp，下半截在状态栏拦截区之下接点击；普通
   OnClickListener（container+header），不许自创触摸逻辑
   （v1.8/v1.9 点不动的教训）。
2. **返回键永不被吞**：药丸窗 FLAG_NOT_FOCUSABLE +
   FLAG_NOT_TOUCH_MODAL；打字时返回先收键盘、再收框；收缩态
   返回完全归底层 App（v1.2）。
3. **敏感 App 自动躲开**：银行/支付/密码类 App 在前台时，药丸和
   小窗立即隐藏、看屏停止、画面丢弃、代操作中止；离开后药丸
   恢复，但**看屏不自动恢复**。黑名单判定按前台事件回放，
   不许误判后不恢复（v3.2）。
4. **聊天椭圆固定锚点 41%**：椭圆底边距 = 屏高 41%，紧贴键盘
   上方。**永远不要改回 IME insets 定位**——ColorOS 不向悬浮窗
   派发可用 insets，v2.9–v3.2 四版因此被键盘盖住、盲打看不见。
   这是本项目最贵的教训。
5. **只一个聊天框**：打字时只有一条 44dp 长椭圆（输入+语音+
   发送），上面不挂设置/菜单/chips（机主明确删掉的）。设置在
   App 设置页，上下文在回复卡「全部」里。
6. **设计 C 流体云同款**：深炭灰 `#262830`、蓝色发送钮
   `#5AAAFF`、无多余描边、单层柔和阴影、拒廉价渐变/模板感
   （彩虹边只许用在代操作预览小窗，机主指定）。小人物是完整
   立体形象、真动画帧 24fps、**始终收在药丸轮廓内不探出**
   （探出/平面裁脸/静态晃动都被机主打回过）。
7. **画面只在提问时发一张**：不持续截屏、不持续上传；停止看屏
   即丢弃帧。语音/文字同理，只发机主主动提交的内容。
8. **代操作默认关 + 确认才动**：开关默认 OFF，关着时拒绝一切
   动作；打字或语音说「操控后台帮我完成…」触发，先出确认卡
   逐条写明计划（最多 5 步、无自动循环），机主点「执行」才逐个
   执行；操作时左上角彩虹边小窗实时预览 + 红色「停止 agent」
   即时中止；小窗可拖动、拖到左右边缘收成边条、点边条展开。
   每步执行前复查开关 + 黑名单。
9. **密码与付款红线**：密码框永不打字；支付密码、验证码永远
   机主自己输；付款永远机主自己指纹/PIN 确认，Agent 不代付。
10. **诚实架构**：代操作是无障碍操作**当前前台屏幕**，不是后台
    隔离虚拟显示（那需要 Shizuku，机主此前决定不装）。不许在
    界面/文档里宣称「后台操控」已隔离；小窗是实时预览+日志。
11. **Key 与签名永不进仓库**：API Key、signing.keystore、任何
    密码都不许提交。仓库版 `build.sh` 已脱敏，密码走环境变量
    `KS_PASS`。
12. **闪退看门狗保留**：药丸/椭圆被系统摘掉自动挂回、位置钳制
    屏内、窗口操作异常自愈（v3.2 三根因修复，不许删）。

## 构建

前置：`tools/jdk`（JDK 17）+ `tools/sdk`（platforms;android-34 +
build-tools;34.0.0）放在项目根目录（不进仓库，自己下载 Android
SDK command-line tools 组装）；`res/drawable-nodpi/` 下 6 张 PNG
（见下节补齐）。

```bash
export KS_PASS=<你的 keystore 密码>
./build.sh        # 产物 build/shuaige-floating-assistant-vX.Y.apk
./selfcheck.sh    # 82 项不变量，必须全 PASS
```

改版本号：`build.sh` 里 `--version-code/--version-name` 与
`version.json` 同步递增，versionCode 只增不减。

**签名警告**：官方发布用机主原始签名密钥（不在仓库）。自己新建
keystore 构建的 APK 签名不同，**不能覆盖升级**官方安装（需先
卸载，且会丢 Key/权限），也不能走应用内更新（Updater 校验签名
证书摘要，不一致自动取消）。要发布正式更新，必须用原始密钥签名
——找机主/原维护方，不要自作主张换签名。

**精灵图 PNG 不在仓库**（推送通道只支持 UTF-8 文本，二进制推不
上去）：`res/drawable-nodpi/` 需要 `avatar_full.png` +
`sprite_idle/waking/working/making/milestone.png`（24fps 精灵表，
10 列、帧 128×160）。补齐方法二选一：
(a) 下载本仓库 `shuaige-floating-assistant.apk.b64`，base64 解码
成 APK 后解压，取 `res/drawable-nodpi/` 里的同名 PNG；
(b) 有原始绿幕动画视频时跑 `make_sprites.py` 重新生成（源路径
在脚本顶部，改成自己的）。

## 发布新版（应用内更新）

机主已装 v3.6+，之后每版走应用内更新，不再手动发安装包：

1. 改代码 → `./selfcheck.sh` 全 PASS → 递增 versionCode/Name。
2. 用原始签名密钥 `./build.sh` 构建，记下 APK 的 SHA-256。
3. 生成 base64 文本包：`base64 -w 76 app.apk > shuaige-floating-assistant.apk.b64`
4. 更新仓库根目录三件套：`version.json`（versionCode /
   versionName / apkUrl 指向 .b64 / sha256）、
   `shuaige-floating-assistant.apk.b64`、`RELEASE-vX.Y.md`
   （写清改了什么）；`README.md` 版本历史同步加一行。
5. 推送后验证：raw `version.json` 可达且版本号正确；下载
   `.b64` 解码后 SHA-256 与 APK 一致。两项都过才算发布成功。
6. 通知机主在 App 设置页点「检查更新」。系统安装弹窗最后一步
   永远机主亲手点。

## 验收标准

- `./selfcheck.sh` 82 项全 PASS（新增功能要新增对应不变量检查，
  修好的 bug 必须变成一条检查，防回归）。
- 交付四查：准确性、完整性、可执行性、用户体验；未真机验证的
  必须明说，不许宣称「已修好/很丝滑」——真机证据才算数，
  预览模拟不算（本项目多次栽在这里）。
- 形态类改动先给机主看方案图/预览再动手（他选了设计 C）；
  他说「保持之前的就行」就只改他指的那一处，其他一律不动。
- 做事标准：MVP 优先删多余功能；提速、少代码、最重要不破坏；
  任务后清理中间产物（成片/素材/复现脚本保留）。
- 涉及账号、花钱、启用代操作、发布公开内容：先问机主，不自作
  主张。机主说「先不整/不用管/算了」就是关闭，不催不重试。

## 已知限制

- 代操作坐标命中率依赖模型看图，未真机验证；ColorOS 可能杀
  无障碍服务，需自启动/后台运行白名单。
- 固定 41% 锚点假设键盘高度与机主当前输入法一致；换输入法
  可能有间隙或轻微重叠，调 `BAR_BOTTOM_FRACTION` 一个数字即可。
- 看屏每次会话要机主亲手点系统授权（Android 机制，绕不过）。
- 锁屏弹窗/离线送达不保证；新消息必须走网络。
