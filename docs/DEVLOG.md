> 注：本日志为逐版开发记录。文中早期「绝不推源码」是当时的决定；2026-12-22 机主决定公开源码交接，现行规则以根目录 AGENTS.md 为准（签名密钥与 API Key 仍永不进仓库）。

# 帅哥悬浮助手 v3.7（第二阶段代操作：默认关 + 确认卡 + 彩虹小窗）

- 用户 2026-12-22 批准加代操作（点按/输入）但说「先别着急操作」，
  并细化形态：不用按钮，打字或语音说「现在你给我操控后台帮我
  完成…」触发；左上角可视化小窗（彩虹边、红色停止 agent 按钮）
  看着它操作；小窗可拖动，拖到左右边缘收成小边条，点边条展开。
- 实现：ControlService（自写 AccessibilityService，无库）tap/
  swipe/type/wait/back/home，坐标千分比；Prefs.controlOn 默认
  false；模型仅在开关开时带计划规则，回复 JSON 计划（最多 5 步）
  -> 悬浮确认卡逐条中文 -> 点「执行」才逐个执行，取消中止；
  每步复查开关+黑名单前台，敏感 App 中止+隐藏；密码框拒绝打字；
  无自动循环。小窗：彩虹渐变边、最新帧缩略图约 1fps 刷新、当前
  步状态、红色停止；拖动+边缘吸附收边条+点按展开。
- 诚实架构：无障碍操作前台屏幕，不是后台隔离虚拟显示（需
  Shizuku，用户此前决定不装）；小窗是实时预览+日志。设置/README
  均写明。ColorOS 无障碍可能被杀，需自启动/后台白名单，未真机验。
- selfcheck I6/I7 更新、I23 新增，82 项全过。versionCode 28，
  同签名。经 GitHub b64 更新路线发布。

# 帅哥悬浮助手 v3.6（base64 自动更新）

- 用户 2026-12-22 选「做 v3.6，以后自动更新」：GitHub 推送通道
  只支持 UTF-8 文本，APK 二进制推不上去（v3.5 仓库 APK 404）。
  v3.6 起仓库发布 shuaige-floating-assistant.apk.b64（base64
  文本，76 字符换行），App 流式下载边下边解码，安装前校验
  包名 + 签名证书 + version.json 里的 sha256，不过自动取消。
  version.json 的 apkUrl 指向 .b64。selfcheck I22 新增，71 项
  全过。versionCode 27，同签名。v3.6 是最后一次手动安装。
- 以后每版发布流程：构建 APK -> 生成 .apk.b64（base64 76 换行）
  -> 更新 update-repo/version.json（versionCode/versionName/
  apkUrl=.b64/sha256）+ README 版本历史 + RELEASE-vX.Y.md
  -> github push-files 推 update-repo -> 验证 raw version.json
  与 .b64 可达、解码 sha 与 APK 一致 -> 用户 App 内点检查更新。
  绝不推源码/签名密钥/Key。
- 其余 v3.5 不变（41% 锚点、effort high、设计 C、安全黑名单）。

# 帅哥悬浮助手 v3.5（应用内 GitHub 更新）

- 用户 2026-12-22 同意公开 GitHub 更新。设置页新增「更新」区：
  当前版本显示 + 检查更新 + 下载并安装新版。Updater 读公开仓库
  raw version.json 比对 versionCode，点按才下载 APK（进度显示），
  自写 ApkProvider（无 AndroidX）+ REQUEST_INSTALL_PACKAGES，
  未授权时引导开「安装未知应用」；同签名升级保留 Key/权限。
  标题版本号改动态读取（旧 v2.4 写死已修）。
- 发布方式（重要）：GitHub MCP create_repository 返回 403
  Resource not accessible by integration，且 MCP 无建 Release/
  传资产工具；故不用 Releases，改仓库根目录 version.json +
  shuaige-floating-assistant.apk，raw 直链下载。待发布文件在
  update-repo/（README 全文、RELEASE-v3.5.md、version.json、APK）。
  仓库需用户本人创建公开仓 shuaige-floating-assistant 并在 Muse
  GitHub App 里勾选授权，之后用 push_files 推 update-repo 三件套。
  以后每版：改 version.json 的 versionCode/versionName + 换 APK
  推送即可，用户 App 内点检查更新。绝不推源码/签名密钥/Key。
- 其余 v3.4 不变（41% 锚点、effort high、设计 C）。selfcheck
  I21 新增、I7 主机/权限更新，68 项全过。versionCode 26。

# 帅哥悬浮助手 v3.4（思考强度高 + 固定锚点 + 只加一个聊天框 + 设计 C）

- 思考强度（v3.4，用户 2026-12-22：思考强度换成高就行）：模型
  不变 deepseek-flash（V4.1-Flash-1214），请求显式带官方字段
  reasoning_effort="high" + thinking={type:"enabled"}（查
  api-docs.deepseek.com 确认字段名；high 本也是 API 默认，显式
  写死防止服务端默认变化时悄悄降档）。其余与 v3.3 完全一致：
  41% 固定锚点椭圆（定位代码未动）、小药丸、清理按钮、24fps、
  云朵回复、安全黑名单、看门狗。selfcheck 新增 I20 两项，
  64 项全过。versionCode 25，同包名同签名覆盖安装，Key/权限
  保留。未真机验证：覆盖安装后提问，回复应照常（高思考可能
  稍慢、耗额度略多）。

# 帅哥悬浮助手 v3.3（固定锚点根治打字框被键盘盖 + 只加一个聊天框 + 设计 C + 小药丸 + 真动画）

