using System.Collections.ObjectModel;
using System.Diagnostics;
using System.Text;
using System.Text.Json;
using System.Windows;
using System.Windows.Input;

namespace MultiDownloaderPro;

/// <summary>Búsqueda en YouTube con resultados (portada + título) y "Cargar más".</summary>
public partial class MainWindow
{
    private const int ResultadosPorPagina = 20;
    private const int MaxResultados = 200;

    private readonly ObservableCollection<ResultadoBusqueda> _resultados = new();
    private string _busquedaTexto = "";
    private int _busquedaCargados;
    private bool _busquedaModoLote;
    private bool _buscando;
    private int _agregadosEnSesion;
    private string? _lineaOrigen;   // nombre escrito en la lista del lote que se va a reemplazar por el enlace

    private static bool EsEnlace(string t) =>
        t.StartsWith("http://", StringComparison.OrdinalIgnoreCase) || t.StartsWith("https://", StringComparison.OrdinalIgnoreCase);

    // ───────────── Abrir / cerrar ─────────────

    private void BtnBuscarLote_Click(object sender, RoutedEventArgs e)
    {
        if (_trabajando) return;
        // Si el cursor está en una línea con un nombre (no enlace), se busca ese nombre
        string consulta = "";
        _lineaOrigen = null;
        try
        {
            var linea = TxtEnlaces.GetLineText(TxtEnlaces.GetLineIndexFromCharacterIndex(TxtEnlaces.CaretIndex)).Trim();
            if (linea.Length > 0 && !EsEnlace(linea) && !linea.StartsWith('#'))
            {
                consulta = linea;
                _lineaOrigen = linea;
            }
        }
        catch { }
        if (consulta.Length == 0)
        {
            var primera = LeerEntradas().FirstOrDefault(l => !EsEnlace(l));
            if (primera != null) { consulta = primera; _lineaOrigen = primera; }
        }
        AbrirBusqueda(consulta, modoLote: true);
    }

    private void AbrirBusqueda(string consulta, bool modoLote)
    {
        _busquedaModoLote = modoLote;
        _agregadosEnSesion = 0;
        LstResultados.ItemsSource = _resultados;
        TxtBuscarModo.Text = modoLote
            ? "Toca los videos que quieras: se agregan a tu lista de descargas"
            : "Elige un video para analizarlo y escoger la calidad";
        BtnBuscarListo.Visibility = modoLote ? Visibility.Visible : Visibility.Collapsed;
        OverlayBuscar.Visibility = Visibility.Visible;
        TxtBuscar.Text = consulta;
        TxtBuscar.Focus();
        TxtBuscar.SelectAll();

        if (consulta.Length > 0 && (consulta != _busquedaTexto || _resultados.Count == 0 || _resultados.FirstOrDefault()?.ModoLote != modoLote))
            _ = BuscarAsync(nueva: true);
        else
            ActualizarEstadoBusqueda();
    }

    private void CerrarBusqueda()
    {
        OverlayBuscar.Visibility = Visibility.Collapsed;
        _lineaOrigen = null;
        if (_busquedaModoLote) TxtEnlaces.Focus();
    }

    private void BtnCerrarBusqueda_Click(object sender, RoutedEventArgs e) => CerrarBusqueda();

    private void OverlayBuscar_MouseDown(object sender, MouseButtonEventArgs e)
    {
        if (ReferenceEquals(e.OriginalSource, OverlayBuscar)) CerrarBusqueda();   // clic en lo oscuro
    }

