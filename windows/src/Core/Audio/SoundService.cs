using System.Collections.Concurrent;
using System.Runtime.InteropServices;
using ControlAirPods.Core.Bluetooth;
using NAudio.CoreAudioApi;
using NAudio.CoreAudioApi.Interfaces;
using NAudio.Wave;

namespace ControlAirPods.Core.Audio;

/// <summary>
/// Todo lo de audio ocurre en un hilo propio: así los objetos COM no cambian de apartamento y los
/// avisos de Windows nunca vuelven a entrar en ellos.
/// </summary>
public sealed class SoundService : ISoundService
{
    private const int PollMs = 250;
    private const long ConnectDelayMs = 1_000;
    /// <summary>Un silencio corto entre notas no cuenta como haber parado.</summary>
    private const long SoundHoldMs = 2_000;

    /// <summary>Ruta del dispositivo en Windows; en la salida estéreo Bluetooth incluye su dirección.</summary>
    private static readonly PropertyKey DevicePath = new(new Guid("b3f8fa53-0004-438e-9003-51a46e139bfc"), 2);

    private readonly Settings _settings;
    private readonly Dictionary<string, OutputInfo?> _outputs = new();
    private readonly IAirPodsService _airPods;
    private readonly Guid _context = Guid.NewGuid();
    private readonly BlockingCollection<Action> _queue = new();
    private readonly Thread _worker;
    private readonly ConnectVolume _connect = new();
    private readonly LoudVolumeMonitor _monitor = new();

    private MMDeviceEnumerator? _enumerator;
    private MMDevice? _device;
    private AudioEndpointVolume? _endpoint;
    private bool _headphones;
    private bool _default;
    private bool _canSplit = true;
    private bool _uneven;
    private float _volume;
    private int _left;
    private int _right;
    private long? _connectAt;
    private long _lastSound = long.MinValue / 2;
    private WasapiOut? _ring;
    private (string?, string?, ConnectionState) _seen;
    private volatile SoundState _state;
    private bool _started;
    private bool _disposed;

    private readonly Func<IReadOnlyList<OutputInfo>, AirPodsDevice, string?> _choose;

    public SoundService(Settings settings, IAirPodsService airPods)
        : this(settings, airPods, (outputs, device) => OutputMatch.Choose(outputs, device.Id, device.Name))
    {
    }

    /// <summary>choose permite probar el recorrido de los audífonos sin tenerlos.</summary>
    internal SoundService(Settings settings, IAirPodsService airPods, Func<IReadOnlyList<OutputInfo>, AirPodsDevice, string?> choose)
    {
        _choose = choose;
        _settings = settings;
        _airPods = airPods;
        _left = settings.Current.LeftLevel;
        _right = settings.Current.RightLevel;
        _state = new SoundState(false, 0, _left, _right, true, false);
        _worker = new Thread(Run) { IsBackground = true, Name = "sonido" };
        _worker.SetApartmentState(ApartmentState.MTA);
    }

    public SoundState State => _state;
    public event Action<SoundState>? Changed;
    public event Action? LoudWarning;

    public void Start()
    {
        if (_started || _disposed) return;
        _started = true;
        _settings.Changed += OnSettings;
        _airPods.Changed += OnAirPods;
        _worker.Start();
    }

    public void SetVolume(int percent) => Post(() =>
    {
        float wanted = Math.Clamp(percent, 0, 100) / 100f;
        var prefs = _settings.Current;
        if (IsOutput() && prefs.LimitVolume) wanted = Math.Min(wanted, VolumeLimit.MaxIndex(100, prefs.MaxVolume) / 100f);
        _volume = wanted;
        // Sin audífonos es la única ocasión en que se toca otra salida.
        Write();
        Evaluate();
    });

    public void SetEars(int left, int right) => Post(() =>
    {
        // Si la salida rechazó el cambio antes, un gesto del usuario merece otro intento.
        _canSplit = _endpoint is null || _endpoint.Channels.Count >= 2;
        _settings.Update(p => p with { LeftLevel = Math.Clamp(left, 0, 100), RightLevel = Math.Clamp(right, 0, 100) });
        Refresh();
    });