- 固定锚点（v3.3，用户 2026-12-22 15:24 两张真机截图实锤：图1
  椭圆沉在屏幕底部压着 Dock、没键盘；图2 键盘升起后椭圆完全
  被键盘盖住消失，药丸显示「打字中」）。根因：ColorOS 不向悬浮
  窗派发可用 IME insets（或动画中间值把椭圆拖到 y≈0），一切靠
  insets 定位的方案（v2.9-v3.2）都会把椭圆留在键盘后面。修：
  insets 定位代码整段删除（监听器/positionBarAboveIme/估高兜底/
  ime 字段，OverlayService 2469→2445 行，删的比加的多）；椭圆
  固定锚点——底边距 = 屏高 41%（BAR_BOTTOM_FRACTION），键盘顶
  约在距底 39%（截图 61% 处），44dp 椭圆稳稳停在键盘正上方，
  任何信号都拖不走；看门狗每 tick 复位锚点。点药丸开椭圆+键盘，
  再点药丸关；键盘下滑后椭圆停留锚点、点椭圆重开键盘；返回/
  发送照旧收起。坐标验算（selfcheck I19）：H=2400 椭圆
  1295..1416px、键盘顶 1464px、间隙 48px；H=1600 椭圆
  823..944px、键盘顶 976px、间隙 32px；椭圆底 ≤59% 屏高、
  顶 ≥0。打字中药丸宽 112dp 上限不变（不压状态图标）。
  其余与 v3.2 一致（设计 C、只一个聊天椭圆、清理按钮、24fps、
  云朵回复、安全黑名单、看门狗）。selfcheck 新增 I19 五项、
  I16/I17/I18 更新为固定锚点，62 项全过。versionCode 24，同包名
  同签名覆盖安装。预览 preview_v33.py 按截图比例：键盘占底部
  39%，椭圆固定键盘上方逐字打字可见。未真机验证：覆盖安装后
  点药丸，椭圆应停在键盘正上方打字可见；若键盘高度与截图不同
  （换输入法/分屏），锚点可能与键盘有间隙或轻微重叠，反馈再调
  百分比——这是固定锚点的已知取舍，换来的是永不被盖。

# 帅哥悬浮助手 v3.2（闪退消失修复 + 只加一个聊天框 + 设计 C + 小药丸 + 真动画）

- 闪了一下就没了（v3.2，用户 2026-12-22 15:20 真机报告）：根因
  三条——①键盘 IME insets 在 ColorOS 上开键盘时 visible→hidden
  抖动，旧代码一见 hidden 就删输入椭圆；②黑名单取「10 秒内最后
  一个前台事件」，离开银行 App 后仍误判隐藏药丸，事件过期后
  fg==null 又被跳过，药丸永远不回来；③每次重启都拆掉重加药丸
  窗口、addView 无兜底，竞态/异常即闪退消失。修：insets 只定位
  永不删框（键盘收起椭圆停留原位，点输入框重开键盘）；黑名单
  按前台/后台事件回放判定真前台，fg 清空必恢复，输入法包名不
  改变隐藏状态；重启不拆活窗口；全部窗口操作 safeAdd/safeRemove/
  safeUpdate 异常自愈；药丸/椭圆看门狗（800ms 巡检 + 开框 700ms）
  发现被摘掉自动挂回、透明度复位；椭圆 y 钳制屏内；键盘打开
  失败 500ms 后重试一次。其余与 v3.1 完全一致（设计 C、只一个
  聊天椭圆、小药丸、清理按钮、24fps、云朵回复、安全黑名单）。
  selfcheck 新增 I18 六项，59 项全过。versionCode 23，同包名同
  签名覆盖安装。预览 preview_v32.py：点药丸→椭圆停留打字 3 秒+
  （自检计时）→发送→云朵回复。未真机验证：需用户覆盖安装后
  点药丸确认椭圆停留不消失、进出支付宝药丸隐藏后能回来。

# 帅哥悬浮助手 v3.1（只加一个聊天框 + 设计 C 流体云同款 + 小药丸 + 清理记录 + 真动画）

- 只加一个聊天框（v3.1，用户澄清「只加一个聊天框，其他的保持
  不变」，并选设计 C 流体云同款）：打字时只有一条 44dp 细长椭圆
  紧贴键盘上方 6dp，椭圆内只有输入框（白字 16sp）+ 语音 + 发送；
  v3.0 的「···」菜单与看屏/播报/上下文/设置/关闭 chips 全部删除
  （死代码一并删，OverlayService 2438→2375 行）。其余与 v3.0 完全
  一致：小药丸、上下文清理按钮、24fps 精灵、云朵回复卡、安全
  黑名单、返回键、打字可见（IME insets + 36% 估高兜底）。
- 设计 C 统一：药丸/椭圆/回复卡共用深炭灰 #262830（GLASS），
  椭圆圆角约 19dp、无描边、单层柔和阴影；发送为蓝色圆钮
  #5AAAFF，语音为无圆底的素图标，提示字柔和蓝灰。
  selfcheck I17 更新为无菜单 + 设计 C 检查，52 项全过。
  versionCode 22，同包名同签名覆盖安装。预览 preview_v31.py：
  ~/workspace/your_files/shuaige-floating-v3.1-preview.mp4（干净椭圆
  贴键盘打字，C 样式）。未真机验证：椭圆与真键盘 6dp 贴合间距
  需真机确认。

# 帅哥悬浮助手 v3.0（细长椭圆输入框 + 小药丸 + 清理记录 + 真动画）

- 细长椭圆输入（v3.0，用户 2026-12-22 15:06 批 v2.9 输入框太大
  遮眼，要一个紧贴键盘的长长小椭圆框、审美高一点）：打字时只剩
  一条 44dp 高细长椭圆（左右 12dp 边距、全圆角、深色玻璃+发丝
  描边、单层柔和阴影），紧贴键盘上方 6dp（真实 IME insets 精确
  定位，ColorOS 不派发时 36% 屏高估高兜底，v2.9 可见性不回退）；
  椭圆内只有输入框（白字 16sp、光标/提示可见）+「···」+ 语音 +
  发送。看屏/播报/上下文/设置/关闭收进「···」按需菜单（椭圆上方
  弹出，默认隐藏、收条自动复位），不再常驻 chips 行遮屏。
  selfcheck 新增 I17、I16 更新为 44dp，51 项全过。versionCode 21，
  同包名同签名覆盖安装。预览 preview_v30.py：
  ~/workspace/your_files/shuaige-floating-v3.0-preview.mp4（椭圆贴
  键盘打字→···菜单弹出→收起）。未真机验证：椭圆与真键盘 6dp
  贴合间距需真机确认。

