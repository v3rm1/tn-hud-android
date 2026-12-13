# Third-party notices

TN-HUD's own code is MIT licensed (see `LICENSE`). These parts come from others:

| Component | Where | License / terms |
|---|---|---|
| **JetBrains Mono** font (Light, Regular, Medium, SemiBold), © 2020 The JetBrains Mono Project Authors | `app/assets/JetBrainsMono-*.ttf` (static weights cut from the variable font) — all of TN-HUD's text | SIL Open Font License 1.1 — `third_party/OFL-JetBrainsMono.txt` |
| **Star and constellation data** from d3-celestial, © 2015 Olaf Frohn (derived from the Hipparcos / Yale Bright Star catalogues) | packed into `app/assets/stars.bin` | BSD 3-Clause — `third_party/LICENSE-d3-celestial.txt` |
| **SGP4** orbit propagator | `app/src/.../Sgp4.java` | Own Java implementation of the published algorithm: Vallado, Crawford, Hujsak & Kelso (2006), *Revisiting Spacetrack Report #3* |
| Low-precision **ephemerides** (Sun, Moon, planets) | `app/src/.../Astro.java` | Own implementation of published formulas (Meeus, *Astronomical Algorithms*; Schlyter) |

## Online data used at runtime

The app fetches public data; no account or API key is involved. Weather, air quality and the minimap send the position they are for; otherwise only the device's IP address is sent.

| Source | Used for | Terms |
|---|---|---|
| [Open-Meteo](https://open-meteo.com/) | weather, cloud cover, hourly forecast, city search | Data under CC BY 4.0 — attribution: “Weather data by Open-Meteo.com” |
| [Open-Meteo Air Quality](https://open-meteo.com/en/docs/air-quality-api) | European AQI for the acid rain and smog chips | CC BY 4.0, with the forecast data |
| [OpenStreetMap](https://www.openstreetmap.org/copyright) via the [Overpass API](https://overpass-api.de/) | places around you on the minimap tile (sent: the position, rounded to about 1 m; refetched after moving 300 m or after a day) | Data © OpenStreetMap contributors, ODbL 1.0 |
| [NOAA Space Weather Prediction Center](https://www.swpc.noaa.gov/) | Kp (now and forecast), solar wind, GOES X-ray flux, NOAA scales | US Government work, public domain |
| [CelesTrak](https://celestrak.org/) | orbital elements (space stations, recent launches), fetched at most once a day | Free public data; please keep the once-a-day rate |
| Android geocoder | place names for live location | Platform service |

Voyager distances are computed from a linear model calibrated to NASA/JPL published figures.

## VSCO-2 Community Edition (cello samples in tones/TN-HUD Breach.ogg)

The ringtone is rendered from the Cello Section spiccato, sustain and tremolo samples of VSCO-2 Community Edition by Versilian Studios (https://github.com/sgossner/VSCO-2-CE), released under CC0 1.0. The samples themselves are not in this repository; tones/tidal/render.sh expects them in tones/tidal/samples.

## AndroidX Autofill 1.1.0 (the keyboard's autofill suggestions)

TN-HUD's keyboard styles the inline autofill suggestions (Google Password Manager and other autofill services) with AndroidX Autofill by Google (https://developer.android.com/jetpack/androidx/releases/autofill), released under the Apache License 2.0. `scripts/deps.sh` fetches the library from Google's Maven repository and checks its SHA-256. The two methods of AndroidX Core's `Preconditions` that it calls are written out in `app/src/androidx/core/util/Preconditions.java`.

## FrequencyWords (the keyboard's word lists)

`app/assets/dict/en.txt`, `de.txt` and `pl.txt` are the 30,000 most frequent words of the English, German and Polish lists of FrequencyWords by Herman Miller (https://github.com/hermitdave/FrequencyWords, content/2018, derived from OpenSubtitles), filtered to words of letters and kept in order of frequency. The content of FrequencyWords is released under CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/); these three files are an adaptation of it and are shared under the same licence. The rest of TN-HUD stays under its own licence.
