# Clima

App Android (Kotlin + Compose) del tiempo para Guayaquil y Durán. Qué hace y cómo está armada: `README.md`.

## Flujo de trabajo: todo cambio terminado se publica (IMPORTANTE)

Cuando se termina lo que Edgar pidió (feature, fix, corrección, chore, lo que sea), **se lanza una release en GitHub
sin preguntar**: así le llega al teléfono por el actualizador de la app. Pedir el cambio ya es pedir la release
(Edgar, 10-dic-2026).

1. Subir `versionCode` y `versionName` en `app/build.gradle.kts`.
2. `JAVA_HOME="/c/Program Files/Java/jdk-22" ./gradlew testDebugUnitTest assembleRelease` (las pruebas deben pasar).
3. Comprobar que la firma es la misma que la de la versión anterior (`apksigner verify --print-certs` contra el
   último APK de `dist/`): con otra llave Android no deja actualizar encima.
4. **Probar el APK de release en el emulador antes de publicar** (AVD `afinador`, sin ventana: `emulator -avd afinador
   -no-window -no-audio -no-boot-anim -no-snapshot -gpu host`, en background con `timeout`): `adb install -r`, permisos
   de ubicación y notificaciones, `adb emu geo fix -79.83 -2.17`, abrir, y mirar capturas de lo que se tocó (pronóstico,
   mapa, tarjeta de lugares, notificación con `dumpsys notification --noredact`). Probar también la primera apertura
   (`adb shell pm clear`). Nunca publicar confiando solo en las pruebas unitarias (Edgar, 10-dic-2026). Al terminar,
   `adb emu kill` y `adb kill-server`.
5. Commit en `master` con el formato `Clima X.Y.Z: qué cambió` y `git push`.
6. Copiar el APK a `dist/Clima-X.Y.Z.apk` y
   `gh release create vX.Y.Z dist/Clima-X.Y.Z.apk --title "Clima X.Y.Z" --notes "qué cambió"`
   (cuenta `edgarguitarist`). El actualizador toma el primer `.apk` del release más reciente.
