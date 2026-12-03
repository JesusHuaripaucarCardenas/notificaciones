#!/usr/bin/env bash
# Prueba de seguridad OWASP ZAP (DAST) en local, igual que el job owasp_zap del
# pipeline: ZAP lee el contrato OpenAPI del servicio, llama a cada endpoint y
# reporta lo que encuentra (cabeceras de seguridad, errores que filtran detalles,
# rutas que responden sin autenticación, inyecciones, etc.).
#
# Requisitos: Docker y el servicio corriendo en local con el perfil dev:
#
#   SPRING_PROFILES_ACTIVE=dev mvn spring-boot:run
#   ./src/test/owasp/zap-local.sh
#
# Otro puerto o host:  TARGET=http://host.docker.internal:8084 ./src/test/owasp/zap-local.sh
#
# El reporte queda en target/zap/zap-api-report.html.
set -euo pipefail

TARGET=${TARGET:-http://host.docker.internal:8084}
ZAP_IMAGE=${ZAP_IMAGE:-ghcr.io/zaproxy/zaproxy:stable}

ROOT=$(cd "$(dirname "$0")/../../.." && pwd)
OUT="$ROOT/target/zap"
mkdir -p "$OUT"
chmod 777 "$OUT"   # el contenedor escribe como el usuario zap

echo "==> Escaneo OWASP ZAP de la API en $TARGET/v3/api-docs"
set +e
docker run --rm \
  --add-host=host.docker.internal:host-gateway \
  -v "$OUT:/zap/wrk:rw" \
  "$ZAP_IMAGE" zap-api-scan.py \
    -t "$TARGET/v3/api-docs" -f openapi \
    -r zap-api-report.html -J zap-api-report.json
STATUS=$?
set -e

# zap-api-scan.py: 0 sin hallazgos, 1 con FAIL, 2 solo con WARN, 3 error del escaneo.
echo "==> Reporte: $OUT/zap-api-report.html (código de salida $STATUS)"
exit $STATUS
