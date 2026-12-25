#!/bin/bash
# Lo lanza el workflow «Pantallas» con el emulador ya arrancado. Las capturas salen también en el registro
# (base64 entre «=== SHOT nombre» y «=== END»), para poder verlas sin descargar artifacts.
set -x
./gradlew connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true --stacktrace; rc=$?
set +x
mkdir -p shots
adb pull /sdcard/Android/data/io.github.oluengo.tansu.debug/files/shots/. shots/ || true
adb logcat -d > shots/logcat.txt || true
echo "=== LOGCAT"; grep -E "TansuTest|AndroidRuntime|okhttp|Tansu" shots/logcat.txt | tail -200; echo "=== END"
for f in shots/*.png; do
  [ -f "$f" ] || continue
  convert "$f" -resize 50% -quality 70 "${f%.png}.jpg"
  echo "=== SHOT $(basename "${f%.png}")"; base64 -w 0 "${f%.png}.jpg"; echo; echo "=== END"
done
exit $rc
