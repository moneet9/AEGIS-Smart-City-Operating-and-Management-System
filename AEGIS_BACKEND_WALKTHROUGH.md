# AEGIS backend walkthrough and AI handoff

## Start here

AEGIS is a synthetic smart-city operations platform. A separate sensor simulator sends readings to a Spring Boot API. The API validates and stores events in Oracle, updates the current asset snapshot, and publishes accepted events to Kafka. A Kafka listener broadcasts messages to WebSocket clients. Redis caches asset reads. Optional search and AI services extend this path.

This guide describes the current repository, especially the Java backend. Read the source files named below before changing behavior. The connected city view now sends simulation targets to the backend and reads persisted telemetry through WebSocket and a snapshot endpoint. The backend sensor simulator is a separate Java application.

## Architecture at a glance

1. Sensor simulator creates an asset-aware synthetic reading.
2. HTTP POST /api/sensors/events reaches CityController.
3. CityService.accept delegates to the transactional CityRepository.accept.
4. The repository checks fields and asset existence, inserts a unique event, then updates the asset snapshot.
5. Invalid or unknown-asset events are recorded in sensor_dead_letters. Duplicate event IDs return duplicate.
6. After the service returns accepted, the controller calls TelemetryEventBus.publish.
7. Kafka receives the serialized event keyed by event ID. A listener broadcasts its JSON to WebSocket sessions.
8. Optional Elasticsearch indexing runs in the listener. Indexing failure is currently ignored.
9. Historical replay reads Oracle through a Spring Data JPA repository.

The database commit and Kafka send are separate operations. A successful HTTP response does not establish that Kafka acknowledged publication. There is no transactional outbox in this path. The event ID key does not guarantee per-asset ordering.

## Technology map

### Java 21

Java implements the API and the simulator. Records in CityModels.java carry immutable field values for assets, events, alerts, work orders and approvals. The simulator uses a virtual-thread-per-task executor with a semaphore to limit concurrent HTTP calls. Virtual threads reduce thread-management overhead for blocking I/O. The semaphore protects downstream capacity.

### Spring Boot and Spring MVC

AegisApplication.java starts the backend. Spring creates and injects components marked as services, repositories and controllers. CityController.java maps HTTP routes and constructs responses. CityService.java coordinates repository access and caching. CityRepository.java contains explicit SQL via JdbcTemplate.

Spring transaction interception applies to the public repository accept method. The insert and snapshot update belong to that transaction. Check transaction behavior with integration tests when changing exceptions or method boundaries.

### Oracle and JDBC

Oracle is the durable system of record. CityRepository uses parameterized JDBC operations for assets, events and operational records. HikariCP manages the connection pool. Compose configures a pool size of 24 and application properties set a 3-second acquisition timeout.

A sensor event contains an event ID, asset ID, numeric value, unit, status and observation time. The repository stores the value and unit separately as well as a formatted reading. Received time records server arrival. The current snapshot is updated on accepted arrival, so an old observation can overwrite a newer snapshot. Address this with a timestamp-based conditional update if latest observation time must win.

### JPA and Hibernate

Spring Data JPA provides SensorEventJpaRepository and maps SensorEventRecord to stored rows. The derived query findTop500ByObservedAtAfterOrderByObservedAtAsc returns up to 500 events after a timestamp in ascending order. The replay endpoint uses this query. It does not provide cursor pagination or an asset filter today.

Hibernate schema generation is disabled. Liquibase owns schema changes. JDBC handles ingestion while JPA supplies typed replay access. Keep transaction participation and persistence-context freshness in mind when mixing the two.

### Liquibase and Oracle SQL

The master changelog is backend/src/main/resources/db/changelog/db.changelog-master.xml. The SQL files cover base schema, Oracle analytics and structured telemetry. Review them in order. The analytics migration includes partitioning, replay indexes, an on-demand materialized view and a PL/SQL helper.

Liquibase records applied changesets so deployments can apply pending changes. Add a new changeset for a new schema change. Test both fresh installation and upgrade from an existing database. Partition pruning requires a suitable time predicate. Indexes improve selected reads while adding write cost. Materialized views need refresh planning.

### Kafka

TelemetryEventBus.java uses KafkaTemplate to send JSON to the configured telemetry topic, normally city.telemetry.v1. The producer key is the event ID. The KafkaListener consumes messages using the configured consumer group and calls the socket broadcaster.

