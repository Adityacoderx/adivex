@echo off
setlocal EnableExtensions DisableDelayedExpansion
rem Local Windows x64 installation. No service, persistent environment changes or elevation.
set "G_RELEASE=13.4.1"
set "G_BASE=%~d0\Tools\adivex-grafana"
set "G_INSTALL=%G_BASE%\v%G_RELEASE%"
set "G_ASSET=grafana_13.4.1_50820429376_windows_amd64.tar.gz"
set "G_ARCHIVE=%G_BASE%\%G_ASSET%"
set "G_DIGEST=01e7d5df278d1da4d50d26c22dc32d384723cdde177685500e3e2d8fe56a5dbc"
set "G_URL=https://dl.grafana.com/grafana/release/%G_RELEASE%/%G_ASSET%"
set "GF_PATHS_PROVISIONING=%~dp0provisioning"
set "ADIVEX_DASHBOARD_DIR=%~dp0dashboards"
set "GF_PATHS_DATA=%G_BASE%\data"
set "GF_PATHS_LOGS=%G_BASE%\logs"
set "GF_PATHS_PLUGINS=%G_BASE%\plugins"
set "GF_SERVER_HTTP_ADDR=127.0.0.1"
set "GF_SERVER_HTTP_PORT=3000"
set "GF_SERVER_PROTOCOL=http"
set "GF_SERVER_ROOT_URL=http://127.0.0.1:3000/"
set "GF_SECURITY_ADMIN_USER=admin"
set "GF_SECURITY_ADMIN_PASSWORD="
set "GF_AUTH_ANONYMOUS_ENABLED=false"
set "GF_USERS_ALLOW_SIGN_UP=false"
set "GF_ANALYTICS_REPORTING_ENABLED=false"
set "GF_ANALYTICS_CHECK_FOR_UPDATES=false"
set "GF_ANALYTICS_CHECK_FOR_PLUGIN_UPDATES=false"
set "GF_PLUGINS_PREINSTALL_DISABLED=true"
set "GF_DATABASE_TYPE=sqlite3"
set "GF_DATABASE_PATH=%GF_PATHS_DATA%\grafana.db"
if not exist "%ADIVEX_DASHBOARD_DIR%\payments.json" goto incomplete
if not exist "%GF_PATHS_PROVISIONING%\dashboards\adivex.yml" goto incomplete
if not exist "%GF_PATHS_PROVISIONING%\datasources\prometheus.yml" goto incomplete
if not exist "%G_BASE%\" mkdir "%G_BASE%"
if not exist "%G_BASE%\" exit /b 1
if exist "%G_INSTALL%\" goto locate
where.exe tar.exe >nul 2>nul
if errorlevel 1 (
    echo Windows tar.exe is required. No installation changes were made.
    exit /b 1
)
set "G_PENDING=%G_ARCHIVE%.part"
set "G_CHECK=%G_ARCHIVE%"
if exist "%G_ARCHIVE%" goto verify
set "G_CHECK=%G_PENDING%"
set "G_TRY=0"
if not exist "%G_PENDING%" goto transfer
echo Checking the saved partial download...
powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; if ((Get-FileHash -Algorithm SHA256 -LiteralPath $env:G_PENDING).Hash -eq $env:G_DIGEST) { exit 0 }; exit 2"
if not errorlevel 1 goto publish
for %%F in ("%G_PENDING%") do echo Found %%~zF bytes. Resuming Grafana OSS %G_RELEASE%...

:transfer
set /a "G_TRY+=1" >nul
echo Download attempt %G_TRY% of 6
curl.exe --disable --http1.1 --fail --location --proto "=https" --proto-redir "=https" --connect-timeout 25 --speed-limit 1 --speed-time 60 --continue-at - --progress-bar --output "%G_PENDING%" "%G_URL%"
set "G_RC=%ERRORLEVEL%"
if "%G_RC%"=="0" goto verify
if "%G_RC%"=="33" goto no_range
if "%G_RC%"=="36" goto no_range
if "%G_TRY%"=="6" goto stopped
for %%E in (5 6 7 16 18 28 35 52 55 56 92) do if "%G_RC%"=="%%E" goto retry
goto stopped

:retry
echo Transfer interrupted. Retrying from the saved length in 5 seconds...
powershell.exe -NoLogo -NoProfile -NonInteractive -Command "Start-Sleep -Seconds 5"
goto transfer

