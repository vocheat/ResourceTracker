# Contributing

Keep changes focused and verify the profile you touched before opening a pull request.

## Prerequisites

- Git
- JDK 21 for Minecraft 1.21.x profiles
- JDK 25 for Minecraft 26.1 and newer
- Gradle itself must run on JDK 25 for the 26.4 profiles and the universal
  build: their Loom 1.19 requires it. The 1.21.x payloads still compile with a
  JDK 21 toolchain.

## Setup

```powershell
git clone https://github.com/your-username/ResourceTracker.git
cd ResourceTracker
.\gradlew.bat compileJava
```

Import the project as a Gradle project. The project uses Fabric Loom and Mojang official mappings.

## Profile builds

Use `-PprofileBuild=...`; do not use Gradle's old `-b` option.

```powershell
.\gradlew.bat "-PprofileBuild=build-mc1.21.0.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.1.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.2.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.3.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.4.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.5.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.6.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.7.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.8.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.9.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.10.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.11.gradle" compileJava
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.3.9-hotspot"
.\gradlew.bat "-PprofileBuild=build-mc26.1.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc26.2.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc26.3.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc26.4.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc26.4.1.gradle" compileJava
```

The historical grouped selectors remain aliases to their upper exact target:
1.21.0-1.21.4 resolves to 1.21.4, 1.21.6-1.21.8 resolves to 1.21.8,
and 1.21.9-1.21.11 resolves to 1.21.11.

## Fabric Loader pins

The eight newly split exact 1.21.x profiles (`1.21.0`, `1.21.1`, `1.21.2`,
`1.21.3`, `1.21.6`, `1.21.7`, `1.21.9`, and `1.21.10`) pin Fabric Loader
`0.19.5`, the latest stable release listed by the official Fabric Maven
metadata. Existing exact targets keep their compatible pins: `1.21.4`,
`1.21.5`, and `1.21.8` use `0.16.14`; `1.21.11` uses `0.19.1`; `26.1`
uses `0.18.6`; `26.2` uses `0.19.3`; `26.3` uses `0.19.5`; and `26.4` and
`26.4.1` use `0.20.1`. The exact profile lockfiles are the source of truth for these pins.

## Project structure

```text
src/main/java/net/fabricmc/resourcetracker/
  client/         Client entry point and ModMenu integration
  client/gui/     Shared 1.21.9+ UI screens
  client/render/  Shared HUD renderer
  config/         JSON settings and TXT list storage
  util/           Inventory, rendering, and icon helpers

src/compat/<profile>/java/
  Profile-specific API shims and compatibility classes
```

## Rules

- Keep assistant notes, logs, scratch files, and run scripts in `Workflow/`.
- Do not commit generated files from `build/`, `run/`, `.gradle/`, Graphify, or local assistant tools.
- Store colors as ARGB integers in code and config. UI color editors expose RGBA fields from 0 to 255.
- Never count inventory from HUD rendering code. Cache counts during client ticks.
- Add new UI text to both `en_us.json` and `ru_ru.json`.
- Check `git status --short --ignored` before committing.
