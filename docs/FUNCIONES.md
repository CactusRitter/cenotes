# Cenotes: funciones

Inventario de lo que la app YA hace (revisado el 2026-12-22 contra el código). Mirarlo antes de proponer o programar algo; actualizarlo en el mismo commit que añada, cambie o quite una función.
Rutas relativas a `app/src/main/java/com/cenotes/app/`. Lo compartido (Apariencia, Actualizaciones, Diagnóstico, cristal, columna de Ajustes con flechas…): `CeKit/docs/FUNCIONES.md`.

## Editor de notas
- Editor visual por bloques: lo que se escribe se guarda como Markdown. Atajos escritos a mano al empezar la línea (`- `, `[ ] `, `1. `, `#`…) se convierten en formato real (ui/markdown/BlockEditorState.kt)
- Bloques: párrafo, títulos H1-H3, casillas, viñetas, lista numerada, cita, código (varias líneas, con lenguaje), línea separadora, imagen y desplegable (ui/markdown/BlockEditorState.kt)
- Negrita, cursiva, tachado y código en línea; los signos del Markdown se esconden mientras se edita (ui/markdown/MarkdownEditing.kt)
- Barra de formato sobre el teclado: dictar, casilla, sangrar/desangrar, viñetas, numerada, título (H→H1→H2→H3), B, I, S, enlace, imagen, código, cita, desplegable, bloque de código, separador. Se desplaza (ui/NoteEditorScreen.kt)
- Dos barras abajo, nunca a la vez: `ActionPill` (Imagen, Fijar, Etiquetas, Archivar, Compartir) y, con el cursor en el texto, la de formato con ✓ fijo para terminar. En el título con teclado no sale ninguna (ui/NoteEditorScreen.kt)
- Esconder el teclado quita el foco tras 250 ms (por si parpadea al cambiar de línea) y devuelve la barra de acciones (ui/NoteEditorScreen.kt)
- El título es de una línea: Intro pasa al texto. Tocar el hueco bajo el texto sigue escribiendo al final (ui/NoteEditorScreen.kt)
- Menú ⋮ de la nota: Recordarme, Proteger/Dejar de proteger, Color, Historial (solo si la nota ya está guardada), Exportar y Eliminar en rojo, sin preguntar porque va a la papelera (ui/NoteEditorScreen.kt)
- Listas de casillas con subtareas (hasta 4 niveles): marcar el padre marca las hijas y el padre se marca solo al completarse todas (ui/markdown/BlockEditorState.kt)
- Casilla con hijas = desplegable: flecha a la derecha que pliega; plegada muestra las hechas (p. ej. 2/5). El pliegue se guarda como comentario invisible `<!--fold-->` (ui/markdown/Markdown.kt)
- Reordenar casillas arrastrando por el asa; soltar sobre la mitad de una plegada la mete como última hija. Con TalkBack, acciones «Subir» y «Bajar» (ui/NoteEditorScreen.kt)
- Ajustes → Notas → «Marcadas al final» (activado): lo marcado baja al final de su lista y vuelve a subir si se desmarca (ui/markdown/BlockEditorState.kt)
- Bloques desplegables (hasta 3 niveles de profundidad), guardados como `<details>`/`<summary>`; Intro en el título escribe dentro, en una línea vacía sale un nivel (ui/markdown/BlockEditorState.kt)
- Pegar varias líneas las lee como Markdown (listas, casillas, código); en una lista, cada línea es un elemento (ui/markdown/BlockEditorState.kt)
- Backspace al inicio de una línea quita primero el formato (casilla, viñeta…) y luego une con la anterior; una imagen solo se quita desde su menú (ui/markdown/BlockEditorState.kt)
- El editor conserva cómo estaba escrito cada bloque (`mark`, `first`: `+`/`*`, `####`, lenguaje del código, número inicial) para no reescribir la nota al abrirla y cerrarla (ui/markdown/BlockEditorState.kt)
- Copiar de una nota: «Seleccionar todo» del menú de selección abre la nota entera en una hoja de solo lectura, ya marcada, y «Este párrafo» marca solo ese; ⋮ → «Seleccionar texto» abre la misma hoja sin marcar. El botón copia todo o lo elegido, sin marcas de Markdown y con la dirección de los enlaces; lo de una nota protegida va marcado como sensible (ui/SelectText.kt)
- Enlaces: diálogo con texto y dirección (rellena el texto con lo seleccionado); con el cursor sobre un enlace sale una ficha con el dominio y «Abrir» (añade https si falta) (ui/NoteMedia.kt)
- Dictado por voz (reconocimiento de Android) en la línea donde estaba el cursor, con espacio delante si hace falta; avisa si el dispositivo no lo tiene (ui/NoteEditorScreen.kt)
- Imágenes: galería (hasta 10 a la vez) o cámara; se copian a la app reducidas a 2048 px y con la rotación de la foto aplicada (data/ImageStore.kt)
- Imagen: pulsar la abre a pantalla completa (zoom con pellizco hasta 5× y doble toque); menú ⋮ de la imagen: Ver, Hacer pequeña/grande, Copiar el texto de la imagen y Eliminar (ui/NoteMedia.kt)
- Imágenes pequeñas seguidas forman una galería de tres por fila; las grandes ocupan el ancho con altura máxima (ui/NoteEditorScreen.kt)
- Copiar el texto de una imagen: lector ML Kit de Google Play (escritura latina, en el dispositivo, nada sale); el texto va debajo de la imagen. Si el lector aún se descarga, avisa de reintentar (ui/TextFromImage.kt)
- Una foto hecha con la cámara llega a la nota aunque Android cierre Cenotes mientras tanto (ui/NoteEditorScreen.kt)
- Las imágenes sin nota que las use (ni historial ni papelera) se borran al arrancar si tienen más de un día (data/ImageStore.kt)

