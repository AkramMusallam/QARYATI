# Qaryati (قريتي) — Palestinian Villages Knowledge Platform

Versioned REST backend (`/api/v1`) built with **Java 23**, **Spring Boot 3.3.4**, **MySQL 8**, and **Flyway (`V1`–`V6`)** for organizing structured knowledge on Palestinian villages: identity & historical names, geography, dated population history, historical timeline & landmarks, local economy, and supporting public facilities.  
*Advanced Software Engineering (Fall 2026, Dr. Amjad AbuHassan) · Branch: `main-AKRAM-MUSALLAM`*

## Quick Start

**Docker Compose (recommended):**
```powershell
Copy-Item .env.example .env          # Optional: customize secrets/credentials
docker compose up -d --build         # Runs prod profile on :8080, MySQL 8 on host :3307
Invoke-RestMethod http://localhost:8080/actuator/health
```
- Swagger UI: `http://localhost:8080/swagger-ui.html` · Stop: `docker compose down` (add `-v` to wipe DB volume).
- **Default Admin Login** (Flyway `V3`/`V4`, via `POST /api/v1/auth/login`): username `admin`, password `admin123` *(rotate before production)*.

**Local development (JDK 23 + Maven Wrapper):**
```powershell
.\mvnw.cmd spring-boot:run           # Or run QaryatiApplication in IntelliJ (./mvnw on Linux/macOS; default profile: dev)
```
- With Docker Desktop running, `dev` mode automatically starts MySQL via `docker-compose.dev.yml` (no manual `docker compose` needed) and opens the Swing desktop GUI.

**Tests & Profiles:**
```powershell
.\mvnw.cmd test                      # Unit (JUnit 5/Mockito) + Integration/OpenAPI (MockMvc on H2, mocked geocoder)
```
- Profiles: `dev` (default, SQL logs, `300` req/min), `prod` (Docker, headless, root log `WARN`, `200` req/min), `test` (H2 MySQL mode, `ddl-auto: create-drop`, Flyway off, `500` req/min). MySQL/Flyway compatibility is verified via clean `docker compose down -v` + `up -d --build`.

## Architecture & Stack

```mermaid
flowchart LR
    Client["Client / Swagger / API-Dog"] --> Filters["Correlation ID, Rate-Limit & JWT Filters"]
    Filters --> Controllers["REST Controllers (/api/v1)"]
    Controllers --> Services["Services & Caffeine Cache"]
    Services --> JPA["Spring Data JPA & Specifications"]
    Services --> SQL["VillageRawSqlRepository (JdbcTemplate)"]
    Services --> Geo["GeolocationService → Nominatim Adapter"]
    Geo --> OSM["OpenStreetMap Nominatim"]
    JPA --> DB[("MySQL 8 + Flyway")]
    SQL --> DB
```

| Layer / Package | Tech & Responsibility | Why (Quality Attributes) |
| --- | --- | --- |
| **HTTP** (`controller`, `dto`, `exception`) | Spring Boot 3.3.4, Jakarta Validation, `GlobalExceptionHandler` | Static typing, strict DTO boundary, uniform validation & error contracts. |
| **Domain** (`service`, `mapper`) | Service layer, Caffeine cache, `GeolocationService` port/adapter | Cohesive business rules, clear `@Transactional` boundaries, swappable geocoder. |
| **Data** (`entity`, `repository`, `specification`) | MySQL 8, Flyway `V1`–`V6`, JPA + `JdbcTemplate` (`VillageRawSqlRepository`) | DB-level FK/unique integrity, concise CRUD/filtering, tunable native SQL analytics & Haversine queries. |
| **Security & Ops** (`security`, `config`) | Spring Security, JJWT 0.12.3, BCrypt, Resilience4j 2.2.0, Docker | Stateless auth for scaling, bounded retries, per-IP throttling, reproducible multi-stage builds. |

## Database Schema (ERD)

