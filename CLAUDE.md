# Parley

The chat as a chat app: DM tabs, channels, filters, history, alerts, members. Fabric, Minecraft 1.20.1, Mojang
mappings. New code in Kotlin (ktlint_official, `java`/`javax`/`kotlin` imports last); mixins stay Java in
`dev.parley.mixin`, members prefixed `parley$`. No em dash in UI text, comments or commit messages.

Brand, design system and conventions: https://claude.ai/artifact/6RqCf1CHdVzaHbAKCY2mgw

- Needs only Pane (`../pane`, its own repo, taken in as `:pane` and bundled jar-in-jar).
- **Parley knows no server.** A server is a preset file, `parley/servers/<name>.json` in a mod's jar or in
  `config/parley/servers/` (a player's own win over a mod's of the same name): chat regexes with named groups
  (`name`, `rank`, `message`), commands, server lines, how to tell a network's servers apart (`PlayerLists`), glossary,
  default channels and filters. See `server/ServerPreset.kt`. A mod can still register a `ServerProfile` in code;
  with none, `VanillaProfile`. Other mods add `Channel`s, listeners and menus through `dev.parley.Parley`.
- skyblock.net's is the module `skyblock/` (mod `parley-skyblock`): only its preset,
  `skyblock/src/main/resources/parley/servers/skyblock.net.json`, and tests against it. It bundles Parley, so
  installing it alone is enough.
- The goal: no server's code at all. Something a server needs that a preset can't say yet becomes a generic preset
  option, not code for that server.
- `../skyblocknet-economy` takes this folder in as `:parley` and `skyblock/` as `:parley-skyblock`; its glue
  (`SkyblockChat.kt`) adds Skynet's part (# Arena, AFK replies) and reads the server from `Parley.profile()`.
  A change to the API is a change there too.
- Text into UI: what a server asks in chat lines and waits on (a teleport request) is a `Prompts.Prompt` (a banner
  with buttons in the open chat, a line in the DM widget); the mod that knows the lines hides them and shows one.
- `build.gradle` names its plugins without versions: they are in `settings.gradle`, used only when Parley is the root.
- Config `config/parley.json`, data `<game dir>/parley/`. Settings in Pane's settings kit: `ParleySettings.settings()`
  (pages for a hub too), opened through the `Parley.settings` hook (Mod Menu, Global's right-click menu). No Cloth Config.
- Players: `UserCards` / `ProfileView` hold what the server says of them (its hover text read as stats) and what
  you keep (nick, note, favorite, trusted or wary, mute). Clicking a face or name docks the card by the chat, which
  stays usable; a DM tab shows the same profile in the members list's place; hovering a name in the chat or the
  list shows the compact card. Menus stay short: what is about a player goes on the card. Mute never deletes: messages are obscured or hidden from view (`muteMode`).
- Controls come from Pane (`Hits`, `FlatField`, `PopupMenu`...): none drawn by hand here.

```sh
./gradlew build
```