## Guardado y seguridad de los datos
- Cada apertura es una `EditSession` en `NotesViewModel` (sobrevive al giro y al cambio de ventana). Se guarda 1,5 s después de parar de escribir, al salir de Cenotes (`onStop`) y al cerrar (ui/NotesViewModel.kt)
- `NoteKeeper` escribe solo lo que la sesión cambió respecto a su base, así que no deshace un recordatorio que sonó ni un envío a la papelera hechos mientras estaba abierta (data/NoteKeeper.kt)
- Una nota nueva se reconoce por su `uuid`: se guarda una sola vez aunque se guarde muchas veces o Android cierre la app (data/NoteKeeper.kt)
- Vaciar una nota la manda a la papelera con su texto y «Deshacer»; una nota nueva con 40 caracteres o menos que se vacía se tira sin más (data/NoteKeeper.kt)
- Historial: al cerrar una nota cuyo texto cambió se guarda el texto anterior (una versión por sesión, las 20 últimas); ⋮ → Historial muestra las versiones y «Restaurar» guarda antes lo que había en pantalla (ui/HistoryViews.kt)
- Abrir de nuevo (widget, aviso) la nota que ya está abierta la deja como está; si otra apertura de la misma nota tiene texto sin guardar, se guarda antes (ui/NotesViewModel.kt)
- Nota protegida abierta: al salir de Cenotes se guarda y se cierra, y al volver pide el bloqueo; no se dibuja ni un instante (ui/NoteEditorScreen.kt)
- Base de datos Room v10 con migraciones probadas; cada nota tiene `uuid`, `modifiedAt` y `flagsAt`, y los borrados definitivos se recuerdan para siempre (`deleted_notes`) para que no resuciten desde una copia (data/NotesDatabase.kt)

