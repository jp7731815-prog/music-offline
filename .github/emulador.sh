#!/bin/bash
set -e
mkdir -p salida
prueba(){ adb install -r "$1"; adb logcat -c; adb shell am start -W -n "$2/mx.misapps.MainActivity"; sleep 20
  adb exec-out screencap -p > "salida/$3.png"; adb shell pidof "$2"; adb logcat -d | grep -E "FATAL|chromium.*(Error|error)" > "salida/$3.txt" || true
  if grep -qE "FATAL|Uncaught" "salida/$3.txt"; then cat "salida/$3.txt"; exit 1; fi; }
prueba apk/AntojitosMelissa.apk mx.antojitosmelissa.app antojitos
prueba apk/CuandoPago.apk mx.cuandopago.app tarjetas
