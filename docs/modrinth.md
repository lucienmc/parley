# Modrinth page

What to put on the project's Modrinth page. The description below is Markdown, ready to paste.

- **Name:** Parley
- **Summary** (the one line under the name): Minecraft's chat as a chat app: channels, DM tabs, a members list,
  player cards, filters, history and translation.
- **Categories:** Social, Utility. **Environment:** client only.
- **Loaders:** Fabric. **Versions:** 1.19.2, 1.20.1, 1.21 to 1.21.1, 1.21.11, 26.4. Each one gets its own jar, from
  `versions/<version>/build/libs/`.
- **Dependencies:**
  - Fabric API (required)
  - Fabric Language Kotlin (required)
  - Mod Menu (optional)
- **License:** MIT. **Source:** the GitHub repository.
- **Gallery:** take a screenshot of each of these:
  - the open chat on a busy server;
  - "One line each" messages;
  - a player's card;
  - the Ctrl+Space palette;
  - the compact chat and the DM widget while playing;
  - the settings.

---

**Minecraft's chat, as a chat app.**

Open the chat and it looks like Discord. On the left is a sidebar of channels and DMs. In the middle are the open
channel's messages, with faces, names in their rank's colors and times. On the right are the players online. Close
it, and a compact feed shows the latest lines while you play.

### Channels and DMs
- Global, the server's own lines in **# Server**, spam in **# Spam**, and your own channels made from a regex.
  Examples are local chat, staff chat, or a minigame's lines.
- A tab for each player you talk with, with unread counts, online dots and favorites.
- **Ctrl+Space** jumps to any channel or player by typing. **Ctrl+Tab** and **Ctrl+1 to 9** switch tabs.

### Messages
- Grouped under each sender with their face, or one line each to fit more.
- Two styles: a chat app over the screen, or the game's own chat in its place with tabs over it (Settings › Look).
- Links are underlined, and hovering one shows the address it really opens. Select text across messages and copy it. **Ctrl+F** searches the channel.
- Each session starts with a divider, so you can tell today from yesterday.

### Players
- A members list grouped by rank, with ping.
- Hover a name for a small card, or click for the whole one. Give them a nickname or a note, mark them as trusted or
  wary, or send them a DM.
- Muting blurs or hides someone's messages. Nothing is deleted.

### Less noise
- Filters hide lines. Right-click a line, then Hide › Messages like this, to make one from it.
- Spam is spotted on its own: the same message again and again.
- Server lines can go to the action bar instead of the chat.

### History, alerts, translation
- Chat lines and DMs are kept per account, across sessions, for as long as you choose.
- DMs can give toasts, desktop notifications and a sound. Choose them for everyone, for favorites, or player by
  player.
- With a local model (Ollama), messages in other languages are translated as they come, and nothing leaves your
  computer. DeepL works too, on asking.

### Any server
Parley reads the chat formats most servers share. For a server it can't read, a **preset** (a small JSON file) says
how its chat looks. You don't have to write one by hand: right-click a line, then Sort as › Teach Parley this chat.

### Make it yours
- **Scripts:** small JavaScript files that add channels, filters and reactions. They are sandboxed, and anything
  that sends a message has to be allowed first.
- **Plugins:** other mods can add channels, menu items and server formats through Parley's API.

Settings that only show more start on. Anything that sends a command, makes a sound or pops a notification starts
off, and is marked in the settings.

*Parley is played every day on 1.20.1. The other versions are new: if something looks wrong, please open an issue.*
