namespace ControlAirPods.Core.Location;

/// <summary>Dónde estaba este PC la última vez que tuvo conectados los audífonos. Accuracy, en metros.</summary>
public sealed record LastPlace(double Latitude, double Longitude, double Accuracy, DateTimeOffset Seen);

public enum LocationAccess { Unknown, Allowed, Denied }

/// <summary>Guarda solo la última ubicación, en este PC. Changed puede llegar en cualquier hilo.</summary>
public interface IFindService : IDisposable
{
    LastPlace? Last { get; }
    LocationAccess Access { get; }
    event Action? Changed;
    /// <summary>Empieza a guardar cuando los audífonos se conectan o se desconectan, si la preferencia SaveLocation está activa.</summary>
    void Start();
    /// <summary>Pide permiso a Windows y activa SaveLocation si se concede. Debe llamarse desde el hilo de la interfaz.</summary>
    Task<bool> EnableAsync();
    /// <summary>Borra la ubicación guardada y las imágenes del mapa.</summary>
    void Delete();
    /// <summary>Imagen PNG de una tesela de OpenStreetMap, de disco o de Internet; null si no se puede.</summary>
    Task<byte[]?> TileAsync(int zoom, int x, int y, CancellationToken cancel);
}
