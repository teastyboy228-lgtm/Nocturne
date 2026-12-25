# Скриншоты всех основных экранов Nocturne через adb. Телефон разблокирован, музыка на паузе.
# Запуск: powershell -ExecutionPolicy Bypass -File .\screenshots.ps1
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$pkg = "com.shadow.nocturne"
$out = Join-Path (Get-Location) ("screens-" + (Get-Date -Format 'yyyyMMdd-HHmm'))
New-Item -ItemType Directory -Force -Path $out | Out-Null
$script:num = 0

function Get-Ui {
    $local = Join-Path $out "ui.xml"
    Remove-Item $local -ErrorAction SilentlyContinue
    & $adb shell rm -f /sdcard/noct_ui.xml | Out-Null
    & $adb shell uiautomator dump /sdcard/noct_ui.xml 2>&1 | Out-Null
    & $adb pull /sdcard/noct_ui.xml $local 2>&1 | Out-Null
    if (Test-Path $local) { return Get-Content $local -Raw -Encoding UTF8 }
    return ""
}

# Ищет элемент по тексту, описанию или тегу и нажимает на его центр.
function Tap-Ui([string]$label, [switch]$Prefix) {
    $ui = Get-Ui
    if (-not $ui) { return $false }
    $nodes = ([xml]$ui).SelectNodes("//node")
    $found = @($nodes | Where-Object {
        $t = $_.GetAttribute("text"); $d = $_.GetAttribute("content-desc"); $r = $_.GetAttribute("resource-id")
        if ($Prefix) { $t.StartsWith($label) -or $d.StartsWith($label) }
        else { $t -eq $label -or $d -eq $label -or $r -eq $label }
    })
    if ($found.Count -eq 0) { return $false }
    # Последнее совпадение: панель навигации идёт после содержимого экрана.
    if ($found[-1].GetAttribute("bounds") -notmatch '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') { return $false }
    $x = [int](([int]$Matches[1] + [int]$Matches[3]) / 2)
    $y = [int](([int]$Matches[2] + [int]$Matches[4]) / 2)
    & $adb shell input tap $x $y | Out-Null
    Start-Sleep -Milliseconds 1200
    return $true
}

# Если элемент не нашёлся, просит открыть экран вручную.
function Open-Screen([string]$label, [string]$title, [switch]$Prefix) {
    if (Tap-Ui $label -Prefix:$Prefix) { return $true }
    $answer = Read-Host "Не нашёл «$title». Открой этот экран на телефоне и нажми Enter (s — пропустить)"
    return ($answer -ne "s")
}

function Save-Shot([string]$name) {
    $script:num++
    $file = "{0:D2}-{1}.png" -f $script:num, $name
    & $adb shell screencap -p /sdcard/noct.png | Out-Null
    & $adb pull /sdcard/noct.png (Join-Path $out $file) 2>&1 | Out-Null
    Write-Host "  $file"
}

function Swipe([double]$fromPart, [double]$toPart) {
    & $adb shell input swipe ([int]($w / 2)) ([int]($h * $fromPart)) ([int]($w / 2)) ([int]($h * $toPart)) 500 | Out-Null
    Start-Sleep -Milliseconds 900
}

# Снимает экран и прокручивает вниз, пока содержимое меняется (не больше $max кадров).
function Save-Scrolled([string]$name, [int]$max = 4) {
    for ($i = 1; $i -le $max; $i++) {
        $before = Get-Ui
        Save-Shot "$name-$i"
        if ($i -eq $max) { break }
        Swipe 0.70 0.30
        if ($before -and ((Get-Ui) -eq $before)) { break }
    }
    for ($i = 1; $i -lt $max; $i++) { Swipe 0.30 0.85 }
}

# Ищет элемент, прокручивая экран вниз, и только потом просит открыть вручную.
function Find-Screen([string]$label, [string]$title, [switch]$Prefix) {
    for ($i = 0; $i -lt 5; $i++) {
        if (Tap-Ui $label -Prefix:$Prefix) { return $true }
        Swipe 0.70 0.35
    }
    return (Open-Screen $label $title -Prefix:$Prefix)
}

# Главная помнит прокрутку, а вкладки «Обзор» и «Микс» находятся наверху.
function Open-Home {
    Tap-Ui "Главная" | Out-Null
    for ($i = 0; $i -lt 3; $i++) { Swipe 0.30 0.85 }
}

function Back { & $adb shell input keyevent 4 | Out-Null; Start-Sleep -Milliseconds 1200 }

$size = (& $adb shell wm size | Select-Object -Last 1) -replace '.*:\s*', ''
if (-not $size) { Write-Host "Телефон не найден. Проверь adb devices."; exit 1 }
$w, $h = $size.Trim().Split('x') | ForEach-Object { [int]$_ }

& $adb shell am force-stop $pkg
& $adb shell monkey -p $pkg -c android.intent.category.LAUNCHER 1 2>&1 | Out-Null
Start-Sleep -Seconds 5

Write-Host "Главная"
if (Open-Screen "Главная" "Главная") {
    Save-Scrolled "home"
    if (Open-Screen "Микс" "Главная → Микс") { Save-Scrolled "home-mix" 3 }
    Tap-Ui "Обзор" | Out-Null
}

