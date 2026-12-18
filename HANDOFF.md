# AEGIS Project Handoff

## 1. Project overview

AEGIS is a synthetic smart-city operations platform. The React dashboard covers city assets, alerts, work orders, command approvals, reports, and AI evaluation. The Java API serves operational data, receives sensor events, writes accepted events and asset readings to Oracle, then publishes telemetry for live dashboard updates.

The main Java backend is in `backend/`. The React frontend is in `src/`. Local services and their configuration are in `compose.yaml`.

## Project summary

**AEGIS: Smart-City Operations Platform** | Java 21, Spring Boot, Kafka, Redis, Oracle, React, TypeScript

AEGIS is a full-stack, synthetic city operations platform that brings environmental, utility, mobility, infrastructure, emergency, and municipal services into one dashboard. It includes a city command center and digital-twin map, asset registries for 16 departments, city alerts, work orders, command approvals, reports, an audit log, system health, AI-assistant UI, and AI evaluation UI. Sensor events flow through REST and Kafka into Oracle, then reach the dashboard over WebSocket; Redis caches frequently read assets.

The model contains **16 departments, eight wards, and 384 seeded sample assets** (24 representative assets per department), plus seeded alerts, work orders, and command approvals. The department catalog also carries larger city-scale inventory totals for dashboard summaries; those totals do not mean the sample database contains that many individual asset rows.

## Synthetic city model and simulation

The synthetic world is built from code rather than imported from a real city feed:

- `CitySeeder` runs once when the backend starts and the `city_assets` table is empty. It deterministically generates 24 representative assets for each of 16 department codes, producing 384 Oracle asset rows. Names and sensor types come from each department's catalog; ward, operational status, health, sample reading, and age are assigned from repeatable formulas. It also inserts six example alerts, five work orders, and three pending command approvals.
- `src/data.ts` contains the matching frontend catalog and browser-side seed data for the dashboard. The 16 groups are Air Quality, Water Quality, Noise, Light Pollution, Pollution Index, Electricity, Water Supply, Street Lighting, Gas & Industry, Traffic, Vehicles & Parking, Infrastructure, Waste, Health & Emergency, Weather & Flood, and Municipal Services.
- `ConcurrentSensorPublisher` creates runtime telemetry with random readings for random assets among the 384 seeded IDs. Each event has a UUID and current timestamp. It sends batches to the API using Java 21 virtual threads; Compose defaults to 100 events per batch, concurrency 32, and a 10-second interval. The API persists accepted events, rejects duplicate IDs, and routes invalid or unknown-asset events into Oracle's dead-letter table.
- The city map, department KPI summaries, operational health trend, sample incidents, and assistant response text are demo data. There is no live municipal system integration or external AI model connection configured.
- The AI evaluation screen uses asset status and health thresholds as proxy labels/signals. Its agreement, precision, and recall are rule-based demo metrics, not measured production model accuracy.

### Departments represented

| Code | Department | Code | Department |
| --- | --- | --- | --- |
| AQ | Air Quality | WQ | Water Quality |
| NS | Noise | LP | Light Pollution |
| PI | Pollution Index | EL | Electricity |
| WS | Water Supply | SL | Street Lighting |
| GI | Gas & Industry | TR | Traffic |
| VP | Vehicles & Parking | IN | Infrastructure |
| WM | Waste | HE | Health & Emergency |
| WF | Weather & Flood | MS | Municipal Services |

## 2. Technology stack

| Area | Technology | Current use |
| --- | --- | --- |
| Backend | Java 21, Spring Boot 3.5, Spring MVC | REST API and service runtime |
| Persistence | Spring JDBC, Spring Data JPA, Hibernate | JDBC supports existing city operations; JPA reads sensor events for replay. Hibernate schema generation is disabled. |
| Messaging | Apache Kafka | Accepted sensor events are sent to `city.telemetry.v1`; the API consumes them as group `aegis-city-operations`. |
| Realtime | Spring WebSocket, browser WebSocket | The Kafka consumer broadcasts telemetry on `/ws/telemetry`; the dashboard updates matching asset readings. |
| Cache | Redis | Asset list and asset detail responses are cached for 30 seconds; updates evict asset cache entries. |
| Database | Oracle Database Free 23, Oracle JDBC, Liquibase | Durable city records, event history, dead letters, commands, and operational data. |
| Oracle features | PL/SQL, monthly range interval partitions, indexes, materialized view | Liquibase adds event partitioning and replay indexes, creates `mv_aegis_asset_status`, and installs package `AEGIS_EVENT_OPS`. |
| Search | Spring Data Elasticsearch | Optional telemetry indexing. Disabled by default; enable with `ELASTICSEARCH_ENABLED=true`. |
| Frontend | React 19, TypeScript, Apache ECharts | ECharts renders the city performance trend; the dashboard also receives WebSocket events. |
| Operations | Docker Compose, Linux, Bash, Jenkins | Compose runs local services; `Jenkinsfile` contains the CI pipeline; `ops/start-local.sh` is a Bash startup helper. |
| Monitoring | Spring Actuator, Micrometer, Prometheus, Grafana | Prometheus scrapes the API; Grafana is provisioned with the Prometheus datasource. These containers use the `observability` Compose profile. |

