using System.Globalization;
using System.IO;
using System.Text;
using Microsoft.Web.WebView2.Core;

namespace MultiDownloaderPro;

/// <summary>
/// Sesión de YouTube dentro del programa (navegador interno WebView2).
/// Como el navegador es del propio programa, sus cookies sí se pueden leer
/// (a diferencia de Chrome/Brave/Edge, que las cifran para que nadie más las use).
/// Antes de cada descarga se exportan cookies frescas a un cookies.txt para yt-dlp.
/// </summary>
public static class SesionYouTube
{
    public static string CarpetaNavegador => Path.Combine(Herramientas.CarpetaDatos, "NavegadorYouTube");
    public static string ArchivoCookies => Path.Combine(Herramientas.CarpetaDatos, "youtube_cookies.txt");

    private static CoreWebView2Environment? _env;
    private static CoreWebView2Controller? _oculto;
    private static IntPtr _ventana;
    private static DateTime _ultimoRefresco = DateTime.MinValue;

    /// <summary>Indica si el runtime de WebView2 (Edge) está instalado en Windows.</summary>
    public static bool HayWebView2
    {
        get
        {
            try { return !string.IsNullOrEmpty(CoreWebView2Environment.GetAvailableBrowserVersionString()); }
            catch { return false; }
        }
    }

    /// <summary>Un solo "entorno" compartido por la ventana de inicio de sesión y el navegador oculto.</summary>
    public static async Task<CoreWebView2Environment> EntornoAsync()
    {
        if (_env != null) return _env;
        Directory.CreateDirectory(CarpetaNavegador);
        _env = await CoreWebView2Environment.CreateAsync(null, CarpetaNavegador);
        return _env;
    }

    /// <summary>La ventana principal presta su "manija" para crear el navegador oculto.</summary>
    public static void Configurar(IntPtr ventanaPrincipal) => _ventana = ventanaPrincipal;

    private static async Task<CoreWebView2> OcultoAsync()
    {
        if (_oculto != null) return _oculto.CoreWebView2;
        var env = await EntornoAsync();
        _oculto = await env.CreateCoreWebView2ControllerAsync(_ventana);
        _oculto.IsVisible = false;
        _oculto.CoreWebView2.IsMuted = true;
        _oculto.CoreWebView2.Settings.AreDefaultScriptDialogsEnabled = false;
        return _oculto.CoreWebView2;
    }

    private static async Task<List<CoreWebView2Cookie>> CookiesAsync(CoreWebView2 wv)
    {
        var lista = new List<CoreWebView2Cookie>();
        foreach (var url in new[] { "https://www.youtube.com", "https://accounts.google.com", "https://www.google.com" })
            lista.AddRange(await wv.CookieManager.GetCookiesAsync(url));
        return lista
            .GroupBy(c => (c.Domain, c.Path, c.Name))
            .Select(g => g.First())
            .ToList();
    }

    private static bool TieneSesion(IEnumerable<CoreWebView2Cookie> cookies) =>
        cookies.Any(c => c.Domain.EndsWith("youtube.com") && (c.Name == "LOGIN_INFO" || c.Name.EndsWith("SAPISID")));

    /// <summary>¿Hay una cuenta iniciada en el navegador interno?</summary>
    public static async Task<bool> HaySesionAsync()
    {
        try { return TieneSesion(await CookiesAsync(await OcultoAsync())); }
        catch { return false; }
    }

    public static async Task<bool> HaySesionAsync(CoreWebView2 wv)
    {
        try { return TieneSesion(await CookiesAsync(wv)); }
        catch { return false; }
    }

    /// <summary>
    /// Visita YouTube (si hace rato que no) para que Google renueve las cookies,
    /// y luego las guarda en formato cookies.txt. Devuelve false si no hay sesión.
    /// </summary>
    public static async Task<bool> ExportarAsync(bool forzarRefresco = false)
    {
        try
        {
            var wv = await OcultoAsync();
            if (forzarRefresco || DateTime.Now - _ultimoRefresco > TimeSpan.FromMinutes(20))
            {
                await NavegarAsync(wv, "https://www.youtube.com/", TimeSpan.FromSeconds(20));
                _ultimoRefresco = DateTime.Now;
            }
            var cookies = await CookiesAsync(wv);
            if (!TieneSesion(cookies)) return false;
            EscribirNetscape(cookies, ArchivoCookies);
            return true;
        }
        catch
        {
            return File.Exists(ArchivoCookies);
        }
    }

    private static async Task NavegarAsync(CoreWebView2 wv, string url, TimeSpan limite)
    {
        var tcs = new TaskCompletionSource<bool>();
        void Fin(object? s, CoreWebView2NavigationCompletedEventArgs e) => tcs.TrySetResult(e.IsSuccess);
        wv.NavigationCompleted += Fin;
        try
        {
            wv.Navigate(url);
            await Task.WhenAny(tcs.Task, Task.Delay(limite));
            await Task.Delay(1500);   // dar tiempo a que YouTube actualice las cookies
        }
        finally { wv.NavigationCompleted -= Fin; }
    }

    /// <summary>Formato cookies.txt (Netscape), el que entiende yt-dlp con --cookies.</summary>
    private static void EscribirNetscape(IEnumerable<CoreWebView2Cookie> cookies, string ruta)
    {
        var sb = new StringBuilder();
        sb.AppendLine("# Netscape HTTP Cookie File");
        sb.AppendLine("# Generado por MultiDownloader Pro desde la sesión interna. No compartas este archivo.");
        foreach (var c in cookies)
        {
            var dominio = c.Domain;
            var subdominios = dominio.StartsWith('.') ? "TRUE" : "FALSE";
            long vence = 0;
            if (!c.IsSession)
                vence = (long)Math.Max(0, (c.Expires.ToUniversalTime() - DateTime.UnixEpoch).TotalSeconds);
            var linea = string.Join('\t',
                (c.IsHttpOnly ? "#HttpOnly_" : "") + dominio,
                subdominios,
                string.IsNullOrEmpty(c.Path) ? "/" : c.Path,
                c.IsSecure ? "TRUE" : "FALSE",
                vence.ToString(CultureInfo.InvariantCulture),
                c.Name,
                c.Value);
            sb.AppendLine(linea);
        }
        Directory.CreateDirectory(Path.GetDirectoryName(ruta)!);
        File.WriteAllText(ruta, sb.ToString(), new UTF8Encoding(false));
    }

    /// <summary>Cierra la sesión: borra cookies del navegador interno y el cookies.txt.</summary>
    public static async Task CerrarSesionAsync()
    {
        try
        {
            var wv = await OcultoAsync();
            wv.CookieManager.DeleteAllCookies();
            await wv.Profile.ClearBrowsingDataAsync();
        }
        catch { }
        try { if (File.Exists(ArchivoCookies)) File.Delete(ArchivoCookies); } catch { }
    }
}
