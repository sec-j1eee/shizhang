#!/usr/bin/env node
/**
 * 发布一个版本到 R2。
 *
 *   node scripts/publish.mjs --apk ../dist/xx.apk --version 0.6.4 [--notes "说明"] [--notes-file notes.md]
 *
 * 做的事：
 *   1. 算 APK 的 sha256 和大小
 *   2. 传到 R2：apk/shizhang-<version>.apk
 *   3. 生成 latest.json 并覆盖上传
 *
 * 依赖本机已登录 wrangler（npx wrangler login），或环境变量 CLOUDFLARE_API_TOKEN。
 *
 * 注意：这里用 stdio:'inherit' 而不是捕获输出——某些受限环境里
 * child_process 用管道会直接 EPERM。
 */

import { spawnSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { readFileSync, writeFileSync, mkdtempSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, basename } from 'node:path'

const BUCKET = 'shizhang-releases'

function parseArgs(argv) {
  const out = {}
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i]
    if (a.startsWith('--')) {
      const key = a.slice(2)
      const val = argv[i + 1] && !argv[i + 1].startsWith('--') ? argv[++i] : 'true'
      out[key] = val
    }
  }
  return out
}

function fail(msg) {
  console.error(`\n✗ ${msg}\n`)
  process.exit(1)
}

const args = parseArgs(process.argv.slice(2))
if (!args.apk) fail('缺少 --apk（APK 路径）')
if (!args.version) fail('缺少 --version（例如 0.6.4）')

const version = String(args.version).replace(/^v/i, '')
const tag = `v${version}`
const apkPath = args.apk
const apkName = `shizhang-v${version}.apk`
const key = `apk/${apkName}`

let apk
try {
  apk = readFileSync(apkPath)
} catch (e) {
  fail(`读不到 APK：${apkPath}`)
}
const sha256 = createHash('sha256').update(apk).digest('hex')
const size = apk.length

console.log(`\n准备发布 ${tag}`)
console.log(`  APK    ${basename(apkPath)}`)
console.log(`  大小   ${(size / 1024 / 1024).toFixed(2)} MB`)
console.log(`  sha256 ${sha256}`)

/** 调 wrangler，输出直接继承到当前终端 */
function wrangler(argsArr) {
  const isWin = process.platform === 'win32'
  const res = spawnSync(isWin ? 'npx.cmd' : 'npx', ['wrangler', ...argsArr], {
    stdio: 'inherit',
    shell: isWin
  })
  if (res.status !== 0) fail(`wrangler ${argsArr[0]} ${argsArr[1] || ''} 失败`)
}

console.log(`\n→ 上传 APK 到 R2（${BUCKET}/${key}）`)
wrangler([
  'r2', 'object', 'put', `${BUCKET}/${key}`,
  '--file', apkPath,
  '--content-type', 'application/vnd.android.package-archive',
  '--cache-control', 'public, max-age=31536000, immutable',
  '--remote'
])

const manifest = {
  version,
  tag,
  publishedAt: new Date().toISOString(),
  notes: args['notes-file'] ? readFileSync(args['notes-file'], 'utf8').trim() : (args.notes || ''),
  apk: {
    name: apkName,
    size,
    sha256,
    // 下载地址：部署后把 base 换成你的域名（或 workers.dev 子域）
    url: `${process.env.UPDATE_BASE_URL || 'https://shizhang-updates.<your-subdomain>.workers.dev'}/download/${key}`
  }
}

const dir = mkdtempSync(join(tmpdir(), 'shizhang-'))
const manifestPath = join(dir, 'latest.json')
writeFileSync(manifestPath, JSON.stringify(manifest, null, 2) + '\n', 'utf8')

console.log('\n→ 上传 latest.json')
wrangler([
  'r2', 'object', 'put', `${BUCKET}/latest.json`,
  '--file', manifestPath,
  '--content-type', 'application/json; charset=utf-8',
  '--cache-control', 'public, max-age=60',
  '--remote'
])

console.log(`\n✓ 发布完成 ${tag}`)
console.log(`  清单地址 ${manifest.apk.url.replace('/download/', '/').replace(key, 'latest.json')}`)
console.log(`  下载地址 ${manifest.apk.url}\n`)
