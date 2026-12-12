# 拾账

手机上的记账 App。核心是把一个月的预算拆成「今天能花多少」，
每天没花完的钱自动攒进娱乐池——想买点什么，就花攒下来的那部分。

Kotlin + Jetpack Compose，数据全部存在本机，不联网（除了你自己配置的 AI 接口）。

<p>
<img src="screenshots/today.png" width="24%" />
<img src="screenshots/ledger.png" width="24%" />
<img src="screenshots/categories.png" width="24%" />
<img src="screenshots/ai-settings.png" width="24%" />
</p>

> 截图为深色主题，数据来自内置示例（不是真实账目）。

---

## 它解决什么问题

大部分记账 App 是**事后统计**：告诉你上个月花了多少，但改不了你今天的决定。

拾账把月度约束翻译成一个每天看得见的数字：

```
月预算 ¥3800，12 月 31 天  →  每天 ¥122.58
今天花了 ¥34               →  省下 ¥88.58，进娱乐池
昨天超了 ¥83               →  今天的额度变成 ¥122.58 - ¥83 = ¥39.58
```

于是每天只要回答一个问题：**今天还剩多少能花。**

娱乐池里的钱是**省出来的**，从里面买电影票、买游戏不占日额度，花着不心虚——
前提是你前几天真的没乱花。

---

## 四个标签

| 标签 | 干什么 |
|---|---|
| **今天** | 今日可用额度（环形图）、娱乐池、本月进度、今天的花销 |
| **账本** | 按月看流水，点一笔记账可改分类、记住商家、删除 |
| **AI 记账** | 说一句话或发账单照片就记账，确认后入账 |
| **我的** | 多级设置：预算 / AI / 数据 / 关于 |

「今天」和「账本」两页右下角有一个 **＋** 悬浮按钮——**手动记一笔**。
AI 会抽错、账单只能按月导，临时开销（现金、别人代付）得能自己敲进去。

<p>
<img src="screenshots/add-entry.png" width="46%" />
</p>

---

## 导入账单

支持 `.csv` / `.txt` / `.xlsx` / `.zip`（未加密），GBK 编码、`¥`、千分位、
文件头的说明文字都会自动处理。**重复导入不会重复记账。**

### 微信

我 → 服务 → 钱包 → 账单 → 右上角「⋯」→ **下载账单** → 用途选「**用于个人对账**」→
时间范围选自定义（最长一年）→ 验证后微信里收到 `.xlsx` 文件 → 导入。

### 支付宝

我的 → 账单 → 右上角「⋯」→ **开具交易流水证明** → 用途选「**用于个人对账**」→
填邮箱 → 收到**加密 ZIP**。

> ⚠️ 这个 ZIP 有密码，手机端解不了（Android 自带 zip 不支持解密）。
> 请在电脑上解压，把里面的 csv / xlsx 单独导进来。

---

## AI 设置

「我的 → AI 设置」里，服务商是内置好的，选一个、贴个 Key 就能用：

| 服务商 | Base URL | 模型 | 看图 |
|---|---|---|---|
| DeepSeek 官方 | `https://api.deepseek.com` | `deepseek-flash`（V4.1-Flash）/ `deepseek-v4-pro` | flash ✅ / pro ❌ |
| Agnes AI | `https://apihub.agnes-ai.com/v1` | `agnes-3.0-flash` | ✅ |
| OpenCode Go 订阅 | `https://opencode.ai/inference/go/openai/v1` | `deepseek-v4.1-flash` / `deepseek-v4-pro` | flash ✅ / pro ❌ |
| 自定义 | 自己填 | 自己填 | 看模型 |

