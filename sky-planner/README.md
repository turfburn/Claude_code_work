# Sky Planner (Android)

Plan a night at the scope from your phone: hour-by-hour sky conditions for the next 48 h at your
location, and which Messier / Caldwell objects and planets are worth going after tonight, when, and
in which direction. Built for a 150 mm f/5 Newtonian, visual or EAA.

## What it does
- **Location**: GPS one-shot (platform LocationManager, rounded to ~100 m) or manual lat/lon.
- **Tonight / Tomorrow**: a Go / Maybe / Poor verdict with a plain-language summary (clear window and
  how many weather models agree, Moon, seeing, transparency, dew, gusts, low temperature), plus
  dark window and moon times.
- **Forecast (48 h hourly)**: score, cloud bar (average of GFS, ECMWF, ICON, GEM) with an agreement
  mark (✓ agree / ≈ differ / ! disagree), seeing and air (transparency) in words, Moon, dew risk,
  wind. Tap an hour for per-model cloud, cloud layers, exact seeing/transparency, temperature,
  dew point, gusts and precipitation. "How to read this" guide built in.
- **Targets**: Messier 110 + Caldwell 109 + planets + Moon for the chosen night. Each shows when it is
  above your horizon profile, peak altitude/direction/time, Moon separation, difficulty, and the
  forecast score at its peak hour.
  - Card per object: DSS sky-survey preview, compass + altitude now (or at dusk), altitude curve
    against your horizon profile with a "now" marker, rise/peak/set times.
  - Filters: catalog, object type, hide logged, up now, peak direction (8 octants), peak altitude, search.
  - Sorts: best tonight, sets first (work west → east), peak time, catalog number.
  - Tap to expand: altitude curve against your horizon profile. Inside that, **History & story**
    folds out the object's Wikipedia article: overview, then sections grouped as History, Names &
    story, Observing and The science (first paragraph each, tap for the rest), with a link to the
    full article. Fetched on demand and cached; the offline download button also saves them.
  - Checkbox logs an object as observed (with date); progress shown as Messier n/110, Caldwell n/109.
- **Setup**: Bortle class via quick-pick (Dark sky 2 · Rural 3 · Rural edge 4 · Suburban 5 ·
  Bright suburb 6 · City 8) or slider; horizon presets (Open field 15° / Backyard 25° / Enclosed 35°,
  plus "blocked" toggles for N/E/S/W that raise that side to 40°) with a polar diagram, and
  per-direction sliders for fine-tuning; aperture/focal length, camera sensor size. **Visual vs EAA** mode changes difficulty ranking and adds frame fit.
- **Red mode** (manual, or automatic between astronomical dusk and dawn). °F/mph or °C/km/h.
- **Offline**: forecast cached on disk; "Download all previews" saves every thumbnail (~2–3 MB).

## Data sources (no API keys)
| Data | Source | Notes |
|---|---|---|
| Cloud cover by layer, temp, dew point, humidity, wind, gusts, precip probability | [Open-Meteo](https://open-meteo.com) `/v1/forecast`, hourly, 3 days, `timezone=auto` | Free for non-commercial use (daily per-IP request limit) |
| Cloud cover per model (GFS, ECMWF IFS, ICON, GEM) | Open-Meteo `models=gfs_seamless,ecmwf_ifs,icon_seamless,gem_seamless` | Scoring uses the mean across models, so disagreement lowers the score |
| Seeing, transparency (3-hourly, 72 h) | [7Timer ASTRO](https://www.7timer.info) | Index scales per 7Timer docs: seeing 1 = <0.5″ … 8 = >2.5″; transparency 1 = <0.3 … 8 = >1 mag/airmass. Often slow/down; app tolerates failure |
| Catalog positions, magnitudes, sizes, surface brightness | [OpenNGC](https://github.com/mattiaverga/OpenNGC) (via the `pyongc` 1.2.2 wheel), CC-BY-SA-4.0 | `tools/extract_catalog.py`. M102 = NGC 5866 by convention. C9, C41, C99 hand-entered (`src: manual`) |
| Object previews | DSS2 colour cut-outs from [CDS hips2fits](https://alasky.cds.unistra.fr/hips-image-services/hips2fits) | Fetched on demand, cached on device |
| History, story, background | [Wikipedia](https://en.wikipedia.org) API `prop=extracts` (plain text), CC BY-SA 4.0 | Fetched on demand, cached on device; attributed with a link in each card |
| Sun, Moon, planets | Computed on device | Meeus (Sun ch.25, Moon ch.47 truncated, precession ch.21), JPL approximate Keplerian elements |

Article titles per target are fixed in `assets/wiki.json`, built by `tools/wiki_titles.py`, which
checks that every title resolves on en.wikipedia.org (all 227 do: 110 Messier, 109 Caldwell, 7 planets, Moon).
Text is Wikipedia's (CC BY-SA 4.0), not written for this app.

## Accuracy (checked by unit tests)
- vs Meeus worked examples: GMST, Sun, Moon, precession, Moon illumination.
- vs astropy 8.0.3 (`tools/reference_values.py`, 156 alt/az cases over 3 sites × 4 dates):
  worst error 0.073° (Saturn); twilight/sunset times within 28 s.
- vs Messier Pro for Middleton WI, 13 Dec 2026: sunset, civil/nautical/astronomical dusk, astronomical
  dawn, sunrise, moonset and moonrise all match to the minute (`CrossCheckTest`).
- Fine for planning; not intended for mount pointing.

## Heuristics (judgment calls, not published models)
- **Score** 0–100 = clear² × darkness × moon × transparency × seeing × wind, where clear uses the
  mean cloud across models. Cloud dominates.
- **Verdict**: Go = at least 2 consecutive hours scoring ≥ 50 where at least 3 of 4 models show
  ≤ 30% cloud; Maybe = a good hour exists but models split; Poor = no hour scores ≥ 50.
- **Difficulty**: object surface brightness vs Bortle-derived sky brightness (moon brightens the sky),
  plus a limiting-magnitude check for the aperture. EAA assumes ~4 mag deeper reach and ~3 mag/arcsec²
  more tolerance to sky glow, and moonlight hurts it less. Tune once you have real nights to compare.

## Build
Requires JDK 17+ and Android SDK platform 37.1.
```
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # astro accuracy, forecast parsers, planner, cross-check,
                                 # + Robolectric screenshots in app/build/screens/
```
Screenshot tests pin `org.robolectric:nativeruntime-dist-compat:1.0.17` (1.0.18–1.0.20 were returning
HTTP 429 from Maven Central when this was built). The Setup dialog isn't screenshotted: an
OutlinedTextField inside an AlertDialog never reports idle under Robolectric; the horizon diagram is
rendered on its own instead.
Install: copy the APK to the phone and open it (allow "install unknown apps" for your file manager),
or `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Not yet
Finding directions (star-hop text), sky chart/AR, Herschel 400 list, backup export, GTi mount control, Bortle lookup from a light-pollution map
(needs an API key), notifications for good nights, Play Store release.