## Lista de notas
- Cuadrícula escalonada (columnas de al menos 160 dp) o lista de una columna; la tarjeta enseña 8 bloques en cuadrícula y 4 en lista (ui/NotesListScreen.kt)
- Tarjeta: la primera imagen de la nota como portada, título, vista previa (▸/▾ para desplegables, cerrados escondidos), ficha de recordatorio, ficha de lugar, hasta 3 etiquetas y «+N», progreso de casillas (n/m) y «Editada hace…» (ui/NotesListScreen.kt)
- Notas fijadas (estrella) con aspecto propio, siempre primero; notas con color como velo suave sobre la tarjeta (ui/NoteColors.kt)
- Píldora inferior: cuadrícula/lista con resaltado que sigue al dedo (arrastre solo sobre los dos iconos) y la estrella «Fijadas», que es un filtro y no una vista (ui/NotesListScreen.kt)
- Botón redondo de menú (☰) a la izquierda, título de sección centrado, búsqueda a la derecha y botón «+» flotante abajo (a la izquierda si la lista va a la derecha en tableta) (ui/NotesListScreen.kt)
- Búsqueda: la cabecera se convierte en el campo; busca en título y Markdown de las notas de la sección abierta (ui/NotesViewModel.kt)
- Menú lateral (solo con el botón ☰; deslizar desde el borde no lo abre, sí lo cierra): Ajustes, Notas, Recordatorios, Archivo, Protegidas, Papelera y las etiquetas con su color y contador (ui/NotesListScreen.kt)
- Secciones: Notas, Recordatorios (las del próximo aviso primero; las de lugar al final), Archivo, Protegidas, Papelera y cada etiqueta, con su mensaje de vacío (ui/NotesViewModel.kt)
- Una etiqueta enseña también sus notas archivadas (con iconito de archivo) y las cuenta; las protegidas no (ui/NotesViewModel.kt)
- Una nota nueva creada mirando una etiqueta empieza con esa etiqueta (ui/NoteEditorScreen.kt)
- Selección múltiple (pulsación larga, luego toques): barra con número, Fijar, Color, Etiquetas, Archivar y Eliminar; en Papelera, Restaurar y Eliminar para siempre; en Protegidas, Dejar de proteger (ui/NotesListScreen.kt)
- Orden (Ajustes → Notas): última edición, creación, título A–Z o a mano; las fijadas siempre primero (ui/NotesViewModel.kt)
- Orden a mano: pulsación larga y arrastrar la tarjeta (las demás se apartan, la lista se desplaza en los bordes); fijadas y no fijadas se ordenan por separado; con TalkBack, «Subir» y «Bajar» (ui/CardReorder.kt)
- Al abrir una nota y volver, la lista queda en el mismo sitio (también al girar); otra sección, etiqueta, filtro o búsqueda empieza arriba (ui/ListPlace.kt)
- Abrir una nota crece desde su tarjeta (elemento compartido) y al cerrar vuelve a ella; en tableta no hay ese efecto (ui/NoteTransition.kt)
- Deshacer en un aviso de cristal tras archivar, borrar, restaurar o proteger; archivar una nota ya archivada desde una etiqueta no la toca ni la desarchiva al deshacer (ui/NotesViewModel.kt)
- Tarjeta de bienvenida si no hay notas; avisos de actualización arriba de la lista, aviso de «Protegidas abiertas» con botón para bloquear y aviso de la papelera (ui/NotesListScreen.kt)
- Tableta o plegable (≥ 840 dp): lista y nota abierta lado a lado; Ajustes → Apariencia permite poner la lista a la derecha (ui/Panes.kt)

## Etiquetas y colores
- Etiquetas sin límite por nota; crear, renombrar y eliminar (eliminar no borra notas); a una o a varias notas a la vez, con casilla que dice si la tienen todas, algunas o ninguna (ui/Labels.kt)
- Color de etiqueta: 10 colores hechos, hasta 10 propios o automático según el acento; elegir y editar con barras de tono, saturación y brillo (ui/ColorPicker.kt)
- Colores propios: tocar usa el color, mantener pulsado lo edita (desde Ajustes basta tocar); editar uno recolorea las etiquetas que lo usan (ui/ColorPicker.kt)
- Color de nota: «Sin color» o uno de los colores de etiqueta, desde ⋮ o la selección (ui/NoteColors.kt)
- Ajustes → Colores de etiquetas: gestionar los colores propios (ui/SettingsScreen.kt)

