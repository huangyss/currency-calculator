package com.exchangerate.calculator.ui

/**
 * 金额输入的纯函数处理：只保留数字与一个小数点，规范化前导零。
 * 抽成纯函数便于单元测试（不含 Android 依赖）。
 *
 * 输入前先做形态归一化，而不是直接按字符白名单过滤：
 * - 全角数字（`１２３`）转半角——`Char.isDigit()` 认全角，但 `toDoubleOrNull()`
 *   只认 ASCII，直接过滤会留下"看起来正常、换算结果为 0"的输入；
 * - 全角句点转小数点；
 * - 逗号按「最后出现的分隔符」判定：同时出现点与逗号时，靠后的那个是小数点，
 *   另一个是千分位；只有一个逗号且后面正好三位数字时按千分位处理，否则按小数点
 *   （`1,5` → 1.5，`1,234` → 1234）。这样粘贴欧洲写法或带千分位的金额都不会差十倍。
 */
object AmountInput {

    /** 允许的最大字符数（含小数点） */
    const val MAX_LENGTH = 12

    /**
     * 规范化一次输入。
     * @return 规范化后的文本；超出长度上限时返回 null，表示忽略这次输入
     */
    fun sanitize(raw: String): String? {
        // 1. 形态归一化：转半角、判定逗号含义，结果只含 ASCII 数字与小数点
        val normalized = normalize(raw)

        // 2. 只保留第一个小数点（类型化输入时可能出现 "1.2.3"）
        val firstDot = normalized.indexOf('.')
        val singleDot = if (firstDot < 0) {
            normalized
        } else {
            normalized.substring(0, firstDot + 1) + normalized.substring(firstDot + 1).replace(".", "")
        }

        // 3. 规范化整数部分的前导零（"007" -> "7"，"0" -> "0"，"0000.5" -> "0.5"）
        val intEnd = singleDot.indexOf('.').let { if (it < 0) singleDot.length else it }
        val intPart = singleDot.substring(0, intEnd)
        val rest = singleDot.substring(intEnd)
        val trimmedInt = intPart.trimStart('0')
        val normalizedInt = if (trimmedInt.isEmpty() && intPart.isNotEmpty()) "0" else trimmedInt
        var result = normalizedInt + rest

        // 4. 单独的小数点原样保留：补成 "0." 会让光标停在 0 与点之间，
        //    后续数字插到 0 前面，把 .123 变成 1.23（见 AmountInputTest）
        return if (result.length <= MAX_LENGTH) result else null
    }

    /**
     * 把任意文本归一化成「ASCII 数字 + 小数点」。
     * 空格、货币符号等一律丢弃；逗号在归一化阶段消解，不进入后续逻辑。
     */
    private fun normalize(raw: String): String {
        val buffer = StringBuilder(raw.length)
        raw.forEach { ch ->
            when {
                ch in '0'..'9' -> buffer.append(ch)
                ch in '０'..'９' -> buffer.append('0' + (ch - '０'))
                ch == '.' || ch == '．' -> buffer.append('.')
                ch == ',' || ch == '，' -> buffer.append(',')
                else -> Unit
            }
        }
        val text = buffer.toString()
        if (',' !in text) return text

        val lastDot = text.indexOfLast { it == '.' }
        val lastComma = text.indexOfLast { it == ',' }

        // 点与逗号同时出现：靠后的那个是小数点，另一个视为千分位
        if (lastDot >= 0) {
            val decimalIndex = maxOf(lastDot, lastComma)
            return buildString(text.length) {
                text.forEachIndexed { index, ch ->
                    when {
                        index == decimalIndex -> append('.')
                        ch == '.' || ch == ',' -> Unit
                        else -> append(ch)
                    }
                }
            }
        }

        val firstComma = text.indexOf(',')
        if (firstComma != lastComma) {
            // 多个逗号：整串按千分位处理（1,234,567）
            return text.replace(",", "")
        }

        val digitsAfter = text.length - lastComma - 1
        val digitsBefore = lastComma
        return if (digitsAfter == 3 && digitsBefore > 0) {
            text.replace(",", "")       // 1,234 -> 1234
        } else {
            text.replace(',', '.')      // 1,5 -> 1.5
        }
    }
}
