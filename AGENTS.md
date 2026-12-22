# AGENTS

## Repo Shape
- Single Gradle/Kotlin JVM application. Root project name is `hue-setup`; there are no subprojects.
- Main entrypoint is `pl.zarajczyk.huesetup.MainKt`.
- Runtime flow is `MainKt` -> `ConfigurationLoader.load(...)` -> `HueSetup.run()` -> manager list in `src/main/kotlin/pl/zarajczyk/huesetup/HueSetup.kt`.

## Commands
- Build and test: `./gradlew build`
- Run unit tests only: `./gradlew test`
- Build the local launcher: `./gradlew installDist`
- Run one test class: `./gradlew test --tests "pl.zarajczyk.huesetup.hue.httpclient.HueJsonV2Test"`

## Running Against the Local Hue Bridge
- Bridge IP: `192.168.86.229`. Run from a machine that can reach the bridge over HTTPS on the local network.
- Active definitions: `/Users/rafal/Developer/smart-home/config/hue-setup.yaml`.
- The Hue application token is stored as a single line in `~/.token`. Read the token from that file at runtime. Keep it out of source control and redact it from logs before sharing, since Hue API v1 errors can include the token in request URLs.
- The runtime needs Java 17 or newer. The launcher uses `JAVA_HOME` if set, otherwise it finds `java` on `PATH`.
- Run the following from the `hue-setup` repository root only after the user has authorized deployment. The app applies the complete YAML and recreates the bridge's rules, schedules, and memory sensors.

```sh
(
  set -e
  hue_definitions=/Users/rafal/Developer/smart-home/config/hue-setup.yaml
  test -r "$hue_definitions" || { printf '%s\n' "Cannot read $hue_definitions" >&2; exit 1; }
  hue_bridge_token=$(cat "$HOME/.token")
  test -n "$hue_bridge_token" || { printf '%s\n' 'Hue token file is empty' >&2; exit 1; }

  ./gradlew installDist
  build/install/hue-setup/bin/hue-setup \
    --ip 192.168.86.229 \
    --token "$hue_bridge_token" \
    --definitions "$hue_definitions"
)
```

- After deployment, verify the affected device names, group memberships, and automation rules on the bridge. A run can rename a light without correcting its membership in the same pass, so check both when the YAML changes both.

## Verified Constraints
- The app is destructive. `README.md` explicitly warns it will destroy the current Hue configuration. Do not run it against a real bridge unless the user clearly wants that.
- The CLI requires all three flags: `--ip`, `--token`, and `--definitions`.
- Definitions are loaded from YAML with Jackson. Unknown properties are ignored, but bean validation errors are printed and then fail the run.
- The detailed accepted YAML language is documented in `docs/yaml-spec.md`.
- Hue API traffic uses both bridge APIs. V1 requests go to `/api/<token>...`. V2 requests go to `/clip/v2...` with header `hue-application-key: <token>`.

## Tests
- `./gradlew test` currently exercises JSON/unit tests only.
- Integration-style tests exist under `src/test/kotlin/pl/zarajczyk/huesetup/hue/...`, but several are fully commented out right now. Do not assume they provide coverage.
- The integration test scaffold expects `HUE_IP` and `HUE_TOKEN` environment variables if those tests are ever re-enabled.

## Toolchain Notes
- Java/Kotlin toolchain target is 17. `settings.gradle.kts` uses the Foojay toolchain resolver, so Gradle may provision JDK 17 automatically.
- CI only runs `./gradlew build` on pushes to `master` and uploads `build/distributions/hue-setup-1.0-SNAPSHOT.zip`.
