# Traspaso de Cenotes (al día 2026-12-24)

Léelo junto a `CLAUDE.md`; inventario de funciones en `docs/FUNCIONES.md`. El traspaso anterior (hasta 2026-11-22, muy desfasado) está en `docs/archivo/`.

## Estado
- **Sin publicar (24-dic): «Otros dispositivos»**, las mismas notas en todos (`share/`, inventario en `docs/FUNCIONES.md`). Base de datos v10. La dirección y la palabra del servidor están en `local.properties` (fuera de git); se explican en `Ce/sync-worker/README.md`. Publicada: 3.8.0.
- Publicada: **3.1.0** (versionCode 52, release `v3.1.0`, 2026-12-19); antes 3.0.0 y 2.4.5. R8 ya va en las versiones publicadas (2.4.0).
- 3.0.0/3.1.0: copia de seguridad y tarjeta de bienvenida desde **CeKit** (submódulo), orden común de Ajustes, píldora de vista con `SlidingPill`, menú ☰ solo con su botón.
- **Sin publicar** (CHANGELOG): el aviso de actualización decía siempre «Cenotes…»; ahora pone el nombre de la propia app. Publicar solo cuando César o Ce Líder lo digan.
- APKs en `G:\Mi unidad\Ce Apps\Cenotes\` (no borrar ninguno). Firma: `keystore/cenotes-release.jks` (fuera de git).
- Experimento de Drive (sincronización cifrada en `appDataFolder`): sustituido por lo anterior y archivado en la etiqueta `archivo/experimento-drive`; detalle en `docs/EXPERIMENTO-DRIVE.md`.

- Pendientes de pruebas: no hay ninguno vigente (César, 2026-12-19: lo antiguo ya está resuelto). El historial anterior está en docs/archivo/.
## Decisiones de César que siguen valiendo
- Publicar por lotes; fallo grave al momento. Sin compatibilidad hacia atrás, pero nunca perder datos.
- Textos en en/es/de a la vez (alemán con «du»). Responder en español. Logins de Google los hace César.
- Diseño compartido viene de CeKit: avisar a Ce Líder antes de tocar `ui/glass`/Theme.
- Emulador/S26/tableta con turno (`emu-lock.ps1 acquire Cenotes`), siempre `ANDROID_SERIAL`; OPPO no. No cambiar `wm size`/`density` del emulador. Normas en `Ce/CLAUDE.md`.
- Informar a «Ce Líder» (≤6 líneas) al cerrar cada bloque. Migraciones nuevas: añadir a `NotesDatabase.AllMigrations` (las cubre `MigrationTest`).