## Papelera, archivo y protegidas
- Eliminar manda a la papelera con deshacer; se vacía sola pasados 7 días al abrir la app; restaurar, eliminar para siempre (pregunta antes) y vaciar (ui/NotesViewModel.kt)
- En la papelera tocar una nota la elige en vez de abrirla; la papelera no entra en widgets ni atajos (ui/NotesListScreen.kt)
- Archivo: fuera de la lista y de los widgets, conserva etiquetas; archivar desde el editor cierra la nota con deshacer (ui/NotesViewModel.kt)
- Notas protegidas con la huella, la cara o el bloqueo de pantalla (Android pone la ventana); un desbloqueo abre todas hasta salir de Cenotes o pulsar «Bloquear» (ui/Unlock.kt)
- Protegidas: fuera de lista, búsqueda, etiquetas, recordatorios, widgets y atajos; en la papelera se ven como un candado y no se encuentran por lo que dicen (ui/NotesViewModel.kt)
- Las nuevas creadas dentro de Protegidas nacen protegidas; las que llegan de fuera (compartir, atajo, mosaico, widget) nunca (MainActivity.kt)
- Con protegidas abiertas, «recientes» no enseña la app (en Android 12 o menos, ventana segura); un selector propio (galería, cámara, dictado, compartir) no cuenta como salir, con 5 min de margen (MainActivity.kt)
- Una nota protegida que avisa muestra solo «Nota protegida», sin su texto, también en la pantalla de bloqueo; abrirla desde el aviso lleva a Protegidas hasta desbloquear (notify/Reminders.kt)
- Proteger pide que el dispositivo tenga un bloqueo de pantalla; no cifra el contenido (ui/Unlock.kt)

## Recordatorios
- Fecha y hora con repetición (una vez, cada día, semana o mes); atajos «más tarde hoy» (+3 h), mañana, fin de semana y semana que viene (a las 8:00) o fecha y hora propias (ui/ReminderViews.kt)
- Una hora ya pasada se pone un minuto después de ahora; un mensual del día 31 vuelve al 31 tras febrero (ui/ReminderViews.kt, data/Note.kt)
- Una sola alarma exacta para el aviso más próximo; al sonar salen todos los vencidos y los repetidos pasan al siguiente. Se reprograman al reiniciar, actualizar la app o cambiar hora o zona (notify/Reminders.kt)
- Notificación con «Hecho» y «Dentro de una hora» (solo en los de una vez); tocarla abre la nota (notify/Reminders.kt)
- Sin permiso de notificaciones los avisos esperan sin gastarse; al poner el primero se pide el permiso y, si falta, se avisa; al volver a la app se muestran los pendientes (MainActivity.kt)
- Ficha del recordatorio en la tarjeta (abreviada, con ↻ si se repite) y en la nota (tocarla lo edita); tachada cuando ya pasó (ui/ReminderViews.kt)
- Recordatorio en un lugar: al llegar o al salir, buscando una dirección, «Estoy aquí» o un lugar guardado con nombre (reusar el nombre lo mueve); geovallas de Play Services de 150 m; avisa con la app cerrada (notify/Places.kt)
- Al saltar el aviso de lugar, ese recordatorio se quita (como Keep); se vuelven a registrar al reiniciar, actualizar y volver a la app. Pide ubicación «siempre» solo al poner el primero (notify/Places.kt)

## Compartir, exportar y recibir
- Compartir una nota: título y texto sin signos de Markdown (casillas ☐/☑), con las imágenes si las hay (ui/NoteEditorScreen.kt)
- Recibir de otras apps (Compartir → Cenotes) texto, enlaces o imágenes (hasta 10): crea una nota con el asunto como título; con varias imágenes van pequeñas (LaunchAction.kt, MainActivity.kt)
- Exportar (⋮ → Exportar): PDF A4 con el aspecto de la nota (títulos, negritas, casillas, citas, código, enlaces, imágenes sueltas o en fila, desplegables cerrados incluidos), Markdown con sus imágenes como archivos, o texto plano (ui/Export.kt, ui/PdfExport.kt)
- Lo exportado se ofrece en la hoja de compartir de Android (para guardarlo en Drive o Archivos); solo se conserva la última exportación (ui/Export.kt)

