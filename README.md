# PanelFlow

[English](#english) | [Español](#espanol)

<a id="english"></a>

A comic reader for Android. Read your CBZ, CBR and PDF files the way you want, page by page or panel by panel.

Vibe-coded with Google AI Studio: I built it by telling AI what I wanted and testing it by reading comics. (Tested on a TCL 70 and a Bigme B7 reader)

[![Buy Me A Coffee](https://img.shields.io/badge/Buy%20Me%20A%20Coffee-FFDD00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/uliesis)

## How to start

1. Open Library and tap the folder icon at the top to link a folder with your comics.
2. The app scans the folder, builds your library, generates the missing covers and groups the comics into virtual series.
3. Tap a comic to open its detail screen, then tap Read.
4. To track a series, go to Tracking, Explore in Comic Vine or MangaUpdates, and import it.

## Features

### Library

Library is your comics on this device, grouped by Publisher - Reading Guide, in reading order, with a “No reading guide” section at the bottom for comics with no information or not linked to a guide. Groups are expanded by default and you can collapse them.

- Read CBZ, CBR (RAR4 and RAR5) and PDF as comics.
- Add folders and build your library from them, with covers and reading progress saved. To rescan the linked folders, pull down to refresh in Library. The folder button at the top also has the folder options.
- Search in Library, in the search bar at the top, by series or by comic. This search only filters your library.
- Automatic virtual series: comics are grouped by series from the file name, without moving or renaming files. Each series shows its cover, count and progress, and you can fix the grouping by hand. In Settings, Library & Series, Reset Series Grouping clears manual assignments, renames and exclusions and returns to automatic detection.
- Fast import and opening, even for large comics of around 500 pages.
- Long press a virtual series to select several series at once. Comics with no series are disabled in this mode and cannot be selected. With several series selected you can mark them as manga or comics, which applies to all the comics in those series, or delete them. When you delete a series, the app asks if you want to delete only the virtual series, which leaves the comics loose, or the series and the comics inside it, which deletes the files from the device and cannot be undone.
- Long press a comic that is not in a series to select several comics at once. In this mode the series are disabled and cannot be selected. With several comics selected you can assign them to a series in one go, or delete them. Search when you assign a comic to a series.
- Long press a comic inside a series to select several comics in that series, as before.
- The bottom menu is Library, Reading, Tracking, Statistics and Settings. There is no Search tab, because search is now in Library, and no Folders tab, because folders are in Library.

![Library](screenshots/library.png)

### Reading

Reading shows the comics you are reading, in “You are reading”. Tap one to continue where you left off.

- Full page reading, with a full page before and after panel mode.
- Book page turn: the page curls like a real book page, with a translucent back.
- Panel by panel mode (Guided View) with automatic panel detection and a manual panel editor saved per comic.
- Page selector: see all pages as thumbnails and jump to any of them, or type the page number you want. In panel by panel, jumping to a page starts at its first panel, with no zoom.
- Set the current page as cover from Settings.
- Sequence numbers are shown by default. In Default Reader Preferences you can turn Show Panel Numbers on or off, to overlay the detected panel boxes and the sequence numbers.
- Comic order LTR and manga order RTL, set per comic, and also per series in Library.
- Volume buttons to change page or panel, double tap and pinch to zoom, and keep screen on by default. In panel by panel with zoom, the first tap on the sides or the first volume press shows the whole panel, the next one changes panel.
- Swipe Gesture in Panel Mode: swipe advances to the next or previous panel. You can change what the swipe does in Default Reader Preferences.
- Theater Dimming for reading at night. In Default Reader Preferences, Theater Scrim Outside Focus dims the surrounding panels during Guided View.
- Auto-Rotate Wide Panels: automatically turn horizontal panels 90° to fill the screen length.
- E-ink mode: black and white, high contrast, no animations, with anti-ghosting flash.
- Old scans: scan improvement per comic, in its Settings: Original, Clean and Old paper presets, plus a contrast slider. It does not change the file and it does not create copies.
- Long press a comic in Reading to select several at once. You can reset them, which removes them from Reading, removes the “reading” state and resets their progress to 0, without deleting their reading statistics history, or mark them as read. While you are in this edit mode, no other action in Reading works, until you choose an action or Cancel.

![Reading](screenshots/reading.png)

![Panel by panel](screenshots/panel-by-panel.png)

![Panel focus](screenshots/panel-focus.png)

### Comic detail

Tap a comic in Library or Reading to open its detail screen.

- The cover is at the top in the middle, and below it a Read button, which opens the comic to read.
- If the comic is linked to Comic Vine or MangaUpdates, the detail screen shows its information: synopsis, title, number, series, publisher, year and date. If it is not linked, it shows only the cover and the file name.
- From the comic options you can change its Reading Mode and Book Type & Panel Order, set its current page as cover, and change its scan improvement.

### Default Reader Preferences

Default Reader Preferences is in Settings. It sets how a comic reads by default, and you can change it per comic later.

- Reading Mode: Full Page or Panel by Panel.
- Book Type and Panel Order: Comic (Left to Right) or Manga (Right to Left).
- Double-Tap Zoom Level: 1.5x, 2x, 2.5x or 3x. It applies only when you double-tap to zoom in.
- Page Turn Animation: Book Page or None. Book Page turns like a real book leaf, None is an instant page change.
- Panel-by-Panel Transition: Animated or Instant. Animated is a smooth camera glide, Instant jumps immediately to the panel.
- Appearance (Material You): System, Light or Dark. System follows the device, Light is bright paper, Dark is low light.
- Show Panel Numbers: overlay detected panel boxes and sequence numbers.
- Theater Scrim Outside Focus: dim surrounding panels during Guided View.
- Auto-Rotate Wide Panels: automatically turn horizontal panels 90° to fill the screen length.
- Swipe Gesture in Panel Mode: swipe advances to next or previous panel.
- E-Ink Mode: high-contrast monochrome interface, instant transitions, and anti-ghosting refresh flash.
- Keep Screen On While Reading: keeps the screen awake during reading sessions, enabled by default.

![Default Reader Preferences](screenshots/default-reader-preferences.png)

### Tracking, collection and reading guides

Tracking, formerly Collection, is where you follow what you want to read and what you are reading, with Comic Vine and MangaUpdates.

- Explore in Comic Vine, with your own API key in Settings, and in MangaUpdates, with no key. To add your Comic Vine key, go to Settings, Comic Vine API key, write it, and tap Save. You can delete it with Delete.
- Import a complete series or issue by issue, with checkboxes and a preview of only the issues you don't have yet. You can mark or unmark all of them, and only the marked ones are imported.
- Create a reading guide when you import, only if you say yes.
- Tracking is the main screen for this, grouped as Publisher → Guide → Issue, collapsed by default, with a filter to show only what you are reading.
- Reading guides are a tree: Publisher → Guide → Steps, collapsed by default, showing only unread steps by default, with a filter for unread / read / all and a button to see the read steps.
- The search bar in Tracking is narrower, and expand and collapse look like in Reading Guides, not like buttons. The read filter is a dropdown: Hide read, Show read, Show all, and Only reading.
- Collection and guides stay in sync both ways: marking a step as read marks its comic as read, and the other way around. When you mark a step and it has no comic, the app creates it and links it, already marked as read.
- Mark a step as reading or stop reading it, with a Reading badge, without changing its read check.
- Tap a step title to open its comic editor, and reorder steps with arrows, drag and drop, or by editing them as text. In text mode, removing a line removes its step and its comic, and adding a line creates its step and its comic.
- A finished guide is hidden by default, with a Read badge.
- Home shows what you are reading, in “You are reading”.

### Linking library and guides

- Link a series or a single issue from your library to a guide, by Comic Vine or MangaUpdates ID, by name and number, or by number only inside the series and guide you chose, with a preview of matched, unmatched and ambiguous issues to fix by hand.
- To link from Library, select a series to choose which guide it links to, or select a single issue to choose which guide and which number it links to.
- To link when you import, the app asks if you want to link it to a series in your library, and tries to match by name and number, and if it does not match by name, by number only.
- Reading is registered automatically only for linked comics: when you start it, when you finish it, and your progress in the comic tracking. If you delete or rename the file, the guide is not deleted, the step stays with “File not found” and an option to link it again.
- A volume with several issues links to the first step, the rest are linked by hand, the app does not guess ranges.

### Reading statistics

Statistics is in the bottom menu.

- A Statistics screen with total finished comics, pages read, time, this month, this year, your streak and the series you read the most.
- Each page is counted only once per comic and per day, even if you go back and read it again.
- Statistics are kept even if you delete a comic, and you can delete them with a confirmation.
- Two simple graphs by month: pages per month and finished comics per month, for the last 6 months.

### Sync between devices with Nearby

Sync your progress and settings to another device without a Google account and without internet, using Bluetooth and WiFi Direct.

- In Settings > Backup, tap Send to another device or Receive from another device. Both phones must be close, with the app open, with Bluetooth and WiFi on. Pick the other device and confirm the 4-digit code on both.
- Send to another device sends all your info only, no comic files: reading progress, settings, edited panels, series, guides, links and reading statistics. It does not send CBZ, CBR or PDF files, covers, or your Comic Vine API key.
- In Library or Reading, select a comic and tap Send to another device to send a single comic, with its synopsis, series info, reading progress and Comic Vine info. The comic file is sent only if it is not already on the other device. If it is already there, only the updates are sent: synopsis, state and reading percentages.
- When you receive a backup, it is merged keeping the most recent progress for each comic. Before importing, the app makes a local backup in case the file is corrupt. After that, link the folders again on that phone, and the backup is matched to the files by name and size, not by path, because the path changes from phone to phone.
- If the connection is lost in the middle, the app tells you and lets you try again, without importing anything half done.

### Language

- The whole app is in English by default, even if the phone is in Spanish.
- In Preferences, at the top, Language / Idioma lets you choose English or Español. It changes the whole app right away, without closing it, and your choice is saved. Comic Vine data stays in English, only the interface changes.

### Updates

- Auto-update for the release version: the app checks GitHub for a new version once a day when you open it, only on WiFi if you turn on Only on WiFi, tells you, and lets you download and install it from the app.
- In Settings, Updates, you can see the real installed version, turn on or off Check for updates automatically, turn on or off Only on WiFi, and tap Check for updates to check manually. The installed version always comes from the app itself, and the latest available version comes from GitHub.

## Support

If you like PanelFlow, [buy me a coffee](https://buymeacoffee.com/uliesis).

---

<a id="espanol"></a>

# PanelFlow

[English](#english) | [Español](#espanol)

Un lector de cómics para Android. Lee tus archivos CBZ, CBR y PDF como tú quieras, página por página o panel por panel.

Hecho con Google AI Studio contándole a la IA lo que quería y probándolo leyendo cómics. (Probado en un TCL 70 y en un lector Bigme B7)

[![Invítame un café](https://img.shields.io/badge/Inv%C3%ADtame%20un%20caf%C3%A9-FFDD00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/uliesis)

## Cómo empezar

1. Abre Library y toca el icono de carpeta de arriba para enlazar una carpeta con tus cómics.
2. La app escanea la carpeta, arma tu biblioteca, genera las portadas que faltan y agrupa los cómics en series virtuales.
3. Toca un cómic para abrir su pantalla de detalle, y luego toca Leer.
4. Para seguir una serie, ve a Tracking, Explora en Comic Vine o MangaUpdates, e impórtala.

## Funciones

### Library

Library son tus cómics en este dispositivo, agrupados por Editorial - Guía de lectura, en orden de lectura, con una sección de “Sin guía de lectura” hasta abajo para los cómics sin información o no linkeados a una guía. Las agrupaciones están expandidas por defecto y se pueden colapsar.

- Lee CBZ, CBR (RAR4 y RAR5) y PDF como cómics.
- Añade carpetas y arma tu biblioteca desde ellas, con portadas y progreso guardados. Para volver a escanear las carpetas linkeadas, jala para actualizar en Library. El botón de carpeta de arriba también tiene las opciones de carpetas.
- Busca en Library, en la barra de búsqueda de arriba, por serie o por cómic. Esta búsqueda solo filtra tu biblioteca.
- Series virtuales automáticas: los cómics se agrupan por serie desde el nombre del archivo, sin mover ni renombrar nada. Cada serie muestra su portada, cuántos tiene y su progreso, y puedes corregir la agrupación a mano. En Ajustes, Library & Series, Reset Series Grouping limpia las asignaciones manuales, los renombres y las exclusiones y vuelve a la detección automática.
- Importación y apertura rápidas, incluso en cómics grandes de unas 500 páginas.
- Deja presionada una serie virtual para seleccionar varias series a la vez. Los cómics sin serie están deshabilitados en este modo y no se pueden seleccionar. Con varias series seleccionadas puedes marcarlas como manga o cómics, lo cual se aplica a todos los cómics de esas series, o eliminarlas. Al eliminar una serie, la app pregunta si quieres eliminar solo la serie virtual, lo cual deja los cómics sueltos, o la serie y los cómics dentro de esta, lo cual borra los archivos del teléfono y no se puede deshacer.
- Deja presionado un cómic que no está dentro de una serie para seleccionar varios cómics a la vez. En este modo las series están deshabilitadas y no se pueden seleccionar. Con varios cómics seleccionados puedes asignarlos a una serie de un jalón, o borrarlos. Busca al asignar un cómic a una serie.
- Deja presionado un cómic dentro de una serie para seleccionar varios cómics en esa serie, como antes.
- El menú de abajo es Library, Reading, Tracking, Statistics y Settings. No hay pestaña de Search, porque la búsqueda ahora está en Library, ni pestaña de Folders, porque las carpetas están en Library.

![Library](screenshots/library.png)

### Reading

Reading muestra los cómics que estás leyendo, en “You are reading”. Toca uno para seguir donde te quedaste.

- Lectura en página completa, con página completa antes y después del modo panel.
- Volteo de página como libro: la hoja se curva como una página de papel real, con el reverso translúcido.
- Modo panel a panel (Guided View) con detección automática de paneles y editor manual de paneles guardado por cómic.
- Selector de páginas: se ven todas en miniatura para ir a la que quieras, o puedes escribir el número de página. En panel a panel, al saltar a una página se empieza en su primer panel, sin zoom.
- Poner la página actual como portada desde Ajustes.
- Los números de secuencia se muestran por defecto. En Preferencias por defecto del lector puedes prender o apagar Show Panel Numbers, para mostrar las cajas de los paneles detectados y los números de secuencia.
- Orden cómic LTR y manga RTL, por cómic, y también por serie en Library.
- Botones de volumen para cambiar de página o de panel, doble toque y pellizco para zoom, y pantalla siempre encendida por defecto. En panel a panel con zoom, el primer toque en los laterales o la primera pulsación de volumen muestra el panel completo, el siguiente cambia de panel.
- Swipe Gesture in Panel Mode: desliza para avanzar al siguiente panel o al anterior. Puedes cambiar lo que hace el deslizamiento en Preferencias por defecto del lector.
- Theater Dimming para leer de noche. En Preferencias por defecto del lector, Theater Scrim Outside Focus oscurece los paneles de alrededor durante Guided View.
- Auto-Rotate Wide Panels: gira automáticamente los paneles horizontales 90° para llenar la pantalla a lo largo.
- Modo tinta electrónica: blanco y negro, alto contraste, sin animaciones, con flash anti-ghosting.
- Escaneos viejos: mejora de escaneo por cómic, en sus Ajustes: presets Original, Limpio y Papel viejo, más un deslizador de contraste. No modifica el archivo ni crea copias.
- Deja presionado un cómic en Reading para seleccionar varios a la vez. Puedes reiniciarlos, lo cual los quita de Reading, quita el estado de “leyendo” y reinicia sus progresos a 0, sin borrar su historial de estadísticas, o marcarlos como leídos. Mientras estás en este modo de edición, ninguna otra acción en Reading funciona, hasta que elijas una acción o Cancelar.

![Reading](screenshots/reading.png)

![Panel by panel](screenshots/panel-by-panel.png)

![Panel focus](screenshots/panel-focus.png)

### Detalle del cómic

Toca un cómic en Library o Reading para abrir su pantalla de detalle.

- La portada está hasta arriba y en medio, y abajo de ella un botón Leer, que abre el cómic para leer.
- Si el cómic está linkeado a Comic Vine o MangaUpdates, la pantalla de detalle muestra su información: sinopsis, título, número, serie, editorial, año y fecha. Si no está linkeado, muestra solo la portada y el nombre del archivo.
- Desde las opciones del cómic puedes cambiar su Reading Mode y su Book Type & Panel Order, poner su página actual como portada, y cambiar su mejora de escaneos.

### Preferencias por defecto del lector

Preferencias por defecto del lector está en Ajustes. Pone cómo se lee un cómic por defecto, y lo puedes cambiar por cómic después.

- Modo de lectura: Full Page o Panel by Panel.
- Tipo de libro y orden de paneles: Comic (de izquierda a derecha) o Manga (de derecha a izquierda).
- Nivel de zoom con doble toque: 1.5x, 2x, 2.5x o 3x. Solo se aplica al hacer doble toque para acercar.
- Animación de cambio de página: Book Page o None. Book Page voltea como una hoja de libro real, None es un cambio de página instantáneo.
- Transición panel a panel: Animated o Instant. Animated es un deslizamiento suave de cámara, Instant salta de inmediato al panel.
- Apariencia (Material You): System, Light o Dark. System sigue el dispositivo, Light es papel brillante, Dark es poca luz.
- Show Panel Numbers: muestra las cajas de los paneles detectados y los números de secuencia.
- Theater Scrim Outside Focus: oscurece los paneles de alrededor durante Guided View.
- Auto-Rotate Wide Panels: gira automáticamente los paneles horizontales 90° para llenar la pantalla a lo largo.
- Swipe Gesture in Panel Mode: desliza para avanzar al siguiente panel o al anterior.
- E-Ink Mode: interfaz monocroma de alto contraste, transiciones instantáneas, y flash de actualización anti-ghosting.
- Keep Screen On While Reading: mantiene la pantalla encendida durante la lectura, prendido por defecto.

![Default Reader Preferences](screenshots/default-reader-preferences.png)

### Tracking, colección y guías de lectura

Tracking, antes Colección, es donde sigues lo que quieres leer y lo que estás leyendo, con Comic Vine y MangaUpdates.

- Explora en Comic Vine, con tu propia API key en Ajustes, y en MangaUpdates, sin clave. Para poner tu clave de Comic Vine, ve a Ajustes, Comic Vine API key, escríbela, y toca Guardar. La puedes borrar con Borrar.
- Importa una serie completa o número por número, con casillas y una vista previa solo de los números que aún no tienes. Puedes marcar o desmarcar todos, y solo se importan los marcados.
- Crea una guía de lectura al importar, solo si tú dices que sí.
- Tracking es la pantalla principal para esto, agrupada como Editorial → Guía → Número, colapsada por defecto, con un filtro para ver solo lo que estás leyendo.
- Las guías de lectura son un árbol: Editorial → Guía → Pasos, colapsado por defecto, mostrando por defecto solo los pasos sin leer, con filtro de sin leer / leídos / todos y un botón para ver los pasos leídos.
- La barra de buscar en Tracking es más angosta, y expandir y colapsar se ven como en las Guías de lectura, no como botones. El filtro de leídos es un dropdown: Ocultar leídos, Ver los leídos, Ver todos, y Solo leyendo.
- La colección y las guías se sincronizan en ambos sentidos: al marcar un paso como leído se marca su cómic como leído, y al revés. Cuando marcas un paso y no tiene cómic, la app lo crea y lo enlaza, ya marcado como leído.
- Marca un paso como leyendo o deja de leerlo, con insignia Leyendo, sin tocar su check de leído.
- Toca el título de un paso para abrir el editor de su cómic, y reordena los pasos con flechas, drag and drop, o editándolos como texto. En modo texto, quitar una línea quita su paso y su cómic, y agregar una línea crea su paso y su cómic.
- Una guía terminada se oculta por defecto, con insignia Leída.
- Inicio muestra lo que estás leyendo, en “Estás leyendo”.

### Linkeo de biblioteca y guías

- Linkea una serie o un solo número de tu biblioteca con una guía, por ID de Comic Vine o MangaUpdates, por nombre y número, o solo por número dentro de la serie y la guía que elegiste, con vista previa de los que matchearon, los que no y los ambiguos para corregir a mano.
- Para linkear desde Library, selecciona una serie para elegir con qué guía se va a linkear, o selecciona un solo número para elegir con qué guía y con qué número se linkeará.
- Para linkear al importar, la app pregunta si quieres linkearlo a una serie de tu biblioteca, y trata de matchear por nombre y número, y si no matcha por nombre, solo por el número.
- El registro de lectura es automático solo para los cómics linkeados: cuando lo empiezas, cuando lo terminas, y tu progreso dentro del seguimiento de cómics. Si borras o renombras el archivo, la guía no se borra, el paso queda con “Archivo no encontrado” y opción de volver a linkearlo.
- Un tomo con varios números se linkea al primer paso, el resto se linkea a mano, la app no adivina rangos.

### Estadísticas de lectura

Statistics está en el menú de abajo.

- Una pantalla de Estadísticas con el total de cómics terminados, las páginas leídas, el tiempo, este mes, este año, tu racha y la serie que más lees.
- Cada página se cuenta una sola vez por cómic y por día, aunque retrocedas y la vuelvas a leer.
- Las estadísticas se quedan aunque borres un cómic, y se pueden borrar con confirmación.
- Dos gráficas sencillas por mes: páginas por mes y cómics terminados por mes, de los últimos 6 meses.

### Sincronización entre dispositivos con Nearby

Sincroniza tu progreso y tus ajustes a otro dispositivo sin cuenta de Google y sin internet, usando Bluetooth y WiFi Direct.

- En Ajustes > Respaldo, toca Enviar a otro dispositivo o Recibir de otro dispositivo. Los dos teléfonos deben estar cerca, con la app abierta, con Bluetooth y WiFi prendidos. Elige el otro dispositivo y confirma el código de 4 dígitos en los dos.
- Enviar a otro dispositivo envía solo tu información, sin archivos de cómics: progreso de lectura, ajustes, paneles editados, series, guías, links y estadísticas de lectura. No envía archivos CBZ, CBR ni PDF, ni portadas, ni tu API key de Comic Vine.
- En Library o Reading, selecciona un cómic y toca Enviar a otro dispositivo para enviar un solo cómic, con su sinopsis, la información de la serie, el progreso de lectura y la información de Comic Vine. El archivo del cómic solo se envía si no está ya en el otro dispositivo. Si ya está ahí, solo se envían las actualizaciones: sinopsis, estado y porcentajes de lectura.
- Al recibir un respaldo, se fusiona quedándose con el progreso más reciente de cada cómic. Antes de importar, la app hace una copia local por si el archivo viene corrupto. Después, vuelve a enlazar las carpetas en ese teléfono, y el respaldo se empareja con los archivos por nombre y tamaño, no por la ruta, porque la ruta cambia de teléfono a teléfono.
- Si se pierde la conexión a la mitad, la app avisa y permite intentarlo de nuevo, sin importar nada a medias.

### Idioma

- Toda la app está en inglés por defecto, aunque el teléfono esté en español.
- En Preferencias, arriba, Language / Idioma te deja elegir English o Español. Cambia toda la app al momento, sin cerrar la app, y tu elección se guarda. Los datos de Comic Vine quedan en inglés, solo cambia la interfaz.

### Actualizaciones

- Auto-actualización para la versión release: la app revisa en GitHub si hay una versión nueva una vez al día al abrirla, solo con WiFi si prendes Solo con WiFi, te avisa, y te deja descargarla e instalarla desde la app.
- En Ajustes, Actualizaciones, puedes ver la versión real instalada, prender o apagar Buscar actualizaciones automáticamente, prender o apagar Solo con WiFi, y tocar Buscar actualizaciones para revisar a mano. La versión instalada siempre sale de la app misma, y la última versión disponible sale de GitHub.

## Apoyo

Si te gusta PanelFlow, [invítame un café](https://buymeacoffee.com/uliesis).
