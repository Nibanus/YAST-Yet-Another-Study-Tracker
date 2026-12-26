# YAST Audio Assets & Licensing

All bundled audio files in `app/src/main/res/raw/` are **genuine real-world acoustic recordings** sourced from Wikimedia Commons under **Public Domain** dedications (originally published via PDSounds.org and Wikimedia Commons contributors). **Zero procedural or synthesized audio is used.**

All files were trimmed to clean natural segments, loudness-normalized, crossfaded at loop boundaries (for ambient backgrounds), and encoded to compact 44.1 kHz Ogg Vorbis (`libvorbis`) via FFmpeg so the entire bundled audio library stays lean (**934,338 bytes / 0.891 MB** total).

---

## Bundled Ambient Study Backgrounds (4 files)

| Resource File | Catalog ID | Duration | Size | Channels | Original Source & Provenance | Author | License |
|---|---|---:|---:|---|---|---|---|
| `yast_amb_rain.ogg` | `builtin_rain` | 24.00 s (seamless loop) | 207,772 B (202.9 KB) | Mono 44.1 kHz | Wikimedia Commons [`File:Rain (1).ogg`](https://commons.wikimedia.org/wiki/File:Rain_(1).ogg) ([direct file](https://upload.wikimedia.org/wikipedia/commons/0/0e/Rain_%281%29.ogg)), originally PDSounds #682 | ezwa | Public Domain (`PD-author`) |
| `yast_amb_fireplace.ogg` | `builtin_fireplace` | 21.00 s (seamless loop) | 219,314 B (214.2 KB) | Mono 44.1 kHz | Wikimedia Commons [`File:Dry grass burning in open fireplace.ogg`](https://commons.wikimedia.org/wiki/File:Dry_grass_burning_in_open_fireplace.ogg) ([direct file](https://upload.wikimedia.org/wikipedia/commons/d/d8/Dry_grass_burning_in_open_fireplace.ogg)), originally PDSounds #303 | ezwa | Public Domain (`PD-author`) |
| `yast_amb_library.ogg` | `builtin_library` | 24.00 s (seamless loop) | 210,088 B (205.2 KB) | Mono 44.1 kHz | Wikimedia Commons [`File:Ambient classroom mono.ogg`](https://commons.wikimedia.org/wiki/File:Ambient_classroom_mono.ogg) ([direct file](https://upload.wikimedia.org/wikipedia/commons/1/10/Ambient_classroom_mono.ogg)), originally PDSounds #580 | rcrossley | Public Domain (`PD-author`) |
| `yast_amb_stream.ogg` | `builtin_stream` | 15.00 s (seamless loop) | 201,502 B (196.8 KB) | Stereo 44.1 kHz | Wikimedia Commons [`File:Shallow small river with stony riverbed.ogg`](https://commons.wikimedia.org/wiki/File:Shallow_small_river_with_stony_riverbed.ogg) ([direct file](https://upload.wikimedia.org/wikipedia/commons/2/21/Shallow_small_river_with_stony_riverbed.ogg)), originally PDSounds #99 (Wupper River, Leichlingen, Germany) | stephan | Public Domain (`PD-author`) |

---

## Bundled Interval Cue Recordings (3 files)

| Resource File | Cue Type | Duration | Size | Channels | Original Source & Provenance | Author | License |
|---|---|---:|---:|---|---|---|---|
| `yast_cue_warning.ogg` | `AudioCueType.WARNING` | 2.00 s | 27,417 B (26.8 KB) | Stereo 44.1 kHz | Wikimedia Commons [`File:Ting.ogg`](https://commons.wikimedia.org/wiki/File:Ting.ogg) ([direct file](https://upload.wikimedia.org/wikipedia/commons/4/4b/Ting.ogg)), originally PDSounds #389 (resonant struck steel chime) | thore | Public Domain (`PD-author`) |
| `yast_cue_complete.ogg` | `AudioCueType.COMPLETE` | 3.60 s | 27,872 B (27.2 KB) | Mono 44.1 kHz | Wikimedia Commons [`File:SingingBowl1.ogg`](https://commons.wikimedia.org/wiki/File:SingingBowl1.ogg) ([direct file](https://upload.wikimedia.org/wikipedia/commons/2/25/SingingBowl1.ogg)), struck Tibetan singing bowl | BambooBeast | Public Domain (`PD-self`) |
| `yast_cue_break_over.ogg` | `AudioCueType.BREAK_OVER` | 2.80 s | 40,373 B (39.4 KB) | Stereo 44.1 kHz | Wikimedia Commons [`File:Striking a bell 15cm large.ogg`](https://commons.wikimedia.org/wiki/File:Striking_a_bell_15cm_large.ogg) ([direct file](https://upload.wikimedia.org/wikipedia/commons/2/2c/Striking_a_bell_15cm_large.ogg)), originally PDSounds #517 (15 cm bronze handbell strike) | stephan | Public Domain (`PD-author`) |

---

## Processing & Verification Notes

- **Total `app/src/main/res/raw/` footprint:** `934,338` bytes (`0.891 MB`), well within the `<= 3.5 MB` APK audio budget.
- **Container & Magic Bytes:** Every file is verified Ogg Vorbis (`OggS` header, 44.1 kHz sample rate), natively supported by Android `SoundPool` and `MediaPlayer` across all supported API levels (`minSdk 31+`).
- **Seamless Looping:** Each ambient background track uses a 2.0–2.5 s equal-power half-sine boundary crossfade from the original recording's natural continuation so `MediaPlayer` looping (`isLooping = true`) transitions smoothly without audible clicks or gaps.
- **User-Imported Custom Audio:** Users may also import their own local audio files (`.mp3`, `.ogg`, `.wav`, `.m4a`, `.flac`, up to 30 MB) via `CustomAudioImporter`, stored strictly inside app-private storage (`filesDir/custom_sounds/`).
