# Trbo Poly

 Aracing game plain Java. No libraries, no asset files.

- 50 vehicles (cars and motorcycles) to buy with coins
- 4 tracks, 3 laps, 5 rivals
- Coins on the road (10 each) plus a prize for your finishing place

## Controls
| Key | Action |
|---|---|
| Arrows / WASD | Drive; browse the garage (left/right) and tracks (up/down) |
| Space / Shift | Nitro |
| Enter | Buy / race |
| Esc / P | Pause |
| M | Mute |

## Get the Windows exe from GitHub Actions
1. Put these files in a GitHub repository (include the `.github` folder).
2. Open the **Actions** tab and wait for "Build Windows game" to finish.
3. Open the run and download **TurboPoly-windows** under Artifacts.
4. Unzip it and run `TurboPoly\TurboPoly.exe`. Keep the whole folder together.

The game is saved to `.turbopoly.properties` in your user folder.

## Run it locally (JDK 17+)
    javac -d out src/*.java
    java -cp out Main