# 帅哥悬浮助手 v2.9（打字可见修复 + v2.8 小药丸 + 清理记录 + 真动画）

- 打字可见（v2.9，用户 2026-12-22 15:03 报告「打字输入的时候看不到
  自己输入的内容」）：根因输入条靠 IME insets 定位（y=imeH），ColorOS
  可能不向悬浮窗派发 IME insets，条停在 y=0 被键盘盖住、盲打；
  ADJUST_RESIZE 还与手动定位打架。修：softInputMode 改
  ADJUST_NOTHING 自行定位；开条先按键盘估高（屏高 36%）置于键盘
  上方（y=估高+8dp，永不 y=0），真实 insets 到达再精确校正
  （positionBarAboveIme: y=imeH+8dp）；输入字白字 16sp、框高 ≥48dp
  不裁切、提示字提亮。selfcheck 新增 I16，48 项全过。
  versionCode 20，同包名同签名覆盖安装。预览 preview_v29.py：
  ~/workspace/your_files/shuaige-floating-v2.9-preview.mp4（键盘上方
  输入条逐字打出「你好帅哥」）。未真机验证：估高与真键盘的贴合
  间距需真机确认（insets 正常时自动精确）。

# 帅哥悬浮助手 v2.8（流体云小药丸适配状态栏 + 清理聊天记录 + 真动画小人 + 收缩药丸 + 贴键盘输入条 + 小云朵回复卡 + 看屏 + 语音/打字聊）

- 小药丸适配状态栏（v2.8，用户真机截图批 v2.7 168×48dp 药丸贴顶
  “好大啊 好不适配”，要他第二张图系统流体云那种小药丸）：视觉药丸
  168×48→112×32dp（约屏宽 28-31%、状态栏一行高），顶边距 0→4dp
  留小间隙、底边 y=36dp 与时间/电量同一行，不再压图标；小人
  40→26dp 完整收在药丸内（上下各 3dp，applyBounds 居中），字号
  15→13sp、声波 36×22→24×16dp、圆点/留白/圆角同步收细。触摸窗
  112×64dp：视觉下方 28dp 透明延伸，y=32~64dp 在状态栏拦截区外
  收点按/长按（v1.8/v1.9 教训不变）。展开 morph 指标插值不变，
  面板从小药丸长出、缩回小药丸；云朵卡/气泡 y 公式自动跟随
  （卡 34、气泡 46）。其余 v2.7/v2.6 定版全部不动。selfcheck 新增
  I15 尺寸不变量，44 项全过。versionCode 19，同包名同签名覆盖安装。
  预览 preview_v28.py：~/workspace/your_files/shuaige-floating-v2.8-preview.mp4
  （整屏宽比例：小药丸嵌状态栏中间→点开长成面板→缩回）。未真机
  验证：真机适配感与点按落点需用户确认。
- 药丸贴最顶部（v2.7，用户截图批 v2.6 药丸悬在状态栏下方压住图标，
  要最顶部；其余全部定版不动）：窗口 y 32→0、视觉药丸 visualTop 8→0，
  48dp 药丸顶边贴屏幕顶边、与状态栏同一层（像流体云）；加
  FLAG_LAYOUT_NO_LIMITS + cutout SHORT_EDGES 防 ColorOS 把窗口内缩到
  状态栏下方。点按（v1.8/v1.9 教训：状态栏区触摸被 SystemUI 截走）：
  触摸窗仍 168×64dp，视觉药丸下方留 16dp 透明触摸延伸，窗口下半
  （y=32~64dp，含药丸下部 16dp）在拦截区之外接收点按/长按，普通
  OnClick/OnLongClick 不变。云朵卡/问题气泡位置由药丸公式自动上移
  （卡 y=46、气泡 y=58），形态不变。未真机验证：贴顶效果与点按落点
  需真机确认（若点药丸上半无反应、点下半有效，属状态栏拦截）。
- 清理聊天记录（v2.7，用户新增）：展开面板（📌全部）右上角
  「🧹 清理」小按钮（与现有 chip 同风格，收缩药丸里不出现、不抢
  药丸点按）。两步确认防误触：点一下变「确认清空？」（强调色），
  3 秒内再点才清，超时/收起面板自动恢复，不弹对话框。只清本窗口
  聊天记录显示 + 发给模型的上下文历史（内存列表+本机保存副本），
  清完回「还没有对话记录」干净状态；设置、API Key、黑名单、播报
  开关一律不动。selfcheck 新增 I14，40 项全过。versionCode 18，
  同包名同签名覆盖安装。预览 preview_v27.py：
  ~/workspace/your_files/shuaige-floating-v2.7-preview.mp4（贴顶药丸+
  面板清理按钮/确认/清空后）。

# 帅哥悬浮助手 v2.5（真动画小人 + 收缩药丸 + 贴键盘输入条 + 小云朵回复卡 + 看屏 + 语音/打字聊）

- 真动画小人（v2.5，用户批 v2.4 静态图变换"好死板好僵硬、审美还是不够"）：
  不再用静态 PNG 靠 transform 摇晃，改用帅哥本人真实动画头像视频
  （~/workspace/avatars/avatar-1797135260231641991-2-*-rgba.webm 绿幕源）
  经 make_sprites.py 抠像、去绿边、统一裁切、量化成五组精灵表
  （idle 待命呼吸眨眼 / working 戴耳机敲电脑=思考·听 / waking 挥手=点按 /
  making 抱光球=说话 / milestone 举星星=回复出现），每组 60 帧 12fps，
  SpriteAvatar 帧序列播放、状态切换 160ms 交叉淡化，息屏/敏感 App 暂停。
  小人完整收在 48dp 药丸内不探出，回复卡头像同步真动画；药丸阴影收为
  单层柔和（elevation 18→10），字距微调。APK 1.3MB。
  预览 preview_v25.py 用真实抽帧合成：~/workspace/your_files/shuaige-floating-v2.5-preview.mp4。

