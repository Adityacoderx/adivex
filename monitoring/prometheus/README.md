# ADIVEX payment alerts

The local Prometheus server evaluates four rules every 15 seconds. The three payment rules use simulated incident evidence committed by Core. A single run can trigger multiple rules. Do not add the counts together as unique orders.

| Alert | Trigger | First check |
| --- | --- | --- |
| AdivexDuplicateCharges | Duplicate charge counter rose in the last 2 minutes | Compare the original and idempotent retry on the same run. |
| AdivexMissingCharges | Missing charge counter rose in the last 2 minutes | Check the simulation scenario and missing orders. |
| AdivexPaymentTimeout | Missing acknowledgement counter rose in the last 2 minutes | Check for an existing charge before retrying. |
| AdivexCoreUnavailable | No Core target is up, or the job is absent, for 1 minute | Check the target error, observability profile and port 9091. |

## Validate offline

Run these commands from the repository root in Windows PowerShell after installing Prometheus with the Day 13 launcher on drive E.

```powershell
$tool = 'E:\Tools\adivex-prometheus\prometheus-3.13.7.windows-amd64\promtool.exe'
& $tool check config .\monitoring\prometheus\prometheus.yml
& $tool test rules .\monitoring\prometheus\tests\payment-alerts.test.yml
```

The tests supply synthetic samples. They work without running Core, Grafana, PostgreSQL or a Prometheus server.

## Inspect the local server

If Prometheus is already running, stop just that process with Ctrl+C. Start it with the existing launcher to load the new configuration.

```powershell
.\monitoring\prometheus\start-local.cmd
```

Open [Targets](http://127.0.0.1:9090/targets) and [Alerts](http://127.0.0.1:9090/alerts). Keep Core running with the observability profile to check the payment rules. For an isolated demo, use the test database and start payment-demo. Wait for at least two successful scrapes before running the duplicate-payment simulation. A steady value of 900 should stay quiet. An observed change from 900 to 1200 should activate AdivexDuplicateCharges at the next evaluation.

## Interpret the results

- The payment rules use a positive increase as a signal. Use the evidence for exact counts. An increase can be missed before the first sample, or if Core restarts between scrapes.
- An alert can clear when the increase leaves the window or when samples stop. Clearing alone does not prove the original payments were repaired. Check the scrape health and verification report.
- A failed scrape alone does not prove that the application is down. Check connectivity and the management endpoint. A stopped Prometheus server cannot evaluate its own rules.
- These rules are visible in Prometheus. They do not send notifications, create incidents, start investigations or issue payment retries.
