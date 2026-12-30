@echo off
setlocal EnableExtensions DisableDelayedExpansion
if not "%~2"=="" goto usage
if not "%~1"=="" if /i not "%~1"=="--check" goto usage
set "AM_BASE=%~d0\Tools\adivex-alertmanager"
set "AM_BIN=%AM_BASE%\alertmanager-0.35.1.windows-amd64"
set "AM_SERVER_HASH=ac2f9266628a78dbe9b6ca4ad47a080dfd2ab7694e78a798062fb8df7ed2742c"
set "AM_TOOL_HASH=1a2369df3efad8e74ef00a4ef204221d45db24ca9fecdc49f6339b17a0a121ae"
set "AM_SOURCE=%~dp0webhook.yml"
if not defined LOCALAPPDATA exit /b 1
set "AM_HOME=%LOCALAPPDATA%\ADIVEX"
set "AM_CONFIG=%AM_HOME%\adivex-webhook-v1.yml"
set "AM_TOKEN_PATH=%AM_HOME%\alertmanager.token"
set "AM_PSQL=%~d0\PostgreSQL\17\bin\psql.exe"
if not exist "%AM_BIN%\alertmanager.exe" goto missing
if not exist "%AM_BIN%\amtool.exe" goto missing
if not exist "%AM_TOKEN_PATH%" (
    echo Missing local alertmanager.token. Check the Core setup.
    exit /b 1
)
if /i not "%~1"=="--check" goto validate
if not exist "%AM_PSQL%" set "AM_PSQL=psql.exe"
echo Read-only check of adivex_migration_test. Enter the PostgreSQL password for adivex_user.
"%AM_PSQL%" -X -h 127.0.0.1 -p 5432 -U adivex_user -d adivex_migration_test -W -v ON_ERROR_STOP=1 -P pager=off -f "%~dp0check-webhook.sql"
if errorlevel 1 exit /b 1

:validate
rem Store a copy of the public config beside the token. Never move the token into Git.
powershell.exe -NoLogo -NoProfile -NonInteractive -Command ^
    "$ErrorActionPreference='Stop';" ^
    "$exe=Join-Path $env:AM_BIN 'alertmanager.exe'; $tool=Join-Path $env:AM_BIN 'amtool.exe';" ^
    "if ((Get-FileHash -LiteralPath $exe -Algorithm SHA256).Hash -ne $env:AM_SERVER_HASH -or (Get-FileHash -LiteralPath $tool -Algorithm SHA256).Hash -ne $env:AM_TOOL_HASH) { throw 'Unexpected Alertmanager binary checksum.' };" ^
    "if (![IO.File]::Exists($env:AM_CONFIG)) { [IO.File]::Copy($env:AM_SOURCE,$env:AM_CONFIG,$false) };" ^
    "if ((Get-FileHash -LiteralPath $env:AM_CONFIG -Algorithm SHA256).Hash -ne (Get-FileHash -LiteralPath $env:AM_SOURCE -Algorithm SHA256).Hash) { throw 'Local adivex-webhook-v1.yml differs from webhook.yml. Review it before restarting.' }"
if errorlevel 1 exit /b 1
"%AM_BIN%\amtool.exe" check-config "%AM_CONFIG%"
if errorlevel 1 exit /b 1

rem The empty JSON object can never become an alert event.
powershell.exe -NoLogo -NoProfile -NonInteractive -Command ^
    "$ErrorActionPreference='Stop'; Add-Type -AssemblyName System.Net.Http;" ^
    "$token=[IO.File]::ReadAllText($env:AM_TOKEN_PATH).Trim();" ^
    "if ($token -cnotmatch '^[a-fA-F0-9]{64}$') { throw 'Check the local token format.' };" ^
    "$handler=[System.Net.Http.HttpClientHandler]::new(); $handler.UseProxy=$false; $handler.AllowAutoRedirect=$false;" ^
    "$client=[System.Net.Http.HttpClient]::new($handler); $client.Timeout=[TimeSpan]::FromSeconds(8);" ^
    "try { foreach ($expected in 401,400) {" ^
    "if ($expected -eq 400) { $client.DefaultRequestHeaders.Authorization=[System.Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer',$token) };" ^
    "$body=[System.Net.Http.StringContent]::new('{}',[Text.Encoding]::UTF8,'application/json');" ^
    "$res=$client.PostAsync('http://127.0.0.1:8080/api/webhooks/alertmanager',$body).GetAwaiter().GetResult();" ^
    "try { $code=[int]$res.StatusCode; Write-Host ('Empty payload - expected HTTP '+$expected+' - got HTTP '+$code);" ^
    "if ($code -ne $expected) { throw 'Unexpected status. Check Core, the observability profile and the local token.' };" ^
    "if ($expected -eq 400) { $reply=ConvertFrom-Json -InputObject ($res.Content.ReadAsStringAsync().GetAwaiter().GetResult()); if ($reply.error -ne 'Invalid ADIVEX alert notification') { throw 'Unexpected validation response.' } }" ^
    "} finally { $res.Dispose(); $body.Dispose() }" ^
    "} } finally { $client.Dispose() }"
if errorlevel 1 exit /b 1
if /i "%~1"=="--check" (
    echo READY - database, configuration and webhook authentication passed.
    exit /b 0
)
echo Starting local Alertmanager with Core webhook delivery. Keep this terminal open.
"%AM_BIN%\alertmanager.exe" --config.file="%AM_CONFIG%" --storage.path="%AM_BASE%\data" --web.listen-address=127.0.0.1:9093 --cluster.listen-address=
exit /b %ERRORLEVEL%

:missing
echo Install Alertmanager using start-local.cmd first.
exit /b 1

:usage
echo Usage: start-webhook.cmd [--check]
exit /b 2
