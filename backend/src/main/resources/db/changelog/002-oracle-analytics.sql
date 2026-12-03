--liquibase formatted sql

--changeset aegis:002-partition-sensor-events
ALTER TABLE sensor_events MODIFY
  PARTITION BY RANGE (observed_at)
  INTERVAL (NUMTOYMINTERVAL(1, 'MONTH'))
  (PARTITION p_sensor_events_history VALUES LESS THAN (TIMESTAMP '2026-01-01 00:00:00'))
  UPDATE INDEXES (ix_sensor_events_asset_time LOCAL);

--changeset aegis:003-event-replay-index
CREATE INDEX ix_sensor_events_observed_at ON sensor_events(observed_at, event_id);
--rollback DROP INDEX ix_sensor_events_observed_at;

--changeset aegis:004-asset-status-materialized-view
CREATE MATERIALIZED VIEW mv_aegis_asset_status
BUILD IMMEDIATE
REFRESH COMPLETE ON DEMAND
AS
SELECT department, status, COUNT(*) AS asset_count, ROUND(AVG(health), 2) AS avg_health
FROM city_assets
GROUP BY department, status;
--rollback DROP MATERIALIZED VIEW mv_aegis_asset_status;

--changeset aegis:005-event-replay-package splitStatements:false endDelimiter:/
CREATE OR REPLACE PACKAGE aegis_event_ops AS
  PROCEDURE replay_window(p_since IN TIMESTAMP, p_limit IN NUMBER, p_events OUT SYS_REFCURSOR);
END aegis_event_ops;
/
--rollback DROP PACKAGE aegis_event_ops;

--changeset aegis:006-event-replay-package-body splitStatements:false endDelimiter:/
CREATE OR REPLACE PACKAGE BODY aegis_event_ops AS
  PROCEDURE replay_window(p_since IN TIMESTAMP, p_limit IN NUMBER, p_events OUT SYS_REFCURSOR) IS
  BEGIN
    OPEN p_events FOR
      SELECT event_id, asset_id, reading, observed_at, received_at
      FROM sensor_events
      WHERE observed_at >= p_since
      ORDER BY observed_at
      FETCH FIRST p_limit ROWS ONLY;
  END replay_window;
END aegis_event_ops;
/
--rollback DROP PACKAGE BODY aegis_event_ops;
