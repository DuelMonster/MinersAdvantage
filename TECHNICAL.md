# TECHNICAL

## Overview

MinersAdvantage is a modern, shared-core rewrite targeting Fabric and NeoForge across multiple Minecraft versions from one source tree.

The codebase prioritizes:

- loader-neutral gameplay logic in `common`
- thin platform adapters in loader modules
- deterministic service-driven behavior and unit testing
- split configuration roots with multiplayer server authority

## Architecture

### Namespace Layout

- `uk.co.duelmonster.minersadvantage.common`: shared gameplay logic, config, networking contracts, services, and orchestration.
- `uk.co.duelmonster.minersadvantage.client`: loader-neutral client behavior and UI.
- `uk.co.duelmonster.minersadvantage.platform.fabric`: Fabric lifecycle, networking, and integration adapters.
- `uk.co.duelmonster.minersadvantage.platform.fabric.client`: Fabric client and ModMenu entrypoints.
- `uk.co.duelmonster.minersadvantage.platform.neoforge`: NeoForge lifecycle and networking adapters.
- `uk.co.duelmonster.minersadvantage.platform.neoforge.client`: NeoForge client event and input adapters.
- `uk.co.duelmonster.minersadvantage.platform.neoforge.event`: NeoForge event adapters.

### Component Model

Feature behavior is descriptor-driven and lifecycle-managed through core orchestration. Components are registered once, enabled/disabled based on effective config and context, and then ticked through shared processing budgets.

Primary gameplay components:

- Captivation
- Cropination
- Cultivation
- Excavation
- Pathanation
- Illumination
- Lumbination
- Shaftanation
- Substitution
- Veination
- Ventilation

### Shared Service Modules

The rewrite extracts behavior into reusable service modules to avoid loader-specific divergence.

| Module            | Responsibility                                                  |
| ----------------- | --------------------------------------------------------------- |
| processing-core   | Tick budgets, queue pacing, cancellation boundaries.            |
| world-query       | Spatial helpers, bounds, and neighborhood lookups.              |
| harvest-core      | Harvest cadence and maturity/durability decision support.       |
| drop-core         | Drop capture/aggregation and flush behavior.                    |
| illumination-core | Torch placement planning and low-light response.                |
| inventory-core    | Inventory checks, consumption gates, and availability queries.  |
| substitution-core | Tool ranking, rule matching, and switch-back policy.            |
| tree-core         | Trunk/leaf traversal and tree-shape analysis.                   |
| farming-core      | Hydration and farmland eligibility logic.                       |
| sync-core         | Typed config snapshot sync and effective per-player state.      |
| policy-core       | Validation, clamping, and server-authoritative gameplay policy. |
| input-core        | Client action state transitions and packet intent routing.      |
| supreme-vantage   | Deterministic hidden-code reward progression logic.             |

## Configuration System

### Split Roots and Persistence

Configuration is stored as split TOML roots:

- `minersadvantage-client-config.toml`: client-only presentation, UX options, and debug logging toggle
- `minersadvantage-server-config.toml`: gameplay options that can be server-authoritative

Persistence and parsing are implemented through `MATomlConfigStore`, which reads/writes flattened key-value TOML and applies parsing fallback + clamping rules.

Common gameplay configuration includes Tool Preservation. Its server-authoritative enable flag defaults to `true`, and its configurable reserve defaults to 20 remaining durability uses (clamped to 1–1024). Harvest triggers check the effective tool before queuing a supported MA harvesting agent; the shared automated-break boundary checks it again before every supported harvesting agent's block break. When the reserve is reached, that agent finishes without breaking another block. These checks do not cancel or alter ordinary player-initiated block breaking. Warnings are localized and throttled per player.

### Runtime Config Models

- `MAClientRootConfig`: explicit client root
- `MAServerRootConfig`: explicit server gameplay root
- `SyncedClientConfig`: transport/effective snapshot shape used for runtime sync

`MAServerRootConfig.withFeatureEnabled(FeatureId, boolean)` returns a copy with a single server-wide feature flag replaced and every other value preserved. In singleplayer, config-screen changes to feature enabled flags are also synchronized into the active player's input state; keybind preferences remain separate per-player runtime state in multiplayer, where the server remains authoritative.

