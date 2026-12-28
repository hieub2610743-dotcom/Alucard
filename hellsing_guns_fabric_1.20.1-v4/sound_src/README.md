# Custom Hellsing Sound Effects (`sound_src/`)

All 9 custom anime-inspired sound effects are pre-generated as 44.1 kHz mono `.wav` files in `sound_src/`.
During GitHub Actions CI build (`.github/workflows/build.yml`), `ffmpeg` automatically encodes every
`.wav`, `.mp3`, or `.flac` here into **Ogg Vorbis mono 44.1 kHz** inside:
`src/main/resources/assets/hellsing_guns/sounds/*.ogg`.

## Replacing with your own clips
1. Replace any file in `sound_src/` using the exact same base name (`.wav`, `.mp3`, or `.flac`):
   - `casull_shoot`
   - `jackal_shoot`
   - `shell_casull`
   - `shell_jackal`
   - `empty_click`
   - `reload_start`
   - `reload_cross_lock`
   - `reload_pulse`
   - `reload_finish`
2. Or place an already-encoded mono `.ogg` directly in `src/main/resources/assets/hellsing_guns/sounds/<name>.ogg`
   (the workflow keeps manually supplied `.ogg` files untouched).
