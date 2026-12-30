# Local Alertmanager

Prometheus evaluates the existing payment rules and sends firing and resolved alerts to Alertmanager on the loopback interface. The receiver `adivex-local` has no notification integration. This stage lets you inspect delivery before adding the Spring Boot webhook. No database writes or real payments are needed for this check.

## Start on Windows x64

Use the existing Prometheus 3.13.7 installation. Start from the repository root in two separate PowerShell terminals. If Prometheus was already running, restart it once to load the changed configuration. Leave Core stopped for the initial outage test.

1. Run `.\monitoring\alertmanager\start-local.cmd` in the first terminal. The launcher checks the Prometheus config and rule tests, installs Alertmanager 0.35.1 on first use, checks the downloaded archive and both executables, and validates the route with amtool. Keep this terminal open.
2. Run `.\monitoring\prometheus\start-local.cmd` in the second terminal. Keep this terminal open too.
3. In [Prometheus](http://127.0.0.1:9090/alerts), wait for `AdivexCoreUnavailable` to fire. The rule has a one-minute hold. Allow about 90 seconds for discovery, evaluation and delivery.
4. Refresh [Alertmanager](http://127.0.0.1:9093/). Check for `AdivexCoreUnavailable` with job `adivex-core` and severity `critical`.
5. To test recovery, start Core with the observability profile and test database. Confirm the [Core target](http://127.0.0.1:9090/targets) is up. Within a few evaluation cycles, the Prometheus rule should turn inactive and the alert should disappear from the active Alertmanager list.

## Troubleshoot a missing alert

Use a third PowerShell terminal. These checks only read local state.

```powershell
curl.exe -fsS http://127.0.0.1:9093/-/ready
(Invoke-RestMethod 'http://127.0.0.1:9090/api/v1/alertmanagers').data.activeAlertmanagers
Invoke-RestMethod 'http://127.0.0.1:9093/api/v2/alerts' | ConvertTo-Json -Depth 8
```

The active destination should be `http://127.0.0.1:9093/api/v2/alerts`. If that URL is missing, check which configuration Prometheus loaded. If Core is already healthy, the outage alert should be absent.

## Local files and ports

For an E-drive checkout, the launcher keeps downloads, binaries and state in `E:\Tools\adivex-alertmanager`. Rerun the launcher after a dropped connection to resume. A checksum mismatch stops installation. Check the [official downloads](https://prometheus.io/download/#alertmanager) before retrying. Keep runtime files out of Git.

The UI and API are unauthenticated and bound to 127.0.0.1 on port 9093. Cluster listening is disabled. Use Ctrl+C to stop each launcher. This local test does not configure email, chat messages or a webhook.