Gameplay config categories in the server root:

- common
- captivation
- cropination
- cultivation
- excavation
- pathanation
- illumination
- lumbination
- shaftanation
- substitution
- veination
- ventilation

Each block-affecting feature config (Cropination, Cultivation, Excavation, Illumination, Lumbination, Pathanation, Shaftanation, Veination, Ventilation) also controls its own agent scheduler behavior: an enforce-limit flag and a maximum concurrent-instance cap, both applied by `AgentManager` across its active and pending queues. When the enforce-limit flag is disabled, that feature may queue an unlimited number of concurrent agents regardless of the max value. Defaults enable enforcement and allow four concurrent instances per agent type. The in-game configuration screen exposes these controls inline within each feature's own settings screen, under a `Scheduling` section. Captivation and Substitution don't affect blocks and don't expose these controls; they use a fixed internal cap instead.

Player block-break events can queue independent processor instances even while earlier instances of the same type are active; configured per-feature limits, rather than a position-ownership singleton guard, bound that work. Veination, Shaftanation, Ventilation, Excavation, and Lumbination share a per-player five-server-tick trigger cooldown. Agents run as scheduled server-tick work; world reads and mutations are not moved to unsafe background threads.

### Validation and Clamping

TOML ingestion applies type-safe parsing with range clamping where required. Representative constraints include:

- per-tick and dimension bounds on excavation/shaft/vent operations
- light-level clamp for illumination
- vein distance and harvest modifier bounds for veination
- safe enum fallback for shaft torch placement

If parsing fails, fallback defaults are applied and warnings are emitted without crashing runtime.

### Substitution Rules

Substitution supports rule-based selection profiles using `SelectionRule` entries with:

- action scope (`BREAK`, `INTERACT`, `ATTACK`, `STAT_CHANGE`, `ANY`)
- target kind (`BLOCK_TAG`, `ENTITY_TYPE`, `ANY`)
- priority layers (`targetPriority`, `toolPriority`)
- expression fields (`targetExpression`, `toolExpression`)
- enchant gating (`minSilkTouch`, `minFortune`, `requireMending`, `denyMending`)

Entity attacks default to sword candidates and ignore the block beneath the target for tool eligibility. If the player's main hand already contains a sword or an axe, substitution exits without changing the selected slot.

When `requireMending` and `denyMending` are both true, sanitization keeps `requireMending` and clears `denyMending`.

## Runtime Data Flow

### Client Input to Gameplay Effect

1. Client key/input actions are captured by input-core services.
2. Intent packets are sent through loader transport registration.
3. Core dispatch resolves feature/component action against effective config.
4. Processing-core executes work within per-tick budgets.
5. Related services (drops, lighting, substitution, sync) are called as needed.

### Feature Toggle Keybinds

`KeyBindings.all()` declares one unbound toggle spec per `FeatureId`. Specs with a `null` default key are still registered, using `InputConstants.UNKNOWN`, so they appear in the vanilla Controls screen without stealing a key.

When a toggle fires, `ClientInputService` flips the in-memory feature state and emits a `ComponentTogglePacket`. Both loader tick handlers then call `ClientActionInputSupport.applyFeatureToggles`, which shows the player an action-bar confirmation and, in single player only, writes the new `enabled` flag through `MAServerRootConfig.withFeatureEnabled`. Persistence is skipped when the client option `disable_keybind_config_persistence` is set and always skipped in multiplayer.

In multiplayer, the loader receiver takes the player identity from the authenticated connection and stores the preference in that player's `PlayerStateService.PlayerState`; the packet cannot name another player. A player's preference gates their feature actions and only that player's active agents are cleared when they disable a feature. Client preference state is reset for a new connection, matching the server's session-only state. The server's configured feature flag remains the global gate, so a player toggle cannot enable a feature disabled by the server. Integrated singleplayer retains its existing global component-toggle and optional config-persistence behavior.

### Multiplayer Authority Model