Kafka is asynchronous and partitioned. Ordering is limited to a partition. Multiple members of one group divide partitions, while separate groups receive independent streams. The current send call returns asynchronously and its completion is not awaited. Publication failures can therefore leave a stored event without a live notification. A transactional outbox and idempotent consumers are possible improvements.

### WebSocket

RealtimeConfig.java and TelemetrySocketHandler.java connect the broadcast path to WebSocket sessions. The listener sends the serialized event to connected clients. WebSocket pushes live changes without repeated polling. Disconnected clients can miss notifications. A reconnecting client needs a replay strategy and overlap deduplication to recover reliably.

### Redis

CacheConfig.java defines a Redis cache manager with a 30-second TTL and JSON values. CityService caches the asset list and individual asset lookups. Asset updates and the accept path evict both caches. This can reduce repeated Oracle reads between updates. Frequent sensor events also cause frequent eviction, so measure the hit rate before assuming caching helps under sustained ingestion.

Redis is disposable cache state. Oracle retains the authoritative records. Cache failure behavior depends on Spring error handling. Test outages before promising automatic fallback.

### Sensor simulator

The backend/sensor-simulator module runs independently. ConcurrentSensorPublisher.java maintains per-asset series and uses department-specific profiles. Its ASMA model combines seasonal patterns, prior observations, noise and bounded values. The scheduler selects a batch, submits tasks to virtual threads, limits simultaneous requests with a semaphore and waits for completion using a latch. Batch size and concurrency are configurable. This produces synthetic traffic for demonstrations and testing.

### Forecasting and optional AI

TelemetryForecastService.java computes a linear regression from up to 500 structured readings for an asset. It requires at least eight points with the latest unit, estimates a median sampling interval and returns 1 to 48 future points with approximate prediction intervals. The intervals depend on statistical assumptions and are not guarantees.

AiInsightService.java is conditional on AI configuration. It builds context from current city data and, when available, the numeric forecast. Spring AI ChatClient sends a request to the configured compatible model provider. Optional RagKnowledgeService retrieves reference passages for grounded answers. Vector storage is configured for Oracle when enabled. The local model can be served by LM Studio. AI is disabled by default and does not replace the numeric forecasting algorithm.

### Elasticsearch

The optional search path indexes telemetry documents after the listener broadcasts an event. Search is disabled by default. The current listener catches indexing errors without retrying them, so the search index can diverge from Oracle. Add observable retry or reconciliation if search becomes a required feature.

### Docker and Gradle

backend/build.gradle defines the Java toolchain, Spring dependencies and build tasks. backend/settings.gradle defines plugin versions and includes the simulator module. backend/Dockerfile builds artifacts with Gradle and runs them in Java 21 runtime images. Compose starts Oracle, Redis, Kafka, city-api and sensor-simulator. Named volumes retain data across ordinary shutdowns. Health checks coordinate dependency readiness.

### Prometheus, Grafana and Jenkins

Spring Actuator and Micrometer expose metrics, including a Prometheus endpoint. The optional observability Compose profile starts Prometheus and Grafana along with Elasticsearch. Prometheus scrapes metrics and Grafana presents dashboards using provisioning files under ops. Jenkinsfile defines the repository's CI pipeline. Inspect it for the exact stages before extending the build.

## API map

| Method and path | Purpose |
| --- | --- |
| GET /api/health | Counts and application status |
| GET /api/assets | List assets |
| GET /api/assets/{id} | Retrieve one asset |
| PUT /api/assets/{id} | Update an asset |
| GET /api/alerts | List alerts |
| GET /api/work-orders | List work orders |
| GET /api/approvals | List command approvals |
| POST /api/assets/{id}/commands | Request an approval |
| POST /api/sensors/events | Ingest one reading |
| GET /api/sensors/events/replay?since=... | Replay up to 500 events after an instant |
| GET /api/sensors/dead-letters | List rejected event records |
| GET /api/assets/{id}/forecast?horizon=12 | Compute a numeric forecast |

Accepted ingestion returns HTTP 202 with status accepted. Duplicate and dead-letter outcomes currently return HTTP 200 with a status field. Clients must inspect the body. Invalid JSON can fail during HTTP parsing before repository validation.

## Example event

Use an asset ID already present in the database and a unique event ID. Observation time must be an ISO-8601 instant.

~~~json
{
  "eventId": "example-event-001",
  "assetId": "WS-0001",
  "value": 52.4,
  "unit": "L/s",
  "status": "NORMAL",
  "observedAt": "2026-01-01T12:00:00Z"
}
~~~

