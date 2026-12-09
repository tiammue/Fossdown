package com.fossdown.data

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun toEventMode(value: String): EventMode =
        runCatching { EventMode.valueOf(value) }.getOrDefault(EventMode.COUNTDOWN)

    @TypeConverter
    fun fromEventMode(value: EventMode): String = value.name

    @TypeConverter
    fun toDisplayUnit(value: String): DisplayUnit =
        runCatching { DisplayUnit.valueOf(value) }.getOrDefault(DisplayUnit.DAYS)

    @TypeConverter
    fun fromDisplayUnit(value: DisplayUnit): String = value.name

    @TypeConverter
    fun toDisplayUnitList(value: String): List<DisplayUnit> {
        if (value.isBlank()) return emptyList()
        return value.split(',')
            .mapNotNull { token ->
                runCatching { DisplayUnit.valueOf(token.trim()) }.getOrNull()
            }
            .distinct()
    }

    @TypeConverter
    fun fromDisplayUnitList(value: List<DisplayUnit>): String {
        return value.distinct().joinToString(",") { it.name }
    }

    @TypeConverter
    fun toProgressStyle(value: String): ProgressStyle =
        runCatching { ProgressStyle.valueOf(value) }.getOrDefault(ProgressStyle.BAR)

    @TypeConverter
    fun fromProgressStyle(value: ProgressStyle): String = value.name

    @TypeConverter
    fun toWeekDotMode(value: String): WeekDotMode = when (value) {
        "EXPAND_DAYS" -> WeekDotMode.PARTIAL // removed mode; treat as partial
        else -> runCatching { WeekDotMode.valueOf(value) }.getOrDefault(WeekDotMode.PARTIAL)
    }

    @TypeConverter
    fun fromWeekDotMode(value: WeekDotMode): String = value.name

    @TypeConverter
    fun toThemeStyle(value: String): ThemeStyle =
        runCatching { ThemeStyle.valueOf(value) }.getOrDefault(ThemeStyle.MINIMAL)

    @TypeConverter
    fun fromThemeStyle(value: ThemeStyle): String = value.name
}
