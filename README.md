# hibi 日々

A page-a-day planner for the Supernote Manta and Nomad, for any year from 2000 to 2099, with weeks starting
on Monday or Sunday. The pen writes, a finger turns pages.
Slide the left edge of the frame to undo or redo; double-tap with two fingers to hide or show the toolbar.
Daily weather comes from [Open-Meteo](https://open-meteo.com).

## Build and install

    ./test.sh     # dates, seasons, moon phases, links; page images in out/preview/
    ./build.sh    # makes hibi.apk
    adb install -r hibi.apk

On the tablet, turn on sideloading first: Settings > Security & Privacy > Sideloading.

## Keep safe

- `hibi.keystore` signs the app. An update signed with another key will not install over it.
- Handwriting is kept inside the app (`files/ink/`). Uninstalling hibi deletes it.

## Weather

Choose a city under Home > Settings. It updates when the app is open and more than an hour has passed.
A day's weather is fixed once the day is over.
Moon phases are dated in your city's time zone; the micro-seasons stay on Japan time.

## Credits

The pen bridge (`PenEngine.java`) is adapted from [AnimInk](https://github.com/YoramDevGH/AnimInk) (MIT).
Its licence is in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Licence

MIT. See [LICENSE](LICENSE).