Submitting the same ID again should produce duplicate when the first insert succeeded. An unknown asset should produce dead-lettered. Check actual seeded IDs through GET /api/assets.

## Code reading order

1. compose.yaml and backend/build.gradle for runtime dependencies.
2. CityModels.java for data contracts.
3. CityController.java for entry points and HTTP outcomes.
4. CityService.java and CacheConfig.java for caching boundaries.
5. CityRepository.java for SQL, validation and transaction behavior.
6. db/changelog for physical schema and migrations.
7. TelemetryEventBus.java and TelemetrySocketHandler.java for live delivery.
8. SensorEventJpaRepository.java and SensorEventRecord.java for replay mapping.
9. ConcurrentSensorPublisher.java for generated workload.
10. TelemetryForecastService.java, AiInsightService.java and RagKnowledgeService.java for forecasting and optional model context.

## Local operation

From the repository root, run .\\start-project.ps1 to start the frontend and Docker services. Run .\\stop-project.ps1 to stop the recorded session. Docker startup can take several minutes on a fresh Oracle installation. The scripts have syntax checks, but a complete Docker startup has not been verified here.

For backend-only work, use docker compose up --build -d. Use docker compose ps to inspect service state and docker compose logs city-api to read API logs. Use docker compose down for ordinary shutdown. Avoid removing named volumes unless data loss is intended.

The API listens on port 8080. Swagger UI is at http://localhost:8080/swagger-ui/index.html. The optional observability profile can be started with docker compose --profile observability up --build -d. Grafana uses port 3000 and Prometheus port 9090. The simulator publishes in batches after startup.

## Important limitations and improvement priorities

- Publication happens after the database operation and can fail independently. Add an outbox and retry worker if delivery guarantees require it.
- The event ID is the Kafka key. Use asset ID for per-asset partition affinity if ordering is required, and handle late timestamps in the database.
- Duplicate IDs are treated as duplicates without comparing payloads. Define conflict behavior for different payloads sharing an ID.
- Replay is capped at 500 and ordered by time. Add a stable secondary key and cursor for complete pagination.
- Cache eviction occurs on the ingestion method even for non-accepted outcomes when the method returns normally. Measure cache churn.
- Search indexing failures are ignored. Add metrics and reconciliation if enabling search for operational use.
- The forecast is a baseline regression. Evaluate with time-based holdouts before relying on its intervals.
- Simulation targets currently live in API memory and reset on restart. End-to-end Docker verification remains outstanding.

## Guidance for an AI coding assistant

Treat source code and migrations as authoritative when this guide differs from implementation. Identify the affected layer before editing. Preserve event ID semantics and transactional invariants. Add tests for accepted, duplicate, invalid, unknown-asset and out-of-order events when changing ingestion. Test database migrations with Oracle-compatible environments. Avoid claiming measured throughput, exactly-once delivery or model accuracy without evidence.

When proposing changes, distinguish implemented behavior from recommendations. Check optional feature flags before assuming a service is active. Do not rewrite unrelated work in the working tree.


## Connected simulation controls

The landing page uses ConnectedCity.tsx. Select any of the 16 departments, choose Manual, adjust the percentage and press Apply. Set zero immediately sends a zero target. Street-lighting readings become zero when the simulator next publishes that asset. The API owns the targets in memory.

SimulationControlController exposes GET /api/simulation/targets, PUT /api/simulation/targets/{code} with a mode and percent, and GET /api/simulation/targets/readings. The simulator fetches targets before each batch and scales synthetic readings toward them. Zero takes effect immediately on the next generated sample. Samples then follow the existing Oracle, Kafka and WebSocket path. The UI displays the latest persisted reading and accumulates live chart values.

Adaptive AI mode uses a short linear trend estimate over recent department samples and a bounded feedback adjustment toward a 75-percent reference target. It is a demonstration controller. For environmental departments the target scales synthetic scenarios and does not represent a physical actuator.

The optional Ask local LLM action calls POST /api/simulation/suggestions/{code}. With the existing Spring AI provider enabled and LM Studio running, it requests a structured suggestion. Applying the suggestion is a separate manual action. Model responses are validated for percentage bounds. The LLM is disabled by default.

Frontend type checking, the Vite build, Java compilation and SimulationControlServiceTest passed. Docker Compose was unavailable in the verification environment, so the complete running stack and LM Studio connection still need end-to-end verification.
