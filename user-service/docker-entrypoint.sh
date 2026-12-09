#!/bin/sh
set -e

if [ "${ENABLE_SEED}" = "true" ]; then
  echo "Ejecutando siembra inicial de User Service..."
  node dist/database/seed.js
fi

exec node dist/main.js
