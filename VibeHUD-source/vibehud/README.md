# VibeHUD (Minecraft 1.21.11, Fabric, client-side)

Spotify now-playing card (bottom right), top-center pill with the live lyric line + highlighted word,
and big on-screen lyrics that reveal word by word. Lyrics come from LRCLIB (free, no key).

## Build
Option A (no setup): push this folder to a GitHub repo -> Actions tab -> "build" -> download the `vibehud-jar` artifact.
Option B (local): install JDK 21 + Gradle 9.2+, then run `gradle build`. Jar: `build/libs/vibehud-1.0.0.jar`.
Put the jar in `.minecraft/mods` next to Fabric API.

## Spotify setup (one time)
1. https://developer.spotify.com/dashboard -> Create app, tick "Web API".
2. Add redirect URI exactly: `http://127.0.0.1:8888/callback`
3. In game: `/vibe clientid <Client ID>` then `/vibe login` and click the link.
4. Play something in the Spotify app (any device). The HUD appears.

## Controls
`\` play/pause, `]` next, `[` previous (rebind in Controls -> VibeHUD).
Commands: `/vibe card`, `/vibe pill`, `/vibe lyrics`, `/vibe offset <ms>` (fix lyric timing), `/vibe logout`.
Playback controls need Spotify Premium; the HUD itself works on free accounts.
