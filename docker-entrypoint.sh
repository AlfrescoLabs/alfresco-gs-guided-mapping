#!/bin/sh
# Builds a truststore from the JVM defaults plus every PEM file in /certs, then starts the service.
set -eu

TRUSTSTORE=/tmp/truststore.p12
STOREPASS=changeit
JAVA_CACERTS="${JAVA_HOME}/lib/security/cacerts"

keytool -importkeystore -noprompt \
  -srckeystore "$JAVA_CACERTS" -srcstorepass "$STOREPASS" \
  -destkeystore "$TRUSTSTORE" -deststoretype PKCS12 -deststorepass "$STOREPASS" >/dev/null 2>&1

if [ -d /certs ]; then
  for pem in /certs/*.pem; do
    [ -f "$pem" ] || continue
    base=$(basename "$pem" .pem)
    workdir=$(mktemp -d)
    # Split a file that holds several certificates into one file per certificate.
    awk -v dir="$workdir" '
      /-----BEGIN CERTIFICATE-----/ { n++; file = dir "/cert" n ".pem" }
      file { print > file }
      /-----END CERTIFICATE-----/ { file = "" }
    ' "$pem"
    index=0
    for cert in "$workdir"/cert*.pem; do
      [ -f "$cert" ] || continue
      index=$((index + 1))
      keytool -importcert -noprompt -alias "${base}-${index}" -file "$cert" \
        -keystore "$TRUSTSTORE" -storetype PKCS12 -storepass "$STOREPASS" >/dev/null
    done
    rm -rf "$workdir"
  done
fi

exec java \
  -Djavax.net.ssl.trustStore="$TRUSTSTORE" \
  -Djavax.net.ssl.trustStorePassword="$STOREPASS" \
  -jar /app.jar