## 3. Request and event flow

```mermaid
flowchart LR
    SIM[Java sensor simulator] -->|POST sensor event| API[Spring Boot API]
    UI[React dashboard] -->|REST| API
    API -->|JDBC transactions and JPA replay| ORA[(Oracle)]
    API -->|30-second asset cache| REDIS[(Redis)]
    API -->|accepted telemetry| KAFKA[Kafka topic]
    KAFKA -->|consumer group| WS[WebSocket broadcast]
    WS --> UI
    KAFKA -. optional index .-> ES[(Elasticsearch)]
```

1. The simulator or another client posts an event to `POST /api/sensors/events`.
2. The API validates the event, checks that its asset exists, and inserts the event and updates the asset reading transactionally in Oracle. Duplicate event IDs are rejected by the database primary key. Invalid or unknown-asset events are written to the dead-letter table.
3. Only accepted events are published to Kafka. The consumer broadcasts the event to connected WebSocket clients and optionally indexes it in Elasticsearch.
4. The Oracle `sensor_events` table is the durable replay source. `GET /api/sensors/events/replay` reads it through Spring Data JPA.

## Service connections

Compose gives each container a service-name DNS address on its private network. The API connects to Oracle at `oracle:1521/FREEPDB1`, Redis at `redis:6379`, and Kafka at `kafka:29092`. Host applications can reach Oracle, Redis, and Kafka on the mapped localhost ports. The Kafka broker advertises separate internal and host listeners so container clients use `kafka:29092` and host clients use `localhost:9092`.

```mermaid
flowchart TB
    SIM[Sensor simulator<br/>Java 21 virtual threads] -->|HTTP POST /api/sensors/events| API[City API<br/>Spring Boot / Spring MVC]
    UI[React + TypeScript dashboard] -->|REST /api/*| API
    UI <-->|WebSocket /ws/telemetry| API
    API -->|Spring JDBC / Hibernate JPA| ORA[(Oracle Database)]
    API <-->|Asset cache, 30-second TTL| REDIS[(Redis)]
    API -->|Producer: city.telemetry.v1| KAFKA[(Kafka)]
    KAFKA -->|Consumer group: aegis-city-operations| API
    API -. when enabled .-> ES[(Elasticsearch)]
    PROM[Prometheus] -->|scrape /actuator/prometheus| API
    GRAF[Grafana] -->|query metrics| PROM
```

The simulator calls the API over HTTP; it does not write directly to Oracle or Kafka. The API performs validation and persistence first, and publishes only accepted events. Kafka consumer processing broadcasts the event to WebSocket sessions and, if enabled, indexes it in Elasticsearch. Prometheus scrapes metrics from the API, while Grafana queries Prometheus. In Compose, Prometheus, Grafana, and Elasticsearch are started by the `observability` profile.

## 4. Database configuration

### Local Compose database

Compose runs `gvenzl/oracle-free:23-slim` and persists Oracle files in the named `oracle-data` volume. It creates application schema user `AEGIS` using the `APP_USER` and `APP_USER_PASSWORD` image settings. The database listener is exposed on `localhost:1521/FREEPDB1`.

The API uses these settings from `backend/src/main/resources/application.properties`:

| Setting | Compose value | Local default |
| --- | --- | --- |
| JDBC URL (`DB_URL`) | `jdbc:oracle:thin:@oracle:1521/FREEPDB1` | `jdbc:oracle:thin:@localhost:1521/FREEPDB1` |
| User (`DB_USER`) | `AEGIS` | `AEGIS` |
| Password (`DB_PASSWORD`) | `${DB_PASSWORD}` | `aegis_local` |
| Pool max (`DB_POOL_SIZE`) | `24` | `24` |
| Pool min idle | `4` | `4` |
| Connection timeout | `3000` ms | `3000` ms |

