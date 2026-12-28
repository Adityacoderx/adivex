@echo off
setlocal EnableExtensions DisableDelayedExpansion
rem Local Windows x64 launcher. Keep the ZIP, binaries and TSDB outside the checkout.
set "HOME_DIR=%~d0\Tools\adivex-prometheus"
set "CONFIG=%~dp0prometheus.yml"
set "VERSION=3.13.7"
set "PACKAGE=prometheus-%VERSION%.windows-amd64"
set "BIN=%HOME_DIR%\%PACKAGE%"
set "ADIVEX_PROM_ZIP=%HOME_DIR%\%PACKAGE%.zip"
set "ADIVEX_PROM_SHA256=425a8f6abe9c251f3534803b45db1af59bda57449e2c294df3250b78085546a8"
set "DOWNLOAD=https://github.com/prometheus/prometheus/releases/download/v%VERSION%/%PACKAGE%.zip"
if not exist "%CONFIG%" (
    echo Missing "%CONFIG%". Extract both files together.
    exit /b 1
)
if not exist "%HOME_DIR%\" mkdir "%HOME_DIR%"
if not exist "%HOME_DIR%\" exit /b 1
if exist "%BIN%\prometheus.exe" if exist "%BIN%\promtool.exe" goto validate
if exist "%BIN%\" (
    echo Incomplete installation at "%BIN%". Review this directory before retrying.
    exit /b 1
)
if exist "%ADIVEX_PROM_ZIP%" goto verify
echo Downloading Prometheus %VERSION% for Windows x64...
curl.exe --fail --location --proto "=https" --proto-redir "=https" --retry 2 --connect-timeout 20 --output "%ADIVEX_PROM_ZIP%.part" "%DOWNLOAD%"
if errorlevel 1 exit /b 1
move /y "%ADIVEX_PROM_ZIP%.part" "%ADIVEX_PROM_ZIP%" >nul
if errorlevel 1 exit /b 1

:verify
echo Checking the official SHA-256 before extraction...
powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; $zip=$env:ADIVEX_PROM_ZIP; if ((Get-FileHash -Algorithm SHA256 -LiteralPath $zip).Hash -ne $env:ADIVEX_PROM_SHA256) { throw ('Checksum mismatch. Do not use this archive. Check ' + $zip) }; Expand-Archive -LiteralPath $zip -DestinationPath (Split-Path -Parent $zip) -ErrorAction Stop"
if errorlevel 1 exit /b 1

:validate
"%BIN%\promtool.exe" check config "%CONFIG%"
if errorlevel 1 exit /b 1
echo Starting Prometheus. After the first scrape, check http://127.0.0.1:9090/targets
echo Press Ctrl+C to stop this local server.
"%BIN%\prometheus.exe" --config.file="%CONFIG%" --storage.tsdb.path="%HOME_DIR%\data" --web.listen-address=127.0.0.1:9090
exit /b %ERRORLEVEL%
