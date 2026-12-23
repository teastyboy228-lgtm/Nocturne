package com.shadow.nocturne

import androidx.compose.runtime.Composable

/** Заглушка release: полной диагностики в этой сборке нет (есть в debug и diag). */
internal object DiagnosticRun {
    val running = false

    fun start(vm: NocturneViewModel) = Unit
}

@Composable
internal fun DiagnosticRunDialog() = Unit
