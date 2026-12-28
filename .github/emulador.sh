#!/bin/bash
# Instala y abre cada app en el emulador; guarda captura y registro en salida/
mkdir -p salida
prueba(){
  adb install -r "$1" > "salida/$3.txt" 2>&1
  adb logcat -c
  adb shell am start -W -n "$2/mx.misapps.MainActivity" >> "salida/$3.txt" 2>&1
  sleep 20
  adb exec-out screencap -p > "salida/$3.png"
  adb logcat -d > "salida/$3-completo.txt"
  adb logcat -d | grep -E "AndroidRuntime|FATAL|chromium|$2" | tail -80 >> "salida/$3.txt"
  if ! adb shell pidof "$2" || grep -qE "FATAL EXCEPTION|Uncaught" "salida/$3.txt"; then cat "salida/$3.txt"; mal=1; fi
}
prueba apk/AntojitosMelissa.apk mx.antojitosmelissa.app antojitos
prueba apk/CuandoPago.apk mx.cuandopago.app tarjetas
# Dejarla abierta y reabrirla para ver si se cierra sola
for n in 1 2 3; do for p in mx.antojitosmelissa.app mx.cuandopago.app; do
  adb logcat -c; adb shell am force-stop $p; adb shell am start -W -n $p/mx.misapps.MainActivity >/dev/null; sleep 20
  echo "$n $p pid=$(adb shell pidof $p)" >> salida/repeticiones.txt
  adb logcat -d | grep -E "died|Killing|Fatal signal|FATAL|installPackage|webview" | cut -c1-250 >> salida/repeticiones.txt
done; done
# ¿Bajó la pantalla publicada? (solo hay algo que bajar si es distinta a la del APK)
adb root; sleep 5; adb wait-for-device
adb shell 'md5sum /data/data/mx.cuandopago.app/files/pantalla.html; cat /data/data/mx.cuandopago.app/shared_prefs/app.xml' > salida/actualizacion.txt 2>&1
adb shell am force-stop mx.cuandopago.app; adb shell am start -W -n mx.cuandopago.app/mx.misapps.MainActivity; sleep 12
adb exec-out screencap -p > salida/tarjetas-actualizada.png
exit ${mal:-0}
