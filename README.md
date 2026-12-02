# Inspire

An Android client for coding-agent backends: connect to your own server, pick a
project folder, and keep a coding conversation going from your phone.
[OpenCode](https://opencode.ai) is supported today; the backend picker is built
to take more adapters.

Phase 1 is Android. The data layer lives in a plain Kotlin/JVM module so a
desktop client can reuse it later.

## Modules

| Module | Contents |
|---|---|
| `:core` | Backend interface, OpenCode 2.x HTTP/SSE adapter, wire models, transcript reducer. No Android dependencies. |
| `:app` | Compose UI: servers, workspace browser, sessions, chat, permissions, settings. |

`:core` is deliberately UI-free. `ChatState.applyEvent(...)` is a pure reducer,
so streaming behaviour is unit-tested without a server. Screens talk to
`AgentBackend`; the backend list lives in `AgentBackends`, so adding an adapter
does not change the UI.

## Requirements

- JDK 17+
- Android SDK 36 (`compileSdk` / `targetSdk`)
- Android 8.0+ (`minSdk` 26)

## Build

```bash
./gradlew :app:assembleDebug -Ppack.bump=false
./gradlew :core:test
```

Packaging builds normally report to the org build-count service and take
`pack` from its response. Without `BUILD_COUNT_TOKEN` / `BUILD_COUNT_URL`
(local `local.properties` or environment), pass `-Ppack.bump=false`; CI does
not use that escape hatch.

## Connect to a server

Pick a backend in the server editor. OpenCode is the only adapter in this build.
On the machine that will run the agent:

```bash
opencode serve --hostname 0.0.0.0 --port 4096
```

To require a password, set `OPENCODE_SERVER_PASSWORD` on that host. In the app,
add `http://<host-ip>:4096` and the same username/password. The app talks to
`/api/info`, `/api/fs/list`, `/api/session`, `/api/session/{id}/message`,
`/api/permission/request` and the `/api/event` SSE stream.

The app opens on the chat. Swipe from the left edge (or use the menu button) to
pull out the project list. The workspace selector in the top bar opens the
connection picker: choose an existing connection or add a new one, then browse
the server's directories and confirm the folder that holds several projects.
The remembered workspace and last project/session are restored on the next
launch.

The drawer lists the folders directly under the workspace. Tapping a project
goes straight into its chat: the newest session is resumed, and a session is
created when the project has none. The session list is a secondary entry from
the chat. The workspace folder and last project/session are remembered per
server.

## Versioning and signing

This repository follows the org rules in
[`../RULES/VERSION.md`](../RULES/VERSION.md) and
[`../RULES/KEYSTORE.md`](../RULES/KEYSTORE.md):

- version name is `<major>.<minor>.<env>.<pack>.<sha8>`; `env` is the commit
  count and the only segment that sorts;
- release signing reads environment variables first, then the git-ignored
  `local.properties` (`keystore.storeFile`, `keystore.storePassword`,
  `keystore.keyPassword`, `keystore.keyAlias`);
- keystore material, passwords and build-count tokens are never committed.

Every push to `master` runs `.github/workflows/build.yml`: tests, a signed
release build, then a GitHub **prerelease** tagged with the APK's five-part
version. Pull requests only build an unsigned-for-release debug APK and never
publish. The tag-triggered release workflow publishes to the same prerelease
channel.

CI reads the published version from the built APK metadata, not from a
hand-written tag or workflow value.

## Project layout

```
core/src/main/kotlin/com/geno1024/aigp/inspire/core/
  AgentBackend.kt    backend interface, registry and picker metadata
  HttpTransport.kt   OkHttp transport + Basic auth + SSE
  OpenCodeClient.kt  OpenCode v2 adapter
  Wire.kt            v2 DTOs and message/event flattening
  Transcript.kt      ChatState + pure event reducer
  Models.kt          UI-facing models
app/src/main/java/com/geno1024/aigp/inspire/
  MainActivity.kt
  data/              DataStore settings and server profiles
  ui/                Compose screens and MainViewModel
```
