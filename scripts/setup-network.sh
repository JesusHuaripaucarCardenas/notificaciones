#!/usr/bin/env bash
# ====================================================================
# Red privada del VPS para SIGRC (SEC-012)
# ====================================================================
# Uso en el VPS:
#   scripts/setup-network.sh            crea sigrc-network si no existe
#   scripts/setup-network.sh --verify   con el servicio levantado, verifica la
#                                       red y los contenedores conectados
#
# Qué garantiza la exposición: ningún microservicio publica puertos en el
# host. El único contenedor de sigrc-network con un puerto publicado es el
# gateway, que valida el JWT antes de enrutar. Por eso:
#
# - Driver bridge, scope local: red de usuario de Docker que solo existe en
#   este host. No es una red overlay ni se extiende a otras máquinas.
# - --internal=false: los microservicios necesitan salida hacia la base de
#   datos administrada, Keycloak y el servidor de correo (SMTP). "internal"
#   corta esa salida; no cambia la entrada, que ya está cerrada porque no hay
#   puertos publicados.
# - enable_icc=true: el gateway llega a cada microservicio de contenedor a
#   contenedor dentro de esta red. Sin ICC el gateway no podría enrutar.
#   Aun así, cada microservicio exige un JWT válido del realm y el rol de la
#   operación, así que otro contenedor de la red no obtiene nada sin token.
#
# La verificación no imprime direcciones IP ni variables de entorno: la salida
# se puede guardar como evidencia del despliegue.
# ====================================================================
set -euo pipefail

NETWORK_NAME="sigrc-network"
SERVICE_CONTAINER="vg-ms-notifications"

create_network() {
    if docker network inspect "$NETWORK_NAME" >/dev/null 2>&1; then
        echo "La red $NETWORK_NAME ya existe en el host."
        return
    fi
    echo "Creando la red privada $NETWORK_NAME..."
    docker network create \
        --driver bridge \
        --internal=false \
        --opt "com.docker.network.bridge.enable_icc=true" \
        --opt "com.docker.network.bridge.name=br-sigrc" \
        --label "com.vallegrande.environment=production" \
        --label "com.vallegrande.network.type=private-internal" \
        "$NETWORK_NAME"
}

fail() {
    echo "FALLA: $1" >&2
    exit 1
}

verify_network() {
    docker network inspect "$NETWORK_NAME" >/dev/null 2>&1 \
        || fail "la red $NETWORK_NAME no existe"

    local driver scope
    driver=$(docker network inspect -f '{{.Driver}}' "$NETWORK_NAME")
    scope=$(docker network inspect -f '{{.Scope}}' "$NETWORK_NAME")
    echo "Red:    $NETWORK_NAME (driver=$driver, scope=$scope)"
    [ "$driver" = "bridge" ] || fail "el driver debe ser bridge, es $driver"
    [ "$scope" = "local" ] || fail "el scope debe ser local, es $scope"

    echo "Contenedores en la red y puertos publicados en el host:"
    local published=0 name ports
    for name in $(docker network inspect -f '{{range .Containers}}{{.Name}} {{end}}' "$NETWORK_NAME"); do
        ports=$(docker port "$name" 2>/dev/null | sed 's/ -> .*:/ -> host:/' | tr '\n' ' ')
        if [ -n "$ports" ]; then
            published=$((published + 1))
            echo "  $name  publica: $ports"
        else
            echo "  $name  sin puertos publicados"
        fi
    done

    [ -z "$(docker port "$SERVICE_CONTAINER" 2>/dev/null)" ] \
        || fail "$SERVICE_CONTAINER publica puertos en el host"
    docker inspect -f '{{range $net, $_ := .NetworkSettings.Networks}}{{$net}} {{end}}' "$SERVICE_CONTAINER" \
        | grep -qx "$NETWORK_NAME " \
        || fail "$SERVICE_CONTAINER debe estar solo en $NETWORK_NAME"
    [ "$published" -le 1 ] \
        || fail "solo el gateway puede publicar puertos; hay $published contenedores que lo hacen"

    echo "OK: $SERVICE_CONTAINER solo es alcanzable dentro de $NETWORK_NAME, a través del gateway."
}

case "${1:-}" in
    --verify) verify_network ;;
    "") create_network ;;
    *) echo "Uso: $0 [--verify]" >&2; exit 2 ;;
esac
