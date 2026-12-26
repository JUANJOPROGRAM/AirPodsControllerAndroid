using System.Runtime.InteropServices;
using System.Runtime.InteropServices.WindowsRuntime;
using ControlAirPods.Core.Model;
using Windows.Devices.Bluetooth;
using Windows.Devices.Bluetooth.Advertisement;
using Windows.Devices.Enumeration;
using Windows.Devices.Radios;

namespace ControlAirPods.Core.Bluetooth;

/// <summary>
/// Audífonos emparejados (Bluetooth clásico), batería por anuncios BLE y conexión del audio.
/// Qué se muestra: los anuncios llegan también con los audífonos desconectados del PC, pero su
/// dirección es aleatoria y no hay forma segura de saber que son los nuestros; por eso batería y
/// posición solo se publican con ellos conectados a este PC (como en Android) y se borran al
/// desconectar. Signal sí se emite desconectados, porque sirve para buscarlos.
/// </summary>
public sealed class AirPodsService : IAirPodsService
{
    private const string AapService = "74ec2172-0bad-4d01-8f77-997b2be0722a";
    private static readonly TimeSpan OperationLimit = TimeSpan.FromSeconds(12);
    private static readonly TimeSpan RetryPeriod = TimeSpan.FromSeconds(5);
    // Un anuncio igual al anterior solo se avisa de vez en cuando, para refrescar la hora.
    private static readonly TimeSpan SeenStep = TimeSpan.FromSeconds(30);

    private readonly Settings _settings;
    private readonly Lock _lock = new();
    private readonly SemaphoreSlim _resolving = new(1, 1);
    private readonly CancellationTokenSource _disposing = new();
    private readonly Dictionary<string, BluetoothDevice> _devices = [];
    private readonly ProximityChooser _chooser = new();
    // Para buscar: oye señales débiles y elige antes.
    private readonly ProximityChooser _finder = new(minRssi: -100, settleMs: 1_500);

    private AirPodsState _state = new(ConnectionState.Disconnected, null, [], new(), null, null);
    private AirPodsState _notified;
    private Action<int>? _signal;
    private BluetoothLEAdvertisementWatcher? _advertisements;
    private DeviceWatcher? _watcher;
    private Radio? _radio;
    private Timer? _retry;
    private Task? _starting;
    private Task? _operation;
    private bool _connecting;
    private bool _disposed;
    private bool _notifying;
    private bool _pending;
    // Con la radio apagada Windows no deja abrir los dispositivos: hay que volver a leerlos.
    private bool _reload;
    private string? _dataDevice;
    private BatteryState _battery = new();
    private SidePositions? _positions;
    private DateTimeOffset? _seen;
    private string? _problem;

    public AirPodsService(Settings settings)
    {
        _settings = settings;
        _notified = _state;
        _settings.Changed += OnSettings;
    }

    public AirPodsState State { get { lock (_lock) return _state; } }

    public event Action<AirPodsState>? Changed;

    public event Action<int>? Signal
    {
        add
        {
            lock (_lock)
            {
                if (_signal is null) _finder.Reset();
                _signal += value;
                SyncScanLocked();
            }
        }
        remove
        {
            lock (_lock)
            {
                _signal -= value;
                SyncScanLocked();
            }
        }
    }

    public Task StartAsync()
    {
        lock (_lock) return _disposed ? Task.CompletedTask : _starting ??= StartCoreAsync();
    }

    public void Select(string deviceId)
    {
        _settings.Update(p => p with { DeviceId = deviceId });
        Refresh();
    }

    public Task ConnectAsync() => RunOperation(connect: true);

    public Task DisconnectAsync() => RunOperation(connect: false);

    public void Dispose()
    {
        DeviceWatcher? watcher;
        lock (_lock)
        {
            if (_disposed) return;
            _disposed = true;
            _signal = null;
            _retry?.Dispose();
            StopScanLocked();
            watcher = _watcher;
            _watcher = null;
            if (_radio != null) _radio.StateChanged -= OnRadio;
            _radio = null;
            foreach (var device in _devices.Values) Release(device);
            _devices.Clear();
        }
        _disposing.Cancel();
        _settings.Changed -= OnSettings;
        if (watcher != null)
        {
            watcher.Added -= OnAdded;
            watcher.Updated -= OnUpdated;
            watcher.Removed -= OnRemoved;
            if (watcher.Status is DeviceWatcherStatus.Started or DeviceWatcherStatus.EnumerationCompleted)
                watcher.Stop();
        }
    }

