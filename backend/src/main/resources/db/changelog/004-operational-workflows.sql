--liquibase formatted sql

--changeset aegis:004-ops-1
ALTER TABLE city_assets RENAME COLUMN updated_at TO updated_at_text;

--changeset aegis:004-ops-2
ALTER TABLE city_assets MODIFY updated_at_text NULL;

--changeset aegis:004-ops-3
ALTER TABLE city_assets ADD updated_at TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL;

--changeset aegis:004-ops-4
ALTER TABLE city_assets ADD last_observed_at TIMESTAMP;

--changeset aegis:004-ops-received-time
ALTER TABLE city_assets ADD last_received_at TIMESTAMP;

--changeset aegis:004-ops-5
UPDATE city_assets SET updated_at = CASE
  WHEN REGEXP_LIKE(updated_at_text, '^[0-9]+m ago$') THEN CAST(SYSTIMESTAMP AS TIMESTAMP) - NUMTODSINTERVAL(TO_NUMBER(REGEXP_SUBSTR(updated_at_text, '^[0-9]+')), 'MINUTE')
  ELSE CAST(SYSTIMESTAMP AS TIMESTAMP) END;

--changeset aegis:004-ops-6
ALTER TABLE city_alerts RENAME COLUMN event_time TO event_time_text;

--changeset aegis:004-ops-7
ALTER TABLE city_alerts MODIFY event_time_text NULL;

--changeset aegis:004-ops-8
ALTER TABLE city_alerts ADD event_time TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL;

--changeset aegis:004-ops-9
UPDATE city_alerts SET event_time = CASE
  WHEN REGEXP_LIKE(event_time_text, '^[0-9]+m ago$') THEN CAST(SYSTIMESTAMP AS TIMESTAMP) - NUMTODSINTERVAL(TO_NUMBER(REGEXP_SUBSTR(event_time_text, '^[0-9]+')), 'MINUTE')
  ELSE CAST(SYSTIMESTAMP AS TIMESTAMP) END;

--changeset aegis:004-ops-10
ALTER TABLE city_alerts ADD resolved_at TIMESTAMP;

--changeset aegis:004-ops-11
ALTER TABLE command_approvals RENAME COLUMN requested_at TO requested_at_text;

--changeset aegis:004-ops-12
ALTER TABLE command_approvals MODIFY requested_at_text NULL;

--changeset aegis:004-ops-13
ALTER TABLE command_approvals ADD requested_at TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL;

--changeset aegis:004-ops-14
UPDATE command_approvals SET requested_at = CASE
  WHEN REGEXP_LIKE(requested_at_text, '^[0-9]+m ago$') THEN CAST(SYSTIMESTAMP AS TIMESTAMP) - NUMTODSINTERVAL(TO_NUMBER(REGEXP_SUBSTR(requested_at_text, '^[0-9]+')), 'MINUTE')
  ELSE CAST(SYSTIMESTAMP AS TIMESTAMP) END;

--changeset aegis:004-ops-15
ALTER TABLE command_approvals ADD (decided_by VARCHAR2(120), decided_at TIMESTAMP);

--changeset aegis:004-ops-16
CREATE TABLE city_event_outbox (
  outbox_id VARCHAR2(36) PRIMARY KEY,
  topic_name VARCHAR2(120) NOT NULL,
  event_key VARCHAR2(120) NOT NULL,
  payload CLOB NOT NULL,
  created_at TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL,
  published_at TIMESTAMP,
  attempts NUMBER DEFAULT 0 NOT NULL
);

--changeset aegis:004-ops-17
CREATE INDEX ix_outbox_pending ON city_event_outbox(published_at, created_at);

--changeset aegis:004-ops-18
CREATE TABLE simulation_targets (
  department_code VARCHAR2(2) PRIMARY KEY,
  control_mode VARCHAR2(10) NOT NULL,
  target_percent NUMBER(8,4) NOT NULL,
  updated_at TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL,
  CONSTRAINT ck_sim_target_percent CHECK (target_percent BETWEEN 0 AND 100)
);

--changeset aegis:004-ops-19
ALTER TABLE sensor_events ADD department_code VARCHAR2(2);

--changeset aegis:004-ops-20
UPDATE sensor_events SET department_code = SUBSTR(asset_id, 1, 2) WHERE department_code IS NULL;

--changeset aegis:004-ops-21
CREATE INDEX ix_sensor_events_department_time ON sensor_events(department_code, observed_at, event_id);

--changeset aegis:004-ops-22
ALTER TABLE sensor_events MODIFY department_code NOT NULL;
