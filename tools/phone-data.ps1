<#
.SYNOPSIS
  Back up or restore MerachRide's data on the phone over adb (rides, workouts, settings).

.DESCRIPTION
  Needed once, when switching from builds signed with the PC's own debug key to the GitHub builds
  signed with keystore/debug.keystore: Android won't update across signing keys, so the app has to be
  uninstalled, which deletes its data. Back up first, reinstall, then restore.

  Works only with debug builds (every build so far is one), because it uses `adb run-as`.
  Text files are copied through cmd.exe so PowerShell can't change their encoding.

.EXAMPLE
  .\phone-data.ps1 backup
  adb uninstall app.merachride
  (install MerachRide.apk from https://github.com/bt1002/bike-app/releases/tag/latest)
  .\phone-data.ps1 restore
#>
param(
    [Parameter(Mandatory = $true)][ValidateSet('backup', 'restore')][string]$Action,
    # adb serial of the phone (see `adb devices`); not needed if it's the only device.
    [string]$Serial = '',
    [string]$Folder = (Join-Path $HOME 'MerachRide-backup')
)

$ErrorActionPreference = 'Stop'
$pkg = 'app.merachride'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (-not (Test-Path $adb)) { $adb = 'adb' }
$dev = if ($Serial) { "-s $Serial" } else { '' }

function Adb([string]$argsLine) {
    $out = cmd /c "`"$adb`" $dev $argsLine 2>&1"
    if ($LASTEXITCODE -ne 0) { throw "adb $argsLine failed: $out" }
    return $out
}

# Files the app keeps: rides and workouts in files/, saved devices and switches in shared_prefs/.
function List-AppFiles {
    $list = @()
    foreach ($dir in 'files', 'shared_prefs') {
        $names = cmd /c "`"$adb`" $dev shell run-as $pkg ls $dir 2>nul"
        foreach ($n in $names) {
            $n = "$n".Trim()
            if ($n -match '\.(json|xml)$') { $list += "$dir/$n" }
        }
    }
    return $list
}

if ($Action -eq 'backup') {
    New-Item -ItemType Directory -Force -Path (Join-Path $Folder 'files'), (Join-Path $Folder 'shared_prefs') | Out-Null
    Adb "shell am force-stop $pkg" | Out-Null
    $files = List-AppFiles
    if ($files.Count -eq 0) { throw "Found nothing to back up. Is MerachRide installed (a debug build) and the phone connected?" }
    foreach ($f in $files) {
        $dest = Join-Path $Folder ($f -replace '/', '\')
        cmd /c "`"$adb`" $dev exec-out run-as $pkg cat $f > `"$dest`""
        if ($LASTEXITCODE -ne 0) { throw "Couldn't copy $f" }
        Write-Host ("Backed up {0} ({1:N0} bytes)" -f $f, (Get-Item $dest).Length)
    }
    Write-Host "`nSaved to $Folder. Now uninstall MerachRide, install the new APK, and run: .\phone-data.ps1 restore"
}
else {
    $local = Get-ChildItem -Recurse -File -Path $Folder -Include *.json, *.xml
    if (-not $local) { throw "No backup found in $Folder" }
    Adb "shell am force-stop $pkg" | Out-Null
    Adb "shell run-as $pkg mkdir -p files shared_prefs" | Out-Null
    foreach ($item in $local) {
        $sub = Split-Path -Leaf (Split-Path -Parent $item.FullName)   # files or shared_prefs
        $rel = "$sub/$($item.Name)"
        # Streamed into the app's own folder (no temp file the app might not be allowed to read).
        # The phone-side command is in double quotes: cmd.exe doesn't treat single quotes as quoting, so
        # without them it takes the '>' as its own redirect and nothing reaches the phone.
        cmd /c "`"$adb`" $dev exec-in `"run-as $pkg sh -c 'cat > $rel'`" < `"$($item.FullName)`""
        if ($LASTEXITCODE -ne 0) { throw "Couldn't restore $rel" }
        Write-Host "Restored $rel"
    }
    Write-Host "`nDone. Open MerachRide: your rides and workouts should be back."
}
