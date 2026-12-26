using ControlAirPods.Core.Bluetooth;
using ControlAirPods.Core.Model;
using ControlAirPods.Scene;
using ControlAirPods.Shell;
using ControlAirPods.Ui;
using LiquidGlassWinUI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Windows.UI;

namespace ControlAirPods.Pages;

/// <summary>Inicio: los audífonos en 3D, su estado y la batería.</summary>
internal sealed partial class HomePage : TabPage
{
    private readonly Services _services;
    private readonly AirPodsSceneView _scene = new() { Height = 300 };
    private readonly TextBlock _name = Look.Text("Control AirPods", 30, true, align: TextAlignment.Center);
    private readonly TextBlock _status = Look.Text("", 15, false, Palette.TextSecondary);
    private readonly Ellipse _dot = new() { Width = 9, Height = 9, VerticalAlignment = VerticalAlignment.Center };
    private readonly TextBlock _action = Look.Text("Conectar", 15, true, align: TextAlignment.Center);
    private readonly Button _connect;
    private readonly Border _card;
    private readonly TextBlock _cardText = Look.Text("");
    private readonly Button _settings;
    private readonly BatteryView _battery = new();
    private readonly TextBlock _batteryNote = Look.Footer("");

    /// <summary>Cada fotograma del 3D: la barra de cristal tiene que volver a copiar lo de detrás.</summary>
    public event Action? SceneMoved;

    public HomePage(Services services)
    {
        _services = services;
        _scene.FrameDrawn += (_, _) => SceneMoved?.Invoke();

        var stage = new Grid { Height = 356, Margin = new Thickness(0, -20, 0, 0) };
        var picture = new Grid { Background = Palette.Black };
        // Un resplandor muy suave detrás: da al cristal algo que doblar.
        picture.Children.Add(new Ellipse
        {
            Width = 440, Height = 330, VerticalAlignment = VerticalAlignment.Bottom,
            Fill = new RadialGradientBrush
            {
                GradientStops =
                {
                    new GradientStop { Color = Color.FromArgb(255, 20, 48, 92), Offset = 0 },
                    new GradientStop { Color = Color.FromArgb(255, 14, 18, 44), Offset = 0.5 },
                    new GradientStop { Color = Color.FromArgb(255, 0, 0, 0), Offset = 1 },
                },
            },
        });
        _scene.VerticalAlignment = VerticalAlignment.Top;
        picture.Children.Add(_scene);
        stage.Children.Add(picture);

        var glass = new LiquidGlass { Source = picture, Radius = 23, Width = 176, Height = 46, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Bottom, Edge = 18, Bend = 30 };
        _connect = new Button
        {
            Content = _action, Background = new SolidColorBrush(Microsoft.UI.Colors.Transparent), CornerRadius = new CornerRadius(23), Padding = new Thickness(0),
            VerticalAlignment = VerticalAlignment.Stretch, Style = (Style)Application.Current.Resources["PillButton"],
        };
        _connect.Click += async (_, _) => await ToggleAsync();
        glass.Children.Add(_connect);
        _scene.FrameDrawn += (_, _) => GlassCapture.Of(picture).Invalidate();
        stage.Children.Add(glass);

        var state = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 4, 0, 0) };
        state.Children.Add(_dot);
        state.Children.Add(_status);
        _name.Margin = new Thickness(0, 18, 0, 0);
        AutomationProperties.SetHeadingLevel(_name, Microsoft.UI.Xaml.Automation.Peers.AutomationHeadingLevel.Level1);
        AutomationProperties.SetLiveSetting(_status, Microsoft.UI.Xaml.Automation.Peers.AutomationLiveSetting.Polite);

        _settings = Look.Button("Abrir ajustes de Bluetooth", () => Links.Open("ms-settings:bluetooth"));
        _card = Look.Card(_cardText, _settings);
        _card.Margin = new Thickness(0, Look.SectionSpacing, 0, 0);

        Add(stage, _name, state, _card,
            Look.Section(Look.SectionTitle("Batería"), Look.Group(_battery), _batteryNote),
            Look.Section(Look.SectionTitle("Modo auditivo"),
                Look.Card(Look.Text("Windows no deja que las apps cambien el modo de ruido. Mantén pulsado el tallo del audífono para cambiarlo, o usa la app de Android.", 14, false, Palette.TextSecondary))));

        services.AirPods.Changed += _ => Post(Render);
        Render();
    }

    private async Task ToggleAsync()
    {
        if (_services.AirPods.State.Connection == ConnectionState.Connected) await _services.AirPods.DisconnectAsync();
        else await _services.AirPods.ConnectAsync();
    }

    private void Render()
    {
        AirPodsState state = _services.AirPods.State;
        _name.Text = state.Device?.Name ?? "Control AirPods";
        (_status.Text, _dot.Fill) = state.Connection switch
        {
            ConnectionState.Connected => ("Conectado", Palette.Green),
            ConnectionState.Connecting => ("Conectando…", Palette.Yellow),
            ConnectionState.BluetoothOff => ("Bluetooth apagado", Palette.StatusGray),
            ConnectionState.NoDevice => ("No hay AirPods emparejados", Palette.StatusGray),
            _ => ("Desconectado", Palette.StatusGray),
        };
        bool known = state.Device is not null && state.Connection != ConnectionState.BluetoothOff;
        _action.Text = state.Connection switch { ConnectionState.Connected => "Desconectar", ConnectionState.Connecting => "Conectando…", _ => "Conectar" };
        AutomationProperties.SetName(_connect, _action.Text);
        _connect.IsEnabled = known && state.Connection != ConnectionState.Connecting;

        _cardText.Text = state.Connection switch
        {
            ConnectionState.BluetoothOff => "Activa el Bluetooth de Windows para conectar tus AirPods.",
            ConnectionState.NoDevice => "Empareja los AirPods con este PC: abre el estuche, mantén pulsado su botón y añádelos en los ajustes de Bluetooth.",
            _ => state.Problem ?? "",
        };
        _card.Show(_cardText.Text.Length > 0);
        _scene.Placement = Placement.From(state);
        _battery.Show(state.Battery);
        _batteryNote.Text = state.BatterySeen is null
            ? "Aparecerá cuando los audífonos la anuncien. Si tarda, abre el estuche cerca del PC."
            : "La anuncian los propios audífonos de vez en cuando, en pasos del 10\u00A0%.";
    }
}
