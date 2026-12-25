#!/bin/bash
# Lo lanza el workflow «Pantallas» con el emulador ya arrancado. Las capturas salen también en el registro
# (base64 entre «=== SHOT nombre» y «=== END»), para poder verlas sin descargar artifacts.
set -x
./gradlew connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true --stacktrace; rc=$?
set +x
mkdir -p shots
adb pull /sdcard/Android/data/io.github.oluengo.tansu.debug/files/shots/. shots/ || true
adb logcat -d > shots/logcat.txt || true
echo "=== LOGCAT"; grep -E "TansuTest|TansuUpdate|AndroidRuntime|TestRunner|okhttp|tansu" shots/logcat.txt | tail -1500; echo "=== END"
for f in shots/*.png; do
  [ -f "$f" ] || continue
  echo "=== SHOT $(basename "${f%.png}")"; base64 -w 4000 "$f"; echo "=== END"
done
exit $rc
