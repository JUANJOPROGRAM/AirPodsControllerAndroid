using ControlAirPods.Core.Bluetooth;
using ControlAirPods.Core.Update;
using ControlAirPods.Shell;
using LiquidGlassWinUI;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml;

namespace ControlAirPods;

public partial class App : Application
{
    private const string ShowEvent = @"Local\ControlAirPods.Mostrar";
    private EventWaitHandle? _show;
    private Services? _services;
    private MainWindow? _window;
    private TrayIcon? _tray;
    private PopupWindow? _popup;
    private DispatcherQueue? _queue;
    private bool _connected;
    private bool _started;

    public App()
    {
        InitializeComponent();
        UnhandledException += (_, e) => Log(e.Exception);
    }

    protected override void OnLaunched(LaunchActivatedEventArgs args)
    {
        string[] options = Environment.GetCommandLineArgs();
        // Una sola copia: la segunda enseña la ventana de la primera y se va.
        _show = new EventWaitHandle(false, EventResetMode.AutoReset, ShowEvent, out bool first);
        // Tras actualizar, la copia anterior tarda un momento en cerrarse.
        for (int i = 0; !first && i < 20 && options.Contains("--actualizada"); i++)
        {
            _show.Dispose();
            Thread.Sleep(250);
            _show = new EventWaitHandle(false, EventResetMode.AutoReset, ShowEvent, out first);
        }
        if (!first)
        {
            _show.Set();
            Environment.Exit(0);
        }

        _queue = DispatcherQueue.GetForCurrentThread();
        _services = CreateServices(options);
        UpdateService.CleanUp();
        GlassLevel.Clarity = _services.Settings.Current.GlassClarity;
        string icon = ExtractIcon(_services.Settings.Folder);
        _window = new MainWindow(_services, icon);
        _tray = new TrayIcon(_window.Handle, icon) { Menu = TrayMenu };
        _tray.Open += _window.Open;
        ThreadPool.RegisterWaitForSingleObject(_show, (_, _) => _queue.TryEnqueue(_window.Open), null, Timeout.Infinite, executeOnlyOnce: false);

        _connected = _services.AirPods.State.Connection == ConnectionState.Connected;
        _services.AirPods.Changed += state => _queue.TryEnqueue(() => OnAirPods(state));
        _services.Sound.LoudWarning += () => _queue.TryEnqueue(() => ShowPopup(loud: true));
        _window.Closed += (_, _) => Finish();
        if (!options.Contains(Startup.Background)) _window.Open();
#if DEBUG
        if (options.FirstOrDefault(o => o.StartsWith("--pagina=")) is { } page) _window.Select(int.Parse(page[9..]));
#endif
        Start();
    }

    private async void Start()
    {
        try
        {
            await _services!.AirPods.StartAsync();
            // Los que ya estaban conectados al abrir la app no son una novedad.
            _started = true;
            _services.Sound.Start();
            _services.Find.Start();
            await _services.Updates.CheckAsync(automatic: true);
        }
        catch (Exception e)
        {
            // Sin adaptador Bluetooth, por ejemplo, la app sigue abierta y lo explica en Inicio.
            Log(e);
        }
    }

    private void OnAirPods(AirPodsState state)
    {
        bool connected = state.Connection == ConnectionState.Connected;
        string battery = string.Join(" · ", new[] { ("Izq.", state.Battery.Left), ("Der.", state.Battery.Right), ("Estuche", state.Battery.Case) }
            .Where(part => part.Item2?.Level is not null).Select(part => $"{part.Item1} {part.Item2!.Level} %"));
        _tray!.Tip = (state.Device?.Name ?? "Control AirPods") + (connected ? battery.Length > 0 ? "\n" + battery : "\nConectado" : "\nDesconectado");
        if (connected && !_connected && _started && !_window!.InUse && _services!.Settings.Current.PopupOnConnect) ShowPopup(loud: false);
        _connected = connected;
    }

    private void ShowPopup(bool loud)
    {
        _popup?.Close();
        _popup = new PopupWindow(_services!, loud, _window!.Open);
        _popup.Closed += (sender, _) => { if (ReferenceEquals(_popup, sender)) _popup = null; };
        _popup.Appear();
    }

    private IReadOnlyList<(string, Action)> TrayMenu()
    {
        ConnectionState state = _services!.AirPods.State.Connection;
        var items = new List<(string, Action)> { ("Abrir Control AirPods", _window!.Open) };
        if (state == ConnectionState.Connected) items.Add(("Desconectar", () => _ = _services.AirPods.DisconnectAsync()));
        if (state == ConnectionState.Disconnected) items.Add(("Conectar", () => _ = _services.AirPods.ConnectAsync()));
        items.Add(("Salir", Quit));
        return items;
    }

    internal static void Quit()
    {
        var app = (App)Current;
        app._window!.Closing = true;
        app._window.Close();
    }

    private void Finish()
    {
        _popup?.Close();
        _tray?.Dispose();
        _services?.Dispose();
        Environment.Exit(0);
    }

    private static Services CreateServices(string[] options)
    {
#if DEBUG
        if (options.Contains("--demo")) return Demo.Create();
#endif
        return Services.Create();
    }

    /// <summary>La barra de tareas y el reloj piden el icono en un archivo.</summary>
    private static string ExtractIcon(string folder)
    {
        string file = Path.Combine(folder, "app.ico");
        try
        {
            Directory.CreateDirectory(folder);
            using Stream source = typeof(App).Assembly.GetManifestResourceStream("app.ico")!;
            if (!File.Exists(file) || new FileInfo(file).Length != source.Length)
            {
                using FileStream target = File.Create(file);
                source.CopyTo(target);
            }
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            Log(e);
        }
        return file;
    }

    private static void Log(Exception error)
    {
        try
        {
            string folder = new Core.Settings().Folder;
            Directory.CreateDirectory(folder);
            File.WriteAllText(Path.Combine(folder, "error.txt"), $"{DateTime.Now:s}\n{error}");
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            // Si tampoco se puede escribir, no hay dónde contarlo.
        }
    }
}