## Accesos
- 2 widgets de inicio, Cenotes (títulos y vista previa) y Cenotes · Títulos: hasta 30 notas (sin archivadas ni protegidas) y cuántas hay, «+» para nota nueva, tocar la cabecera abre la app; el aspecto es el de los widgets de Celander (`com.ce.kit.widget`), con el tema y el acento de Cenotes (widget/NotesWidgets.kt)
- 3 atajos fijos del lanzador (Nueva nota, Nueva lista, Buscar) y hasta 2 dinámicos con las notas fijadas (ExternalViews.kt, res/xml/shortcuts.xml)
- Mosaico de Ajustes rápidos «Nota nueva» (NewNoteTile.kt)
- Los widgets y atajos se actualizan tras cada cambio de notas (ExternalViews.kt)
- Una sola ventana de la app (`singleTask`): widgets, atajos, avisos y compartir reutilizan la abierta (AndroidManifest.xml, MainActivity.kt)

## Ajustes y datos
- Ajustes: Apariencia (kit, más «Lista de notas» izquierda/derecha solo en pantalla ancha), Copia de seguridad, Notas (orden y «Marcadas al final»), Colores de etiquetas, Actualizaciones y Diagnóstico (ui/SettingsScreen.kt)
- Copia .zip en un archivo (manifiesto, `notes.json`, `images/`, `settings.json`): se elige Notas (con o sin imágenes) y Ajustes; al restaurar solo se ofrece lo que lleva el archivo (data/Backup.kt)
- Copia automática (interruptor encima de la copia a mano): una al día si ha cambiado algo, en la carpeta que se elija (Drive…), con notas, imágenes y ajustes; se quedan las de los últimos 7 días; «Copiar ahora» y «Cambiar carpeta». Con notas protegidas pide el bloqueo al encenderla y lo recuerda en la tarjeta. Avisa si la carpeta deja de valer (CenotesApp.kt, ui/SettingsScreen.kt `AutoBackup`, CeKit `AutoBackup`)
- Restaurar mezcla por `uuid`: gana la copia más reciente, no duplica, lo borrado para siempre sigue borrado, las etiquetas se casan por nombre sin mayúsculas, y los colores solo rellenan las etiquetas automáticas (data/Backup.kt)
- Restaurar un archivo con notas deja Ajustes sin marcar; el resumen cuenta añadidas, actualizadas y borradas que siguen así. Acepta cualquier tipo de archivo; uno de otra app dice «no es una copia de Cenotes» (data/Backup.kt)
- Un archivo dañado recupera las notas aunque falten imágenes y avisa; solo lee nombres sencillos y deja 300 MB libres en el dispositivo (data/Backup.kt)
- Con notas protegidas la copia pide el bloqueo del dispositivo y avisa de que el archivo no va cifrado (ui/SettingsScreen.kt)
- Copia de Android (nube o móvil nuevo) solo si va cifrada con el bloqueo (res/xml/data_extraction_rules.xml); los ajustes nunca exportan claves con pinta de secreto (data/SettingsRepository.kt)
- Aviso de versión nueva en GitHub una o dos veces al día, desactivable en Ajustes → Actualizaciones (MainActivity.kt)
- Diagnóstico: registro de actividad, último error y una línea de salud diaria con las cantidades de la app (notas, papelera, versiones, imágenes) (CenotesApp.kt)
- **Otros dispositivos** (Ajustes): las mismas notas en todos y todos escriben. Caja cifrada en el servidor de Ce (`Ce/sync-worker`), la clave solo va en el código QR. Cada dispositivo tiene su carril con todas sus notas y lee los de los demás (share/Share.kt); la mezcla (share/Lane.kt, `Merger`) lleva dos relojes por nota, `updatedAt` para el texto y `flagsAt` para lo demás, y gana el más reciente de cada uno. Si dos textos chocan, el que pierde va al Historial. Una nota borrada deja una marca para siempre; si en otro sitio se escribió después, vuelve. Al unirse, dos notas iguales quedan en una. Pasa 4 s después de escribir, cada 30 s con la app abierta, al salir y cada 30 min cerrada (share/ShareWorker.kt). Los ajustes no se comparten
- Sin la dirección del servidor en `local.properties` (SYNC_URL, SYNC_APP_KEY) la app se compila igual y no ofrece «Otros dispositivos»
- Idiomas: inglés, español y alemán