# 帅哥悬浮助手 v2.4（完整立体形象 + 收缩药丸 + 贴键盘输入条 + 小云朵回复卡 + 看屏 + 语音/打字聊）

用户 2026-12-20 的设计（v1.5 按其视频更正）：帅哥收缩在手机顶部状态栏的小药丸里（像 ColorOS 流体云），点一下向下展开；授权后能看到他的操作画面；
语音或打字聊天，帅哥结合当前画面理解并指导下一步；支付密码/银行卡类 App 里
悬浮助手完全失效，确保安全。V1 **只看不操作**：没有无障碍、没有自动点击/输入、
没有 Shizuku、没有 Root。

## 功能

- 完整立体形象（v2.4 审美整合）：用帅哥本人的完整 3D 毛绒形象（贝雷帽/围巾/酒红毛衣/
  驼色大衣，全身带手脚，源图 `~/workspace/avatars/avatar-1797135260231641991-2-alpha.webp`，
  去白边+抗锯齿缩到 384×454 单素材 `avatar_full.png`），不再是平面圆形裁切脸。
  v2.3 小人探出药丸上方被用户批突兀/怪；v2.4 小人约 40dp 高完整收在 48dp 视觉药丸内
  （64dp 触摸窗居中，上下各留 4dp，左侧 16dp 内边距，脚下柔和接触阴影，裁切保持开启
  永不探出轮廓），与「帅哥」字和状态点平衡留白；回复卡头像同样收在卡头内不重叠。
  整身动画幅度收小：待命呼吸浮动±1dp+轻眨眼+左右摇摆（rotationY 透视），点药丸小幅
  压扁弹跳，打字探头点头，听语音凑近，思考歪头，说话蹦跳。只用 transform，
  进敏感 App/息屏自动暂停。
- 顶部小药丸（v2.8：视觉 112×32dp 嵌在状态栏正中间、顶距 4dp 与时间/电量同一行，触摸窗 112×64dp 含下方 28dp 透明触摸延伸，26dp 小人+「帅哥」，看屏时绿点，听/说时声波、思考时圆点）。展开面板右上角有「🧹 清理」按钮（两步确认，只清聊天记录/上下文）。
  **打字和回复时药丸都保持收缩，不再展开大卡遮屏**（用户 2026-12-21 三张照片定的 v2.0 体验）：
  点一下药丸直接弹出键盘，slim 输入条贴在键盘上方（输入+语音+发送+看屏/播报/📌上下文/设置/关闭），
  药丸显示「打字中」；返回收键盘+输入条，药丸还在。长按药丸直接语音。
  发送后键盘+输入条收起，问题小气泡在药丸下短暂出现，药丸思考圆点；
  回复时药丸下先冒一两个小云朵气泡，衔接长出回复卡（头像+帅哥+刚刚、追问/📌全部/收起），
  文字流体逐段浮现，约 8 秒倒计时条走完反向缩回（卡→小云朵→药丸，触摸/滚动/播报时暂停），
  上滑/收起/点药丸/返回立即反向缩回，追问回到贴键盘输入条。
  点 📌全部、输入条 📌上下文或回复卡头部，展开全部聊天上下文大卡
  （你右、帅哥左带头像，底部可继续输入；本机保留最近 20 轮）。
- 看屏：MediaProjection，每次会话都要用户亲手点系统授权；前台服务通知常驻显示
  「帅哥正在看屏」并带停止按钮。只在内存保留最新一帧（缩到约 720px 宽），
  **仅在用户提问时**把当前帧 JPEG（质量 70）随问题发送，不持续上传。
- 大脑：直连 `https://api.deepseek.com/chat/completions`，模型 `deepseek-flash`，
  图片以 `image_url` data URI 附带（已于 2026-12-20 实测可用）。系统提示词设定
  帅哥人设、只指导不代操作、绝不索要支付密码/验证码。保留最近几轮纯文本历史。
- API Key：用户在 App 设置页粘贴**单独的** DeepSeek Key，用 AndroidKeyStore
  AES-GCM 加密存本机私有 prefs；不进聊天、不写日志、不上传其他地方。
- 安全黑名单：通过使用情况访问（UsageStatsManager）轮询前台 App。默认拦截支付宝、
  云闪付、主要银行、密码管理器（包名清单见 `Prefs.DEFAULT_BLOCKLIST`，可在设置页编辑），
  包名含 bank/wallet/password/alipay/unionpay 等字眼也自动拦截。进入被拦 App 时：
  顶部药丸/聊天卡完全隐藏、看屏会话立即停止、帧丢弃、播报停止；离开后顶部药丸回来，
  但看屏**不会自动恢复**，必须用户重新点「开始看屏」并授权。

## 权限（仅这些）

INTERNET、SYSTEM_ALERT_WINDOW（悬浮窗）、RECORD_AUDIO（语音输入）、
FOREGROUND_SERVICE + FOREGROUND_SERVICE_MEDIA_PROJECTION、POST_NOTIFICATIONS、
PACKAGE_USAGE_STATS（使用情况访问，识别敏感 App）。无无障碍服务。

代码中唯一外部主机：`api.deepseek.com`。无遥测、无分析 SDK、明文流量关闭。

## 构建

纯 Java + Android 框架 API，无 Gradle/AndroidX。需要 JDK 17 与 Android SDK
（platforms;android-34、build-tools;34.0.0）放在 `tools/` 下，然后：

```bash
./build.sh
```

流程：aapt2 编译/链接 → javac（-source/-target 8，bootclasspath android.jar）→
d8 → zipalign → apksigner（本地自签名 keystore，首次自动生成）。
minSdk 29，target/compileSdk 34。成品 `build/shuaige-floating-assistant-v3.1.apk`。

## 手机安装与测试清单（OPPO Reno14 Pro / ColorOS）

1. 安装 APK（允许未知来源安装这一次）。
2. 打开「帅哥悬浮助手」，按设置页逐个开：悬浮窗、麦克风+通知、使用情况访问
   （找到本 App 打开允许）；耗电管理选允许后台运行/不优化，允许自启动。
