# Design spec — direction "Current"

This file is the decision. Do not invent a new style, new colors or new fonts. Numbers here are exact.

## Five rules
1. Each screen answers ONE question without scrolling.
   Home "Why did it drop?" · Apps "Which app?" · Sleep "Did the phone sleep?" · Battery "Is my battery OK?"
2. One hero per screen (the biggest thing). Nothing else comes close to its size.
3. At most one sentence per block. Explanations open in a bottom sheet on tap.
4. No data = hide the block. The word "Unknown" appears at most once per screen.
5. Be bold with large color blocks, not with decoration. A color always means the same thing.

## Colors (use `CzColors` in ui/CurrentTheme.kt)
| meaning | name | hex |
|---|---|---|
| top area background | StageTop → StageBot | #13271F → #0A1713 |
| content background | Paper | #F4F1E8 |
| main text | Ink / Cream (on dark) | #14211C / #F5EFE1 |
| secondary text | Secondary | #526059 |
| screen on | StateScreen (amber) | #E39A3B |
| awake, screen off | StateAwake (coral) | #CE7F6F |
| deep sleep | StateDeep (teal) | #4F8C7F |
| lines | Hair | #D9D3C4 |

Text on amber and coral blocks is Ink. Text on teal blocks is Cream. Check contrast in the screenshot.

## Type (replaces the current 8-11sp styles: they are too small)
| use | font | size / line |
|---|---|---|
| hero number | CzDisplay 630 | 76 / 78 |
| screen title, headline | CzDisplay 630 | 28 / 34 |
| big value in a tile | CzDisplay 630 | 22 / 26 |
| row name | CzText 620 | 16 / 20 |
| body | CzText 450 | 14 / 20 |
| label (SMALLEST allowed) | CzText 520 | 12 / 16 |
| timestamps only | CzMono | 12 / 16 |

Nothing under 12sp anywhere. No ALL-CAPS micro labels.

## Shape and space
- Spacing only: 4, 8, 12, 16, 24, 32 dp. Screen side padding 24 dp.
- Corners: bottom sheet top 28 · tile 20 · app icon tile 14 · chip full pill.
- Touch targets at least 48 dp.
- No card inside a card. Lists are rows with 1 dp Hair dividers.

## Motion
- Press: scale 0.97, 120 ms. Sheet enter 220 ms, exit 160 ms. No looping animations.
- Respect the system "remove animations" setting.
- Haptic only for: graph scrub crossing into another state, and confirming Stop app.

## Screens

### Home
```
[dark stage]   Battery Ledger                     settings
               LIVE · 15:18
               56%                     ~4h 54m left
               [battery line graph]
               [state band 8dp, same time axis: amber/coral/teal]
               12:33           14:00            15:26
[paper]        Since unplugged  v
               34% used in 2h 52m.
               +-----------+-----------+-----------+
               | Screen on |  Awake    | Deep sleep|   <- 3 tiles, amber / coral / teal,
               |   2h 8m   |   18m     |    23m    |      height 72 dp, width equal
               +-----------+-----------+-----------+
               [icon] Top app: Termux · 32% estimated   >
               [moon] Last sleep: 6h · lost 4%          >
[nav]          Home · Apps · Sleep · Battery
```

### Apps
```
Apps                                Since unplugged v
[hero tile] icon 56dp · app name · 32% (48sp) · "mostly CPU"
rows:       icon 40dp · name · thin bar · 14%
tap row -> sheet: breakdown bars (screen, CPU, Wi-Fi, mobile, wakelock),
                  screen time, times opened, [Stop app] with confirm
```

### Sleep
```
Sleep
[hero] 6h 10m asleep · lost 4%
[timeline strip of that sleep: teal deep, coral awake, amber screen]
Woke the phone most:  3 rows (reason · count)
rows: Wakelocks >   Alarms >     (details open in sheets)
```

### Battery
```
Battery
+--------------+--------------+
| Health 87%   | Temp 31°     |
+--------------+--------------+
| Charging 18W | Compare      |
+--------------+--------------+
| Alerts 80%   | Export       |
+--------------+--------------+
tap a tile -> sheet with that section's full content
```
Screen-specific numbers in these drawings are examples. Never hardcode them.
