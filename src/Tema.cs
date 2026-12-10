using System.Windows;
using System.Windows.Media;

namespace MultiDownloaderPro;

/// <summary>Cambia los colores de toda la aplicación (claro / oscuro).</summary>
public static class Tema
{
    private static readonly Dictionary<string, string> Claro = new()
    {
        ["BgApp"] = "#EAF2FD", ["BgSidebar"] = "#F6F9FF", ["BgCard"] = "#FFFFFF", ["BgInput"] = "#F8FAFE",
        ["Line"] = "#DCE5F2", ["LineStrong"] = "#B9C7DC", ["Text"] = "#0E1A33", ["TextSoft"] = "#5A6A87",
        ["Accent"] = "#1A73E8", ["AccentSoft"] = "#E3EEFD", ["Hover"] = "#EEF3FB", ["Overlay"] = "#12000000",
        ["Success"] = "#16A34A", ["Danger"] = "#E5383B", ["Track"] = "#E2E9F4",
    };

    private static readonly Dictionary<string, string> Oscuro = new()
    {
        ["BgApp"] = "#0D1322", ["BgSidebar"] = "#111829", ["BgCard"] = "#172036", ["BgInput"] = "#111A2D",
        ["Line"] = "#26324D", ["LineStrong"] = "#3A4A6B", ["Text"] = "#E9EEF8", ["TextSoft"] = "#9AA7C3",
        ["Accent"] = "#3D8BFF", ["AccentSoft"] = "#1D3157", ["Hover"] = "#1E2944", ["Overlay"] = "#20FFFFFF",
        ["Success"] = "#22C55E", ["Danger"] = "#EF4444", ["Track"] = "#26324D",
    };

    public static bool EsOscuro { get; private set; }

    public static void Aplicar(bool oscuro)
    {
        EsOscuro = oscuro;
        var paleta = oscuro ? Oscuro : Claro;
        foreach (var (clave, hex) in paleta)
        {
            var color = (Color)ColorConverter.ConvertFromString(hex);
            Application.Current.Resources[clave] = new SolidColorBrush(color);
        }
    }
}
