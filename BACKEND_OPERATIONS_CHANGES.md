# Backend operations changes

## Deployment notes

Liquibase adds changeset 004. Back up the Oracle database before upgrading. The migration retains the former display-text timestamp columns and creates real timestamp columns. Relative values such as "2m ago" are estimated from migration time. Other legacy values fall back to migration time. Review those estimates before using historical timestamps for reporting.

The API and sensor simulator share the Department enum under backend/shared. Rebuild both containers together.

## Approvals

POST /api/approvals/{id}/approve or /reject with a JSON body such as {"decidedBy":"Local operator"}. Only Pending requests can change. Repeated decisions return a conflict. Decision metadata is stored and the operation is published through the outbox. The dashboard displays approvals and accepts the operator's name. This name is supplied by the caller and is not independently verified by this workflow.

## Telemetry lifecycle

Accepted readings update the current snapshot when their observation time is at least as recent as the stored one. Health is 95 for Operational, 65 for Warning and 30 for Critical. Status transitions create or resolve telemetry-generated alerts. Seed alerts are retained independently. No automatic work orders are created.

The offline job uses the last received time, falling back to the asset update time for seeded assets. The default threshold is 15 minutes and the check runs every minute. Configure aegis.offline.minutes and aegis.offline.check-ms to change it.

## Delivery and cache

Sensor rows and outbox messages are written in one Oracle transaction. A scheduled publisher waits for Kafka acknowledgement and retries pending rows after failures. Delivery is at least once, so a crash after acknowledgement can produce duplicates. WebSocket instances use separate consumer groups by default, starting at the latest offset. Clients can request replay after a disconnect. Do not set the same AEGIS_BROADCAST_GROUP for every instance.

The telemetry and operations topics and their .dlt topics are declared with six partitions and one replica for the local environment. A consumer error handler retries before forwarding failed messages to the matching dead-letter topic. Optional search indexing still handles its own failures separately.

Only individual asset lookups are cached. An ingestion evicts that asset's entry. The asset list is read from the database. Simulation targets are stored in Oracle and survive API restarts.

## Pagination

GET /api/assets, /api/alerts and /api/sensors/dead-letters accept limit from 1 to 1000 and an optional after ID. Use the final item's ID as the next after value. Assets are ordered ascending. Alerts and dead letters are ordered descending.

GET /api/sensors/events/replay accepts since, afterId and limit. For the next page, supply the last observedAt as since and the last eventId as afterId. The timestamp and ID together define the ordering. New late-arriving events can appear before a previous cursor.

GET /api/departments/summary reads the materialized view. A scheduled complete refresh runs every five minutes by default. GET /api/sensors/events/replay/window calls the Oracle replay procedure with since and limit. The regular replay endpoint provides cursor pagination and structured values.

## Retention

Partition pruning is opt-in because it deletes historical data. Set aegis.retention.enabled=true and aegis.retention.months=12 only after reviewing your retention requirement and backup policy. The default schedule is Sunday 03:00 UTC. The job drops whole partitions whose upper bound is at or before the cutoff. It leaves the initial history partition intact. Validate partition metadata and index behavior on a disposable Oracle instance before enabling pruning.

## Build and verification

The backend includes Gradle 8.14 wrapper scripts. On Windows run backend\gradlew.bat -p backend test. Docker uses the pinned Gradle 8.14 build image. The Java tests, compilation, TypeScript checks and frontend build passed locally. Oracle migration execution, Kafka delivery, multi-instance behavior and the full Docker stack still need integration testing.

The CORS configuration remains unchanged.