- Client-local options remain editable on the client.
- Client-only options are never sent to the server or merged into server-global configuration.
- Gameplay options are server-authoritative in multiplayer contexts.
- Feature keybind preferences are per-player and session-only in multiplayer; server-disabled features remain disabled for all players.
- Toggle, abort, and player-state sync requests use the authenticated connection identity. Player-state sync carries only player-owned toggles and shape selections; the server config remains authoritative.
- Effective gameplay snapshots are synchronized per player through typed sync pathways and are cleared on logout.

## Networking and Sync

Networking is loader-wired and covers:

- authenticated per-player component-toggle, abort, and player-state flows
- per-player toggle and shape-selection synchronization (client-only config is not sent)
- feature dispatch packets
- SupremeVantage packet transport

The runtime design keeps packet payload handling loader-neutral in common services while adapters own registration and platform hooks.

Veination's drop-anchor handling requires the item entity's owner/thrower identity to match the nearby player. If ownership is missing or cannot be resolved, the event does not relocate the item to an inferred player's anchor.

## Shape and Geometry Surfaces

Shape selection and preview/dispatch behavior share geometry sizing context so held-key preview and server execution footprints remain aligned. Addon extension details are documented in [SHAPE_API.md](SHAPE_API.md).

Shaftanation's width-and-height cross-section is centered on the originating block for every cardinal travel direction; configured depth advances forward from that cross-section. Odd dimensions are symmetric, while an even width places its extra column to the right of travel and an even height places its extra layer above the origin. Geometry no longer snaps to player-feet Y, so client preview and server excavation remain anchored to the same target. The already-broken origin can leave the initial depth layer empty without stopping the shaft; later empty layers still stop it. The registered shape and fallback worker geometry share the same deterministic shaft geometry.

Shapeless Excavation builds its bounded flood-fill envelope from the initiating block face. Horizontal faces orient depth and cross-section directly from that face; UP/DOWN faces use the fixed world X/Z plane and vertical depth, without consulting player look or facing. Full Ellipsoid's first depth layer may consist only of the already-broken origin; the empty-layer guard skips only that intentional starting tip, and continues to stop excavation at later empty layers.

Agent-driven block breaks are marked in a thread-local scope around `gameMode.destroyBlock`. Fabric and NeoForge break dispatch ignore those nested events, preventing an automated Ventilation break from being reinterpreted as a fresh player-triggered Shaftanation action. The shared block-break cooldown is applied only after a trigger passes feature, hit-face, and tool-preservation checks.

Ventilation carving and its held-key preview use the same deterministic geometry: the clicked block is the center of the horizontal X/Z cross-section, and the first cross-section is at the origin's Y level. `height` extends the volume from that level along the selected vertical direction; the already-broken origin block is allowed to be empty without triggering the later empty-layer stop. The shared Shaftanation/Ventilation hold is active when either feature is enabled; vertical hit faces route only to Ventilation, while horizontal hit faces route only to Shaftanation. Ladder placement follows the center column so wider shafts still receive a single usable ladder run.

## Tree Harvesting Boundaries

Lumbination first discovers connected log components around the trigger. It identifies grounded trunk candidates by resolving the matching sapling (or nether fungus for crimson/warped stems) and asking whether that plant state can survive at the candidate log position. The trigger's vertical trunk trace selects the original base; a supported 2×2 base is kept together for large-tree trunks. When other grounded bases occur in the same connected component, a multi-source breadth-first ownership pass assigns each connected block to its nearest base, favoring the original tree on equal-distance ties. This keeps neighboring trunks from being felled as one tree while still allowing connected branches to be processed.

Warped stems and hyphae additionally recognize vanilla Shroomlight as a connected tree component. Shroomlight participates in traversal and harvesting, but it does not expand trunk bounds, count as a replant target, or enable sapling replanting by itself.

## Illumination Gates

Every illumination trigger requires both the player's effective Illumination feature state and `illumination.enabled`. That policy is checked for direct placement/area requests and for automatic requests from Excavation and Ventilation. Those workers recheck the live state before queuing deferred lighting jobs, and `IlluminationAgent` checks again before placing each torch. Shaftanation's own torch queue applies the same live gate, since those torches are placed directly rather than through `IlluminationAgent`. This prevents a worker that was already running from placing more torches after Illumination is switched off.

