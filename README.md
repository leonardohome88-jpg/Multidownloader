<p align="center">
  <img src="docs/logo-completo.png" width="360" alt="MultiDownloader Pro">
</p>

<h1 align="center">MultiDownloader Pro</h1>
<p align="center">Descarga videos y música desde múltiples plataformas, uno por uno o en lote.<br>
Programa de Windows hecho en C# / .NET 8 / WPF, con <a href="https://github.com/yt-dlp/yt-dlp">yt-dlp</a> y ffmpeg como motor.</p>

<p align="center"><img src="docs/captura.png" width="820" alt="Captura de MultiDownloader Pro"></p>

## Funciones

- **Descarga en lote**: pega muchos enlaces (o nombres de canciones) y se descargan varios a la vez.
- **Búsqueda en YouTube**: escribe el nombre de una canción y elige entre los resultados (portada, título, canal, duración y vistas), de 20 en 20 con «Cargar más». En el lote, cada video elegido se agrega solo a la lista de enlaces.
- **Descarga individual**: analiza un enlace y muestra **las calidades reales del video** (4K, 1080p, 720p…) con su tamaño aproximado, para elegir exactamente cuál bajar.
- **Audio MP3** (128 a 320 kbps) o **video MP4** (H.264 + AAC, compatible con cualquier TV, celular o PC).
- Se guarda **conforme descarga** en carpetas separadas para música y videos, con **nombre de lote personalizado**.
- Opción de crear un **ZIP** al terminar (carpeta, carpeta + ZIP o solo ZIP).
- Portada y datos (título, artista) incrustados en cada archivo.
- YouTube, Facebook, TikTok, Instagram, SoundCloud, X, Vimeo y [más de mil sitios](https://github.com/yt-dlp/yt-dlp/blob/master/supportedsites.md).
- Usa la sesión de tu navegador para videos que piden iniciar sesión (recomendado Firefox).
- Reintentar fallidos, historial de lotes completados, cancelación por elemento.
- Tema **claro, oscuro o igual que Windows**.
- Botón para **actualizar yt-dlp** en un clic (YouTube cambia seguido).

## Uso

1. Descarga `MultiDownloaderPro.exe` desde [Releases](../../releases) (no necesita instalar .NET).
2. La primera vez descarga solo yt-dlp, ffmpeg y Deno (~185 MB, una sola vez) en `%LOCALAPPDATA%\MP3Descargador\bin`.
   Deno es el motor JavaScript que yt-dlp necesita para YouTube desde la versión 2025.11.
   También puedes poner `yt-dlp.exe`, `ffmpeg.exe` y `deno.exe` junto al programa (modo portable).
3. Pega tus enlaces y presiona **Descargar todo**, o usa **Descarga individual** para elegir la calidad.

> Windows SmartScreen puede advertir porque el ejecutable no está firmado: «Más información» → «Ejecutar de todas formas».

## Si YouTube pide «confirmar que no eres un robot»

YouTube bloquea por un rato una conexión que descarga muchos videos seguidos. Para arreglarlo:

1. Abre YouTube en **Firefox** con tu cuenta iniciada.
2. En **Ajustes → Usar la sesión de este navegador** elige Firefox (o carga un archivo `cookies.txt`).
3. Baja las descargas simultáneas a 1 o 2.

También se quita solo esperando 1–2 horas o reiniciando el módem.

## Compilar

Requiere el SDK de .NET 8.

```bash
cd src
dotnet publish -c Release -r win-x64 --self-contained true \
  -p:PublishSingleFile=true -p:EnableCompressionInSingleFile=true \
  -p:IncludeNativeLibrariesForSelfExtract=true -o ../publicar
```

Se puede compilar desde Windows o Linux (el proyecto tiene `EnableWindowsTargeting`).

## Estructura

| Archivo | Qué hace |
|---|---|
| `src/MainWindow.xaml` | Interfaz: menú lateral y páginas (lote, individual, completados, ajustes, acerca de) |
| `src/MainWindow.xaml.cs` | Descarga en lote, cola, ZIP, historial, tema |
| `src/MainWindow.Individual.cs` | Descarga individual: análisis con `yt-dlp -J` y selección de calidad |
| `src/MainWindow.Buscar.cs` | Búsqueda en YouTube con resultados paginados (`--flat-playlist`) |
| `src/ResultadoBusqueda.cs` | Modelo de cada resultado de búsqueda |
| `src/Herramientas.cs` | Descarga y actualización de yt-dlp / ffmpeg |
| `src/Config.cs` | Ajustes e historial (JSON en `%LOCALAPPDATA%\MP3Descargador`) |
| `src/Tema.cs` | Paletas claro / oscuro |
| `src/App.xaml` | Estilos: botones, menús desplegables, casillas, barras de progreso |

## Aviso

Descarga solo contenido que tengas derecho a guardar. Respeta los derechos de autor y los términos de cada plataforma.

---
Hecho por **Cyber Conexión** · Zacapa, Guatemala