Copy `.env.example` to `.env` and set `ORACLE_PASSWORD` and `DB_PASSWORD` before starting local services. `ORACLE_PASSWORD` is the Oracle administrative password; `DB_PASSWORD` is the application user's password. Use the same `DB_PASSWORD` value for both the Oracle `APP_USER_PASSWORD` and the API `DB_PASSWORD`. The example values are placeholders for local development and should be replaced.

### Schema and migration behavior

- Liquibase is enabled with `classpath:db/changelog/db.changelog-master.xml`.
- `001-schema.sql` creates the initial tables and indexes.
- `002-oracle-analytics.sql` converts `sensor_events` to monthly interval partitions, adds replay indexes, creates `mv_aegis_asset_status`, and adds the `AEGIS_EVENT_OPS.replay_window` PL/SQL helper.
- `spring.jpa.hibernate.ddl-auto=none` keeps Hibernate from changing the Liquibase-managed schema. `spring.jpa.open-in-view=false` avoids keeping persistence contexts open across web responses.
- JDBC remains in use for the existing operations repository. JPA is currently used for typed sensor event replay queries; this is a hybrid persistence setup.
- The materialized view is configured for complete, on-demand refresh. The app does not currently schedule a refresh.
- To retain local database contents, stop with `docker compose down`. `docker compose down -v` deletes the named database and cache volumes.

### Database schema

`city_assets` is the parent table for operational records. Alerts, work orders, command approvals, and accepted sensor events reference it by `asset_id`. Dead-letter rows deliberately have no foreign key so rejected events can preserve unknown or invalid asset IDs.

```mermaid
erDiagram
    CITY_ASSETS ||--o{ CITY_ALERTS : has
    CITY_ASSETS ||--o{ WORK_ORDERS : has
    CITY_ASSETS ||--o{ COMMAND_APPROVALS : requested_for
    CITY_ASSETS ||--o{ SENSOR_EVENTS : reports
    CITY_ASSETS {
        varchar2 asset_id PK
        varchar2 name
        varchar2 department
        varchar2 ward
        varchar2 asset_type
        varchar2 status
        varchar2 reading
        varchar2 updated_at
        number health
    }
    CITY_ALERTS {
        varchar2 alert_id PK
        varchar2 title
        varchar2 department
        varchar2 ward
        varchar2 severity
        varchar2 status
        varchar2 event_time
        varchar2 asset_id FK
        varchar2 owner
    }
    WORK_ORDERS {
        varchar2 work_order_id PK
        varchar2 title
        varchar2 asset_id FK
        varchar2 ward
        varchar2 priority
        varchar2 status
        varchar2 assignee
        varchar2 due
    }
    COMMAND_APPROVALS {
        varchar2 approval_id PK
        varchar2 command
        varchar2 asset_id FK
        varchar2 requested_by
        varchar2 requested_at
        varchar2 request_reason
        varchar2 risk
        varchar2 status
    }
    SENSOR_EVENTS {
        varchar2 event_id PK
        varchar2 asset_id FK
        varchar2 reading
        timestamp observed_at
        timestamp received_at
    }
    SENSOR_DEAD_LETTERS {
        varchar2 dead_letter_id PK
        varchar2 event_id
        varchar2 asset_id
        varchar2 reason
        timestamp received_at
    }
```

All six tables and their columns are defined in `backend/src/main/resources/db/changelog/001-schema.sql`; the diagram shows the table relationships. Table columns use `VARCHAR2` except asset health (`NUMBER(3)`) and sensor event/dead-letter timestamps (`TIMESTAMP`). Primary keys, asset foreign keys, and the asset health range have database constraints; most status values are not database enum/check constraints.

| Table/object | Purpose and important database behavior |
| --- | --- |
| `city_assets` | Seeded asset registry. `health` is constrained to 0–100. Asset IDs are department-code IDs such as `AQ-0001`. |
| `city_alerts` | Seeded operational alerts; each row references a valid city asset. |
| `work_orders` | Maintenance tasks linked to assets. |
| `command_approvals` | Requested operational commands and their review status; commands are not executed by the API. |
| `sensor_events` | Accepted event ledger. `event_id` primary key supplies duplicate protection. Partitioned monthly on `observed_at`; indexes support asset/time and replay queries. |
| `sensor_dead_letters` | Rejected events and reason. It can hold malformed or unknown asset IDs, so `asset_id` is intentionally not an FK. |
| `mv_aegis_asset_status` | On-demand materialized aggregate of asset counts and mean health by department/status. |
| `aegis_event_ops.replay_window` | PL/SQL cursor procedure for reading an event time window; the current REST replay route uses JPA instead. |

