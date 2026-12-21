# Parley

Minecraft's chat as a chat app. When you open the chat, it looks like Discord: a sidebar with channels and DM tabs,
messages grouped by who wrote them with their faces, the players online as a members list, and a card for each
player. While you play, the chat stays out of the way: a compact feed of the latest lines, and a small widget with
who wrote to you.

Client-side, Fabric. Built for Minecraft 1.19.2, 1.20.1, 1.21.1, 1.21.11 and 26.4.

## What it does

- **Channels and DMs.** Global, the server's own lines in # Server, spam in # Spam, channels you define by a regex
  (a `[L]` prefix for local chat, a minigame's lines), and a tab per player you talk with. Unread counts, online
  dots, favorites. Ctrl+Space jumps anywhere by typing, Ctrl+Tab and Ctrl+1 to 9 switch tabs.
- **Messages as a chat app shows them.** Faces, names in their rank's color, times, a divider between sessions.
  Grouped under each sender, or one line each. Links are underlined and open on a click;
  hover one to see the address it really opens. Select text across messages and copy it, Ctrl+F searches the channel.
- **Two looks.** A chat app over the screen, or Minecraft: the game's own chat in its own place, with tabs, faces,
  cards and menus added. Settings › Look › Style.
- **Players.** The members list groups who is online by rank, with ping. Hover a name for a small card, click for the
  whole one: a nickname, a note, trusted or wary, a DM a click away. Muting someone hides or blurs their messages
  without deleting anything.
- **Less noise.** Filters hide lines by regex (right-click a line, Hide › Messages like this… makes one from it), spam is spotted on
  its own (the same message again and again), and lines can go to the action bar instead of the chat.
- **History.** Chat lines and DMs are kept per account in SQLite, across sessions, as long as you choose.
- **Alerts.** Toasts, desktop notifications and a sound for DMs, from everyone, favorites or nobody, and per player.
- **Translation.** With a local model (Ollama), messages in another language are translated as they come and nothing
  leaves your computer. With a DeepL key, on asking.
- **Any server.** Parley reads the chat formats most servers share. A server whose chat it can't read gets a preset:
  a JSON file of its formats and commands. Right-click a line, Sort as › Teach Parley this chat… writes one from it.

What only adds information starts on. Anything that sends a command, makes a sound or shows a notification starts
off, and is marked so in the settings.

## Install

1. Fabric Loader, Fabric API and Fabric Language Kotlin for your Minecraft version.
2. Parley's jar for that version in `mods/`. Pane, the UI kit it draws with, is inside it.
3. Optional: Mod Menu, for the settings button in the mod list. The settings are also at `/parley` and behind the gear by the
   server's name in the open chat.

Parley is played every day on 1.20.1. The other versions build and pass the tests, but haven't been played much
yet: reports are welcome.

## Server presets

A preset tells Parley how a server's chat looks: who sent a line, what is a DM, which commands send one. It is a file
`<server>.json` in `config/parley/servers/`, or inside a mod's jar at `parley/servers/`. Yours wins over a mod's of
the same name. A commented example: [`examples/servers/`](examples/servers/), and
[`skyblock/`](skyblock/) is a whole one (skyblock.net) as a mod of its own, with tests against real lines.

The fields are documented one by one in
[`ServerPreset.kt`](src/main/kotlin/dev/parley/server/ServerPreset.kt). Settings › Servers lists the presets, opens
yours and reads them again after an edit.

## Scripts

A script is a plugin in JavaScript: a `.js` file in `config/parley/scripts/`, run on Rhino with no Java reachable
and a time limit per call. It gets a `parley` object:

| | |
|---|---|
| `parley.channel({name, short, pattern, news, prefix})` | A channel of the lines `pattern` finds |
| `parley.hide(regex)` | Lines kept out of the chat |
| `parley.onLine(fn)` | Each line: `text`, and for a player's `name`, `rank`, `message`, `dm`, `sent` |
| `parley.onDm(fn)` | Each DM: who from, and what |
| `parley.onSent(fn)` | Each chat message you send |
| `parley.log(text)` | A line in the game's log |
| `parley.notify(text)` | A grey line in the chat, only for you. Needs `notify` |
| `parley.send(text)` | Sent as if you typed it, `/` for a command. Needs `send` |

What sends or shows something is refused until you allow it for that file, in Settings › Plugins (or
`config/parley/scripts.json`). `/parley reload` reads the scripts again. Examples: [`examples/scripts/`](examples/scripts/).

## Plugins

Another Fabric mod adds to Parley through `dev.parley.api`: channels, items in a player's menu, a server's chat
format, listeners for lines and DMs. The API has no Minecraft or loader types in it, so a plugin isn't tied to
either.

```kotlin
class MyPlugin : ParleyPlugin {
    override fun onParley(api: ParleyApi) {
        api.channel(object : Channel("Trades", "T") {
            override fun owns(text: String) = text.startsWith("[Trade] ")
            override fun shown() = true
        })
        api.playerMenu { name -> listOf(MenuItem("Wave", "~") { /* ... */ }) }
    }
}
```

and in its `fabric.mod.json`:

```json
"entrypoints": { "parley": ["com.example.MyPlugin"] }
```

## Building

JDK 25, then:

```sh
cd ../pane && ./gradlew publishToMavenLocal   # Pane, the UI kit, for every version
./gradlew build                               # Parley for every version, with tests
./gradlew :1.21.11:build                      # one version
```

Jars land in `versions/<version>/build/libs/`. One source tree is built for every version with
[Stonecutter](https://stonecutter.kikugie.dev/); `src/` is written for 1.20.1.

## License

MIT
