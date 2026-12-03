# AEGIS Project Handoff

## 1. Project overview

AEGIS is a synthetic smart-city operations platform. The React dashboard covers city assets, alerts, work orders, command approvals, reports, and AI evaluation. The Java API serves operational data, receives sensor events, writes accepted events and asset readings to Oracle, then publishes telemetry for live dashboard updates.

The main Java backend is in `backend/`. The React frontend is in `src/`. Local services and their configuration are in `compose.yaml`.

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
