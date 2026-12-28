#!/bin/bash
# Instala y abre cada app en el emulador; guarda captura y registro en salida/
mkdir -p salida
prueba(){
  adb install -r "$1"
  # Reintenta: en un emulador nuevo se actualizan los servicios de Google y Android cierra las apps que los usan
  for n in 1 2 3 4; do
    adb logcat -c
    adb shell am start -W -n "$2/mx.misapps.MainActivity" > "salida/$3.txt" 2>&1
    sleep 15
    adb exec-out screencap -p > "salida/$3.png"
    adb logcat -d | grep -E "AndroidRuntime|FATAL|Fatal signal|chromium|$2" | tail -80 >> "salida/$3.txt"
    if grep -qE "FATAL EXCEPTION|Fatal signal|Uncaught" "salida/$3.txt"; then break; fi
    if adb shell pidof "$2"; then return; fi
  done
  cat "salida/$3.txt"; mal=1
}
prueba apk/AntojitosMelissa.apk mx.antojitosmelissa.app antojitos
prueba apk/Zilka.apk mx.cuandopago.app tarjetas
prueba apk/MiSalon.apk mx.misalon.app salon
# ¿Bajó la pantalla publicada? (solo hay algo que bajar si es distinta a la del APK)
adb root; sleep 5; adb wait-for-device
adb shell 'md5sum /data/data/mx.cuandopago.app/files/pantalla.html; cat /data/data/mx.cuandopago.app/shared_prefs/app.xml' > salida/actualizacion.txt 2>&1
adb shell am force-stop mx.cuandopago.app; adb shell am start -W -n mx.cuandopago.app/mx.misapps.MainActivity; sleep 12
adb exec-out screencap -p > salida/tarjetas-actualizada.png
exit ${mal:-0}
