package com.exchangerate.calculator.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 金额输入过滤：只留数字与一个小数点、规范化前导零、超长忽略
 */
class AmountInputTest {

    @Test
    fun `过滤非数字字符`() {
        assertEquals("123", AmountInput.sanitize("1a2b3"))
        assertEquals("", AmountInput.sanitize("abc"))
    }

    @Test
    fun `只保留第一个小数点`() {
        assertEquals("1.23", AmountInput.sanitize("1.2.3"))
        assertEquals(".", AmountInput.sanitize("."))
    }

    /**
     * 小数点不能被补成 "0."：输入框的 String 版本会保持原光标 offset，
     * 补出来的 0 会把后续数字挤到整数位，".123" 变成 "1.23"。
     */
    @Test
    fun `前导小数点原样保留且数值正确`() {
        assertEquals(".123", AmountInput.sanitize(".123"))
        assertEquals(0.123, FormatUtils.parseAmount(AmountInput.sanitize(".123")!!), 1e-9)
        assertEquals(0.05, FormatUtils.parseAmount(AmountInput.sanitize(".05")!!), 1e-9)
    }

    @Test
    fun `规范化前导零`() {
        assertEquals("7", AmountInput.sanitize("007"))
        assertEquals("0", AmountInput.sanitize("000"))
        assertEquals("0.5", AmountInput.sanitize("0000.5"))
        assertEquals("0.05", AmountInput.sanitize("0.05"))
    }

    @Test
    fun `保留小数尾零`() {
        assertEquals("100.00", AmountInput.sanitize("100.00"))
    }

    @Test
    fun `恰好十二位仍可输入`() {
        assertEquals("999999999.99", AmountInput.sanitize("999999999.99"))
    }

    @Test
    fun `超过十二位则忽略本次输入`() {
        assertNull(AmountInput.sanitize("1234567890123"))
    }

    // ---------- 全角与分隔符 ----------

    @Test
    fun `全角数字转半角`() {
        assertEquals("123", AmountInput.sanitize("１２３"))
        assertEquals("0.5", AmountInput.sanitize("０．５"))
    }

    @Test
    fun `全角数字不会静默变成零`() {
        assertEquals(100.0, FormatUtils.parseAmount(AmountInput.sanitize("１００")!!), 1e-9)
    }

    @Test
    fun `单个逗号按小数点处理`() {
        assertEquals("1.5", AmountInput.sanitize("1,5"))
        assertEquals("0.25", AmountInput.sanitize("0,25"))
    }

    @Test
    fun `单个逗号后正好三位按千分位处理`() {
        assertEquals("1234", AmountInput.sanitize("1,234"))
        assertEquals("1234567", AmountInput.sanitize("1,234,567"))
    }

    @Test
    fun `点与逗号同时出现时靠后的那个是小数点`() {
        assertEquals("1234.56", AmountInput.sanitize("1,234.56"))
        assertEquals("1234.56", AmountInput.sanitize("1.234,56"))
    }

    @Test
    fun `粘贴带符号与空格的金额`() {
        assertEquals("1234.5", AmountInput.sanitize("¥ 1,234.5"))
        assertEquals("", AmountInput.sanitize("¥ —"))
    }
}
