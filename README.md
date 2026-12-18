# PanelFlow

[English](#english) | [Español](#espanol)

<a id="english"></a>

A comic reader for Android. Read your CBZ, CBR and PDF files the way you want: full page, panel by panel, bubble zoom or vertical scroll.

Vibe-coded with Google AI Studio: I built it by telling AI what I wanted and testing it by reading comics. (Tested on a TCL 70 and a Bigme B7 reader)

[![Buy Me A Coffee](https://img.shields.io/badge/Buy%20Me%20A%20Coffee-FFDD00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/uliesis)

## How to start

1. Open Library and tap the folder icon at the top to link a folder with your comics.
2. The app scans the folder, builds your library, generates the missing covers and groups the comics into virtual series.
3. Tap a comic to open its detail screen, then tap Read.
4. To track a series, go to Tracking, Explore in Comic Vine or MangaUpdates, and import it.

## Features

### Library

Library is your comics on this device, grouped by Publisher - Reading Guide, in reading order, with an “Unassigned” / “No reading guide” section at the bottom for comics with no information or not linked to a guide. Groups are expanded by default and you can collapse them, and you can switch between Grid view and List view.

- Read CBZ, CBR (RAR4 and RAR5) and PDF as comics.
- Add folders and build your library from them, with covers and reading progress saved. To rescan the linked folders, pull down to refresh in Library. The folder button at the top also has the folder options.
- Search in Library, in the search bar at the top, by series or by comic. This search only filters your library.
- Automatic virtual series: comics are grouped by series from the file name, without moving or renaming files. Each series shows its cover, count and progress, and you can fix the grouping by hand. In Settings, Library & Series, Reset Series Grouping clears manual assignments, renames and exclusions and returns to automatic detection.
- Fast import and opening, even for large comics of around 500 pages.
- Long press a virtual series to select several series at once. Comics with no series are disabled in this mode and cannot be selected. With several series selected you can assign their type (Comic, Manga or Webtoon), which applies to all the comics in those series, or delete them. When you delete a series, the app asks if you want to delete only the virtual series, which leaves the comics loose, or the series and the comics inside it, which deletes the files from the device and cannot be undone.
- Long press a comic that is not in a series to select several comics at once. In this mode the series are disabled and cannot be selected. With several comics selected you can assign them to a series in one go (with search), link them to a reading guide (existing or new), search info on Comic Vine or MangaUpdates, assign their type (Comic, Manga or Webtoon), or delete them.
- Long press a comic inside a series to select several comics in that series, as before.
- Home screen widget (4x2): “Reading in progress” widget that shows your current comic and up to two recent ongoing reads, with cover, progress percentage and current page.
- The bottom menu is Library, Reading, Tracking, Statistics and Settings.

![Library](screenshots/library.png)

### OPDS Servers

Connect to your own OPDS servers (such as Kavita or Komga) to browse catalogs and download comics directly to your device.

- Add servers with name, OPDS catalog URL, and optional username and password, with a Test connection button before saving.
- Browse your server catalogs and download CBZ, CBR or PDF comics straight into a local folder you choose once.
- Downloaded comics are added to your library and can be opened right away.

### Reading

Reading shows the comics you are reading, in “You are reading”. Tap one to continue where you left off.

- Four reading modes: Full Page, Panel by Panel (Guided View), Bubble Zoom and Vertical Scroll.
- Bubble Zoom: automatically detects speech bubbles on-device and pops each bubble out enlarged over the stationary page, following your panel reading order. Double-tap a bubble from the full page to zoom straight into it, and double-tap anywhere on the screen to close it.
- Quick guided toggle in the reader top bar: turn on the bubble button so switching from Full Page alternates with Bubble Zoom, or leave it off to alternate with Panel by Panel.
- Panel by panel mode (Guided View) with automatic panel detection and a manual panel editor saved per comic.
- Bubble editor: edit detected speech bubbles manually using the same pencil icon, depending on the active reading mode.
- Loading indicators: shows real-time loading status during bubble/panel analysis and page transitions.
- Page bookmarks / Dog-earing: tap the top-right corner of a page (or top-left on the left page in 2-page landscape view, or independently in vertical scroll) to fold the corner and bookmark the page. Tap again to unfold and remove the bookmark.
- Page selector: opens with the current page focused in the foreground for fast navigation. Displays all pages as thumbnails including bookmark indicators; tapping any bookmark jumps straight to that page.
- Vertical Scroll mode and Webtoon book type for continuous vertical reading.
- Page turn animations: Book Page (default, curls like a real book leaf with a translucent back), Curved Page (flexible arched slide and curved flip), or None.
- 2-page view in landscape: automatically shows side-by-side spreads when holding your device horizontally, with an option to always show pages in pairs.
- Full page fit modes: Fit page, Fit width (with vertical scrolling) and Fit height (with horizontal scrolling).
- End-of-comic card: when you finish a comic, a card shows the next issue from your reading guide or series (if it is in your library) so you can jump right into it.
- Set the current page as cover from Settings.
- Comic order LTR, manga order RTL, and Webtoon, set per comic and per series in Library.
- Volume buttons to change page, panel or bubble, double tap and pinch to zoom, and keep screen on by default. In panel by panel with zoom, the first tap on the sides or the first volume press shows the whole panel, the next one changes panel.
- Swipe Gesture in Panel Mode: swipe advances to the next or previous panel, changes page, or pans freely. You can change what the swipe does in Default Reader Preferences.
- Theater Dimming for reading at night. In Default Reader Preferences, Theater Scrim Outside Focus dims the surrounding panels during Guided View.
- Auto-Rotate Wide Panels: automatically turn horizontal panels 90° to fill the screen length.
- E-ink mode: black and white, high contrast, no animations, with anti-ghosting flash.
- Old scans: scan improvement per comic, in its Settings: Original, Clean and Old paper presets, plus a contrast slider. It does not change the file and it does not create copies.
- Long press a comic in Reading to select several at once. You can reset them, which removes them from Reading, removes the “reading” state and resets their progress to 0, without deleting their reading statistics history, or mark them as read.

![Reading](screenshots/reading.png)

![Panel by panel](screenshots/panel-by-panel.png)

![Panel focus](screenshots/panel-focus.png)

### Offline Page Translation

Translate comic pages directly inside the reader, 100% offline using on-device ML Kit OCR and translation models.

- Supports Spanish, English, Japanese, Korean, Chinese, French, Portuguese, italiano, German and Russian.
- Auto-detects the source language or lets you choose it manually. Downloads a ~30 MB offline pack once per language pair; after that, no internet is needed.
- Draws the translated text right over the speech bubbles, with a quick button to switch between Original and Translation, and a Stop translating button to turn translation off.
- Auto-translate on page turn: translates each new page automatically as you read.
- Custom idioms & preloaded glossaries: includes ~100 preloaded comic idioms, plus options to save your own phrases and translations per language pair.

### Comic detail

Tap a comic in Library or Reading to open its detail screen.

- The cover is at the top in the middle, and below it a Read button, which opens the comic to read.
- Rate any comic from 1 to 5 stars directly from its detail screen.
- Unified catalog identification & search: link or re-identify metadata and covers from Comic Vine or MangaUpdates with source badges and re-identify buttons.
- Bookmarks section: lists all page bookmarks as small thumbnails with centered page numbers below (hidden if no bookmarks exist).
- From the comic options you can change its Reading Mode and Book Type & Panel Order, set its current page as cover, and change its scan improvement.

### Default Reader Preferences

Default Reader Preferences is in Settings. It sets how a comic reads by default, and you can change it per comic later.

- Reading Mode: Full Page, Panel by Panel, Bubble Zoom or Vertical Scroll.
- Book Type and Panel Order: Comic (Left to Right), Manga (Right to Left) or Webtoon.
- Double-Tap Zoom Level: 1.5x, 2x, 2.5x or 3x. Applies when you double-tap to zoom in and when enlarging bubbles in Bubble Zoom.
- Page Turn Animation: Book Page (default), Curved Page or None.
- Panel-by-Panel Transition: Animated or Instant. Animated is a smooth camera glide, Instant jumps immediately to the panel.
- 2-page view in landscape / Always show in pairs.
- Appearance (Material You): System, Light or Dark. System follows the device, Light is bright paper, Dark is low light.
- Show Panel Numbers: overlay detected panel boxes and sequence numbers.
- Theater Scrim Outside Focus: dim surrounding panels during Guided View.
- Auto-Rotate Wide Panels: automatically turn horizontal panels 90° to fill the screen length.
- Swipe Gesture in Panel Mode: change panel, change page, or drag to pan.
- E-Ink Mode: high-contrast monochrome interface, instant transitions, and anti-ghosting refresh flash.
- Keep Screen On While Reading: keeps the screen awake during reading sessions, enabled by default.

![Default Reader Preferences](screenshots/default-reader-preferences.png)

### Tracking, collection and reading guides

Tracking, formerly Collection, is where you follow what you want to read and what you are reading, with Comic Vine and MangaUpdates.

- Overall progress summary cards in Tracking and Reading Guides showing percentage read and completed issues/steps.
- Explore in Comic Vine (with your own API key) and MangaUpdates (no key required).
- Unified catalog search & smart MangaUpdates import: apply series & cover directly to local files without phantom chapter rows, or pick from chapter lists (`1..N`).
- Streamlined Explore Import Wizard: auto-detected local series matches, inline local series filter, 1-tap skip, and Back navigation between steps with filterable preview dialogs.
- Import a complete series or issue by issue, with checkboxes and a preview of only the issues you don't have yet.
- When importing, choose whether to create a new reading guide, add the issues to an existing reading guide, or import comic info only.
- Rename reading guides and publishers directly, and expand or collapse all groups at once.
- Tracking is the main screen for this, grouped as Publisher → Guide → Issue, collapsed by default, with a filter dropdown: Hide read, Show read, Show all, and Only reading.
- Reading guides are a tree: Publisher → Guide → Steps, collapsed by default, showing only unread steps by default, with a filter for unread / read / all.
- Collection and guides stay in sync both ways: marking a step as read marks its comic as read, and the other way around. When you mark a step and it has no comic, the app creates it and links it, already marked as read.
- Mark a step as reading or stop reading it, with a Reading badge, without changing its read check.
- Tap a step title to open its comic editor, and reorder steps with arrows, drag and drop, or by editing them as text. In text mode, removing a line removes its step and its comic, and adding a line creates its step and its comic.
- A finished guide is hidden by default, with a Read badge.
- Home shows what you are reading, in “You are reading”.

### Linking library and guides

- Link a series or a single issue from your library to a guide, by Comic Vine or MangaUpdates ID, by name and number, or by number only inside the series and guide you chose, with a preview of matched, unmatched and ambiguous issues to fix by hand.
- To link from Library, select a series or multiple comics to add them to an existing guide or create a new one, or select a single issue to choose which guide and which number it links to (with multi-select catalog identification support).
- To link when you import, the app asks if you want to link it to a series in your library, and tries to match by name and number, and if it does not match by name, by number only.
- Reading is registered automatically only for linked comics: when you start it, when you finish it, and your progress in the comic tracking. If you delete or rename the file, the guide is not deleted, the step stays with “File not found” and an option to link it again.
- A volume with several issues links to the first step, the rest are linked by hand, the app does not guess ranges.

### Reading statistics

Statistics is in the bottom menu, featuring a top settings button for quick access.

- Four views: Day (today + last 7 days chart), Week (Mon–Sun + last 4 weeks chart and comparison against last week), Month (totals, streak, top series and 6-month charts), and Ratings (your average rating, last rated comics, and average by publisher).
- Reading History: displays the last 5 read comics with quick access.
- My Goals: set daily pages, daily minutes and finished comics per month goals and track your progress.
- Achievements: unlock reading achievements such as First comic, 7-day streak, 100 pages, Marathon (50 pages in one day), Night reader (after 22:00) and Explorer (3 series).
- Monthly and Yearly Recaps (“Your month in PanelFlow” and “Your year in PanelFlow”): swipeable recap cards with your finished comics, pages, minutes, most read series, best month/day, longest streak and achievements, with a Share button.
- Each page is counted only once per comic and per day, even if you go back and read it again.
- Statistics are kept even if you delete a comic, and you can delete them with a confirmation.

### Sync between devices with Nearby

Sync your progress and settings to another device without a Google account and without internet, using Bluetooth and WiFi Direct.

- In Settings > Backup, tap Send to another device or Receive from another device. Both phones must be close, with the app open, with Bluetooth and WiFi on. Pick the other device and confirm the 4-digit code on both.
- Send to another device sends all your info only, no comic files: reading progress, settings, edited panels, series, guides, links and reading statistics. It does not send CBZ, CBR or PDF files, covers, or your Comic Vine API key.
- In Library or Reading, select a comic and tap Send to another device to send a single comic, with its synopsis, series info, reading progress and Comic Vine info. The comic file is sent only if it is not already on the other device. If it is already there, only the updates are sent: synopsis, state and reading percentages.
- When you receive a backup, it is merged keeping the most recent progress for each comic. Before importing, the app makes a local backup in case the file is corrupt. Afterward, link the folders again on that phone, and the backup is matched to the files by name and size, not by path, because the path changes from phone to phone.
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

Un lector de cómics para Android. Lee tus archivos CBZ, CBR y PDF como tú quieras: página completa, panel por panel, Bubble Zoom o scroll vertical.

Hecho con Google AI Studio contándole a la IA lo que quería y probándolo leyendo cómics. (Probado en un TCL 70 y en un lector Bigme B7)

[![Invítame un café](https://img.shields.io/badge/Inv%C3%ADtame%20un%20caf%C3%A9-FFDD00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/uliesis)

## Cómo empezar

1. Abre Library y toca el icono de carpeta de arriba para enlazar una carpeta con tus cómics.
2. La app escanea la carpeta, arma tu biblioteca, genera las portadas que faltan y agrupa los cómics en series virtuales.
3. Toca un cómic para abrir su pantalla de detalle, y luego toca Leer.
4. Para seguir una serie, ve a Tracking, Explora en Comic Vine o MangaUpdates, e impórtala.

## Funciones

### Library

Library son tus cómics en este dispositivo, agrupados por Editorial - Guía de lectura, en orden de lectura, con una sección de “Sin asignar” / “Sin guía de lectura” hasta abajo para los cómics sin información o no linkeados a una guía. Las agrupaciones están expandidas por defecto, se pueden colapsar y puedes alternar entre vista de cuadrícula y vista de lista.

- Lee CBZ, CBR (RAR4 y RAR5) y PDF como cómics.
- Añade carpetas y arma tu biblioteca desde ellas, con portadas y progreso guardados. Para volver a escanear las carpetas linkeadas, jala para actualizar en Library. El botón de carpeta de arriba también tiene las opciones de carpetas.
- Busca en Library, en la barra de búsqueda de arriba, por serie o por cómic. Esta búsqueda solo filtra tu biblioteca.
- Series virtuales automáticas: los cómics se agrupan por serie desde el nombre del archivo, sin mover ni renombrar nada. Cada serie muestra su portada, cuántos tiene y su progreso, y puedes corregir la agrupación a mano. En Ajustes, Library & Series, Reset Series Grouping limpia las asignaciones manuales, los renombres y las exclusiones y vuelve a la detección automática.
- Importación y apertura rápidas, incluso en cómics grandes de unas 500 páginas.
- Deja presionada una serie virtual para seleccionar varias series a la vez. Los cómics sin serie están deshabilitados en este modo y no se pueden seleccionar. Con varias series seleccionadas puedes asignarles tipo (Cómic, Manga o Webtoon), lo cual se aplica a todos los cómics de esas series, o eliminarlas. Al eliminar una serie, la app pregunta si quieres eliminar solo la serie virtual, lo cual deja los cómics sueltos, o la serie y los cómics dentro de esta, lo cual borra los archivos del teléfono y no se puede deshacer.
- Deja presionado un cómic que no está dentro de una serie para seleccionar varios cómics a la vez. En este modo las series están deshabilitadas y no se pueden seleccionar. Con varios cómics seleccionados puedes asignarlos a una serie de un jalón (con búsqueda), linkearlos a una guía de lectura (existente o nueva), buscar su información en Comic Vine o MangaUpdates, asignarles tipo (Cómic, Manga o Webtoon) o borrarlos.
- Deja presionado un cómic dentro de una serie para seleccionar varios cómics en esa serie, como antes.
- Widget de pantalla de inicio (4x2): “Lecturas en curso”, que muestra el cómic que estás leyendo y hasta dos lecturas recientes, con portada, porcentaje y página actual.
- El menú de abajo es Library, Reading, Tracking, Statistics y Settings.

![Library](screenshots/library.png)

### Servidores OPDS

Conéctate a tus propios servidores OPDS (como Kavita o Komga) para explorar catálogos y descargar cómics directamente a tu dispositivo.

- Añade servidores con nombre, URL del catálogo OPDS y usuario/contraseña opcionales, con botón para probar la conexión antes de guardar.
- Explora los catálogos de tu servidor y descarga archivos CBZ, CBR o PDF directamente a una carpeta local que eliges una sola vez.
- Los cómics descargados se agregan a tu biblioteca y se pueden abrir al momento.

### Reading

Reading muestra los cómics que estás leyendo, en “Estás leyendo”. Toca uno para seguir donde te quedaste.

- Cuatro modos de lectura: Página completa, Panel por panel (Guided View), Bubble Zoom y Scroll vertical.
- Bubble Zoom: detecta automáticamente los globos de diálogo en el dispositivo y los amplía sobre la página fija siguiendo el orden de tus paneles. Puedes dar doble toque directo sobre una burbuja desde la página completa para ampliarla, y doble toque en cualquier parte de la pantalla para cerrarla.
- Botón rápido en la barra superior del lector: activa el icono de burbuja para que al alternar desde página completa pase a Bubble Zoom, o déjalo desactivado para alternar con Panel por panel.
- Modo panel a panel (Guided View) con detección automática de paneles y editor manual de paneles guardado por cómic.
- Editor de burbujas: edita las burbujas de diálogo detectadas manualmente usando el mismo icono de lápiz, dependiendo del modo de lectura activo.
- Indicadores de carga: muestra el estado de carga en tiempo real durante el análisis de burbujas/paneles y los cambios de página.
- Marcadores de página / Doblez de esquina: pulsa la esquina superior derecha de una página (o superior izquierda en la hoja izquierda de vista a doble página en horizontal, o de forma independiente en scroll vertical) para doblar la esquina y marcar la página. Vuelve a pulsar para desdoblar y eliminar el marcador.
- Selector de páginas: se abre mostrando la página actual en primer plano para una navegación rápida. Muestra todas las miniatura incluyendo indicadores de marcadores; al pulsar un marcador se va directo a esa página.
- Modo Scroll vertical y tipo de libro Webtoon para lectura vertical continua.
- Animaciones de paso de página: Hoja de libro (por defecto, se curva como una hoja real con reverso translúcido), Página curva (deslizamiento arqueado y volteo curvo) o Ninguna.
- Vista de 2 páginas en horizontal: muestra automáticamente páginas dobles lado a lado al girar el dispositivo, con opción de mostrar siempre en pares.
- Ajuste en página completa: Ajustar página, Ajustar al ancho (con desplazamiento vertical) y Ajustar al alto (con desplazamiento horizontal).
- Tarjeta al terminar un cómic: al llegar al final, muestra el siguiente número de tu guía de lectura o serie (si lo tienes en tu biblioteca) para seguir leyendo enseguida.
- Poner la página actual como portada desde Ajustes.
- Orden cómic LTR, manga RTL y Webtoon, por cómic y también por serie en Library.
- Botones de volumen para cambiar de página, panel o burbuja, doble toque y pellizco para zoom, y pantalla siempre encendida por defecto. En panel a panel con zoom, el primer toque en los laterales o la primera pulsación de volumen muestra el panel completo, el siguiente cambia de panel.
- Swipe Gesture in Panel Mode: desliza para cambiar de panel, cambiar de página o arrastrar libremente. Puedes cambiar qué hace en Preferencias por defecto del lector.
- Theater Dimming para leer de noche. En Preferencias por defecto del lector, Theater Scrim Outside Focus oscurece los paneles de alrededor durante Guided View.
- Auto-Rotate Wide Panels: gira automáticamente los paneles horizontales 90° para llenar la pantalla a lo largo.
- Modo tinta electrónica: blanco y negro, alto contraste, sin animaciones, con flash anti-ghosting.
- Escaneos viejos: mejora de escaneo por cómic, en sus Ajustes: presets Original, Limpio y Papel viejo, más un deslizador de contraste. No modifica el archivo ni crea copias.
- Deja presionado un cómic en Reading para seleccionar varios a la vez. Puedes reiniciarlos, lo cual los quita de Reading, quita el estado de “leyendo” y reinicia sus progresos a 0, sin borrar su historial de estadísticas, o marcarlos como leídos.

![Reading](screenshots/reading.png)

![Panel by panel](screenshots/panel-by-panel.png)

![Panel focus](screenshots/panel-focus.png)

### Traducción de páginas sin conexión

Traduce páginas de cómics directamente dentro del lector, 100% sin conexión usando OCR y modelos de traducción ML Kit en el dispositivo.

- Compatible con español, inglés, japonés, coreano, chino, francés, portugués, italiano, alemán y ruso.
- Detecta automáticamente el idioma original o te deja elegirlo a mano. Descarga un paquete offline de ~30 MB una sola vez por par de idiomas y después funciona sin internet.
- Muestra el texto traducido encima de los globos de diálogo, con botón rápido para alternar entre Original y Traducción y botón de “Dejar de traducir” para desactivarla.
- Auto-traducción al pasar de página: traduce cada página nueva automáticamente mientras lees.
- Modismos personalizados y glosarios precargados: incluye ~100 modismos de cómics precargados, además de opciones para guardar tus propias frases y traducciones por par de idiomas.

### Detalle del cómic

Toca un cómic en Library o Reading para abrir su pantalla de detalle.

- La portada está hasta arriba y en medio, y abajo de ella un botón Leer, que abre el cómic para leer.
- Califica cualquier cómic de 1 a 5 estrellas desde su pantalla de detalle.
- Búsqueda e identificación de catálogo unificada: vincula o reidentifica metadatos y portadas de Comic Vine o MangaUpdates con insignias de fuente y botones de reidentificación.
- Sección de marcadores: lista todos los marcadores de página en forma de miniaturas pequeñas con el número de página centrado abajo (se oculta si no hay marcadores).
- Desde las opciones del cómic puedes cambiar su Reading Mode y su Book Type & Panel Order, poner su página actual como portada, y cambiar su mejora de escaneos.

### Preferencias por defecto del lector

Preferencias por defecto del lector está en Ajustes. Pone cómo se lee un cómic por defecto, y lo puedes cambiar por cómic después.

- Modo de lectura: Página completa, Panel por panel, Bubble Zoom o Scroll vertical.
- Tipo de libro y orden de paneles: Cómic (izquierda a derecha), Manga (derecha a izquierda) o Webtoon.
- Nivel de zoom con doble toque: 1.5x, 2x, 2.5x o 3x. Se aplica al hacer doble toque para acercar y al ampliar burbujas en Bubble Zoom.
- Animación de cambio de página: Hoja de libro (por defecto), Página curva o Ninguna.
- Transición panel a panel: Animated o Instant. Animated es un deslizamiento suave de cámara, Instant salta de inmediato al panel.
- Vista de 2 páginas en horizontal / Mostrar siempre en pares.
- Apariencia (Material You): System, Light o Dark. System sigue el dispositivo, Light es papel brillante, Dark es poca luz.
- Show Panel Numbers: muestra las cajas de los paneles detectados y los números de secuencia.
- Theater Scrim Outside Focus: oscurece los paneles de alrededor durante Guided View.
- Auto-Rotate Wide Panels: gira automáticamente los paneles horizontales 90° para llenar la pantalla a lo largo.
- Swipe Gesture in Panel Mode: cambiar de panel, cambiar de página o arrastrar para mover.
- E-Ink Mode: interfaz monocroma de alto contraste, transiciones instantáneas, y flash de actualización anti-ghosting.
- Keep Screen On While Reading: mantiene la pantalla encendida durante la lectura, prendido por defecto.

![Default Reader Preferences](screenshots/default-reader-preferences.png)

### Tracking, colección y guías de lectura

Tracking, antes Colección, es donde sigues lo que quieres leer y lo que estás leyendo, con Comic Vine y MangaUpdates.

- Tarjetas de progreso general en Tracking y Guías de lectura con el porcentaje leído y los números/pasos completados.
- Explora en Comic Vine (con tu propia API key) y en MangaUpdates (sin clave).
- Búsqueda de catálogo unificada e importación inteligente en MangaUpdates: aplica serie y portada directamente a archivos locales sin filas de capítulos fantasma, o selecciona de la lista de capítulos (`1..N`).
- Asistente de importación en Explorar optimizado: sugerencias de series locales autodetectadas, filtro en línea, omisión en 1 toque y navegación hacia atrás con diálogos de vista previa filtrables.
- Importa una serie completa o número por número, con casillas y una vista previa solo de los números que aún no tienes.
- Al importar, elige si quieres crear una guía nueva, agregar los números a una guía existente o importar solo la información de los cómics.
- Renombra guías de lectura y editoriales directamente, y expande o colapsa todo de una vez.
- Tracking es la pantalla principal para esto, agrupada como Editorial → Guía → Número, colapsada por defecto, con filtro desplegable: Ocultar leídos, Ver los leídos, Ver todos y Solo leyendo.
- Las guías de lectura son un árbol: Editorial → Guía → Pasos, colapsado por defecto, mostrando por defecto solo los pasos sin leer, con filtro de sin leer / leídos / todos.
- La colección y las guías se sincronizan en ambos sentidos: al marcar un paso como leído se marca su cómic como leído, y al revés. Cuando marcas un paso y no tiene cómic, la app lo crea y lo enlaza, ya marcado como leído.
- Marca un paso como leyendo o deja de leerlo, con insignia Leyendo, sin tocar su check de leído.
- Toca el título de un paso para abrir el editor de su cómic, y reordena los pasos con flechas, drag and drop, o editándolos como texto. En modo texto, quitar una línea quita su paso y su cómic, y agregar una línea crea su paso y su cómic.
- Una guía terminada se oculta por defecto, con insignia Leída.
- Inicio muestra lo que estás leyendo, en “Estás leyendo”.

### Linkeo de biblioteca y guías

- Linkea una serie o un solo número de tu biblioteca con una guía, por ID de Comic Vine o MangaUpdates, por nombre y número, o solo por número dentro de la serie y la guía que elegiste, con vista previa de los que matchearon, los que no y los ambiguos para corregir a mano.
- Para linkear desde Library, selecciona una serie o varios cómics para agregarlos a una guía existente o crear una nueva, o selecciona un solo número para elegir con qué guía y con qué número se linkeará (con soporte de identificación de catálogo para selección múltiple).
- Para linkear al importar, la app pregunta si quieres linkearlo a una serie de tu biblioteca, y trata de matchear por nombre y número, y si no matchea por nombre, solo por el número.
- El registro de lectura es automático solo para los cómics linkeados: cuando lo empiezas, cuando lo terminas, y tu progreso dentro del seguimiento de cómics. Si borras o renombras el archivo, la guía no se borra, el paso queda con “Archivo no encontrado” y opción de volver a linkearlo.
- Un tomo con varios números se linkea al primer paso, el resto se linkea a mano, la app no adivina rangos.

### Estadísticas de lectura

Statistics está en el menú de abajo, e incluye un botón de ajustes superior para acceso rápido.

- Cuatro vistas: Día (hoy + gráfica de los últimos 7 días), Semana (lun–dom + gráfica de las últimas 4 semanas y comparativa con la semana pasada), Mes (totales, racha, serie más leída y gráficas de 6 meses) y Calificaciones (tu promedio, últimos cómics calificados y promedio por editorial).
- Historial de lectura: muestra los últimos 5 cómics leídos con acceso rápido.
- Mis metas: fija objetivos de páginas al día, minutos al día y cómics terminados al mes con seguimiento de avance.
- Logros: desbloquea logros de lectura como Primer cómic, Racha de 7 días, 100 páginas, Maratón (50 páginas en un día), Lector nocturno (después de las 22:00) y Explorador (3 series).
- Resúmenes mensual y anual (“Tu mes en PanelFlow” y “Tu año en PanelFlow”): tarjetas deslizables con tus cómics terminados, páginas, minutos, serie más leída, mejor mes/día, racha más larga y logros, con botón para compartir.
- Cada página se cuenta una sola vez por cómic y por día, aunque retrocedas y la vuelvas a leer.
- Las estadísticas se quedan aunque borres un cómic, y se pueden borrar con confirmación.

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
- En Ajustes, Actualizaciones, puedes ver la versión real instalada, prender o agapar Buscar actualizaciones automáticamente, prender o apagar Solo con WiFi, y tocar Buscar actualizaciones para revisar a mano. La versión instalada siempre sale de la app misma, y la última versión disponible sale de GitHub.

## Apoyo

Sy te gusta PanelFlow, [invítame un café](https://buymeacoffee.com/uliesis).
