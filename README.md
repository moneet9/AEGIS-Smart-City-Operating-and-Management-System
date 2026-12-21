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
- **Telemetry forecasting:** per-asset short-range forecasts use ordinary least-squares regression over structured sensor history and include a residual-based prediction interval.
- **AEGIS AI insights:** optional Spring AI chat explains city snapshots and sensor forecasts from read-only database context; it cannot execute commands.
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
    API -->|Spring AI chat and embeddings| LM[LM Studio local models]
    API -->|Vector similarity search| ORA[(Oracle 23ai vector store)]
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

## Deploy the city API to external Tomcat (no Docker)

The API is packaged as a WAR for an external servlet container while retaining the executable JAR build. Use Java 21 and Tomcat 10.1 (Jakarta Servlet 6). Spring Boot WAR deployment requires `SpringBootServletInitializer` and the embedded Tomcat dependency marked as provided; this project configures both. See [Spring Boot traditional deployment](https://docs.spring.io/spring-boot/3.5/how-to/deployment/traditional-deployment.html) and [Tomcat 10.1 documentation](https://tomcat.apache.org/tomcat-10.1-doc/).

You still need reachable Oracle, Redis, and Kafka services. Set connection values as environment variables so credentials stay outside the WAR. On Windows, add `set "DB_URL=jdbc:oracle:thin:@//db-host:1521/FREEPDB1"`, `set "DB_USER=AEGIS"`, `set "DB_PASSWORD=..."`, `set "REDIS_HOST=..."`, and `set "KAFKA_BOOTSTRAP_SERVERS=host:9092"` to Tomcat’s `bin/setenv.bat`; on Linux, set the same variables in `bin/setenv.sh`.

Build the API WAR and standalone simulator JAR from `backend`:

```powershell
gradle :bootWar :sensor-simulator:bootJar
```

Copy `backend/build/libs/aegis.war` to Tomcat’s `webapps` directory and start Tomcat. The application context is `/aegis`; check `http://localhost:8080/aegis/actuator/health` and open `http://localhost:8080/aegis/swagger-ui/index.html`. The simulator is a separate non-web Spring application. Run `sensor-simulator/build/libs/sensor-simulator.jar` as a background service with `API_URL=http://localhost:8080/aegis` and the simulator settings, managed by Windows Service Wrapper or systemd.

The React dashboard is a separate static frontend. After its Vite build works, copy the generated files into Tomcat’s `webapps/ROOT` (or host them on a static web server) and set `VITE_API_URL` to `/aegis/api` before building. This checkout’s Vite config imports a missing `.figma/make/site.json`, so resolve that project-file issue before producing the frontend bundle.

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
| `GET` | `/assets/{id}/forecast?horizon=12` | Forecast upcoming readings; requires at least eight structured readings |
| `POST` | `/ai/insights` | Optional city assistant. Body: `{"question":"Summarize current warnings","assetId":"EL-0009"}`; `assetId` is optional |
| `POST` | `/ai/assets/{id}/insights?horizon=12` | Optional natural-language explanation of one asset forecast |
| `POST` | `/ai/knowledge/documents` | Add or replace a knowledge document; requires `X-AEGIS-Knowledge-Key` |
| `GET` | `/ai/knowledge/search?question=...&category=safety&topK=6` | Inspect retrieved text passages and source metadata |
| `DELETE` | `/ai/knowledge/documents?category=safety&source=manual.md` | Remove all chunks for a source; requires the knowledge key |
| `GET` | `/sensors/dead-letters` | List rejected sensor events |

Example sensor event:

```json
{
  "eventId": "demo-event-001",
  "assetId": "AQ-0001",
  "value": 42.0,
  "unit": "µg/m³",
  "status": "NORMAL",
  "observedAt": "2026-12-02T10:00:00Z"
}
```

The first valid submission returns `202 Accepted`. Reusing an event ID returns `200 OK` with a duplicate status. Events missing required fields and events referencing unknown assets are recorded in the dead-letter table with their rejection reason.

### Forecasting and AI

The forecast endpoint fits a transparent linear regression to the latest 500 numeric readings for one asset. It requires at least eight readings, predicts up to 48 median sampling intervals ahead, and reports a residual-based 95% prediction interval. This is a short-range baseline, not a failure-prediction model; validate and calibrate it against real sensor history before operational use. The simulator needs several cycles before each asset has enough readings to forecast.

The AI assistant uses LM Studio’s local OpenAI-compatible server for chat and text embeddings, and Oracle 23ai for persistent vector search. Spring AI exposes LM Studio through its OpenAI model client by changing the base URL and model identifier; Oracle 23ai is supported as a Spring AI vector store. [LM Studio API compatibility](https://lmstudio.ai/docs/developer/openai-compat), [Spring AI provider setup](https://docs.spring.io/spring-ai/reference/get-started/choose-provider.html), [Spring AI Oracle vector store](https://docs.spring.io/spring-ai/reference/integrations/vector-stores/oracle.html).

Start LM Studio’s local server on port 1234, load one instruct/chat model and one embedding model, and copy the exact model identifiers shown by LM Studio. In `.env`, set `AI_ENABLED=true`, `AI_MODEL_PROVIDER=openai`, `AI_EMBEDDING_PROVIDER=openai`, `AI_VECTORSTORE_PROVIDER=oracle`, `RAG_ENABLED=true`, `AI_CHAT_MODEL=<loaded-chat-model-id>`, `AI_EMBEDDING_MODEL=<loaded-embedding-model-id>`, and a long random `RAG_INGEST_API_KEY`. Compose connects to `http://host.docker.internal:1234/v1`; when running the backend directly on the host, use `http://localhost:1234/v1`. `RAG_INITIALIZE_SCHEMA=true` lets Spring AI create its Oracle vector table. The default settings leave chat and RAG disabled.

Ingest operational documents as JSON using the knowledge key. Example:

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/ai/knowledge/documents `
  -Headers @{ "X-AEGIS-Knowledge-Key" = $env:RAG_INGEST_API_KEY } `
  -ContentType "application/json" `
  -Body (@{ title="Pump maintenance guide"; source="pump-maintenance.md"; category="maintenance"; content="Paste document text here." } | ConvertTo-Json)
```

Ingestion replaces a source’s old chunks, breaks text into paragraph-aware overlapping chunks, and records title, source, category, and chunk metadata. Retrieval applies an optional category filter, a similarity threshold, and a small lexical rerank over vector-search candidates. Ask AEGIS then supplies retrieved passages to the local chat model and returns source references; it says when the documents do not contain an answer. Keep the ingestion key private. The assistant is read-only and does not run commands.

Embeddings retrieve semantically related text; they do not forecast numeric time series. AEGIS forecasts sensor values with the separate regression endpoint. No autonomous command agent is included because a model should not control city infrastructure through an unreviewed chat loop.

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