> ⚠️ **别再用 `deepseek-chat` / `deepseek-reasoner`**。这两个是 V3/R1 时代的老名字，
> 官方已在 2026-07-24 停用（见[更新日志 2026-04-24](https://api-docs.deepseek.com/zh-cn/updates/)）。
> 现在填这两个会直接报模型不存在。

选好服务商会自动填 Base URL 和模型名；「测试连接」会在设置页里直接告诉你通不通。
Base URL 填不填 `/v1` 都能识别——认服务商时会做归一化，不会因为少了后缀就显示成没配置。

API Key 只存在本机 SharedPreferences（明文，和其他 App 一样；root 或调试备份能看到）。

### 照片记账

点输入框左边的图片按钮，**一次可选多张（最多 5 张）**，模型会从图里读出
**金额、商家、日期**再填成待确认的记账草稿。一张图里有好几笔（比如微信聊天记录里连着几条付款）
会一起识别成多条记录。

- 图片先压到长边 1280、JPEG 80，既省流量也省钱，账单上的字照样看得清
- 会自动按 EXIF 把照片转正（手机拍的经常存的是「躺着的像素 + 角度标记」）
- 只有最后一条消息会带图：历史图片对理解当前这句没帮助，只会把请求撑爆
- **只有带「可看图」标记的模型才行**。选了纯文本模型时，界面会直接拦下来并提示换模型

### 思考强度

| 档位 | 说明 |
|---|---|
| **关闭（默认）** | 不跑推理链，响应最快最便宜，日常记账够用 |
| 低 | 轻微思考，稳定性略高 |
| 高 | 官方默认值，分析类问题更准，记账会慢几秒 |
| 最高 | 慢且贵，只适合复杂统计追问 |

> ⚠️ DeepSeek 的思考模式**默认是开的、强度默认 high**（[官方文档](https://api-docs.deepseek.com/zh-cn/guides/thinking_mode/)）。
> 不显式关掉的话，每记一笔账都在跑最重的推理——又慢又贵，而记账只是从一句话里抽字段。
> App 默认发 `{"thinking":{"type":"disabled"}}`。Agnes 那条不确定参数长什么样，所以不传，避免 400。

### 对话

说的话尽量直接：「午饭 35」「昨天打车 18 块」「这个月花了多少」。
AI 返回结构化数据，**点「确认入账」才真的写进账本**——它是草稿，不是自动执行。

上下文做得比较实：

- **对话落盘**，被系统杀后台再回来还在，不会「聊着聊着把前面忘了」
- 系统提示里带**最近 30 笔入账**（一张账单图动辄识别出十几笔，给 6 条不够用）
- **回放模型的原始输出**：assistant 那一条送回去的是它当时吐的那段 JSON，不是洗干净的
  「记好了」。如果只回放人话，模型看着历史里全是纯文本，几轮之后就开始模仿，慢慢不吐
  records 了——表现就是「嘴上说记了、手上不给记录」
- 只发一条 system 消息（有些兼容实现只认第一条，发两条会被忽略）
- 保留最近 16 轮
- 支持 JSON 模式的服务商（DeepSeek / OpenCode Go）额外加 `response_format: json_object`
- 万一还是只回话不给记录：客户端会**自动补一次纠正请求**（判据是「带数字或带图」）

### 入账：永远是手动确认

AI 的回复**只是草稿**。每条带记录的气泡下面有一个「确认入账 N 笔」的按钮，
**一次点击把整批写进账本**——十笔也是一次，不用逐笔点。确认之后变成「✓ 已入账」。

没有「自动入账」开关，也不打算加：模型认错金额的概率不低，
账本被悄悄写脏比多点一次麻烦得多。

另外，AI **不在后台运行**。只有你在对话里发消息（文字或图片）时才会调用接口，
App 不会自己定时去问、也不会监听通知后偷偷记账。

---

## 我的（多级设置）

```
我的
├── 预算设置   月预算、结余模式、转入比例、各种上限
├── AI 设置    服务商 / 模型 / Base URL / Key / 测试连接 / 思考强度
├── 分类管理   自定义分类、关键词、池子归属
├── 数据管理   导入账单、移除示例、导出 CSV、清空
└── 关于       版本、账单从哪导出、数据存哪
```

一级页每项都能看到当前状态（比如「月预算 ¥3,800 · 结余进娱乐池」），不用点进去猜。

![我的](screenshots/more.png)
二级页按返回键回上一层，不会直接退出 App。

---

## 分类是怎么定的

分三层，优先级从高到低：

```
① 用户规则       「记住这个商家」沉淀下来的词 → 分类
② 关键词库       内置 16 个 + 你自定义的，按命中词长度打分，最长的赢
③ 兜底           支出→其他，收入→收入
```

两条硬规则优先于以上：内容含「退款 / 退货」→ 退款；交易类型含「转账 / 还款 / 余额宝」→ 转账还款。

**分类不只是标签，它决定这笔钱从哪个池子扣：**

| 池子 | 影响 |
|---|---|
| 日常池 | 吃今天的额度 |
| 娱乐池 | 花攒下来的娱乐金 |
| 固定支出 | 单独统计，不占日额度 |
| 不计入 | 转账 / 还款 / 退款，完全不算 |
| 收入 | 进账 |

### 自定义分类

「我的 → 分类管理」可以：

- **新增**：起名（最多 8 字）、选池子、填自动识别关键词（可选，逗号分隔）
- **删除**：会提示这个分类已被多少笔用过（删了不影响历史记录，只是不能再选）
- 查看内置清单（内置的不可删）

关键词参与自动归类：导入账单或 AI 记账时命中就归到该分类。

**排序按命中词长度取胜者**，所以自定义短词不会抢过内置长词——
比如给「宠物」配关键词「猫粮」，遇到「盒马鲜生的猫粮」仍归「生鲜买菜」。
要强制覆盖就用「记住这个商家」，那一层优先级最高。

### 选分类的界面

选择器按池子分组，每组带颜色点和说明（「从今天的额度里扣」/「从攒下的娱乐金里扣」），
选之前就知道它会吃掉哪个额度。

![分类选择器](screenshots/add-entry.png)

---

## 应用内更新

装过一次之后就不用再手动找包了：

- 打开 App 时静默查一次 GitHub Releases 的 `latest`
- 有新版弹窗显示**版本号 + 更新说明 + 体积**，你决定要不要更新
- 点「下载并安装」→ 下载 APK → 拉起系统安装器 → 覆盖安装
- 点「稍后」会记住这个版本，不再反复打扰
- 「我的 → 关于」里有**启动时自动检查更新**开关，关掉就只保留手动「检查更新」

**更新永远不会自动安装**——必须你在弹窗里点「下载并安装」。账目数据也不会丢，
因为签名一致才能覆盖升级（换了签名系统会直接拒绝）。

首次更新时系统会要一次「安装未知应用」权限，允许之后就不用再给了。

### 下载源怎么选

国内直连 GitHub 时快时慢，所以下载前会**并发探测各源速度**（只拉 256KB），挑最快的下载，
首选失败再按序重试其他源。下载框里会显示当前来源。

手机实测（同一网络同一时刻）：

| 源 | 速度 |
|---|---|
| GitHub 直连 | 600 KB/s ~ 3.4 MB/s |
| `ghfast.top` | 201 KB/s |
| `gh-proxy.com` | 连接失败 |

结论：**反代不一定更快，还可能挂**。让网络自己回答，比在代码里写死顺序靠谱。

### 换成自己的分发（可选）

`server/` 里有一个 **Cloudflare Worker + R2** 的更新分发，部署后「我的 → 关于 → 自建更新源」
填上地址即可，之后优先用自己的源、拉不到自动回落 GitHub。见 [server/README.md](server/README.md)。

用一个自建源的好处：清单只有几百字节、下载走边缘节点、支持 Range，还能顺带做下载页。

> 注意：自建源不套 GitHub 反代——它本身就在边缘，套一层只会更慢甚至 404。

### 发版流程

```bash
# 1. 改 app/build.gradle.kts 里的 versionCode 和 versionName
# 2. 打包
./gradlew assembleDebug

# 3. 在 GitHub 建 release，tag 必须是 vX.Y.Z（App 靠它比版本）
#    并把 apk 作为资产传上去，文件名以 .apk 结尾
```

App 只认「最新且未标为 prerelease」的那个 release，所以草稿和预发布不会打扰用户。

---

## 编译

需要 **JDK 17** + **Android SDK**（platform 35、build-tools 35）。不需要 NDK。

### 命令行

```bash
./gradlew assembleDebug      # Windows: gradlew.bat assembleDebug
```

或者直接双击 `build.bat`。

产物：`app/build/outputs/apk/debug/app-debug.apk`（包名带 `.debug` 后缀，体积大一些）

首次运行会下载 Gradle 发行版（wrapper 里配的是腾讯云镜像，国内比较快）和依赖。

### 出正式包

```bash
./gradlew assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`（约 10 MB，包名 `com.lai.shizhang`）

**签名密钥不在仓库里**。Gradle 会去读 `../shizhang-signing/keystore.properties`：

```properties
storeFile=shizhang-release.keystore
storePassword=******
keyAlias=shizhang
keyPassword=******
```

没有这个目录也能编译，只是打出来的是**未签名**的 release 包（装不上，需要自己 `apksigner` 签一下）。

自己维护时生成一套：

```bash
keytool -genkeypair -v -keystore shizhang-release.keystore -alias shizhang \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=YourName, O=You, C=CN"
```

> 密钥丢了 = 以后无法给已安装的用户发更新（系统会拒绝签名不一致的包），**务必备份**。

### Android Studio

直接 `File → Open` 这个目录即可，SDK 路径由 IDE 自动生成 `local.properties`。

### 如果构建机的用户目录不可写

某些受限环境（沙箱、只读用户目录）里 Gradle 会因为解压原生库失败而报
`Failed to load native library`。把缓存指到可写目录并关掉原生服务：

```bash
export GRADLE_USER_HOME=/path/to/writable/gradle-home
export GRADLE_OPTS=-Dorg.gradle.native=false
```

Kotlin 编译守护进程也会有同样的问题，此时在 `gradle.properties` 里加：

```properties
kotlin.compiler.execution.strategy=in-process
```

---

## 关于签名

仓库里的 `keystore/debug.keystore` 是**调试签名密钥**（密码 `android`，别名 `androiddebugkey`），
公开没有风险——它只用于 `assembleDebug`。

放它的原因：默认的 `~/.android/debug.keystore` 在受限环境里不可写；
放进仓库还能保证不同机器打出来的包签名一致，可以直接覆盖安装。

**正式包用的是另一套密钥**（`../shizhang-signing/`，不在仓库里），见上面「出正式包」。
两者互不相干：调试密钥泄露不影响正式包的安全性。

---

## 安装

从 [Releases](https://github.com/sec-j1eee/shizhang/releases/latest) 下最新的
`shizhang-x.y.z.apk`，传到手机点开安装（需要允许「安装未知来源应用」）。

或者手机连上电脑后：

```bash
adb install -r shizhang-1.0.0.apk
```

> 正式包名 `com.lai.shizhang`；调试包是 `com.lai.shizhang.debug`，两者可以共存但**数据不互通**。
> 想从调试版搬到正式版：调试版「我的 → 数据 → 导出 CSV」，再在正式版里导入同一份文件。

---

## 技术选择

| 选择 | 为什么 |
|---|---|
| **SQLiteOpenHelper 而不是 Room** | 这个规模用不上注解处理器，少一个 KSP 依赖，构建快、出错好定位 |
| **纯 XmlPullParser 读 xlsx** | POI 会往 APK 里塞十几 MB；xlsx 本质就是 zip + xml |
| **预算结果不落库** | 永远从流水实时算，改分类/改预算后账不可能对不上 |
| **bottom sheet 改分类** | 分类是高频操作，弹窗比跳页快 |

### 目录

```
app/src/main/java/com/lai/shizhang/
├── MainActivity.kt        四个标签 + 导入导出 + AI 会话
├── core/
│   ├── Budget.kt          双池预算引擎（核心）
│   ├── Categorize.kt      关键词分类 + 桶映射
│   ├── BillParser.kt      csv / zip / 编码 / 表头识别
│   ├── XlsxReader.kt      纯框架 xlsx 读取
│   ├── AiClient.kt        OpenAI 兼容客户端
│   └── Demo.kt            示例数据
├── data/
│   ├── Models.kt
│   └── Store.kt           SQLite + 预聚合 + 配置
└── ui/
    ├── Theme.kt           暖纸色调（跟「拾记」同一套）
    ├── Components.kt      卡片、环、进度条
    ├── TodayScreen.kt
    ├── LedgerScreen.kt
    ├── ChatScreen.kt
    └── MoreScreen.kt
```

---

## 验证情况

在 **小米 25113PN0EC（Android 16 / HyperOS，1220×2656 @520dpi）** 上实测：

| 项目 | 结果 |
|---|---|
| 安装 / 启动 | ✅ 不闪退，四页均正常渲染 |
| 预算引擎（日额度切分、超支结转、娱乐池累积） | ✅ 设备端自测覆盖 |
| 账单解析（GBK CSV、×、¥、千分位、不计收支） | ✅ 同上 |
| **xlsx 解析**（android.util.Xml + 序列号转日期） | ✅ 同上 |
| 分类规则（含用户规则、自定义分类） | ✅ 同上 |
| 深色主题配色 | ✅ 已修（原来池子的浅色底在暗色下刺眼） |

**v0.5.0 已在设备上跑过**：自定义分类、分组选择器、手动记账都正常；
设备端自测 65 项全过。

```bash
adb shell am start -n com.lai.shizhang.debug/com.lai.shizhang.MainActivity --ez selfTest true
adb logcat -s SHIZHANG_TEST
```

覆盖内容：预算引擎边界、GBK/xlsx 解析、分类规则、自定义分类（关键词命中、桶归属、
分隔符解析、内置长词优先）、服务商预设与「可看图」标记、baseUrl 归一化反查、
多模态消息体（content 必须是数组、多图要有多个 image_url 段、图片必须是 base64 data URL、
无图时必须仍是字符串、system 只能有一条）。

**还没验证到的**：

- **需要手指点的流程**——开发机的 MIUI 禁止 `adb shell input tap`
  （要单独开「USB调试(安全设置)」），所以选文件、点分类、进二级设置页这些没有自动化覆盖，
  只做了人工点击确认
- **支付宝加密 zip**——手机端解不了，见「已知限制」
- **多渠道机型**——只在小米 Android 16 上跑过

---

## 已知限制

- **支付宝导出的 zip 有密码，手机端解不了**（Android 自带 zip 不支持解密）。要在电脑解压后再导入。
- **没有通知监听 / 自动抓取。** 现在只有「导入账单」和「AI 说一句」两条路。
  真要做实时记账得接 `NotificationListenerService`（Android 15+ 还需要 adb 授一次
  `RECEIVE_SENSITIVE_NOTIFICATIONS`），以及国产 ROM 的保活引导。
- **按自然月算**，没有多账户、没有信用卡账单日。
- **老数据只能靠导入账单迁移。**
- 只测了 **Android 16 / 小米**，minSdk 26 但更低的版本没验证。

---

## 路线图

- [ ] 通知监听（准实时自动记账）
- [ ] 周期账单识别（房租、会员自动续费），提前从日额度里预留
- [ ] 年度视图 / 多月趋势
- [ ] Beancount 导出
- [ ] 多账户与信用卡
