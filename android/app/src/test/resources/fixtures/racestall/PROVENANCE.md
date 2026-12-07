# Race-stall fixture provenance

- `gm_turn78_dark_cutscene_stuck.png`, `gm_turn78_dark_cutscene_now.png`: real stuck Grandmasters Turn 78 post-retry dark letterboxed cutscene captures (`1080x1920`, MuMu, Android 12). No trainer name, trainer ID, Team Rank badge, money, or Carats appear on these screens.
- `gm_venue_hang_grids.json`: 60 sequential `frozenFrameGrid` (32x18 luma) arrays extracted from a real Grandmasters Turn 78 venue-camera hang burst (`1080x1920`, 1.45 s apart, top status bar `y 0-63` masked solid black before grid extraction). Stores only the 576 sampled luma values per frame (row 0 masked `-1` where `y < 48`), with zero identifying pixels or text.