Accepted ingestion inserts into `sensor_events` and updates `city_assets.reading`/`updated_at` in the same JDBC transaction. Duplicate key exceptions return a duplicate response; invalid payloads and unknown asset IDs are inserted into `sensor_dead_letters` rather than `sensor_events`.

## 5. API reference

Base URL: `http://localhost:8080/api`

| Method | Endpoint | Description |
| --- | --- | --- |
| `GET` | `/health` | Counts assets, alerts, work orders, approvals, accepted events, and dead letters. |
| `GET` | `/assets` | List assets. Cached in Redis for 30 seconds. |
| `GET` | `/assets/{id}` | Get one asset. Cached in Redis for 30 seconds. |
| `PUT` | `/assets/{id}` | Update an asset; the path ID is used as the record ID. |
| `GET` | `/alerts` | List alerts. |
| `GET` | `/work-orders` | List work orders. |
| `GET` | `/approvals` | List command approvals. |
| `POST` | `/assets/{id}/commands` | Submit a command request for approval; requires `command` and `reason`. |
| `POST` | `/sensors/events` | Ingest a sensor event. Returns `202` for accepted events and `200` for duplicate or dead-letter outcomes. |
| `GET` | `/sensors/events/replay?since=<ISO-8601>` | Return up to 500 events observed after the supplied timestamp, ordered oldest first. Omitting `since` starts from the Unix epoch. |
| `GET` | `/sensors/dead-letters` | List rejected sensor events and reasons. |

Example ingestion request:

```json
{
  "eventId": "demo-event-001",
  "assetId": "AQ-0001",
  "reading": "42",
  "observedAt": "2026-12-02T10:00:00Z"
}
```

The command request body is `{ "command": "Restart pump", "reason": "Pressure test", "requestedBy": "Operator name" }`. `requestedBy` is optional in the backend model.

### Operations endpoints

- Health: `http://localhost:8080/actuator/health`
- Prometheus scrape: `http://localhost:8080/actuator/prometheus`
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- WebSocket telemetry: `ws://localhost:8080/ws/telemetry`

## 6. Local startup

### Start backend and required services

1. Install Docker Desktop with Docker Compose.
2. Copy `.env.example` to `.env` and replace the local passwords.
3. From the repository root, run:

   ```bash
   docker compose up --build
   ```

4. Wait for Oracle's health check; its first startup can take a few minutes. The API waits for Oracle, Redis, and Kafka health checks. The simulator starts after the API.

### Start observability tools

```bash
docker compose --profile observability up --build
```

- Prometheus: `http://localhost:9090`
- Grafana: `http://localhost:3000`
- Elasticsearch: `http://localhost:9200`

To index Kafka-consumed events, set `ELASTICSEARCH_ENABLED=true` in `.env` before running the observability profile. The Compose API URI defaults to `http://elasticsearch:9200`. Elasticsearch is optional; database replay and WebSocket broadcasting do not require it.

### Start the frontend separately

```bash
pnpm install
pnpm dev
```

Vite is configured to serve on port `8443`. The frontend API URL defaults to `http://localhost:8080/api`; set `VITE_API_URL` if the API is elsewhere. The dashboard derives the WebSocket host from that API URL.

## 7. Configuration reference

| Variable | Purpose | Default |
| --- | --- | --- |
| `ORACLE_PASSWORD` | Oracle administrative password for Compose | `local_sys_password` |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | API's Oracle JDBC connection | Local Oracle defaults in `application.properties` |
| `DB_POOL_SIZE` | Maximum Hikari pool size | `24` |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka bootstrap servers | `localhost:9092` outside Compose |
| `KAFKA_CONSUMER_GROUP` | Telemetry consumer group ID | `aegis-city-operations` |
| `REDIS_HOST`, `REDIS_PORT` | Redis connection | `localhost`, `6379` |
| `ELASTICSEARCH_ENABLED` | Enable telemetry search indexing | `false` |
| `ELASTICSEARCH_URIS` | Elasticsearch endpoint | `http://localhost:9200` |
| `VITE_API_URL` | Frontend API base URL | `http://localhost:8080/api` |
| `API_URL` | Simulator API base URL | `http://localhost:8080` |
| `SIMULATOR_CONCURRENCY` | Max concurrent sensor publish tasks | `32` |
| `SIMULATOR_BATCH_SIZE` | Events per simulator batch | `100` |
| `SIMULATOR_INTERVAL_MS` | Delay between simulator batches | `10000` |

