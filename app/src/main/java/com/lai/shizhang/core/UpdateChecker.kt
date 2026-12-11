package com.lai.shizhang.core

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 应用内更新。
 *
 * 这个 App 是侧载安装的，没有 Google Play 的 in-app update 可用，
 * 所以拿 GitHub Releases 当更新源：查 latest release，比版本号，
 * 有新版就下载 APK 再拉起系统安装器。
 *
 * 注意两点：
 * 1. 匿名调 GitHub API 限流 60 次/小时（按 IP），所以只在启动时查一次，
 *    手动检查另算。查不到就当没有更新，静默失败，不能打扰用户。
 * 2. 下载来的 APK 必须和已安装的签名一致才能覆盖安装。本项目用仓库内的
 *    调试签名密钥，所以自己打出来的包天然能互相升级；换了签名就只能先卸载。
 */
object UpdateChecker {

    /** 更新源仓库 */
    const val REPO = "sec-j1eee/shizhang"

    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val UA = "ShiZhang-Updater"

    data class UpdateInfo(
        val tag: String,
        val version: String,
        val notes: String,
        val apkUrl: String,
        val apkName: String,
        val sizeBytes: Long,
        val publishedAt: String
    )

    /** 查最新 release。网络失败、限流、没有 APK 资产都返回 null（当作没有更新）。 */
    fun fetchLatest(): UpdateInfo? {
        val body = runCatching { get(API) }.getOrNull() ?: return null
        return runCatching {
            val root = JSONObject(body)
            if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) return null
            val tag = root.optString("tag_name", "")
            val version = normalize(tag)
            if (version.isEmpty()) return null

            val assets = root.optJSONArray("assets")
            var apkUrl = ""
            var apkName = ""
            var size = 0L
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = a.optString("browser_download_url", "")
                        apkName = name
                        size = a.optLong("size", 0)
                        break
                    }
                }
            }
            if (apkUrl.isEmpty()) return null

            UpdateInfo(
                tag = tag,
                version = version,
                notes = root.optString("body", "").trim(),
                apkUrl = apkUrl,
                apkName = apkName,
                sizeBytes = size,
                publishedAt = root.optString("published_at", "")
            )
        }.getOrNull()
    }

    /**
     * 从自建更新源（server/ 里的那个 Worker）读清单。
     *
     * 清单格式：
     * { "version":"0.6.4","tag":"v0.6.4","notes":"...","publishedAt":"...",
     *   "apk":{ "name":"...","size":123,"sha256":"...","url":"https://.../download/..." } }
     *
     * 比 GitHub 那条路更适合国内：下载走 R2 边缘节点，清单只有几百字节。
     */
    fun fetchFromManifest(baseUrl: String): UpdateInfo? {
        val base = baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) return null
        val body = runCatching { get("$base/latest.json") }.getOrNull() ?: return null
        return runCatching {
            val root = JSONObject(body)
            val version = normalize(root.optString("version", root.optString("tag", "")))
            if (version.isEmpty()) return null
            val apk = root.optJSONObject("apk") ?: return null
            val url = apk.optString("url", "")
            if (url.isEmpty()) return null
            UpdateInfo(
                tag = root.optString("tag", "v$version").ifBlank { "v$version" },
                version = version,
                notes = root.optString("notes", "").trim(),
                apkUrl = url,
                apkName = apk.optString("name", ""),
                sizeBytes = apk.optLong("size", 0),
                publishedAt = root.optString("publishedAt", "")
            )
        }.getOrNull()
    }

    /** 统一入口：配了自建源就优先用它，失败再回落到 GitHub Releases */
    fun fetchLatestSmart(customBaseUrl: String): UpdateInfo? {
        if (customBaseUrl.isNotBlank()) {
            fetchFromManifest(customBaseUrl)?.let { return it }
        }
        return fetchLatest()
    }

    /** "v0.5.0" -> "0.5.0" */
    fun normalize(tag: String): String =
        tag.trim().removePrefix("v").removePrefix("V")

    /**
     * 比较版本号，返回 >0 表示 a 比 b 新。
     * 按点分段做数字比较，非数字段忽略（"0.5.0-debug" 里的 debug 不参与）。
     */
    fun compare(a: String, b: String): Int {
        fun parts(s: String): List<Int> =
            normalize(s).substringBefore('-').substringBefore('+')
                .split('.')
                .map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x - y
        }
        return 0
    }

    fun isNewer(latest: String, current: String): Boolean = compare(latest, current) > 0

    /** 下载源。国内直连 GitHub 慢，也准备了两个反代。 */
    data class Source(val label: String, val url: String)

    fun sources(apkUrl: String): List<Source> {
        // 只有 GitHub 的地址才谈得上「套反代」。
        // 自建源（Cloudflare Worker）本身就是边缘分发，套一层只会更慢甚至 404。
        val isGitHub = apkUrl.contains("github.com") || apkUrl.contains("githubusercontent.com")
        if (!isGitHub) return listOf(Source("自建源", apkUrl))
        return listOf(
            Source("GitHub 直连", apkUrl),
            Source("国内镜像 1", "https://gh-proxy.com/$apkUrl"),
            Source("国内镜像 2", "https://ghfast.top/$apkUrl")
        )
    }

    /**
     * 测一个源的速度（字节/秒）。0 表示连不上或超时。
     *
     * 用 Range 只拉前 256KB：够看出快慢了，又不会白下整个包。
     */
    fun probe(url: String, bytes: Int = 256 * 1024, timeoutMs: Int = 8000): Long {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 5000
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("Range", "bytes=0-${bytes - 1}")
            }
            if (conn.responseCode !in 200..299) return 0
            val start = System.currentTimeMillis()
            var got = 0L
            conn.inputStream.use { input ->
                val buf = ByteArray(32 * 1024)
                while (got < bytes) {
                    val n = input.read(buf)
                    if (n < 0) break
                    got += n
                    if (System.currentTimeMillis() - start > timeoutMs) break
                }
            }
            val ms = (System.currentTimeMillis() - start).coerceAtLeast(1)
            if (got < 16 * 1024) 0 else got * 1000 / ms
        } catch (e: Exception) {
            0
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * 并发测速，挑最快的一个源。
     *
     * 为什么不在代码里写死顺序：同一个源在不同网络下差别巨大
     * （同一时刻 PC 直连 1.7MB/s、手机直连 130KB/s）。让网络自己回答。
     */
    fun pickFastest(apkUrl: String, timeoutMs: Int = 8000): Pair<Source, Long> {
        val srcs = sources(apkUrl)
        val speeds = LongArray(srcs.size)
        val threads = srcs.mapIndexed { i, s ->
            Thread { speeds[i] = probe(s.url, timeoutMs = timeoutMs) }.apply {
                isDaemon = true
                start()
            }
        }
        threads.forEach { runCatching { it.join((timeoutMs + 3000).toLong()) } }

        var best = -1
        var bestSpeed = 0L
        speeds.forEachIndexed { i, v ->
            if (v > bestSpeed) {
                bestSpeed = v
                best = i
            }
        }
        // 全挂了就退回直连，让下载阶段再报错
        return if (best >= 0) srcs[best] to bestSpeed else srcs[0] to 0L
    }

    /**
     * 先测速挑源，再用它下载；失败了按速度依次重试其他源。
     *
     * 返回值里的 usedSource 通过 onSource 回调报出去，界面上会显示「来源：xxx」。
     */
    fun downloadWithFallback(
        apkUrl: String,
        dest: File,
        expectedSize: Long = 0,
        onSource: (Source) -> Unit,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): Boolean {
        val (fastest, speed) = pickFastest(apkUrl)
        if (speed > 0) {
            onSource(Source(fastest.label, fastest.url))
            if (download(fastest.url, dest, expectedSize, onProgress)) return true
            dest.delete()
        }
        // 首选失败，按顺序试剩下的
        for (src in sources(apkUrl)) {
            if (src.url == fastest.url) continue
            onSource(src)
            onProgress(0, expectedSize)
            dest.delete()
            if (download(src.url, dest, expectedSize, onProgress)) return true
        }
        dest.delete()
        return false
    }

    /**
     * 把 APK 下载到 dest，进度通过回调报出去。
     * 返回 true 表示成功且文件大小与 Content-Length 一致（防止半截包）。
     */
    fun download(
        apkUrl: String,
        dest: File,
        expectedSize: Long = 0,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                // 下载走重定向，GitHub 会 302 到 objects.githubusercontent.com
                instanceFollowRedirects = true
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/octet-stream")
            }
            val code = conn.responseCode
            if (code !in 200..299) return false

            val total = if (expectedSize > 0) expectedSize else conn.contentLengthLong
            dest.parentFile?.mkdirs()
            var written = 0L
            conn.inputStream.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var lastReport = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        // 每 200KB 报一次，太频繁会让 UI 重组过密
                        if (written - lastReport > 200 * 1024 || written == total) {
                            lastReport = written
                            onProgress(written, total)
                        }
                    }
                    out.flush()
                }
            }
            onProgress(written, total)
            total <= 0 || written == total
        } catch (e: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    private fun get(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 15000
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        return try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