3. 在 DeepSeek 平台单独建一个 Key（设额度上限），只粘贴进 App 设置页并加密保存，
   不要发到任何聊天。
4. 点「启动顶部药丸」（会先停旧悬浮再全新启动），确认小药丸嵌在状态栏正中间、与时间/电量同一行且不压图标（全身小人完整收在 112×32dp 药丸里+帅哥，不探出），点它（下半部/下方透明区）应弹出键盘+贴键盘输入条，药丸保持收缩；长按语音。展开 📌全部 面板，右上角「🧹 清理」点一下变「确认清空？」，再点清空记录、设置/Key 不受影响。
5. 点顶部药丸弹出键盘输入条，点「👁 看屏」，在系统弹窗里授权；确认状态变「看屏中」、
   通知栏有「帅哥正在看屏」。
6. 打开任意普通 App（如美团/浏览器），输入条打字问「这页该点哪」：问题气泡短暂出现→
   思考药丸→回答悬浮卡掉下，约 9 秒自动缩回；试追问、收起、上滑、历史。长按药丸试语音。
7. 点「停止看屏」，确认状态变「未看屏」、通知消失；再提问应提示未看屏。
8. 重新开始看屏后打开支付宝或银行 App：顶部药丸应消失、看屏停止；切回桌面后
   顶部药丸回来，但看屏不自动恢复。
9. 输入条「关闭」应移除顶部药丸；设置页「停止全部」同样有效。

## 已知限制

- 未在真机/模拟器验证（构建机无设备），ColorOS 后台策略、语音识别引擎可用性、
  使用情况访问的授权路径都需真机测试确认。
- 每次看屏会话都要重新系统授权（Android 机制，无法绕过，也不该绕过）。
- 没开使用情况访问时黑名单识别失效（看屏本身仍可手动停止）。
- 语音识别依赖手机系统服务；不可用时面板会提示改打字。
- 回复质量取决于 deepseek-flash 看图能力；截图已缩图压缩，细小文字可能看不清。
- 大脑是带帅哥人设与简短历史的 DeepSeek 分身，不是聊天窗口本体实时在看。

## 不变量（Invariants）— 每个修好的 bug 都变成一条检查

1. **小药丸适配状态栏且点按永远展开**：点顶部药丸必下拉弹出输入条，长按必语音，永不无反应。真机诊断确认（v1.8）：设置页「测试展开」能打开、点药丸没反应 → 展开逻辑正常，触摸没送达窗口。v2.7 贴顶 168×48dp 被用户批太大不适配；v2.8 视觉 112×32dp、顶距 4dp 嵌状态栏行（NO_LIMITS+cutout 模式），触摸窗 112×64dp、下方 28dp 透明延伸，y=32~64dp 在拦截区外收触摸，普通 OnClick/OnLongClick 监听，子 View 不可点，启动先停旧悬浮。真机待验适配感与点按落点。
2. **返回键永不被药丸吞**：药丸窗 NOT_FOCUSABLE，返回归底下 App；展开卡返回收卡，打字返回先收键盘。
3. **敏感 App 永远隐藏+停看屏**：银行/支付/密码 App 前台时悬浮窗瞬间移除、看屏停止、帧丢弃；离开不自动恢复看屏。
4. **画面仅提问时发送**：最新一帧只随问题发一次，不持续上传；DeepSeek 只有一个调用点。
5. **回答卡永远可收缩**：约 8 秒自动缩回药丸；上滑/收起/返回/点药丸手动立即缩回。
6. **无代操作能力**：无无障碍、无 Shizuku、无手势注入，只看不点。
7. **主机与权限冻结**：唯一外部主机 api.deepseek.com，权限清单不变，无遥测。
8. **完整立体形象不回退平面**（v2.3，用户批 v2.2 做工粗糙/平面裁切脸）：单一全身素材
   `avatar_full.png` FIT_CENTER 全身小人+接触阴影，无 circleAvatar 圆形裁切、
   无 crossfadeAvatar、无 avatar2、旧 idle/work/orb 素材不进 APK；
   图标/设置/回复卡/上下文同用全身形象。
9. **小人永不探出药丸轮廓**（v2.4，用户批 v2.3 探出突兀/怪）：v2.8 视觉药丸
   112×32dp 在 64dp 触摸窗内（顶距 4dp），26dp 小人完整在内（上下各 3dp），
   展开面板小人仍 40dp；裁切保持开启（无 setClipChildren(false)），动画幅度
   收小不裁切。妄想感原则：提速、减代码、不破坏任何东西——每个修好的 bug
   （点按死、返回被吞、卡片遮屏、平面头像、探出突兀、药丸太大不适配）
   都变成 selfcheck 属性检查（44 项），交付前全过才发。

10. **清理只清记录**（v2.7）：展开面板右上角清理按钮两步确认（3 秒），只清聊天显示+上下文历史，不动设置/Key/黑名单/播报；收缩药丸里按钮不存在、不抢点按。

代码级自检：`./selfcheck.sh`（逐条 grep 验证 flags/触摸窗尺寸/无无障碍/主机/权限/调用点，失败退出码非 0）。真机清单见上「手机安装与测试清单」，每版回归：点药丸展开、长按语音、返回键、开支付宝消失、回答自动/手动收缩、📌全部上下文。

