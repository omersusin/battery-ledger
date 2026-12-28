# Battery Ledger — agent rules

Android app (Kotlin + Jetpack Compose), package `com.pildefteri.app`, project `~/pil-defteri`, built on the phone in Termux.
It answers one question: **why did my battery drop?** Reads data with direct (ADB-granted) permissions, Shizuku or root. It has no INTERNET permission. Keep it that way.

## Map (all under app/src/main/java/com/pildefteri/app/)
- `ui/CurrentHome.kt` = THE Home screen. `CurrentWhy.kt`, `CurrentTheme.kt`, `CurrentData.kt`, `CurrentIcons.kt` belong to it.
- `ui/OverviewScreen.kt` = app root: navigation, loading, reload.
- `ui/AppsScreen.kt`, `ui/SleepScreen.kt`, `ui/BatteryScreen.kt` = other tabs (old look).
- `core/Access.kt` = shell script and permissions. `core/ProbeParser.kt` = parsing. `core/PeriodAnalyzer.kt` = numbers.
- `ui/OverviewHome.kt`, `ui/LedgerGraph.kt`, `ui/OverviewGraph.kt` = OLD DEAD UI. Never edit them. (Removed in card K03.)

## Commands
```
cd ~/pil-defteri
export GRADLE_USER_HOME="$PWD/.gradle"; export ANDROID_USER_HOME="$PWD/.android"
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
su -c "pm install -r $PWD/app/build/outputs/apk/debug/app-debug.apk"
su -c "am force-stop com.pildefteri.app; am start -n com.pildefteri.app/.MainActivity"
# screenshot (phone must be awake and unlocked)
mkdir -p shots; su -c "screencap -p /sdcard/pd.png"; cp /sdcard/pd.png shots/NAME.png
# large text check: add  --ef font_scale 2.0  to the am start command
```

## Rules
1. One card per session. Do only what the card says. Other problems you notice: list them in the report, do not fix them.
2. Read a file before you edit it. Make the smallest change that works.
3. After each step: build + test. If it fails, fix it or undo it. Never continue on a broken build.
4. If the same command fails twice, stop and show me the error.
5. Never invent numbers, causes or sources. Unknown data is hidden, not guessed.
6. Per-app battery use is always labelled "estimated".
7. No polling loops and no wakelocks in our app. Never stop or restrict an app without a confirm tap.
8. Never say DONE without proof: test output, plus a screenshot you opened and looked at. If you cannot see images, write NOT VERIFIED.
9. If the card does not match the code, stop and ask ONE short question.
10. Ask before: deleting user data, `pm clear`, `batterystats --reset`, `git reset --hard`, `git push`.
11. Do not read STATE.md, `~/Beynim` or old design notes unless I ask. UI decisions are in `docs/DESIGN.md` (read it only for UI cards).
12. Talk to me in Turkish, short. App UI text is English.

## Report (end every card with this, then STOP)
```
KART: K__   DURUM: BİTTİ / YARIM
- <madde>: YAPILDI (kanıt) / YAPILMADI (neden) / DOĞRULANMADI
Test: <gradle son satırı, test sayısı>
Ekran: shots/<dosya> — gördüğüm: <1 cümle>
Değişen dosyalar: ...
Fark ettim ama dokunmadım: ...
```
When I say "onay": `git add -A && git commit -m "K__: <short>"`.
