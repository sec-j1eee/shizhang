# 更新分发（Cloudflare Workers + R2）

把 APK 放在 Cloudflare 的 R2 上，用这个 Worker 对外提供更新清单和下载。
比 GitHub Releases 更适合国内：走 Cloudflare 边缘节点，清单只有几百字节。

```
GET /                下载页
GET /latest.json     更新清单（App 读这个）
GET /download/<key>  APK（支持 Range，可断点续传）
GET /health          存活探针
```

---

## 部署（大约 10 分钟）

### 1. 装依赖并登录

```bash
cd server
npm install
npx wrangler login          # 浏览器里点一下授权
```

没有域名也没关系，`workers.dev` 的子域是免费的。

### 2. 建 R2 桶

```bash
npx wrangler r2 bucket create shizhang-releases
```

桶名要跟 `wrangler.jsonc` 里的 `bucket_name` 一致。

> R2 需要先在控制台开通（会要求绑定支付方式，但有免费额度：10 GB 存储 + 100 万次写入/月，
> 出口流量不计费）。只放 APK 的话基本用不完。

### 3. 部署 Worker

```bash
npx wrangler deploy
```

部署完会打印一个地址，类似：

```
https://shizhang-updates.your-subdomain.workers.dev
```

### 4. 发布第一个版本

```bash
node scripts/publish.mjs --apk ../dist/拾账-0.7.0-debug.apk --version 0.7.0 --notes "第一次用自建源"
```

脚本会算 sha256、上传 APK、再覆盖 `latest.json`。

如果你有自己的域名，发布时把下载地址前缀传进去：

```bash
# PowerShell
$env:UPDATE_BASE_URL="https://updates.example.com"
node scripts/publish.mjs --apk ../dist/xxx.apk --version 0.7.0
```

### 5. 让 App 用上这个源

「我的 → 关于 → 自建更新源」填上 Worker 地址（`https://shizhang-updates.xxx.workers.dev`），保存。

之后 App 会**优先**读这个源的清单；拉不到才回落到 GitHub Releases。
想切回去点「用 GitHub」即可。

---

## 本地调试

不用真部署也能验证：

```bash
npx wrangler dev

# 另开一个终端，往本地 R2 塞个对象
npx wrangler r2 object put shizhang-releases/apk/test.apk --file ./test.apk --local
curl http://127.0.0.1:8787/health
```

真机连电脑调试时，用 `adb reverse` 把手机的端口映射到电脑，不用折腾局域网 IP：

```bash
adb reverse tcp:8787 tcp:8787
# App 里更新源填 http://127.0.0.1:8787
```

> debug 包已经放开明文 HTTP（`app/src/debug/AndroidManifest.xml`），正式包不允许，
> 所以线上源必须是 https。

---

## 自定义域名（可选）

在 Cloudflare 控制台给 Worker 加一条路由即可，比如 `updates.example.com/*`。
比 `workers.dev` 稳一些，也好看。

---

## 为什么不用 GitHub Releases 直接发

实测同一台手机、同一时刻：

| 源 | 速度 |
|---|---|
| GitHub 直连 | 600 KB/s ~ 3.4 MB/s（波动大） |
| `ghfast.top` | 201 KB/s |
| `gh-proxy.com` | 连接失败 |

反代是第三方服务，随时会挂。放 R2 + Worker 是自己可控的：
边缘缓存、断点续传、清单格式都由自己定，还能顺手做下载页。

---

## 目录

```
server/
├── wrangler.jsonc         Worker 配置（R2 绑定在这里）
├── src/index.js           Worker：清单 / 下载 / 下载页
├── scripts/publish.mjs    发版脚本
└── package.json
```
