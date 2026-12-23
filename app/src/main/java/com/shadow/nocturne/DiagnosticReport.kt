package com.shadow.nocturne

import kotlin.math.ceil

internal enum class CheckStatus(val label: String) {
    OK("OK"),
    INFO("ИНФО"),
    WARN("ВНИМАНИЕ"),
    FAIL("ОШИБКА")
}

/**
 * Построитель текстового отчёта диагностики: разделы, значения и проверки со статусом.
 * Предупреждения и ошибки дополнительно собираются в начале файла. Без зависимостей от Android.
 */
internal class DiagnosticReport {
    private val body = StringBuilder()
    private val issues = mutableListOf<String>()
    private var title = "Диагностика"

    var okCount = 0
        private set
    var warnCount = 0
        private set
    var failCount = 0
        private set

    fun title(value: String) {
        title = value
    }

    fun section(name: String) {
        body.appendLine()
        body.appendLine("-- $name --")
    }

    fun line(value: String) {
        body.appendLine(value)
    }

    fun value(key: String, value: Any?) {
        body.appendLine("$key: $value")
    }

    fun check(status: CheckStatus, message: String) {
        when (status) {
            CheckStatus.OK -> okCount++
            CheckStatus.WARN -> {
                warnCount++
                issues.add("[${status.label}] $message")
            }
            CheckStatus.FAIL -> {
                failCount++
                issues.add("[${status.label}] $message")
            }
            CheckStatus.INFO -> Unit
        }

        body.appendLine("[${status.label}] $message")
    }

    fun verdict(): String = when {
        failCount > 0 -> "ЕСТЬ ОШИБКИ: $failCount, предупреждений: $warnCount"
        warnCount > 0 -> "Есть предупреждения: $warnCount"
        else -> "Критичных проблем не найдено"
    }

    fun build(): String = buildString {
        appendLine("=".repeat(60))
        appendLine(title)
        appendLine("=".repeat(60))
        appendLine("ИТОГ: ${verdict()}")
        appendLine("Проверок пройдено: $okCount, предупреждений: $warnCount, ошибок: $failCount")

        if (issues.isNotEmpty()) {
            appendLine()
            appendLine("-- Что требует внимания --")
            issues.forEach { appendLine(it) }
        }

        append(body)
    }
}

/** Процентиль по ближайшему рангу: индекс = ceil((n - 1) * p / 100). Пустой список даёт 0. */
internal fun percentile(values: List<Long>, percent: Double): Long {
    if (values.isEmpty()) return 0L

    val sorted = values.sorted()
    val index = ceil((sorted.size - 1) * percent / 100.0).toInt().coerceIn(0, sorted.size - 1)

    return sorted[index]
}