The WebSocket endpoint restricts origins to the local Vite ports by default. Set `aegis.web.allowed-origins` in `backend/src/main/resources/application.properties` or supply the corresponding Spring property through the deployment environment when serving the UI from another origin.

## 8. CI and validation notes

`Jenkinsfile` builds the backend and frontend and builds the API and simulator Docker images on a Linux Jenkins agent with Java 21, Gradle, Node/Corepack/pnpm, and Docker available. `ops/prometheus.yml` scrapes the API every 15 seconds. Grafana's Prometheus datasource is provisioned from `ops/grafana/provisioning/datasources/prometheus.yml`.

The stack and documentation changes were not build-tested or started as part of this handoff. Before a deployment, run the backend Gradle build, frontend production build, and a Compose startup against a disposable database so Liquibase and service connectivity can be confirmed.

## 9. Key implementation files

| File | Responsibility |
| --- | --- |
| `backend/src/main/java/city/aegis/CityController.java` | REST endpoints. |
| `backend/src/main/java/city/aegis/CityService.java` | City operations, Redis cache annotations, event replay. |
| `backend/src/main/java/city/aegis/CityRepository.java` | Existing Oracle JDBC operations. |
| `backend/src/main/java/city/aegis/SensorEventJpaRepository.java` | Spring Data JPA event replay query. |
| `backend/src/main/java/city/aegis/TelemetryEventBus.java` | Kafka publisher/consumer and optional Elasticsearch indexing. |
| `backend/src/main/java/city/aegis/TelemetrySocketHandler.java` | Broadcasts consumed telemetry to WebSocket sessions. |
| `backend/src/main/resources/application.properties` | Backend connection, cache, search, JPA, and management settings. |
| `backend/src/main/resources/db/changelog/` | Liquibase schema and Oracle migrations. |
| `compose.yaml` | Local Oracle, Redis, Kafka, API, simulator, and optional observability services. |
| `Jenkinsfile` | Jenkins CI pipeline. |
| `src/App.tsx` | React dashboard and ECharts/WebSocket integration. |

## Java interview deep dive: algorithms, data structures, complexity

This project is an operations application, not an algorithms benchmark. It does **not** implement graph search, machine learning, custom sorting, or a sophisticated in-memory streaming algorithm. Be direct if asked: the interesting choices are correctness and data-access patterns around an event workflow. Do not claim an algorithm merely because the app uses Kafka or Oracle.

### Algorithms and patterns actually present

