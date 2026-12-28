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
prueba apk/MiServicio.apk mx.miservicio.app iglesia
prueba apk/Trivias.apk mx.trivias.app trivias
prueba apk/Animalitos.apk mx.animalitos.app animalitos
prueba apk/JuegosDeMesa.apk mx.juegosdemesa.app juegos

# ¿Llega un mensaje de Mi Familia con la app cerrada? Se conecta a la copia de Firebase de esta computadora
prueba apk/MiFamilia.apk mx.mifamilia.app chat
adb root; sleep 5; adb wait-for-device
adb shell pm grant mx.mifamilia.app android.permission.POST_NOTIFICATIONS
CONF=$(node .github/chat-aviso.mjs preparar) || mal=1
adb shell am force-stop mx.mifamilia.app
adb shell "am start-foreground-service -n mx.mifamilia.app/mx.misapps.Chat --es conf '$CONF'" > salida/chat-aviso.txt 2>&1
sleep 15; node .github/chat-aviso.mjs mandar "Ya voy para la casa" >> salida/chat-aviso.txt 2>&1; sleep 8
adb shell dumpsys notification --noredact | grep -E "android.(title|text)=" >> salida/chat-aviso.txt
adb logcat -d | grep -E "FATAL|AndroidRuntime|mifamilia|MiFamilia" | tail -40 >> salida/chat-aviso.txt
adb shell cmd statusbar expand-notifications; sleep 3; adb exec-out screencap -p > salida/chat-aviso.png; adb shell cmd statusbar collapse
grep -q "Ya voy para la casa" salida/chat-aviso.txt || mal=1

# ¿Llega el recordatorio de Mi Servicio? Se le deja uno para dentro de 20 segundos y se simula reiniciar el celular
A=mx.miservicio.app
adb root; sleep 5; adb wait-for-device
adb shell pm grant $A android.permission.POST_NOTIFICATIONS
adb shell am force-stop $A
U=$(adb shell stat -c %u /data/data/$A | tr -d '\r')
M=$(( ($(adb shell date +%s | tr -d '\r') + 20) * 1000 ))
printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="lista">[[%s,&quot;Te toca: Alabanza&quot;,&quot;Domingo a las 10&quot;]]</string></map>' "$M" > avisos.xml
adb push avisos.xml /data/data/$A/shared_prefs/avisos.xml; adb shell chown $U:$U /data/data/$A/shared_prefs/avisos.xml; adb shell restorecon /data/data/$A/shared_prefs/avisos.xml
adb shell am broadcast -a android.intent.action.BOOT_COMPLETED --include-stopped-packages -n $A/mx.misapps.Avisos > salida/aviso.txt 2>&1
adb shell dumpsys alarm | grep -m3 "$A" >> salida/aviso.txt
adb shell input keyevent HOME; sleep 100
adb shell dumpsys notification --noredact | grep -E "Te toca: Alabanza" | head -3 >> salida/aviso.txt
adb shell cmd statusbar expand-notifications; sleep 3; adb exec-out screencap -p > salida/aviso.png
grep -q "Te toca: Alabanza" salida/aviso.txt || mal=1
# ¿Se entera Mi Servicio de un cambio del rol con la app cerrada? Se usa un rol de ejemplo publicado en GitHub
adb shell am force-stop $A
printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="conf">{&quot;url&quot;:&quot;https://raw.githubusercontent.com/%s/%s/.github/rol-prueba.json&quot;,&quot;yo&quot;:&quot;juliano&quot;,&quot;dia&quot;:1,&quot;hr&quot;:2,&quot;v&quot;:1,&quot;mios&quot;:[]}</string></map>' "$GITHUB_REPOSITORY" "$GITHUB_SHA" > nube.xml
adb push nube.xml /data/data/$A/shared_prefs/nube.xml; adb shell chown $U:$U /data/data/$A/shared_prefs/nube.xml; adb shell restorecon /data/data/$A/shared_prefs/nube.xml
adb shell am broadcast -a android.intent.action.BOOT_COMPLETED --include-stopped-packages -n $A/mx.misapps.Avisos > salida/nube.txt 2>&1
sleep 5; adb shell cmd jobscheduler run -f $A 7 >> salida/nube.txt 2>&1; sleep 15
adb shell dumpsys notification --noredact | grep -E "servicio nuevo|Alabanza: " | head -4 >> salida/nube.txt
adb shell cat /data/data/$A/shared_prefs/avisos.xml >> salida/nube.txt
adb exec-out screencap -p > salida/nube.png
grep -q "Te toca un servicio nuevo" salida/nube.txt || mal=1
# ¿Bajó la pantalla publicada? (solo hay algo que bajar si es distinta a la del APK)
adb root; sleep 5; adb wait-for-device
adb shell 'md5sum /data/data/mx.cuandopago.app/files/pantalla.html; cat /data/data/mx.cuandopago.app/shared_prefs/app.xml' > salida/actualizacion.txt 2>&1
adb shell am force-stop mx.cuandopago.app; adb shell am start -W -n mx.cuandopago.app/mx.misapps.MainActivity; sleep 12
adb exec-out screencap -p > salida/tarjetas-actualizada.png
exit ${mal:-0}
