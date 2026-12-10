using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Text;
using System.Text.Json;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media.Imaging;
using Microsoft.Win32;

namespace MultiDownloaderPro;

/// <summary>Página "Descarga individual": analiza un enlace y deja elegir la calidad exacta.</summary>
public partial class MainWindow
{
    private const string CarpetaIndividual = "Descargas individuales";

    private ElementoDescarga? _ind;
    private CancellationTokenSource? _indCts;
    private bool _indTrabajando;
    private string? _indEntrada;
    private string _indTitulo = "";

    private bool IndEsVideo => RbIndVideo.IsChecked == true;
    private string IndCarpeta => Path.Combine(IndEsVideo ? _cfg.CarpetaVideo : _cfg.CarpetaMp3, CarpetaIndividual);

    // ───────────── Barra de enlace ─────────────

    private void TxtUrl_TextChanged(object sender, TextChangedEventArgs e)
    {
        var vacio = TxtUrl.Text.Length == 0;
        PhUrl.Visibility = vacio ? Visibility.Visible : Visibility.Collapsed;
        BtnUrlLimpiar.Visibility = vacio ? Visibility.Collapsed : Visibility.Visible;
        TxtBtnAnalizar.Text = vacio || EsEnlace(TxtUrl.Text.Trim()) ? "Analizar" : "Buscar";
    }

