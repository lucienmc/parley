// An answer to DMs while you are away: after 10 minutes without you sending a chat message, a DM gets one reply
// saying so, once an hour per player. Copy to config/parley/scripts/ and run /parley reload.
// It sends a command and writes in the chat: allow "send" and "notify" for away.js in Settings > Plugins first.

var AWAY_MS = 10 * 60 * 1000;
var AGAIN_MS = 60 * 60 * 1000;
var lastSent = Date.now();
var answered = {};   // player -> when they were last told

parley.onSent(function () {
  lastSent = Date.now();
});

parley.onDm(function (from, message) {
  var now = Date.now();
  if (now - lastSent < AWAY_MS) return;
  if (answered[from] && now - answered[from] < AGAIN_MS) return;
  answered[from] = now;
  parley.send("/msg " + from + " I'm away from the keyboard, I'll answer when I'm back");
  parley.notify("Told " + from + " you are away");
});
