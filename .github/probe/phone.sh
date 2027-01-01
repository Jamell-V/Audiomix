#!/usr/bin/env bash
set -uo pipefail
PKG=com.audiomix.app.dev
APK=$(ls app/build/outputs/apk/dev/debug/*x86_64*.apk | head -n1)
adb install -r "$APK"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell settings put global hide_error_dialogs 1
for i in $(seq 1 60); do [ "$(adb shell getprop dev.bootcomplete | tr -d '\r')" = 1 ] && break; sleep 3; done
sleep 40
adb logcat -G 16M; adb logcat -c
state() { adb shell dumpsys media_session </dev/null | grep -A12 "$PKG" | grep -oE "state=PlaybackState \{state=[A-Z_]*\(?[0-9]*\)?, position=[0-9]+" | head -1; }
echo "== PLAY TEST"
adb shell am start -W -n $PKG/com.music.bitchord.MainActivity --es amx_shot home >/dev/null; sleep 25
for v in dQw4w9WgXcQ kJQP7kiw5Fk JGwWNGJdvx8 09R8_2nJtjg fJ9rUzIMcZQ hT_nvWreIhg RgKAFK5djSk CevxZvSJLk8; do
  adb shell am start -a android.intent.action.VIEW -d "https://music.youtube.com/watch?v=$v" -n $PKG/com.music.bitchord.MainActivity </dev/null >/dev/null
  sleep 15; a=$(state); sleep 6; b=$(state); echo "SONG $v | $a | $b"
done
adb exec-out screencap -p > play.png
echo "== CRASHES after play"; adb logcat -d -b crash | head -60
adb logcat -d | grep -E "BitChord|ExoPlayerImplInternal|FATAL|ANR in" | tail -250 > play.log
echo "== STRESS"
bash .github/probe/stress.sh || true
echo "== CRASHES all"; adb logcat -d -b crash | head -150
adb logcat -d | grep -E "ANR in|FATAL EXCEPTION|OutOfMemory" | head -30
echo "== LOG"; grep -iE "fail|error|cannot|refus|exception|403|429" play.log | cut -c1-260 | head -80
