# Parley: from a skyblock.net mod to a standalone, configurable chat overhaul

## Context

Parley is a Discord-like chat app for Minecraft (sidebar of channels and DM tabs, members list, cards, filters,
history, translation). It was made for skyblock.net and is already mostly server-agnostic: servers are preset JSON
files (`parley/servers/<name>.json`), and the only skyblock-specific module is `skyblock/` (data only).

Goal: ship it as a standalone mod for any server, with a big plugin possibility, very configurable.
Gaps found while reading the code:

1. **No preset means no chat parsing.** `VanillaProfile` only knows `<Bob> hi` and vanilla whispers. Most servers
   show nothing (no senders, DMs or members).
2. **The plugin surface is a bag of mutable lists on `Parley`** (`channels`, `playerMenu`, `dmListeners`...), and
   the economy mod also reaches into `ui`/`chat` internals (`ChatApp`, `ChatTabBar`, `DmTabs`...). Not stable enough
   for third parties.
3. **Tab list duplicates the members panel.** `TabList` (304 lines), `TabListScreen` (105), `PlayerTabOverlayMixin`/
   `Access`, plus hooks in `MouseHandlerMixin` draw player rows, ping, rank sorting, scrollbar and card/menu clicks a
   second time. Decision from the user: Tab stays as the bind (it is useful), but it must stop being a second
   implementation.
4. **Pinned to MC 1.20.1.** Standalone players are mostly on newer versions. Decision: version-independent via one
   codebase with thin per-version glue.
5. Small leftovers: `Theme.SKYNET` token used for favorite stars, "Skynet" in two KDocs.

Decisions made: Fabric only; scripting wanted on top of the Fabric API and presets; multi-version via Stonecutter
(see the note in phase 5).

## Phases (each lands on its own, build and tests green)

### 1. Debloat: one player-rows implementation
- New `ui/PlayerRows.kt`, sharing only what is truly the same in both (their layouts and scaling differ): the ping
  text and color (`TabList.ping` and `MembersPanel.ping` are two copies of one scale), the favorite/DM rank
  (`TabList.rank`, `MembersPanel.members` order), the name's decoration (star, vibe, nick, unread). Pure
  functions on plain values, so they get tests.
- `TabList` keeps only what the members panel cannot show: server header and footer, the scoreboard objective
  column, the multi-column grid for big servers. Its own row, ping and click code goes.
- Remove the `betterTabList` toggle (`ParleyConfig.kt:138`, `ParleySettings.kt:98`): Tab is always Parley's.
  No migration code (project rule). Keep `TabListScreen` (hold to peek, click to pin).
- Rename `Theme.SKYNET` to `Theme.FAVORITE` in `../pane`, update the 5 uses (`ChannelColors`, `ChatTabBar`,
  `MembersPanel`, `ProfileView`, `TabList`, `UserCard`); fix the two KDocs (`Channel.kt`, `Parley.kt`).
- `hidesTabList` stays until phase 3 replaces it with an API hook.
- Tests: `MembersPanel.rankOf` tests move with the code; add `PlayerRows` sort tests (plain values).

### 2. Work on any server
- **Sender from the packet.** Hook player-chat packets (mixin into `ChatComponent`/connection handler, logic in a
  Kotlin `object`) so a signed player message gives name and UUID without regex. Feeds `ChatLine` where the
  server sends real chat.
- **Generic fallback parser** in `VanillaProfile` for common shapes: `[Rank] Name: msg`, `Name » msg`,
  `<Name> msg`, `Name: msg`, plus whisper variants. Only applied when no preset matches and the shape is
  consistent (guard against server lines parsed as players; reuse `ServerSenders`).
- **"Make a preset from this line"**: a dialog (like `FilterScreen`) where the player marks name, rank and
  message in a real line, with a live preview; writes `config/parley/servers/<name>.json` via `ServerPreset`.
  This is the no-code configurability path.
- **Standalone defaults:** none needed. Global, Server, Spam and DMs are built in; the skyblock preset's `defaults`
  are only that server's channel (Local, with its switch command) and event filters. `skyblock/` stays a
  preset-only module: the example of one, the shipped mod for skyblock.net players, and the real-lines fixture.
- Tests: new `GenericChatTest` (done) and `PresetMakerTest` with real lines from several server styles; `:parley-skyblock:test` unchanged.