Write-Host "Разделы главной"
$sections = [ordered]@{
    "История" = "history"; "Недавно добавленные" = "recent"; "Часто прослушиваемые" = "frequent"
}
foreach ($label in $sections.Keys) {
    Open-Home
    if (Find-Screen $label $label) { Save-Scrolled $sections[$label] 2; Back }
}
$mixSections = [ordered]@{
    "Плейлист дня" = "daily"; "Случайный микс" = "random"; "Послушать снова" = "again"; "Избранное" = "favorites"
}
foreach ($label in $mixSections.Keys) {
    Open-Home
    Tap-Ui "Микс" | Out-Null
    if (Find-Screen $label $label) { Save-Shot $mixSections[$label]; Back }
}
Open-Home
if (Tap-Ui "Микс") {
    if (Open-Screen "Микс " "недельный микс" -Prefix) { Save-Shot "weekly-mix"; Back }
}
Open-Home
Tap-Ui "Обзор" | Out-Null
if (Open-Screen "Управление плейлистами" "управление плейлистами") {
    Save-Shot "playlists-manage"
    if (Tap-Ui "Действия с плейлистом") { Save-Shot "playlist-menu"; Back }
    Back
}
Write-Host "  Открой любой свой плейлист и нажми Enter (s — пропустить)"
if ((Read-Host) -ne "s") { Save-Scrolled "playlist" 2; Back }

Write-Host "Умные плейлисты"
for ($i = 0; $i -lt 3; $i++) { Swipe 0.75 0.25 }
if (Open-Screen "Умные плейлисты" "Умные плейлисты") { Save-Shot "smart-playlists"; Back }

Write-Host "Библиотека"
if (Open-Screen "Библиотека" "Библиотека") {
    Save-Shot "library-songs"
    foreach ($s in "Исполнители", "Альбомы", "Жанры", "Годы") {
        if (Open-Screen $s "Библиотека → $s" -Prefix) { Save-Shot "library-$s" }
    }
    if (Open-Screen "Фильтры" "фильтры библиотеки") { Save-Shot "library-filters"; Back }
    if (Open-Screen "Меню библиотеки" "меню библиотеки") { Save-Shot "library-menu"; Back }
    Write-Host "  Открой в библиотеке страницу любого альбома и нажми Enter (s — пропустить)"
    if ((Read-Host) -ne "s") {
        Save-Scrolled "album" 2
        if (Tap-Ui "Действия с треком") { Save-Shot "track-menu"; Back }
        Back
    }
}

Write-Host "Папки"
if (Open-Screen "Папки" "Папки") { Save-Shot "folders" }

Write-Host "Настройки"
if (Open-Screen "Настройки" "Настройки") {
    foreach ($tab in "Общие", "Музыка", "Звук", "Данные") {
        if (Open-Screen $tab "Настройки → $tab") {
            if ($tab -eq "Музыка") {
                Save-Scrolled "settings-$tab-closed" 2
                foreach ($section in "ТЕКСТЫ ПЕСЕН", "ЖАНРЫ", "ОБЛОЖКИ") {
                    if (Find-Screen $section "раздел $section") { Save-Scrolled "settings-$section" 5 }
                    Tap-Ui $section | Out-Null
                    for ($i = 0; $i -lt 3; $i++) { Swipe 0.30 0.85 }
                }
            } else {
                Save-Scrolled "settings-$tab" 6
            }
        }
    }
    Tap-Ui "Музыка" | Out-Null
    if (Open-Screen "Управление библиотекой" "управление библиотекой") { Save-Scrolled "library-manager" 3; Back }
    if (Open-Screen "Заполнить метаданные" "заполнение метаданных") { Save-Scrolled "metadata-fix" 2; Back }
}

Write-Host "Персонализация"
Tap-Ui "Общие" | Out-Null
if (Open-Screen "Маркет:" "Персонализация" -Prefix) {
    $folds = [ordered]@{
        "Тема" = @("Темы", "Акцент", "Цвет текста", "Скругление")
        "Фон" = @("Фоновое изображение", "Прозрачность")
        "Плеер" = @("Экран плеера", "Обложка и мини-плеер", "Очередь", "Текст песни")
        "Интерфейс" = @("Главная", "Общие настройки")
    }
    foreach ($tab in $folds.Keys) {
        if (-not (Open-Screen $tab "Персонализация → $tab")) { continue }
        $first = $true
        foreach ($fold in $folds[$tab]) {
            # Первый раздел вкладки уже раскрыт.
            if (-not $first) {
                if (-not (Find-Screen $fold "раздел $fold")) { continue }
            }
            $first = $false
            Save-Scrolled "look-$tab-$fold" 4
        }
    }
    Back
}

Write-Host "Плеер"
Tap-Ui "Главная" | Out-Null
if (Open-Screen "mini_player" "плеер") {
    foreach ($page in "Песня", "Очередь", "Текст") {
        if (Open-Screen $page "Плеер → $page") { Save-Shot "player-$page" }
    }
    Tap-Ui "Очередь" | Out-Null
    if (Open-Screen "Действия с треком" "меню трека в очереди (вкладка «Очередь»)") { Save-Shot "queue-track-menu"; Back }
    Tap-Ui "Песня" | Out-Null
    if (Open-Screen "Дополнительные действия" "меню плеера") {
        Save-Shot "player-options"
        if (Find-Screen "Эквалайзер" "эквалайзер") { Save-Scrolled "equalizer" 3; Back }
        Back
    }
    Back
}

Remove-Item (Join-Path $out "ui.xml") -ErrorAction SilentlyContinue
& $adb shell rm -f /sdcard/noct.png /sdcard/noct_ui.xml | Out-Null
Compress-Archive -Path (Join-Path $out "*.png") -DestinationPath "$out.zip" -Force
Write-Host ""
Write-Host "Готово: снимков $script:num, архив $out.zip"
