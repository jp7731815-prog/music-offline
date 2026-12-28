#!/bin/bash
# Instala el APK final y revisa que abra; guarda capturas.
mkdir -p salida
adb logcat -c
gradle connectedDebugAndroidTest --stacktrace > salida/prueba.txt 2>&1; R=$?
adb logcat -d -s PRUEBA > salida/logcat-prueba.txt
[ $R -ne 0 ] && adb logcat -d | tail -400 > salida/logcat.txt
adb uninstall mx.musicoffline.app >/dev/null 2>&1
adb logcat -c
adb install apk/MusicOffline.apk > salida/instalar.txt 2>&1 || R=1
adb shell pm grant mx.musicoffline.app android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell svc wifi enable; adb shell svc data enable; adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard; sleep 8
adb shell am start -W -n mx.musicoffline.app/.MainActivity
sleep 25
S=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${S%x*}; H=${S#*x}
cap() { adb exec-out screencap -p > salida/$1.png; }
nav() { adb shell uiautomator dump /sdcard/v.xml >/dev/null 2>&1; adb shell cat /sdcard/v.xml | tr '>' '\n' | grep "$1" | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | tail -1 | tr '[],' '   ' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
tap() { P=$(nav "$1"); echo "toque $1: $P" >> salida/toques.txt; [ -n "$P" ] && adb shell input tap $P; }
cap 1-inicio
tap 'content-desc="Descargar"'; sleep 12
adb shell input tap $((W/3)) $((H*42/100)); sleep 10; cap 2-sonando
tap 'text="Descargas"'; sleep 2; cap 3-descargas
tap 'text="Biblioteca"'; sleep 2; cap 4-biblioteca
tap 'text="Buscar"'; sleep 2; tap 'text="Canción, artista'; sleep 1; adb shell input text guitarra; adb shell input keyevent 66; sleep 15; cap 5-buscar
tap 'content-desc="Siguiente"'; sleep 4
adb shell input tap $((W/3)) $((H*84/100)); sleep 3; cap 6-reproductor
adb shell cmd statusbar expand-notifications; sleep 3; cap 7-notificacion; adb shell cmd statusbar collapse
adb logcat -d -s AndroidRuntime:E > salida/errores.txt
grep -q "mx.musicoffline" salida/errores.txt && R=1
adb shell pidof mx.musicoffline.app > salida/proceso.txt || R=1
exit $R
