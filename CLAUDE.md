# Parley

The chat as a chat app: DM tabs, channels, filters, history, alerts, members. Fabric, Minecraft 1.20.1, Mojang
mappings. New code in Kotlin (ktlint_official, `java`/`javax`/`kotlin` imports last); mixins stay Java in
`dev.parley.mixin`, members prefixed `parley$`. No em dash in UI text, comments or commit messages.

Brand, design system and conventions: https://claude.ai/artifact/6RqCf1CHdVzaHbAKCY2mgw

- Needs only Pane (`../pane`, its own repo, taken in as `:pane` and bundled jar-in-jar).
- **Parley knows no server.** A server is plugged in through `dev.parley.Parley`'s API (`ServerProfile`,
  `Channel`s, listeners, menus, `defaults`); with none it falls back to `VanillaProfile`.
- skyblock.net's is the module `skyblock/` (mod `parley-skyblock`, `dev.parley.skyblock`): its profile, Local,
  spam filters, glossary, and which of the network's servers we are on (`PlayerLists`, from api.skyblock.net). It
  bundles Parley, so installing it alone is enough. Skynet reads the server from it.
- The goal: no server's code at all, a server a config file Parley reads. Until then, write a server's knowledge as
  data (patterns, URLs, names) given to generic code, as `PlayerLists` is, so it can move into such a file.
- `../skyblocknet-economy` takes this folder in as `:parley` and `skyblock/` as `:parley-skyblock`; its glue
  (`SkyblockChat.kt`) adds Skynet's part (# Arena, AFK replies). A change to the API is a change there too.
- `build.gradle` names its plugins without versions: they are in `settings.gradle`, used only when Parley is the root.
- Config `config/parley.json`, data `<game dir>/parley/`. Settings in Cloth Config (optional), exposed through
  `ParleySettings.addTo` for hubs.

```sh
./gradlew build
```
