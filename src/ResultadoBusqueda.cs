using System.ComponentModel;
using System.Runtime.CompilerServices;

namespace MultiDownloaderPro;

/// <summary>Un video de los resultados de búsqueda de YouTube.</summary>
public class ResultadoBusqueda : INotifyPropertyChanged
{
    public string Id { get; init; } = "";
    public string Titulo { get; init; } = "";
    public string Canal { get; init; } = "";
    public string Detalle { get; init; } = "";
    public string Duracion { get; init; } = "";
    public string Url { get; init; } = "";
    public string Miniatura => $"https://i.ytimg.com/vi/{Id}/mqdefault.jpg";
    public bool HayDuracion => Duracion.Length > 0;

    /// <summary>En la búsqueda del lote se muestra el botón "Agregar".</summary>
    public bool ModoLote { get; init; }

    private bool _agregado;
    public bool Agregado
    {
        get => _agregado;
        set
        {
            if (_agregado == value) return;
            _agregado = value;
            On(); On(nameof(PuedeAgregar));
        }
    }
    public bool PuedeAgregar => ModoLote && !_agregado;

    public event PropertyChangedEventHandler? PropertyChanged;
    private void On([CallerMemberName] string? n = null) => PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(n));
}