```mermaid
erDiagram
    VILLAGES ||--o{ VILLAGE_NAMES : has
    VILLAGES ||--o{ POPULATION_RECORDS : records
    VILLAGES ||--o{ HISTORICAL_EVENTS : records
    VILLAGES ||--o{ LANDMARKS : contains
    VILLAGES ||--o{ ECONOMY_ITEMS : describes
    VILLAGES ||--o{ PUBLIC_FACILITIES : lists
    VILLAGES ||--o{ VILLAGE_CORRECTIONS : tracks

    VILLAGES {
        bigint id PK
        varchar current_name_ar
        varchar current_name_en
        varchar governorate
        double latitude
        double longitude
    }
    VILLAGE_NAMES {
        bigint id PK
        bigint village_id FK
        varchar name
        varchar language
        varchar name_type
    }
    POPULATION_RECORDS {
        bigint id PK
        bigint village_id FK
        int population_value
        int reference_year
        varchar source_information
        bigint version
    }
    HISTORICAL_EVENTS {
        bigint id PK
        bigint village_id FK
        varchar title
        int event_year
        varchar source_reference
        bigint version
    }
    LANDMARKS {
        bigint id PK
        bigint village_id FK
        varchar name
        varchar category
        varchar source_reference
    }
    ECONOMY_ITEMS {
        bigint id PK
        bigint village_id FK
        varchar name
        varchar category
    }
    PUBLIC_FACILITIES {
        bigint id PK
        bigint village_id FK
        varchar name
        varchar facility_type
    }
    VILLAGE_CORRECTIONS {
        bigint id PK
        bigint village_id FK
        bigint target_id
        bigint target_version
        varchar field
        int previous_value
        int proposed_value
        varchar evidence_url
        varchar status
    }
    USERS {
        bigint id PK
        varchar username UK
        varchar password
        varchar role
    }
```

- **Flyway (`V1`–`V6` schema + `V7` seed, Hibernate `ddl-auto: validate`)**: `V1` baseline (`system_info`), `V2` core village/name/population schema (`ON DELETE CASCADE`), `V3`–`V4` `users` + dev admin seed + `uk_population_village_year (village_id, reference_year)`, `V5` events/landmarks/economy/facilities + 9 B-tree indexes, `V6` `@Version` optimistic locking & `village_corrections` *(bonus)*, and `V7` idempotent seed (`db/seed`, 200 Palestinian villages + domain records; excluded in `test` and k6 profiles).
- **Auditing, Transactions & SQL**: Domain entities extend `AuditableEntity` (`createdBy`, `createdAt`, `lastModifiedBy`, `lastModifiedAt`). Multi-step writes run in `@Transactional` (external Nominatim calls execute *before* DB writes); `VillageRawSqlRepository` runs parameterized native SQL for governorate rollups, village analytics, and Haversine nearby queries.

## Conflicting Data Handling Policy

- **No silent population overwrites**: Population is stored as dated rows (`referenceYear` `1800`–`2100`, `populationValue >= 0`, mandatory `sourceInformation`). Service checks and `uk_population_village_year` reject duplicate village-year inserts with `409 Conflict`.
- **Multi-source provenance**: Alternative/historical names append to `village_names` instead of overwriting current names; `historical_events` and `landmarks` retain per-record `sourceReference`.
- **Controlled historical edits**: Direct `PUT` on `population_records` and `historical_events` is `ADMIN`-only. Both carry `@Version` optimistic locking (`409 Conflict` on stale updates). Signed-in `USER`s propose evidence-backed changes via `/api/v1/corrections`.
- **Missing & incomplete data**: Optional attributes stay `null` (never fabricated). Failed/empty geocoding saves `null` coordinates; `PUT /api/v1/villages/{id}` keeps stored coordinates if `currentNameAr` is unchanged; nearby search returns `[]`; population comparison distinguishes `null` (no record) from `0`.

## API, Auth & Security

All endpoints live under `/api/v1` (UTF-8 JSON; `200`/`201`/`204`; `GET /api/v1/villages` supports `search`, `governorate`, `page`, `size`, `sort=field,asc|desc`).

