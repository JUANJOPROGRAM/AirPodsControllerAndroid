#if DEBUG
using ControlAirPods.Core;
using ControlAirPods.Core.Audio;
using ControlAirPods.Core.Bluetooth;
using ControlAirPods.Core.Location;
using ControlAirPods.Core.Model;
using ControlAirPods.Core.Update;

namespace ControlAirPods.Shell;

/// <summary>Datos inventados para ver las pantallas sin audífonos: ControlAirPods.exe --demo. No existe en la versión publicada.</summary>
internal static class Demo
{
    public static Services Create()
    {
        var settings = new Settings(Path.Combine(Path.GetTempPath(), "ControlAirPods-demo"));
        var airPods = new AirPods();
        return new Services(settings, airPods, new Sound(), new Find(settings, airPods), new UpdateService(settings, "0.0.1"));
    }

    private sealed class AirPods : IAirPodsService
    {
        private static readonly AirPodsDevice Device = new("demo", "AirPods Pro", true);

        public AirPodsState State { get; private set; } = new(ConnectionState.Disconnected, Device, [Device], new BatteryState(), null, null);
        public event Action<AirPodsState>? Changed;
        public event Action<int>? Signal;

        public Task StartAsync()
        {
            _ = Task.Run(async () =>
            {
                await Task.Delay(1500);
                await ConnectAsync();
                for (int i = 0; ; i++)
                {
                    await Task.Delay(500);
                    Signal?.Invoke(-70 + (int)(20 * Math.Sin(i / 10.0)));
                }
            });
            return Task.CompletedTask;
        }

        public async Task ConnectAsync()
        {
            Set(State with { Connection = ConnectionState.Connecting });
            await Task.Delay(1200);
            Set(State with
            {
                Connection = ConnectionState.Connected,
                Battery = new BatteryState(new BudBattery(80, ChargeStatus.Discharging), new BudBattery(70, ChargeStatus.Discharging), new BudBattery(20, ChargeStatus.Charging)),
                Positions = new SidePositions(EarPosition.InEar, EarPosition.InEar), BatterySeen = DateTimeOffset.Now,
            });
        }

        public Task DisconnectAsync()
        {
            Set(new AirPodsState(ConnectionState.Disconnected, Device, [Device], new BatteryState(), null, null));
            return Task.CompletedTask;
        }

        public void Select(string deviceId) { }
        public void Dispose() { }

        private void Set(AirPodsState state)
        {
            State = state;
            Changed?.Invoke(state);
        }
    }

    private sealed class Sound : ISoundService
    {
        public SoundState State { get; private set; } = new(true, 45, 100, 80, true, false);
        public event Action<SoundState>? Changed;
        public event Action? LoudWarning;
        public void Start()
        {
            if (Environment.GetCommandLineArgs().Contains("--alto")) LoudWarning?.Invoke();
        }
        public void SetVolume(int percent) => Set(State with { Volume = percent });
        public void SetEars(int left, int right) => Set(State with { Left = left, Right = right });
        public void LowerVolume() => SetVolume(50);
        public bool Ring() { Set(State with { Ringing = true }); return true; }
        public void StopRinging() => Set(State with { Ringing = false });
        public void Dispose() { }

        private void Set(SoundState state)
        {
            State = state;
            Changed?.Invoke(state);
        }
    }

    /// <summary>Mapa de verdad en un sitio público cualquiera.</summary>
    private sealed class Find(Settings settings, IAirPodsService airPods) : IFindService
    {
        private readonly FindService _real = new(settings, airPods);
        public LastPlace? Last { get; private set; } = new(40.41694, -3.70347, 40, DateTimeOffset.Now.AddMinutes(-12));
        public LocationAccess Access => LocationAccess.Allowed;
        public event Action? Changed;
        public void Start() { }
        public Task<bool> EnableAsync() { settings.Update(p => p with { SaveLocation = true }); return Task.FromResult(true); }
        public void Delete() { Last = null; Changed?.Invoke(); }
        public Task<byte[]?> TileAsync(int zoom, int x, int y, CancellationToken cancel) => _real.TileAsync(zoom, x, y, cancel);
        public void Dispose() => _real.Dispose();
    }
}
#endif
