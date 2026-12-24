# Car Health

An Android app that reads a car through an OBD-II scanner and explains the result in plain words: is it safe to drive, what is wrong, and what to ask a mechanic.

## What it does

- **Health:** one verdict, a picture of the car with problem areas marked, and each fault explained with its usual causes, tests to ask for and what not to pay for yet.
- **Live:** engine readings, each with a short explanation.
- **Tyres:** pressure and temperature from JK Tyre Treel sensors (see limits below).
- **Drive monitoring:** warns by notification and voice about overheating, charging faults, tyre problems and new fault codes.
- **Several cars:** each car keeps its own scans, reminders and tyre sensors. Scans are filed by VIN. A car that does not report one is taken to be the car being shown.
- **Garage:** service, insurance and PUC reminders, past scans, a used-car check, and 189 fault codes that can be looked up offline.
- **Ask Claude:** shares a full report as text. The last 6 characters of the VIN are left out.
- **Clear codes:** only after a confirmation, only with the engine off, and only after a copy is saved.
- **Demo car:** try everything without a scanner.

Everything is stored on the phone. The app contacts no server.

## Supported scanners

ELM327-compatible scanners over classic Bluetooth (paired in Android settings) or Wi-Fi. Bluetooth LE scanners are not supported yet.

## Limits

- **Treel sensors:** JK Tyre publishes no specification. The app reads the unencrypted broadcast described by independent open-source projects. A real recording of four sensors matches that layout. Sensors also send an encrypted signal, which the app does not read. Tyre alarms stay off until a reading has been compared with the Treel app.
- **Android Auto:** a sideloaded APK appears as a media app, with the car's picture and a coloured sign for each state, once Unknown sources is on in Android Auto's developer settings. That setting does not cover template apps, so there are two builds: `direct`, a media app only, to install by hand, and `play`, which adds the dashboard (`HealthCarAppService`) and shows it only when installed from the Play Store.
- Generic OBD-II covers the engine and emissions. ABS and airbag codes usually need a brand-specific scanner.
- The app reports what the car's computers say. It does not replace a mechanic's inspection.

## Build

Needs JDK 17 or later and the Android SDK (platform 36).

```
./gradlew :app:testDirectDebugUnitTest   # tests, and screenshots in app/build/screens
./gradlew :app:assembleDebug
```

A signed release needs `CAR_HEALTH_KEYSTORE` (path) and `CAR_HEALTH_KEYSTORE_PASSWORD` in the environment, with the key alias `carhealth`. Then run `./gradlew :app:assembleDirectRelease`. Never commit the keystore.

## Code map

| Folder | Contents |
| --- | --- |
| `protocol` | ELM327 conversation and OBD-II decoding |
| `transport` | Bluetooth, Wi-Fi and demo connections |
| `codes` | Fault code library; text lives in `app/src/main/resources/codes` |
| `health` | Verdicts, alert rules, used-car check |
| `tpms` | Tyre sensor scanning and decoding |
| `drive` | Connection owner, foreground service, voice, reminders |
| `auto` | Android Auto, media and template versions |
| `ui` | Compose screens |

The four cars are 3D models rendered in one silver. `art/cars.py` renders them with Blender, and `art/pack.py` prepares the pictures and writes `CarPictures.kt`.

## Credits

Typeface: [Instrument Sans](https://github.com/Instrument/instrument-sans) by Rodrigo Fuenzalida and Jordan Egstad, SIL Open Font License (`app/src/main/assets/licenses`).

Cars, from Sketchfab under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/):

- Hatchback: ["Skoda Fabia"](https://sketchfab.com/3d-models/skoda-fabia-6d5c9e83f6434a8ba20ef04ac4597b67) by straton.geo
- Sedan: ["Nissan Sentra B17"](https://sketchfab.com/3d-models/nissan-sentra-b17-4e261bd2d93a438ebdabf8cc6b41cf58) by Davidson
- 5-seater SUV: ["Duster"](https://sketchfab.com/3d-models/duster-b9b2f8e358654590b69bd2f95750c3b0) by Toady
- 7-seater SUV: ["Generic SUV Snow covered wrecked"](https://sketchfab.com/3d-models/generic-suv-snow-covered-wrecked-80fa8ee8cb34490390bccd54659d90b3) by 1d_inc

They are changed: repainted, mirrored and shown without the makers' badges, number plates or stickers (`art/cars.py`). The app lists them under Garage, Credits. The car makers have no part in this app.