## Changelog
- v2.5 (2026-12-22): user said v2.4 character 死板/僵硬、审美不够 — root cause static PNG + transform wiggle. Replaced with REAL animated avatar: sprite sheets extracted from 帅哥's own animated avatar videos (green-screen key + despill + union-bbox crop + quantize, make_sprites.py kept), 5 states x 60 frames @12fps (idle/working/waking/making/milestone), SpriteAvatar frame player with 160ms crossfade, state-mapped (tap=waking wave, think/listen=working laptop, speaking=making bubble, reply=milestone star), reply-card avatar animated too, pauses screen-off/blocked. Deleted fake blink-squash/rotation wiggle code (applyAvatarFrame now sprite tick + whisper bob). Pill aesthetic: single soft shadow elevation 18->10 (card 18->12), label 15sp + letter-spacing, character wholly inside pill unchanged. Invariant I13 added, selfcheck 34 PASS. versionCode 16, same signing cert as v2.4, APK 1.3MB. Preview from real frames: ~/workspace/your_files/shuaige-floating-v2.5-preview.mp4 (preview_v25.py), frames checked idle/waking/working/milestone+card.
- v2.4 (2026-12-22): user said v2.3 full-body character protruding above pill looks 突兀/怪, questioned aesthetic. Redesign integrated: visual pill 48dp centered in 168x64 touch window (y=32 unchanged, visualTop 14->8), character 50->40dp wholly INSIDE pill (4dp clearance top/bottom, 16dp left padding, label 14sp, status dot centered right), clipping re-enabled (deleted all setClipChildren(false)/setClipToPadding(false)), contact shadow smaller, reply-card avatar 34x40 inside 48dp header with 16dp card padding, whole-body animation amplitudes halved (bob ±1dp, pop jump 1dp/6% stretch) so nothing clips. Invariant I12 added (never outside pill silhouette), selfcheck 34 PASS. versionCode 15, same signing cert as v2.3, APK 101KB. PIL preview: ~/workspace/your_files/shuaige-floating-v2.4-preview.mp4 (preview_v24.py), frames checked idle+card: no protrusion/clipping/halo.
- v2.3 (2026-12-21): user said v2.2 3D craftsmanship rough, avatar must not be flat/cropped face — use 帅哥's own complete立体形象. Full-body 3D plush character (source ~/workspace/avatars/avatar-1797135260231641991-2-alpha.webp, white-fringe decontaminated, LANCZOS downscale 384x454, quantized single asset avatar_full.png 43KB) stands on pill ~50dp tall: feet at pill bottom, head/beret protruding above pill (visual pill lowered 14dp in same 168x64 touch window y=32), soft contact shadow, clipChildren off so head not clipped; reply card/context/settings/icon also full-body. Whole-body animation (feet-pivot squash-jump, breathing hop, gentle blink squash, lean/nod/tilt/bounce, rotationY sway). Less code/assets: deleted circleAvatar crop, crossfadeAvatar, avatar2, ring; old idle/work/orb removed from APK. Java 3041->3030 lines, avatar assets 137KB->43KB, APK 189KB->101KB. Invariants I11 added, selfcheck 31 PASS. versionCode 14, same signing key. PIL preview: ~/workspace/your_files/shuaige-floating-v2.3-preview.mp4 (preview_v23.py), frames checked no clipping/halo.
- v2.2 (2026-12-21): user asked avatar 3D, more立体. New 3D clay-render avatar (beret/scarf/burgundy/camel, source kept in assets3d/, face-centered crop 256x256 PNG replacing avatar_idle/work/orb; old 2D backed up assets3d/old-2d/, not in APK). Pseudo-3D motion: rotationX/rotationY perspective tilt per state (idle sway ±6deg, thinking tilt-up -14deg, listening lean -12deg, speaking wiggle ±10deg, typing lean), cameraDistance 220dp, elevation soft shadow, brighter highlight ring, avatar enlarged 26->30dp in pill (tap target/pill unchanged), blink squash gentler (0.28->0.12) for 3D face. Combined with v2.1 bob/bounce. Invariants I10 added, selfcheck 26 PASS. versionCode 13, same signing key, APK 189KB. PIL preview: ~/workspace/your_files/shuaige-floating-v2.2-preview.mp4 (preview_v22.py).
- v2.1 (2026-12-21): user asked the little character avatar inside the pill/island to be more nimble/lively （灵巧、灵动）. Code-driven avatar animation, transform-only (translation/rotation/scale on avatarWrap + reply-card avatar, no layout thrash, pill size/tap target unchanged): idle breathing bob ±1.5dp/2.4s + blink squash every ~3-5s + head-tilt sway ±3deg; tap pill squash-and-stretch bounce; typing (input bar open) peek/lean + nodding; listening eager lean + quicker bob loosely synced to waveform level; thinking look-up tilt + slow sway with dots; speaking/reply-reveal happy bounce + tilt wiggle; answer appears little jump/pop. Single state-driven frame loop, interruptible (state read each frame, pop overlays), pauses on blocked app/hidden (stopAnimations) and screen-off (BroadcastReceiver), resumes on screen-on. Invariants I9 added, selfcheck must PASS. versionCode 12, same signing key. PIL simulation preview (zoomed pill): ~/workspace/your_files/shuaige-floating-v2.1-preview.mp4 (script preview_v21.py).
- v2.0 (2026-12-21): user device feedback with 3 photos (tap works in v1.9; expanded input card too occluding). New UX: pill stays CONTRACTED while typing and replying. Tap pill -> keyboard pops immediately with slim input bar attached just above keyboard (IME insets tracked; BACK dismisses keyboard+bar, pill remains; pill label 打字中）. Send -> keyboard/bar dismiss, tiny question bubble under pill, thinking pill. Reply -> small cloud bubbles （小云朵， ~14/22dp) pop under pill connecting into reply card that grows fluidly from second bubble (780ms spring, text reveal), auto ~8s reverse shrink card->bubbles->pill; swipe-up/收起/tap-pill/BACK immediate reverse; 追问 back to input bar; 📌全部 full-context big card unchanged (explicit open only). Architecture: pill container PILL/HISTORY only; bar/card/question are separate overlay windows, all hidden instantly on blocked app. Tap reliability v1.9 kept (y=32, 168x64, plain click). Invariants I8 added, selfcheck 21 PASS. versionCode 11, same signing key. PIL preview: ~/workspace/your_files/shuaige-floating-v2.0-preview.mp4 (script preview_v20.py).
- v1.9 (2026-12-21): decisive tap fix. Device diagnostic confirmed: settings 测试展开 opened the dropdown, tapping pill did nothing -> expand logic works, touch never reached pill window/listener in status-bar zone (v1.8 transparent extension insufficient on ColorOS). Fix: contracted pill moved DOWN to y=32dp just below status bar (still top-contracted, centered), touch window 168x64dp, visual 168x40dp, dropdown card morphs downward from y=76dp. Simplified tap: plain OnClickListener on container+header -> expandFromPill, OnLongClickListener -> voice; removed custom PillTouch tap/long/morphing-guard logic (CardTouch only press feedback + answer swipe, returns false). Children non-clickable in pill mode. MainActivity start/test paths stop old overlay first then fresh-start after 350ms; OverlayService onStartCommand re-adds fresh window on restart. Invariants/selfcheck updated (y>=32, 168x64, click listeners, no PillTouch/NO_LIMITS). versionCode 10, same signing key.
- v1.8 (2026-12-21): HOTFIX pill untappable. Root cause: pill window was 104×34dp at y=6dp, entirely inside status-bar zone where ColorOS SystemUI intercepts touches; also taps during morph were ignored (`morphing` guard) and slow taps >600ms did nothing. Fix: touch window 124×56dp (visual pill 38dp + transparent extension below status bar, custom FluidBg draws only visual height, shadow outline follows visual shape), press feedback on ACTION_DOWN, long-press via 500ms timer (move cancels), tap expands regardless of hold duration, tap mid-animation cancels+recovers then expands, children non-clickable, settings page 测试展开 diagnostic button (ACTION_EXPAND). Added invariants list + selfcheck.sh. versionCode 9, same signing key.
- v1.1 (2026-12-20): UI redesign per user feedback (v1 panel too occluding). Edge avatar bubble (52dp, draggable, edge-snap, status dot) → tap summons top-center dark-glass island with animated 帅哥 avatar (idle/working/orb state stills from ~/workspace/avatars/.frames, breathing/bob/ring pulse, waveform for listening/speaking, bouncing dots for thinking, shake on error) + compact chat panel under island (92% width, reply area, pill input + round mic/send, slim chip toolbar). Setup screen dark theme + avatar header. Functionality/safety/permissions unchanged; versionCode 2, same signing key, installs over v1 keeping key/permissions.
- v1.0 (2026-12-20): first release, white panel UI.
- v1.2 (2026-12-20): user praised v1.1 island (Dynamic-Island-like) + chat-on-top + tap-input keyboard; requested Settings button on top; reported BACK button/gesture dead while overlay open. Root cause: overlay windows lacked FLAG_NOT_FOCUSABLE, so island/panel (and bubble) held key focus and swallowed BACK with no handler. Fix: bubble/island NOT_FOCUSABLE|NOT_TOUCH_MODAL wrap-content; root focusable only while chat panel open (BACK collapses panel; typing BACK hides keyboard via IME + insets listener exits typing); bubble edge inset 10dp + system gesture exclusion limited to bubble rect. Added ⚙设置 chip in panel toolbar (collapses, opens settings). versionCode 3, same signing key, permissions unchanged.
- v1.3 (2026-12-20): Dynamic-Island smoothness per user screen recording. Bubble→island is a real window-bounds morph (~420ms spring easeOutBack, slight overshoot, avatar shared-element, text/waveform stagger in after 40%); island→panel height/width/alpha spring expand (~340ms) with staggered reply/input/toolbar, smooth reverse collapse; collapse morphs back to bubble edge spot; island widens while listening/speaking; avatar/state-text crossfades, waveform amplitude smoothing, sine thinking dots; press-scale micro-interactions, spring snap-to-edge. Blocked-app hide cancels all animations instantly. v1.2 focus/BACK behavior, safety, permissions unchanged. versionCode 4, same signing key.
- v1.4 (2026-12-20): user tested v1.3 on device over Douyin, verdict “没变化啊，好死板，和我视频给你展示的效果一点也不一样” — island was a wide empty oval, chat panel a separate block below with a gap, 关闭 chip clipped. Root flaw: separate shapes/windows. Refactor: ONE overlay window + ONE rounded container morphing BUBBLE 56dp circle -> ISLAND 240x64 pill -> EXPANDED 92% x 254dp card; header (avatar+name/status+waveform) inside the shape in all states, chat content staggers inside same shape, no gap ever. Single ValueAnimator drives window bounds + corner radius + padding/header height + child alphas, spring overshoot, interruptible (tap mid-flight reverses from current bounds), blocked app instant-hide cancels. Toolbar chips weighted so all five fully visible. Tap bubble morphs straight to expanded through island shape; tap header toggles island<->expanded; 收起 returns to bubble; BACK expanded->island, typing BACK hides keyboard first; bubble/island NOT_FOCUSABLE. Safety/capture/DeepSeek/key/permissions unchanged. versionCode 5, same signing key. PIL simulation preview: ~/workspace/your_files/shuaige-floating-v1.4-preview.mp4.
- v1.5 (2026-12-20): user correction “不对，我想要的是收缩在手机顶部，你好好看发你的视频” — his video is ColorOS 流体云: collapsed state is a tiny pill integrated into the status bar at top-center, tap expands downward into a card, collapse shrinks back INTO the status-bar pill. v1.4 edge-bubble home state was wrong. Redesign resting states to PILL <-> EXPANDED only: contracted pill ~104x34dp at y=6dp (FLAG_LAYOUT_IN_SCREEN|FLAG_LAYOUT_NO_LIMITS, mini 24dp avatar + 帅哥 label, green dot when watching, waveform listening/speaking widening to ~140dp, dots thinking ~128dp; no drag, no edge bubble, no big island below status bar) morph-expands downward (single container, spring, stagger) to 92% x 300dp chat card; 收起/BACK/header-tap shrink back into the top pill; 关闭 stops overlay. Pill NOT_FOCUSABLE (BACK untouched), expanded BACK collapses to pill, typing BACK hides keyboard first. Blocklist instant-hide+stop capture, MediaProjection, DeepSeek, encrypted key, voice/TTS, permissions unchanged. versionCode 6, same signing key. PIL simulation preview (status-bar context): ~/workspace/your_files/shuaige-floating-v1.5-preview.mp4 (script preview_v15.py).
- v1.6 (2026-12-21): user praised v1.5 top pill, new idea with ColorOS reminder-card screenshot: no persistent chat box; Q&A as transient 流体云 floating cards with strong floating feel. Tap pill -> slim floating input bar (input+mic+send+看屏/播报/历史/设置/关闭 chips, 14dp side margins, shadow, gap below status bar); long-press pill -> voice directly (pill waveform). Submit -> question bubble ~1.25s -> thinking pill; answer drops as floating card (28dp radius, dark glass, elevation shadow, avatar+帅哥+刚刚, scrollable reply max ~52% screen, 追问/收起), auto-dismiss ~9s pausing while touched/scrolling/TTS speaking, swipe-up/收起/BACK shrink into pill, 追问 morphs to input bar. History chip opens scrollable Q&A card, last 20 turns persisted in private prefs. Single-container morph throughout; pill NOT_FOCUSABLE, typing BACK hides keyboard, card BACK dismisses, outside touches pass through. Blocklist instant-hide+stop capture (cards dismissed), MediaProjection frame-on-ask, DeepSeek, encrypted key, permissions unchanged. versionCode 7, same signing key. PIL simulation preview: ~/workspace/your_files/shuaige-floating-v1.6-preview.mp4 (script preview_v16.py).
- v1.7 (2026-12-21): user chose answer-as-流体云-card form, wants it smoother/more fluid; auto-shrink after a while, manual shrink immediate; tap top/pinned button to expand full chat context. Answer card morphs from pill ~520ms spring, reply text fluid chunk-reveal ~350-900ms with alpha/slide while card height fits full text; ~8s countdown progress bar at card bottom then shrink morph ~420ms into pill, pause on touch/scroll/TTS (remaining time preserved); swipe-up/收起/BACK shrink immediately interrupting reveal/countdown/morph. 📌全部 chip in answer actions + 📌上下文 chip in input toolbar + tapping answer header morph-expand to full context: scrollable bubbles (user right accent, 帅哥 left with avatar), latest at bottom, input row to continue, 收起/BACK to pill. Input bar/question bubble/thinking pill/long-press voice, blocklist instant-hide, back/focus, MediaProjection, DeepSeek, key, permissions unchanged. versionCode 8, same signing key. PIL simulation preview: ~/workspace/your_files/shuaige-floating-v1.7-preview.mp4 (script preview_v17.py).

