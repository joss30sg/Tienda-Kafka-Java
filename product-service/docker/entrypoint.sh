#!/bin/sh
# Arranque del contenedor product-service.
#
# La aplicación exige 7 secretos (no hay valores por defecto en el código ni en el repositorio).
#  1. Si llegan por variables de entorno (.env, --env-file, -e ...), se usan esos.
#  2. Si falta alguno, se toma de $APP_SECRETS_DIR/app.env (volumen persistente).
#  3. Si ese archivo no existe, se genera una vez con valores aleatorios y se muestra
#     el usuario/contraseña de administrador en el log para poder hacer login en Swagger UI.
# Así `docker compose up` funciona con un solo comando y sin secretos versionados.
set -eu

SECRETS_DIR="${APP_SECRETS_DIR:-/app/secrets}"
SECRETS_FILE="$SECRETS_DIR/app.env"
SECRET_VARS="DB_USERNAME DB_PASSWORD APP_JWT_SECRET APP_ADMIN_USER APP_ADMIN_PASSWORD APP_VIEWER_USER APP_VIEWER_PASSWORD"

random_hex() {
    head -c "$1" /dev/urandom | od -An -tx1 | tr -d ' \n'
}

is_secret_var() {
    case " $SECRET_VARS " in *" $1 "*) return 0 ;; *) return 1 ;; esac
}

# Contraseña de PostgreSQL desde un archivo (docker-compose la genera en el volumen de secretos)
if [ -z "${DB_PASSWORD:-}" ] && [ -n "${DB_PASSWORD_FILE:-}" ] && [ -r "$DB_PASSWORD_FILE" ]; then
    DB_PASSWORD=$(cat "$DB_PASSWORD_FILE")
    export DB_PASSWORD
fi

missing=""
for name in $SECRET_VARS; do
    eval "value=\${$name:-}"
    [ -n "$value" ] || missing="$missing $name"
done

generated=false
if [ -n "$missing" ] && [ ! -f "$SECRETS_FILE" ] && [ -w "$SECRETS_DIR" ]; then
    (
        umask 077
        {
            echo "DB_USERNAME=product_user"
            echo "DB_PASSWORD=$(random_hex 16)"
            echo "APP_JWT_SECRET=$(random_hex 32)"
            echo "APP_ADMIN_USER=admin"
            echo "APP_ADMIN_PASSWORD=$(random_hex 12)"
            echo "APP_VIEWER_USER=consulta"
            echo "APP_VIEWER_PASSWORD=$(random_hex 12)"
        } > "$SECRETS_FILE.tmp"
        mv "$SECRETS_FILE.tmp" "$SECRETS_FILE"
    )
    generated=true
fi

if [ -n "$missing" ] && [ -f "$SECRETS_FILE" ]; then
    while IFS='=' read -r name value || [ -n "$name" ]; do
        is_secret_var "$name" || continue
        eval "current=\${$name:-}"
        [ -n "$current" ] || export "$name=$value"
    done < "$SECRETS_FILE"
fi

if [ "$generated" = true ]; then
    cat <<EOF
==================================================================================
 Secretos generados automaticamente en el volumen ($SECRETS_FILE).
 Se reutilizan en cada reinicio; 'docker compose down -v' los elimina.

   Swagger UI : http://localhost:8080/swagger-ui.html
   ADMIN      : $APP_ADMIN_USER / $APP_ADMIN_PASSWORD
   USER       : $APP_VIEWER_USER / $APP_VIEWER_PASSWORD

 Para verlos de nuevo: docker compose exec product-service cat $SECRETS_FILE
==================================================================================
EOF
fi

# Spring Boot extraído en capas: se arranca con su lanzador
exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher "$@"
