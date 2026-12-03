# AEGIS — Smart City Operations Platform

AEGIS brings simulated city operations into one place. It tracks city assets and sensor readings, presents alerts and maintenance work, and routes operational commands for review. A React dashboard provides the operations interface, while a Java backend manages the API, event ingestion, and persistent city data.

All city records and telemetry are synthetic.

## Capabilities

- **City asset registry:** 384 seeded assets across 16 departments and eight wards.
- **Sensor ingestion:** accepts timestamped readings, rejects unknown assets, and records event identifiers and rejection reasons for review. Kafka publishes accepted events to a replayable telemetry topic; consumer groups feed connected dashboards over WebSocket.
- **Duplicate protection:** Oracle enforces unique sensor event IDs so repeated submissions do not update an asset twice.
- **Operations data:** REST APIs serve city alerts, work orders, and command approvals.
- **Command requests:** records requested actions and their reasons for supervisor review.
- **Concurrent simulation:** a separate Java service publishes configurable batches of synthetic events using Java 21 virtual threads.
- **Operational visibility:** Actuator health and metrics endpoints, Prometheus metrics, Grafana dashboards, and optional Elasticsearch indexing for telemetry search.
- **API reference:** interactive Swagger UI generated from the REST API.

## Architecture

```mermaid
flowchart LR
    SIM[Sensor simulator<br/>Java 21] -->|Concurrent HTTP events| API[City API<br/>Spring Boot]
    UI[React dashboard] -->|REST| API
    API -->|Spring JDBC + JPA/Hibernate| ORA[(Oracle Database Free)]
    API --> REDIS[(Redis cache)]
    API --> KAFKA[(Kafka telemetry topic)]
    KAFKA -->|Consumer group| WS[WebSocket clients]
    KAFKA -. optional indexing .-> ES[(Elasticsearch)]
    API -->|Versioned SQL changes| LIQ[Liquibase]
    API --> MET[Actuator<br/>Prometheus]
```

Docker Compose runs the city API, simulator, Oracle, Kafka, and Redis. Liquibase versions the schema, including monthly sensor-event partitions, replay indexes, an on-demand asset-status materialized view, and the `AEGIS_EVENT_OPS` PL/SQL replay helper. Spring JDBC handles existing operational queries and transactions; Spring Data JPA/Hibernate provides typed sensor-event replay queries. Redis caches asset reads for 30 seconds and the API evicts those entries when telemetry or asset updates arrive. Accepted sensor events publish to Kafka and are delivered to WebSocket clients by a consumer group. The database remains the durable replay source through `GET /api/sensors/events/replay`.

## Technology

| Area | Technologies |
| --- | --- |
| Backend | Java 21, Spring Boot, Spring MVC, Spring Data JPA, Hibernate, Spring JDBC |
| Messaging and caching | Apache Kafka, consumer groups, Oracle-backed event replay, Redis |
| Database | Oracle Database Free, PL/SQL, range partitioning, indexes, materialized views, Liquibase |
| Enterprise infrastructure | Linux, Bash, Docker, Jenkins, Prometheus, Grafana, optional Elasticsearch |
| Dashboard | React, TypeScript, WebSocket, Apache ECharts, Vite, Tailwind CSS |

## Start the services

Requirements: Docker Desktop with Docker Compose and enough memory for Oracle Database Free. The optional observability profile also starts Elasticsearch and needs more memory.

From the repository root:

```bash
docker compose up --build
```

The first Oracle startup can take a few minutes. The city API waits for the database health check before starting. Once the API is available, the sensor simulator begins publishing batches of readings.

| Service | Address |
| --- | --- |
| City API | `http://localhost:8080/api` |
| API health | `http://localhost:8080/actuator/health` |
| Prometheus metrics | `http://localhost:8080/actuator/prometheus` |
| Kafka | `localhost:9092` |
| Redis | `localhost:6379` |
| Telemetry WebSocket | `ws://localhost:8080/ws/telemetry` |
| Swagger UI | `http://localhost:8080/swagger-ui/index.html` |
| Oracle listener | `localhost:1521/FREEPDB1` |

Start Grafana, Prometheus, and Elasticsearch when you need the optional observability tools:

```bash
docker compose --profile observability up --build
```

Grafana is available at `http://localhost:3000` and Prometheus at `http://localhost:9090`. Set `ELASTICSEARCH_ENABLED=true` in `.env` to index consumed telemetry events in Elasticsearch. The event stream continues to WebSocket clients if search indexing is disabled or unavailable. `Jenkinsfile` defines the Linux/Java 21 CI pipeline, and `ops/start-local.sh` is a Bash helper for starting the services.

Stop the services with:

```bash
docker-compose down
```

Database files persist in the `oracle-data` Docker volume. To reset the database and remove its stored data, run `docker-compose down -v`.

### Local credentials

Compose includes development credentials for local use. To override them, copy `.env.example` to `.env` and change both passwords before starting the services. Do not use the example credentials outside a local environment.

## API

All application endpoints are under `/api`.

| Method | Endpoint | Description |
| --- | --- | --- |
| `GET` | `/health` | Counts for assets, alerts, work orders, approvals, and sensor events |
| `GET` | `/assets` | List city assets |
| `GET` | `/assets/{id}` | Retrieve one asset |
| `PUT` | `/assets/{id}` | Update asset details |
| `GET` | `/alerts` | List city alerts |
| `GET` | `/work-orders` | List maintenance work orders |
| `GET` | `/approvals` | List command requests awaiting review |
| `POST` | `/assets/{id}/commands` | Submit a command request with a reason |
| `POST` | `/sensors/events` | Submit one sensor reading |
| `GET` | `/sensors/events/replay?since=<ISO-8601>` | Replay up to 500 durable events from the requested time |
| `GET` | `/sensors/dead-letters` | List rejected sensor events |

Example sensor event:

```json
{
  "eventId": "demo-event-001",
  "assetId": "AQ-0001",
  "reading": "42",
  "observedAt": "2026-12-02T10:00:00Z"
}
```

The first valid submission returns `202 Accepted`. Reusing an event ID returns `200 OK` with a duplicate status. Events missing required fields and events referencing unknown assets are recorded in the dead-letter table with their rejection reason.

## Configure the simulator

The `sensor-simulator` service reads these environment variables:

| Variable | Default | Description |
| --- | --- | --- |
| `API_URL` | `http://localhost:8080` | Base URL for the city API |
| `SIMULATOR_CONCURRENCY` | `32` | Maximum concurrent publishing tasks |
| `SIMULATOR_BATCH_SIZE` | `100` | Events submitted per batch |
| `SIMULATOR_INTERVAL_MS` | `10000` | Delay between batches |

The API also supports `DB_URL`, `DB_USER`, `DB_PASSWORD`, and `DB_POOL_SIZE` for database connection configuration.

## Dashboard

The dashboard can run separately with Node.js and pnpm:

```bash
pnpm install
pnpm dev
```

Vite prints the local dashboard URL. The frontend API base defaults to `http://localhost:8080/api`; set `VITE_API_URL` to use another address.

## Project structure

```text
backend/
  src/main/java/city/aegis/              City API, service, JDBC repository
  src/main/resources/db/changelog/       Liquibase schema changes
  sensor-simulator/                      Concurrent event publisher service
  Dockerfile                             Multi-stage Java container builds
compose.yaml                             Local Oracle and application services
src/                                     React dashboard
```