| Role | Allowed Operations (from [`SecurityConfig.java`](src/main/java/com/qaryati/config/SecurityConfig.java)) |
| --- | --- |
| **Public** | `POST /api/v1/auth/login`, `GET /api/v1/villages/**` (list, detail, analytics, nearby, stats, comparison), `GET /api/v1/{child}/village/{id}`, `/actuator/health/**`, Swagger/OpenAPI |
| **`USER`** | Public + `POST`/`PUT` villages, `POST` all child records, `PUT` landmarks/economy/facilities, `POST /api/v1/corrections`, `GET /api/v1/corrections/mine` |
| **`ADMIN`** | `USER` + `PUT` population records & historical events, all `DELETE /api/v1/**`, `GET /api/v1/corrections/review`, `PUT /api/v1/corrections/{id}/decision` |

- **Default Admin Account**: Seeded by Flyway `V3`/`V4` (`POST /api/v1/auth/login`) — username `admin`, password `admin123` *(rotate before production)*.
- **Security & Observability**: BCrypt passwords, stateless HS256 JWT (`24h` expiry), strict `CORS_ALLOWED_ORIGINS` allowlist, per-IP inbound rate limiting (`RequestTracingAndRateLimitFilter`, `X-RateLimit-*` headers), and `X-Correlation-Id` MDC logging (secrets/tokens/passwords are never logged). Rotate `JWT_SECRET` (`>= 32` UTF-8 bytes), DB credentials, and the dev `admin` password before exposed deployment.
- **Swagger UI & API-Dog**: Live UI at `http://localhost:8080/swagger-ui.html`, live spec at `/v3/api-docs`, and exported specs at [`docs/openapi.json`](docs/openapi.json) & [`docs/openapi.yaml`](docs/openapi.yaml) (**37 operations**: 13 public, 24 `bearerAuth`). **API-Dog import**: *Settings → Import Data → OpenAPI / Swagger* → upload `docs/openapi.json` (or URL `http://localhost:8080/v3/api-docs`), call `POST /api/v1/auth/login`, and set the returned `token` as Bearer Auth.
- **Error Format**: `GlobalExceptionHandler` returns `{"timestamp", "status", "message"}` (adding `"errors": {"field": "reason"}` on `400` validation failures and `"correlationId"` on `429`) across `400`, `401`, `403`, `404`, `409`, `429`, and `500`.

## External Geocoding (OpenStreetMap Nominatim)