    private async Task StartCoreAsync()
    {
        await FindRadioAsync().ConfigureAwait(false);
        await LoadPairedAsync().ConfigureAwait(false);

        lock (_lock)
        {
            if (_disposed) return;
            _watcher = DeviceInformation.CreateWatcher(
                PairedSelector(), ["System.Devices.Aep.IsConnected"], DeviceInformationKind.AssociationEndpoint);
            _watcher.Added += OnAdded;
            _watcher.Updated += OnUpdated;
            _watcher.Removed += OnRemoved;
            _watcher.Start();
            _retry = new Timer(_ => _ = TickAsync(), null, RetryPeriod, RetryPeriod);
        }
        Refresh();
    }

    private static string PairedSelector() => BluetoothDevice.GetDeviceSelectorFromPairingState(true);

    private async Task LoadPairedAsync()
    {
        lock (_lock) _reload = false;
        try
        {
            foreach (var info in await DeviceInformation.FindAllAsync(PairedSelector()))
                await AddAsync(info.Id).ConfigureAwait(false);
        }
        catch (Exception e) when (IsBluetoothFailure(e))
        {
            lock (_lock) _reload = true;
        }
    }

    // Recupera lo que se perdió: radio que aparece tarde, dispositivos sin leer o escucha BLE detenida.
    private async Task TickAsync()
    {
        bool missing;
        lock (_lock) missing = _radio is null && !_disposed;
        if (missing) await FindRadioAsync().ConfigureAwait(false);
        bool reload;
        lock (_lock) reload = _reload && RadioOnLocked() && !_disposed;
        if (reload) await LoadPairedAsync().ConfigureAwait(false);
        Refresh();
    }

    private async Task FindRadioAsync()
    {
        try
        {
            var radios = await Radio.GetRadiosAsync();
            var found = radios.FirstOrDefault(r => r.Kind == RadioKind.Bluetooth);
            lock (_lock)
            {
                if (_disposed || found is null || _radio != null) return;
                _radio = found;
                _radio.StateChanged += OnRadio;
            }
        }
        catch (Exception e) when (IsBluetoothFailure(e))
        {
            // Sin radio se muestra como Bluetooth apagado y se vuelve a intentar.
        }
    }

    private void OnRadio(Radio sender, object args)
    {
        // Al encenderse se releen en el siguiente paso del temporizador, con la pila ya lista.
        lock (_lock) _reload = true;
        Refresh();
    }

    private void OnSettings(Preferences preferences) => Refresh();

    private void OnAdded(DeviceWatcher sender, DeviceInformation info) => _ = AddAsync(info.Id);

    private void OnUpdated(DeviceWatcher sender, DeviceInformationUpdate update) => _ = AddAsync(update.Id);

    private void OnRemoved(DeviceWatcher sender, DeviceInformationUpdate update)
    {
        lock (_lock)
        {
            if (_devices.Remove(update.Id, out var device)) Release(device);
        }
        Refresh();
    }

    private void OnConnectionStatus(BluetoothDevice sender, object args) => Refresh();

    private async Task AddAsync(string id)
    {
        try
        {
            await _resolving.WaitAsync(_disposing.Token).ConfigureAwait(false);
            try
            {
                bool known;
                lock (_lock) known = _devices.ContainsKey(id);
                if (!known)
                {
                    var device = await BluetoothDevice.FromIdAsync(id);
                    if (device != null)
                    {
                        bool keep = false;
                        lock (_lock)
                        {
                            if (!_disposed && IsAirPods(device))
                            {
                                device.ConnectionStatusChanged += OnConnectionStatus;
                                device.NameChanged += OnConnectionStatus;
                                _devices[id] = device;
                                keep = true;
                            }
                        }
                        if (!keep) device.Dispose();
                    }
                }
            }
            finally
            {
                _resolving.Release();
            }
            Refresh();
        }
        catch (OperationCanceledException)
        {
            // La app se está cerrando.
        }
        catch (Exception e) when (IsBluetoothFailure(e))
        {
            // Dispositivo que ahora no se puede abrir: se vuelve a intentar con la radio encendida.
            lock (_lock) _reload = true;
            Refresh();
        }
    }

    // Mismo criterio que AirPodsFinder.kt: el nombre o el servicio AAP (por si los renombraron).
    private static bool IsAirPods(BluetoothDevice device)
    {
        if (device.Name?.Contains("AirPods", StringComparison.OrdinalIgnoreCase) == true) return true;
        byte[] uuid = Guid.Parse(AapService).ToByteArray(bigEndian: true);
        return device.SdpRecords.Any(record => record.ToArray().AsSpan().IndexOf(uuid) >= 0);
    }