    private void Ventana_PreviewKeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Escape && OverlayBuscar.Visibility == Visibility.Visible)
        {
            CerrarBusqueda();
            e.Handled = true;
        }
    }

    // ───────────── Buscar ─────────────

    private void TxtBuscar_KeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Enter) _ = BuscarAsync(nueva: true);
    }

    private void BtnBuscarAhora_Click(object sender, RoutedEventArgs e) => _ = BuscarAsync(nueva: true);
    private void BtnCargarMas_Click(object sender, RoutedEventArgs e) => _ = BuscarAsync(nueva: false);

    private async Task BuscarAsync(bool nueva)
    {
        if (_buscando) return;
        var texto = nueva ? TxtBuscar.Text.Trim() : _busquedaTexto;
        if (texto.Length == 0) return;

        if (EsEnlace(texto))
        {
            // Pegaron un enlace en el buscador: se usa directo
            ElegirEnlace(texto, texto);
            return;
        }
        if (!Herramientas.HayYtDlp)
        {
            await PrepararHerramientasAsync();
            if (!Herramientas.HayYtDlp) return;
        }

        if (nueva)
        {
            _resultados.Clear();
            _busquedaCargados = 0;
            _busquedaTexto = texto;
            ScrollResultados.ScrollToTop();
        }

        _buscando = true;
        BtnBuscarAhora.IsEnabled = false;
        BtnCargarMas.IsEnabled = false;
        TxtCargarMas.Text = "Cargando…";
        TxtBuscarVacio.Visibility = Visibility.Collapsed;
        TxtBuscarEstado.Text = nueva ? $"Buscando «{texto}»…" : "Cargando más resultados…";

        var desde = _busquedaCargados + 1;
        var hasta = _busquedaCargados + ResultadosPorPagina;
        var modoLote = _busquedaModoLote;
        try
        {
            var (lista, error) = await Task.Run(() => EjecutarBusqueda(texto, desde, hasta, modoLote));
            if (lista == null)
            {
                TxtBuscarEstado.Text = "No se pudo buscar: " + TraducirError(error ?? "sin respuesta");
                if (_resultados.Count == 0)
                {
                    TxtBuscarVacio.Text = "No se pudo buscar. Revisa el internet o presiona «Actualizar yt-dlp».";
                    TxtBuscarVacio.Visibility = Visibility.Visible;
                }
                return;
            }
            var urlsEnLista = modoLote ? new HashSet<string>(LeerEntradas(), StringComparer.OrdinalIgnoreCase) : new();
            foreach (var r in lista)
            {
                if (_resultados.Any(x => x.Id == r.Id)) continue;
                if (urlsEnLista.Contains(r.Url)) r.Agregado = true;
                _resultados.Add(r);
            }
            _busquedaCargados += lista.Count;
            BtnCargarMas.Visibility = lista.Count >= ResultadosPorPagina && _busquedaCargados < MaxResultados
                ? Visibility.Visible : Visibility.Collapsed;
            if (_resultados.Count == 0)
            {
                TxtBuscarVacio.Text = $"No se encontraron resultados para «{texto}».";
                TxtBuscarVacio.Visibility = Visibility.Visible;
            }
            ActualizarEstadoBusqueda();
        }
        catch (Exception ex)
        {
            TxtBuscarEstado.Text = "Error al buscar: " + ex.Message;
        }
        finally
        {
            _buscando = false;
            BtnBuscarAhora.IsEnabled = true;
            BtnCargarMas.IsEnabled = true;
            TxtCargarMas.Text = "Cargar más resultados";
        }
    }

    /// <summary>yt-dlp --flat-playlist es rápido: solo trae título, canal, duración y vistas.</summary>
    private static (List<ResultadoBusqueda>? lista, string? error) EjecutarBusqueda(string texto, int desde, int hasta, bool modoLote)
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
        foreach (var a in new[] { "--flat-playlist", "-J", "--no-warnings", "--encoding", "utf-8",
                                  "--playlist-items", $"{desde}:{hasta}", "--", $"ytsearch{hasta}:{texto}" })
            psi.ArgumentList.Add(a);
        psi.Environment["PYTHONIOENCODING"] = "utf-8";
        psi.Environment["PYTHONUTF8"] = "1";

        using var p = Process.Start(psi)!;
        var errTask = p.StandardError.ReadToEndAsync();
        var salida = p.StandardOutput.ReadToEnd();
        p.WaitForExit();
        if (string.IsNullOrWhiteSpace(salida))
        {
            var err = errTask.Result;
            var linea = err.Split('\n').LastOrDefault(l => l.StartsWith("ERROR:"));
            return (null, (linea?[6..] ?? err).Trim());
        }

        var lista = new List<ResultadoBusqueda>();
        using var doc = JsonDocument.Parse(salida);
        if (!doc.RootElement.TryGetProperty("entries", out var entradas) || entradas.ValueKind != JsonValueKind.Array)
            return (lista, null);

        foreach (var e in entradas.EnumerateArray())
        {
            var id = Txt(e, "id");
            if (string.IsNullOrEmpty(id)) continue;
            var seg = Num(e, "duration");
            var detalle = new List<string>();
            if (Num(e, "view_count") is double v) detalle.Add(Vistas(v));
            if (Txt(e, "live_status") == "is_live") detalle.Add("🔴 En vivo");
            lista.Add(new ResultadoBusqueda
            {
                Id = id,
                Titulo = Txt(e, "title") ?? "(sin título)",
                Canal = Txt(e, "channel") ?? Txt(e, "uploader") ?? "",
                Detalle = string.Join("  ·  ", detalle),
                Duracion = seg is double s && s > 0 ? FormatoDuracion(s) : "",
                Url = Txt(e, "url") is string u && u.StartsWith("http") ? u : $"https://www.youtube.com/watch?v={id}",
                ModoLote = modoLote,
            });
        }
        return (lista, null);
    }

    private static string FormatoDuracion(double s)
    {
        var t = TimeSpan.FromSeconds(Math.Round(s));
        return t.TotalHours >= 1 ? $"{(int)t.TotalHours}:{t.Minutes:00}:{t.Seconds:00}" : $"{t.Minutes}:{t.Seconds:00}";
    }

    private void ActualizarEstadoBusqueda()
    {
        if (_resultados.Count == 0) { TxtBuscarEstado.Text = ""; return; }
        TxtBuscarEstado.Text = $"{_resultados.Count} resultados para «{_busquedaTexto}»" +
            (_busquedaModoLote && _agregadosEnSesion > 0 ? $"   ·   {_agregadosEnSesion} agregado(s) a tu lista" : "");
    }

    // ───────────── Elegir un resultado ─────────────

    private void Resultado_Click(object sender, MouseButtonEventArgs e)
    {
        if ((sender as FrameworkElement)?.DataContext is not ResultadoBusqueda r) return;
        if (_busquedaModoLote && r.Agregado) return;
        ElegirEnlace(r.Url, r.Titulo);
        r.Agregado = _busquedaModoLote;
    }

    private void ElegirEnlace(string url, string titulo)
    {
        if (_busquedaModoLote)
        {
            if (_lineaOrigen != null && ReemplazarLinea(_lineaOrigen, url))
                _lineaOrigen = null;   // la primera elección reemplaza el nombre escrito
            else
                AgregarTexto(url);
            _agregadosEnSesion++;
            ActualizarEstadoBusqueda();
            Log("＋ Agregado a la lista: " + titulo);
            if (EsEnlace(TxtBuscar.Text.Trim())) TxtBuscar.Clear();
        }
        else
        {
            CerrarBusqueda();
            TxtUrl.Text = url;
            BtnAnalizar_Click(this, new RoutedEventArgs());
        }
    }

    /// <summary>Cambia en la lista del lote la línea con el nombre por el enlace elegido.</summary>
    private bool ReemplazarLinea(string original, string url)
    {
        var lineas = TxtEnlaces.Text.Replace("\r\n", "\n").Split('\n').ToList();
        var i = lineas.FindIndex(l => l.Trim().Equals(original, StringComparison.Ordinal));
        if (i < 0) return false;
        lineas[i] = url;
        TxtEnlaces.Text = string.Join(Environment.NewLine, lineas);
        TxtEnlaces.CaretIndex = TxtEnlaces.Text.Length;
        return true;
    }
}
