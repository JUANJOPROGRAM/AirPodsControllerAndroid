using System.Runtime.InteropServices;
using ControlAirPods.Core.Bluetooth;
using Windows.Devices.Geolocation;

namespace ControlAirPods.Core.Location;

/// <summary>Guarda la posición del PC para unos audífonos. No registra nada.</summary>
public sealed class FindService : IFindService
{
    private static readonly TimeSpan Period = TimeSpan.FromMinutes(10);
    private static readonly TimeSpan MaxReadingAge = TimeSpan.FromMinutes(2);
    private static readonly TimeSpan ReadingTimeout = TimeSpan.FromSeconds(6);

    private readonly Settings _settings;
    private readonly IAirPodsService _airPods;
    private readonly string _file;
    private readonly TileCache _tiles;
    private readonly Lock _lock = new();
    private LastSeen? _last;
    private LocationAccess _access;
    private Timer? _periodic;
    private bool _connected;
    private bool _started;
    private bool _disposed;
    // Cambia al borrar: descarta las búsquedas de posición que ya estaban en marcha.
    private int _generation;

    public FindService(Settings settings, IAirPodsService airPods)
    {
        _settings = settings;
        _airPods = airPods;
        _file = Path.Combine(settings.Folder, "ubicacion.json");
        _tiles = new TileCache(Path.Combine(settings.Folder, "mapa"));
        _last = Load();
    }

    public LastPlace? Last
    {
        get
        {
            lock (_lock)
            {
                return _last is null ? null : new LastPlace(_last.Lat, _last.Lon, _last.AccuracyM,
                    DateTimeOffset.FromUnixTimeMilliseconds(_last.TimeMs));
            }
        }
    }

    public LocationAccess Access { get { lock (_lock) return _access; } }

    public event Action? Changed;

    public void Start()
    {
        lock (_lock)
        {
            if (_started || _disposed) return;
            _started = true;
            _airPods.Changed += OnAirPods;
            _periodic = new Timer(_ => SaveIfConnected(), null, Period, Period);
        }
        OnAirPods(_airPods.State);
    }

    public async Task<bool> EnableAsync()
    {
        LocationAccess access;
        try
        {
            access = await Geolocator.RequestAccessAsync() switch
            {
                GeolocationAccessStatus.Allowed => LocationAccess.Allowed,
                GeolocationAccessStatus.Denied => LocationAccess.Denied,
                _ => LocationAccess.Unknown,
            };
        }
        catch (Exception e) when (IsLocationFailure(e))
        {
            access = LocationAccess.Unknown;
        }
        SetAccess(access);
        if (access != LocationAccess.Allowed) return false;
        _settings.Update(p => p with { SaveLocation = true });
        SaveIfConnected();
        return true;
    }

    public void Delete()
    {
        lock (_lock)
        {
            _generation++;
            _last = null;
            try
            {
                File.Delete(_file);
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException)
            {
                // Se sobrescribe vacío si no se deja borrar.
                TryWrite("");
            }
        }
        _tiles.Clear();
        Changed?.Invoke();
    }

    public Task<byte[]?> TileAsync(int zoom, int x, int y, CancellationToken cancel) =>
        _tiles.GetAsync(zoom, x, y, cancel);

    public void Dispose()
    {
        lock (_lock)
        {
            if (_disposed) return;
            _disposed = true;
            _airPods.Changed -= OnAirPods;
            _periodic?.Dispose();
        }
        _tiles.Dispose();
    }

    private void OnAirPods(AirPodsState state)
    {
        bool connected = state.Connection == ConnectionState.Connected;
        lock (_lock)
        {
            if (connected == _connected) return;
            _connected = connected;
        }
        _ = SaveAsync(connected ? SeenEvent.Connected : SeenEvent.Disconnected);
    }

    private void SaveIfConnected()
    {
        if (_airPods.State.Connection == ConnectionState.Connected) _ = SaveAsync(SeenEvent.InUse);
    }

    private async Task SaveAsync(SeenEvent kind)
    {
        if (!_settings.Current.SaveLocation) return;
        long time = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        int startedIn;
        lock (_lock) startedIn = _generation;

        Geocoordinate coordinate;
        try
        {
            var locator = new Geolocator { DesiredAccuracy = PositionAccuracy.High };
            var position = await locator.GetGeopositionAsync(MaxReadingAge, ReadingTimeout);
            coordinate = position.Coordinate;
        }
        catch (UnauthorizedAccessException)
        {
            SetAccess(LocationAccess.Denied);
            return;
        }
        catch (Exception e) when (IsLocationFailure(e))
        {
            // Sin posición (apagada, sin señal o tardó demasiado): se queda la anterior.
            return;
        }
        SetAccess(LocationAccess.Allowed);
        if (DateTimeOffset.UtcNow - coordinate.Timestamp > MaxReadingAge) return;

        double accuracy = coordinate.Accuracy;
        var seen = new LastSeen(
            coordinate.Point.Position.Latitude,
            coordinate.Point.Position.Longitude,
            accuracy > 0 ? (float)accuracy : SeenHistory.PoorAccuracyM * 2,
            time,
            kind);
        lock (_lock)
        {
            if (_disposed || startedIn != _generation || !_settings.Current.SaveLocation) return;
            IReadOnlyList<LastSeen> old = _last is null ? [] : [_last];
            var next = SeenHistory.Add(old, seen);
            if (next.Count == 0 || next[0] == _last) return;
            _last = next[0];
            TryWrite(SeenHistory.Encode(next));
        }
        Changed?.Invoke();
    }

    private void SetAccess(LocationAccess access)
    {
        lock (_lock)
        {
            if (_access == access) return;
            _access = access;
        }
        Changed?.Invoke();
    }

    private LastSeen? Load()
    {
        try
        {
            return File.Exists(_file) ? SeenHistory.Decode(File.ReadAllText(_file)).FirstOrDefault() : null;
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            return null;
        }
    }

    private void TryWrite(string text)
    {
        try
        {
            Directory.CreateDirectory(_settings.Folder);
            File.WriteAllText(_file + ".nuevo", text);
            File.Move(_file + ".nuevo", _file, overwrite: true);
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            // Sin disco, la posición vale hasta cerrar la app.
        }
    }

    // La ubicación de Windows falla con excepciones de varios tipos, a veces sin tipo propio.
    private static bool IsLocationFailure(Exception e) =>
        e is COMException or InvalidOperationException or OperationCanceledException or TimeoutException
            or UnauthorizedAccessException || e.GetType() == typeof(Exception);
}
