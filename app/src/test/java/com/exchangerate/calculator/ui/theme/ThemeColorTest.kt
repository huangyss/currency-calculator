package com.exchangerate.calculator.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 深浅判断用于走势涨跌配色：必须跟应用主题使用的配色方案，而不是系统深浅 */
class ThemeColorTest {

    @Test
    fun `浅色方案判定为浅色`() {
        assertFalse(lightColorScheme().isDarkSurface())
    }

    @Test
    fun `深色方案判定为深色`() {
        assertTrue(darkColorScheme().isDarkSurface())
    }
}
