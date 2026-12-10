using System.Collections.ObjectModel;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.IO.Compression;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Threading;
using Microsoft.Win32;

namespace MultiDownloaderPro;

public partial class MainWindow : Window
{
    private readonly ObservableCollection<ElementoDescarga> _cola = new();
    private readonly ObservableCollection<LoteHistorial> _historial;
    private readonly Config _cfg;
    private readonly DispatcherTimer _timer;
    private CancellationTokenSource? _cts;
    private bool _trabajando;
    private bool _listo;          // evita eventos mientras se arma la ventana
    private string _nombreAuto = "";

    // Datos del último lote (para "Reintentar fallidos")
    private string? _ultimoLote;
    private bool _ultimoEsVideo;

    private static readonly string[] CalidadesAudio = { "128", "192", "256", "320" };
    private static readonly string[] CalidadesAudioTxt =
        { "128 kbps (liviano)", "192 kbps (recomendado)", "256 kbps (alta)", "320 kbps (máxima)" };
    private static readonly int[] CalidadesVideo = { 0, 1080, 720, 480, 360 };
    private static readonly string[] CalidadesVideoTxt =
        { "La mejor disponible", "1080p (Full HD)", "720p (HD)", "480p", "360p (liviano)" };

    private static readonly string[] ExtensionesFinales = { ".mp3", ".mp4", ".m4a", ".webm", ".mkv" };

    private static readonly Regex RxProgreso = new(
        @"\[download\]\s+(\d+(?:\.\d+)?)%(?:\s+of\s+~?\s*([\d\.]+\s*[KMGT]?i?B))?(?:\s+at\s+([\d\.]+\s*[KMGT]?i?B/s))?(?:\s+ETA\s+(\S+))?",
        RegexOptions.Compiled);
    private static readonly Regex RxItem = new(@"Downloading (?:item|video) (\d+) of (\d+)", RegexOptions.Compiled);

    public MainWindow()
    {
        _cfg = Config.Cargar();
        Tema.Aplicar(OscuroSegunModo(_cfg.ModoTemaEfectivo));
        InitializeComponent();

        _historial = new ObservableCollection<LoteHistorial>(LoteHistorial.Cargar());
        LstCola.ItemsSource = _cola;
        LstHistorial.ItemsSource = _historial;

        // Cargar opciones guardadas
        (_cfg.EsVideo ? RbVideo : RbAudio).IsChecked = true;
        CmbSimultaneas.SelectedIndex = Math.Clamp(_cfg.Simultaneas - 1, 0, 5);
        CmbFinal.SelectedIndex = Math.Clamp(_cfg.AlTerminar, 0, 2);
        ChkPlaylist.IsChecked = _cfg.Playlist;
        ChkPortada.IsChecked = _cfg.Portada;
        ChkAbrir.IsChecked = _cfg.AbrirAlTerminar;
        CmbTema.SelectedIndex = _cfg.ModoTemaEfectivo;
        CmbNavegador.SelectedIndex = Math.Clamp(_cfg.Navegador, 0, 7);
        MostrarCookiesArchivo();
        ActualizarBotonTema();
        Microsoft.Win32.SystemEvents.UserPreferenceChanged += SistemaCambioTema;
        Closed += (_, _) => Microsoft.Win32.SystemEvents.UserPreferenceChanged -= SistemaCambioTema;
        LlenarCalidades();
        if (_cfg.EsVideo) ChkPortada.Content = "Poner portada y datos al video";
        NuevoNombreLote();
        RefrescarAjustes();
        ActualizarVacios();

        _timer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(500) };
        _timer.Tick += (_, _) => ActualizarGeneral();

        _listo = true;
        ActualizarDestino();
        ActualizarIndOpciones();

