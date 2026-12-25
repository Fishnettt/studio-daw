# Studio — audit, plan and test steps (new master prompt, 2026-12-25)

This plan replaces the old P0–P4 locked scope. Phases 1–6 of the new prompt cover
studio, beats, vocals/mixing, community, beat store and optional smart tools.
No other DAW's name, screen design, presets or samples are used in the app.

## 1. Audit of the existing code

Modules: `app` (Compose UI), `core:design`, `core:data` (Moshi + WAV storage),
`core:audio` (C++ + Oboe 1.9.3, JNI). CI (`.github/workflows/ci.yml`) builds a
debug APK and now runs Kotlin unit tests and host WAV tests. No device tests are
possible in this container (no adb / no Android phone attached).

### Works (compiled, CI green; device behaviour unverified)
- Native 48 kHz stereo float render thread -> SPSC float ring -> Oboe output
  callback; lock-free SPSC command queue; all file I/O, timeline swaps and
  metronome synthesis stay off the real-time callback.
- WAV reader (PCM16/24/32, float32, mono/stereo, linear resample to 48 kHz) and
  PCM16 writer; 32-bit float processing internally.
- Recording: input stream -> SPSC PCM16 ring -> writer thread -> WAV
  (patched header). No monitoring during recording.
- Per-track gain, constant-power pan, mute/solo, 3-band RBJ EQ; linear master
  gain; clip trim (source offset), split, move, loop, delete; metronome;
  project loop; locking round-trip; offline WAV export (48 kHz stereo PCM16);
  meters; Share via FileProvider.
- Project JSON per project (`project.json` + `clips/*.wav`), temp-file + rename
  saves, undo/redo snapshots in memory (40).
- 16-track support (raised from 8 in this step; engine arrays, Kotlin limit and
  mixer meters all follow `kMaxTracks`/`MAX_TRACKS = 16`).

### Missing / must be replaced for the new bar
- No Home / first-launch / Studio shell (no Record/Mix/Beat sections), no
  Simple/Pro mode, no templates, no tutorial/practice mode, no Help replay.
- No UI size, theme, high-contrast or screen-reader audit (only partial
  contentDescriptions; `REC` / hint strings checked, but full pass pending).
- Recording: no count-in, no loop takes / comping, no punch in/out, input WAV
  is at the device input rate (not 48 kHz) and PCM16; no latency measurement,
  offset calibration, Bluetooth warning, input monitoring or round-trip path.
- Timeline: no fades, grouping, time-stretch, pitch-shift, key or time
  signature (4/4 fixed), no multi-stem import alignment, no automation.
- Mixer: only 3-band EQ; no inserts (compressor, gate, de-esser, reverb,
  delay, limiter), sends, buses, freeze, CPU load readout.
- Export: WAV 16-bit stereo only; no 24-bit, MP3, M4A, stems, MIDI.
- Durability: no version history, crash recovery journal, project backup,
  disk-space / low-battery handling, call/route-change handling beyond
  pause-on-stop and stream error flags.
- Tests: none before this step; audio engine DSP (mix, EQ, metronome, export)
  is not yet unit-tested on host.
- App identity: package `com.studio.daw`, generic "Studio" name and sparse
  Material chrome; needs a distinct original identity (dark studio, small
  palette, waveforms/meters as interest). Comments naming other products
  were removed in this step.
- No Community / Store / accounts / backend / payments (Phase 4–5, planned).

### Fake or dead things to avoid
- There are no mock screens today; keep it that way. Do not add Community or
  Store tabs, a Beat tab or "coming soon" cards before they are functional.
  Bottom nav starts as Home + Studio; Studio starts as Record + Mix. Beat,
  Community and Store appear when their phases land.

## 2. Device test steps (unverified — no phone/adb here)
Current APK: `/root/outbox/studio-p1a-debug.apk` (see build artifact).
1. **Latency / timing**: record 30 s of a metronome or click track through the
   mic while playing the project; zoom in and compare a recorded click transient
   with the click in the exported mixdown. Note offset in ms. Also note
   headphones vs speaker vs Bluetooth.
2. **Drift**: import a 5-minute WAV on two tracks starting at bar 1; export;
   check both starts and the end alignment in another player/editor.
3. **Crash recovery**: start a recording, kill the app from recents while
   recording, reopen: check whether the take file exists and whether the
   project loads. Force-stop during a save and reopen.
4. **Export**: export a multi-track project with EQ, pan, mute/solo and loop
   handled; play the WAV, verify sample rate/channels and no clipping/click at
   clip edges.
5. **Calls / route change**: play, unplug headphones, take a call, lock screen;
   confirm audio recovers on the next Play/Record and no take is lost.
