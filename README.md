# Guided mapping

Guided mapping is a standalone tool. It reads the schema of a content repository (locations, types, labels and properties), suggests how to map them to governance content types, checks the mappings against the repository, and exports a JSON mapping file. This release has one connector: Alfresco.

The tool reads the schema only. It does not scan documents one by one, and it never writes to the repository.

## Quick start

You do not need the source code. You need one file and Docker.

### Requirements

* Docker Desktop (macOS, Windows or Linux). Download it from https://www.docker.com/products/docker-desktop/, install it and start it. On a Linux server, Docker Engine with the Compose plugin also works: https://docs.docker.com/engine/install/.
* Docker Compose 2.38 or later. Recent Docker Desktop versions include it. Check with `docker compose version`.
* For the AI: Docker Model Runner and 16 GB of memory. In Docker Desktop, go to Settings, then AI, and select "Enable Docker Model Runner". On Linux, install the plugin: https://docs.docker.com/ai/model-runner/.

### Start

Save this file as `compose.yaml` in a new folder:

```yaml
services:
  app:
    image: ghcr.io/alfrescolabs/alfresco-gs-guided-mapping:0.1.0
    ports:
      - "127.0.0.1:8090:8080"
    extra_hosts:
      - "host.docker.internal:host-gateway"
    environment:
      AI_CONTEXT_TOKENS: 16384
    models:
      llm:
        endpoint_var: AI_BASE_URL
        model_var: AI_MODEL

models:
  llm:
    model: ai/gpt-oss
    context_size: 16384
```

Run `docker compose up -d` in that folder, then open `http://127.0.0.1:8090`. The first start downloads the image and the AI model (several GB).

Without AI, remove the two `models` blocks and the `environment` block.

To reach an Alfresco server on the same computer, use `http://host.docker.internal:8080` as the address, not `localhost`.

The same files and a step-by-step guide are in `deploy/`.

## Run from source

You only need Docker. Docker Compose 2.38 or later is required, because the Compose file uses the top-level `models` element.

```sh
docker compose up --build
```

Open `http://127.0.0.1:8090`.

### Run without AI

The default AI model runs in Docker Model Runner. To start the tool without it:

```sh
docker compose -f compose.yaml -f compose.no-ai.yaml up --build
```

### Minimum host for the default AI

* Docker Desktop with Model Runner enabled, or the Docker Model Runner plugin on Linux.
* 16 GB RAM.

The default model is `ai/gpt-oss`. On the development machine (Apple Silicon), AI suggestions for the test data set took about 20 seconds. The model context size is set in `compose.yaml` (`context_size`). If you change it, also set `AI_CONTEXT_TOKENS` to the same value, because Compose does not accept a variable for `context_size`.

## Configuration

Set these as environment variables, for example in a `.env` file next to `compose.yaml`.

| Variable | Default | Meaning |
| --- | --- | --- |
| `ALLOWED_HOSTS` | `localhost,127.0.0.1` | Host names the UI accepts in the Host header |
| `ALLOWED_REPOSITORY_HOSTS` | empty (any) | Repository host names the tool may call (exact names or `*.domain`) |
| `SESSION_TIMEOUT` | `8h` | Idle time before the server session ends |
| `TARGETS_FILE` | `file:/config/targets.yml` | Target content types |
| `NAMING_TABLE_FILE` | `file:/config/naming-table.yml` | Naming table shown in the Connect step |
| `SECONDARY_CHILDREN_NOTE` | `true` | Show the note about documents linked into folders |
| `REPOSITORY_TIMEOUT` | `30s` | Timeout of each repository call |
| `REPOSITORY_CONNECT_TIMEOUT` | `10s` | Timeout to open a connection |
| `FACET_BATCH_TIMEOUT` | `60s` | Timeout of one batch of count queries |
| `FACET_BATCH_SIZE` | `25` | Count queries per request |
| `REPOSITORY_MAX_CONCURRENT` | `4` | Parallel requests per connection |
| `REPOSITORY_RETRIES` | `2` | Retries on HTTP 429 and 503 |
| `REPOSITORY_BACKOFF` | `1s,4s` | Wait before retry 1 and 2 |
| `PAGE_SIZE` | `100` | Page size of list and search calls |
| `MAX_FOLDERS` | `2000` | Maximum folders read as locations |
| `MAX_FOLDER_DEPTH` | `3` | Folder depth read as locations |
| `MAX_TAGS` | `1000` | Maximum tags read |
| `MAX_CATEGORY_NODES` | `1000` | Maximum categories read |
| `MAX_CATEGORY_DEPTH` | `5` | Category depth read |
| `LOCATION_ROOTS` | site document libraries and `Shared` | Where locations are read |
| `EXCLUDED_NAMESPACES` | `http://www\.alfresco\.org/.*` | Content models that are not read (regular expressions) |
| `SAMPLE_SIZE` | `100` | Documents in the shared sample |
| `SAMPLE_COOLDOWN_SECONDS` | `60` | Wait between two "Take a new sample" |
| `SAMPLE_EXTRA_TRIES` | `100` | Extra queries to fill the sample |
| `SAMPLE_OFFSET_LIMIT` | `10000` | Limit of the fallback sampling method |
| `F3_MIN_SHARE` | `0.10` | "Property rarely set" threshold |
| `F3_MIN_MATCHES` | `5` | Matched sample items needed for that check |
| `AI_BASE_URL`, `AI_MODEL` | set by Compose | AI endpoint and model; empty means no AI |
| `AI_API_KEY` | empty | Key for AI servers that need one |
| `AI_CONTEXT_TOKENS` | `16384` | Model context size |
| `AI_INPUT_TOKENS` | `8000` | Prompt budget |
| `AI_OUTPUT_TOKENS` | `4000` | Answer budget, including reasoning |
| `AI_TIMEOUT` | `180s` | Timeout of one AI call |
| `AI_REDACT_NAMES` | `false` | Hide deep folder names, tags and categories from the AI |
| `AI_PROVIDER_LABEL` | `Docker Model Runner` | Provider name shown in the UI |

