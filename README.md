# Vía Video

Proyecto Android nativo en Java. El APK de prueba se llama `Via-Video.apk`.
Android mínimo 8.0 (API 26). El identificador de aplicación es `app.via.video`.

## Alcance de esta compilación

- Cuatro pestañas e interfaz violeta, con portada, buscador, reproductor, descargas y biblioteca.
- Recibe enlaces pegados o compartidos desde el menú de Android y reconoce YouTube, Facebook, Instagram y TikTok.
- Busca en YouTube mediante YouTube Data API. Se requiere una clave con la API habilitada, que se introduce en Ajustes. La clave se guarda en las preferencias privadas de la instalación.
- Abre videos de YouTube compatibles con el reproductor integrado. Si el video restringe su reproducción integrada, se puede abrir en YouTube. Los enlaces de Facebook, Instagram y TikTok abren la aplicación correspondiente o el navegador.
- Reproduce y descarga enlaces HTTPS directos con extensión multimedia compatible. Usa DownloadManager de Android, una descarga activa por vez y la cola local se avanza mientras la app está visible. Android puede completar la descarga activa en segundo plano. Se puede cancelar o reintentar una descarga. La pausa manual todavía no está implementada.
- Mantiene un historial de videos abiertos y un catálogo local de descargas y enlaces. Los archivos descargados se guardan en la carpeta privada de la aplicación, administrada por Android.
- Contenido audiovisual de YouTube, Facebook, Instagram y TikTok mediante URLs de publicación: no incluye descarga directa de esas fuentes.
- Foto de portada de ejemplo: https://images.unsplash.com/photo-1500530855697-b586d89ba3ee

## Compilar

Instala Java, Android SDK Platform 35, Android SDK Build Tools 35, Bash, zip y un almacén de claves. Ejecuta:

```bash
ANDROID_JAR=/ruta/android.jar BUILD_TOOLS=/ruta/build-tools/35.0.0 SIGNING_KEYSTORE=/ruta/clave.jks ./build.sh
```

El script usa javac o, si se define `ECJ_JAR`, el compilador Eclipse. La compilación de prueba se entrega con una firma de prueba. La clave de firma no se distribuye.

## Instalación y pruebas en el teléfono

Si se usa un cable y ADB en la computadora conectada al teléfono, la carpeta y el APK pueden transferirse y la app instalarse:

```bash
adb devices -l
adb push 'proyecto snaptube' /sdcard/
adb install '/ruta/proyecto snaptube/Via-Video.apk'
adb shell am start -n app.via.video/.MainActivity
```

También se puede copiar el ZIP al teléfono, extraer su carpeta `proyecto snaptube` en el almacenamiento interno y abrir el APK desde el gestor de archivos.

Prueba en el equipo: abre la app, pega una URL HTTPS de un archivo MP4, verifica reproducción, descarga, espera a que finalice y reproduce el archivo desde Biblioteca con el modo avión activado. Para la búsqueda real, configura la clave de YouTube y comprueba un resultado con reproducción integrada permitida. En un equipo de 1 GB de RAM, mide el arranque y revisa que durante descargas y reproducción no haya cierres o reinicios de la app.
