package com.lai.shizhang.core

/**
 * 用户自定义分类。
 *
 * 内置那 16 个覆盖的是「大部分人大部分场景」，但总有人要更细的
 * （宠物、烟酒、摄影耗材、孩子的开销……）。硬编码的分类表逼着用户
 * 把生活费塞进「其他」，统计就没意义了。
 *
 * keywords 决定自动归类能不能命中它：导入账单时靠这些词判断。
 * 关键词留空也能用，只是只能手动选。
 */
data class CustomCategory(
    val name: String,
    val bucket: String,
    val keywords: List<String> = emptyList()
) {
    /** 关键词串拼成一行，方便存进 preferences */
    fun keywordsRaw(): String = keywords.joinToString("|")

    companion object {
        fun parseKeywords(raw: String): List<String> =
            raw.split('|', ',', '，', ' ')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
    }
}
