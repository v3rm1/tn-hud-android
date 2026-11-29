# Third-party notices

TN-HUD's own code is MIT licensed (see `LICENSE`). These parts come from others:

| Component | Where | License / terms |
|---|---|---|
| **Share Tech Mono** font, © 2012 Carrois Type Design | `app/assets/ShareTechMono-Regular.ttf` | SIL Open Font License 1.1 — `third_party/OFL-ShareTechMono.txt` (also bundled in the APK) |
| **Chakra Petch** font (Light, Regular, SemiBold), © 2018 The Chakra Petch Project Authors | `app/assets/ChakraPetch-*.ttf` (launcher Metro look) | SIL Open Font License 1.1 — `third_party/OFL-ChakraPetch.txt` (also bundled in the APK) |
| **Rajdhani** font (Light, Medium, SemiBold), © 2014 Indian Type Foundry | `app/assets/Rajdhani-*.ttf` (launcher: data tags, pivot headers, big numbers) | SIL Open Font License 1.1 — `third_party/OFL-Rajdhani.txt` (also bundled in the APK) |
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
