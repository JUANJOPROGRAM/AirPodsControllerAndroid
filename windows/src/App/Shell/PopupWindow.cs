using System.Diagnostics;
using ControlAirPods.Core.Bluetooth;
using ControlAirPods.Core.Model;
using ControlAirPods.Scene;
using ControlAirPods.Ui;
using LiquidGlassWinUI;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Windows.Graphics;

namespace ControlAirPods.Shell;

/// <summary>
/// Hoja que sube desde abajo a la derecha al conectar, como en el iPhone, o con el aviso de volumen alto.
/// No quita el foco a lo que se esté usando y se va sola.
/// </summary>
internal sealed partial class PopupWindow : Window
{
    private const double SheetWidth = 380, Gap = 14;
    private readonly Services _services;
    private readonly bool _loud;
    private readonly BatteryView _battery = new();
    private readonly AirPodsSceneView? _scene;
    private readonly DispatcherQueueTimer _hide;
    private readonly Spring _slide = new(1);
    private RectInt32 _place;
    private int _below;
    private long _last;
    private double _target;
    private bool _closed;

    public PopupWindow(Services services, bool loud, Action openApp)
    {
        _services = services;
        _loud = loud;
        Title = "Control AirPods";
        var sheet = new StackPanel { Padding = new Thickness(18, 16, 18, 18), Spacing = 10, Width = SheetWidth, VerticalAlignment = VerticalAlignment.Top };
        var root = new Grid { Background = Palette.Card, RequestedTheme = ElementTheme.Dark };
        root.Children.Add(sheet);

        TextBlock title = Look.Text(loud ? "Volumen alto" : services.AirPods.State.Device?.Name ?? "AirPods", 20, true, align: TextAlignment.Center);
        title.Margin = new Thickness(36, 2, 36, 0);
        sheet.Children.Add(title);
        if (loud)
        {
            sheet.Children.Add(Look.Text("Llevas un rato escuchando muy alto. Bajarlo ayuda a cuidar tu audición.", 14, false, Palette.TextSecondary, TextAlignment.Center));
            sheet.Children.Add(Look.Button("Bajar volumen", () => { services.Sound.LowerVolume(); Leave(); }));
            sheet.Children.Add(Look.Button("Ahora no", Leave, filled: false));
        }
        else
        {
            _scene = new AirPodsSceneView { Height = 210, Placement = Placement.From(services.AirPods.State) };
            sheet.Children.Add(_scene);
            sheet.Children.Add(_battery);
            sheet.Children.Add(Look.Button("Abrir la app", () => { openApp(); Leave(); }, filled: false));
        }
        var close = new Button
        {
            Content = Icons.Draw(Icons.Close, 13, Palette.TextSecondary), Style = (Style)Application.Current.Resources["PillButton"], Background = Palette.CardSecondary,
            Width = 32, Height = 32, MinHeight = 0, Padding = new Thickness(0), CornerRadius = new CornerRadius(16),
            HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(14),
        };
        AutomationProperties.SetName(close, "Cerrar");
        close.Click += (_, _) => Leave();
        root.Children.Add(close);
        Content = root;

        var presenter = OverlappedPresenter.CreateForContextMenu();
        presenter.IsAlwaysOnTop = true;
        AppWindow.SetPresenter(presenter);
        AppWindow.IsShownInSwitchers = false;
        IntPtr handle = WinRT.Interop.WindowNative.GetWindowHandle(this);
        // No se activa al aparecer ni al pulsarla (WS_EX_NOACTIVATE), y con esquinas redondas.
        Native.SetWindowLong(handle, -20, Native.GetWindowLong(handle, -20) | 0x08000000);
        int round = 2;
        Native.DwmSetWindowAttribute(handle, 33, ref round, sizeof(int));

        _hide = DispatcherQueue.CreateTimer();
        _hide.Interval = TimeSpan.FromSeconds(loud ? 15 : 8);
        _hide.IsRepeating = false;
        _hide.Tick += (_, _) => Leave();
        root.PointerEntered += (_, _) => _hide.Stop();
        root.PointerExited += (_, _) => _hide.Start();

        services.AirPods.Changed += OnAirPods;
        Closed += (_, _) =>
        {
            _closed = true;
            _hide.Stop();
            CompositionTarget.Rendering -= OnFrame;
            services.AirPods.Changed -= OnAirPods;
        };
        _battery.Show(services.AirPods.State.Battery);
        // El alto exacto depende del tamaño de letra del equipo: solo se sabe al colocar el contenido.
        sheet.SizeChanged += (_, e) => Fit(e.NewSize.Height);
    }

    private void Fit(double height)
    {
        double scale = Native.GetDpiForWindow(WinRT.Interop.WindowNative.GetWindowHandle(this)) / 96.0;
        RectInt32 work = DisplayArea.Primary.WorkArea;
        int w = (int)(SheetWidth * scale), h = (int)Math.Ceiling(height * scale), gap = (int)(Gap * scale);
        _place = new RectInt32(work.X + work.Width - w - gap, work.Y + work.Height - h - gap, w, h);
        _below = h + gap;
        Place();
    }

    public void Appear()
    {
        Fit(_loud ? 218 : 470);
        bool still = !new Windows.UI.ViewManagement.UISettings().AnimationsEnabled;
        if (still) _slide.Snap(0);
        Place();
        AppWindow.Show(activateWindow: false);
        _hide.Start();
        if (!still) Run(0);
    }

    private void Leave()
    {
        if (_closed) return;
        _hide.Stop();
        Run(1);
    }

    private void Run(double target)
    {
        _target = target;
        _last = Stopwatch.GetTimestamp();
        CompositionTarget.Rendering -= OnFrame;
        CompositionTarget.Rendering += OnFrame;
    }

    private void OnFrame(object? sender, object e)
    {
        long now = Stopwatch.GetTimestamp();
        bool done = _slide.Step(_target, (now - _last) / (double)Stopwatch.Frequency, 190, 0.9);
        _last = now;
        Place();
        if (!done) return;
        CompositionTarget.Rendering -= OnFrame;
        if (_target == 1) Close();
    }

    private void Place() => AppWindow.MoveAndResize(new RectInt32(_place.X, _place.Y + (int)(_below * _slide.Value), _place.Width, _place.Height));

    private void OnAirPods(AirPodsState state) => DispatcherQueue.TryEnqueue(() =>
    {
        if (_closed) return;
        _battery.Show(state.Battery);
        if (_scene is not null) _scene.Placement = Placement.From(state);
        if (!_loud && state.Connection != ConnectionState.Connected) Leave();
    });
}
