#!/bin/bash
# Lo lanza el workflow «Pantallas» con el emulador ya arrancado.
set -x
./gradlew connectedDebugAndroidTest --stacktrace; rc=$?
mkdir -p shots
adb pull /sdcard/Android/data/io.github.oluengo.tansu.debug/files/shots shots/ || true
adb logcat -d > shots/logcat.txt || true
exit $rc
