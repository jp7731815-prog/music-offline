#!/bin/bash
# Abre cada pantalla en Chrome y confirma que arranca sin errores.
for a in antojitos tarjetas salon iglesia trivias animalitos juegos chat; do
  timeout 60 google-chrome --headless=new --no-sandbox --disable-gpu --virtual-time-budget=4000 --dump-dom "file://$PWD/$a/index.html" > "/tmp/$a.html" 2>/dev/null
  if ! grep -q 'data-listo="1"' "/tmp/$a.html"; then echo "::error::$a/index.html tiene un error y no se va a mandar a los celulares."; exit 1; fi
  echo "$a bien"
done
