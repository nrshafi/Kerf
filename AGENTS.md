# Agent instructions

This repository uses a spec-driven context layout under `context/` plus deep engineering specifications under `specs/`. Follow these rules regardless of which coding agent or editor you run in.

## Required reading order

Read these files in order before writing code or making architectural decisions:

1. `context/project-overview.md` (product definition, goals, features, and scope)
2. `context/architecture.md` (stack, module boundaries, data flow, and invariants)
3. `context/ui-context.md` (Material 3 Expressive visual design and interaction rules)
4. `context/code-standards.md` (Kotlin, Compose, AGP 9.x, clean-room IP, and verification commands)
5. `context/ai-workflow-rules.md` (autonomous execution protocol, scoping, git hygiene, and completion gates)
6. `context/progress-tracker.md` (current status, completed units, decisions, and next steps)

Before implementing any specific tool or CI workflow, also read the matching specification:

- `specs/v1-tool-specs.md` (exact data models, algorithms, edge cases, and acceptance tests for the Hub, Settings, and all 4 v1 tools)
- `specs/ci-signing-fdroid.md` (dev keystore generation, Gradle signing, GitHub Actions CI, and F-Droid Main Repo compliance)
- `specs/benchmark-references.md` (7 benchmark open-source apps and strict Apache-2.0 clean-room rules)
- `specs/roadmap-50-tools.md` (future v2+ backlog so v1 plugin contracts stay forward-compatible)

Update `context/progress-tracker.md` after each completed unit. If implementation changes scope, architecture, or standards, update the relevant context file before continuing.

## Project initialization (template mode)

Check whether the repository is still in template mode before writing code. Template mode is active only if `context/progress-tracker.md` has `Status: Template (uninitialized)` or if context files still contain placeholder markers.

This repository is already initialized and approved by the user (`Status: In progress`). Skip the initialization interview and proceed directly to autonomous execution.

## Autonomous execution mode

The user has explicitly approved the full Kerf v1 specification and authorized end-to-end autonomous execution in Antigravity without pausing for human intervention.

1. Execute Units 1 through 6 in `context/ai-workflow-rules.md` sequentially from start to finish.
2. Do not stop to ask clarifying questions unless a hard external blocker prevents compilation (for example missing Android SDK tools that cannot be installed in the container, or broken network access to Maven repositories).
3. If a minor implementation detail is unspecified, choose the simplest offline, FOSS-compliant, non-destructive default, document the choice under `Architecture decisions` in `context/progress-tracker.md`, and keep going.
4. Every unit must pass `./gradlew testDebugUnitTest lintDebug assembleDebug` (or the exact verified Gradle command in `context/code-standards.md`) before committing and advancing to the next unit.
5. Keep each unit's git commit focused and descriptive so the user can inspect progress and download signed `arm64-v8a` APKs after every unit.

## Documentation and API verification

Do not rely on model memory or guesswork for external APIs, libraries, frameworks, SDKs, or CLI tools. Training data drifts behind installed versions.

### Verification scope

- Mandatory for all third-party libraries, frameworks, SDKs, external APIs, and CLI tools (Jetpack Compose Material 3 1.5.0, Navigation 3, Media3 Transformer, ExifInterface, DataStore 1.3.0, Shizuku 13.1.5, AGP 9.x).
- Core Kotlin standard library features do not require lookups unless checking version-specific behavior.

### Verification hierarchy

1. Check installed versions first. Inspect `gradle/libs.versions.toml` and `app/build.gradle.kts` to confirm exact installed major and minor versions before looking up docs.
2. Query official documentation in this priority order:
   - Priority 1. Local CLI or Gradle tools (`./gradlew --help`, `./gradlew tasks`, `sdkmanager --list`).
   - Priority 2. A documentation MCP server (such as Context7) or local documentation index, if configured.
   - Priority 3. Direct web fetch of official Android Developers, Media3, Navigation 3, or Shizuku documentation, or a targeted web search.
3. Halt only when documentation is unavailable AND local compiled stubs cannot confirm the API. Never guess signatures when you can inspect the resolved AAR classes or run `./gradlew compileDebugKotlin`.

### Additional verification standards

- Treat local compiled type definitions, AAR classes, AIDL stubs, and compiler errors as ground truth when documentation diverges from installed code.
- Never guess CLI flags (`keytool`, `sdkmanager`, `gradlew`, `pm`). Verify via `--help` or official docs before running.
- Respect AGP 9.x built-in Kotlin rules documented in `context/code-standards.md` before modifying Gradle plugin declarations.
- Record any new external documentation URL or CLI command in `context/progress-tracker.md` whenever introducing a new API pattern.