| Code path | Actual algorithm/pattern | Why it fits this demo | Complexity / boundary | When a different choice is better |
|---|---|---|---|---|
| `CitySeeder.run` | Deterministic nested enumeration: loop over 16 departments and 24 sample assets each; derive IDs/status/health/ward from loop indices and modular arithmetic | Repeatable seed data without a random generator or external fixture | O(D×A) inserts prepared as JDBC batches; 16×24 = 384 sample asset rows. The SQL writes still depend on DB I/O. | Production imports need validated source data, upserts, resumable batches, idempotent migrations/import jobs, and auditability. |
| Sensor ingestion | Validate required fields → check referenced asset → insert event using unique primary key → update current asset state in same DB transaction | Enforces the important invariant that an accepted event and latest reading move together; DB uniqueness is safe across concurrent requests | Indexed asset lookup and PK insert are typically O(log N) in B-tree index terms; do not promise exact Oracle internals. Transaction cost includes round trips and locks. | High-volume ingestion may need batched writes, partition-aware retention, queue buffering, and backpressure. Preserve idempotency and transaction semantics. |
| Duplicate handling | Database uniqueness constraint / idempotency key (`event_id`) with duplicate-key exception mapped to duplicate result | Database is the shared authority across API instances; avoids race-prone “check then insert” as the only defense | Unique-index lookup/insert roughly O(log N); one constraint check per insert. A pre-check alone would race under concurrency. | A separate idempotency store can help when request semantics span multiple writes/services, but it also needs atomicity/retention policy. Keep DB constraint as final guard when possible. |
| Invalid/unknown input | Guard-clause validation and dead-letter persistence | Rejected input stays inspectable with a reason; no asset FK on dead letters allows unknown IDs | Constant number of field checks plus one asset query and insert; DB costs dominate. | At large volume, asynchronous quarantine, capped retention, reason codes, privacy controls, and replay tooling may be necessary. |
| Event replay | Database query filters `observed_at > since`, orders ascending, returns at most 500; Spring Data method is `findTop500ByObservedAtAfterOrderByObservedAtAsc` | Bounded response and chronological replay; index/partition can help time-window reads | Work is driven by matching rows and sorting/index plan; worst case without usable index can scan/sort many rows. `Top500` caps output, not necessarily all DB work. | Cursor/keyset pagination (`observed_at, event_id`) is more stable for deep pagination and timestamp ties; expose a continuation token for larger exports. |
| Asset cache | Cache-aside via Spring `@Cacheable`, short TTL, evict on writes | Fast repeated reads; short expiry limits stale period if an invalidation is missed | Cache hit avoids SQL, miss reads Oracle. Evicting all asset entries is simple but can churn with many assets. | Targeted key eviction or versioned cache keys for scale; no cache if DB/load metrics don't justify complexity. Multi-instance cache consistency still needs clear rules. |
| Seed inserts | JDBC `batchUpdate` for repeated rows | Reduces per-row application/DB call overhead during startup | O(n) rows and data transfer; batch size and DB limits matter at larger scale. | Chunked batches and staging/merge for large imports. |
| Stable ordering | SQL `ORDER BY` for assets and operational lists | Deterministic UI output; sort is delegated to DB | Sort cost depends on index/plan and result size; no pagination currently for lists. | Add filtering, indexed pagination, and stable tie-break columns for production-scale result sets. |
| Telemetry fan-out | Kafka producer and consumer; consumer broadcasts to WebSocket clients and optionally indexes into Elasticsearch | Decouples request path from UI/search consumers; Kafka can buffer/replay within retention for consumers | Broker/network and consumer lag dominate; WebSocket broadcast work grows with connected sessions. The code does not establish end-to-end exactly-once processing. | Outbox + idempotent consumer, retry/backoff, DLQ, consumer lag monitoring, bounded WebSocket queues, and load shedding. |
| Asset generation formulas | Modular arithmetic such as `(i*3+d)%7` distributes repeatable sample statuses | Compact deterministic fixture generation | O(1) work per sample; formulas are not business rules or predictive algorithms. | Real status should come from domain rules / sensor thresholds with versioned configuration and validation. |

### Interview-level algorithm questions

**“Which algorithm is the most important in your project?”**

“There isn’t a bespoke algorithm like Dijkstra or a recommendation model here. The important correctness pattern is idempotent event ingestion: validate, use a stable event ID backed by a database uniqueness constraint, and update the event ledger and asset state in one transaction. For read/replay, the database filters and orders by event time with a bounded 500-row result. I chose those because correctness and bounded responses matter more here than inventing a custom in-memory algorithm.”

**“Why not check whether the event ID exists before inserting?”**

“A pre-check can improve the friendly response in some cases, but it cannot be the correctness mechanism: two concurrent requests can both see ‘not present’ and then both attempt the insert. The unique constraint serializes that decision at the durable store. The current code attempts the insert and handles the duplicate-key result. If read-before-write is added, the constraint must remain.”

**“What is the best algorithm?”**

“There is no universally best algorithm. I choose based on input size, latency and memory limits, correctness requirements, data distribution, and operational complexity. In this path I prefer the database constraint over an in-memory set because it works across concurrent API instances and restarts. For a bounded replay endpoint I prefer an indexed time-range query with a cap. If data volume or requirements change, I’d benchmark a cursor approach rather than assume the current one scales.”

**“How would you make replay more robust?”**

“Use a deterministic composite cursor, for example `(observed_at, event_id)`, because multiple events can share the same timestamp. Query the next page with `observed_at > lastTime OR (observed_at = lastTime AND event_id > lastId)`, order by both columns, and cap each page. That avoids offset pagination’s increasing scan cost and avoids skipping/duplicating ties. The current route is a simple first page capped at 500, not a full cursor API.”

**“What data structure did you choose?”**

“The business records live in Oracle tables, and API responses are Java `List`s/`Map`s and records. I didn’t build a custom in-memory index. That is intentional: the registry and deduplication must be shared and durable across requests and service instances. The JVM data structures hold bounded response data; Oracle owns identity and relationships.”

