# Offline build helper: uses the Gradle distribution that is already on this machine
# and a project-local Gradle home (the real ~/.gradle is read-only for the sandbox).
param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]] $Tasks = @(':app:assembleDebug')
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

$gradle = Join-Path $env:USERPROFILE '.gradle\wrapper\dists\gradle-8.9-bin\90cnw93cvbtalezasaz0blq0a\gradle-8.9\bin\gradle.bat'
if (-not (Test-Path $gradle)) { throw "Gradle 8.9 not found at $gradle" }

$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot'
$env:GRADLE_USER_HOME = Join-Path $root '.gradle-home'
$env:ANDROID_USER_HOME = Join-Path $root '.android-home'
Remove-Item Env:\ANDROID_SDK_HOME -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $env:ANDROID_USER_HOME | Out-Null

& $gradle --offline --console=plain --no-daemon -p $root @Tasks
exit $LASTEXITCODE
