#!/bin/sh
# Arranque del contenedor de quote-service.
# Este servicio valida los tokens que emite product-service: necesita la misma clave APP_JWT_SECRET.
# Si no viene por variable de entorno, la lee del volumen de secretos que comparte con product-service.
set -eu

SECRETS_FILE="${APP_SHARED_SECRETS_FILE:-/app/shared-secrets/app.env}"

if [ -z "${APP_JWT_SECRET:-}" ]; then
    waited=0
    while [ ! -f "$SECRETS_FILE" ] && [ "$waited" -lt 60 ]; do
        echo "Esperando la clave JWT de product-service en $SECRETS_FILE ..."
        sleep 2
        waited=$((waited + 2))
    done
    if [ -f "$SECRETS_FILE" ]; then
        APP_JWT_SECRET=$(grep '^APP_JWT_SECRET=' "$SECRETS_FILE" | head -n1 | cut -d= -f2-)
        export APP_JWT_SECRET
    fi
fi

# Contraseña de PostgreSQL desde un archivo (docker-compose la genera en el volumen de secretos)
if [ -z "${DB_PASSWORD:-}" ] && [ -n "${DB_PASSWORD_FILE:-}" ] && [ -r "$DB_PASSWORD_FILE" ]; then
    DB_PASSWORD=$(cat "$DB_PASSWORD_FILE")
    export DB_PASSWORD
fi

exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher "$@"
