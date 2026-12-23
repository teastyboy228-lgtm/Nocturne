package com.shadow.nocturne

/**
 * Переход на вкладку нижней (или верхней) панели навигации. Все вкладки сбрасывают вложенные
 * экраны одинаково, различается только режим «Папки» и экран настроек.
 */
internal fun NocturneViewModel.openTab(label: String) {
    if (selectedTab != label) Haptics.tick()

    selectedTab = label
    showingDailyPlaylist = false
    librarySearchVisible = false
    comingSoonScreen = if (label == "Настройки") "Настройки" else null
    showingFavorites = false
    showingFolders = label == "Папки"
    selectedFolderPath = null
    showingNowPlaying = false
}
