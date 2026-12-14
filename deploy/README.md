# Run Guided mapping

You need Docker Desktop with Docker Model Runner, and one file. You do not need the source code.

All settings are described in the README of the project: https://github.com/AlfrescoLabs/alfresco-gs-guided-mapping#configuration

## 1. Install Docker Desktop

Download Docker Desktop from https://www.docker.com/products/docker-desktop/ and install it. Start it and wait until it says that Docker is running.

Then turn on Docker Model Runner: open Docker Desktop, go to Settings, then AI, and select "Enable Docker Model Runner". The AI needs a computer with at least 16 GB of memory.

## 2. Save the file

Make a new folder, for example `guided-mapping`. Save this file in it: [compose.yaml](https://github.com/AlfrescoLabs/alfresco-gs-guided-mapping/releases/latest/download/compose.yaml)

## 3. Start the tool

Open a terminal in the folder (Terminal on macOS, PowerShell on Windows). Run this command:

```sh
docker compose up -d
```

The first start downloads the tool and the AI model, which is several GB. This can take some minutes.

## 4. Open the tool

Open http://127.0.0.1:8090 in your browser.

## 5. Add the repository

In the "Repository" list, select "Add a repository...". Enter a name, the address of your Alfresco server (for example `https://alfresco.example.com`), a user name and a password. Use a read-only account that can see the whole repository.

If the address starts with `http://`, the tool asks you to confirm, because the password is sent without encryption.

If Alfresco runs on the same computer, do not use `localhost`. Use `host.docker.internal` instead, for example `http://host.docker.internal:8080`.

The password stays in the tool's memory for your session only. It is never saved.

## Stop the tool

In the same folder, run `docker compose down`.

## Update the tool

In the file, change the version at the end of the `image:` line. Then run `docker compose pull` and `docker compose up -d`.

## Problems

To see what the tool reports, run `docker compose logs app`.

* "models" is not accepted, or the AI does not start: update Docker Desktop and turn on Docker Model Runner. Without Docker Model Runner, use the rules-only `compose.override.yaml` from the README: https://github.com/AlfrescoLabs/alfresco-gs-guided-mapping#rules-only-without-docker-model-runner
* Port 8090 is in use: in the file, change `127.0.0.1:8090` to another port, for example `127.0.0.1:8095`, and open that port in the browser.
* Your Alfresco server uses a certificate from a private authority: make a folder `certs` next to the file, put the CA certificate there as a file ending in `.pem`, and add these lines under `app:` in the file:

  ```yaml
      volumes:
        - ./certs:/certs:ro
  ```