### 3. Plugin API
- New package `dev.parley.api` (small, documented, semver): events (`LineReceived`, `LineSent`, `DmReceived`,
  `ChannelOpened`), registration (`Channel`, `ServerProfile`, player-menu items, server-menu items, card
  sections, settings pages, a Tab view hook replacing `hidesTabList`), and read-only views of state. Nothing in
  `ui`/`chat` is public API.
- Fabric entrypoint `"parley"` (`ParleyPlugin.onParley(ParleyApi)`), found through
  `FabricLoader.getEntrypoints`. The old `Parley.register`, `channels`, `playerMenu`... lists are deleted, not kept.
- Port the economy mod's glue (`SkyblockChat.kt`) to it. It uses `Parley`, `Channel`, `ChatLine`, `chat.Chat`,
  `DmTabs`, `DmAlerts`, `Prompts`, `ParleySettings`, `PresetProfile`, `ServerPreset`, `ChatApp`, `ChatTabBar`
  (`onlineDot`), `DmToast`, `NameColors`: each either becomes API or the glue stops needing it.
  **`../skyblocknet-economy` is not on this machine**: do this phase where it is, and build it
  (`cd ../skyblocknet-economy && ./gradlew build`).

### 4. Scripting
- Engine: **Rhino (JS)**, jar-in-jar (a few MB; GraalJS is too heavy, LuaJ is smaller but less known). Spike first
  to confirm size and sandbox; fall back to LuaJ if Rhino is a problem.
- Scripts in `config/parley/scripts/*.js`, loaded on start and with a reload command. Sandbox: `ClassShutter`
  allowing only a `parley` global (no Java reflection, no file or network access except through API calls that
  are themselves permissioned, e.g. `http` off by default).
- The `parley` global is the phase 3 API: `on("line", fn)`, `channel({...})`, `filter({...})`, `command("name", fn)`,
  `menu(...)`, `notify(...)`, `send(...)`. Anything that sends a command, sound or notification starts off per
  script (project settings rule); a script's errors go to a log screen, never crash the chat.
- A script is just another API client: it gets the same events and registrations as a Java plugin.

### 5. Multi-version
Note on terms: **Stonecutter** is one source tree built for several MC versions, with comment-based preprocessor
blocks where the code differs. It is not quite "an API plus glue per version", but it gets the same result. Plan:
- Keep the logic that touches no MC types (`chat/`, `server/`, `FilterSuggest`, `Ads`, `ChannelPalette.score`...)
  clean: it needs no version code and is already unit-tested.
- Stonecutter blocks only in the thin MC-facing layer: the mixins (`dev.parley.mixin`), drawing calls (`GuiGraphics`
  and its later renames), `Component`/`Style`, packet types, `PlayerInfo`.
- `../pane` is MC-dependent too and has to build per version first; same setup there (own repo).
- Start with 1.20.1 plus the latest 1.21.x; add versions one at a time. CI builds every version.
- Do this after phases 1 to 3 so there is less code to carry across versions.

