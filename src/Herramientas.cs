using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Net.Http;

namespace MultiDownloaderPro;

/// <summary>
/// Se encarga de tener yt-dlp.exe y ffmpeg.exe disponibles.
/// Si están junto al programa (modo portable) los usa de ahí;
/// si no, los descarga la primera vez a %LOCALAPPDATA%\MP3Descargador\bin.
/// </summary>
public static class Herramientas
{
    private const string UrlYtDlp = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe";
    private const string UrlFfmpeg = "https://github.com/yt-dlp/FFmpeg-Builds/releases/latest/download/ffmpeg-master-latest-win64-gpl.zip";

    public static string CarpetaDatos { get; } =
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "MP3Descargador");

    private static string CarpetaBin => Path.Combine(CarpetaDatos, "bin");

    public static string RutaYtDlp => Buscar("yt-dlp.exe");
    public static string RutaFfmpeg => Buscar("ffmpeg.exe");
    public static string CarpetaFfmpeg => Path.GetDirectoryName(RutaFfmpeg)!;

    public static bool HayYtDlp => File.Exists(RutaYtDlp);
    public static bool HayFfmpeg => File.Exists(RutaFfmpeg);

    /// <summary>Deno: motor JavaScript que yt-dlp necesita para YouTube (desde 2025.11).</summary>
    public static string RutaDeno => Buscar("deno.exe");
    public static bool HayDeno => File.Exists(RutaDeno);
    public static bool TodoListo => HayYtDlp && HayFfmpeg && HayDeno;
    private const string UrlDeno = "https://github.com/denoland/deno/releases/latest/download/deno-x86_64-pc-windows-msvc.zip";

    private static string Buscar(string exe)
    {
        var junto = Path.Combine(AppContext.BaseDirectory, exe);
        if (File.Exists(junto)) return junto;
        return Path.Combine(CarpetaBin, exe);
    }

    private static readonly HttpClient Http = CrearHttp();
    private static HttpClient CrearHttp()
    {
        var h = new HttpClient { Timeout = TimeSpan.FromMinutes(30) };
        h.DefaultRequestHeaders.UserAgent.ParseAdd("MultiDownloaderPro/2.4");
        return h;
    }

    /// <summary>Descarga lo que falte. reporte(texto, porcentaje 0-100).</summary>
    public static async Task AsegurarAsync(Action<string, double> reporte, CancellationToken ct)
    {
        Directory.CreateDirectory(CarpetaBin);

        if (!HayYtDlp)
        {
            var destino = Path.Combine(CarpetaBin, "yt-dlp.exe");
            await DescargarArchivoAsync(UrlYtDlp, destino, p => reporte("Descargando yt-dlp…", p), ct);
        }

        if (!HayFfmpeg)
        {
            var zip = Path.Combine(CarpetaBin, "ffmpeg.zip");
            await DescargarArchivoAsync(UrlFfmpeg, zip, p => reporte("Descargando ffmpeg (solo la primera vez, ~140 MB)…", p), ct);
            reporte("Extrayendo ffmpeg…", 100);
            await Task.Run(() =>
            {
                using var archivo = ZipFile.OpenRead(zip);
                foreach (var entrada in archivo.Entries)
                {
                    var nombre = entrada.Name.ToLowerInvariant();
                    if (nombre is "ffmpeg.exe" or "ffprobe.exe")
                        entrada.ExtractToFile(Path.Combine(CarpetaBin, entrada.Name), overwrite: true);
                }
            }, ct);
            File.Delete(zip);
        }

        if (!HayDeno)
        {
            var zip = Path.Combine(CarpetaBin, "deno.zip");
            await DescargarArchivoAsync(UrlDeno, zip, p => reporte("Descargando Deno (necesario para YouTube, ~45 MB)…", p), ct);
            reporte("Extrayendo Deno…", 100);
            await Task.Run(() =>
            {
                using var archivo = ZipFile.OpenRead(zip);
                foreach (var entrada in archivo.Entries)
                    if (entrada.Name.Equals("deno.exe", StringComparison.OrdinalIgnoreCase))
                        entrada.ExtractToFile(Path.Combine(CarpetaBin, "deno.exe"), overwrite: true);
            }, ct);
            File.Delete(zip);
        }
    }

    private static async Task DescargarArchivoAsync(string url, string destino, Action<double> progreso, CancellationToken ct)
    {
        var temporal = destino + ".part";
        using (var resp = await Http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, ct))
        {
            resp.EnsureSuccessStatusCode();
            var total = resp.Content.Headers.ContentLength ?? -1;
            await using var origen = await resp.Content.ReadAsStreamAsync(ct);
            await using var salida = File.Create(temporal);
            var buffer = new byte[81920];
            long leidos = 0;
            int n;
            var ultimo = DateTime.MinValue;
            while ((n = await origen.ReadAsync(buffer, ct)) > 0)
            {
                await salida.WriteAsync(buffer.AsMemory(0, n), ct);
                leidos += n;
                if (total > 0 && (DateTime.Now - ultimo).TotalMilliseconds > 150)
                {
                    progreso(leidos * 100.0 / total);
                    ultimo = DateTime.Now;
                }
            }
        }
        File.Move(temporal, destino, overwrite: true);
        progreso(100);
    }

    /// <summary>Ejecuta "yt-dlp -U" para actualizarlo (YouTube cambia seguido).</summary>
    public static async Task<string> ActualizarYtDlpAsync()
    {
        if (!HayYtDlp) return "yt-dlp todavía no está instalado.";
        var psi = new ProcessStartInfo(RutaYtDlp, "-U")
        {
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            CreateNoWindow = true
        };
        using var p = Process.Start(psi)!;
        var salida = await p.StandardOutput.ReadToEndAsync();
        var error = await p.StandardError.ReadToEndAsync();
        await p.WaitForExitAsync();
        return (salida + error).Trim();
    }

    public static async Task<string> VersionYtDlpAsync()
    {
        try
        {
            var psi = new ProcessStartInfo(RutaYtDlp, "--version")
            {
                UseShellExecute = false,
                RedirectStandardOutput = true,
                CreateNoWindow = true
            };
            using var p = Process.Start(psi)!;
            var v = (await p.StandardOutput.ReadToEndAsync()).Trim();
            await p.WaitForExitAsync();
            return v;
        }
        catch { return "?"; }
    }
}
