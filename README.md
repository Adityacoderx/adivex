# ADIVEX
Agentic Diagnostics, Intelligence, Verification & Execution

**One Failure. Multiple Futures. One Verified Fix.**

Day 1 prototype by Aditya Nadhediya • 13 December 2026

## First experiment

A payment commits but its response gets lost for every fifth order. A timeout leaves the caller uncertain about the outcome. Repeat the same 100 orders with a fresh in-memory ledger per strategy.

| Strategy | Acknowledged | Charges | Extra charges |
|---|---:|---:|---:|
| Baseline | 80 | 100 | 0 |
| Retry once | 100 | 120 | 20 |
| Retry with the original order ID | 100 | 100 | 0 |

An idempotent operation can be repeated without changing its intended effect. Here a HashSet tracks order IDs. A repeated insertion returns false, so the retry skips the second charge. The set is local to one sequential run. Durable storage and concurrent requests remain future work.

## Quick start on Windows

Install a full JDK 21. Extract the ZIP, open the folder containing pom.xml in VS Code, and start PowerShell there. The first experiment runs offline.

~~~powershell
java -version
javac -version
java .\payment-demo\src\main\java\dev\adivex\Replay.java
~~~

To run all six JUnit tests and package both apps, use the included Maven wrapper. The first build needs internet access.

~~~powershell
.\mvnw.cmd clean package
~~~

In one terminal start Payment Demo.

~~~powershell
java -Xmx192m -jar .\payment-demo\target\payment-demo-0.1.0-SNAPSHOT.jar
~~~

In another terminal start Core.

~~~powershell
java -Xmx192m -jar .\core\target\core-0.1.0-SNAPSHOT.jar
~~~

Open [the tournament](http://127.0.0.1:8080/tournament). Core calls Payment Demo on port 8081 sequentially. Expect IDEMPOTENT_RETRY. Core recommends the first candidate with 100 acknowledgements, 100 charges, no missing orders and no duplicates. It returns NONE if both fail. Stop each app with Ctrl+C.

Health checks are available at /actuator/health on both ports. Keep both apps on loopback. This is a deterministic simulation with no real payments, AI, external changes or measured network timeouts.

## Practice

1. Predict the three rows if every tenth response is lost. Change the divisor in Replay.java, run the offline command and compare. Restore 5 before running tests.
2. Explain why the number of acknowledgements alone is insufficient.
3. Use Git locally after reviewing the files.

~~~powershell
git init -b main
git add .
git status
git commit -m "Build a repeatable payment replay and reject duplicate charges"
~~~

## Target milestones

- Dec 13–16 — Replay, REST contract, negative tests and a saved incident snapshot.
- Dec 17–22 — Separate timeout and duplicate scenarios. Add controlled delays, bounded retries, SQL idempotency and concurrency tests.
- Dec 23–27 — Reproduce connection exhaustion using a small PostgreSQL pool. Compare pool sizing with reliable connection release.
- Dec 28–31 — Add Micrometer, Prometheus and Grafana. Record latency, throughput, errors and resource use per run.
- Jan 1–5 — Add Python LangGraph and LangChain with cited runbooks, pgvector and read-only MCP tools. Use fixtures until an API budget is approved.
- Jan 6–9 — Generate Proof of Repair reports, test approval gates and index verified outcomes only.
- Jan 10–12 — Add a small React comparison view and CI. Prioritize reproducibility over UI polish.
- Jan 13–14 — Repeat all scenarios from a clean checkout, record a demo and target v1.0.0. Reserve Jan 15 for fixes.

Daily budget is three project hours, 90 minutes of Java DSA and 30 minutes of CS fundamentals.
