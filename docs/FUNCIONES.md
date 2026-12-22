# Cenotes: funciones

Inventario de lo que la app YA hace (2026-11-27). Mirarlo antes de proponer o programar algo; actualizarlo en el mismo commit que añada, cambie o quite una función. Sacado del código y los changelogs, sin probar en dispositivo.
Rutas relativas a `app/src/main/java/com/cenotes/app/`. Lo compartido: `CeKit/docs/FUNCIONES.md`.

## Notas
- Markdown con editor visual: casillas, subtareas, desplegables, enlaces, imágenes, código (ui/markdown/, ui/NoteEditorScreen.kt)
- Guardado: cada apertura es una `EditSession` en `NotesViewModel` (sobrevive al giro); se guarda 1,5 s después de parar, en `onStop` y al cerrar. `data/NoteKeeper.kt` escribe solo lo que la sesión cambió respecto a su base, una versión del historial por sesión, y una nota vaciada va a la papelera con su texto. Una nota nueva se reconoce por su `uuid` (nunca se duplica). Pruebas: `NoteKeeperTest`, `BlockEditorStateTest`
- El editor conserva cómo estaba escrito cada bloque (`EditorBlock.mark` y `first`) y pega varias líneas como Markdown (`pasteLines`)
- Dos barras abajo en la nota, nunca a la vez: `ActionPill` de CeKit (Imagen, Fijar, Etiquetas, Archivar, Compartir) y, con el cursor en el texto, `FormatToolbar` sobre el teclado con ✓ fijo para terminar. Esconder el teclado quita el foco (espera 250 ms por si parpadea al cambiar de línea); en el título con teclado no hay barra (ui/NoteEditorScreen.kt)
- Color por nota, etiquetas, reordenar tarjetas, historial, archivo, papelera de 7 días con deshacer
- Notas protegidas con huella, ocultas en búsqueda y widgets (ui/Unlock.kt)
- Búsqueda; dictado por voz; texto de una imagen con ML Kit (ui/TextFromImage.kt); imágenes (data/ImageStore.kt)
- Exportar PDF (con el aspecto de la nota, ui/PdfExport.kt), Markdown o texto (ui/Export.kt); compartir; recibir texto o imágenes como nota nueva (LaunchAction.kt)

## Recordatorios
- Fecha, hora y repetición con alarma exacta (notify/Reminders.kt); por lugar, al llegar o salir (notify/Places.kt sobre `places` de CeKit)
- Posponer y acciones desde la notificación

## Accesos
- 2 widgets (widget/NotesWidgets.kt), 3 atajos, tile «Nota nueva» (NewNoteTile.kt)

## Ajustes y datos
- Apariencia (kit) y colores de etiquetas; copia .zip manual (data/Backup.kt), que con notas protegidas pide el bloqueo del móvil y avisa de que no va cifrada; copia de Android solo si va cifrada (res/xml/data_extraction_rules.xml); Diagnóstico y actualizaciones (kit)
- Sin cuentas ni sincronización: el dispositivo es el original

## Pruebas automáticas
- `./gradlew :app:testDebugUnitTest` (105, sin emulador, 1 min). `EditorFuzzTest`: miles de sesiones de edición al azar, siempre las mismas; si falla, el mensaje da la semilla y los pasos. Con cada cambio del editor, subir un momento el número de sesiones a 200.000
- `MigrationTest` usa la copia real de César si está en Drive (nunca se copia al repositorio). `BackupTest`, `NoteDaoTest`, `NoteKeeperTest`, `RemindersTest`, `NotesViewModelTest`, `ExportTest`, `LaunchActionTest`: lo que dicen sus nombres
- Sin pruebas: las pantallas (Compose), los widgets, el PDF y el envío de archivos; eso, en el emulador

## No tiene
Copia automática, escanear documentos, imprimir, Wear OS, enlaces con las otras apps Ce.
Descartado: plantillas, dibujo a mano, notas de voz, menú «/», enlaces entre notas.
