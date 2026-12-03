# Development

This page is for developers. To run the tool without the source code, see the Quick start in [README.md](README.md).

## Tools

* Java 21 or later. Maven is not needed: use the wrapper `service/mvnw`.
* Node.js 22.
* Docker with Compose 2.38 or later (for the image, the integration tests and the end-to-end tests).
* Google Chrome (for the end-to-end tests; Playwright uses the installed Chrome and downloads no browser).

## Run from source

Clone the repository. Then build the image and start it:

```sh
docker compose up --build
```

Open http://127.0.0.1:8090. Without AI:

```sh
docker compose -f compose.yaml -f compose.no-ai.yaml up --build
```

This setup mounts `config/` and `certs/` from the checkout. After you edit a file in `config/`, restart the tool. Settings can be put in a `.env` file next to `compose.yaml`, as described in [README.md](README.md).

## Build and test

Install the UI dependencies once, and again after `ui/package.json` changes:

```sh
npm --prefix ui ci
```

| Task | Command |
| --- | --- |
| Build and check the service | `service/mvnw -f service/pom.xml -B verify` (also runs `spotless:check`) |
| Build the UI | `npm --prefix ui run build` |
| Java unit tests | `service/mvnw -f service/pom.xml test` |
| One Java test | `service/mvnw -f service/pom.xml -pl core -am test -Dtest=FlagEngineTest -Dsurefire.failIfNoSpecifiedTests=false` |
| UI unit tests | `npm --prefix ui test` |
| One UI test file | `npm --prefix ui test -- mapping-card` |
| Check the format and lint | `service/mvnw -f service/pom.xml spotless:check`, `npm --prefix ui run lint`, `npm --prefix ui run format:check` |
| Fix the format | `service/mvnw -f service/pom.xml spotless:apply`, `cd ui && npx prettier --write .` |
| Integration tests | `service/mvnw -f service/pom.xml -Pit verify` |

The integration tests start Alfresco Community 7.4.2 and 25.3.0 with Testcontainers, one after the other. They need Docker and take some minutes.

In a module command with `-pl`, add `-am`. Without it, Maven uses the other modules from `~/.m2`, which can be old.

## Run the service and the UI for development

The jar built by Maven serves only the API. Only the Docker build puts the UI into it. For UI work, run the service and the UI dev server side by side.

1. Install the service modules once, and again after changes outside `app`:

   ```sh
   service/mvnw -f service/pom.xml -B install -DskipTests
   ```

2. Start the service on port 8091. Outside Docker, the two config files must point to the checkout:

   ```sh
   SERVER_PORT=8091 TARGETS_FILE=file:$PWD/config/targets.yml NAMING_TABLE_FILE=file:$PWD/config/naming-table.yml \
     service/mvnw -f service/pom.xml -pl app spring-boot:run
   ```

3. Start the UI dev server. It sends `/api` to port 8091:

   ```sh
   npm --prefix ui start
   ```

4. Open http://localhost:4200.

## End-to-end tests

Install the test dependencies once:

```sh
npm --prefix e2e ci
```

### Full run

```sh
npm --prefix e2e test
```

The full run builds the image and starts the tool with Alfresco Community 25.3.0 (Compose project `gm-e2e`). It seeds the test data, runs the tests, and at the end removes the stack and its data. It needs the host ports 8090 and 8092 to be free.

| Variable | Effect |
| --- | --- |
| `E2E_KEEP_STACK=1` | Keep the stack and its data after the run. The next run reuses them |
| `E2E_AI=1` | Start the stack with AI and run only the AI tests; the other tests are skipped |
| `E2E_BROWSER_CHANNEL` | Browser channel for Playwright (default `chrome`) |

### Run against a running tool

To test the UI dev server (step 3 above) quickly, start only the Alfresco services, and seed them once:

```sh
docker compose -p gm-e2e -f compose.yaml -f e2e/compose.e2e.yaml -f compose.no-ai.yaml \
  up -d postgres activemq transform-core-aio alfresco solr6

service/mvnw -f service/pom.xml -q install -DskipTests
service/mvnw -f service/pom.xml -q -pl connector-alfresco exec:java -Dexec.classpathScope=test \
  -Dexec.mainClass=dev.guidedmapping.connector.alfresco.seed.SeedMain \
  "-Dexec.args=http://127.0.0.1:8092 admin admin"
```

Wait until Alfresco answers on http://127.0.0.1:8092 before you seed. The seed can run only once per stack; a second run fails.

Then run the tests:

```sh
E2E_BASE_URL=http://localhost:4200 E2E_REPOSITORY_URL=http://127.0.0.1:8092 npm --prefix e2e test
```

`E2E_REPOSITORY_URL` is the Alfresco address as the service sees it. A service started on the host uses `http://127.0.0.1:8092`. The tool inside the `gm-e2e` Compose stack uses `http://alfresco:8080` (the default).

## Release

1. Set the new version in the `image:` lines of `deploy/compose.yaml`, `deploy/compose.no-ai.yaml` and the Quick start in `README.md`.
2. Commit and push these changes.
3. Push a tag with the same version:

   ```sh
   git tag v0.2.0
   git push origin v0.2.0
   ```

The workflow `.github/workflows/release.yml` then:

* stops with an error if the version in one of the three files is not the version of the tag;
* builds the image for `linux/amd64` and `linux/arm64`;
* pushes it to `ghcr.io/alfrescolabs/alfresco-gs-guided-mapping` as `<version>` and `latest` (every `v*` tag moves `latest`, also a pre-release tag);
* creates a draft GitHub release with `deploy/compose.yaml`, `deploy/compose.no-ai.yaml` and `deploy/README.md`.

Review the draft and publish it. The download links in `deploy/README.md` point to the latest published release, so they work only after you publish it.