**“Can you state Big-O?”**

“Seeder generation itself is O(departments × samples per department), and inserts are batched. Replay output is capped at 500, but query complexity depends on Oracle’s plan and whether it can use the time index/partition pruning; a cap does not guarantee only 500 rows were examined. A primary-key or indexed lookup is generally logarithmic in index size, though real latency includes I/O, cache, locks, and network. I’d inspect the execution plan and benchmark representative data before making a performance claim.”

## Java implementation details to be ready to discuss

### Ingestion call chain

`CityController.ingest` maps the request body to a `SensorEvent` and calls `CityService.accept`; the service delegates to `CityRepository.accept`. The repository method is `@Transactional`. It rejects missing required values to `sensor_dead_letters`, checks asset existence, inserts into `sensor_events`, catches `DuplicateKeyException`, then updates `city_assets.reading` and `updated_at`. If the service returns `accepted`, the controller calls `TelemetryEventBus.publish` using the event ID as Kafka key. This means database commit and Kafka publish are separate boundaries, and the controller does not wait for Kafka send acknowledgement in the current implementation.

**Good answer if challenged:** “The durable DB transaction protects the accepted event and latest asset state. Kafka publishing happens afterward and is not atomic with that commit; the current demo can have a publish gap, and the asynchronous send result is not used as a delivery guarantee. I would fix this with an outbox row written in the same Oracle transaction and a relay that publishes/retries, plus an idempotent consumer.”

### Transaction nuance

The `@Transactional` method groups its JDBC work. The event insert and latest reading update are in the same Oracle transaction. The asset existence check is a separate read in that transaction; the FK on accepted `sensor_events.asset_id` is still the final referential integrity check if a race deletes the asset. Current endpoints do not expose asset deletion, but the invariant is worth knowing. Dead-letter insert also occurs inside the transaction for validation failures. Verify actual rollback behavior and error mapping before describing corner cases as guaranteed.

### Java language / framework concepts

- **Records:** immutable-ish data carriers for request/model types; record components generate accessors, constructor, equality, and hash code. They do not validate input automatically.
- **Constructor injection:** dependencies are explicit and testable; fields can remain final.
- **`JdbcTemplate`:** parameterized SQL (`?`) and row mappers reduce boilerplate; dynamic table count is protected by a fixed allowlist because SQL identifiers cannot be bound as ordinary values.
- **`@Transactional`:** declarative transaction boundary managed through Spring proxying; self-invocation and non-Spring calls can bypass proxy behavior. Method is public and called through the injected repository bean.
- **Spring cache annotations:** proxy-based caching; calls must cross the Spring proxy. `@CacheEvict(allEntries=true)` is deliberately broad/simple and may be inefficient at scale.
- **Exception translation:** Spring translates JDBC constraint failures into `DuplicateKeyException`; catching the specific duplicate error prevents treating every DB failure as a duplicate.
- **`ObjectProvider`:** optional/lazy access to Elasticsearch integration, matching the disabled-by-default search feature.
- **Null safety:** request fields are checked in repository, but stronger bean validation (`@Valid`, constraints) at the API boundary would make contracts clearer. Null request body handling should also be considered.
- **Time:** API uses `Instant` and Oracle `TIMESTAMP` for sensor event times. Operational time labels such as `"just now"` are demo strings, not production timestamps.

## Database schema deep dive

### Tables, keys, constraints, and why they exist

| Table | Primary key | Foreign keys / constraints | Access pattern and design note |
|---|---|---|---|
| `city_assets` | `asset_id` | `health` is required and constrained 0–100; key descriptive fields are `NOT NULL` | Parent entity. IDs like `AQ-0001` are generated sample identifiers. Asset list orders by ID; detail is equality lookup by PK. |
| `city_alerts` | `alert_id` | `asset_id NOT NULL REFERENCES city_assets` | An alert is associated to a known asset. Demo query orders by `alert_id DESC`; this is not a proper severity/time workflow sort. |
| `work_orders` | `work_order_id` | `asset_id NOT NULL REFERENCES city_assets` | Maintenance record linked to asset. Demo query orders by work-order ID descending. |
| `command_approvals` | `approval_id` | `asset_id NOT NULL REFERENCES city_assets` | Review record for requested action; current API records requests, does not execute the command. `requested_at` is a string in the sample schema. |
| `sensor_events` | `event_id` | `asset_id NOT NULL REFERENCES city_assets`; observed/received times required | Accepted telemetry ledger. PK is idempotency guard. Monthly range interval-partitioned on `observed_at`; indexes `(asset_id, observed_at)` and `(observed_at, event_id)`. |
| `sensor_dead_letters` | `dead_letter_id` | No asset FK intentionally; reason and received time required | Rejected events can include unknown asset IDs, so enforcing an FK here would prevent recording the rejection. Index on `received_at` supports newest-first listing. |

