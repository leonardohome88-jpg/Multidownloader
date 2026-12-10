using System.IO;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace MultiDownloaderPro;

/// <summary>Ajustes que se recuerdan entre usos del programa.</summary>
public class Config
{
    public string CarpetaMp3 { get; set; } =
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyMusic), "MultiDownloader Pro");
    public string CarpetaVideo { get; set; } =
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyVideos), "MultiDownloader Pro");
    public bool EsVideo { get; set; }
    public int CalidadAudio { get; set; } = 1;   // 192 kbps
    public int CalidadVideo { get; set; } = 2;   // 720p
    public int Simultaneas { get; set; } = 3;
    public int AlTerminar { get; set; } = 0;     // 0 carpeta, 1 carpeta + ZIP, 2 solo ZIP
    public bool Playlist { get; set; }
    public bool Portada { get; set; } = true;
    public bool AbrirAlTerminar { get; set; } = true;
    public bool Oscuro { get; set; }           // (versión anterior)
    public int? ModoTema { get; set; }         // 0 sistema, 1 claro, 2 oscuro
    public int Navegador { get; set; }         // 0 ninguno, 1 Firefox, 2 Chrome, 3 Edge, 4 Brave, 5 Opera, 6 cookies.txt, 7 sesión interna
    public string? CookiesArchivo { get; set; }

    public int ModoTemaEfectivo => ModoTema ?? (Oscuro ? 2 : 0);

    private static string Ruta => Path.Combine(Herramientas.CarpetaDatos, "config.json");
    private static readonly JsonSerializerOptions Opc = new() { WriteIndented = true };

    public static Config Cargar()
    {
        try
        {
            if (File.Exists(Ruta))
                return JsonSerializer.Deserialize<Config>(File.ReadAllText(Ruta)) ?? new Config();
        }
        catch { }
        return new Config();
    }

    public void Guardar()
    {
        try
        {
            Directory.CreateDirectory(Herramientas.CarpetaDatos);
            File.WriteAllText(Ruta, JsonSerializer.Serialize(this, Opc));
        }
        catch { }
    }
}

/// <summary>Un lote terminado, para la pantalla de Historial.</summary>
public class LoteHistorial
{
    public string Nombre { get; set; } = "";
    public bool EsVideo { get; set; }
    public DateTime Fecha { get; set; }
    public int Ok { get; set; }
    public int Errores { get; set; }
    public string Carpeta { get; set; } = "";
    public string? Zip { get; set; }

    [JsonIgnore] public string Icono => EsVideo ? "" : "";
    [JsonIgnore] public string Tipo => EsVideo ? "Video (MP4)" : "Audio (MP3)";
    [JsonIgnore] public string Resumen =>
        $"{Tipo}  ·  {Fecha:dd/MM/yyyy HH:mm}  ·  {Ok} descargado(s)" + (Errores > 0 ? $"  ·  {Errores} con error" : "");
    [JsonIgnore] public bool HayCarpeta => Directory.Exists(Carpeta);
    [JsonIgnore] public bool HayZip => Zip != null && File.Exists(Zip);
    [JsonIgnore] public string Ubicacion => HayCarpeta ? Carpeta : (HayZip ? Zip! : Carpeta + "  (ya no existe)");

    private static string Ruta => Path.Combine(Herramientas.CarpetaDatos, "historial.json");

    public static List<LoteHistorial> Cargar()
    {
        try
        {
            if (File.Exists(Ruta))
                return JsonSerializer.Deserialize<List<LoteHistorial>>(File.ReadAllText(Ruta)) ?? new();
        }
        catch { }
        return new();
    }

    public static void Guardar(IEnumerable<LoteHistorial> lista)
    {
        try
        {
            Directory.CreateDirectory(Herramientas.CarpetaDatos);
            File.WriteAllText(Ruta, JsonSerializer.Serialize(lista.Take(200)));
        }
        catch { }
    }
}