## Accesibilidad
- TalkBack: interruptores y opciones dicen si están elegidos, tarjetas con «Abrir»/«Seleccionar», la selección lee «N seleccionadas», colores con nombre y «Subir»/«Bajar» en tarjetas y casillas (ui/NotesListScreen.kt)

## Pruebas automáticas
- `./gradlew :app:testDebugUnitTest` (127 pruebas, sin emulador, 1 min). `EditorFuzzTest`: miles de sesiones de edición al azar, siempre las mismas; si falla, el mensaje da la semilla y los pasos. Con cada cambio del editor, subir un momento el número de sesiones a 200.000
- `MigrationTest` usa una copia real del dueño si está en su Drive (nunca se copia al repositorio). `BackupTest`, `NoteDaoTest`, `NoteKeeperTest`, `RemindersTest`, `NotesViewModelTest`, `ExportTest`, `PdfExportTest`, `LaunchActionTest`: lo que dicen sus nombres
- Sin pruebas: las pantallas (Compose), los widgets y el envío de archivos; eso, en el emulador

## Parece un fallo y no lo es
- El menú lateral no se abre deslizando desde el borde: solo con ☰, igual en todas las apps Ce (ui/NotesListScreen.kt)
- En el editor la selección no pasa de un párrafo a otro: cada uno es un campo de texto y Android no selecciona entre campos. Para eso está «Seleccionar texto» (ui/SelectText.kt)
- Con orden «A mano» una pulsación larga no selecciona al soltar: si el dedo se mueve, arrastra y la tarjeta no queda seleccionada (ui/NotesListScreen.kt)
- En la papelera tocar una nota no la abre: la selecciona para restaurarla o borrarla (ui/NotesListScreen.kt)
- Una nota protegida en la lista o la papelera es solo un candado con «Nota protegida» mientras esté bloqueada (ui/NotesListScreen.kt)
- Las notas protegidas no salen en búsqueda, etiquetas, widgets ni atajos, y las nuevas que vienen de fuera nunca nacen protegidas (ui/NotesViewModel.kt, MainActivity.kt)
- Las barras de abajo en la nota nunca están las dos: al escribir en el texto desaparece la de acciones, y en el título con teclado no hay ninguna (ui/NoteEditorScreen.kt)
- Una nota nueva vaciada a las pocas letras no va a la papelera: se descarta (data/NoteKeeper.kt)
- Un recordatorio de lugar desaparece al saltar y uno repetido no ofrece «Dentro de una hora»: es lo mismo que en Keep y a propósito (notify/Places.kt, notify/Reminders.kt)
- Un aviso sin permiso de notificaciones no se pierde: espera y sale al volver a la app (MainActivity.kt)
- Una hora pasada se corrige a «dentro de un minuto» en vez de rechazarse (ui/ReminderViews.kt)
- Una etiqueta muestra notas archivadas, pero la sección Notas no (ui/NotesViewModel.kt)
- Ticar una casilla la baja al final de su lista si «Marcadas al final» está activo (ui/markdown/BlockEditorState.kt)
- Las fotos de una nota borrada o de versiones antiguas siguen en disco hasta que ninguna nota ni versión las usa y tienen más de un día (data/ImageStore.kt)
- El Markdown de una nota puede cambiar un poco al guardarla (espacio, marca) sin que cuente como edición: no crea versión de historial (data/NoteKeeper.kt)
- Las casillas e imágenes escritas dentro de un bloque de código son texto: no cuentan como tareas (ui/markdown/Markdown.kt)
- Con la lista a la derecha en tableta el «+» flotante pasa a la izquierda (ui/NotesListScreen.kt)
- En la barra de selección solo se ve el número (sin la palabra), para que quepan los botones; TalkBack lo lee entero (ui/NotesListScreen.kt)

## No tiene
Escanear documentos, imprimir, Wear OS, enlaces con las otras apps Ce.
Descartado: plantillas, dibujo a mano, notas de voz, menú «/», enlaces entre notas.
- Un recordatorio que ya sonó en un dispositivo sigue apuntado en otro que aún no lo ha dado: suena en cada uno (share/Lane.kt)
- Fotos de más de 19 MB no pasan a los otros dispositivos: queda en el registro de Diagnóstico (share/Share.kt)