## v2.6 (2026-12-22) 24fps silky
- User: 追求完美, smoother than v2.5 12fps. Sprites re-extracted at
  24fps (120 frames/state, make_sprites.py FPS=24, numpy-vectorized
  keying), playback inter-frame blend on vsync ValueAnimator, sheet
  crossfade kept. APK 2.1MB.
- Fixed v2.5 flaw: working/thinking gray desktop edge keyed + crop
  capped above desk (y<=432).
- selfcheck I13 updated to 24fps; 35 invariants PASS.
- v2.7 (2026-12-22): user screenshot: v2.6 pill hung below status bar over icons, wants very top; everything else 定版不动. Pill flush top: PILL_Y 32->0, PILL_VISUAL_TOP 8->0, +FLAG_LAYOUT_NO_LIMITS +cutout SHORT_EDGES; touch window unchanged 168x64 (48 visual + 16 transparent extension below, lower half y=32..64 below status-bar interception receives tap/long-press, plain listeners kept). Cloud card/question Y auto-follow pill formulas (46/58). Plus clear-history: 🧹清理 chip top-right of expanded 📌全部 panel only (absent in pill), two-step confirm (tap -> 确认清空？ 3s -> tap clears), wipes displayed bubbles + model context history (memory+saved), settings/API key/blocklist/TTS untouched. Invariant I14 added, selfcheck 40 PASS. versionCode 18, same signing cert, APK 2.1MB. Preview preview_v27.py: ~/workspace/your_files/shuaige-floating-v2.7-preview.mp4. NOT device-verified: top flush + tap landing point need on-device check.
- v2.8 (2026-12-22): user device screenshots: v2.7 pill "好大啊 好不适配",
  wants his 2nd photo (system 流体云 mini pill in status-bar row, ~28%
  width, one row tall, small top gap). Visual pill 168x48 -> 112x32dp,
  top gap 0 -> 4dp (bottom y=36dp, same row as time/battery), character
  40 -> 26dp wholly inside (3dp clearance, applyBounds centers), label
  15 -> 13sp, wave 36x22 -> 24x16dp, dots/dot/padding/radius scaled.
  Touch window 112x64dp (28dp transparent extension below visual,
  y=32..64 below status-bar interception receives tap/long-press).
  Morph metrics interpolate as before: panel grows out of mini pill,
  shrinks back into it; cloud card/question Y auto-follow (34/46).
  Everything else v2.7/v2.6 frozen. Invariant I15 added (visual size
  cap, status-row position, touch > visual), selfcheck 44 PASS.
  versionCode 19, same signing cert, APK 2.1MB. Preview preview_v28.py
  (full-width proportion): ~/workspace/your_files/shuaige-floating-v2.8-preview.mp4.
  NOT device-verified: on-device fit + tap landing need user check.

- v3.8 (2026-12-22): 代操作实修。机主反馈后台操作敷衍；反重力
  (Antigravity) 完成根因分析+交接包后额度耗尽，改动滞留机主电脑，
  帅哥按交接规格在云端重新实现：realMetrics 坐标对齐、380ms+强制
  新帧、FRAME_LOCK、desc/more/max_tokens1200、extractSayIfJson、
  type 点选聚焦+重试+密码变体、MiniPreviewView 编号落点、
  dodgeMiniIfBlocking、药丸区守卫、触发词扩充、自适应步间等待。
  selfcheck I24 新增 8 项，90 项全 PASS；原始签名构建
  versionCode 29，APK SHA-256 1e2cb5236de8dda36add8a3f14ae519963998653015c1c84ce1257ef752be005。
  代码/自检已验证，OPPO Reno14 Pro 真机待验。
