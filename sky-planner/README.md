# Sky Planner (Android)

Plan a night at the scope from your phone: hour-by-hour sky conditions for the next 48 h at your
location, and which Messier / Caldwell objects and planets are worth going after tonight, when, and
in which direction. Built for a 150 mm f/5 Newtonian, visual or EAA.

## What it does
- **Location**: GPS one-shot (platform LocationManager, rounded to ~100 m) or manual lat/lon.
- **Tonight / Tomorrow**: sunset, astronomical (or nautical/civil) dark window, moon rise/set/phase,
  best forecast window (longest run of hours scoring ≥ 50), dew warning.
- **Forecast (48 h hourly)**: score, total + low/mid/high cloud, 7Timer seeing and transparency,
  moon, temperature − dew point, wind. Night hours unshaded.
- **Targets**: Messier 110 + Caldwell 109 + planets + Moon for the chosen night. Each shows when it is
  above your horizon profile, peak altitude/direction/time, Moon separation, difficulty, and the
  forecast score at its peak hour.
  - Card per object: DSS sky-survey preview, compass + altitude now (or at dusk), altitude curve
    against your horizon profile with a "now" marker, rise/peak/set times.
  - Filters: catalog, object type, hide logged, up now, peak direction (8 octants), peak altitude, search.
  - Sorts: best tonight, sets first (work west → east), peak time, catalog number.
  - Tap to expand: altitude curve against your horizon profile.
  - Checkbox logs an object as observed (with date); progress shown as Messier n/110, Caldwell n/109.
- **Setup**: Bortle class, horizon profile (minimum altitude N, NE … NW), aperture/focal length,
  camera sensor size. **Visual vs EAA** mode changes difficulty ranking and adds frame fit.
- **Red mode** (manual, or automatic between astronomical dusk and dawn). °F/mph or °C/km/h.
- **Offline**: forecast cached on disk; "Download all previews" saves every thumbnail (~2–3 MB).

## Data sources (no API keys)
| Data | Source | Notes |
|---|---|---|
| Cloud cover by layer, temp, dew point, humidity, wind, gusts, precip probability | [Open-Meteo](https://open-meteo.com) `/v1/forecast`, hourly, 3 days, `timezone=auto` | Free for non-commercial use |
| Seeing, transparency (3-hourly, 72 h) | [7Timer ASTRO](https://www.7timer.info) | Index scales per 7Timer docs: seeing 1 = <0.5″ … 8 = >2.5″; transparency 1 = <0.3 … 8 = >1 mag/airmass. Often slow/down; app tolerates failure |
| Catalog positions, magnitudes, sizes, surface brightness | [OpenNGC](https://github.com/mattiaverga/OpenNGC) (via the `pyongc` 1.2.2 wheel), CC-BY-SA-4.0 | `tools/extract_catalog.py`. M102 = NGC 5866 by convention. C9, C41, C99 hand-entered (`src: manual`) |
| Object previews | DSS2 colour cut-outs from [CDS hips2fits](https://alasky.cds.unistra.fr/hips-image-services/hips2fits) | Fetched on demand, cached on device |
| Sun, Moon, planets | Computed on device | Meeus (Sun ch.25, Moon ch.47 truncated, precession ch.21), JPL approximate Keplerian elements |

## Accuracy (checked by unit tests)
- vs Meeus worked examples: GMST, Sun, Moon, precession, Moon illumination.
- vs astropy 8.0.3 (`tools/reference_values.py`, 156 alt/az cases over 3 sites × 4 dates):
  worst error 0.073° (Saturn); twilight/sunset times within 28 s.
- vs Messier Pro for Middleton WI, 13 Dec 2026: sunset, civil/nautical/astronomical dusk, astronomical
  dawn, sunrise, moonset and moonrise all match to the minute (`CrossCheckTest`).
- Fine for planning; not intended for mount pointing.

## Heuristics (judgment calls, not published models)
- **Score** 0–100 = clear² × darkness × moon × transparency × seeing × wind. Cloud dominates.
- **Difficulty**: object surface brightness vs Bortle-derived sky brightness (moon brightens the sky),
  plus a limiting-magnitude check for the aperture. EAA assumes ~4 mag deeper reach and ~3 mag/arcsec²
  more tolerance to sky glow, and moonlight hurts it less. Tune once you have real nights to compare.

## Build
Requires JDK 17+ and Android SDK platform 37.1.
```
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # astro accuracy, forecast parsers, planner, cross-check
```
Install: copy the APK to the phone and open it (allow "install unknown apps" for your file manager),
or `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Not yet
Finding directions (star-hop text), sky chart/AR, Herschel 400 list, backup export, GTi mount control, Bortle lookup from a light-pollution map
(needs an API key), notifications for good nights, Play Store release.
