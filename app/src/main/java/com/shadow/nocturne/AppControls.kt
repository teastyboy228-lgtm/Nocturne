package com.shadow.nocturne

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.cardShape

/*
 * Общие элементы управления. Раньше переключатель был описан в четырёх местах (с двумя разными
 * внешними видами), поля ввода — в трёх, а меню — с тремя разными радиусами и фонами.
 * Правила поверхностей: всё, что открывается поверх экрана (меню, диалоги, шторки), — PanelRaised.
 */

/** Единый переключатель: без рамок, выключенная дорожка — полупрозрачная вуаль. */
@Composable
internal fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = NocturneColors.Background,
            checkedTrackColor = NocturneColors.Purple,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = NocturneColors.SecondaryText,
            uncheckedTrackColor = NocturneColors.overlay(0.10f),
            uncheckedBorderColor = Color.Transparent
        )
    )
}

/** Цвета полей ввода: рамка заметна на любой теме, акцент — только у фокуса, ошибка — Danger. */
@Composable
internal fun appTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = NocturneColors.MainText,
    unfocusedTextColor = NocturneColors.MainText,
    errorTextColor = NocturneColors.MainText,
    focusedBorderColor = NocturneColors.Purple,
    unfocusedBorderColor = NocturneColors.SecondaryText.copy(alpha = 0.5f),
    errorBorderColor = NocturneColors.Danger,
    focusedLabelColor = NocturneColors.Purple,
    unfocusedLabelColor = NocturneColors.SecondaryText,
    errorLabelColor = NocturneColors.Danger,
    focusedPlaceholderColor = NocturneColors.SecondaryText,
    unfocusedPlaceholderColor = NocturneColors.SecondaryText,
    cursorColor = NocturneColors.Purple,
    errorCursorColor = NocturneColors.Danger
)

/** Единое выпадающее меню: радиус 14 dp, фон PanelRaised, без тонального оттенка. */
@Composable
internal fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = cardShape(14),
        containerColor = NocturneColors.PanelRaisedSolid,
        tonalElevation = 0.dp,
        content = content
    )
}
