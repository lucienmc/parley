// A channel for a minigame's lines, a filter for its announcements, and a reaction to a DM.
// Copy to config/parley/scripts/ and run /parley reload. Nothing here needs permission except parley.notify.

parley.channel({
  name: "Arena",
  short: "A",
  pattern: "^\\[Arena\\] ",     // the lines it owns, formatting stripped
  news: "has won the arena",    // these also stay in the main chat
});

parley.hide("^\\[Vote\\] ");     // kept out of the chat, like a filter of the settings'

parley.onDm(function (from, message) {
  parley.log(from + " sent a DM: " + message);
  // parley.notify("DM from " + from);   // allow "notify" for this file in config/parley/scripts.json first
});

parley.onLine(function (line) {
  if (line.player && line.message && line.message.indexOf("gg") === 0) {
    parley.log(line.name + " said gg");
  }
});
