#!/usr/bin/env bash
set -uo pipefail
PKG=com.audiomix.app.dev
adb install -r "$(ls app/build/outputs/apk/dev/debug/*x86_64*.apk | head -n1)"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell settings put global hide_error_dialogs 1
for i in $(seq 1 60); do [ "$(adb shell getprop dev.bootcomplete | tr -d '\r')" = 1 ] && break; sleep 3; done
sleep 30
adb logcat -G 16M; adb logcat -c
adb logcat -v time > full.log 2>&1 &
state() { timeout 10 adb shell dumpsys media_session </dev/null | grep -A12 "$PKG" | grep -oE "state=[A-Z_]+\([0-9]+\), position=[0-9]+" | head -1; }
echo "== PLAY TEST"
timeout 60 adb shell am start -W -n $PKG/com.music.bitchord.MainActivity --es amx_shot home >/dev/null; sleep 25
for v in dQw4w9WgXcQ kJQP7kiw5Fk JGwWNGJdvx8 09R8_2nJtjg; do
  timeout 20 adb shell am start -a android.intent.action.VIEW -d "https://music.youtube.com/watch?v=$v" -n $PKG/com.music.bitchord.MainActivity </dev/null >/dev/null 2>&1
  sleep 20; a=$(state); sleep 6; echo "SONG $v | $a | $(state)"
done
kill %1
echo "== CRASH"; grep -E "AndroidRuntime|FATAL|ANR in" full.log | head -60
echo "== LOG"; grep -E "BitChord|ExoPlayer|TaskRunner|OkHttp|PrismDirect|InnerTube|Resolver|PlaybackException|HttpDataSource" full.log | cut -c1-280 | head -250
