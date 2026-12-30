# Local Core webhook delivery

This is an optional second launcher for the [local Alertmanager setup](README.md).
The two launchers share port 9093 and storage. Run one at a time.

## Before switching

Keep Prometheus running. Use a local Core instance on port 8080 with the
observability profile, ADIVEX_ALERTMANAGER_ENABLED=true and the test database
adivex_migration_test. The Core environment variable ADIVEX_ALERTMANAGER_TOKEN
and the file %LOCALAPPDATA%\ADIVEX\alertmanager.token must contain the same
64 hexadecimal characters. Keep that file private and outside the checkout.

1. In a free PowerShell terminal at the repository root, run
   ` .\monitoring\alertmanager\start-webhook.cmd --check `.
   Type the PostgreSQL password for adivex_user at the psql prompt.
2. Wait for READY. The check reads the V4 and V6 history and tables, verifies
   the Alertmanager binaries and config, and sends two empty JSON objects.
   HTTP 401 without credentials and HTTP 400 with credentials are expected.
   An empty payload cannot create an alert event. The database check covers
   the named test database. Confirm Core uses the same database when starting it.
3. In the Alertmanager terminal only, stop the original process with Ctrl+C.
   Run ` .\monitoring\alertmanager\start-webhook.cmd `. This mode repeats the
   config and HTTP checks. Keep the terminal open.
4. Check readiness with `curl.exe -fsS http://127.0.0.1:9093/-/ready`.
   Generate a fresh payment incident to test actual delivery.

The launcher copies webhook.yml beside the private token as adivex-webhook-v1.yml
and stops if an existing copy differs. Only the four ADIVEX rules with the
adivex-core job route to Core. The default route keeps other alerts local.
A Core outage can also make its own webhook unreachable. This setup has no
independent delivery guarantee while Core is offline.

## Inspect received events

Run this query in the test database after a simulation.

```sql
SELECT id, alert_name, phase, starts_at, received_at, candidate_incident_id
FROM public.alertmanager_events ORDER BY id DESC LIMIT 8;
```

The firing and resolved rows share an alert name, fingerprint and start time.
A resolved alert means the Prometheus condition cleared. Repair verification is
a separate operation. To return to inspection mode, stop the webhook launcher
and run ` .\monitoring\alertmanager\start-local.cmd `.