    private void Release(BluetoothDevice device)
    {
        device.ConnectionStatusChanged -= OnConnectionStatus;
        device.NameChanged -= OnConnectionStatus;
        device.Dispose();
    }

    private static bool IsConnected(BluetoothDevice device) =>
        device.ConnectionStatus == BluetoothConnectionStatus.Connected;

    private bool RadioOnLocked() => _radio?.State == RadioState.On;

    private (string Id, BluetoothDevice Device)? SelectedLocked()
    {
        if (_devices.Count == 0) return null;
        string? wanted = _settings.Current.DeviceId;
        var all = _devices.OrderBy(d => d.Key, StringComparer.Ordinal).ToList();
        var chosen = wanted != null && _devices.ContainsKey(wanted)
            ? all.First(d => d.Key == wanted)
            : all.OrderByDescending(d => IsConnected(d.Value)).First();
        return (chosen.Key, chosen.Value);
    }

    private AirPodsState BuildLocked()
    {
        bool on = RadioOnLocked();
        var selected = on ? SelectedLocked() : null;
        bool connected = selected is { } s && IsConnected(s.Device);
        string? dataDevice = connected ? selected!.Value.Id : null;
        if (dataDevice != _dataDevice)
        {
            _dataDevice = dataDevice;
            _battery = new();
            _positions = null;
            _seen = null;
            _chooser.Reset();
            if (connected) _problem = null;
        }

        var connection = !on ? ConnectionState.BluetoothOff
            : selected is null ? ConnectionState.NoDevice
            : connected ? ConnectionState.Connected
            : _connecting ? ConnectionState.Connecting
            : ConnectionState.Disconnected;
        List<AirPodsDevice> candidates = !on ? [] : _devices
            .Select(d => new AirPodsDevice(d.Key, NameOf(d.Value), IsConnected(d.Value)))
            .OrderByDescending(d => d.IsConnected)
            .ThenBy(d => d.Id, StringComparer.Ordinal)
            .ToList();
        var device = selected is { } chosen ? candidates.FirstOrDefault(c => c.Id == chosen.Id) : null;
        return new AirPodsState(connection, device, candidates, _battery, _positions, _seen, _problem);
    }

    private static string NameOf(BluetoothDevice device) =>
        string.IsNullOrEmpty(device.Name) ? "AirPods" : device.Name;

    private void Refresh()
    {
        lock (_lock)
        {
            if (_disposed) return;
            _state = BuildLocked();
            SyncScanLocked();
            if (!Differs(_notified, _state)) return;
            _notified = _state;
            _pending = true;
            // Un solo hilo reparte los avisos, para que no lleguen desordenados.
            if (_notifying) return;
            _notifying = true;
        }
        bool drained = false;
        try
        {
            while (true)
            {
                AirPodsState next;
                lock (_lock)
                {
                    if (!_pending)
                    {
                        _notifying = false;
                        drained = true;
                        return;
                    }
                    _pending = false;
                    next = _notified;
                }
                Changed?.Invoke(next);
            }
        }
        finally
        {
            // Si un oyente lanza una excepción, los avisos siguientes no deben quedar atascados.
            if (!drained) lock (_lock) _notifying = false;
        }
    }

    private static bool Differs(AirPodsState old, AirPodsState next) =>
        old.Connection != next.Connection || old.Device != next.Device ||
        !old.Candidates.SequenceEqual(next.Candidates) || old.Battery != next.Battery ||
        old.Positions != next.Positions || old.Problem != next.Problem ||
        old.BatterySeen.HasValue != next.BatterySeen.HasValue ||
        next.BatterySeen - old.BatterySeen >= SeenStep;

    private void SyncScanLocked()
    {
        bool wanted = !_disposed && RadioOnLocked() && _devices.Count > 0 &&
            (_signal != null || _devices.Values.Any(IsConnected));
        if (!wanted)
        {
            StopScanLocked();
            return;
        }
        if (_advertisements?.Status == BluetoothLEAdvertisementWatcherStatus.Started) return;
        StopScanLocked();
        try
        {
            _advertisements = new BluetoothLEAdvertisementWatcher { ScanningMode = BluetoothLEScanningMode.Active };
            _advertisements.Received += OnAdvert;
            _advertisements.Start();
        }
        catch (Exception e) when (IsBluetoothFailure(e))
        {
            // El temporizador lo vuelve a intentar.
            StopScanLocked();
        }
    }

