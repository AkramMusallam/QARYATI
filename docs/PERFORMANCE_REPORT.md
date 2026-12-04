# Qaryati performance evaluation

## Workloads

| Workload | Requests | Load |
| --- | --- | --- |
| Read-heavy | Paginated listing and sorting, Arabic search, governorate statistics | 60 s ramp, peak 50 virtual users (VUs), 300 ms pause per iteration |
| Authenticated writes | Log in once, create a uniquely named village, then update its elevation and verify the returned ID and value | 45 s ramp, peak 25 VUs, 500 ms pause per iteration |
| Village detail | Repeatedly request `GET /api/v1/villages/1` | 20 VUs for 30 s per run, 50 ms pause per request, three runs per cache setting |

Each run starts from a fresh Docker Compose project with a dedicated MySQL volume. The seed script creates 100 synthetic villages across four governorates. Listing, search, and statistics checks verify the returned data. Read-heavy and detail measurements run before writes to keep the fixture set unchanged. Fixtures and writes supply coordinates, so the workload makes zero calls to geocoding. The inbound rate limit is disabled in the benchmark container to measure application and database behavior under load. The write summary includes the one setup login request.

## Cache comparison (bottleneck & optimization)

**Observed limitation and root cause:** Repeated reads of a village profile (`GET /api/v1/villages/{id}`) open a read-only database transaction and execute a JPA lookup against MySQL on every request, even though village profiles change infrequently compared to reads. Under 20 concurrent VUs, this repeated database round-trip produced a median latency of 5.81 ms average and 9.31 ms p95.

**Optimization applied:** Enable Spring's Caffeine cache (`villages`, `maximumSize=1000`, `expireAfterWrite=24h`) on `getVillageById`, with automatic cache eviction (`@CacheEvict`) whenever village data is created, updated, or deleted. The comparison switches between Spring's no-op cache (`none`) and Caffeine (`caffeine`) using the same app artifact and database, so the cache implementation is the sole variable under test.

The runner recreates only the benchmark application container for every round, runs the same five-second warm-up, and checks the active cache implementation through Actuator. Round order is off/on, on/off, then off/on to reduce the effect of ordering. This measures repeated access to a single village on one machine with paced clients. The read-heavy workload exercises different endpoints. The write workload measures the application and database path with coordinates supplied.

## Measured results

Run on 28 November 2026 from `AKRAM` on `main-AKRAM-MUSALLAM` (`ac98fcf`) with the workspace's Java 23 Maven setting. Maven 3.9.16 built the snapshot with Java 23.0.1 and passed all nine tests. The benchmark used k6 2.4.0 on Windows, Temurin 23.0.2 and MySQL 8.0.46 in Docker Desktop.

| Workload | Requests | Average | p95 | Requests/s | HTTP errors |
| --- | ---: | ---: | ---: | ---: | ---: |
| [Read-heavy](../k6/results/read-heavy.json) | 14,697 | 6.56 ms | 12.05 ms | 244.15 | 0% |
| [Authenticated writes](../k6/results/write-authenticated.json) | 2,181 | 30.52 ms | 45.79 ms | 47.50 | 0% |

All response checks passed. The write workload completed 1,090 create/update pairs and one setup login.

### Repeated village-detail reads

| Round | Cache | Requests | Average | p95 | Requests/s | HTTP errors |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| [1](../k6/results/detail-none-1.json) | Off | 10,629 | 5.81 ms | 9.31 ms | 353.65 | 0% |
| [1](../k6/results/detail-caffeine-1.json) | Caffeine | 11,158 | 3.25 ms | 5.61 ms | 371.42 | 0% |
| [2](../k6/results/detail-none-2.json) | Off | 10,654 | 5.73 ms | 9.23 ms | 354.51 | 0% |
| [2](../k6/results/detail-caffeine-2.json) | Caffeine | 11,184 | 3.06 ms | 6.16 ms | 372.46 | 0% |
| [3](../k6/results/detail-none-3.json) | Off | 10,589 | 5.93 ms | 10.19 ms | 352.34 | 0% |
| [3](../k6/results/detail-caffeine-3.json) | Caffeine | 11,112 | 3.44 ms | 6.28 ms | 370.04 | 0% |

Using the median of the three run summaries in each mode, Caffeine reduced the average from **5.81 ms** to **3.25 ms** (44.1%) and p95 from **9.31 ms** to **6.16 ms** (33.9%). Throughput rose from 353.65 to 371.42 requests/s (5.0%).

The measured differences are consistent with the cost of repeated database access in the uncached detail path. On a cache hit, the existing Caffeine cache serves the same village DTO without repeating the JPA lookup. The throughput gain reflects this paced workload on a single machine.

## Reproduce

Run from the `AKRAM` project root using PowerShell, Docker Desktop with Docker Compose, a JDK that matches `pom.xml`, Maven, and k6. The benchmark application binds only to `127.0.0.1:18083`. Its Compose file is `k6/compose.yml`. The runner creates a uniquely named project and removes that project's containers and test volume in its cleanup step.

```powershell
$snapshot = Join-Path ([IO.Path]::GetTempPath()) ('qaryati-bench-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $snapshot | Out-Null
Copy-Item -LiteralPath 'pom.xml', 'src' -Destination $snapshot -Recurse
Push-Location $snapshot
try {
    mvn -B -ntp package
    if ($LASTEXITCODE -ne 0) { throw 'Maven build failed.' }
} finally {
    Pop-Location
}
$env:K6_ADMIN_PASSWORD = Read-Host 'Password of the seeded benchmark admin'
try {
    .\k6\run.ps1 -JarPath (Join-Path $snapshot 'target/AKRAM-1.0.0-SNAPSHOT.jar')
} finally {
    Remove-Item Env:K6_ADMIN_PASSWORD -ErrorAction SilentlyContinue
}
```

The disposable database uses the admin fixture from the Flyway migrations. The fixture password is documented in [`PasswordHashingTest`](../src/test/java/com/qaryati/security/PasswordHashingTest.java). The runner writes new summaries under `target/k6-results/` by default. The local summaries linked above record the submission run and are also published in [`k6/results` on GitHub (`main-AKRAM-MUSALLAM`)](https://github.com/AkramMusallam/QARYATI/tree/main-AKRAM-MUSALLAM/k6/results).
