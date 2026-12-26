using ControlAirPods.Core.Model;

namespace ControlAirPods.Core.Bluetooth;

public enum ConnectionState { BluetoothOff, NoDevice, Disconnected, Connecting, Connected }

/// <summary>Audífonos emparejados con Windows. Id es estable entre arranques y no sale del equipo.</summary>
public sealed record AirPodsDevice(string Id, string Name, bool IsConnected);

public sealed record AirPodsState(
    ConnectionState Connection,
    AirPodsDevice? Device,
    IReadOnlyList<AirPodsDevice> Candidates,
    BatteryState Battery,
    SidePositions? Positions,
    /// <summary>Cuándo llegó el último anuncio válido; null si no ha llegado ninguno.</summary>
    DateTimeOffset? BatterySeen,
    /// <summary>Aviso para el usuario del último intento fallido de conectar o desconectar.</summary>
    string? Problem = null);

/// <summary>Estado de los audífonos. Changed y Signal pueden llegar en cualquier hilo.</summary>
public interface IAirPodsService : IDisposable
{
    AirPodsState State { get; }
    event Action<AirPodsState>? Changed;
    /// <summary>Potencia (dBm) de cada anuncio válido de los audífonos, para «Encontrar cerca».</summary>
    event Action<int>? Signal;
    Task StartAsync();
    Task ConnectAsync();
    Task DisconnectAsync();
    void Select(string deviceId);
}
