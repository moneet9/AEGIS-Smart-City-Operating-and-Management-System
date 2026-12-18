--liquibase formatted sql
--changeset aegis:003-structured-telemetry
ALTER TABLE sensor_events ADD (
  reading_value NUMBER(18,6),
  reading_unit VARCHAR2(24),
  operational_status VARCHAR2(16)
);
--rollback ALTER TABLE sensor_events DROP (reading_value, reading_unit, operational_status);
