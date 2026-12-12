# REST service interaction protected by mutual TLS

[![Java CI with Maven](https://github.com/andrei-punko/services-interaction-sandbox/actions/workflows/maven.yml/badge.svg)](https://github.com/andrei-punko/services-interaction-sandbox/actions/workflows/maven.yml)

## Prerequisites

- Maven 3
- JDK 21
- Docker — used by the Testcontainers integration tests and Docker Compose
- `keytool` on `PATH` (ships with the JDK) — used once to generate the sandbox certificates
- OpenSSL (optional for local use) — used for the PEM export, the `openssl s_client` examples and
  `scripts/check-cert-expiry.sh`

## Overview

- Article Service with REST endpoints protected by **mutual TLS** (server certificate + mandatory client certificate)
- Facade Service with REST endpoints. Makes calls to Article Service and presents its own client certificate

## Certificates

`articles-service` requires a client certificate: a connection without one fails during the TLS
handshake, before any HTTP status can be produced. Both services trust a single sandbox CA.

Generate the certificates once after cloning (regenerates the whole set):

```bash
bash scripts/generate-certs.sh
```

The script uses `keytool` for the PKI (OpenSSL only for the optional PEM export) and writes to
`_cert/generated`, which is **gitignored**:

| File | Purpose |
| --- | --- |
| `ca.crt`, `ca.p12` | Sandbox CA (only `ca.crt` is public material) |
| `articles-service.p12` | Server identity: `SAN=articles-service,localhost,127.0.0.1`, `EKU=serverAuth` |
| `articles-service-truststore.p12` | CA only — client certificates must be signed by it |
| `facade-service.p12` | Client identity presented by facade-service, `EKU=clientAuth` |
| `facade-service-truststore.p12` | CA only |
| `facade-service.crt`, `facade-service.key` | PEM export of the client identity for `curl --cert`/`--key` and `openssl s_client` (only when OpenSSL is installed) |

The store password comes from `CERT_PASSWORD` (default `changeit`). The generation script,
both applications, `docker-compose.yml` and the mTLS tests all use this single variable.
No private keys or passwords are committed.

Certificate lifetime is 1825 days (`CERT_DAYS` to change it). To rotate, rerun the script and
restart the services; to check the remaining validity:

```bash
keytool -list -v -keystore _cert/generated/articles-service.p12 -storepass "${CERT_PASSWORD:-changeit}" | grep Valid
```

## How to build

Generate the certificates first (the tests use them), then:

```bash
mvn clean install
```

## How to run

### Run both services

Use `run_via_maven.bat` scripts in
[articles-service](articles-service) and
[facade-service](facade-service) folders.
Relative certificate paths in the configuration are resolved from the module folder,
which is the working directory of `mvn spring-boot:run`.

### Run both services in Docker containers

Generate the certificates first (see [Certificates](#certificates)), because Compose mounts
specific files from `_cert/generated`. The images copy the built jars, so build them first:

```bash
mvn clean package
docker compose up -d --wait
```

`docker compose ps` shows the state of every container (`healthy` / `unhealthy`).
`facade-service` starts only when `articles-service` is healthy,
and `articles-service` starts only when `postgres` is healthy.

Rebuild images after code changes:

```bash
docker compose up --build --force-recreate --no-deps
```

Stop and clean up:

```bash
docker compose down
```

The database container runs PostgreSQL 14. Flyway is pinned to 9.22.3 in
`articles-service/pom.xml` because the Boot-managed 8.5.13 is too old for the H2 version
from the BOM; PostgreSQL 14 is supported by both. The database data lives in an anonymous
volume, so after changing the PostgreSQL major remove the old volume first — data directories
are not compatible across majors:

```bash
docker compose down -v
```

Each service gets only its own keystore and truststore, mounted read-only at `/certs`
(the CA private key and the other service's identity are not mounted), so private keys
never end up inside the images. The certificate password is set with `CERT_PASSWORD`
(default `changeit`); keystore and truststore locations can be overridden with
`SSL_KEYSTORE`, `SSL_TRUSTSTORE`, `TRUST_STORE` and `CLIENT_KEY_STORE` environment variables.

## Health checks

Health endpoints:

- Facade Service: `http://localhost:9081/actuator/health`
  (includes the state of Articles Service as the `articlesService` component)
- Articles Service: `http://localhost:9083/actuator/health`
  (plain HTTP management port; available on `localhost` for a Maven run and not published by
  Docker Compose, so inside Docker it is reachable only within the Docker network)

The articles-service management port is deliberately **outside** mTLS: a container health check
cannot present a client certificate, and health details stay internal to the Docker network.

Compose health checks use BusyBox `wget` (present in `eclipse-temurin:21-jre-alpine`),
because the images have no `curl` and an `https://` check cannot verify the sandbox CA.

Articles Service health includes the database: Spring Boot's built-in `jdbc` indicator probes
the configured datasource, so if `postgres` disappears its `/actuator/health` starts answering
`503` and the container becomes `unhealthy` (you can check it with
`docker compose stop postgres` and then `docker compose ps`).
Facade Service health additionally reports Articles Service as its `articlesService` component:

```json
{
  "status": "UP",
  "components": {
    "articlesService": { "status": "UP" },
    "diskSpace": { "status": "UP" },
    "ping": { "status": "UP" }
  }
}
```

Component names are visible, but their details stay hidden (`show-components: always`,
`show-details: never`). When Articles Service is unreachable, the facade answers `503`, the overall
`status` becomes `DOWN`, and `components.articlesService.status` is `DOWN`.

## Swagger documentation

Facade service [Swagger page](http://localhost:9081/swagger-ui/index.html)

Articles service [Swagger page](https://localhost:9082/swagger-ui/index.html)

Articles Service now requires a client certificate, so a browser must present one to open its
Swagger page: trust `_cert/generated/ca.crt` and import `_cert/generated/facade-service.p12`
(password from `CERT_PASSWORD`, default `changeit`) into the browser, or use `curl` as shown
below. The Facade Swagger page is not protected by TLS.

## How to make calls

### Call the protected Article Service

```bash
curl -v \
  --cacert _cert/generated/ca.crt \
  --cert _cert/generated/facade-service.crt \
  --key _cert/generated/facade-service.key \
  https://localhost:9082/api/v1/articles
```

`--cert`/`--key` are the client identity generated for facade-service. Without them the handshake
is rejected — that is the whole point of mutual TLS:

```bash
curl -v --cacert _cert/generated/ca.crt https://localhost:9082/api/v1/articles
# curl: (35) ... handshake failure
```

The same command works against the Docker Compose stack, because port `9082` is published on the
host and the server certificate contains the `localhost` SAN.

> Windows note: the `curl` shipped with Windows (and with Git Bash) uses the Schannel backend,
> which cannot load PEM client certificates (`curl: (58)`). Use WSL / an OpenSSL-based `curl`, or
> the OpenSSL snippet below. OpenSSL-based `curl` also accepts the keystore directly:
> `--cert "_cert/generated/facade-service.p12:${CERT_PASSWORD:-changeit}"`.

Cross-platform check of both directions with OpenSSL (Git Bash on Windows included):

```bash
# must fail: no client certificate
openssl s_client -connect 127.0.0.1:9082 -CAfile _cert/generated/ca.crt </dev/null

# must succeed and return HTTP/1.1 200
printf 'GET /api/v1/articles HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n' \
  | openssl s_client -connect 127.0.0.1:9082 -CAfile _cert/generated/ca.crt \
      -cert _cert/generated/facade-service.crt \
      -key _cert/generated/facade-service.key -quiet 2>/dev/null | head -1
```

### Call the Facade Service

```bash
curl http://localhost:9081/api/v1/articles
```

It requires no certificate and calls the protected Article Service with the facade client identity.

## Authorization model

- mTLS authenticates the client. `articles-service` accepts **any** certificate signed by the
  sandbox CA, because its truststore contains the CA certificate.
- Only `facade-service` is issued a client certificate, so effectively only it can call the API.
- There is no per-operation authorization: both services still `permitAll()`, and CSRF protection is
  disabled for this machine-to-machine API. mTLS answers "who calls", not "what may be called".
- To allow-list a single client instead of a CA, import `facade-service.crt` into
  `articles-service-truststore.p12` instead of the CA certificate. The trust-all `unsecure` profile
  was removed: it defeated server verification and could not satisfy `client-auth=need` anyway.

## Appendix

### Inspect the handshake with OpenSSL

```bash
# rejected: no client certificate
openssl s_client -connect localhost:9082 -CAfile _cert/generated/ca.crt </dev/null

# accepted: facade client identity (PEM files are exported by the generation script)
openssl s_client -connect localhost:9082 -CAfile _cert/generated/ca.crt \
  -cert _cert/generated/facade-service.crt -key _cert/generated/facade-service.key
```

### Certificates in use

```properties
# articles-service
server.ssl.client-auth=need
server.ssl.key-store=${SSL_KEYSTORE:file:../_cert/generated/articles-service.p12}
server.ssl.key-store-password=${CERT_PASSWORD:changeit}
server.ssl.trust-store=${SSL_TRUSTSTORE:file:../_cert/generated/articles-service-truststore.p12}
server.ssl.trust-store-password=${CERT_PASSWORD:changeit}
```

```yaml
# facade-service
trust.store.location: "${TRUST_STORE:file:../_cert/generated/facade-service-truststore.p12}"
trust.store.password: "${CERT_PASSWORD:changeit}"
client.key-store.location: "${CLIENT_KEY_STORE:file:../_cert/generated/facade-service.p12}"
client.key-store.password: "${CERT_PASSWORD:changeit}"
client.key-store.key-password: "${CERT_PASSWORD:changeit}"
```

Hostname verification stays enabled on the facade side: the server certificate contains the
`articles-service` SAN used inside the Docker network, plus `localhost`/`127.0.0.1` for local runs.
