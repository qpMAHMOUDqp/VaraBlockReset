# Builds VaraBlockReset.jar without Maven, using the jars already in your local ~/.m2 repository.
# Usage (from this folder):  powershell -ExecutionPolicy Bypass -File .\build.ps1
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$out = Join-Path $root 'target'
$classes = Join-Path $out 'classes'

$javaHome = $env:JAVA_HOME
if (-not $javaHome -or -not (Test-Path (Join-Path $javaHome 'bin\jar.exe'))) {
    $jdk = Get-ChildItem 'C:\Program Files\Java' -Directory -ErrorAction SilentlyContinue |
        Where-Object { Test-Path (Join-Path $_.FullName 'bin\jar.exe') } | Select-Object -First 1
    if (-not $jdk) { throw 'No JDK found. Install a JDK 21+ or set JAVA_HOME.' }
    $javaHome = $jdk.FullName
}
$javacExe = Join-Path $javaHome 'bin\javac.exe'
$jarExe = Join-Path $javaHome 'bin\jar.exe'

if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force $classes | Out-Null

$repo = Join-Path $env:USERPROFILE '.m2\repository'
$jars = Get-ChildItem $repo -Recurse -Filter *.jar | Where-Object { $_.FullName -match 'papermc|placeholderapi|kyori|google|gson|bungeecord|yaml|joml|jspecify|jetbrains|checkerframework|slf4j|apache\\maven\\resolver|fastutil|brigadier' -and $_.Name -notmatch '-(sources|javadoc)\.jar$' }
# Keep only the newest version folder of each artifact, so old versions (e.g. adventure-api 4.11) don't shadow new ones.
$verKey = { [regex]::Replace($_.Directory.Name, '\d+', { param($m) $m.Value.PadLeft(10, '0') }) }
$cp = ($jars | Group-Object { $_.Directory.Parent.FullName } | ForEach-Object {
    $newest = $_.Group | Sort-Object $verKey -Descending | Select-Object -First 1
    $_.Group | Where-Object { $_.Directory.FullName -eq $newest.Directory.FullName }
} | ForEach-Object { $_.FullName }) -join ';'

$sources = Get-ChildItem (Join-Path $root 'src\main\java') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$argFile = Join-Path $out 'sources.txt'
$sources | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' } | Set-Content -Encoding ascii $argFile

& $javacExe --release 21 -encoding UTF-8 -nowarn -Xlint:none -cp $cp -d $classes "@$argFile"
if ($LASTEXITCODE -ne 0) { throw 'Compilation failed' }

Copy-Item (Join-Path $root 'src\main\resources\*') $classes -Recurse -Force
& $jarExe --create --file (Join-Path $out 'VaraBlockReset.jar') -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'Packaging failed' }
Write-Host "Built $(Join-Path $out 'VaraBlockReset.jar')"
