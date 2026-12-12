package com.fgym.util

/**
 * 动作搜索的口语别名。
 *
 * 库里的名字是标准译名（「雪橇 45° 腿举」「绳索下压」「蝴蝶机夹胸」），
 * 但大家嘴上说的是「倒蹬」「三头下压」「蝴蝶机」。整串 LIKE 对不上，
 * 用户搜不到就会以为库里没有，然后自己再建一个同名动作——库里从此多一条重复。
 *
 * 这里只做一件事：关键词命中别名时，额外用库里的说法再搜一次，两份结果合并。
 * 表要保持短，只收真正搜不到的词；加太多会把无关结果混进搜索。
 */
internal object SearchAliases {

    private val aliases: List<Pair<String, String>> = listOf(
        "倒蹬" to "腿举",
        "腿举机" to "腿举",
        "哈克" to "哈克深蹲",
        "三头下压" to "下压",
        "三头" to "肱三头肌",
        "二头" to "肱二头肌",
        "肩推" to "推举",
        "蝴蝶机" to "夹胸",
        "悍马" to "划船",
        "龙门架" to "绳索",
        "绳索机" to "绳索",
        "罗马椅" to "山羊挺身",
        "罗马凳" to "山羊挺身",
        "臀推" to "臀桥",
        "腹肌" to "腹直肌",
        "小臂" to "前臂",
        "斜方" to "斜方肌",
    )

    /**
     * 返回另一个值得一并搜的词；没有别名时返回 null。
     *
     * 只在原词一个结果都没有时才用得上——但这里不判断结果，
     * 直接把两路查询合并，省掉一次「先查再决定」的往返。
     */
    fun expand(keyword: String): String? {
        val kw = keyword.trim()
        if (kw.isEmpty()) return null
        return aliases.firstOrNull { kw.contains(it.first) }?.second
    }
}