## Testing and Verification

Unit tests target deterministic service behavior and parity-critical logic, including:

- queue and tick budget behavior
- face-only Shapeless orientation and degenerate Full Ellipsoid starting layers
- substitution ranking/policy outcomes
- illumination placement decisions
- per-player processor cooldown timing and Illumination enablement gates
- Lumbination warped-tree component identification and grounded-tree ownership decisions
- farming/harvest decision outputs
- policy clamping and override behavior
- sync snapshot shaping and packet-driven flow

The repository also provides matrix validation scripts for all Stonecutter nodes and documentation validation scripts enforced by hooks.

## Build Instructions

### Prerequisites

1. Git
2. JDK 21 and JDK 25 available locally
3. Gradle via wrapper (`gradlew` / `gradlew.bat`)

Notes:

- The build config uses Java 21 for `1.21.11` nodes and Java 25 for `26.x` nodes.
- Related-mod copying uses dedicated `Copy` tasks, and NeoForge launch JSON cleanup is scoped to run-preparation/IDE-sync task finalizers.
- The generated startup version constant tracks `mod_version` as a Gradle task input, so version changes regenerate it.
- VS Code debug tasks run through `scripts/run-gradle-java25.ps1`, which sets `JAVA_HOME` to a detected JDK 25 install for Gradle/plugin resolution.
- Set `JAVA25_HOME` (or `JDK25`) to override auto-detection if your JDK 25 location is custom.
- CI uses the runner `JAVA_HOME`. For local development, you can optionally uncomment `org.gradle.java.home` in [gradle.properties](gradle.properties) to pin a specific JDK path.

### Stonecutter Version Matrix

Configured nodes:

- `1.21.11-fabric`
- `1.21.11-neoforge`
- `26.1.2-fabric`
- `26.1.2-neoforge`
- `26.2-fabric`
- `26.2-neoforge`
- `26.3-fabric`
- `26.3-neoforge`
- `26.4-fabric`
- `26.4-neoforge`
- `26.4.1-fabric`
- `26.4.1-neoforge`

Minecraft 26.3 moves the RenderPearl pipeline and removes the old axe/hoe/shovel item classes. Its targets use ItemTags for tool-family checks, RenderPearl pipeline types for previews, and the revised InputConstants key API. Minecraft 26.4 and 26.4.1 provide Fabric and NeoForge targets and reuse the `mc26_3_api` compatibility adaptations. A previous NeoForge 26.3.0.35-beta rebuild failed while recompiling upstream NeoForm `26.3-1` sources (`HolderSet$1.contents()` visibility conflict), before MinersAdvantage code was compiled. The twelve-node compile matrix and `chiseledBuild` are the project-wide build gates.

Node-specific properties live under `versions/<node>/gradle.properties`. That file is the only thing a node directory owns; everything else under `versions/` is generated build output and is not tracked.

### Source Layout

All Java sources, including loader-specific ones, live in the single shared tree at `src/main/java` and are preprocessed by Stonecutter. Organize shared behavior under `common`, loader-neutral client code under `client`, and platform integrations under `platform/fabric` or `platform/neoforge`. Keep client-specific adapters in the matching `platform/<loader>/client` package.

The configured Java source sets do not include `versions/<node>/src`; node-local Java placed there would not be compiled or packaged. Keep all twelve loader/version combinations in the shared source model; node directories own only `gradle.properties`. `validate-compile-matrix` fails immediately if any `versions/<node>/src` directory exists, before it runs any Gradle task and regardless of `MA_SKIP_COMPILE_MATRIX`.

Loader- and version-specific code is expressed with Stonecutter comment conditions:

| Condition           | Meaning                                                 |
| ------------------- | ------------------------------------------------------- |
| `//? if fabric {`   | Fabric nodes only.                                      |
| `//? if neoforge {` | NeoForge nodes only.                                    |
| `//? if mc1 {`      | Minecraft `1.21.x` nodes only.                          |
| `//? if mc26 {`     | Minecraft `26.x` nodes only.                            |
| `//? if >=26.2 {`   | Version predicate, compared against the node's version. |