        SourceInitialized += (_, _) =>
        {
            TituloOscuro(Tema.EsOscuro);
            SesionYouTube.Configurar(new WindowInteropHelper(this).Handle);
        };
        PreviewKeyDown += Ventana_PreviewKeyDown;
        Loaded += async (_, _) =>
        {
            await PrepararHerramientasAsync();
            await RevisarSesionAsync();
        };
    }

    // ═════════════════════════ Navegación y tema ═════════════════════════

    private void Nav_Checked(object sender, RoutedEventArgs e)
    {
        if (PagLote == null) return;
        var tag = (string)((RadioButton)sender).Tag;
        PagLote.Visibility = tag == "lote" ? Visibility.Visible : Visibility.Collapsed;
        PagIndividual.Visibility = tag == "individual" ? Visibility.Visible : Visibility.Collapsed;
        PagHistorial.Visibility = tag == "historial" ? Visibility.Visible : Visibility.Collapsed;
        PagAjustes.Visibility = tag == "ajustes" ? Visibility.Visible : Visibility.Collapsed;
        PagAcerca.Visibility = tag == "acerca" ? Visibility.Visible : Visibility.Collapsed;
        if (tag == "historial")
        {
            // refresca "existe carpeta / zip"
            LstHistorial.ItemsSource = null;
            LstHistorial.ItemsSource = _historial;
        }
        if (tag == "ajustes") RefrescarAjustes();
    }

    // Ciclo del botón: Sistema → Claro → Oscuro → Sistema
    private void BtnTema_Click(object sender, RoutedEventArgs e) => CmbTema.SelectedIndex = (CmbTema.SelectedIndex + 1) % 3;

    private void CmbTema_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (!_listo) return;
        _cfg.ModoTema = CmbTema.SelectedIndex;
        _cfg.Guardar();
        AplicarModoTema();
    }

    private void AplicarModoTema()
    {
        var oscuro = OscuroSegunModo(_cfg.ModoTemaEfectivo);
        Tema.Aplicar(oscuro);
        TituloOscuro(oscuro);
        ActualizarBotonTema();
    }

    private void ActualizarBotonTema()
    {
        var modo = _cfg.ModoTemaEfectivo;
        IcoTema.Text = modo switch { 1 => "", 2 => "", _ => "" };
        BtnTema.ToolTip = modo switch
        {
            1 => "Tema: Claro  (clic para cambiar)",
            2 => "Tema: Oscuro  (clic para cambiar)",
            _ => "Tema: Igual que Windows  (clic para cambiar)"
        };
    }

    private static bool OscuroSegunModo(int modo) => modo switch { 1 => false, 2 => true, _ => WindowsEnModoOscuro() };

    /// <summary>Lee si Windows tiene las apps en modo oscuro.</summary>
    private static bool WindowsEnModoOscuro()
    {
        try
        {
            using var k = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize");
            return k?.GetValue("AppsUseLightTheme") is int v && v == 0;
        }
        catch { return false; }
    }

    private void SistemaCambioTema(object sender, UserPreferenceChangedEventArgs e)
    {
        if (e.Category != UserPreferenceCategory.General) return;
        Dispatcher.BeginInvoke(() =>
        {
            if (_cfg.ModoTemaEfectivo == 0 && OscuroSegunModo(0) != Tema.EsOscuro) AplicarModoTema();
        });
    }

    private void CmbNavegador_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (!_listo) return;
        if (CmbNavegador.SelectedIndex == 6)
        {
            var dlg = new OpenFileDialog
            {
                Title = "Elige el archivo cookies.txt exportado de tu navegador",
                Filter = "Cookies (*.txt)|*.txt|Todos los archivos|*.*"
            };
            if (dlg.ShowDialog(this) != true)
            {
                _listo = false;
                CmbNavegador.SelectedIndex = _cfg.Navegador == 6 && !File.Exists(_cfg.CookiesArchivo) ? 0 : _cfg.Navegador;
                _listo = true;
                return;
            }
            _cfg.CookiesArchivo = dlg.FileName;
        }
        if (CmbNavegador.SelectedIndex == 7 && !File.Exists(SesionYouTube.ArchivoCookies))
        {
            // Todavía no ha iniciado sesión: abrir la ventana
            _listo = false;
            CmbNavegador.SelectedIndex = _cfg.Navegador;
            _listo = true;
            _ = AbrirVentanaSesionAsync();
            return;
        }
        _cfg.Navegador = CmbNavegador.SelectedIndex;
        _cfg.Guardar();
        MostrarCookiesArchivo();
    }

    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int valor, int tam);

    private void TituloOscuro(bool oscuro)
    {
        try
        {
            var h = new WindowInteropHelper(this).Handle;
            if (h == IntPtr.Zero) return;
            int v = oscuro ? 1 : 0;
            DwmSetWindowAttribute(h, 20, ref v, sizeof(int));
        }
        catch { }
    }

    // ═════════════════════════ Herramientas (yt-dlp / ffmpeg) ═════════════════════════

    private async Task PrepararHerramientasAsync()
    {
        if (Herramientas.TodoListo)
        {
            await MostrarVersionAsync();
            return;
        }

        BloquearUI(true, permitirCancelar: false);
        Log(Herramientas.HayYtDlp && Herramientas.HayFfmpeg
            ? "Descargando Deno (YouTube ahora lo necesita). Se hace una sola vez."
            : "Primera vez: descargando yt-dlp, ffmpeg y Deno. Esto se hace una sola vez.");
        try
        {
            await Herramientas.AsegurarAsync((texto, p) => Dispatcher.Invoke(() =>
            {
                TxtGeneral.Text = $"{texto} {p:0}%";
                PrgGeneral.Value = p;
            }), CancellationToken.None);
            Log("Herramientas listas ✔");
            TxtGeneral.Text = "Listo. Pega tus enlaces y presiona «Descargar todo».";
            PrgGeneral.Value = 0;
        }
        catch (Exception ex)
        {
            Log("ERROR al descargar herramientas: " + ex.Message);
            TxtGeneral.Text = "No se pudieron descargar las herramientas. Revisa el internet y vuelve a abrir el programa.";
            MessageBox.Show(this,
                "No se pudo descargar yt-dlp o ffmpeg.\n\nRevisa la conexión a internet y abre el programa de nuevo.\n\n" +
                "También puedes poner yt-dlp.exe y ffmpeg.exe en la misma carpeta del programa.\n\nDetalle: " + ex.Message,
                "MultiDownloader Pro", MessageBoxButton.OK, MessageBoxImage.Warning);
        }
        finally
        {
            BloquearUI(false);
            await MostrarVersionAsync();
        }
    }

    private async Task MostrarVersionAsync()
    {
        if (!Herramientas.HayYtDlp || !Herramientas.HayFfmpeg)
        {
            TxtHerramientas.Text = "Faltan herramientas";
            PuntoEstado.Fill = System.Windows.Media.Brushes.OrangeRed;
            TxtCfgVersion.Text = "yt-dlp: no instalado";
            return;
        }
        var v = await Herramientas.VersionYtDlpAsync();
        TxtHerramientas.Text = $"yt-dlp {v} · ffmpeg · deno" + (Herramientas.HayDeno ? "" : " (falta)");
        TxtCfgVersion.Text = $"yt-dlp versión {v}   ·   ffmpeg instalado   ·   Deno {(Herramientas.HayDeno ? "instalado" : "NO instalado")}";
        PuntoEstado.Fill = new System.Windows.Media.SolidColorBrush(System.Windows.Media.Color.FromRgb(0x22, 0xC5, 0x5E));
    }

    private async void BtnActualizar_Click(object sender, RoutedEventArgs e)
    {
        if (_trabajando || _indTrabajando)
        {
            MessageBox.Show(this, "Espera a que terminen las descargas para actualizar.", "MultiDownloader Pro");
            return;
        }
        if (!Herramientas.HayYtDlp) { await PrepararHerramientasAsync(); return; }
        BtnActualizar.IsEnabled = false;
        TxtHerramientas.Text = "Actualizando yt-dlp…";
        Log("Buscando actualización de yt-dlp…");
        try
        {
            var r = await Herramientas.ActualizarYtDlpAsync();
            Log(r);
            await MostrarVersionAsync();
            var msj = r.Contains("up to date", StringComparison.OrdinalIgnoreCase)
                ? "yt-dlp ya está en la última versión ✔"
                : r.Contains("Updated", StringComparison.OrdinalIgnoreCase)
                    ? "yt-dlp se actualizó correctamente ✔"
                    : "Resultado:\n\n" + r;
            MessageBox.Show(this, msj, "Actualizar yt-dlp", MessageBoxButton.OK, MessageBoxImage.Information);
        }
        catch (Exception ex) { Log("ERROR: " + ex.Message); }
        finally { BtnActualizar.IsEnabled = !_trabajando; }
    }

    private void BtnAbrirHerramientas_Click(object sender, RoutedEventArgs e)
    {
        var c = Path.GetDirectoryName(Herramientas.RutaYtDlp)!;
        Directory.CreateDirectory(c);
        AbrirCarpeta(c);
    }

    // ═════════════════════════ Opciones ═════════════════════════

    private bool EsVideo => RbVideo.IsChecked == true;

    private void LlenarCalidades()
    {
        var textos = EsVideo ? CalidadesVideoTxt : CalidadesAudioTxt;
        var listoAntes = _listo;
        _listo = false;
        CmbCalidad.Items.Clear();
        foreach (var t in textos) CmbCalidad.Items.Add(new ComboBoxItem { Content = t });
        CmbCalidad.SelectedIndex = Math.Clamp(EsVideo ? _cfg.CalidadVideo : _cfg.CalidadAudio, 0, textos.Length - 1);
        _listo = listoAntes;
    }

    private void Tipo_Checked(object sender, RoutedEventArgs e)
    {
        if (!_listo) return;
        LlenarCalidades();
        ChkPortada.Content = EsVideo ? "Poner portada y datos al video" : "Poner portada y datos (título, artista)";
        GuardarOpciones();
        ActualizarDestino();
    }

    private void Opcion_Changed(object sender, SelectionChangedEventArgs e) { if (_listo) GuardarOpciones(); }
    private void Opcion_Click(object sender, RoutedEventArgs e) { if (_listo) GuardarOpciones(); }

    private void GuardarOpciones()
    {
        _cfg.EsVideo = EsVideo;
        if (CmbCalidad.SelectedIndex >= 0)
        {
            if (EsVideo) _cfg.CalidadVideo = CmbCalidad.SelectedIndex;
            else _cfg.CalidadAudio = CmbCalidad.SelectedIndex;
        }
        _cfg.Simultaneas = CmbSimultaneas.SelectedIndex + 1;
        _cfg.AlTerminar = CmbFinal.SelectedIndex;
        _cfg.Playlist = ChkPlaylist.IsChecked == true;
        _cfg.Portada = ChkPortada.IsChecked == true;
        _cfg.AbrirAlTerminar = ChkAbrir.IsChecked == true;
        _cfg.Guardar();
    }

    private string CarpetaBase => EsVideo ? _cfg.CarpetaVideo : _cfg.CarpetaMp3;

    private string NombreLote
    {
        get
        {
            var n = LimpiarNombre(TxtLote.Text);
            return n.Length == 0 ? _nombreAuto : n;
        }
    }

    private void NuevoNombreLote()
    {
        _nombreAuto = $"Lote {DateTime.Now:yyyy-MM-dd HH-mm}";
        TxtLote.Text = _nombreAuto;
    }

    private void TxtLote_TextChanged(object sender, TextChangedEventArgs e) => ActualizarDestino();

    private void ActualizarDestino()
    {
        if (!_listo) return;
        TxtDestino.Text = Path.Combine(CarpetaBase, NombreLote);
        TxtDestino.ToolTip = TxtDestino.Text;
    }

    private static string LimpiarNombre(string n)
    {
        foreach (var c in Path.GetInvalidFileNameChars()) n = n.Replace(c.ToString(), "");
        return n.Trim().TrimEnd('.');
    }

    private void BtnCambiarCarpeta_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new OpenFolderDialog
        {
            Title = EsVideo ? "¿Dónde guardo los lotes de VIDEOS?" : "¿Dónde guardo los lotes de MÚSICA?",
            InitialDirectory = Directory.Exists(CarpetaBase) ? CarpetaBase : ""
        };
        if (dlg.ShowDialog(this) != true) return;
        if (EsVideo) _cfg.CarpetaVideo = dlg.FolderName; else _cfg.CarpetaMp3 = dlg.FolderName;
        _cfg.Guardar();
        ActualizarDestino();
        RefrescarAjustes();
    }

    private void BtnAbrirDestino_Click(object sender, RoutedEventArgs e)
    {
        var lote = Path.Combine(CarpetaBase, NombreLote);
        AbrirCarpeta(Directory.Exists(lote) ? lote : CarpetaBase);
    }

    private void RefrescarAjustes()
    {
        TxtCfgMp3.Text = _cfg.CarpetaMp3;
        TxtCfgVideo.Text = _cfg.CarpetaVideo;
    }

    private void BtnCfgMp3_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new OpenFolderDialog { Title = "Carpeta para la música (MP3)" };
        if (dlg.ShowDialog(this) != true) return;
        _cfg.CarpetaMp3 = dlg.FolderName; _cfg.Guardar(); RefrescarAjustes(); ActualizarDestino();
    }

    private void BtnCfgVideo_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new OpenFolderDialog { Title = "Carpeta para los videos (MP4)" };
        if (dlg.ShowDialog(this) != true) return;
        _cfg.CarpetaVideo = dlg.FolderName; _cfg.Guardar(); RefrescarAjustes(); ActualizarDestino();
    }

    private void BtnAbrirMp3_Click(object sender, RoutedEventArgs e) { Directory.CreateDirectory(_cfg.CarpetaMp3); AbrirCarpeta(_cfg.CarpetaMp3); }
    private void BtnAbrirVideo_Click(object sender, RoutedEventArgs e) { Directory.CreateDirectory(_cfg.CarpetaVideo); AbrirCarpeta(_cfg.CarpetaVideo); }

    // ═════════════════════════ Lista de enlaces ═════════════════════════

    private void TxtEnlaces_TextChanged(object sender, TextChangedEventArgs e)
    {
        ActualizarPlaceholder();
        if (!_trabajando && _cola.Count == 0)
            TxtListaTitulo.Text = $"Lista de descargas ({LeerEntradas().Count})";
    }

    private bool _enlacesConFoco;
    private void TxtEnlaces_Foco(object sender, System.Windows.Input.KeyboardFocusChangedEventArgs e)
    {
        _enlacesConFoco = e.RoutedEvent == System.Windows.Input.Keyboard.GotKeyboardFocusEvent;
        ActualizarPlaceholder();
    }

    // El texto de ejemplo se oculta al hacer clic en el cuadro, así no se encima con lo que escribes.
    private void ActualizarPlaceholder() =>
        Placeholder.Visibility = TxtEnlaces.Text.Length == 0 && !_enlacesConFoco
            ? Visibility.Visible : Visibility.Collapsed;

    private void BtnPegar_Click(object sender, RoutedEventArgs e)
    {
        if (_trabajando || !Clipboard.ContainsText()) return;
        AgregarTexto(Clipboard.GetText());
    }

    private void BtnTxt_Click(object sender, RoutedEventArgs e)
    {
        if (_trabajando) return;
        var dlg = new OpenFileDialog { Title = "Abrir lista de enlaces", Filter = "Lista de texto (*.txt)|*.txt|Todos los archivos|*.*" };
        if (dlg.ShowDialog(this) == true) AgregarTexto(File.ReadAllText(dlg.FileName));
    }

    private void AgregarTexto(string texto)
    {
        texto = texto.Trim();
        if (texto.Length == 0) return;
        if (TxtEnlaces.Text.Length > 0 && !TxtEnlaces.Text.EndsWith('\n')) TxtEnlaces.AppendText(Environment.NewLine);
        TxtEnlaces.AppendText(texto + Environment.NewLine);
        TxtEnlaces.ScrollToEnd();
    }

    private void BtnLimpiar_Click(object sender, RoutedEventArgs e)
    {
        if (_trabajando) return;
        TxtEnlaces.Clear();
        _cola.Clear();
        BtnReintentar.Visibility = Visibility.Collapsed;
        PrgGeneral.Value = 0;
        TxtVelocidad.Text = "—";
        TxtGeneral.Text = "Listo. Pega tus enlaces y presiona «Descargar todo».";
        ActualizarContadores();
        ActualizarVacios();
    }

    private List<string> LeerEntradas() =>
        TxtEnlaces.Text
            .Split('\n')
            .Select(l => l.Trim())
            .Where(l => l.Length > 0 && !l.StartsWith('#'))
            .Distinct(StringComparer.OrdinalIgnoreCase)
            .ToList();

    // ═════════════════════════ Botones de cada elemento ═════════════════════════

    private void BtnAbrirItem_Click(object sender, RoutedEventArgs e)
    {
        if ((sender as FrameworkElement)?.DataContext is not ElementoDescarga el || el.RutaArchivo == null) return;
        if (File.Exists(el.RutaArchivo)) Process.Start("explorer.exe", $"/select,\"{el.RutaArchivo}\"");
        else if (Directory.Exists(Path.GetDirectoryName(el.RutaArchivo))) AbrirCarpeta(Path.GetDirectoryName(el.RutaArchivo)!);
    }

    private void BtnQuitarItem_Click(object sender, RoutedEventArgs e)
    {
        if ((sender as FrameworkElement)?.DataContext is not ElementoDescarga el) return;
        el.Quitado = true;
        el.Cts?.Cancel();
        if (el.Tipo == EstadoElemento.Esperando)
        {
            el.Tipo = EstadoElemento.Cancelado;
            el.Estado = "Quitado de la lista";
        }
    }

    // ═════════════════════════ Descarga ═════════════════════════

    private async void BtnDescargar_Click(object sender, RoutedEventArgs e)
    {
        var entradas = LeerEntradas();
        if (entradas.Count == 0)
        {
            MessageBox.Show(this, "Pega al menos un enlace o nombre de canción.", "MultiDownloader Pro",
                MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        if (!Herramientas.TodoListo)
        {
            await PrepararHerramientasAsync();
            if (!Herramientas.HayYtDlp || !Herramientas.HayFfmpeg) return;   // sin Deno igual se intenta
        }

        var meta = EsVideo
            ? $"MP4  ·  {CalidadesVideoTxt[CmbCalidad.SelectedIndex]}"
            : $"MP3  ·  {CalidadesAudio[CmbCalidad.SelectedIndex]} kbps";

        _cola.Clear();
        foreach (var en in entradas) _cola.Add(new ElementoDescarga(en, meta));
        await EjecutarLoteAsync(_cola.ToList(), NombreLote, EsVideo, reintento: false);
    }

    private async void BtnReintentar_Click(object sender, RoutedEventArgs e)
    {
        if (_trabajando || _ultimoLote == null) return;
        var fallidos = _cola.Where(x => x.Tipo is EstadoElemento.Error or EstadoElemento.Cancelado).ToList();
        if (fallidos.Count == 0) return;
        foreach (var f in fallidos) f.Reiniciar();
        await EjecutarLoteAsync(fallidos, _ultimoLote, _ultimoEsVideo, reintento: true);
    }

    private async Task EjecutarLoteAsync(List<ElementoDescarga> elementos, string nombreLote, bool esVideo, bool reintento)
    {
        var baseDir = esVideo ? _cfg.CarpetaVideo : _cfg.CarpetaMp3;
        var carpetaLote = Path.Combine(baseDir, nombreLote);
        try { Directory.CreateDirectory(carpetaLote); }
        catch (Exception ex)
        {
            MessageBox.Show(this, "No se pudo crear la carpeta:\n" + carpetaLote + "\n\n" + ex.Message, "MultiDownloader Pro",
                MessageBoxButton.OK, MessageBoxImage.Error);
            return;
        }

        var idx = CmbCalidad.SelectedIndex < 0 ? 1 : CmbCalidad.SelectedIndex;
        if (reintento) idx = esVideo ? _cfg.CalidadVideo : _cfg.CalidadAudio;
        var calidadAudio = CalidadesAudio[Math.Clamp(idx, 0, CalidadesAudio.Length - 1)];
        var alturaVideo = CalidadesVideo[Math.Clamp(idx, 0, CalidadesVideo.Length - 1)];
        var simultaneas = CmbSimultaneas.SelectedIndex + 1;
        var modoFinal = CmbFinal.SelectedIndex;
        var playlist = ChkPlaylist.IsChecked == true;
        var portada = ChkPortada.IsChecked == true;

        var tempLote = Path.Combine(Path.GetTempPath(), "MultiDownloaderPro", Guid.NewGuid().ToString("N")[..8]);
        Directory.CreateDirectory(tempLote);

        _ultimoLote = nombreLote;
        _ultimoEsVideo = esVideo;
        TxtGeneral.Text = "Preparando…";
        await PrepararSesionAsync();
        _cts = new CancellationTokenSource();
        var ct = _cts.Token;
        BloquearUI(true);
        BtnReintentar.Visibility = Visibility.Collapsed;
        ActualizarVacios();
        _timer.Start();
        Log($"── {(reintento ? "Reintento" : "Nuevo lote")}: «{nombreLote}» · {elementos.Count} elemento(s) · " +
            (esVideo ? $"video {(alturaVideo == 0 ? "mejor" : alturaVideo + "p")}" : $"audio {calidadAudio} kbps") +
            $" · {simultaneas} a la vez ──");
        Log("Guardando en: " + carpetaLote);

        var semaforo = new SemaphoreSlim(simultaneas);
        var n = 0;
        var tareas = elementos.Select(el =>
        {
            var temp = Path.Combine(tempLote, (Interlocked.Increment(ref n)).ToString());
            return Task.Run(async () =>
            {
                try
                {
                    await semaforo.WaitAsync(ct);
                    try
                    {
                        if (el.Quitado) return;
                        el.Cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
                        await DescargarElementoAsync(el, carpetaLote, temp, esVideo, calidadAudio, alturaVideo,
                            playlist, portada, el.Cts.Token);
                    }
                    finally { semaforo.Release(); }
                }
                catch (OperationCanceledException)
                {
                    Dispatcher.Invoke(() =>
                    {
                        if (el.ArchivosGenerados > 0) { el.Tipo = EstadoElemento.Listo; el.Estado = "Listo (parcial)"; }
                        else { el.Tipo = EstadoElemento.Cancelado; el.Estado = el.Quitado ? "Quitado de la lista" : "Cancelado"; }
                        el.Velocidad = ""; el.VelocidadBps = 0;
                    });
                }
                catch (Exception ex)
                {
                    Dispatcher.Invoke(() => { el.Tipo = EstadoElemento.Error; el.Estado = "Error: " + ex.Message; el.Velocidad = ""; });
                }
            });
        }).ToList();

        await Task.WhenAll(tareas);
        _timer.Stop();
        ActualizarGeneral();

        // ── Archivos finales del lote ──
        var archivos = Directory.Exists(carpetaLote)
            ? Directory.GetFiles(carpetaLote).Where(f => ExtensionesFinales.Contains(Path.GetExtension(f).ToLowerInvariant())).ToArray()
            : Array.Empty<string>();

        string? rutaZip = null;
        if (modoFinal >= 1 && archivos.Length > 0)
        {
            TxtGeneral.Text = $"Creando ZIP con {archivos.Length} archivo(s)…";
            rutaZip = Path.Combine(baseDir, nombreLote + ".zip");
            try
            {
                await Task.Run(() =>
                {
                    if (File.Exists(rutaZip)) File.Delete(rutaZip);
                    using var zip = ZipFile.Open(rutaZip, ZipArchiveMode.Create);
                    // MP3/MP4 ya vienen comprimidos: se guardan sin recomprimir para que sea rápido.
                    foreach (var f in archivos)
                        zip.CreateEntryFromFile(f, Path.GetFileName(f), CompressionLevel.NoCompression);
                });
                Log("ZIP creado: " + rutaZip);
                if (modoFinal == 2)
                {
                    try { Directory.Delete(carpetaLote, true); } catch { }
                    foreach (var el in elementos.Where(x => x.Tipo == EstadoElemento.Listo)) el.RutaArchivo = rutaZip;
                }
            }
            catch (Exception ex)
            {
                Log("ERROR al crear el ZIP: " + ex.Message);
                rutaZip = null;
            }
        }
        else if (archivos.Length == 0)
        {
            // carpeta vacía: no la dejamos tirada
            try { if (Directory.Exists(carpetaLote) && !Directory.EnumerateFileSystemEntries(carpetaLote).Any()) Directory.Delete(carpetaLote); } catch { }
        }

        try { Directory.Delete(tempLote, true); } catch { }

        var hayBloqueo = _huboBloqueo;
        _huboBloqueo = false;

        var ok = _cola.Count(x => x.Tipo == EstadoElemento.Listo);
        var mal = _cola.Count(x => x.Tipo == EstadoElemento.Error);
        var cancelados = _cola.Count(x => x.Tipo == EstadoElemento.Cancelado);
        BloquearUI(false);
        TxtVelocidad.Text = "—";
        BtnReintentar.Visibility = (mal + cancelados) > 0 ? Visibility.Visible : Visibility.Collapsed;

        if (archivos.Length > 0)
        {
            GuardarHistorial(nombreLote, esVideo, archivos.Length, mal,
                modoFinal == 2 ? baseDir : carpetaLote, rutaZip);

            var destinoTxt = modoFinal == 2 ? rutaZip ?? carpetaLote : carpetaLote;
            TxtGeneral.Text = $"¡Terminado! {archivos.Length} archivo(s) en «{nombreLote}»" + (mal > 0 ? $" · {mal} con error" : "");
            PrgGeneral.Value = 100;
            Log($"Terminado: {ok} bien, {mal} con error.");

            if (ChkAbrir.IsChecked == true)
            {
                if (modoFinal == 2 && rutaZip != null) Process.Start("explorer.exe", $"/select,\"{rutaZip}\"");
                else AbrirCarpeta(carpetaLote);
            }
            if (hayBloqueo) AvisoBloqueo();
            else if (mal > 0)
                MessageBox.Show(this,
                    $"Se descargaron {archivos.Length} archivo(s) en:\n{destinoTxt}\n\n{mal} enlace(s) fallaron. " +
                    "Puedes usar «Reintentar fallidos» o «Actualizar yt-dlp».",
                    "MultiDownloader Pro", MessageBoxButton.OK, MessageBoxImage.Information);

            if (!reintento && TxtLote.Text == _nombreAuto) NuevoNombreLote();
        }
        else
        {
            TxtGeneral.Text = ct.IsCancellationRequested ? "Cancelado." : "No se descargó ningún archivo.";
            if (hayBloqueo) AvisoBloqueo();
            else if (!ct.IsCancellationRequested && mal > 0)
                MessageBox.Show(this,
                    "No se pudo descargar ningún archivo.\n\nRevisa los enlaces o presiona «Actualizar yt-dlp» (YouTube cambia seguido).",
                    "MultiDownloader Pro", MessageBoxButton.OK, MessageBoxImage.Warning);
        }
    }

    private void GuardarHistorial(string nombre, bool esVideo, int ok, int mal, string carpeta, string? zip)
    {
        var existente = _historial.FirstOrDefault(h => h.Nombre == nombre && h.EsVideo == esVideo);
        if (existente != null) _historial.Remove(existente);
        _historial.Insert(0, new LoteHistorial
        {
            Nombre = nombre, EsVideo = esVideo, Fecha = DateTime.Now, Ok = ok, Errores = mal, Carpeta = carpeta, Zip = zip
        });
        LoteHistorial.Guardar(_historial);
        ActualizarVacios();
    }

    private async Task DescargarElementoAsync(ElementoDescarga el, string carpetaLote, string temp, bool esVideo,
        string calidadAudio, int alturaVideo, bool playlist, bool portada, CancellationToken ct, bool alturaExacta = false)
    {
        ct.ThrowIfCancellationRequested();
        Directory.CreateDirectory(temp);
        Dispatcher.Invoke(() => { el.Tipo = EstadoElemento.Descargando; el.Estado = "Conectando…"; });

        var esEnlace = el.Entrada.StartsWith("http://", StringComparison.OrdinalIgnoreCase)
                    || el.Entrada.StartsWith("https://", StringComparison.OrdinalIgnoreCase);
        var objetivo = esEnlace ? el.Entrada : "ytsearch1:" + el.Entrada;

        var args = new List<string>
        {
            "--newline", "--no-colors", "--encoding", "utf-8",
            "--no-mtime", "--windows-filenames", "--trim-filenames", "150",
            "--retries", "5", "--fragment-retries", "5",
            "--sleep-requests", "0.75",
            "--ffmpeg-location", Herramientas.CarpetaFfmpeg,
            // Los archivos a medio bajar quedan en temp; a la carpeta del lote solo llega el archivo terminado.
            "-P", "home:" + carpetaLote,
            "-P", "temp:" + temp,
            "-o", "%(title)s.%(ext)s",
            "--no-simulate",
            "--print", "before_dl:@@INFO@@%(title)s@@S@@%(duration_string|)s@@S@@%(id)s@@S@@%(extractor_key)s@@S@@%(thumbnail|)s",
            "--print", "after_move:@@ARCHIVO@@%(filepath)s",
        };

        if (esVideo)
        {
            var f = alturaExacta && alturaVideo > 0
                ? $"bv*[height={alturaVideo}]+ba/b[height={alturaVideo}]/bv*[height<={alturaVideo}]+ba/b"
                : alturaVideo > 0
                    ? $"bv*[height<={alturaVideo}]+ba/b[height<={alturaVideo}]/bv*+ba/b"
                    : "bv*+ba/b";
            var orden = alturaExacta || alturaVideo > 0 ? "vcodec:h264,res,acodec:m4a" : "res,vcodec:h264,acodec:m4a";
            args.AddRange(new[]
            {
                "-f", f,
                // Prioriza H.264 + AAC para que el MP4 se reproduzca en cualquier TV, celular o Windows.
                "-S", orden,
                "--merge-output-format", "mp4",
                "--remux-video", "mp4",
            });
            if (portada) args.AddRange(new[] { "--embed-metadata", "--embed-thumbnail", "--convert-thumbnails", "jpg" });
        }
        else
        {
            args.AddRange(new[] { "-f", "ba/b", "--extract-audio", "--audio-format", "mp3", "--audio-quality", calidadAudio + "K" });
            if (portada) args.AddRange(new[] { "--embed-thumbnail", "--embed-metadata", "--convert-thumbnails", "jpg" });
        }

        args.AddRange(ArgsSesion());

        args.Add(playlist && esEnlace ? "--yes-playlist" : "--no-playlist");
        args.Add("--");
        args.Add(objetivo);

        var psi = new ProcessStartInfo(Herramientas.RutaYtDlp)
        {
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            CreateNoWindow = true,
            StandardOutputEncoding = Encoding.UTF8,
            StandardErrorEncoding = Encoding.UTF8,
        };
        foreach (var a in args) psi.ArgumentList.Add(a);
        psi.Environment["PYTHONIOENCODING"] = "utf-8";
        psi.Environment["PYTHONUTF8"] = "1";

        int itemActual = 1, itemsTotal = 1, fase = 0;
        string? ultimoError = null;
        string tituloBase = "";

        double Total(double localPct) => Math.Min(100, ((itemActual - 1) * 100 + localPct) / Math.Max(1, itemsTotal));

        using var proc = new Process { StartInfo = psi, EnableRaisingEvents = true };

        void Procesar(string? linea)
        {
            if (string.IsNullOrWhiteSpace(linea)) return;

            if (linea.StartsWith("@@INFO@@"))
            {
                var p = linea["@@INFO@@".Length..].Split("@@S@@");
                tituloBase = p.ElementAtOrDefault(0) ?? "";
                var dur = p.ElementAtOrDefault(1) ?? "";
                var id = p.ElementAtOrDefault(2) ?? "";
                var ext = p.ElementAtOrDefault(3) ?? "";
                var thumb = p.ElementAtOrDefault(4) ?? "";
                string? mini = ext.Equals("Youtube", StringComparison.OrdinalIgnoreCase) && id.Length > 0
                    ? $"https://i.ytimg.com/vi/{id}/mqdefault.jpg"
                    : (thumb.StartsWith("http") && !thumb.Contains(".webp") ? thumb : null);
                fase = 0;
                Dispatcher.Invoke(() =>
                {
                    el.Titulo = itemsTotal > 1 ? $"{tituloBase}  ({itemActual}/{itemsTotal})" : tituloBase;
                    el.Duracion = dur;
                    if (mini != null) el.Miniatura = mini;
                    el.Tipo = EstadoElemento.Descargando;
                    el.Estado = "Descargando…";
                });
                return;
            }
            if (linea.StartsWith("@@ARCHIVO@@"))
            {
                var ruta = linea["@@ARCHIVO@@".Length..].Trim();
                el.ArchivosGenerados++;
                el.RutaArchivo = ruta;
                try { el.BytesGenerados += new FileInfo(ruta).Length; } catch { }
                Log("✔ " + Path.GetFileName(ruta));
                return;
            }

            var mItem = RxItem.Match(linea);
            if (mItem.Success)
            {
                itemActual = int.Parse(mItem.Groups[1].Value);
                itemsTotal = int.Parse(mItem.Groups[2].Value);
                return;
            }

            if (linea.StartsWith("[download] Destination:")) { fase++; return; }

            var m = RxProgreso.Match(linea);
            if (m.Success && double.TryParse(m.Groups[1].Value, NumberStyles.Float, CultureInfo.InvariantCulture, out var pct))
            {
                // Audio: bajar 0-85 %, convertir 85-100 %.
                // Video: imagen 0-72 %, sonido 72-92 %, unir 92-100 %.
                double local = esVideo
                    ? (fase <= 1 ? pct * 0.72 : 72 + pct * 0.20)
                    : pct * 0.85;
                var tam = m.Groups[2].Success ? m.Groups[2].Value.Replace(" ", "") : "";
                var vel = m.Groups[3].Success ? m.Groups[3].Value.Replace(" ", "") : "";
                var eta = m.Groups[4].Success ? m.Groups[4].Value : "";
                var bps = ABytes(vel);
                var parte = esVideo ? (fase <= 1 ? "Video" : "Sonido") : "Audio";
                Dispatcher.Invoke(() =>
                {
                    el.Progreso = Total(local);
                    el.VelocidadBps = bps;
                    el.Velocidad = bps > 0 ? "↓ " + Tamano(bps) + "/s" : "";
                    el.Estado = $"{parte}: {pct:0}%" + (tam.Length > 0 ? $"  de {TamanoTexto(tam)}" : "") +
                                (eta.Length > 0 && eta != "Unknown" ? $"  ·  faltan {eta}" : "");
                });
                return;
            }

            if (linea.StartsWith("[ExtractAudio]"))
            {
                Dispatcher.Invoke(() =>
                {
                    el.Tipo = EstadoElemento.Convirtiendo; el.Estado = "Convirtiendo a MP3…";
                    el.Progreso = Total(90); el.Velocidad = ""; el.VelocidadBps = 0;
                });
                return;
            }
            if (linea.StartsWith("[Merger]") || linea.StartsWith("[VideoRemuxer]") || linea.StartsWith("[VideoConvertor]"))
            {
                Dispatcher.Invoke(() =>
                {
                    el.Tipo = EstadoElemento.Convirtiendo; el.Estado = "Uniendo video y sonido…";
                    el.Progreso = Total(94); el.Velocidad = ""; el.VelocidadBps = 0;
                });
                return;
            }
            if (linea.StartsWith("[EmbedThumbnail]") || linea.StartsWith("[Metadata]"))
            {
                Dispatcher.Invoke(() => el.Estado = "Poniendo portada y datos…");
                return;
            }
            if (linea.StartsWith("ERROR:"))
            {
                ultimoError = linea[6..].Trim();
                Log($"✖ {el.Entrada}: {ultimoError}");
            }
        }

        proc.OutputDataReceived += (_, d) => Procesar(d.Data);
        proc.ErrorDataReceived += (_, d) => Procesar(d.Data);

        proc.Start();
        proc.BeginOutputReadLine();
        proc.BeginErrorReadLine();

        try
        {
            await proc.WaitForExitAsync(ct);
        }
        catch (OperationCanceledException)
        {
            try { if (!proc.HasExited) proc.Kill(entireProcessTree: true); } catch { }
            throw;
        }

        Dispatcher.Invoke(() =>
        {
            el.Velocidad = ""; el.VelocidadBps = 0;
            if (el.ArchivosGenerados > 0)
            {
                el.Tipo = EstadoElemento.Listo;
                el.Progreso = 100;
                var tam = el.BytesGenerados > 0 ? "  ·  " + Tamano(el.BytesGenerados) : "";
                el.Estado = el.ArchivosGenerados > 1
                    ? $"100% completado  ·  {el.ArchivosGenerados} archivos{tam}" + (ultimoError != null ? " (algunos fallaron)" : "")
                    : $"100% completado{tam}";
                if (el.ArchivosGenerados > 1) el.Titulo = tituloBase.Length > 0 && itemsTotal > 1
                    ? $"Playlist: {el.ArchivosGenerados} de {itemsTotal}" : el.Titulo;
            }
            else
            {
                el.Tipo = EstadoElemento.Error;
                el.Estado = "Error: " + TraducirError(ultimoError ?? $"yt-dlp terminó con código {proc.ExitCode}");
                if (EsBloqueoBot(ultimoError)) _huboBloqueo = true;
            }
        });
    }

    private void MostrarCookiesArchivo()
    {
        var usar = _cfg.Navegador == 6 && !string.IsNullOrEmpty(_cfg.CookiesArchivo);
        TxtCookiesArchivo.Visibility = usar ? Visibility.Visible : Visibility.Collapsed;
        if (usar) TxtCookiesArchivo.Text = "Usando: " + _cfg.CookiesArchivo +
            (File.Exists(_cfg.CookiesArchivo) ? "" : "   (¡el archivo ya no existe!)");
    }

    private IEnumerable<string> ArgsSesion()
    {
        var a = new List<string>();
        // Deno resuelve los "retos" de JavaScript de YouTube
        if (Herramientas.HayDeno) a.AddRange(new[] { "--js-runtimes", "deno:" + Herramientas.RutaDeno });
        if (_cfg.Navegador == 7 && File.Exists(SesionYouTube.ArchivoCookies))
            a.AddRange(new[] { "--cookies", SesionYouTube.ArchivoCookies });
        else if (_cfg.Navegador == 6 && File.Exists(_cfg.CookiesArchivo))
            a.AddRange(new[] { "--cookies", _cfg.CookiesArchivo! });
        else
        {
            var navegador = _cfg.Navegador switch { 1 => "firefox", 2 => "chrome", 3 => "edge", 4 => "brave", 5 => "opera", _ => null };
            if (navegador != null) a.AddRange(new[] { "--cookies-from-browser", navegador });
        }
        return a;
    }

    private static bool EsBloqueoBot(string? e) =>
        e != null && (e.Contains("not a bot", StringComparison.OrdinalIgnoreCase) ||
                      (e.Contains("confirm you", StringComparison.OrdinalIgnoreCase) && !e.Contains("age", StringComparison.OrdinalIgnoreCase)));

    private bool _huboBloqueo;
    private bool _avisoBloqueoMostrado;

    /// <summary>Explica qué hacer cuando YouTube pide "confirmar que no eres un robot".</summary>
    private void AvisoBloqueo()
    {
        if (_avisoBloqueoMostrado) return;
        _avisoBloqueoMostrado = true;
        var conSesion = _cfg.Navegador == 7 && File.Exists(SesionYouTube.ArchivoCookies);
        var r = MessageBox.Show(this,
            "YouTube bloqueó por un rato las descargas desde tu internet (pide «confirmar que no eres un robot»).\n" +
            "Pasa cuando se bajan muchos videos seguidos desde la misma conexión.\n\n" +
            (conSesion
                ? "Ya tienes la sesión de YouTube iniciada en el programa. Prueba bajar las descargas simultáneas a 1 o 2, " +
                  "o vuelve a iniciar sesión (Ajustes → Cuenta de YouTube).\n\n¿Abrir la ventana de inicio de sesión?"
                : "La solución: inicia sesión en YouTube DENTRO del programa (una sola vez). " +
                  "El programa mantiene la sesión al día solo.\n\n¿Iniciar sesión ahora?"),
            "YouTube pidió verificación", MessageBoxButton.YesNo, MessageBoxImage.Warning);
        if (r == MessageBoxResult.Yes)
        {
            CerrarBusqueda();
            _ = AbrirVentanaSesionAsync();
        }
    }

    // ═════════════════════════ Sesión de YouTube dentro del programa ═════════════════════════

    private void BtnSesionEntrar_Click(object sender, RoutedEventArgs e) => _ = AbrirVentanaSesionAsync();

    private void SesionLateral_Click(object sender, System.Windows.Input.MouseButtonEventArgs e) => NavAjustes.IsChecked = true;

    private async Task AbrirVentanaSesionAsync()
    {
        if (!SesionYouTube.HayWebView2)
        {
            MessageBox.Show(this,
                "Falta «Microsoft Edge WebView2 Runtime» en esta PC (normalmente ya viene con Windows 10/11).\n\n" +
                "Descárgalo gratis desde la página de Microsoft buscando «WebView2 Runtime» e instálalo.",
                "MultiDownloader Pro", MessageBoxButton.OK, MessageBoxImage.Warning);
            return;
        }
        var v = new VentanaSesion { Owner = this };
        v.ShowDialog();
        if (v.SesionIniciada)
        {
            TxtSesionEstado.Text = "Guardando la sesión…";
            if (await SesionYouTube.ExportarAsync(forzarRefresco: true))
            {
                _cfg.Navegador = 7;
                _cfg.Guardar();
                _listo = false;
                CmbNavegador.SelectedIndex = 7;
                _listo = true;
                MostrarCookiesArchivo();
                _avisoBloqueoMostrado = false;
                Log("Sesión de YouTube iniciada dentro del programa ✔");
            }
        }
        await RevisarSesionAsync();
    }

    private async void BtnSesionSalir_Click(object sender, RoutedEventArgs e)
    {
        if (MessageBox.Show(this, "¿Cerrar la sesión de YouTube en el programa?", "MultiDownloader Pro",
                MessageBoxButton.YesNo, MessageBoxImage.Question) != MessageBoxResult.Yes) return;
        await SesionYouTube.CerrarSesionAsync();
        if (_cfg.Navegador == 7)
        {
            _cfg.Navegador = 0;
            _cfg.Guardar();
            _listo = false;
            CmbNavegador.SelectedIndex = 0;
            _listo = true;
        }
        Log("Sesión de YouTube cerrada.");
        await RevisarSesionAsync();
    }

    private async Task RevisarSesionAsync()
    {
        var activa = false;
        if (SesionYouTube.HayWebView2 && Directory.Exists(SesionYouTube.CarpetaNavegador))
            activa = await SesionYouTube.HaySesionAsync();
        var verde = new System.Windows.Media.SolidColorBrush(System.Windows.Media.Color.FromRgb(0x22, 0xC5, 0x5E));
        var gris = new System.Windows.Media.SolidColorBrush(System.Windows.Media.Color.FromRgb(0x8A, 0x96, 0xAD));
        PuntoSesion.Fill = PuntoSesionLateral.Fill = activa ? verde : gris;
        TxtSesionEstado.Text = activa
            ? (_cfg.Navegador == 7 ? "Sesión iniciada y en uso ✔" : "Sesión iniciada (elige «Cuenta de YouTube dentro del programa» abajo para usarla)")
            : "Sin sesión";
        TxtSesionLateral.Text = activa && _cfg.Navegador == 7 ? "YouTube: sesión activa" : "YouTube: sin sesión";
        TxtBtnSesion.Text = activa ? "Ver / cambiar cuenta" : "Iniciar sesión en YouTube";
        BtnSesionSalir.Visibility = activa ? Visibility.Visible : Visibility.Collapsed;
    }

    /// <summary>Antes de usar yt-dlp: renueva y exporta las cookies de la sesión interna.</summary>
    private async Task PrepararSesionAsync()
    {
        if (_cfg.Navegador != 7) return;
        if (!await SesionYouTube.ExportarAsync())
        {
            Log("⚠ La sesión de YouTube del programa se cerró o venció. Vuelve a iniciar sesión en Ajustes.");
            await RevisarSesionAsync();
        }
    }

    private static string TraducirError(string e)
    {
        var x = e.ToLowerInvariant();
        if (x.Contains("unsupported url")) return "ese enlace no es compatible";
        if (x.Contains("private video")) return "el video es privado";
        if (x.Contains("sign in to confirm your age") || x.Contains("age-restricted")) return "el video pide confirmar la edad (necesita cuenta)";
        if (x.Contains("video unavailable") || x.Contains("not available")) return "el video no está disponible";
        if (EsBloqueoBot(e)) return "YouTube pidió verificar que no eres un robot (muchas descargas seguidas). Usa la sesión de Firefox en Ajustes o espera un rato";
        if (x.Contains("could not copy") && x.Contains("cookie")) return "no se pudo leer la sesión del navegador: ciérralo y vuelve a intentar (o usa Firefox)";
        if (x.Contains("failed to decrypt") || x.Contains("dpapi")) return "Windows bloqueó la sesión de ese navegador; en Ajustes elige Firefox";
        if (x.Contains("login required") || x.Contains("log in") || x.Contains("--cookies"))
            return "este video pide iniciar sesión: en Ajustes elige el navegador donde tienes tu cuenta abierta";
        if (x.Contains("sign in to confirm") || x.Contains("bot")) return "YouTube pidió verificación; presiona «Actualizar yt-dlp» y espera un rato";
        if (x.Contains("http error 403")) return "acceso bloqueado (403); presiona «Actualizar yt-dlp»";
        if (x.Contains("requested format is not available")) return "no hay esa calidad para este video; prueba otra";
        if (x.Contains("unable to download") || x.Contains("timed out") || x.Contains("getaddrinfo")) return "problema de conexión a internet";
        return e;
    }

    // ═════════════════════════ Utilidades ═════════════════════════

    private static double ABytes(string s)
    {
        var m = Regex.Match(s, @"([\d\.]+)([KMGT]?)i?B");
        if (!m.Success || !double.TryParse(m.Groups[1].Value, NumberStyles.Float, CultureInfo.InvariantCulture, out var v)) return 0;
        return m.Groups[2].Value switch { "K" => v * 1024, "M" => v * 1024 * 1024, "G" => v * 1024 * 1024 * 1024, "T" => v * Math.Pow(1024, 4), _ => v };
    }

    private static string Tamano(double bytes)
    {
        string[] u = { "B", "KB", "MB", "GB" };
        var i = 0;
        while (bytes >= 1024 && i < u.Length - 1) { bytes /= 1024; i++; }
        return bytes.ToString(i == 0 ? "0" : "0.0", CultureInfo.InvariantCulture) + " " + u[i];
    }

    private static string TamanoTexto(string ytdlp) => Tamano(ABytes(ytdlp));

    private void ActualizarGeneral()
    {
        ActualizarContadores();
        if (_cola.Count == 0) return;
        var terminados = _cola.Count(x => x.Tipo is EstadoElemento.Listo or EstadoElemento.Error or EstadoElemento.Cancelado);
        PrgGeneral.Value = _cola.Average(x => x.Tipo is EstadoElemento.Error or EstadoElemento.Cancelado ? 100 : x.Progreso);
        if (_trabajando)
        {
            var vel = _cola.Where(x => x.Activo).Sum(x => x.VelocidadBps);
            TxtVelocidad.Text = vel > 0 ? "↓ " + Tamano(vel) + "/s" : "—";
            TxtGeneral.Text = $"Progreso general: {terminados} de {_cola.Count} completadas  (puede tardar, no cierres el programa)";
        }
    }

    private void ActualizarContadores()
    {
        TxtListaTitulo.Text = $"Lista de descargas ({(_cola.Count > 0 ? _cola.Count : LeerEntradas().Count)})";
        TxtOk.Text = _cola.Count(x => x.Tipo == EstadoElemento.Listo).ToString();
        TxtMal.Text = _cola.Count(x => x.Tipo == EstadoElemento.Error).ToString();
        var terminados = _cola.Count(x => x.Tipo is EstadoElemento.Listo or EstadoElemento.Error or EstadoElemento.Cancelado);
        TxtTotal.Text = _cola.Count > 0 ? $"·  {terminados}/{_cola.Count}" : "";
    }

    private void ActualizarVacios()
    {
        TxtVacio.Visibility = _cola.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        TxtHistVacio.Visibility = _historial.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
    }

    private void BloquearUI(bool bloquear, bool permitirCancelar = true)
    {
        _trabajando = bloquear;
        BtnDescargar.IsEnabled = !bloquear;
        BtnActualizar.IsEnabled = !bloquear;
        BtnCancelar.IsEnabled = bloquear && permitirCancelar;
        BtnLimpiar.IsEnabled = !bloquear;
        TxtEnlaces.IsReadOnly = bloquear;
        TxtLote.IsEnabled = BtnCambiarCarpeta.IsEnabled = !bloquear;
        RbAudio.IsEnabled = RbVideo.IsEnabled = !bloquear;
        CmbCalidad.IsEnabled = CmbSimultaneas.IsEnabled = CmbFinal.IsEnabled = !bloquear;
        ChkPlaylist.IsEnabled = ChkPortada.IsEnabled = !bloquear;
    }

    private void BtnCancelar_Click(object sender, RoutedEventArgs e)
    {
        _cts?.Cancel();
        BtnCancelar.IsEnabled = false;
        TxtGeneral.Text = "Cancelando…";
    }

    private void Window_Closing(object? sender, System.ComponentModel.CancelEventArgs e)
    {
        if (!_trabajando && !_indTrabajando) return;
        var r = MessageBox.Show(this, "Hay descargas en curso. ¿Salir de todos modos?", "MultiDownloader Pro",
            MessageBoxButton.YesNo, MessageBoxImage.Question);
        if (r == MessageBoxResult.No) { e.Cancel = true; return; }
        _cts?.Cancel();
        _indCts?.Cancel();
    }

    private void BtnHistCarpeta_Click(object sender, RoutedEventArgs e)
    {
        if ((sender as FrameworkElement)?.DataContext is LoteHistorial h && Directory.Exists(h.Carpeta)) AbrirCarpeta(h.Carpeta);
    }

    private void BtnHistZip_Click(object sender, RoutedEventArgs e)
    {
        if ((sender as FrameworkElement)?.DataContext is LoteHistorial h && h.Zip != null && File.Exists(h.Zip))
            Process.Start("explorer.exe", $"/select,\"{h.Zip}\"");
    }

    private void BtnBorrarHistorial_Click(object sender, RoutedEventArgs e)
    {
        if (_historial.Count == 0) return;
        if (MessageBox.Show(this, "¿Limpiar la lista de completados?\n(Tus archivos NO se borran.)", "MultiDownloader Pro",
                MessageBoxButton.YesNo, MessageBoxImage.Question) != MessageBoxResult.Yes) return;
        _historial.Clear();
        LoteHistorial.Guardar(_historial);
        ActualizarVacios();
    }

    private static void AbrirCarpeta(string carpeta)
    {
        try { Process.Start(new ProcessStartInfo("explorer.exe", $"\"{carpeta}\"") { UseShellExecute = true }); } catch { }
    }

    private void Log(string texto)
    {
        Dispatcher.BeginInvoke(() =>
        {
            TxtLog.AppendText($"[{DateTime.Now:HH:mm:ss}] {texto}{Environment.NewLine}");
            TxtLog.ScrollToEnd();
        });
    }
}
