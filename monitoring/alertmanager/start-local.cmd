@echo off
setlocal EnableExtensions DisableDelayedExpansion
rem Single-node local development. Archive, tools and state stay outside Git.
set "AM_RELEASE=0.35.1"
set "AM_PACKAGE=alertmanager-%AM_RELEASE%.windows-amd64"
set "AM_BASE=%~d0\Tools\adivex-alertmanager"
set "AM_BIN=%AM_BASE%\%AM_PACKAGE%"
set "AM_ARCHIVE=%AM_BIN%.zip"
set "AM_URL=https://github.com/prometheus/alertmanager/releases/download/v%AM_RELEASE%/%AM_PACKAGE%.zip"
set "AM_DIGEST=89deab50f465f3d7eb79f392d87493ac1972c6ffdefe617c0699458af933cfcf"
set "AM_SERVER_HASH=ac2f9266628a78dbe9b6ca4ad47a080dfd2ab7694e78a798062fb8df7ed2742c"
set "AM_TOOL_HASH=1a2369df3efad8e74ef00a4ef204221d45db24ca9fecdc49f6339b17a0a121ae"
set "AM_CONFIG=%~dp0alertmanager.yml"
set "AM_PROM=%~dp0..\prometheus"
set "AM_PROMTOOL=%~d0\Tools\adivex-prometheus\prometheus-3.13.7.windows-amd64\promtool.exe"
if not exist "%AM_CONFIG%" (
    echo Missing "%AM_CONFIG%".
    exit /b 1
)
if not exist "%AM_PROMTOOL%" (
    echo Day 13 promtool is missing at "%AM_PROMTOOL%".
    exit /b 1
)
"%AM_PROMTOOL%" check config "%AM_PROM%\prometheus.yml"
if errorlevel 1 exit /b 1
"%AM_PROMTOOL%" test rules "%AM_PROM%\tests\payment-alerts.test.yml"
if errorlevel 1 exit /b 1
if exist "%AM_BIN%\" goto validate
if not exist "%AM_BASE%\" mkdir "%AM_BASE%"
if not exist "%AM_BASE%\" exit /b 1
echo Preparing Alertmanager %AM_RELEASE% for Windows x64...
set "AM_PENDING=%AM_ARCHIVE%.part"
set "AM_CHECK=%AM_ARCHIVE%"
if exist "%AM_ARCHIVE%" goto verify
set "AM_CHECK=%AM_PENDING%"
set "AM_TRY=0"
if not exist "%AM_PENDING%" goto transfer
echo Checking the saved partial download...
powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; if ((Get-FileHash -Algorithm SHA256 -LiteralPath $env:AM_PENDING).Hash -eq $env:AM_DIGEST) { exit 0 }; exit 2"
if not errorlevel 1 goto publish
for %%F in ("%AM_PENDING%") do echo Found %%~zF bytes. Resuming Alertmanager %AM_RELEASE%...

:transfer
set /a "AM_TRY+=1" >nul
echo Download attempt %AM_TRY% of 6
curl.exe --disable --http1.1 --fail --location --proto "=https" --proto-redir "=https" --connect-timeout 25 --speed-limit 1 --speed-time 60 --continue-at - --progress-bar --output "%AM_PENDING%" "%AM_URL%"
set "AM_RC=%ERRORLEVEL%"
if "%AM_RC%"=="0" goto verify
if "%AM_RC%"=="33" goto no_range
if "%AM_RC%"=="36" goto no_range
if "%AM_TRY%"=="6" goto stopped
for %%E in (5 6 7 16 18 28 35 52 55 56 92) do if "%AM_RC%"=="%%E" goto retry
goto stopped

:retry
echo Transfer interrupted. Retrying from the saved length in 5 seconds...
powershell.exe -NoLogo -NoProfile -NonInteractive -Command "Start-Sleep -Seconds 5"
goto transfer

:no_range
echo Resume unavailable. Keeping the partial download and trying a fresh file.
set "AM_CHECK=%AM_ARCHIVE%.fresh.part"
curl.exe --disable --http1.1 --fail --location --proto "=https" --proto-redir "=https" --connect-timeout 25 --speed-limit 1 --speed-time 60 --progress-bar --output "%AM_CHECK%" "%AM_URL%"
set "AM_RC=%ERRORLEVEL%"
if not "%AM_RC%"=="0" goto stopped

:verify
echo Checking the official archive SHA-256...
powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; if ((Get-FileHash -Algorithm SHA256 -LiteralPath $env:AM_CHECK).Hash -ne $env:AM_DIGEST) {throw ('Checksum mismatch. No extraction. Review ' + $env:AM_CHECK)}"
if errorlevel 1 exit /b 1
if /i "%AM_CHECK%"=="%AM_ARCHIVE%" goto extract

:publish
move /y "%AM_CHECK%" "%AM_ARCHIVE%" >nul
if errorlevel 1 exit /b 1

:extract
rem A partial extraction must never be treated as an installed release.
powershell.exe -NoProfile -NoLogo -NonInteractive -Command "$ErrorActionPreference='Stop'; $stage=Join-Path $env:AM_BASE ([guid]::NewGuid().ToString('N')); Expand-Archive -LiteralPath $env:AM_ARCHIVE -DestinationPath $stage; [System.IO.Directory]::Move((Join-Path $stage $env:AM_PACKAGE),$env:AM_BIN); [System.IO.Directory]::Delete($stage)"
if errorlevel 1 exit /b 1

:validate
powershell.exe -NoProfile -NoLogo -NonInteractive -Command "$ErrorActionPreference='Stop'; $exe=Join-Path $env:AM_BIN 'alertmanager.exe'; $tool=Join-Path $env:AM_BIN 'amtool.exe'; if ((Get-FileHash -Algorithm SHA256 -LiteralPath $exe).Hash -ne $env:AM_SERVER_HASH -or (Get-FileHash -Algorithm SHA256 -LiteralPath $tool).Hash -ne $env:AM_TOOL_HASH) {throw 'Unexpected binary checksum. Inspect the local Alertmanager installation.'}"
if errorlevel 1 exit /b 1
"%AM_BIN%\amtool.exe" check-config "%AM_CONFIG%"
if errorlevel 1 exit /b 1
echo All configuration checks passed. Starting Alertmanager on http://127.0.0.1:9093/
echo Keep this terminal open. Start Prometheus in another terminal. Ctrl+C stops this process.
"%AM_BIN%\alertmanager.exe" --config.file="%AM_CONFIG%" --storage.path="%AM_BASE%\data" --web.listen-address=127.0.0.1:9093 --cluster.listen-address=
exit /b %ERRORLEVEL%

:stopped
echo Download stopped with curl code %AM_RC%. Run the launcher again to resume.
exit /b %AM_RC%
