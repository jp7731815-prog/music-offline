#!/bin/bash
# Instala y abre cada app en el emulador; guarda captura y registro en salida/
mkdir -p salida
prueba(){
  adb install -r "$1" > "salida/$3.txt" 2>&1
  adb logcat -c
  adb shell am start -W -n "$2/mx.misapps.MainActivity" >> "salida/$3.txt" 2>&1
  sleep 20
  adb exec-out screencap -p > "salida/$3.png"
  adb logcat -d | grep -E "AndroidRuntime|FATAL|chromium|$2" | tail -80 >> "salida/$3.txt"
  if ! adb shell pidof "$2" || grep -qE "FATAL EXCEPTION|Uncaught" "salida/$3.txt"; then cat "salida/$3.txt"; mal=1; fi
}
prueba apk/AntojitosMelissa.apk mx.antojitosmelissa.app antojitos
prueba apk/CuandoPago.apk mx.cuandopago.app tarjetas
exit ${mal:-0}