- Isolated behind `GeolocationService` (`NominatimGeolocationServiceImpl`), called on village create/rename when coordinates are omitted.
- **Policy & Resilience**: Global fair `ReentrantLock` enforces `<= 1 req/s` (`NOMINATIM_MIN_INTERVAL_MS=1000`) across all concurrent threads and retries; sends identifying `User-Agent` (`NOMINATIM_USER_AGENT`); caches hits in Caffeine (`geolocations`, `maximumSize=1000, expireAfterWrite=24h`); enforces 5s connect/read timeouts and Resilience4j retry (3 attempts, 2s wait) with empty fallback so outages never fail village saves.
- **Attribution**: Coordinate data **© OpenStreetMap contributors** ([ODbL 1.0](https://www.openstreetmap.org/copyright)), surfaced in `VillageResponseDto.geolocationAttribution` whenever coordinates are present.

## Performance & Caching

- **Caching policy**: Caffeine (`maximumSize=1000, expireAfterWrite=24h`) caches `villages` by ID (evicted via `@CacheEvict` on create/update/delete) and `geolocations` by normalized place name. Paginated searches, analytics, and auth stay uncached to prevent stale results.
- **Workload & setup**: Benchmarked with k6 2.4.0 against a fresh Docker Compose stack ([`k6/compose.yml`](k6/compose.yml), Temurin 23.0.2, MySQL 8.0.46, dedicated volume) seeded with 100 synthetic villages across 4 governorates. Fixtures and writes supply explicit coordinates (zero Nominatim geocoding calls), read workloads run before writes, and inbound rate limiting is disabled to isolate app/DB behavior.
- **Bottleneck & optimization**: Repeated `GET /api/v1/villages/{id}` calls opened a read-only transaction and queried MySQL via JPA on every request (median `5.81 ms` avg / `9.31 ms` p95 at 20 VUs). Comparing Spring's `NoOpCache` (`none`) vs. `Caffeine` on the same JAR/DB across 3 alternating rounds (off/on, on/off, off/on; 5s warm-up each, verified via Actuator) cut median latency by **44.1% avg** and **33.9% p95**:

| Scenario | Load Profile | Requests | Avg | p95 | Throughput | Errors |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| **[Read-heavy](k6/results/read-heavy.json)** (list/sort, Arabic search, gov stats) | 50 VUs, 60s ramp, 300 ms pause | 14,697 | 6.56 ms | 12.05 ms | 244.15 req/s | 0.00% |
| **[Authenticated writes](k6/results/write-authenticated.json)** (login + 1,090 create/update pairs) | 25 VUs, 45s ramp, 500 ms pause | 2,181 | 30.52 ms | 45.79 ms | 47.50 req/s | 0.00% |
| **Detail read — Cache off** (`none`, median ×3: [R1](k6/results/detail-none-1.json)/[R2](k6/results/detail-none-2.json)/[R3](k6/results/detail-none-3.json)) | 20 VUs, 30s, 50 ms pause | 10,629 | **5.81 ms** | **9.31 ms** | 353.65 req/s | 0.00% |
| **Detail read — Caffeine** (median ×3: [R1](k6/results/detail-caffeine-1.json)/[R2](k6/results/detail-caffeine-2.json)/[R3](k6/results/detail-caffeine-3.json)) | 20 VUs, 30s, 50 ms pause | 11,158 | **3.25 ms (-44.1%)** | **6.16 ms (-33.9%)** | 371.42 req/s (+5.0%) | 0.00% |

- *3-round detail breakdown (Avg / p95)*: **Off** — R1 `5.81 / 9.31 ms`, R2 `5.73 / 9.23 ms`, R3 `5.93 / 10.19 ms`; **Caffeine** — R1 `3.25 / 5.61 ms`, R2 `3.06 / 6.16 ms`, R3 `3.44 / 6.28 ms`. Raw JSON results: [`k6/results/`](k6/results/) · [GitHub (`main-AKRAM-MUSALLAM`)](https://github.com/AkramMusallam/QARYATI/tree/main-AKRAM-MUSALLAM/k6/results).
- **Reproduce**: Package the JAR (`.\mvnw.cmd -B -ntp package`), set `$env:K6_ADMIN_PASSWORD` to the seeded benchmark admin password documented in [`PasswordHashingTest.java`](src/test/java/com/qaryati/security/PasswordHashingTest.java), and run [`k6/run.ps1`](k6/run.ps1) (`.\k6\run.ps1 -JarPath target\AKRAM-1.0.0-SNAPSHOT.jar`). The runner uses an isolated Compose project on `127.0.0.1:18083`, writes summaries to `target/k6-results/`, and removes containers/volumes on exit.

## Architecture Decision Records

- **ADR-001 · Layered Monolith + Provider Abstraction**
  - *Decision*: Single Spring Boot layered monolith (`controller → service → repository`) with a port/adapter boundary (`GeolocationService`) for external geocoding.
  - *Rationale*: Tightly coupled village entities share cascading lifecycles and ACID transactions; avoids Hexagonal CRUD mapping boilerplate and Microservices distributed-transaction overhead.
  - *Trade-off*: Modules share one deployment unit, while external geocoders remain independently swappable.
- **ADR-002 · MySQL 8 + Flyway Migrations (`ddl-auto: validate`)**
  - *Decision*: Enforce FKs (`ON DELETE CASCADE`), unique keys (`uk_population_village_year`), and indexes via versioned Flyway SQL (`V1`–`V6`).
  - *Rationale*: Guarantees concurrent data integrity and reproducible schema evolution across dev, CI, and Docker.
  - *Trade-off*: Requires forward-only migrations and Docker MySQL verification alongside fast H2 tests.
- **ADR-003 · Stateless JWT Auth & Role-Based Access Control**
  - *Decision*: BCrypt password hashes, `24h` HS256 Bearer JWTs, and explicit `SecurityConfig` matchers (`ADMIN`-only deletes and direct historical/population updates).
  - *Rationale*: Enables horizontal scaling without session state while protecting historical provenance.
  - *Trade-off*: Issued tokens stay valid until expiry; each authenticated request checks the live user record.
- **ADR-004 · Spring Data JPA + Parameterized Raw SQL (`JdbcTemplate`)**
  - *Decision*: Use JPA/Specifications for CRUD and dynamic filtering, and `VillageRawSqlRepository` for governorate rollups, latest-population analytics, and Haversine spatial queries.
  - *Rationale*: Keeps routine persistence concise while making multi-table aggregates and trigonometric SQL explicit and tunable.
  - *Trade-off*: Column renames in Flyway must stay synchronized with native SQL queries.
- **ADR-005 · Fault-Tolerant Nominatim & Selective Caffeine Caching**
  - *Decision*: Enforce a global 1 req/s limiter + Resilience4j retries + empty fallback outside DB transactions, paired with Caffeine caching for `villages` and `geolocations`.
  - *Rationale*: Protects write availability and DB connections during geocoder outages while cutting repeated detail-read p95 by 33.9%.
  - *Trade-off*: Coordinates may be `null` on outage; multi-instance horizontal scaling would require a distributed cache (e.g., Redis).

## Bonus Features

Optional extensions integrated alongside the core REST backend:
- **Swing Desktop GUI ([`src/main/java/com/qaryati/desktop`](src/main/java/com/qaryati/desktop))**: Local `dev`-only English desktop client (**Qaryati — Palestinian Village Archive**) running in-process against the Spring Boot API (`prod`/Docker and `test` profiles run strictly headless). Start MySQL (`docker compose up -d qaryati-db`) and launch [`QaryatiApplication.main()`](src/main/java/com/qaryati/QaryatiApplication.java) (or `.\mvnw.cmd spring-boot:run`) to browse village profiles, statistics, nearby villages, and population comparisons, or sign in to manage records and corrections within role permissions.
- **Community Corrections Workflow ([`V6__Add_Correction_Workflow.sql`](src/main/resources/db/migration/V6__Add_Correction_Workflow.sql), `/api/v1/corrections/**`)**: Signed-in contributors submit evidence-backed (`http`/`https` `evidenceUrl`) proposals for historical event years or population counts via `POST /api/v1/corrections` and track them via `GET /api/v1/corrections/mine` while published records stay unchanged. Admins inspect submissions via `GET /api/v1/corrections/review` (optional `status` filter) and approve or reject (reason required) via `PUT /api/v1/corrections/{id}/decision`; approval updates the record and source atomically with `@Version` conflict checks (`409 Conflict` if the target changed or was removed) and retains full reviewer/contributor audit metadata.
- **Historical Population Comparison (`GET /api/v1/villages/population-comparison?firstVillageId=1&secondVillageId=2`)**: Public endpoint (also rendered as a side-by-side chart and source table in the desktop GUI) comparing two villages across all recorded years. Explicitly distinguishes `null` (**No record**) from `0` and computes each village's absolute and percentage growth across their earliest and latest shared years (requires `>= 2` shared years; percentage is omitted when the starting count is `0`).

## Environment Variables

Copy [`.env.example`](.env.example) to `.env` for local overrides (`.env` is gitignored). Key variables:

| Variable | Default | Purpose |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `dev` (`prod` in Docker) | Active Spring profile (`dev`, `prod`, `test`) |
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_URL` | `localhost`, `3307`, `qaryati_db` | MySQL connection (`DB_URL` overrides host/port/name) |
| `DB_USERNAME`, `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD` | `qaryati_user` / `qaryati_password` / `root` | MySQL credentials (override in production) |
| `JWT_SECRET`, `JWT_EXPIRATION` | `dev-only-change-me-...`, `24h` | HS256 signing key (`>= 32` UTF-8 bytes) & token TTL |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:8080` | Comma-separated CORS origin allowlist |
| `RATE_LIMIT_ENABLED`, `RATE_LIMIT_RPM` | `true`, `300` (`200` prod) | Per-IP `/api/**` rate limiting |
| `NOMINATIM_BASE_URL`, `NOMINATIM_USER_AGENT`, `NOMINATIM_MIN_INTERVAL_MS` | OSM endpoint, `QaryatiPlatform/1.0 (...)`, `1000` | Nominatim URL, identifying header, global `>= 1000 ms` delay |