    private void StopScanLocked()
    {
        if (_advertisements is not { } active) return;
        _advertisements = null;
        active.Received -= OnAdvert;
        try
        {
            active.Stop();
        }
        catch (Exception e) when (IsBluetoothFailure(e))
        {
            // Bluetooth ya apagado.
        }
    }

    private void OnAdvert(BluetoothLEAdvertisementWatcher sender, BluetoothLEAdvertisementReceivedEventArgs args)
    {
        foreach (var manufacturer in args.Advertisement.ManufacturerData)
        {
            if (manufacturer.CompanyId != ProximityParser.AppleCompanyId) continue;
            if (ProximityParser.Parse(manufacturer.Data.ToArray()) is not { } reading) continue;
            string id = args.BluetoothAddress.ToString();
            int rssi = args.RawSignalStrengthInDBm;
            long now = Environment.TickCount64;
            Action<int>? signal = null;
            bool changed = false;
            lock (_lock)
            {
                if (_disposed || sender != _advertisements) return;
                if (_signal != null && _finder.Offer(id, rssi, now)) signal = _signal;
                if (_dataDevice != null && _chooser.Offer(id, rssi, now))
                {
                    _battery = _battery.MergedWith(reading.Battery);
                    _positions = reading.Positions;
                    _seen = DateTimeOffset.Now;
                    changed = true;
                }
            }
            signal?.Invoke(rssi);
            if (changed) Refresh();
        }
    }

    private Task RunOperation(bool connect)
    {
        lock (_lock)
        {
            if (_disposed) return Task.CompletedTask;
            // Un intento a la vez: el segundo espera al que ya está en marcha.
            if (_operation is { IsCompleted: false }) return _operation;
            return _operation = Task.Run(() => OperateAsync(connect));
        }
    }

    private async Task OperateAsync(bool connect)
    {
        await StartAsync().ConfigureAwait(false);
        BluetoothDevice? device;
        ulong address = 0;
        lock (_lock)
        {
            if (_disposed) return;
            _problem = null;
            bool on = RadioOnLocked();
            device = on ? SelectedLocked()?.Device : null;
            if (device is null)
            {
                _problem = on
                    ? "No hay AirPods emparejados. Emparéjalos en Configuración > Bluetooth y dispositivos."
                    : "Activa el Bluetooth del PC.";
            }
            else
            {
                address = device.BluetoothAddress;
                _connecting = connect;
            }
        }
        Refresh();
        if (device is null) return;

        string? problem = null;
        try
        {
            using var limit = CancellationTokenSource.CreateLinkedTokenSource(_disposing.Token);
            limit.CancelAfter(OperationLimit);
            // La orden puede quedarse esperando al dispositivo: el límite cubre también esa espera.
            int accepted = await Task.Run(() => AudioLink.Send(address, connect))
                .WaitAsync(limit.Token).ConfigureAwait(false);
            if (accepted == 0)
            {
                problem = "Windows no encuentra el audio de estos AirPods. " +
                    "Quítalos en Configuración > Bluetooth y vuelve a emparejarlos.";
            }
            else
            {
                while (ReachedLocked(device, connect) == false)
                    await Task.Delay(300, limit.Token).ConfigureAwait(false);
            }
        }
        catch (OperationCanceledException)
        {
            if (_disposing.IsCancellationRequested) return;
            problem = Failure(connect);
        }
        catch (Exception e) when (IsBluetoothFailure(e))
        {
            problem = Failure(connect);
        }

        lock (_lock)
        {
            _connecting = false;
            _problem = problem;
        }
        Refresh();
    }

    // null si el dispositivo se ha quitado mientras tanto: no hay nada más que esperar.
    private bool? ReachedLocked(BluetoothDevice device, bool connect)
    {
        lock (_lock) return _devices.ContainsValue(device) ? IsConnected(device) == connect : null;
    }

    private static string Failure(bool connect) => connect
        ? "No se han podido conectar. Abre el estuche y acércalo al PC, y vuelve a intentarlo."
        : "No se han podido desconectar. Vuelve a intentarlo o hazlo desde la Configuración de Windows.";

    // WinRT y COM informan de sus fallos con excepciones de varios tipos.
    private static bool IsBluetoothFailure(Exception e) =>
        e is COMException or InvalidOperationException or UnauthorizedAccessException or InvalidCastException
            or ObjectDisposedException or ArgumentException or IOException ||
        e.HResult < 0 && e.GetType() == typeof(Exception);
}
