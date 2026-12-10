using System.ComponentModel;
using System.Runtime.CompilerServices;

namespace MultiDownloaderPro;

public enum EstadoElemento { Esperando, Descargando, Convirtiendo, Listo, Error, Cancelado }

/// <summary>Un renglón de la lista de descargas.</summary>
public class ElementoDescarga : INotifyPropertyChanged
{
    public ElementoDescarga(string entrada, string meta)
    {
        Entrada = entrada;
        _titulo = entrada;
        _meta = meta;
    }

    /// <summary>Lo que escribió el usuario (enlace o nombre de canción).</summary>
    public string Entrada { get; }

    /// <summary>Para cancelar solo este elemento.</summary>
    public CancellationTokenSource? Cts { get; set; }
    public bool Quitado { get; set; }
    public int ArchivosGenerados { get; set; }
    public long BytesGenerados { get; set; }
    public string? RutaArchivo { get; set; }
    public double VelocidadBps { get; set; }

    private string _titulo;
    public string Titulo { get => _titulo; set => Set(ref _titulo, value); }

    private string _meta;
    /// <summary>"MP3 · 192 kbps", "MP4 · 720p", etc.</summary>
    public string Meta { get => _meta; set => Set(ref _meta, value); }

    private string _estado = "En cola…";
    public string Estado { get => _estado; set => Set(ref _estado, value); }

    private string _velocidad = "";
    public string Velocidad { get => _velocidad; set => Set(ref _velocidad, value); }

    private string? _miniatura;
    public string? Miniatura { get => _miniatura; set => Set(ref _miniatura, value); }

    private string _duracion = "";
    public string Duracion { get => _duracion; set { Set(ref _duracion, value); OnPropertyChanged(nameof(HayDuracion)); } }
    public bool HayDuracion => !string.IsNullOrEmpty(_duracion);

    private double _progreso;
    public double Progreso { get => _progreso; set => Set(ref _progreso, value); }

    private EstadoElemento _tipo = EstadoElemento.Esperando;
    public EstadoElemento Tipo
    {
        get => _tipo;
        set
        {
            Set(ref _tipo, value);
            OnPropertyChanged(nameof(Icono));
            OnPropertyChanged(nameof(ColorEstado));
            OnPropertyChanged(nameof(PuedeQuitar));
            OnPropertyChanged(nameof(PuedeAbrir));
            OnPropertyChanged(nameof(Activo));
        }
    }

    public bool Activo => _tipo is EstadoElemento.Descargando or EstadoElemento.Convirtiendo;
    public bool PuedeQuitar => _tipo is EstadoElemento.Esperando or EstadoElemento.Descargando or EstadoElemento.Convirtiendo;
    public bool PuedeAbrir => _tipo == EstadoElemento.Listo;

    /// <summary>Ícono (fuente Segoe Fluent Icons) según el estado.</summary>
    public string Icono => _tipo switch
    {
        EstadoElemento.Esperando => "",     // reloj
        EstadoElemento.Descargando => "",   // descarga
        EstadoElemento.Convirtiendo => "",  // música / proceso
        EstadoElemento.Listo => "",         // check
        EstadoElemento.Error => "",         // error
        EstadoElemento.Cancelado => "",     // X
        _ => ""
    };

    public string ColorEstado => _tipo switch
    {
        EstadoElemento.Listo => "#16A34A",
        EstadoElemento.Error => "#E5383B",
        EstadoElemento.Cancelado => "#8A96AD",
        EstadoElemento.Esperando => "#8A96AD",
        _ => "#1A73E8"
    };

    /// <summary>Deja el elemento listo para reintentar.</summary>
    public void Reiniciar()
    {
        Quitado = false;
        ArchivosGenerados = 0;
        BytesGenerados = 0;
        RutaArchivo = null;
        VelocidadBps = 0;
        Velocidad = "";
        Progreso = 0;
        Estado = "En cola…";
        Tipo = EstadoElemento.Esperando;
    }

    public event PropertyChangedEventHandler? PropertyChanged;
    protected void OnPropertyChanged([CallerMemberName] string? n = null) =>
        PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(n));
    private void Set<T>(ref T campo, T valor, [CallerMemberName] string? n = null)
    {
        if (EqualityComparer<T>.Default.Equals(campo, valor)) return;
        campo = valor;
        OnPropertyChanged(n);
    }
}
