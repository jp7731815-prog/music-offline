# Music Offline

Reproductor de música para Android 10 en adelante. Busca música con licencia libre en [Internet Archive](https://archive.org), la reproduce en línea, la descarga y la toca sin internet, con la pantalla apagada y en segundo plano.

**Descargar la app:** [MusicOffline.apk](../../releases/latest/download/MusicOffline.apk)

- Kotlin y Jetpack Compose, Media3 ExoPlayer, MediaSession, Room y WorkManager.
- No pide cuenta ni permiso de almacenamiento.
- Solo muestra audios publicados como Creative Commons o dominio público. La app enseña la licencia de cada canción.

GitHub Actions compila el APK en cada cambio, lo prueba en Android 10 y 14 y, si todo pasa, publica la versión.

`app/instalacion-directa.jks` es una llave pública de instalación directa. Para publicar en Google Play hay que crear otra y guardarla en privado.
