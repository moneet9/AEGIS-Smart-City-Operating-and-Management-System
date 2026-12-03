#!/usr/bin/env bash
set -euo pipefail

docker compose up --build -d
printf 'AEGIS services are starting. API health: http://localhost:8080/actuator/health\n'
