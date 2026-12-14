# Guided mapping

[![Release](https://img.shields.io/github/v/release/AlfrescoLabs/alfresco-gs-guided-mapping)](https://github.com/AlfrescoLabs/alfresco-gs-guided-mapping/releases/latest)
[![Release image](https://github.com/AlfrescoLabs/alfresco-gs-guided-mapping/actions/workflows/release.yml/badge.svg)](https://github.com/AlfrescoLabs/alfresco-gs-guided-mapping/actions/workflows/release.yml)
[![Image](https://img.shields.io/badge/image-ghcr.io-blue?logo=docker)](https://github.com/AlfrescoLabs/alfresco-gs-guided-mapping/pkgs/container/alfresco-gs-guided-mapping)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)

Guided mapping is a standalone tool. It reads the schema of a content repository: locations (folders), types, labels (tags and categories) and properties. It suggests how to map them to Hyland Governance content types, checks the mappings against the repository, and exports a JSON mapping file.

This release has one connector: Alfresco 7.4 or later, with Alfresco Search Services.

To check the mappings, the tool counts documents with search queries and reads the properties of a small random sample of documents (100 by default). It does not read every document, and it never writes to the repository.

To build, test or release the tool, see [DEVELOPMENT.md](DEVELOPMENT.md).

## Quick start

You do not need the source code. You need Docker and one file.

### Requirements

* Docker Desktop for macOS, Windows or Linux. Download it from https://www.docker.com/products/docker-desktop/, install it and start it. On a Linux server, Docker Engine with the Compose plugin also works: https://docs.docker.com/engine/install/.
* Docker Compose 2.38 or later. Docker Desktop includes Compose. Check the version with `docker compose version`.
* Docker Model Runner, and a computer with at least 16 GB of RAM. In Docker Desktop, go to Settings, then AI, and select "Enable Docker Model Runner". On Linux, install the plugin: https://docs.docker.com/ai/model-runner/. You do not need it if you use [another AI server](#another-ai-server) or [rules only](#rules-only-without-docker-model-runner).

### Start

Make a new folder. Save this file in it as `compose.yaml`. You can also download it from the latest release: [compose.yaml](https://github.com/AlfrescoLabs/alfresco-gs-guided-mapping/releases/latest/download/compose.yaml).

```yaml
services:
  app:
    image: ghcr.io/alfrescolabs/alfresco-gs-guided-mapping:0.2.0
    ports:
      - "127.0.0.1:8090:8080"
    extra_hosts:
      - "host.docker.internal:host-gateway"
    env_file:
      - path: .env
        required: false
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

Open a terminal in the folder (Terminal on macOS, PowerShell on Windows) and run:

```sh
docker compose up -d
```

The first start downloads the tool and the AI model, which is several GB. Then open http://127.0.0.1:8090 in your browser.

A step-by-step guide for users, with the download link, is in [deploy/README.md](deploy/README.md).

### Connect to Alfresco

1. In the "Repository" list, select "Add a repository...".
2. Enter a name, the base URL of the Alfresco server (for example `https://alfresco.example.com`), a user name and a password. Use a read-only account that can see the whole repository.
3. If the base URL starts with `http://`, confirm that the password is sent without encryption.

If Alfresco runs on the same computer, do not use `localhost`. Inside the container, `localhost` is the tool itself. Use `host.docker.internal` instead, for example `http://host.docker.internal:8080`.

### Stop, logs and update

| Task | Command (in the same folder) |
| --- | --- |
| Stop the tool | `docker compose down` |
| Show the logs | `docker compose logs app` |
| Update | Change the version in `image:`, then run `docker compose pull` and `docker compose up -d` |

## Use with Hyland Governance

[Hyland Governance](https://www.hyland.com/en/platform/governance) manages records and retention for content that stays in its repository. A content repository organizes content in its own way: folders, types, tags, categories and properties.

The JSON file of this tool says, for each mapping, which repository content becomes which Hyland Governance content type, and which properties go with it. It is meant as input to set up content types and retention policies in Hyland Governance.

The import format is not final. It has to be agreed with the Hyland Governance team, so the shape of the JSON file can still change.

Product overview on the Hyland Community: https://community.hyland.com/kb/articles/381-product-overview-hyland-governance

## Configuration

The tool reads its settings from environment variables. Put them in a file named `.env` next to `compose.yaml`, one `NAME=value` per line, then run `docker compose up -d` again. For example:

```sh
ALLOWED_REPOSITORY_HOSTS=alfresco.example.com
SAMPLE_SIZE=200
```

The `.env` file is optional.

### Main settings

| Variable | Default | Meaning |
| --- | --- | --- |
| `ALLOWED_HOSTS` | `localhost,127.0.0.1` | Host names the UI accepts in the browser address (the Host header) |
| `ALLOWED_REPOSITORY_HOSTS` | empty (any host) | Repository host names the tool may call. Exact names, or `*.example.com` for subdomains (it does not match `example.com` itself) |
| `SESSION_TIMEOUT` | `8h` | Idle time before the server session ends |
| `NAMING_TABLE_FILE` | `file:/config/naming-table.yml` | Table "How this repository names things" on the connect page |
| `SERVER_PORT` | `8080` | Port inside the container |

### Repository calls

| Variable | Default | Meaning |
| --- | --- | --- |
| `REPOSITORY_TIMEOUT` | `30s` | Timeout of each repository call |
| `REPOSITORY_CONNECT_TIMEOUT` | `10s` | Timeout to open a connection |
| `REPOSITORY_MAX_CONCURRENT` | `4` | Parallel requests per connection |
| `REPOSITORY_RETRIES` | `2` | Retries on HTTP 429 and 503 |
| `REPOSITORY_BACKOFF` | `1s,4s` | Wait before retry 1 and retry 2 |
| `FACET_BATCH_SIZE` | `25` | Count queries per request |
| `FACET_BATCH_TIMEOUT` | `60s` | Timeout of one batch of count queries |
| `PAGE_SIZE` | `100` | Page size of list and search calls |

### Schema reading

| Variable | Default | Meaning |
| --- | --- | --- |
| `LOCATION_ROOTS` | site libraries and `Shared` | Where folders are read as locations (see below) |
| `EXCLUDED_NAMESPACES` | Alfresco models | Content models that are not read (see below) |
| `MAX_FOLDERS` | `2000` | Maximum folders read as locations |
| `MAX_FOLDER_DEPTH` | `3` | Folder levels read as locations |
| `MAX_TAGS` | `1000` | Maximum tags read |
| `MAX_CATEGORY_NODES` | `1000` | Maximum categories read |
| `MAX_CATEGORY_DEPTH` | `5` | Category levels read |

`LOCATION_ROOTS` is a comma-separated list of Alfresco paths. The default is the document library of every site, and `Shared`:

```text
/app:company_home/st:sites/*/cm:documentLibrary,/app:company_home/app:shared
```

`EXCLUDED_NAMESPACES` is a comma-separated list of regular expressions. Each one must match the whole namespace URI of a content model. The default skips the built-in Alfresco models:

```text
http://www\.alfresco\.org/.*
```

### Checks and sample

The check step uses one random sample of documents for all mappings (the shared sample). The button "Take a new sample" replaces it.

| Variable | Default | Meaning |
| --- | --- | --- |
| `SAMPLE_SIZE` | `100` | Documents in the shared sample |
| `SAMPLE_COOLDOWN_SECONDS` | `60` | Minimum seconds between two "Take a new sample" actions |
| `SAMPLE_EXTRA_TRIES` | `100` | Extra queries to fill the sample when some queries find no document |
| `SAMPLE_OFFSET_LIMIT` | `10000` | Highest result position used when the tool must sample by result position instead of by node id |
| `F3_MIN_SHARE` | `0.10` | The flag "Property rarely set" shows when fewer than this share of the matched sample documents have a value for the property |
| `F3_MIN_MATCHES` | `5` | Matched sample documents needed before that flag is checked |
| `SECONDARY_CHILDREN_NOTE` | `true` | Show the note that folder counts can include documents that are only linked into the folder |

### AI

| Variable | Default | Meaning |
| --- | --- | --- |
| `AI_BASE_URL`, `AI_MODEL` | set by Compose, or by `compose.override.yaml` | AI server and model. Empty: the tool uses rules only |
| `AI_API_KEY` | empty | Key for AI servers that need one |
| `AI_CONTEXT_TOKENS` | `16384` | Model context size. With Docker Model Runner, it must equal `context_size` in `compose.yaml`; change both in the file, not in `.env`. With another AI server, set it in `compose.override.yaml` to the context size of that server |
| `AI_INPUT_TOKENS` | `8000` | Prompt budget |
| `AI_OUTPUT_TOKENS` | `4000` | Answer budget, including reasoning |
| `AI_TIMEOUT` | `180s` | Timeout of one AI call |
| `AI_REDACT_NAMES` | `false` | Replace folder names below level 2, tag names and category paths with placeholders before they go to the AI. The names of proposed groups are redacted too: a name that comes from one of these sources is sent as its placeholder, and these names inside a longer group name are replaced word by word. The UI always shows the real names. Type names, property names, group names you type and mapping values are still sent |
| `AI_PROVIDER_LABEL` | `Docker Model Runner` | Provider name shown in the UI |

`AI_INPUT_TOKENS` plus `AI_OUTPUT_TOKENS` must not be larger than `AI_CONTEXT_TOKENS`. If they are, the AI is turned off at startup, and the log shows a warning.

The default model `ai/gpt-oss` gave AI suggestions for the test data in about 20 seconds on an Apple Silicon computer.

When the AI is not configured, not reachable, or fails, the tool uses rules only for the groups and the suggestions. The connect page then says that the AI is not available.

#### Another AI server

To use another AI server with an OpenAI-compatible API, save this file as `compose.override.yaml` next to `compose.yaml`. Docker Compose reads it on its own with `docker compose up -d`. Change the values to the ones of your server. If the server needs a key, put `AI_API_KEY` in `.env`.

```yaml
# Another OpenAI-compatible AI server
services:
  app:
    models: !reset {}
    environment:
      AI_BASE_URL: https://ai.example.com/v1
      AI_MODEL: my-model
      AI_CONTEXT_TOKENS: 32768
      AI_PROVIDER_LABEL: My AI server
models: !reset {}
```

#### Rules only, without Docker Model Runner

As a fallback, the tool can run without any AI. Save this file as `compose.override.yaml` next to `compose.yaml`. Without it, `docker compose up` stops with an error when Docker Model Runner is missing.

```yaml
# Rules only, without Docker Model Runner
services:
  app:
    models: !reset {}
models: !reset {}
```

### Java options

The container ignores `JAVA_OPTS`. To pass JVM options, set `JAVA_TOOL_OPTIONS`, for example `JAVA_TOOL_OPTIONS=-Xmx1g`.

### Your own naming table

You choose the target content types in the UI: on the connect page, tick the proposed groups or type your own names. No file is needed for them.

The image contains a default file for the table "How this repository names things" (`naming-table.yml`). Copy the default from [config/](config/) as a start. Put the file in a folder `config` next to `compose.yaml`, and add these lines under `app:`:

```yaml
    volumes:
      - ./config:/config:ro
```

The folder replaces the default file, so it must contain `naming-table.yml`. If the file is missing or not valid, the tool does not start; `docker compose logs app` shows the reason.

### Certificates from a private authority

If the Alfresco server uses a certificate from a private certificate authority, put the CA certificate in a folder `certs` next to `compose.yaml`. Only files ending in `.pem` are read, and they must be readable by all users. Add these lines under `app:` (with the `config` mount, list both under one `volumes:`):

```yaml
    volumes:
      - ./certs:/certs:ro
```

The certificates are added to the trust store when the container starts.

## Security

The tool has no login of its own. By default the UI is published only on `127.0.0.1`, so only the local computer can use it.

Repository access:

* Repository passwords are kept in server memory for the session only. The tool does not write them to disk, browser storage or the export, and it masks them in log messages and stack traces.
* A base URL with `http://` needs a confirmation, because the password is sent without encryption.
* The tool never calls link-local addresses or cloud metadata addresses, even when `ALLOWED_REPOSITORY_HOSTS` is empty.
* The tool does not follow redirects from the repository.

The browser keeps, per connection, the base URL, the user name, the last schema read and the mappings, until you select "Disconnect". It never keeps the password. On a shared computer, disconnect when you are done.

If you run the tool on a shared server:

* Set `ALLOWED_HOSTS` to the host name users type in the browser.
* Set `ALLOWED_REPOSITORY_HOSTS` to the repositories the tool may call.
* Put a reverse proxy with authentication in front of the tool. The proxy must keep the original Host header, or `ALLOWED_HOSTS` must list the host name the proxy sends. If the proxy runs on another computer, change `127.0.0.1:8090` in `ports:` to an address that the proxy can reach.

## Large repositories

The tool sends count and sample queries to the repository search service. On a large production system, run the checks outside busy hours.

## License

This project is licensed under the [Apache License 2.0](LICENSE).
