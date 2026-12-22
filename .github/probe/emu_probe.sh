#!/usr/bin/env bash
# Renders the adaptive-colour fixtures on a real emulator web view and records what the reader shows:
# every fixture in dark and light, the per-message switch, the settings switch, and a scroll through an
# image-heavy mail with and without the logo halo. Output goes to probe-out/ for upload as an artifact.
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="${PROBE_OUT:-probe-out}"
APK="${PROBE_APK:-app/build/outputs/apk/debug/app-debug.apk}"
PKG=com.frederikberg.mailverdict
FIXTURES="${PROBE_FIXTURES:-contract/src/test/resources/api-contract/appearance-fixtures.json}"
mkdir -p "$OUT"
exec > >(tee -a "$OUT/run.log") 2>&1

id() { printf '00000000-0000-4000-8000-0000000080%02d' "$1"; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
ui() { adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/$1.xml" > /dev/null 2>&1; }
find_ui() { python3 "$HERE/ui_find.py" "$OUT/$3.xml" "$1" "$2" 2> /dev/null; }
tap_text() {
  for _ in 1 2 3; do
    ui "$2"
    xy=$(find_ui centre "$1" "$2")
    if [ -n "$xy" ]; then adb shell input tap $xy; echo "tapped '$1' at $xy"; return 0; fi
    sleep 2
  done
  echo "NOT FOUND: '$1'"; return 1
}
# Opens fixture $1 and returns once its subject and the reply buttons are on screen, then lets the web view paint.
open_message() {
  local subject
  subject=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))[int(sys.argv[2]) - 1]["name"])' "$FIXTURES" "$1")
  for _ in 1 2 3; do
    adb shell am force-stop $PKG
    adb shell am start -n $PKG/.MainActivity --ez fixture_mode true \
      -a com.frederikberg.mailverdict.OPEN_NOTIFICATION --es message_id "$(id "$1")" > /dev/null
    for _ in $(seq 1 20); do
      sleep 2
      ui ui-wait
      if [ -n "$(find_ui has "$subject" ui-wait)" ] && [ -n "$(find_ui has Reply ui-wait)" ]; then
        sleep 4
        return 0
      fi
    done
  done
  echo "NOT OPENED: $subject"
}
night() { adb shell cmd uimode night "$1"; sleep 4; }

adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell svc power stayon true
adb shell dumpsys webviewupdate > "$OUT/webview.txt" 2>&1
adb shell getprop ro.build.version.sdk > "$OUT/sdk.txt"
adb install -r "$APK" || { echo "install failed"; exit 1; }

# 1. every fixture, dark then light, and a second screen of each
for scheme in dark light; do
  night "$([ $scheme = dark ] && echo yes || echo no)"
  for n in $(seq 1 18); do
    open_message "$n"
    shot "$(printf %02d "$n")-$scheme"
    adb shell input swipe 540 1800 540 700 400; sleep 2
    shot "$(printf %02d "$n")-$scheme-b"
  done
done

# 2. the per-message switch, in the dark theme, on the white-card mail
night yes
open_message 18
shot switch-0-start
tap_text More ui-reader && sleep 2 && shot switch-1-menu
tap_text "Show original colours" ui-menu && sleep 5 && shot switch-2-original
tap_text More ui-reader2 && sleep 2 && shot switch-3-menu
tap_text "Show in dark" ui-menu2 && sleep 5 && shot switch-4-back-in-dark

# 3. scrolling an image-heavy mail with the halo, and the same mail without it
night yes
for pair in "19 halo" "20 control"; do
  set -- $pair
  open_message "$1"
  shot "scroll-$2-start"
  adb shell dumpsys gfxinfo $PKG reset > /dev/null
  adb shell screenrecord --time-limit 24 "/sdcard/scroll-$2.mp4" &
  recorder=$!
  sleep 2
  for _ in 1 2 3 4 5 6 7 8; do adb shell input swipe 540 1900 540 500 350; sleep 1; done
  for _ in 1 2 3 4; do adb shell input swipe 540 600 540 1900 350; sleep 1; done
  wait "$recorder"
  adb pull "/sdcard/scroll-$2.mp4" "$OUT/scroll-$2.mp4" > /dev/null
  adb shell dumpsys gfxinfo $PKG > "$OUT/gfxinfo-$2.txt"
  shot "scroll-$2-end"
done

# 4. the setting: dark theme leaves mail alone
night yes
adb shell am force-stop $PKG
adb shell am start -n $PKG/.MainActivity --ez fixture_mode true > /dev/null
sleep 9
shot setting-0-mailboxes
tap_text Settings ui-mailboxes && sleep 3 && shot setting-1-settings
ui ui-settings
xy=$(find_ui switch "Dark theme also darkens mail" ui-settings)
[ -n "$xy" ] && adb shell input tap $xy && sleep 2
shot setting-2-off
open_message 18
shot setting-3-mail-18-off
open_message 5
shot setting-4-mail-05-off
night no
open_message 18
shot setting-5-mail-18-light-off

adb logcat -d -b crash > "$OUT/crash.log" 2>&1
adb logcat -d -s chromium:W AndroidRuntime:E > "$OUT/logcat.txt" 2>&1
echo "probe finished"
