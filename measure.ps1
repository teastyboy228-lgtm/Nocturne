# Замер Nocturne без тестового APK: холодный старт и прокрутка, без профиля и с профилем.
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$pkg = "com.shadow.nocturne"
$activity = "$pkg/.IconNight"
$report = "measure.txt"
$launches = 10
$rounds = 3

function Log($text) { Write-Host $text; Add-Content -Path $report -Value $text -Encoding UTF8 }

Set-Content -Path $report -Value "Замер $(Get-Date -Format 'yyyy-MM-dd HH:mm')" -Encoding UTF8
$size = (& $adb shell wm size | Select-Object -Last 1) -replace '.*:\s*', ''
$w, $h = $size.Trim().Split('x') | ForEach-Object { [int]$_ }
$x = [int]($w / 2); $from = [int]($h * 0.75); $to = [int]($h * 0.30)

foreach ($mode in "verify", "speed-profile") {
    & $adb shell am force-stop $pkg
    if ($mode -eq "speed-profile") {
        Log (& $adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE -n "$pkg/androidx.profileinstaller.ProfileInstallReceiver" | Out-String).Trim()
    }
    & $adb shell cmd package compile -m $mode -f $pkg | Out-Null
    Log ""
    Log "=== Режим: $mode ==="
    Log (& $adb shell dumpsys package $pkg | Select-String "status=" | Out-String).Trim()

    # Холодный старт: первый запуск после компиляции не учитывается.
    $times = @()
    for ($i = 0; $i -le $launches; $i++) {
        $out = & $adb shell am start -S -W -n $activity | Out-String
        if ($i -gt 0 -and $out -match 'TotalTime:\s+(\d+)') { $times += [int]$Matches[1] }
        Start-Sleep -Seconds 3
    }
    if ($times.Count -eq 0) { Log "Нет TotalTime. Ответ am start: $out"; exit 1 }
    $sorted = @($times | Sort-Object)
    $n = $sorted.Count
    $median = ($sorted[[math]::Floor(($n - 1) / 2)] + $sorted[[math]::Floor($n / 2)]) / 2
    Log "Старт, мс: $($times -join ', ')"
    Log "Медиана: $median  мин: $($sorted[0])  макс: $($sorted[-1])"

    # Прокрутка: экран открывается вручную, свайпы делает скрипт.
    for ($r = 1; $r -le $rounds; $r++) {
        & $adb shell am force-stop $pkg
        & $adb shell am start -W -n $activity | Out-Null
        Read-Host "[$mode, $r из $rounds] Откройте на телефоне Библиотека -> Песни (список в начале) и нажмите Enter" | Out-Null
        & $adb shell dumpsys gfxinfo $pkg reset | Out-Null
        foreach ($s in 1..6) { & $adb shell input swipe $x $from $x $to 150; Start-Sleep -Milliseconds 700 }
        Log "Прокрутка $r"
        & $adb shell dumpsys gfxinfo $pkg |
            Select-String "^\s*(Total frames rendered|Janky frames:|50th percentile|90th percentile|95th percentile|99th percentile)" |
            Select-Object -First 6 | ForEach-Object { Log "  $($_.Line.Trim())" }
    }
}
Log ""
Log "Готово: $report"
