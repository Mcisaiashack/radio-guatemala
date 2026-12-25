# Radio Guatemala

Radio en vivo de las emisoras de Guatemala. Reproduce en segundo plano, con favoritas, búsqueda y control desde la pantalla de bloqueo.

**Creado por Israel Choxom.**

## Instalar
Descarga `RadioGuatemala.apk` del último [Release](../../releases/latest) e instálalo. La app avisa sola cuando hay una versión nueva.

## Publicar una actualización
1. Sube `versionCode` y `versionName` en `app/build.gradle.kts`.
2. `./gradlew assembleRelease`
3. `gh release create vX.Y.Z app/build/outputs/apk/release/app-release.apk#RadioGuatemala.apk --title "vX.Y.Z" --notes "Cambios…"`

Las emisoras salen de [radio-browser.info](https://www.radio-browser.info) (se refrescan en cada arranque); `app/src/main/assets/stations.json` es la copia de respaldo sin conexión.