:no_range
echo Resume unavailable. Keeping the partial download and trying a fresh file.
set "G_CHECK=%G_ARCHIVE%.fresh.part"
curl.exe --disable --http1.1 --fail --location --proto "=https" --proto-redir "=https" --connect-timeout 25 --speed-limit 1 --speed-time 60 --progress-bar --output "%G_CHECK%" "%G_URL%"
set "G_RC=%ERRORLEVEL%"
if not "%G_RC%"=="0" goto stopped

:verify
echo Checking the official archive SHA-256...
powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; if ((Get-FileHash -Algorithm SHA256 -LiteralPath $env:G_CHECK).Hash -ne $env:G_DIGEST) {throw ('Checksum mismatch. No extraction. Review ' + $env:G_CHECK)}"
if errorlevel 1 exit /b 1
if /i "%G_CHECK%"=="%G_ARCHIVE%" goto extract

:publish
move /y "%G_CHECK%" "%G_ARCHIVE%" >nul
if errorlevel 1 exit /b 1

:extract
set "G_STAGE=%G_BASE%\unpack-%RANDOM%-%RANDOM%"
mkdir "%G_STAGE%"
if errorlevel 1 exit /b 1
echo Extracting Grafana. This can take several minutes.
tar.exe -xzf "%G_ARCHIVE%" -C "%G_STAGE%"
if errorlevel 1 exit /b 1
move "%G_STAGE%" "%G_INSTALL%" >nul
if errorlevel 1 exit /b 1

:locate
set "G_HOME="
if exist "%G_INSTALL%\bin\grafana.exe" set "G_HOME=%G_INSTALL%"
for /d %%D in ("%G_INSTALL%\*") do if exist "%%~fD\bin\grafana.exe" set "G_HOME=%%~fD"
if not defined G_HOME (
    echo Grafana binary missing under "%G_INSTALL%". Review the extracted archive.
    exit /b 1
)
if not exist "%G_HOME%\conf\defaults.ini" goto incomplete
if not exist "%G_HOME%\public\" goto incomplete
if not exist "%GF_PATHS_DATA%\" mkdir "%GF_PATHS_DATA%"
if not exist "%GF_PATHS_DATA%\" exit /b 1
echo Checking stored Prometheus samples for duplicate payments over the last hour...
powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; try { $q=Invoke-RestMethod -Uri 'http://127.0.0.1:9090/api/v1/query' -Method Get -Body @{query='adivex_incident_affected_total[1h]'} -TimeoutSec 7; $seen=$false; foreach($r in $q.data.result) { if ($r.metric.job -eq 'adivex-core' -and $r.metric.failure_type -eq 'duplicate_payment') { $last=$null; foreach ($s in $r.values) { if ($last -ne $s[1]) { $last=$s[1]; $t=[DateTimeOffset]::FromUnixTimeSeconds([long][Math]::Floor([double]$s[0])).ToLocalTime(); Write-Host ($t.ToString('HH:mm:ss') + '  duplicate counter = ' + $last); $seen=$true } } } }; if (-not $seen) { Write-Warning 'No samples for this job in the last hour. Check Prometheus targets.' } } catch { Write-Warning 'Prometheus query failed. Check http://127.0.0.1:9090/targets' }"
echo Grafana user is admin. On first start choose a new local password, separate from PostgreSQL.
echo Dashboard after startup: http://127.0.0.1:3000/d/adivex-payments/payment-reliability
pushd "%G_HOME%"
if errorlevel 1 exit /b 1
powershell.exe -NoLogo -NoProfile -Command "$ErrorActionPreference='Stop'; if (-not (Test-Path -LiteralPath $env:GF_DATABASE_PATH)) { $p=Read-Host 'New Grafana admin password [12+ characters]' -AsSecureString; if ($p.Length -lt 12) { throw 'Please restart with a password of at least 12 characters' }; $env:GF_SECURITY_ADMIN_PASSWORD=[System.Net.NetworkCredential]::new('admin',$p).Password; $p.Dispose() }; try { & '.\bin\grafana.exe' server --homepath $env:G_HOME; $result=$LASTEXITCODE } finally { Remove-Item Env:GF_SECURITY_ADMIN_PASSWORD -ErrorAction SilentlyContinue }; exit $result"
set "G_RESULT=%ERRORLEVEL%"
popd
exit /b %G_RESULT%

:incomplete
echo Missing Grafana files. Keep the full ADIVEX monitoring folder together.
exit /b 1

:stopped
echo Download stopped with curl code %G_RC%. The launcher can be run again.
exit /b %G_RC%
