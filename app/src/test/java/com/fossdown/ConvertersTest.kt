package com.fossdown

import com.fossdown.data.Converters
import com.fossdown.data.DisplayUnit
import com.fossdown.data.EventMode
import com.fossdown.data.ProgressStyle
import com.fossdown.data.ThemeStyle
import com.fossdown.data.WeekDotMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ConvertersTest {
    private val converters = Converters()

    @Test
    fun unknownEnumStringsFallBackSafely() {
        assertEquals(EventMode.COUNTDOWN, converters.toEventMode("UNKNOWN_FUTURE_MODE"))
        assertEquals(DisplayUnit.DAYS, converters.toDisplayUnit("CENTURIES"))
        assertEquals(ProgressStyle.BAR, converters.toProgressStyle("SPIRAL"))
        assertEquals(WeekDotMode.PARTIAL, converters.toWeekDotMode("EXPAND_DAYS"))
        assertEquals(WeekDotMode.PARTIAL, converters.toWeekDotMode("INVALID"))
        assertEquals(ThemeStyle.MINIMAL, converters.toThemeStyle("NEON"))
    }
}
