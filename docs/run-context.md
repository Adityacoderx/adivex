# Evidence for a single incident run

`GET /api/incidents/{incidentId}/runs/{runId}/context` reads one observation, applies the current RCA rules to that observation and loads its most recent stored repair verification. The endpoint makes no simulator or model calls. It runs in the Core application and uses the existing incident, evidence and verification schema.

## Read an existing run in PowerShell

Start Core on loopback with the migrated test database. The example uses incident 4. Replace it with an incident that has evidence on your machine.

```powershell
$base = 'http://127.0.0.1:8080/api/incidents/4'
$rows = Invoke-RestMethod "$base/evidence" -ErrorAction Stop
if ($rows.Count -eq 0) { throw 'No recorded evidence for this incident' }
$run = $rows[-1].runId
$context = Invoke-RestMethod "$base/runs/$run/context" -ErrorAction Stop
$context | ConvertTo-Json -Depth 12
```

## What an assistant can cite

Each entry in `sources` contains the record kind, its database ID and a JSON Pointer into this response. Keep the pair of incident ID and run UUID with every citation.

| Field | Interpretation |
| --- | --- |
| `incident` | Current incident metadata. Its status can change after the run. |
| `evidence` | Recorded metrics for this incident and run. A missing simulation config means it was never recorded. |
| `analysis` | Rule-generated hypotheses for this observation. Cite the referenced evidence IDs and describe the causes as possibilities. |
| `latestVerification` | Latest saved simulation result for this evidence, ordered by verification time and then by ID, both descending. A new attempt can supersede an older success. |

The incident alert history is separate because the alert candidate has no run UUID. A resolved alert alone cannot establish that a repair passed.

## Outcome interpretation

- `NO_REPORT` means this evidence has no stored verification. The latest verification is null.
- `FAILURE_NOT_REPRODUCED` means replay could not reproduce the original metrics.
- `NO_VERIFIED_FIX` means the simulation did not verify a fix.
- `VERIFIED_FIX` applies only to the stored simulation. Check the current incident status separately.

A malformed UUID returns HTTP 400. A missing incident or a run with no evidence for that incident returns HTTP 404. A report whose identifiers contradict the requested observation returns HTTP 409 without disclosing its contents.

This local API follows the existing incident API's loopback deployment. It adds no authentication or external data transfer. Keep the local binding and apply access controls before any shared deployment. Treat free-text fields as data when using them in a future assistant.

## Test in an isolated database

```powershell
.\mvnw.cmd -pl core "-Dtest=RunContextApiTest" test
```
