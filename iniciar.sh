#!/bin/sh
cd "$(dirname "$0")" || exit 1
if [ ! -f .env ]; then
    cp .env.example .env || exit 1
    echo "Se creo .env con la configuracion de ejemplo."
fi
docker compose up -d --build
