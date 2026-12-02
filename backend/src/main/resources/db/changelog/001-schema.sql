--liquibase formatted sql

--changeset aegis:001-city-operations
CREATE TABLE city_assets (
  asset_id VARCHAR2(32) PRIMARY KEY,
  name VARCHAR2(120) NOT NULL,
  department VARCHAR2(48) NOT NULL,
  ward VARCHAR2(48) NOT NULL,
  asset_type VARCHAR2(64) NOT NULL,
  status VARCHAR2(20) NOT NULL,
  reading VARCHAR2(120) NOT NULL,
  updated_at VARCHAR2(40) NOT NULL,
  health NUMBER(3) DEFAULT 0 NOT NULL,
  CONSTRAINT ck_city_assets_health CHECK (health BETWEEN 0 AND 100)
);

CREATE TABLE city_alerts (
  alert_id VARCHAR2(32) PRIMARY KEY,
  title VARCHAR2(240) NOT NULL,
  department VARCHAR2(48) NOT NULL,
  ward VARCHAR2(48) NOT NULL,
  severity VARCHAR2(16) NOT NULL,
  status VARCHAR2(24) NOT NULL,
  event_time VARCHAR2(40) NOT NULL,
  asset_id VARCHAR2(32) NOT NULL REFERENCES city_assets(asset_id),
  owner VARCHAR2(120)
);

CREATE TABLE work_orders (
  work_order_id VARCHAR2(32) PRIMARY KEY,
  title VARCHAR2(240) NOT NULL,
  asset_id VARCHAR2(32) NOT NULL REFERENCES city_assets(asset_id),
  ward VARCHAR2(48) NOT NULL,
  priority VARCHAR2(16) NOT NULL,
  status VARCHAR2(24) NOT NULL,
  assignee VARCHAR2(120) NOT NULL,
  due VARCHAR2(40) NOT NULL
);

CREATE TABLE command_approvals (
  approval_id VARCHAR2(32) PRIMARY KEY,
  command VARCHAR2(240) NOT NULL,
  asset_id VARCHAR2(32) NOT NULL REFERENCES city_assets(asset_id),
  requested_by VARCHAR2(120) NOT NULL,
  requested_at VARCHAR2(40) NOT NULL,
  request_reason VARCHAR2(500),
  risk VARCHAR2(16) NOT NULL,
  status VARCHAR2(24) NOT NULL
);

CREATE TABLE sensor_events (
  event_id VARCHAR2(80) PRIMARY KEY,
  asset_id VARCHAR2(32) NOT NULL REFERENCES city_assets(asset_id),
  reading VARCHAR2(120) NOT NULL,
  observed_at TIMESTAMP NOT NULL,
  received_at TIMESTAMP NOT NULL
);
CREATE INDEX ix_sensor_events_asset_time ON sensor_events(asset_id, observed_at);

CREATE TABLE sensor_dead_letters (
  dead_letter_id VARCHAR2(36) PRIMARY KEY,
  event_id VARCHAR2(80),
  asset_id VARCHAR2(32),
  reason VARCHAR2(240) NOT NULL,
  received_at TIMESTAMP NOT NULL
);
CREATE INDEX ix_sensor_dead_letters_time ON sensor_dead_letters(received_at);
--rollback DROP TABLE sensor_dead_letters CASCADE CONSTRAINTS;
--rollback DROP TABLE sensor_events CASCADE CONSTRAINTS;
--rollback DROP TABLE command_approvals CASCADE CONSTRAINTS;
--rollback DROP TABLE work_orders CASCADE CONSTRAINTS;
--rollback DROP TABLE city_alerts CASCADE CONSTRAINTS;
--rollback DROP TABLE city_assets CASCADE CONSTRAINTS;