    private void TxtUrl_KeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Enter) BtnAnalizar_Click(sender, e);
    }

    private void BtnUrlLimpiar_Click(object sender, RoutedEventArgs e)
    {
        TxtUrl.Clear();
        TxtUrl.Focus();
    }

    // ───────────── Analizar ─────────────

    private async void BtnAnalizar_Click(object sender, RoutedEventArgs e)
    {
        var entrada = TxtUrl.Text.Trim();
        if (entrada.Length == 0 || _indTrabajando || !BtnAnalizar.IsEnabled) return;
        if (!EsEnlace(entrada))
        {
            // Es un nombre de canción: mostrar resultados de YouTube para elegir
            AbrirBusqueda(entrada, modoLote: false);
            return;
        }
        if (!Herramientas.TodoListo)
        {
            await PrepararHerramientasAsync();
            if (!Herramientas.HayYtDlp) return;
        }

        BtnAnalizar.IsEnabled = false;
        PanelIndResultado.Visibility = Visibility.Collapsed;
        PanelIndVacio.Visibility = Visibility.Visible;
        MensajeInd("\uE721", "Analizando… buscando las calidades disponibles");

        var objetivo = entrada;
        await PrepararSesionAsync();

        try
        {
            var (json, error) = await Task.Run(() => EjecutarJson(objetivo));
            if (json == null)
            {
                MensajeInd("\uE783", "No se pudo analizar: " + TraducirError(error ?? "sin respuesta"));
                Log("✖ Análisis: " + error);
                if (EsBloqueoBot(error)) AvisoBloqueo();
                return;
            }
            MostrarAnalisis(json.Value);
        }
        catch (Exception ex)
        {
            MensajeInd("\uE783", "No se pudo analizar: " + ex.Message);
        }
        finally
        {
            BtnAnalizar.IsEnabled = true;
        }
    }

    private void MensajeInd(string icono, string texto)
    {
        TxtIndVacio.Inlines.Clear();
        TxtIndVacio.Inlines.Add(new System.Windows.Documents.Run(icono)
        {
            FontFamily = (System.Windows.Media.FontFamily)FindResource("Iconos"), FontSize = 34
        });
        TxtIndVacio.Inlines.Add(new System.Windows.Documents.LineBreak());
        TxtIndVacio.Inlines.Add(new System.Windows.Documents.Run(texto));
    }

    /// <summary>Ejecuta yt-dlp -J y devuelve la información del video.</summary>
    private (JsonElement? json, string? error) EjecutarJson(string objetivo)
    {
        var psi = new ProcessStartInfo(Herramientas.RutaYtDlp)
        {
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            CreateNoWindow = true,
            StandardOutputEncoding = Encoding.UTF8,
            StandardErrorEncoding = Encoding.UTF8,
        };
        foreach (var a in new[] { "-J", "--no-playlist", "--no-warnings", "--encoding", "utf-8" }) psi.ArgumentList.Add(a);
        foreach (var a in ArgsSesion()) psi.ArgumentList.Add(a);
        psi.ArgumentList.Add("--");
        psi.ArgumentList.Add(objetivo);
        psi.Environment["PYTHONIOENCODING"] = "utf-8";
        psi.Environment["PYTHONUTF8"] = "1";

        using var p = Process.Start(psi)!;
        var errTask = p.StandardError.ReadToEndAsync();
        var salida = p.StandardOutput.ReadToEnd();
        p.WaitForExit();
        var err = errTask.Result;
        var linea = err.Split('\n').LastOrDefault(l => l.StartsWith("ERROR:"));
        var mensajeError = (linea?[6..] ?? err).Trim();
        // Cuando YouTube rechaza el video, yt-dlp imprime "null" en vez del JSON
        if (string.IsNullOrWhiteSpace(salida) || salida.Trim() == "null")
            return (null, mensajeError.Length > 0 ? mensajeError : "yt-dlp no devolvió información del video");
        JsonElement raiz;
        try { raiz = JsonDocument.Parse(salida).RootElement.Clone(); }
        catch { return (null, mensajeError.Length > 0 ? mensajeError : "respuesta inválida de yt-dlp"); }
        if (raiz.ValueKind != JsonValueKind.Object)
            return (null, mensajeError.Length > 0 ? mensajeError : "yt-dlp no devolvió información del video");
        // Búsqueda por nombre: viene como "playlist" con un resultado
        if (Txt(raiz, "_type") == "playlist" && raiz.TryGetProperty("entries", out var ent) &&
            ent.ValueKind == JsonValueKind.Array && ent.GetArrayLength() > 0)
        {
            if (ent[0].ValueKind != JsonValueKind.Object) return (null, "no se encontró ningún resultado");
            raiz = ent[0].Clone();
        }
        return (raiz, null);
    }

    private void MostrarAnalisis(JsonElement v)
    {
        _indTitulo = Txt(v, "title") ?? "Sin título";
        _indEntrada = Txt(v, "webpage_url") ?? Txt(v, "original_url") ?? TxtUrl.Text.Trim();
        var duracion = Num(v, "duration") ?? 0;
        var id = Txt(v, "id") ?? "";
        var sitio = Txt(v, "extractor_key") ?? Txt(v, "extractor") ?? "";

        TxtIndTitulo.Text = _indTitulo;
        TxtIndSitio.Text = sitio.ToLowerInvariant() switch
        {
            "youtube" => "YouTube", "tiktok" => "TikTok", "facebook" => "Facebook", "instagram" => "Instagram",
            "soundcloud" => "SoundCloud", "twitter" => "X (Twitter)", "vimeo" => "Vimeo", "" => "Video", _ => sitio
        };
        TxtIndDur.Text = Txt(v, "duration_string") ?? "";
        BadgeIndDur.Visibility = TxtIndDur.Text.Length > 0 ? Visibility.Visible : Visibility.Collapsed;

        var partes = new List<string>();
        var canal = Txt(v, "channel") ?? Txt(v, "uploader");
        if (!string.IsNullOrEmpty(canal)) partes.Add(canal);
        if (Num(v, "view_count") is double vistas) partes.Add(Vistas(vistas));
        if (Txt(v, "upload_date") is string f && f.Length == 8)
            partes.Add($"{f[6..8]}/{f[4..6]}/{f[..4]}");
        TxtIndCanal.Text = string.Join("  ·  ", partes);

        // Miniatura
        string? mini = sitio.Equals("Youtube", StringComparison.OrdinalIgnoreCase) && id.Length > 0
            ? $"https://i.ytimg.com/vi/{id}/hqdefault.jpg"
            : null;
        if (mini == null)
        {
            var t = Txt(v, "thumbnail");
            if (t != null && t.StartsWith("http") && !t.Contains(".webp")) mini = t;
            else if (v.TryGetProperty("thumbnails", out var ths) && ths.ValueKind == JsonValueKind.Array)
                mini = ths.EnumerateArray().Reverse().Select(x => Txt(x, "url"))
                          .FirstOrDefault(u => u != null && u.StartsWith("http") && !u.Contains(".webp"));
        }
        ImgInd.Source = null;
        if (mini != null)
            try { ImgInd.Source = new BitmapImage(new Uri(mini)); } catch { }

        // ── Calidades de video ──
        var videos = new List<(int alto, double fps, string vcodec, double? tam, double tbr, bool conAudio)>();
        double? tamAudio = null;
        double mejorTbrAudio = -1;
        if (v.TryGetProperty("formats", out var fmts) && fmts.ValueKind == JsonValueKind.Array)
        {
            foreach (var fm in fmts.EnumerateArray())
            {
                var vc = Txt(fm, "vcodec") ?? "none";
                var ac = Txt(fm, "acodec") ?? "none";
                var tam = Num(fm, "filesize") ?? Num(fm, "filesize_approx");
                var tbr = Num(fm, "tbr") ?? 0;
                if (tam == null && tbr > 0 && duracion > 0) tam = tbr * 125 * duracion;
                var alto = (int)(Num(fm, "height") ?? 0);

                if (vc != "none" && alto > 0)
                    videos.Add((alto, Num(fm, "fps") ?? 0, vc, tam, tbr, ac != "none"));
                else if (vc == "none" && ac != "none")
                {
                    var puntos = tbr + ((Txt(fm, "ext") == "m4a") ? 10000 : 0);
                    if (puntos > mejorTbrAudio) { mejorTbrAudio = puntos; tamAudio = tam; }
                }
            }
        }

        CmbIndVideo.Items.Clear();
        foreach (var g in videos.GroupBy(x => x.alto).OrderByDescending(g => g.Key))
        {
            var h = g.Key;
            var rep = h <= 1080 && g.Any(x => x.vcodec.StartsWith("avc1"))
                ? g.Where(x => x.vcodec.StartsWith("avc1")).OrderByDescending(x => x.tbr).First()
                : g.OrderByDescending(x => x.tbr).First();
            var fps = g.Max(x => x.fps);
            double? total = rep.tam == null ? null : rep.tam + (rep.conAudio ? 0 : (tamAudio ?? 0));
            var texto = $"{h}p{(fps > 30 ? ((int)Math.Round(fps)).ToString() : "")}{NombreResolucion(h)}" +
                        (total is double t ? $"   ·   ~{Tamano(t)}" : "");
            CmbIndVideo.Items.Add(new ComboBoxItem { Content = texto, Tag = h });
        }
        var hayVideo = CmbIndVideo.Items.Count > 0;
        if (hayVideo)
        {
            // Por defecto: 1080p o la más alta por debajo; si no, la primera
            var idx = CmbIndVideo.Items.Cast<ComboBoxItem>().ToList().FindIndex(i => (int)i.Tag <= 1080);
            CmbIndVideo.SelectedIndex = idx >= 0 ? idx : 0;
        }
        else
        {
            CmbIndVideo.Items.Add(new ComboBoxItem { Content = "Este enlace no tiene video", Tag = 0 });
            CmbIndVideo.SelectedIndex = 0;
        }
        RbIndVideo.IsEnabled = CmbIndVideo.IsEnabled = hayVideo;

        // ── Calidades de audio (MP3) ──
        CmbIndAudio.Items.Clear();
        foreach (var (kbps, nombre) in new[] { ("320", "320 kbps (máxima)"), ("256", "256 kbps (alta)"), ("192", "192 kbps (recomendado)"), ("128", "128 kbps (liviano)") })
        {
            var t = duracion > 0 ? $"   ·   ~{Tamano(double.Parse(kbps) * 125 * duracion)}" : "";
            CmbIndAudio.Items.Add(new ComboBoxItem { Content = nombre + t, Tag = kbps });
        }
        CmbIndAudio.SelectedIndex = 2;

        if (!hayVideo) RbIndAudio.IsChecked = true;
        ActualizarIndOpciones();

        PanelIndProgreso.Visibility = Visibility.Collapsed;
        PanelIndVacio.Visibility = Visibility.Collapsed;
        PanelIndResultado.Visibility = Visibility.Visible;
        PanelIndResultado.ScrollToTop();
        Log($"Analizado: {_indTitulo} ({videos.Select(x => x.alto).Distinct().Count()} calidades de video)");
    }

    private static string NombreResolucion(int h) => h switch
    {
        >= 4320 => " (8K)",
        >= 2160 => " (4K Ultra HD)",
        >= 1440 => " (2K)",
        >= 1080 => " (Full HD)",
        >= 720 => " (HD)",
        _ => ""
    };

    private static string Vistas(double n) => n switch
    {
        >= 1_000_000_000 => (n / 1_000_000_000).ToString("0.#", CultureInfo.InvariantCulture) + " mil M de vistas",
        >= 1_000_000 => (n / 1_000_000).ToString("0.#", CultureInfo.InvariantCulture) + " M de vistas",
        >= 1_000 => (n / 1_000).ToString("0.#", CultureInfo.InvariantCulture) + " mil vistas",
        _ => $"{n:0} vistas"
    };

    private static string? Txt(JsonElement e, string p) =>
        e.TryGetProperty(p, out var x) && x.ValueKind == JsonValueKind.String ? x.GetString() : null;

    private static double? Num(JsonElement e, string p) =>
        e.TryGetProperty(p, out var x) && x.ValueKind == JsonValueKind.Number ? x.GetDouble() : null;

    // ───────────── Opciones ─────────────

    private void CajaIndVideo_Click(object sender, MouseButtonEventArgs e) { if (RbIndVideo.IsEnabled && !_indTrabajando) RbIndVideo.IsChecked = true; }
    private void CajaIndAudio_Click(object sender, MouseButtonEventArgs e) { if (RbIndAudio.IsEnabled && !_indTrabajando) RbIndAudio.IsChecked = true; }

    private void RbInd_Checked(object sender, RoutedEventArgs e) => ActualizarIndOpciones();

    private void ActualizarIndOpciones()
    {
        if (CajaIndAudio == null || TxtIndDestino == null) return;
        CajaIndVideo.SetResourceReference(System.Windows.Controls.Border.BorderBrushProperty, IndEsVideo ? "Accent" : "Line");
        CajaIndAudio.SetResourceReference(System.Windows.Controls.Border.BorderBrushProperty, IndEsVideo ? "Line" : "Accent");
        CajaIndVideo.SetResourceReference(System.Windows.Controls.Border.BackgroundProperty, IndEsVideo ? "AccentSoft" : "BgCard");
        CajaIndAudio.SetResourceReference(System.Windows.Controls.Border.BackgroundProperty, IndEsVideo ? "BgCard" : "AccentSoft");
        ChkIndPortada.Content = IndEsVideo ? "Poner portada y datos al video" : "Poner portada y datos (título, artista)";
        TxtIndDestino.Text = IndCarpeta;
        TxtIndDestino.ToolTip = IndCarpeta;
    }

    private void BtnIndCambiar_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new OpenFolderDialog { Title = IndEsVideo ? "Carpeta para los videos (MP4)" : "Carpeta para la música (MP3)" };
        if (dlg.ShowDialog(this) != true) return;
        if (IndEsVideo) _cfg.CarpetaVideo = dlg.FolderName; else _cfg.CarpetaMp3 = dlg.FolderName;
        _cfg.Guardar();
        ActualizarIndOpciones();
        ActualizarDestino();
        RefrescarAjustes();
    }

    private void BtnIndAbrirDestino_Click(object sender, RoutedEventArgs e)
    {
        Directory.CreateDirectory(IndCarpeta);
        AbrirCarpeta(IndCarpeta);
    }

    // ───────────── Descargar ─────────────

    private async void BtnIndDescargar_Click(object sender, RoutedEventArgs e)
    {
        if (_indTrabajando || _indEntrada == null) return;
        var esVideo = IndEsVideo;
        var altura = esVideo && CmbIndVideo.SelectedItem is ComboBoxItem cv ? (int)cv.Tag : 0;
        var kbps = CmbIndAudio.SelectedItem is ComboBoxItem ca ? (string)ca.Tag : "192";
        var portada = ChkIndPortada.IsChecked == true;
        var carpeta = IndCarpeta;
        try { Directory.CreateDirectory(carpeta); }
        catch (Exception ex)
        {
            MessageBox.Show(this, "No se pudo crear la carpeta:\n" + carpeta + "\n\n" + ex.Message, "MultiDownloader Pro");
            return;
        }

        var meta = esVideo ? $"MP4  ·  {altura}p" : $"MP3  ·  {kbps} kbps";
        _ind = new ElementoDescarga(_indEntrada, meta) { Titulo = _indTitulo };
        PanelIndProgreso.DataContext = _ind;
        PanelIndProgreso.Visibility = Visibility.Visible;

        _indTrabajando = true;
        _indCts = new CancellationTokenSource();
        _ind.Cts = _indCts;
        BtnIndDescargar.IsEnabled = BtnAnalizar.IsEnabled = false;
        RbIndVideo.IsEnabled = RbIndAudio.IsEnabled = CmbIndVideo.IsEnabled = CmbIndAudio.IsEnabled = false;
        Log($"── Individual: {_indTitulo} ({meta}) → {carpeta}");

        await PrepararSesionAsync();
        var temp = Path.Combine(Path.GetTempPath(), "MultiDownloaderPro", "ind_" + Guid.NewGuid().ToString("N")[..8]);
        var el = _ind;
        try
        {
            await Task.Run(() => DescargarElementoAsync(el, carpeta, temp, esVideo, kbps, altura, false, portada,
                _indCts.Token, alturaExacta: true));
        }
        catch (OperationCanceledException)
        {
            el.Tipo = EstadoElemento.Cancelado;
            el.Estado = "Cancelado";
            el.Velocidad = "";
        }
        catch (Exception ex)
        {
            el.Tipo = EstadoElemento.Error;
            el.Estado = "Error: " + ex.Message;
        }
        finally
        {
            try { Directory.Delete(temp, true); } catch { }
            _indTrabajando = false;
            BtnIndDescargar.IsEnabled = BtnAnalizar.IsEnabled = true;
            RbIndAudio.IsEnabled = true;
            RbIndVideo.IsEnabled = CmbIndVideo.IsEnabled = CmbIndVideo.Items.Count > 0 && CmbIndVideo.Items[0] is ComboBoxItem { Tag: int t } && t > 0;
            CmbIndAudio.IsEnabled = true;
        }

        if (_huboBloqueo) { _huboBloqueo = false; AvisoBloqueo(); }

        if (el.Tipo == EstadoElemento.Listo)
        {
            var nombre = CarpetaIndividual;
            var previo = _historial.FirstOrDefault(h => h.Nombre == nombre && h.EsVideo == esVideo);
            GuardarHistorial(nombre, esVideo, (previo?.Ok ?? 0) + el.ArchivosGenerados, previo?.Errores ?? 0, carpeta, null);
            if (ChkAbrir.IsChecked == true && el.RutaArchivo != null && File.Exists(el.RutaArchivo))
                Process.Start("explorer.exe", $"/select,\"{el.RutaArchivo}\"");
        }
    }

    private void BtnIndCancelar_Click(object sender, RoutedEventArgs e) => _indCts?.Cancel();

    private void BtnIndAbrirArchivo_Click(object sender, RoutedEventArgs e)
    {
        if (_ind?.RutaArchivo != null && File.Exists(_ind.RutaArchivo))
            Process.Start("explorer.exe", $"/select,\"{_ind.RutaArchivo}\"");
        else AbrirCarpeta(IndCarpeta);
    }
}
