# Mis apps

| App | Descargar | Editar |
|---|---|---|
| Antojitos Melissa | [AntojitosMelissa.apk](https://github.com/jp7731815-prog/music-offline/releases/download/antojitos/AntojitosMelissa.apk) | [antojitos/index.html](https://github.com/jp7731815-prog/music-offline/edit/mis-apps/antojitos/index.html) |
| Zilka | [Zilka.apk](https://github.com/jp7731815-prog/music-offline/releases/download/tarjetas/Zilka.apk) | [tarjetas/index.html](https://github.com/jp7731815-prog/music-offline/edit/mis-apps/tarjetas/index.html) |
| Mi Salón | [MiSalon.apk](https://github.com/jp7731815-prog/music-offline/releases/download/salon/MiSalon.apk) | [salon/index.html](https://github.com/jp7731815-prog/music-offline/edit/mis-apps/salon/index.html) |
| Mi Servicio | [MiServicio.apk](https://github.com/jp7731815-prog/music-offline/releases/download/iglesia/MiServicio.apk) | [iglesia/index.html](https://github.com/jp7731815-prog/music-offline/edit/mis-apps/iglesia/index.html) |
| Trivias | [Trivias.apk](https://github.com/jp7731815-prog/music-offline/releases/download/trivias/Trivias.apk) | [trivias/index.html](https://github.com/jp7731815-prog/music-offline/edit/mis-apps/trivias/index.html) |
| Animalitos | [Animalitos.apk](https://github.com/jp7731815-prog/music-offline/releases/download/animalitos/Animalitos.apk) | [animalitos/index.html](https://github.com/jp7731815-prog/music-offline/edit/mis-apps/animalitos/index.html) |
| Juegos de Mesa | [JuegosDeMesa.apk](https://github.com/jp7731815-prog/music-offline/releases/download/juegos/JuegosDeMesa.apk) | [juegos/index.html](https://github.com/jp7731815-prog/music-offline/edit/mis-apps/juegos/index.html) |
| Mi Familia | [MiFamilia.apk](https://github.com/jp7731815-prog/music-offline/releases/download/chat/MiFamilia.apk) | [chat/index.html](https://github.com/jp7731815-prog/music-offline/edit/mis-apps/chat/index.html) |

## La nube de Mi Servicio

Usa Firebase (proyecto `mi-servicio-fad39`, plan gratis). Los datos de conexión que están en `iglesia/index.html` no son contraseñas: lo que protege el rol son las reglas de `firestore.rules`, que se pegan en Firestore > Reglas. Nunca subas aquí una cuenta de servicio ni contraseñas.

## Cómo mandar una actualización

1. Abre el enlace de Editar, haz el cambio y toca **Commit changes**.
2. GitHub revisa que la pantalla abra, compila y prueba los APK en un Android. Si algo falla, no se manda nada.
3. Al abrir la app con internet, los celulares bajan la pantalla nueva. Se ve al cerrar y volver a abrir.

Los datos guardados no se borran. No cambies `comalito1`, `cuandopago1`, `misalon1` ni la dirección `CASA`: con eso se encuentran los datos.

Hay que instalar el APK otra vez solo si cambia la carpeta `android` (icono, nombre o permisos).

`instalacion-directa.jks` es una llave pública, solo para instalar directo. Para Google Play hay que crear otra y guardarla en privado.