The image contains the default `targets.yml` and `naming-table.yml`. To use your own, mount a folder with both files on `/config`.

Extra CA certificates for repositories with a private CA: put PEM files in a folder mounted on `/certs` (in the source checkout, `certs/`). They are added to the trust store when the container starts.

## Release

Set the new version in `deploy/compose.yaml`, `deploy/compose.no-ai.yaml` and the Quick start above, then push a tag `v<version>`. The workflow builds the image for `linux/amd64` and `linux/arm64`, pushes it to `ghcr.io/alfrescolabs/alfresco-gs-guided-mapping` as `<version>` and `latest`, and creates a draft GitHub release with the compose files. Review the draft and publish it.

## Security

The tool has no login of its own. By default the UI is published only on `127.0.0.1`, so only the local machine can use it.

If you run the tool on a shared server:

* Set `ALLOWED_HOSTS` to the host name users type in the browser.
* Set `ALLOWED_REPOSITORY_HOSTS` to the repositories the tool may call.
* Put an authenticating reverse proxy in front of the tool.

Repository passwords are kept in server memory for the session only. They are never written to disk, logs, browser storage or the export.

## Large repositories

The tool counts and samples through the repository's search index. On a large production system, connect to a search replica or work outside busy hours.

## Development

Developer tools: Java 21 or later, Maven (or the wrapper in `service/`), Node.js 22.

| Task | Command |
| --- | --- |
| Build the service | `service/mvnw -f service/pom.xml -B verify` |
| Run the service for UI development | `SERVER_PORT=8091 TARGETS_FILE=file:$PWD/config/targets.yml NAMING_TABLE_FILE=file:$PWD/config/naming-table.yml service/mvnw -f service/pom.xml -pl app spring-boot:run` |
| Run the UI with a proxy to the service | `npm --prefix ui start` |
| Build the UI | `npm --prefix ui run build` |
| Java unit tests | `service/mvnw -f service/pom.xml test` |
| One Java test | `service/mvnw -f service/pom.xml -pl core -am test -Dtest=FlagEngineTest -Dsurefire.failIfNoSpecifiedTests=false` |
| UI unit tests | `npm --prefix ui test` |
| One UI test file | `npm --prefix ui test -- mapping-card` |
| Lint | `service/mvnw -f service/pom.xml spotless:check`, `npm --prefix ui run lint`, `npm --prefix ui run format:check` |
| Integration tests (Alfresco in Testcontainers) | `service/mvnw -f service/pom.xml -Pit verify` |
| End-to-end tests | `npm --prefix e2e ci && npm --prefix e2e test` |
| End-to-end tests against a running tool | `E2E_BASE_URL=http://localhost:4200 E2E_REPOSITORY_URL=http://127.0.0.1:8092 npm --prefix e2e test` (the Alfresco test stack must be up and seeded) |