### Forge port (possible later, so design for it now)
Not built now, but nothing written in phases 1 to 5 may make it harder:
- Loader calls (`FabricLoader`, Fabric events like `ClientTickEvents`/`HudRenderCallback`, `ModInitializer`
  entrypoints, Mod Menu) stay in a few files (`Parley.kt` entry, `compat/`), behind a small `Platform` object
  (config dir, game dir, mod list, find a mod's resource path, tick/HUD/join event registration). The rest of the
  code asks `Platform`, never the loader.
- The plugin API (phase 3) and the scripts (phase 4) must not expose Fabric types, so a plugin is not tied to a
  loader: discovery is the only loader-specific part (Fabric entrypoint now; a Forge service or event later).
- Mixins are already loader-neutral; keep them thin.
- `../pane` has the same rule: loader calls isolated.
- Stonecutter handles Forge too (a loader dimension next to the MC version), so phase 5 does not block it.

### 6. Redesign pass and release
- Review the layout and settings after the bloat is gone (read the brand/design artifact in `CLAUDE.md` first;
  ask the user what they dislike now before touching visuals).
- Settings: group by "what you see / what sends / plugins and scripts".
- Standalone packaging: `README`, Modrinth page, example presets and scripts, `skyblock/` stays as the example
  of a preset-only module. Update `CLAUDE.md` (layout, API, scripts, versions).

## Critical files
- `src/main/kotlin/dev/parley/Parley.kt`, `ServerProfile.kt`, `Channel.kt` (API surface to replace)
- `src/main/kotlin/dev/parley/ui/TabList.kt`, `TabListScreen.kt`, `MembersPanel.kt` (phase 1)
- `src/main/java/dev/parley/mixin/PlayerTabOverlayMixin.java`, `MouseHandlerMixin.java`, `parley.mixins.json`
- `src/main/kotlin/dev/parley/server/ServerPreset.kt`, `PresetProfile.kt`, `Presets.kt` (phase 2 writing presets)
- `src/main/kotlin/dev/parley/compat/ParleySettings.kt`, `ParleyConfig.kt`
- `build.gradle`, `settings.gradle`, `gradle.properties` (phase 5)

## Verification
- Each phase: `./gradlew build` (Parley and parley-skyblock, with tests); targeted
  `./gradlew test --tests 'dev.parley.ui.PlayerRowsTest'`; `./gradlew :parley-skyblock:test`.
- Phases 1 to 4 in game: `../skyblocknet-economy` `dev/reload.sh` hot-swaps method bodies; new classes, mixins and
  fields need a restart. Check: Tab peek and pin, card on click, members list matches, favorites star color.
- Phase 2: join a non-preset server (and a local server with a chat plugin) and check senders, DMs and the preset
  maker output against `ServerPreset`.
- Phase 3: build the economy mod after the port. Phase 4: a sample script that adds a channel and a filter; a script
  that throws; a script that tries Java reflection (must be refused).
- Phase 5: CI matrix builds each MC version; smoke-launch each.

## Status

Done and on `main`: phases 1 to 4 (shared ping, generic parser, packet senders, preset maker, plugin API, scripts),
and the end of phase 3:
- The old `Parley` lists are removed with no compatibility layer: `register`, `channels`, `playerMenu`, `serverMenu`,
  `dmListeners`, `sentListeners`, `ownLines`, `hidesTabList`. Their state lives in `dev.parley.api.Plugins`.
- `Channel` and `ServerProfile` are in `dev.parley.api`; `VanillaProfile` in `dev.parley.server`.
- Theme hues are named by color, as in Pane's `main` (`SKYNET` is `GOLD`, `DM` is `PURPLE`, `ARENA` is `RED`...).
- `MenuItem` has `checked`. The economy mod's `SkyblockChat` is a `ParleyPlugin` on its `parley` entrypoint and
  builds against this.

Build note: `gradle.properties` pins `/usr/lib/jvm/java-25-openjdk`, right on Linux. On Windows pass
`-Dorg.gradle.java.home=<jdk 25>`.

Phase 5, builds: Pane and Parley build with Stonecutter for 1.19.2, 1.20.1, 1.21.1, 1.21.11 and 26.4.1, `src/` at
1.20.1 (see CLAUDE.md's Build). All compile and pass the tests; only 1.20.1 has been played. Left of phase 5: launch
each version in game (mixin targets, drawing on 1.21.6+ and 26), then CI.

Phase 6, redesign and release (asked first: the open chat's layout stays; the rest was disliked):
- Open chat: a "One line each" message layout beside the grouped one; one header shared by the three columns
  (server and gear, channel and Search, Find player), the input's box as the header's.
- While playing: the compact chat's stripe only on a channel's or a DM's lines, no tints; the DM widget names who
  wrote and how many, shows online favorites as faces, leaves offline ones out; the DM toast in the sender's color,
  two lines of the message, the count as a badge.
- Menus (Pane's `PopupMenu`): Theme tokens only, the title inside the box, labels cut at 220; the message menu titled
  with its sender; the action bar lines in a menu of their own. The palette: groups (unread, channels, DMs) while
  nothing is typed, the matched letters underlined.
- Settings: pages by topic, with tags on what sends a command (`Sends`), alerts (`Alerts`) or goes online
  (`Online`); a Plugins page (the mods' plugins, each script's permissions).
- Release: `README.md`, `docs/modrinth.md`, `examples/servers/` (a preset, explained) and `examples/scripts/away.js`.

Left: play the new look in game (none of it was yet), the other versions in game, CI,
screenshots for Modrinth.