6. **Storage**: fill storage to near-full, try recording; report what happens.

Later builds get in-app latency/CPU readouts and automated engine tests so
these become measured numbers, not manual only.

## 3. Architecture (target)
- **UI**: Kotlin + Jetpack Compose, single activity. Simple mode default, Pro
  mode toggle; same project state. Bottom nav Home / Studio (+ Community /
  Store when Phase 4–5 ship). Studio sections: Record (arrangement + transport),
  Mix (full-screen mixer), Beat (Phase 2).
- **Engine**: keep C++ + Oboe, render thread + ring buffer architecture. Add
  modules: clip fades, input monitoring with measured latency, 48 kHz input
  capture (or resample on ingest), FX chain (gate/EQ/comp/reverb/delay/limiter),
  bounce/freeze, time-stretch/pitch-shift, multi-format export. Every DSP unit
  gets host C++ tests (same pattern as the new `wav_test.cpp`).
- **Data**: `project.json` (Moshi) per project; clips in `clips/`. Next schema
  additions: key, time signature, fades, per-track FX chain, sends, buses,
  takes/comping, automation, version history. Crash-safe saves: temp + fsync +
  rename + `.bak` manifest, version snapshots, startup recovery sweep.
- **Tests**: CI runs Kotlin unit tests (`:core:data:testDebugUnitTest`), host
  C++ WAV tests, and the debug APK build. Expand to DSP and store tests; device
  checks remain manual until a device is attached.

## 4. Screen map (Phase 1 target)
- Launch -> Home: four big choices (Record vocals, Make a beat, Import song or
  stems, Open a template) + recent projects. Make a beat card stays hidden
  until Beat tools are real (Phase 2) rather than being a dead button.
- Studio -> Record: arrangement, transport, one toolbar (<= 5 actions),
  contextual clip/track tools on selection; Simple/Pro toggle.
- Studio -> Mix: full-screen mixer with master strip, inserts, sends.
- Settings: UI size, themes (original set), high contrast, tutorial replay,
  storage/backup, ads consent (later).

## 5. Data format
`<app files>/projects/<projectId>/project.json` + `clips/<clipId>.wav`.
Project fields today: id, name, createdAt, modifiedAt, bpm, masterVolume,
snapEnabled, metronomeEnabled, tracks[] (id, name, colorIndex, volume, pan,
muted, solo, eqLowDb, eqMidDb, eqHighDb, clips[] (id, file, startMs,
durationMs, sourceOffsetMs, sourceDurationMs)). Legacy JSON without new fields
still loads (tested). Version history/backups will live under
`projects/<id>/versions/` and `exports/` stays app-specific external files.

## 6. Costs (rough estimates to verify before Phase 4–5)
- Backend (auth, relational DB, object storage + CDN, jobs, push, admin):
  ~$50–150/month at 1k users, ~$200–600 at 10k, ~$1.5k–4k at 100k (storage and
  egress dominate; low-data mode and previews matter). Ads/networks and
  payment provider fees/payouts to be checked for Ethiopia + international
  buyers/sellers in Phase 5; no figures invented here.
- Smart tools (Phase 6) only if licensed for commercial use; per-minute costs
  to be quoted before enabling.

## 7. Risks
- Huge scope vs one-phone build loop; device verification unavailable here.
- Real-time safety and 16-track/5-minute CPU on mid-range phones.
- Latency and Bluetooth delay; input monitoring feedback/echo.
- Audio codec licensing: use platform encoders or clearly licensed libraries
  for MP3/M4A; avoid GPL.
- Large sound packs and app size; keep downloaded separately.
- Phase 4–5 moderation, copyright takedowns, age rules, payouts and refunds
  are legal/operational work, not just code.

## 8. Phase 1 slices (each ends in a build + test list)
- **1a (this step, done)**: 16-track limit; Kotlin unit tests for project model
  and store; host C++ WAV tests in CI; fix cut-off top-bar text; remove other
  product names from code comments.
- **1b**: Home + first-launch choices + Studio Record/Mix shell + Simple/Pro
  mode; empty states that look like a studio, not a voice recorder.
- **1c**: recording upgrades (count-in, loop takes, punch, latency readout +
  offset, 48 kHz input path, monitoring).
- **1d**: edit tools (fades, grouping, multi-stem import aligned at bar 1 with
  BPM/key detect or ask, time-stretch/pitch-shift basics).
- **1e**: mixer expansion (inserts, sends, master limiter, CPU meter, freeze)
  with host DSP tests.
- **1f**: export formats (24-bit WAV, M4A/MP3, stems), templates, 60-second
  tutorial + practice mode; version history/backup.
