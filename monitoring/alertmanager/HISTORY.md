# Read alert history for an incident

Run Core with the `observability` profile and a database with Flyway V6.
Keep the local loopback binding. Like the incident evidence endpoints,
these GET routes have no login or bearer token requirement. The incoming
[Alertmanager webhook](WEBHOOK.md) has its own authentication and can stay off.
Prometheus, Alertmanager and payment-demo can all stay stopped while you read saved data.

## Example in PowerShell

Replace 4 with an incident ID from your database.

```powershell
$incidentId = 4
$url = "http://127.0.0.1:8080/api/incidents/$incidentId/alerts"
$events = Invoke-RestMethod -Uri "${url}?page=0&size=20"
$events | Format-Table id, alertName, phase, severity, candidateIncidentId, receivedAt
if ($events.Count -gt 0) {
    Invoke-RestMethod -Uri "$url/$($events[0].id)" | ConvertTo-Json
}
```

- The list returns a JSON array ordered by receipt time descending, then event ID descending.
  Page numbers start at 0. The default page size is 20 and the allowed range is 1 to 100.
  New deliveries can move rows between pages.
- An incident without linked events returns an empty list. Unknown incidents, unknown events
  and events belonging to a different incident return HTTP 404. Invalid pagination returns HTTP 400.
- Each row represents a delivery phase. Match alertName, fingerprint and startsAt to pair firing
  and resolved events. Either phase can arrive first. A resolved alert means the rule cleared.
  Check the repair verification report separately to determine whether a fix worked.
- candidateIncidentId records the correlation made at ingestion. Only rows with this candidate
  appear here. A candidate cannot establish which simulation run caused the notification.

## Tests

From the repository root, run `./mvnw.cmd -pl core "-Dtest=AlertHistoryApiTest" test`
for the isolated HTTP tests. They use an in-memory database.

For PostgreSQL, use the migrated local adivex_migration_test database and supply
ADIVEX_DB_PASSWORD privately in the current terminal.
Run `./mvnw.cmd -pl core "-Dtest=AlertHistoryPostgresIT" test`.
The tests check the database name before inserting data and roll back their rows.