    public void LowerVolume() => Post(() =>
    {
        if (!_headphones || LoudVolumeMonitor.LoweredIndex(Percent(_volume), 100) is not int target) return;
        _volume = target / 100f;
        Write();
        Evaluate();
    });

    public bool Ring()
    {
        if (!_started || _disposed) return false;
        if (Thread.CurrentThread == _worker) return StartRing();
        var result = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
        Post(() => result.TrySetResult(StartRing()));
        return result.Task.Wait(TimeSpan.FromSeconds(5)) && result.Task.Result;
    }

    public void StopRinging() => Post(() =>
    {
        StopRing();
        Publish();
    });

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;
        if (!_started) return;
        _settings.Changed -= OnSettings;
        _airPods.Changed -= OnAirPods;
        _queue.CompleteAdding();
        if (Thread.CurrentThread != _worker) _worker.Join(TimeSpan.FromSeconds(5));
    }

    private void Post(Action action)
    {
        try
        {
            _queue.Add(action);
        }
        catch (InvalidOperationException)
        {
            // Ya se está cerrando.
        }
    }

    private void OnSettings(Preferences _) => Post(Refresh);

    private void OnAirPods(AirPodsState state)
    {
        var now = (state.Device?.Id, state.Device?.Name, state.Connection);
        // La batería cambia a menudo y no afecta a las salidas.
        if (now == _seen) return;
        _seen = now;
        Post(Rescan);
    }

    private void Run()
    {
        var notifications = new Notifications(() => Post(Rescan));
        Guard(() =>
        {
            _enumerator = new MMDeviceEnumerator();
            _enumerator.RegisterEndpointNotificationCallback(notifications);
            Rescan();
        });
        while (!_queue.IsCompleted)
        {
            if (_queue.TryTake(out var action, _headphones ? PollMs : Timeout.Infinite)) Guard(action);
            if (_headphones) Guard(Evaluate);
        }
        Guard(() =>
        {
            StopRing();
            Detach(present: true);
            _enumerator?.UnregisterEndpointNotificationCallback(notifications);
            _enumerator?.Dispose();
        });
    }

    /// <summary>Una salida puede desaparecer en mitad de cualquier operación.</summary>
    private void Guard(Action action)
    {
        try
        {
            action();
        }
        catch (Exception e) when (IsAudioError(e))
        {
            // El aviso de Windows por esa desaparición provoca otra búsqueda.
        }
    }

    private static bool IsAudioError(Exception e) =>
        e is COMException or InvalidCastException or UnauthorizedAccessException or ArgumentException or IOException;

    private void Rescan()
    {
        if (_enumerator is null) return;
        var devices = _enumerator.EnumerateAudioEndPoints(DataFlow.Render, DeviceState.Active).ToList();
        string? defaultId = null;
        if (_enumerator.HasDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia))
        {
            using var found = _enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
            defaultId = found.ID;
        }

        string? headphonesId = null;
        if (_airPods.State.Device is { } airPods)
        {
            headphonesId = _choose(devices.Select(Describe).OfType<OutputInfo>().ToList(), airPods);
        }

        string? targetId = headphonesId ?? defaultId;
        bool headphones = headphonesId is not null;
        _default = targetId == defaultId;
        var target = devices.FirstOrDefault(d => d.ID == targetId);
        if (target?.ID != _device?.ID || headphones != _headphones)
        {
            bool present = _device is not null && devices.Any(d => d.ID == _device.ID);
            bool lost = _headphones && !headphones;
            if (_headphones) StopRing();
            Detach(present);
            if (lost)
            {
                _connect.Reset();
                _connectAt = null;
                _monitor.Update(Environment.TickCount64, 0, 100, false);
            }
            if (target is not null) Attach(target, headphones);
        }
        foreach (var other in devices.Where(d => !ReferenceEquals(d, _device))) other.Dispose();
        Evaluate();
        Publish();
    }

    /// <summary>
    /// null si no es Bluetooth. Se leen solo las propiedades necesarias y se recuerdan: el nombre de una
    /// salida puede tardar más de medio segundo en llegar.
    /// </summary>
    private OutputInfo? Describe(MMDevice device)
    {
        try
        {
            if (_outputs.TryGetValue(device.ID, out var known)) return known;
            var store = device.Properties;
            var found = store.Contains(DevicePath) && store[DevicePath].Value is string path &&
                path.Contains("BTH", StringComparison.OrdinalIgnoreCase)
                ? new OutputInfo(device.ID, device.FriendlyName, device.AudioEndpointVolume.Channels.Count, [path])
                : null;
            return _outputs[device.ID] = found;
        }
        catch (Exception e) when (IsAudioError(e) || e is NotImplementedException)
        {
            return null;
        }
    }

    private void Attach(MMDevice device, bool headphones)
    {
        var endpoint = device.AudioEndpointVolume;
        endpoint.NotificationGuid = _context;
        for (int i = 0; i < endpoint.Channels.Count; i++) endpoint.Channels[i].NotificationGuid = _context;
        endpoint.OnVolumeNotification += OnVolume;
        _device = device;
        _endpoint = endpoint;
        _headphones = headphones;
        _uneven = false;
        float master = endpoint.MasterVolumeLevelScalar;
        _volume = master;
        if (!headphones) return;
        _canSplit = endpoint.Channels.Count >= 2;
        if (!Splitting) return;
        // Si ya estaban separados, el general es el del lado más alto y no hay que subir nada.
        _volume = EarLevels.Volume(master, _left, _right, master);
        Write();
    }

    private void Detach(bool present)
    {
        if (_endpoint is null) return;
        try
        {
            _endpoint.OnVolumeNotification -= OnVolume;
            if (present && _headphones && _uneven) Equalize(_endpoint.MasterVolumeLevelScalar);
        }
        catch (Exception e) when (IsAudioError(e))
        {
            // La salida ya no está.
        }
        _device?.Dispose();
        _device = null;
        _endpoint = null;
        _headphones = false;
        _canSplit = true;
        _uneven = false;
    }

    private void OnVolume(AudioVolumeNotificationData data)
    {
        if (data.EventContext != _context) Post(External);
    }

    /// <summary>Alguien cambió el volumen desde fuera de la app.</summary>
    private void External()
    {
        if (_endpoint is null) return;
        float master = _endpoint.MasterVolumeLevelScalar;
        _volume = _headphones && Splitting ? EarLevels.Volume(master, _left, _right, _volume) : master;
        // Al pasar por cero Windows pierde el balance: se repone.
        if (_headphones && Splitting && !Matches()) Write();
        Evaluate();
    }

    private void Refresh()
    {
        var prefs = _settings.Current;
        if (prefs.LeftLevel != _left || prefs.RightLevel != _right)
        {
            (_left, _right) = (prefs.LeftLevel, prefs.RightLevel);
            if (_headphones) Write();
        }
        Evaluate();
        Publish();
    }

    private bool Splitting => _canSplit && (_left < 100 || _right < 100);

    private bool IsOutput() => _headphones && (_default || Environment.TickCount64 - _lastSound < SoundHoldMs);

    private static int Percent(float value) => (int)Math.Round(value * 100);

    private void Write()
    {
        if (_endpoint is null) return;
        if (_headphones && Splitting)
        {
            var (left, right) = EarLevels.Channels(_volume, _left, _right);
            _endpoint.Channels[0].VolumeLevelScalar = left;
            _endpoint.Channels[1].VolumeLevelScalar = right;
            _uneven = true;
            if (Matches()) return;
            _canSplit = false;
            Equalize(_volume);
            _endpoint.MasterVolumeLevelScalar = _volume;
        }
        else if (_headphones && _uneven)
        {
            Equalize(_volume);
        }
        else
        {
            // Sin niveles por lado, el balance que tenga Windows se respeta.
            _endpoint.MasterVolumeLevelScalar = _volume;
        }
    }

    /// <summary>Lee lo escrito: hay salidas que ignoran el volumen por canal.</summary>
    private bool Matches()
    {
        var (left, right) = EarLevels.Channels(_volume, _left, _right);
        return Math.Abs(_endpoint!.Channels[0].VolumeLevelScalar - left) <= 0.03f &&
            Math.Abs(_endpoint.Channels[1].VolumeLevelScalar - right) <= 0.03f;
    }

    private void Equalize(float level)
    {
        _endpoint!.Channels[0].VolumeLevelScalar = level;
        _endpoint.Channels[1].VolumeLevelScalar = level;
        _uneven = false;
    }

    /// <summary>Volumen al conectar, límite y aviso de volumen alto.</summary>
    private void Evaluate()
    {
        long now = Environment.TickCount64;
        var prefs = _settings.Current;
        if (_headphones && _device!.AudioMeterInformation.MasterPeakValue > 0.0005f) _lastSound = now;
        bool output = IsOutput();

        if (_connect.ShouldApply(output)) _connectAt = now + ConnectDelayMs;
        if (_connectAt <= now)
        {
            _connectAt = null;
            if (output && ConnectVolume.Index(prefs, 100) is int start)
            {
                _volume = start / 100f;
                Write();
            }
        }
        if (output && VolumeLimit.Target(prefs.LimitVolume, Percent(_volume), 100, prefs.MaxVolume) is int limit)
        {
            _volume = limit / 100f;
            Write();
        }

        bool loud = prefs.WarnLoud && output && LoudVolumeMonitor.IsLoud(Percent(_volume), 100);
        bool music = loud && _ring is null && now - _lastSound < SoundHoldMs;
        var check = _monitor.Update(now, loud ? Percent(_volume) : 0, 100, music);
        Publish();
        if (check.Alert) LoudWarning?.Invoke();
    }

    private void Publish()
    {
        var next = new SoundState(_headphones, Percent(_volume), _left, _right, !_headphones || _canSplit, _ring is not null);
        if (next == _state) return;
        _state = next;
        Changed?.Invoke(next);
    }

    private bool StartRing()
    {
        StopRing();
        if (!_headphones) return false;
        WasapiOut? player = null;
        try
        {
            using var client = _device!.AudioClient;
            var mix = client.MixFormat;
            player = new WasapiOut(_device, AudioClientShareMode.Shared, true, 100);
            player.Init(new RingProvider(mix.SampleRate, Math.Min(mix.Channels, 2)));
            var current = player;
            player.PlaybackStopped += (_, _) => Post(() =>
            {
                if (!ReferenceEquals(_ring, current)) return;
                StopRing();
                Publish();
            });
            player.Play();
            _ring = player;
        }
        catch (Exception e) when (IsAudioError(e))
        {
            player?.Dispose();
        }
        Publish();
        return _ring is not null;
    }

    private void StopRing()
    {
        var player = _ring;
        if (player is null) return;
        _ring = null;
        try
        {
            player.Stop();
            player.Dispose();
        }
        catch (Exception e) when (IsAudioError(e))
        {
            // La salida ya no está.
        }
    }

    private sealed class RingProvider(int sampleRate, int channels) : IWaveProvider
    {
        private long _index;

        public WaveFormat WaveFormat { get; } = WaveFormat.CreateIeeeFloatWaveFormat(sampleRate, channels);

        public int Read(byte[] buffer, int offset, int count)
        {
            var samples = MemoryMarshal.Cast<byte, float>(buffer.AsSpan(offset, count));
            long end = (long)sampleRate * RingTone.Seconds;
            int written = 0;
            while (written + channels <= samples.Length && _index < end)
            {
                float value = (float)RingTone.Sample(_index++, sampleRate);
                samples.Slice(written, channels).Fill(value);
                written += channels;
            }
            return written * sizeof(float);
        }
    }

    private sealed class Notifications(Action changed) : IMMNotificationClient
    {
        public void OnDeviceStateChanged(string deviceId, DeviceState newState) => changed();
        public void OnDeviceAdded(string pwstrDeviceId) => changed();
        public void OnDeviceRemoved(string deviceId) => changed();
        public void OnDefaultDeviceChanged(DataFlow flow, Role role, string defaultDeviceId)
        {
            if (flow == DataFlow.Render) changed();
        }
        public void OnPropertyValueChanged(string pwstrDeviceId, PropertyKey key)
        {
        }
    }
}
