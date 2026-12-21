# Examples

## `servers/`: a server preset

[`servers/example.json`](servers/example.json) is a preset for a made-up server with chat lines like
`[VIP] Bob: hi` and DMs like `[Bob -> me] hi` (EssentialsX's defaults). To use one, copy it to
`config/parley/servers/<server>.json` and change it to your server's lines. Then use Settings › Servers ›
Read them again, or `/parley reload`.

- `addresses`: the preset is used while the server's address contains any of these.
- `chat`: regexes tried on each line, without its formatting. `sent` is a DM you sent, `dm` one you got,
  `line` a player's chat. Each one needs the named groups `name` and `message`, and `rank` if the line has one. A
  line that none of them finds is the server's own, and goes to # Server.
- `commands`: what Parley sends for you. `{name}` is the player's name, and there is no `/` at the start. `reply` is
  the quick reply (`/r`), or `null` if the server has none.
- `glossary`: the server's words, which translation keeps as they are.
- `defaults`: Parley's settings as this server wants them on a first start, and what Reset goes back to:
  - `chatTabs` are channels;
  - `chatFilters` hide lines;
  - `globalSwitch` is the command sent when you open Global, so that what you type goes to everyone.

Every field, with what it is for, is in
[`ServerPreset.kt`](../src/main/kotlin/dev/parley/server/ServerPreset.kt). A real preset, shipped as a mod of its
own with tests against real lines, is [`skyblock/`](../skyblock/).

Rather than writing regexes by hand, you can right-click a player's line in the chat and choose Sort as › Teach
Parley this chat…. It writes a preset from that line.

## `scripts/`: scripts

Copy one to `config/parley/scripts/`, then run `/parley reload`.

- [`arena.js`](scripts/arena.js): a channel for a minigame's lines, a filter for its announcements, and listeners.
  It needs no permission.
- [`away.js`](scripts/away.js): after 10 minutes without you sending anything, a DM gets an answer saying you are away. It
  needs `send` and `notify`, which you allow in Settings › Plugins.
