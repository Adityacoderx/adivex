# ADIVEX payment reliability

Start Core with the observability profile and keep the local Prometheus server running. Check [Prometheus targets](http://127.0.0.1:9090/targets) for an active `adivex-core` target. In a new PowerShell terminal at the project root, run the following command.

```powershell
.\monitoring\grafana\start-local.cmd
```

The launcher uses Windows x64, built-in Windows PowerShell, curl.exe and tar.exe. The first run downloads [Grafana OSS for Windows](https://grafana.com/grafana/download?edition=oss&platform=windows) 13.4.1, verifies the published archive checksum before extraction and starts the server on 127.0.0.1 port 3000. With a checkout on E drive, the local installation, SQLite database and logs live in `E:\Tools\adivex-grafana`. Keep that directory private and outside Git.

At the first password prompt choose a new password of at least 12 characters. Keep it separate from the database credentials. Sign in as `admin` and open [Payment reliability](http://127.0.0.1:3000/d/adivex-payments/payment-reliability). You can also find it in Dashboards under ADIVEX. Leave the console open. Stop with Ctrl+C. Use the same launcher next time.

## Reading the dashboard

- The launcher prints changes in the past hour of stored duplicate samples. A jump from 300 to 900 shows 600 additional simulated duplicate charges. An intermediate value of 600 will appear here only if a sample captured it.
- Duplicate detections count committed evidence observations. A single incident can have several observations. All application counters reset when Core restarts. The default dashboard range covers 30 minutes and refreshes every 15 seconds.
- The payment API panel counts POST requests to `/api/payments`. Calling the separate simulation endpoint can increase incident metrics while those payment API counters stay at zero.
- For missing data, check the target health, the selected time range and the local Prometheus address. To check the current duplicate total directly in Prometheus, run the following query.

```promql
adivex_incident_affected_total{job="adivex-core",failure_type="duplicate_payment"}
```

Edit `dashboards/payments.json` to change this provisioned dashboard. To experiment through the Grafana UI, save a separate copy.
