# PanelFlow

**English** · [Español](#español)

PanelFlow is a CBZ and CBR comic reader for Android. It reads files from folders on your device — no account, no cloud, nothing is uploaded anywhere.

## Library

- Link one or more folders and the app scans them for comics.
- Covers and reading progress are saved, so you can stop mid-issue and pick it up later.
- The app opens on the **Reading** tab, with the comics you have in progress.
- Files can be deleted from inside the app. It requests the storage permissions needed to read and delete files.
- If Android revokes a folder permission, the app asks you to link the folder again. Your progress is kept.

## Reading

- Comics open in full page mode by default.
- Swiping turns the page with an effect that follows your finger. In Panel by Panel mode the page change uses a different, more pronounced effect.
- Volume buttons turn pages.
- Double tap zooms in, double tap again zooms back out. Pinch zoom also works.
- Panel by Panel can be turned off from inside the reader to go back to normal full page reading, without leaving the comic.

### Comic vs Manga order

- **Comic:** left to right
- **Manga:** right to left

The order can be set per comic in the library or changed while reading. It affects page order and panel order.

### Panel by Panel

Panel by Panel detects the panels on each page and moves through them one by one:

- The full page is shown before the first panel.
- Panels are shown in reading order.
- The full page is shown again after the last panel, before moving to the next page.
- Double tapping a panel zooms in further on it; double tapping again returns to the panel view.
- Wide panels can be auto-rotated to landscape from Settings.
- **Theater Dimming** darkens everything outside the current panel, with no border or outline around it.

### Editing panels manually

In Panel by Panel mode, the panels on the current page can be edited, starting from the ones detected automatically:

- **Left / Right / Up / Down** — move the selected panel
- **Smaller / Bigger** — resize the selected panel proportionally
- **Behind / Front** — move the selected panel one position back / forward in the reading order
- **Delete** — delete the selected panel
- **Redetect** — detect the panels on the page again
- **Save panels** — save the manual layout
- **Close** — close the editor and return to reading

Saved layouts are kept per comic and are loaded again when you reopen it.

## E-ink mode

Available in Settings:

- Black and white, high contrast display for pages and interface (inverted in dark mode).
- No animations: pages and panels change instantly.
- A refresh flash on every page or panel change to reduce ghosting.

There is also a separate setting to keep the screen on while reading, enabled by default.

## Formats

- **CBZ** — fully supported.
- **CBR** — supported for standard RAR archives (RAR4 and earlier). RAR5 or password-protected CBR files can't be opened by the built-in extractor; the app shows a notice suggesting you convert them to CBZ.

## Tech

Kotlin + Jetpack Compose. Panel detection runs on-device with a YOLO model (`manga_panel_detector` in assets). Pages never leave your device.

**"Vibe-coded with Google AI Studio: I built it by telling AI what I wanted and testing it by reading comics. (Tested on a TCL 70 and a Bigme B7 reader)"**

### Screenshots

<img width="338" height="600" alt="ss4" src="https://github.com/user-attachments/assets/c7172909-46cc-4afb-9ae4-4c819e0c5e3b" />   <img width="338" height="600" alt="ss3" src="https://github.com/user-attachments/assets/e28d4496-b94a-472f-9d19-9be0c09a4e4c" />

<img width="338" height="600" alt="ss2" src="https://github.com/user-attachments/assets/b07bd1fd-c58a-43f1-9cf0-ba4c71dcf7f1" />   <img width="338" height="600" alt="ss1" src="https://github.com/user-attachments/assets/db895bd0-e610-450a-931f-cca8f61471c6" />

---

## Español

PanelFlow es un lector de cómics CBZ y CBR para Android. Lee los archivos desde carpetas de tu dispositivo — sin cuentas, sin nube, sin subir nada a ningún lado.

### Biblioteca

- Enlaza una o varias carpetas y la app busca los cómics que haya en ellas.
- Las portadas y el progreso de lectura se guardan, así que puedes dejar un número a medias y retomarlo después.
- La app abre en la pestaña **Reading**, con los cómics que tienes en curso.
- Los archivos se pueden borrar desde dentro de la app. Pide los permisos de almacenamiento necesarios para leer y borrar archivos.
- Si Android quita el permiso de una carpeta, la app te pide enlazarla de nuevo. Tu progreso se conserva.

### Lectura

- Los cómics abren en página completa por defecto.
- Al deslizar, el cambio de página sigue el movimiento de tu dedo. En modo Panel por panel el cambio de página usa un efecto distinto, más vistoso.
- Los botones de volumen pasan las páginas.
- Doble toque para hacer zoom y otro doble toque para regresar. También funciona pellizcar.
- El modo Panel por panel se puede desactivar desde el propio lector para volver a la página completa normal, sin salir del cómic.

#### Cómic vs Manga

- **Cómic:** de izquierda a derecha
- **Manga:** de derecha a izquierda

El orden se puede poner por cómic desde la biblioteca o cambiarlo mientras lees. Afecta el orden de las páginas y el de los paneles.

#### Panel por panel

El modo Panel por panel detecta los paneles de cada página y avanza de uno en uno:

- La página completa se muestra antes del primer panel.
- Los paneles se muestran en orden de lectura.
- La página completa se muestra de nuevo después del último panel, antes de pasar a la siguiente página.
- Con doble toque sobre un panel se amplía más; con otro doble toque regresa a la vista del panel.
- Los paneles anchos se pueden girar automáticamente a horizontal desde Ajustes.
- **Theater Dimming** oscurece todo lo que está fuera del panel actual, sin borde ni contorno alrededor.

### Editar paneles a mano

En modo Panel por panel se pueden editar los paneles de la página actual, partiendo de los detectados automáticamente:

- **Left / Right / Up / Down** — mover el panel seleccionado
- **Smaller / Bigger** — cambiar el tamaño del panel seleccionado, de forma proporcional
- **Behind / Front** — mover el panel seleccionado una posición atrás / adelante en el orden de lectura
- **Delete** — borrar el panel seleccionado
- **Redetect** — volver a detectar los paneles de la página
- **Save panels** — guardar la configuración manual
- **Close** — cerrar el editor y volver a la lectura

La configuración guardada se conserva por cómic y se carga de nuevo al abrirlo.

### Modo tinta electrónica

Disponible en Ajustes:

- Visualización en blanco y negro de alto contraste para páginas e interfaz (invertida en modo oscuro).
- Sin animaciones: las páginas y los paneles cambian al instante.
- Un parpadeo de refresco en cada cambio de página o panel para reducir el ghosting.

Aparte, hay una opción para mantener la pantalla encendida mientras lees, activada por defecto.

### Formatos

- **CBZ** — compatible por completo.
- **CBR** — compatible con archivos RAR estándar (RAR4 y anteriores). Los CBR en RAR5 o con contraseña no se pueden abrir con el extractor integrado; la app muestra un aviso sugiriendo convertirlos a CBZ.

### Tecnología

Kotlin + Jetpack Compose. La detección de paneles se hace en el dispositivo con un modelo YOLO (`manga_panel_detector` en assets). Las páginas no salen de tu dispositivo.

**"Hecha con vibe coding en Google AI Studio: la construí diciéndole a la IA lo que quería y probándola leyendo cómics." (probada en un tcl 70 y en un lector bigme b7)**

### Screenshots

<img width="338" height="600" alt="ss4" src="https://github.com/user-attachments/assets/c7172909-46cc-4afb-9ae4-4c819e0c5e3b" />   <img width="338" height="600" alt="ss3" src="https://github.com/user-attachments/assets/e28d4496-b94a-472f-9d19-9be0c09a4e4c" />

<img width="338" height="600" alt="ss2" src="https://github.com/user-attachments/assets/b07bd1fd-c58a-43f1-9cf0-ba4c71dcf7f1" />   <img width="338" height="600" alt="ss1" src="https://github.com/user-attachments/assets/db895bd0-e610-450a-931f-cca8f61471c6" />
