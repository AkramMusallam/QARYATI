# Qaryati (قريتي) — Palestinian Villages Knowledge Platform

Qaryati is an API-centric backend platform for preserving, structuring, and querying reliable knowledge about Palestinian villages. It was developed for the **Advanced Software Engineering** course (Fall 2026, Dr. Amjad AbuHassan) on branch `main-AKRAM-MUSALLAM`.

- [System overview and scope](#system-overview-and-scope)
- [Bonus features](#bonus-features)
- [Architecture and technology stack](#architecture-and-technology-stack)
- [Database schema, data quality, and conflicting data policy](#database-schema-data-quality-and-conflicting-data-policy)
- [REST API and documentation (Swagger UI & API-Dog)](#rest-api-and-documentation-swagger-ui--api-dog)
- [Security, roles, and operations](#security-roles-and-operations)
- [External geocoding (OpenStreetMap Nominatim)](#external-geocoding-openstreetmap-nominatim)
- [Deployment, configuration, and testing](#deployment-configuration-and-testing)
- [Performance evaluation](#performance-evaluation)
- [Architecture decision records](#architecture-decision-records)

---

## System overview and scope

Each village is modeled as a structured knowledge entity covering identity, naming history, geography, dated population records, historical timeline, heritage landmarks, local economy, and supporting community facilities.

### Core mandatory backend scope

| Domain area | Supported information and operations |
| --- | --- |
| **Identity & administration** | Current Arabic and English names, alternative/historical names and transliterations, naming origin/meaning, governorate, and administrative affiliation. Supports paginated listing, filtering, search, and sorting. |
| **Geography & location** | Geographic coordinates (`latitude`, `longitude`), location description, elevation, land area, nearby locations, optional Nominatim coordinate enrichment, and Haversine distance-based nearby village search. |
| **Population records** | Historical population observations with count, reference year (`1800`–`2100`), and mandatory source attribution, ordered chronologically per village with duplicate-year conflict protection. |
| **History, heritage & landmarks** | Historical overview, cultural characteristics, timeline events, and categorized landmarks (archaeological, religious, springs, traditional buildings, viewpoints, heritage sites) with optional source references. |
| **Agriculture, economy & facilities** | Crops, agricultural products, traditional crafts, industries, and supporting public facilities (schools, clinics, libraries, community centers, parks, sports facilities). Facility data is supporting context only and is not a municipal complaint or service-management system. |

### Mandatory backend scope and bonus extensions

The mandatory course deliverable is the **versioned RESTful backend (`/api/v1/...`)**, MySQL + Flyway persistence (ORM + raw SQL), JWT authentication and role-based access control, external Nominatim geocoding integration, OpenAPI / API-Dog documentation, k6 performance evaluation, and Docker deployment.

In addition to the mandatory backend scope, this submission includes two bonus features and a Java Swing desktop GUI, summarized in [Bonus features](#bonus-features) and detailed in [`docs/BONUS_FEATURES.md`](docs/BONUS_FEATURES.md).

---

## Bonus features

Full feature walkthroughs and demo instructions are documented in [`docs/BONUS_FEATURES.md`](docs/BONUS_FEATURES.md). These additions extend the core backend without changing its Docker or headless deployment behavior:

1. **Bonus 1 — Corrections with evidence and administrator review (`V6`, `/api/v1/corrections`)**:
   - Signed-in contributors (`USER` or `ADMIN`) can suggest numeric corrections to a historical event year or a recorded population count via `POST /api/v1/corrections`, providing a proposed value and a validated HTTP/HTTPS `evidenceUrl`, and inspect their history via `GET /api/v1/corrections/mine`.
   - Administrators (`ADMIN`) review submissions via `GET /api/v1/corrections/review` (with optional `status` filter) and approve or reject them via `PUT /api/v1/corrections/{id}/decision`.
   - Approving updates the published value and its source reference in a single transaction while retaining `previousValue`, submitter, reviewer, and timestamps. Rejecting requires a non-blank reason. Optimistic locking (`@Version` added in `V6__Add_Correction_Workflow.sql`) returns `409 Conflict` if the underlying record was modified or deleted before approval. Direct `PUT` updates to existing historical events and population records remain restricted to `ADMIN`.
2. **Bonus 2 — Historical population comparison (`GET /api/v1/villages/population-comparison`)**:
   - Public endpoint accepting `firstVillageId` and `secondVillageId` (two distinct villages) and returning each recorded population count and source by year.
   - Missing years are represented explicitly as `null` (**No record**) rather than zero, while a recorded zero is preserved as `0`.
   - Computes an absolute and percentage growth summary across the earliest and latest years shared by both villages (requiring at least two shared years; percentage is omitted when the starting count is `0`).
3. **Java Swing desktop interface (`src/main/java/com/qaryati/desktop`)**:
   - An English Java Swing desktop application (**Qaryati — Palestinian Village Archive**) running in-process against the Spring Boot API, exposing the village directory, statistics, nearby villages, population comparison chart/table, and role-aware record management and correction queues.
   - To launch it locally: start MySQL with `docker compose up -d qaryati-db`, then run `QaryatiApplication.main()` (or `.\mvnw.cmd spring-boot:run`) under the default `dev` profile in a non-headless desktop session. Production (`prod` / Docker) and test (`test`) profiles run strictly headless with no desktop window.

---

## Architecture and technology stack

Qaryati is structured as a **layered monolith** packaged as a single Spring Boot deployable running alongside MySQL 8. HTTP controllers own routing, validation, and status codes; services own domain rules, transaction boundaries, caching, and external provider orchestration; repositories own JPA persistence and explicit SQL analytics.

```mermaid
flowchart LR
    Client["API client / Swagger UI / API-Dog"] --> Filters["Tracing, inbound rate-limit & JWT security filters"]
    Filters --> Controllers["Versioned REST controllers (/api/v1)"]
    Controllers --> Services["Application services & Caffeine cache"]
    Controllers --> Auth["Spring Security authentication"]
    Auth --> Users["UserRepository"]
    Services --> Mappers["DTO mappers"]
    Services --> JPA["Spring Data JPA repositories & Specifications"]
    Services --> SQL["VillageRawSqlRepository (JdbcTemplate)"]
    Services --> Geo["GeolocationService interface"]
    Geo --> Adapter["NominatimGeolocationServiceImpl\n(1 req/s limiter + Resilience4j retry + cache)"]
    Adapter --> OSM["OpenStreetMap Nominatim API"]
    Users --> DB[("MySQL 8.0 + Flyway")]
    JPA --> DB
    SQL --> DB
```

### Package boundaries and responsibilities

| Package | Responsibility |
| --- | --- |
| `com.qaryati.controller`, `dto`, `exception` | Versioned HTTP boundary (`/api/v1`), Jakarta Bean Validation on request DTOs, response serialization, OpenAPI annotations, and centralized error formatting via `GlobalExceptionHandler`. |
| `com.qaryati.service`, `service.impl`, `mapper` | Domain validation, duplicate/conflict enforcement, transaction boundaries, Caffeine caching, DTO-to-entity mapping, and the `GeolocationService` provider abstraction. |
| `com.qaryati.entity`, `repository`, `specification` | JPA entities (`AuditableEntity` base class), Spring Data repositories, dynamic search/filter predicates (`VillageSpecification`), and `VillageRawSqlRepository` for native SQL analytics and Haversine spatial queries. |
| `com.qaryati.security`, `config` | Stateless JWT authentication (`JwtUtils`, `JwtAuthenticationFilter`), BCrypt password hashing, RBAC (`SecurityConfig`), CORS, correlation ID + inbound rate limiting (`RequestTracingAndRateLimitFilter`), JPA auditing, `RestTemplate` timeouts, and OpenAPI configuration. |
| `com.qaryati.desktop` *(bonus GUI)* | Java Swing desktop client active only in non-headless local `dev` runs (disabled in `prod` and `test`). |

### Technology stack justification

| Choice | Justification (maintainability, security, testability, scalability, efficiency) |
| --- | --- |
| **Java 23 & Spring Boot 3.3.4** | Strong static typing, record/DTO ergonomics, mature dependency injection, declarative transactions, Bean Validation, Spring Security, and first-class slice/integration testing (`MockMvc`, Mockito) reduce boilerplate and enforce consistent layering. |
| **MySQL 8.0 & Flyway** | Enforces referential integrity (`ON DELETE CASCADE`), unique keys, and B-tree indexes at the database level. Versioned Flyway migrations (`V1`–`V6`) paired with Hibernate `ddl-auto: validate` keep schema evolution reproducible and safe. |
| **Spring Data JPA + `JdbcTemplate`** | JPA keeps routine CRUD, auditing, and dynamic specifications concise, while parameterized native SQL via `JdbcTemplate` keeps multi-table aggregations and trigonometric Haversine distance queries explicit and easy to tune. |
| **Spring Security + JJWT 0.12.3 + BCrypt** | Stateless Bearer JWT authentication avoids server-side session storage for horizontal scalability, while BCrypt protects stored passwords and explicit route matchers enforce role boundaries. |
| **Caffeine & Resilience4j 2.2.0** | In-memory bounded caching cuts repeated read latency and external geocoder traffic; Resilience4j provides bounded retries and graceful fallback without leaking provider failures to clients. |
| **Docker & Maven Wrapper** | Multi-stage Docker builds (`eclipse-temurin:23-jdk-alpine` → `23-jre-alpine`) and Docker Compose guarantee identical startup across developer and evaluation environments. |

### Architectural alternatives considered

- **Hexagonal / Clean Architecture**: Provides stricter domain isolation from JPA/Spring annotations, but introduces substantial port/adapter/domain-model translation overhead for routine CRUD resources in a compact domain. Qaryati applies an explicit port/adapter boundary selectively where external volatility is highest (`GeolocationService` → `NominatimGeolocationServiceImpl`).
- **Microservices**: Allows independent scaling per subdomain, but splits tightly coupled village entities across network boundaries, complicating referential integrity, cascading deletes, and transactional consistency. A layered monolith keeps operations, transactions, and testing straightforward while maintaining clean internal module boundaries.

---

## Database schema, data quality, and conflicting data policy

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
        varchar created_by
        datetime created_at
        varchar last_modified_by
        datetime last_modified_at
    }
    VILLAGE_NAMES {
        bigint id PK
        bigint village_id FK
        varchar name
        varchar language
        varchar name_type
        text historical_context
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
        varchar period
        varchar source_reference
        bigint version
    }
    LANDMARKS {
        bigint id PK
        bigint village_id FK
        varchar name
        varchar category
        double latitude
        double longitude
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
    SYSTEM_INFO {
        int id PK
        varchar version
        timestamp created_at
    }
```

### Flyway schema evolution

Hibernate runs with `spring.jpa.hibernate.ddl-auto=validate` in `dev` and `prod`, delegating all DDL changes to Flyway:

- `V1__Initial_Setup.sql`: Creates `system_info` baseline metadata table.
- `V2__Create_Village_Schema.sql`: Creates `villages`, `village_names`, and `population_records` with foreign keys (`ON DELETE CASCADE`).
- `V3__Create_User_Schema.sql`: Creates `users` (unique `username`) and seeds the local development `admin` user.
- `V4__Fix_Admin_Password_And_Constraints.sql`: Sets the verified BCrypt hash for the local `admin` seed account, adds unique constraint `uk_population_village_year (village_id, reference_year)`, and normalizes audit timestamps to `DATETIME`.
- `V5__Add_Domain_Expansion_And_Indexes.sql`: Creates `historical_events`, `landmarks`, `economy_items`, and `public_facilities`, plus 9 B-tree indexes on `villages(governorate)`, `villages(current_name_ar)`, `villages(current_name_en)`, `population_records(village_id, reference_year)`, and child `village_id` foreign keys.
- `V6__Add_Correction_Workflow.sql` *(bonus feature)*: Adds optimistic-locking `version` columns to `historical_events` and `population_records` and creates `village_corrections` with status/user indexes.

### Conflicting data handling policy

Historical, demographic, and geographic village records frequently originate from multiple references or contain gaps. Qaryati enforces an explicit policy to avoid silently overwriting information:

1. **No silent overwrites on population history**: Population is stored as dated records (`population_records`), never a single mutable counter. Each record requires a non-negative `populationValue`, a `referenceYear` between `1800` and `2100`, and a non-blank `sourceInformation`. Both service-level validation (`PopulationRecordServiceImpl`) and the MySQL unique key `uk_population_village_year (village_id, reference_year)` reject duplicate entries for the same village and year with `409 Conflict` (`DuplicateResourceException` / `DataIntegrityViolationException`), requiring deliberate review rather than silent replacement.
2. **Preserving multi-source names and historical provenance**:
   - Alternative spellings, historical names, and transliterations are appended as separate rows in `village_names` (with `language`, `nameType`, and `historicalContext`) instead of overwriting `currentNameAr` or `currentNameEn`.
   - `historical_events` and `landmarks` support `sourceReference` metadata so multiple dated events or differing historical accounts remain attributable to their original sources.
3. **Controlled edits and optimistic concurrency on sensitive historical data**:
   - Direct `PUT` updates to existing `population_records` and `historical_events` are restricted to `ADMIN` after manual source verification.
   - Both entities carry optimistic-locking `@Version` columns so concurrent updates fail cleanly with `409 Conflict` (`OptimisticLockingFailureException`) instead of silently clobbering another editor's change.
   - Through the bonus correction workflow (`/api/v1/corrections`), signed-in `USER` contributors can propose changes to a population count or historical event year by supplying a validated HTTP/HTTPS `evidenceUrl`. The original value remains published until an `ADMIN` approves the proposal in a single transaction (updating both the value and its source while preserving `previousValue`, submitter, reviewer, and timestamps), and stale targets whose version changed return `409 Conflict`.
4. **Incomplete and missing data handling**:
   - Optional fields (`currentNameEn`, `meaningOrOrigin`, `elevation`, `landArea`, `latitude`, `longitude`, `sourceReference`, etc.) remain `null` rather than storing fabricated defaults.
   - When creating a village without coordinates, the service invokes `GeolocationService`; if geocoding yields no match or fails after retries, the village is still persisted with `null` coordinates.
   - When updating a village (`PUT /api/v1/villages/{id}`) without coordinates, previously stored coordinates are preserved if `currentNameAr` is unchanged; if `currentNameAr` changed, geocoding is re-attempted.
   - Spatial nearby search (`GET /api/v1/villages/{id}/nearby`) returns an empty array `[]` when the source village lacks coordinates.
   - Population comparison distinguishes a missing observation (`null`) from a recorded zero (`0`).

### Audit trail, transactions, and query optimization

- **Audit trail**: Domain entities extend `AuditableEntity` (`createdBy`, `createdAt`, `lastModifiedBy`, `lastModifiedAt`). `JpaAuditingConfig` populates the auditor from the authenticated Spring Security principal, falling back to `system` when no authenticated user is present.
- **Transaction boundaries**: Multi-step writes and cascading deletes execute inside `@Transactional` boundaries, and read-only service queries use `@Transactional(readOnly = true)`. On village create/update, external Nominatim HTTP calls run **before** `villageRepository.save(...)` so network latency and retry waits never hold open database transactions or connection-pool slots.
- **Indexing & query strategy**: B-tree indexes from `V5` accelerate governorate filtering, child lookups, and per-village population year ordering. Dynamic keyword search uses `VillageSpecification` with escaped `LOWER(...) LIKE '%term%'` predicates (which cannot use standard prefix B-tree seeks; full-text indexing would be the next step for very large datasets). `VillageRawSqlRepository` executes parameterized native SQL via `JdbcTemplate` for latest-population subqueries, governorate aggregates, and Haversine distance calculations.

---

## REST API and documentation (Swagger UI & API-Dog)

All endpoints are versioned under `/api/v1` and exchange UTF-8 JSON. Status codes follow REST conventions: `200 OK` (`GET`, `PUT`, login), `201 Created` (`POST`), and `204 No Content` (`DELETE`). `PUT` sends the full resource representation (subject to the coordinate-preservation rule above).

### Core village and authentication endpoints

| Method & path | Purpose | Access |
| --- | --- | --- |
| `POST /api/v1/auth/login` | Authenticate with username/password and receive a JWT | Public |
| `GET /api/v1/villages` | Paginated listing, search (`search`), governorate filter (`governorate`), and sorting (`page`, `size`, `sort=field,asc\|desc`) | Public |
| `POST /api/v1/villages` | Create a village (auto-geocodes if coordinates omitted) | Authenticated (`USER`, `ADMIN`) |
| `GET /api/v1/villages/{id}` | Get village details by ID (Caffeine-cached) | Public |
| `PUT /api/v1/villages/{id}` | Update village record | Authenticated (`USER`, `ADMIN`) |
| `DELETE /api/v1/villages/{id}` | Delete village and cascade child records | `ADMIN` |
| `GET /api/v1/villages/{id}/analytics` | Latest population and counts of related entities (Raw SQL) | Public |
| `GET /api/v1/villages/{id}/nearby?radiusKm=15` | Find nearby villages within `radiusKm` (Raw SQL Haversine) | Public |
| `GET /api/v1/villages/stats/governorates` | Village count, landmark count, and latest population sum per governorate (Raw SQL) | Public |

### Core child-resource endpoints

For each base path below: `GET <base>/village/{villageId}` lists records for a village (Public), `POST <base>` creates a record (Authenticated), `PUT <base>/{id}` updates a record where supported, and `DELETE <base>/{id}` deletes a record (`ADMIN` only).

| Resource base | Supported methods | Update (`PUT`) access |
| --- | --- | --- |
| `/api/v1/village-names` | `GET`, `POST`, `DELETE` | — |
| `/api/v1/population-records` | `GET`, `POST`, `PUT`, `DELETE` | `ADMIN` only |
| `/api/v1/historical-events` | `GET`, `POST`, `PUT`, `DELETE` | `ADMIN` only |
| `/api/v1/landmarks` | `GET`, `POST`, `PUT`, `DELETE` | Authenticated (`USER`, `ADMIN`) |
| `/api/v1/economy-items` | `GET`, `POST`, `PUT`, `DELETE` | Authenticated (`USER`, `ADMIN`) |
| `/api/v1/public-facilities` | `GET`, `POST`, `PUT`, `DELETE` | Authenticated (`USER`, `ADMIN`) |

### Bonus feature endpoints (corrections workflow & population comparison)

| Method & path | Purpose | Access |
| --- | --- | --- |
| `GET /api/v1/villages/population-comparison?firstVillageId=1&secondVillageId=2` | Compare population timelines and shared-year growth of two villages | Public |
| `POST /api/v1/corrections` | Submit an evidence-backed numeric correction for a population count or event year | Authenticated (`USER`, `ADMIN`) |
| `GET /api/v1/corrections/mine` | List the current user's correction submissions | Authenticated (`USER`, `ADMIN`) |
| `GET /api/v1/corrections/review?status=PENDING` | List correction review queue | `ADMIN` |
| `PUT /api/v1/corrections/{id}/decision` | Approve or reject a pending correction | `ADMIN` |

### Pagination and search conventions

`GET /api/v1/villages` accepts `search` (matches `currentNameAr`, `currentNameEn`, or `administrativeAffiliation`), `governorate` (case-insensitive exact match), `page` (zero-based), `size`, and `sort=property,asc|desc`. Responses use Spring Data `VIA_DTO` serialization with `content` and `page` (`size`, `number`, `totalElements`, `totalPages`). URL-encode Arabic/non-ASCII query parameters.

### Request and response fields

Required fields are in **bold**. All four audit fields are `createdBy`, `createdAt`, `lastModifiedBy`, and `lastModifiedAt`.

| Resource | JSON request fields | JSON response fields |
| --- | --- | --- |
| Login | **`username`**, **`password`** | `token`, `username`, `role` (`USER` or `ADMIN`) |
| Village | **`currentNameAr`**, **`governorate`**, `currentNameEn`, `meaningOrOrigin`, `administrativeAffiliation`, `latitude`, `longitude`, `locationDescription`, `elevation`, `landArea`, `nearbyLocations`, `historicalOverview`, `culturalCharacteristics` | Request fields, `id`, `geolocationAttribution` *(when coordinates are present)*, audit fields |
| Village name | **`villageId`**, **`name`**, `language`, `nameType`, `historicalContext` | Request fields, `id`, `createdBy`, `createdAt` |
| Population record | **`villageId`**, **`populationValue`**, **`referenceYear`**, **`sourceInformation`** | Request fields, `id`, `createdBy`, `createdAt` |
| Historical event | **`villageId`**, **`title`**, `eventYear`, `period`, `description`, `sourceReference` | Request fields, `id`, audit fields |
| Landmark | **`villageId`**, **`name`**, **`category`**, `description`, `latitude`, `longitude`, `sourceReference` | Request fields, `id`, audit fields |
| Economy item | **`villageId`**, **`name`**, **`category`**, `description` | Request fields, `id`, audit fields |
| Public facility | **`villageId`**, **`name`**, **`facilityType`**, `description` | Request fields, `id`, audit fields |

| Read model | JSON response fields |
| --- | --- |
| Village analytics | `villageId`, `currentNameAr`, `currentNameEn`, `governorate`, `latestPopulation`, `latestPopulationYear`, `historicalNamesCount`, `historicalEventsCount`, `landmarksCount`, `economyItemsCount`, `publicFacilitiesCount` |
| Nearby village | `villageId`, `currentNameAr`, `currentNameEn`, `governorate`, `latitude`, `longitude`, `distanceKm` |
| Governorate stats | `governorate`, `villagesCount`, `totalLandmarksCount`, `totalLatestPopulation` |

### Authentication flow

1. Call `POST /api/v1/auth/login` with `{"username":"<user>","password":"<password>"}`.
2. Copy the `token` field from the JSON response.
3. Attach `Authorization: Bearer <token>` on write, delete, or protected correction endpoints. Public `GET` endpoints require no `Authorization` header.

### Interactive Swagger UI & API-Dog import

The API contract is generated via **Springdoc OpenAPI 3** and covers **37 operations** (13 public operations without `bearerAuth`, including `GET` reads and `POST /api/v1/auth/login`, and 24 protected operations explicitly declaring `bearerAuth`). Running the test suite exports [`docs/openapi.json`](docs/openapi.json) via `OpenApiSpecTest` (which verifies all security requirements and `ApiErrorResponse` schemas) as well as [`docs/openapi.yaml`](docs/openapi.yaml) via `OpenApiExportTest`.

- **Swagger UI (live)**: Start the app and open `http://localhost:8080/swagger-ui.html`. Click **Authorize** and paste your JWT token to execute protected operations.
- **OpenAPI 3 JSON / YAML (live)**: `http://localhost:8080/v3/api-docs` (JSON) and `http://localhost:8080/v3/api-docs.yaml` (YAML)
- **Exported OpenAPI 3 specifications (offline)**: [`docs/openapi.json`](docs/openapi.json) and [`docs/openapi.yaml`](docs/openapi.yaml)

**Importing into API-Dog (recommended alternative to Swagger UI):**

1. Open **API-Dog** and create or select a project (e.g., *Qaryati API*).
2. Go to **Settings → Import Data → OpenAPI / Swagger**.
3. Choose either:
   - **File import (offline)**: Upload [`docs/openapi.json`](docs/openapi.json) from the repository root.
   - **URL import (live)**: Enter `http://localhost:8080/v3/api-docs` while the server is running.
4. Set the API-Dog environment base URL to `http://localhost:8080`.
5. Run `POST /api/v1/auth/login` first, copy the returned `token`, and configure **Auth → Bearer Token** at the collection/folder level for protected requests.

### Error response model

`GlobalExceptionHandler` formats application errors consistently with `timestamp`, numeric `status`, and `message`. Validation failures include an `errors` object mapping field names to messages:

```json
{
  "timestamp": "2026-11-28T12:00:00",
  "status": 400,
  "message": "Validation failed",
  "errors": {
    "currentNameAr": "Arabic name is required"
  }
}
```

| HTTP status | When it occurs | Payload shape |
| --- | --- | --- |
| `400 Bad Request` | Bean validation failure, malformed JSON, parameter type mismatch, or illegal argument | Standard error JSON (`errors` map included on field validation) |
| `401 Unauthorized` | Invalid login credentials, or missing/expired/invalid Bearer JWT on a protected endpoint | Standard error JSON on login failure; HTTP 401 from Spring Security entry point on unauthenticated filter rejection |
| `403 Forbidden` | Authenticated `USER` attempts an `ADMIN`-only endpoint (`DELETE`, direct historical/population `PUT`, or correction review) | Standard error JSON or Spring Security 403 rejection |
| `404 Not Found` | Referenced village or child record does not exist | Standard error JSON |
| `409 Conflict` | Duplicate population year, database integrity constraint violation, stale optimistic-lock version, or already-reviewed correction | Standard error JSON |
| `429 Too Many Requests` | Inbound per-IP API rate limit exceeded (`RequestTracingAndRateLimitFilter`) | JSON with `timestamp`, `status`, `message`, and `correlationId` |
| `500 Internal Server Error` | Unhandled server exception | Standard error JSON with generic message (details logged server-side only) |

---

## Security, roles, and operations

### Roles and permissions matrix

Derived directly from [`SecurityConfig.java`](src/main/java/com/qaryati/config/SecurityConfig.java):

| Endpoint / action | Public (unauthenticated) | `USER` (contributor) | `ADMIN` (administrator) |
| --- | :---: | :---: | :---: |
| `POST /api/v1/auth/login` | Allowed | Allowed | Allowed |
| `GET /actuator/health/**`, `/actuator/info`, Swagger/OpenAPI docs | Allowed | Allowed | Allowed |
| `GET /api/v1/villages/**` (list, search, detail, analytics, nearby, stats, population comparison) | Allowed | Allowed | Allowed |
| `GET /api/v1/{child-resource}/village/{villageId}` (names, population, events, landmarks, economy, facilities) | Allowed | Allowed | Allowed |
| `POST /api/v1/villages`, `PUT /api/v1/villages/{id}` | `401` | Allowed | Allowed |
| `POST /api/v1/{child-resource}` (create name, population, event, landmark, economy, facility) | `401` | Allowed | Allowed |
| `PUT /api/v1/{landmarks,economy-items,public-facilities}/{id}` | `401` | Allowed | Allowed |
| `PUT /api/v1/population-records/{id}`, `PUT /api/v1/historical-events/{id}` | `401` | `403` | Allowed |
| `DELETE /api/v1/**` (all delete operations) | `401` | `403` | Allowed |
| `POST /api/v1/corrections`, `GET /api/v1/corrections/mine` *(bonus)* | `401` | Allowed | Allowed |
| `GET /api/v1/corrections/review`, `PUT /api/v1/corrections/{id}/decision` *(bonus)* | `401` | `403` | Allowed |

### Authentication, secrets, and hardening

- **Password hashing & JWT**: Passwords are stored as BCrypt hashes. JWTs are signed with HMAC-SHA (`jjwt` 0.12.3), default to a `24h` lifetime (`JWT_EXPIRATION`), and are validated on every request by `JwtAuthenticationFilter` alongside a live `UserDetailsService` lookup. Sessions are `STATELESS` and CSRF is disabled for Bearer-token APIs.
- **Secrets management**: Default values in `application.yml`, `docker-compose.yml`, and [`.env.example`](.env.example) (`JWT_SECRET`, `qaryati_user`/`qaryati_password`, `MYSQL_ROOT_PASSWORD=root`) and the seeded Flyway admin account (`admin` / `admin123`, verified by `PasswordHashingTest`) exist strictly for local development and automated verification. `.env` and `.env.*` (except `.env.example`) are ignored by `.gitignore`. Before any exposed deployment:
  - Copy [`.env.example`](.env.example) to `.env` (or use a secret manager) and generate a cryptographically random `JWT_SECRET` of at least 32 UTF-8 bytes / 256 bits (e.g., `openssl rand -base64 32`).
  - Provision unique database credentials (`DB_USERNAME`, `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD`).
  - Rotate/replace the seeded `admin` password and serve all traffic over HTTPS.
- **CORS & inbound rate limiting**: `CORS_ALLOWED_ORIGINS` defines a strict comma-separated origin allowlist (no wildcard `*`). `RequestTracingAndRateLimitFilter` enforces a per-instance, per-IP fixed one-minute window on `/api/**` (default `300` req/min in `dev`, `200` req/min in `prod`, `500` req/min in `test`) and emits `X-RateLimit-Limit` and `X-RateLimit-Remaining` headers. Behind a reverse proxy, configure the proxy to overwrite `X-Forwarded-For` with the trusted client IP.
- **Structured logging & correlation IDs**: Every request receives an `X-Correlation-Id` header (propagated if provided, otherwise generated as a UUID), stored in SLF4J MDC (`[%X{correlationId:-SYSTEM}]`) and echoed in responses. Default root logging is `INFO`; `prod` sets root to `WARN` and `com.qaryati` to `INFO` with Hibernate SQL logging disabled. Passwords, raw JWTs, and signing keys are never logged.
- **Caching strategy**: Caffeine caches individual village lookups (`villages` by ID, evicted on create/update/delete) and successful geocoding lookups (`geolocations` by place name), bounded to `maximumSize=1000, expireAfterWrite=24h`. Dynamic paginated searches, aggregate analytics, and authentication responses are intentionally uncached to avoid stale search/auth results.

---

## External geocoding (OpenStreetMap Nominatim)

When a village is created or renamed without explicit coordinates, `VillageServiceImpl` delegates lookup to the `GeolocationService` interface, backed by `NominatimGeolocationServiceImpl`. Isolating the external provider behind `GeolocationService` allows swapping geocoders (or injecting mocks in tests) without changing domain services.

### Resilience and policy compliance

Qaryati complies with the official [OpenStreetMap Foundation Nominatim Usage Policy](https://operations.osmfoundation.org/policies/nominatim/):

- **Global 1 request/second outgoing rate limit**: An application-wide fair `ReentrantLock` rate limiter enforces a minimum **1,000 ms interval** (`NOMINATIM_MIN_INTERVAL_MS`) and single-threaded serialization between outgoing HTTP requests to Nominatim across all concurrent threads **and** retry attempts. Cache hits in Caffeine (`geolocations`, normalized by trimmed lowercase place name) bypass the outgoing limiter and issue zero external HTTP requests.
- **Identifying `User-Agent`**: Every outbound Nominatim request sends a custom application `User-Agent` header (`NOMINATIM_USER_AGENT`, default `QaryatiPlatform/1.0 (+https://github.com/AkramMusallam/QARYATI)`).
- **Bounded timeouts & retries**: `RestTemplate` uses 5-second connect and read timeouts (`AppConfig`). Resilience4j (`nominatimApi`) retries transient `RestClientException` and `SocketTimeoutException` failures up to 3 total attempts with a 2-second wait between attempts.
- **Graceful degradation**: If Nominatim times out, fails after retries, or returns no match, the fallback returns `Optional.empty()` and the village is saved without coordinates rather than failing the user's request. Load tests supply explicit coordinates so benchmarks never send traffic to the public Nominatim service.
- **Required OpenStreetMap attribution**: Geographic coordinate lookup data is provided by OpenStreetMap via Nominatim — **© OpenStreetMap contributors** (available under the [Open Database License (ODbL)](https://www.openstreetmap.org/copyright)). `VillageResponseDto` surfaces this directly in the `geolocationAttribution` field (`Data © OpenStreetMap contributors, ODbL 1.0 (https://www.openstreetmap.org/copyright)`, or the Nominatim `licence` value when returned) whenever coordinates are present.

---

## Deployment, configuration, and testing

### 1. Run with Docker Compose (recommended)

Requires Docker Engine with Compose (e.g., Docker Desktop). `docker-compose.yml` works out of the box with local development defaults; to customize secrets, credentials, CORS origins, or Nominatim settings, copy [`.env.example`](.env.example) to `.env` before starting (Docker Compose automatically loads `.env` from the repository root):

```powershell
# Optional: create local overrides from the template
Copy-Item .env.example .env

docker compose up -d --build
docker compose ps
Invoke-RestMethod http://localhost:8080/actuator/health
```

*(On Linux/macOS, replace `Invoke-RestMethod` with `curl http://localhost:8080/actuator/health`.)*

- **Backend API**: `http://localhost:8080` (Swagger UI at `http://localhost:8080/swagger-ui.html`, profile `prod`).
- **MySQL 8.0**: Container port `3306`, exposed on host port `3307` (`qaryati_db`, persisted in named volume `qaryati_mysql_data`, Compose project `qaryati-akram`).
- **Migrations**: Flyway runs automatically on startup once `qaryati-db` passes its health check.
- **Logs & cleanup**: Inspect startup logs with `docker compose logs -f qaryati-app`. Stop containers while keeping data via `docker compose down`, or wipe the database volume via `docker compose down -v`.

### 2. Local development (JDK 23 + Maven Wrapper)

Requires **JDK 23** and Docker for MySQL. Start MySQL only, then launch Spring Boot via the Maven Wrapper (`./mvnw` on Linux/macOS):

```powershell
docker compose up -d qaryati-db
.\mvnw.cmd spring-boot:run
```

Verify health at `http://localhost:8080/actuator/health`.

### Profiles and environment variables

See [`.env.example`](.env.example) at the repository root for a ready-to-copy environment template.

| Profile | Behavior |
| --- | --- |
| `dev` *(default)* | Port `8080`, MySQL on `localhost:3307`, Flyway enabled, Hibernate `ddl-auto: validate`, `show-sql: true` with SQL formatting, `RATE_LIMIT_RPM=300`. |
| `prod` *(Docker)* | Port `8080`, MySQL via `DB_URL`, Flyway enabled, Hibernate `ddl-auto: validate`, `show-sql: false`, root log `WARN`, `RATE_LIMIT_RPM=200`. |
| `test` | In-memory H2 in MySQL compatibility mode, Hibernate `ddl-auto: create-drop`, Flyway disabled, `RATE_LIMIT_RPM=500`. |

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `dev` (`prod` in Docker) | Active Spring profile |
| `SERVER_PORT` | `8080` | HTTP listen port |
| `DB_HOST` | `localhost` | MySQL host for local host runs (`docker-compose.yml` routes `qaryati-app` to `qaryati-db:3306`) |
| `DB_PORT` | `3307` | Local MySQL port and Docker host-mapped MySQL port (`${DB_PORT:-3307}:3306`) |
| `DB_NAME` | `qaryati_db` | MySQL database name |
| `DB_URL` | Built from `DB_HOST`/`DB_PORT`/`DB_NAME` | Optional full JDBC URL override (takes precedence over host/port/name when set) |
| `DB_USERNAME`, `DB_PASSWORD` | `qaryati_user` / `qaryati_password` | Application MySQL credentials (override in production) |
| `MYSQL_ROOT_PASSWORD` | `root` | MySQL 8 container root password in `docker-compose.yml` (override in production) |
| `JWT_SECRET` | `dev-only-change-me-32-chars-minimum-secret-key` | HS256 signing key (**must** be >= 32 UTF-8 bytes; generate with `openssl rand -base64 32` for production) |
| `JWT_EXPIRATION` | `24h` | JWT validity duration |
| `RATE_LIMIT_ENABLED` | `true` | Enable/disable inbound `/api/**` rate limiting |
| `RATE_LIMIT_RPM` | `300` (`200` in `prod`/`.env.example`, `500` in `test`) | Max inbound requests per minute per client IP |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:8080` | Comma-separated CORS allowlist |
| `NOMINATIM_BASE_URL` | `https://nominatim.openstreetmap.org/search` | Nominatim geocoding search endpoint URL |
| `NOMINATIM_USER_AGENT` | `QaryatiPlatform/1.0 (+https://github.com/AkramMusallam/QARYATI)` | Custom identifying `User-Agent` header for Nominatim requests |
| `NOMINATIM_MIN_INTERVAL_MS` | `1000` | Global minimum interval (ms) between outgoing Nominatim requests |

### Automated tests and Git workflow

Run the full unit, integration, and OpenAPI contract test suite with JDK 23:

```powershell
.\mvnw.cmd test
```

- **Unit tests** (`VillageServiceTest`, `PopulationRecordServiceTest`, `PasswordHashingTest`, `NominatimGeolocationServiceImplTest`): Fast, isolated JUnit 5 + Mockito tests covering domain rules, duplicate population rejection, BCrypt hash verification, and Nominatim global 1 req/s throttling, retry pacing, cache bypass, and OSM attribution.
- **Integration & contract tests** (`QaryatiApiIntegrationTest`, `QaryatiApplicationTests`, `OpenApiSpecTest` / `OpenApiExportTest`): `@SpringBootTest` + `MockMvc` against isolated H2 in MySQL mode, mocking `GeolocationService` so CI/local test runs never depend on external network access. Verifies end-to-end auth/RBAC, CRUD, raw SQL analytics, and OpenAPI 3 security/schema accuracy.
- **MySQL & Flyway verification**: Because unit/integration tests run on H2 with Flyway disabled, full migration and MySQL SQL compatibility are verified via clean Docker Compose startup (`docker compose down -v` followed by `docker compose up -d --build`).
- **Version control workflow**: Develop on focused feature branches, write meaningful commit messages, merge via Pull Requests documenting scope, tests, and trade-offs, and keep real secrets and ad-hoc local benchmark dumps out of Git.

---

## Performance evaluation

Full methodology, hardware/runtime details, and per-round raw result links are documented in [`docs/PERFORMANCE_REPORT.md`](docs/PERFORMANCE_REPORT.md). The raw k6 JSON summaries for the recorded submission run are also published on GitHub at [`k6/results` (`main-AKRAM-MUSALLAM`)](https://github.com/AkramMusallam/QARYATI/tree/main-AKRAM-MUSALLAM/k6/results).

### Summary of recorded k6 results (28 November 2026)

Executed against a clean Docker Compose benchmark stack (`eclipse-temurin:23-jre-alpine`, MySQL 8.0.46, k6 2.4.0 on Windows) seeded with 100 synthetic villages across 4 governorates, with inbound rate limiting disabled in the benchmark container and explicit coordinates supplied (zero external Nominatim calls):

| Workload | Load profile | Requests | Average | p95 | Throughput | HTTP errors |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| **Read-heavy** (listing, Arabic search, governorate stats) | 50 VUs, 60 s ramp | 14,697 | 6.56 ms | 12.05 ms | 244.15 req/s | 0.00% |
| **Authenticated writes** (JWT login + create & update village) | 25 VUs, 45 s ramp | 2,181 | 30.52 ms | 45.79 ms | 47.50 req/s | 0.00% |

### Evidence-based bottleneck analysis & Caffeine cache improvement

- **Identified bottleneck & root cause**: Repeated reads of `GET /api/v1/villages/{id}` opened a read transaction and queried MySQL via JPA on every request even when village data had not changed.
- **Optimization applied**: Enabled Caffeine caching (`villages`, `maximumSize=1000`, `expireAfterWrite=24h`) on `VillageServiceImpl.getVillageById`, paired with `@CacheEvict` on create/update/delete.
- **Before vs. after (3 alternating rounds, 20 VUs, 30 s per run, 50 ms pacing, median of 3 rounds)**:

| Cache mode | Median requests | Median avg | Median p95 | Median throughput | HTTP errors |
| --- | ---: | ---: | ---: | ---: | ---: |
| **Disabled (`NoOpCache`)** | 10,629 | 5.81 ms | **9.31 ms** | 353.65 req/s | 0.00% |
| **Caffeine enabled** | 11,158 | 3.25 ms (**-44.1%**) | **6.16 ms (-33.9%)** | 371.42 req/s (**+5.0%**) | 0.00% |

### Reproducing the benchmark

From the repository root (requires JDK 23, Maven, Docker Desktop, and k6):

```powershell
.\mvnw.cmd -B -ntp package
$env:K6_ADMIN_PASSWORD = Read-Host 'Password of the seeded benchmark admin'
try {
    .\k6\run.ps1 -JarPath 'target/AKRAM-1.0.0-SNAPSHOT.jar'
} finally {
    Remove-Item Env:K6_ADMIN_PASSWORD -ErrorAction SilentlyContinue
}
```

See [`docs/PERFORMANCE_REPORT.md`](docs/PERFORMANCE_REPORT.md) for the isolated temporary-snapshot build recipe and full round-by-round breakdown.

---

## Architecture decision records

| ADR | Context and decision | Trade-offs |
| --- | --- | --- |
| **ADR-001 · Layered monolith with provider abstraction** | Village identity, names, population, history, landmarks, economy, and facilities share tight relational lifecycles and cascading deletes. Implement a single Spring Boot layered monolith (`controller` → `service` → `repository`) while isolating external geocoding behind `GeolocationService`. | Simplifies transactions, deployment, and end-to-end testing. All domain modules share one process and release cycle, though the geocoding provider can be swapped independently. |
| **ADR-002 · MySQL 8 and Flyway migrations** | Referential integrity, cascading deletes, and duplicate-year prevention for population records must hold even under concurrent writes. Use MySQL 8 with explicit foreign keys, unique constraints, indexes, versioned Flyway migrations, and Hibernate `ddl-auto: validate`. | Guarantees database-level data integrity and reproducible environments. Schema changes require planned, forward-only migrations and verification against MySQL in addition to H2 tests. |
| **ADR-003 · Stateless JWT authentication and RBAC** | The platform requires public browsing, authenticated knowledge contributions, and restricted destructive/historical edits without server-side session state. Use BCrypt password hashing, HMAC-signed expiring Bearer JWTs (`24h`), and explicit role rules in `SecurityConfig` (`ADMIN`-only deletes and direct historical/population updates). | Keeps HTTP nodes stateless and easy to containerize. Issued tokens remain valid until expiry unless rotated, and each authenticated request still verifies the current user record in the database. |
| **ADR-004 · Spring Data JPA plus parameterized raw SQL** | Routine CRUD and dynamic filtering benefit from JPA repositories and Specifications, whereas latest-population subqueries, governorate rollups, and Haversine spatial calculations are clearer and more predictable in SQL. Combine JPA with `VillageRawSqlRepository` (`JdbcTemplate`). | Keeps complex analytical and spatial SQL explicit, parameterized, and easy to inspect/tune. Schema renames require keeping raw SQL queries synchronized with Flyway migrations. |
| **ADR-005 · Fault-tolerant optional geocoding and selective Caffeine caching** | Public Nominatim geocoding enforces a strict 1 req/s usage policy and can fail or time out; meanwhile repeated village-detail reads unnecessarily hit MySQL. Enforce an application-wide 1 req/s outbound limiter, bounded Resilience4j retries with empty fallback outside DB transactions, and selective Caffeine caching (`villages` and `geolocations`) with write eviction. | Village creation remains resilient even during provider outages (at the cost of nullable coordinates). Local Caffeine caches cut detail p95 latency by 33.9%, but each application instance maintains independent in-memory cache state requiring a distributed cache (e.g., Redis) if scaled horizontally. |
