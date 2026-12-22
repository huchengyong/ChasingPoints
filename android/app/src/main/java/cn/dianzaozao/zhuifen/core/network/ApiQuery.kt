package cn.dianzaozao.zhuifen.core.network

object ApiQuery {
    private const val HEX_CHARS = "0123456789ABCDEF"

    /** 生成带查询串的路径：null 值跳过，键按字典序排列，值做 RFC 3986 非保留字符百分号编码。 */
    fun path(path: String, items: Map<String, Any?>): String {
        val pairs = items.entries
            .mapNotNull { (key, value) ->
                value?.let { key to encode(it.toString()) }
            }
            .sortedBy { it.first }
        if (pairs.isEmpty()) return path
        val query = pairs.joinToString("&") { (key, value) -> "${encode(key)}=$value" }
        return "$path?$query"
    }

    /** 只保留 RFC 3986 的非保留字符，确保 `+`、空格与中文等全部按 UTF-8 百分号编码。 */
    private fun encode(value: String): String {
        val bytes = value.encodeToByteArray()
        val sb = StringBuilder(bytes.size)
        for (raw in bytes) {
            val b = raw.toInt() and 0xFF
            if (isUnreserved(b)) {
                sb.append(b.toChar())
            } else {
                sb.append('%')
                sb.append(HEX_CHARS[b ushr 4])
                sb.append(HEX_CHARS[b and 0x0F])
            }
        }
        return sb.toString()
    }

    private fun isUnreserved(byte: Int): Boolean =
        byte in 'A'.code..'Z'.code ||
            byte in 'a'.code..'z'.code ||
            byte in '0'.code..'9'.code ||
            byte == '-'.code ||
            byte == '.'.code ||
            byte == '_'.code ||
            byte == '~'.code
}
