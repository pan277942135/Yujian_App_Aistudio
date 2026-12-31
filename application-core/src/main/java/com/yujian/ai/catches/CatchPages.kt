package com.yujian.ai.catches

import java.io.IOException

/** Offset pagination has no server snapshot. Require consecutive matching multi-page scans. */
internal fun <T> catchPages(size: Int, id: (T) -> String, fetch: (Int) -> List<T>): List<T> {
    require(size in 1..100)
    var previous: List<String>? = null
    repeat(4) { attempt ->
        val records = linkedMapOf<String, T>()
        var offset = 0
        while (offset < 100_000) {
            val page = fetch(offset)
            if (page.size > size) throw IOException("服务端分页大小异常")
            val before = records.size
            page.forEach { row ->
                val key = id(row)
                if (key.isBlank()) throw IOException("鱼获缺少标识")
                records[key] = row
            }
            if (page.isNotEmpty() && before == records.size) throw IOException("鱼获分页未前进")
            if (records.size != before + page.size) break
            if (page.size < size) {
                val keys = records.keys.toList()
                if ((attempt == 0 && offset == 0) || keys == previous) return records.values.toList()
                previous = keys
                return@repeat
            }
            offset += page.size
        }
        previous = null
    }
    throw IOException("鱼获列表正在变化，请刷新")
}
