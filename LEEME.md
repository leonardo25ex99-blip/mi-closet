# Mi clóset (Android)

App para fotografiar tu ropa, armar conjuntos y guardarlos. Todo se guarda en el teléfono (IndexedDB dentro del WebView); no necesita internet.

- `app/src/main/assets/index.html`: toda la interfaz (prendas, armar, conjuntos).
- `MainActivity.kt`: WebView + cámara (FileProvider) + galería con selección múltiple.

## Obtener el APK

**Opción A – GitHub (sin instalar nada):** sube esta carpeta a un repositorio nuevo. En la pestaña *Actions* se ejecuta "Compilar APK"; al terminar, descarga `MiCloset-apk` en *Artifacts*.

**Opción B – Android Studio:** abre la carpeta, espera el sync de Gradle y usa *Build > Build APK(s)*. Queda en `app/build/outputs/apk/debug/app-debug.apk`.

Instálalo en el teléfono permitiendo "instalar apps de origen desconocido".