### Relationship cardinalities

- One asset can have zero or many alerts; every alert row references one asset.
- One asset can have zero or many work orders; every work order references one asset.
- One asset can have zero or many command approval rows; each approval references one asset.
- One asset can have zero or many accepted sensor events; each accepted event references one asset.
- Dead letters are intentionally outside this FK graph and may refer to an unknown/missing asset.

### Data types and modeling choices

- Oracle `VARCHAR2` stores IDs, names, statuses, categories, readings, and several operational time labels. This is flexible for demo display but weakly typed for date arithmetic, ordering, and validation.
- `health NUMBER(3)` plus `CHECK (health BETWEEN 0 AND 100)` demonstrates database-enforced domain validation, in addition to Java validation.
- Sensor `observed_at` and `received_at` use `TIMESTAMP`; they distinguish source event time from API arrival time.
- `event_id` is `VARCHAR2(80)`; dead-letter ID is UUID text (`VARCHAR2(36)`).
- There are no database check constraints/enums for most status/severity/priority strings, and no tenant/auth columns. Those are production hardening topics.
- Multiple domain fields are denormalized for convenient dashboard reads. For a more mature domain, define normalized lookup/reference tables or controlled codes where integrity and reporting need it; avoid normalizing merely for theory.

### Indexes, partitioning, materialized view, and PL/SQL

- PK constraints create indexes used for stable identity and lookup.
- `ix_sensor_events_asset_time(asset_id, observed_at)` supports asset history lookup.
- `ix_sensor_events_observed_at(observed_at, event_id)` supports time-based replay ordering and tie-breaking candidate.
- Monthly interval partitioning on `observed_at` helps lifecycle management/time pruning at scale. The existing initial partition boundary is January 2026; later partitions are interval generated. For this seeded low-volume demo, it is an architectural demonstration rather than a measured necessity.
- `mv_aegis_asset_status` groups by department/status with `COUNT(*)` and `AVG(health)`, complete refresh on demand. No app scheduler currently refreshes it, and dashboard use should not be claimed unless verified.
- PL/SQL package `AEGIS_EVENT_OPS.replay_window` opens an ordered, limited time-range cursor. The current REST endpoint instead calls the JPA repository method. Be clear that the package exists but is not the active route implementation.

### Schema improvement answer

“If I were taking this toward production, I’d first make operational timestamps typed (`TIMESTAMP WITH TIME ZONE` or a UTC convention), represent measurements with numeric value plus unit/sensor schema rather than an untyped string, constrain status and severity domains, and add indexes based on actual query plans. I’d design event retention/partition maintenance and replay cursor keys explicitly. I’d also add an outbox table with a status/retry model to bridge DB commit to Kafka. I would validate each change against product requirements and measured query plans, not add indexes or tables speculatively.”

### Common schema traps

- **Why both `observed_at` and `received_at`?** Event time vs ingestion time; useful for lateness and pipeline lag.
- **Why no FK on dead-letter asset ID?** So unknown IDs can be recorded as evidence of invalid input.
- **Why primary key on `event_id`?** Durable uniqueness across API instances and restarts; prevents duplicate accepted records.
- **Can `sensor_events` and `city_assets` be inconsistent?** The event insert and asset update commit together in ingestion, and FK protects the relationship. Other writers would need to preserve the same rule.
- **Is the partitioning always faster?** No. Benefit depends on data volume, predicates, partitions, stats, and plan. It can add operational overhead.
- **Is the materialized view current?** It is on-demand and no refresh schedule is configured, so it can be stale after writes.

## No-surprise Java manager drill

When asked any technical question, use this order: **direct answer → current implementation → limitation → best next step**. For example:

“Current implementation uses X because Y. Its limit is Z. If the requirement becomes R, I’d change it to W and validate using [measurement/test].”

Never bluff on an unfamiliar topic. Say what you know, state the assumption, and reason forward. Managers often follow the answer by asking about concurrency, failure, cost, observability, and how you know the change worked.