The Fabric and NeoForge entrypoints delegate to a shared runtime surface, while client initialization and loader-owned networking/event adapters sit in the corresponding `platform/<loader>` packages. The main source set excludes the opposite loader's platform package; Stonecutter's generated inactive branches alone do not keep raw Java sources out of javac.

The `fabric`/`neoforge` and `mc1`/`mc26` constants are declared in [build.gradle.kts](build.gradle.kts); version predicates need no declaration.
The `mc26_3_api` replacements are defined in that Gradle DSL, which produces the 26.3-and-later tool-tag and input/render API variants while retaining their earlier APIs on older nodes. The unused duplicate JSON rules file has been removed.

A file that only applies to one loader wraps its whole body in a single condition, with a short note in the `else` branch. `FabricNetworkEvents`, `NeoForgeNetworkEvents`, `NeoForgeClientEvents` and `NeoForgeBreakEvents` all follow that shape.

Stonecutter comments out the inactive branch, so an inactive block cannot contain `/* */` comments of its own. Nested inactive branches use `/^ ^/` instead, and loader-specific files avoid Javadoc for the same reason. Editing these files by hand is easier if you keep the branch that is true for the active node uncommented.

### Build All Nodes

```bash
./gradlew chiseledBuild
```

### Run a Development Client

Use the run task for a specific node:

```bash
./gradlew :<version>-<loader>:runClient
```

Examples:

```bash
./gradlew :1.21.11-fabric:runClient
./gradlew :26.1.2-neoforge:runClient
./gradlew :26.2-fabric:runClient
./gradlew :26.3-fabric:runClient
./gradlew :26.4-fabric:runClient
./gradlew :26.4.1-fabric:runClient
```

### Run Tests

```bash
./gradlew test
```

### Produce Release Jars

Per-node build pipelines finalize with `packageRelease`, and all-node packaging is available through:

```bash
./gradlew chiseledPackageRelease
```

Release jars are copied into the repository `releases/` directory.

### Target a Specific Active Node

Stonecutter active node is controlled in [stonecutter.gradle.kts](stonecutter.gradle.kts):

```kotlin
stonecutter active "1.21.11-fabric"
```

After changing the active node, a regular build targets that node:

```bash
./gradlew build
```

## CI and Release Notes

- `chiseledBuild` is the canonical multi-node compile gate.
- `chiseledPublishAll` publishes every configured node; `chiseledPublishLatest` selects the numerically newest `deps.minecraft` and publishes only its Fabric and NeoForge nodes.
- Both aggregate publish tasks use the normal `publishMods` destination setup, which targets Modrinth and/or CurseForge when their tokens are configured.
- `packageRelease` tasks copy remapped/production jars into `releases/`.
- See [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md) for end-to-end pre-release and publish gating.

Release notes uploaded to Modrinth and CurseForge are not the whole `CHANGELOG.md`. At configuration time the build queries the public Modrinth version list (`https://api.modrinth.com/v2/project/<id>/version`) for the highest `version_number` already released, strips the `+<mc>-<loader>` suffix, and uploads every `## <version>` section newer than it. That covers the case where `mod_version` is bumped several times between publishes. The lookup runs once per build and is shared across all Stonecutter nodes.

CurseForge is not used as the source of truth: the upload API authenticates uploads but cannot be queried for existing files with the upload token, so it would require a separate CurseForge Core API key.

If the lookup fails (offline, missing/blank project ID, unpublished project), the build logs a notice and falls back to the newest `## <version>` section only.

Preview what would be uploaded without publishing:

```bash
./gradlew :1.21.11-fabric:printReleaseChangelog
```

Publish only the latest configured Minecraft version for both loaders:

```bash
./gradlew chiseledPublishLatest
```

The post-2.21 optimization replay extension (Commits 15-20) is closed in `2.22.0`.
Runtime optimization commits keep mandatory in-game stop-and-wait gates; docs-only synchronization commits proceed after standard validation gates pass.

## License

MIT - see [LICENSE.md](LICENSE.md) for the full text.

## Credits

- DuelMonster (original mod and rewrite ownership)
- Stonecutter and Modstitch maintainers
- Fabric, NeoForge, Cloth Config, and ModMenu communities