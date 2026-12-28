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
# ¿Bajó la pantalla publicada? (solo hay algo que bajar si es distinta a la del APK)
adb root; sleep 5; adb wait-for-device
adb shell 'md5sum /data/data/mx.cuandopago.app/files/pantalla.html; cat /data/data/mx.cuandopago.app/shared_prefs/app.xml' > salida/actualizacion.txt 2>&1
adb shell am force-stop mx.cuandopago.app; adb shell am start -W -n mx.cuandopago.app/mx.misapps.MainActivity; sleep 12
adb exec-out screencap -p > salida/tarjetas-actualizada.png
exit ${mal:-0}
