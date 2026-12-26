using System.Globalization;
using ControlAirPods.Core.Bluetooth;
using ControlAirPods.Core.Location;
using ControlAirPods.Shell;
using ControlAirPods.Ui;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Shapes;

namespace ControlAirPods.Pages;

/// <summary>Buscar: última ubicación en el mapa, hacerlos sonar y cercanía por la señal.</summary>
internal sealed partial class FindPage : TabPage
{
    private readonly Services _services;
    private readonly MapView _map;
    private readonly Border _empty;
    private readonly TextBlock _emptyTitle = Look.Text("", 20, true, align: TextAlignment.Center);
    private readonly TextBlock _emptyText = Look.Text("", 14, false, Palette.TextSecondary, TextAlignment.Center);
    private readonly Button _activate;
    private readonly Border _place;
    private readonly TextBlock _name = Look.Text("", 18, true);
    private readonly TextBlock _seen = Look.Text("", 14, false, Palette.TextSecondary);
    private readonly Button _ring;
    private readonly TextBlock _ringNote = Look.Footer("Para hacerlos sonar tienen que estar conectados como salida de audio.");
    private readonly SwitchRow _save = new("Guardar la última ubicación");
    private readonly Button _delete;
    private readonly TextBlock _denied = Look.Footer("Windows no permite usar la ubicación. Actívala en Configuración > Privacidad y seguridad > Ubicación, también para las aplicaciones de escritorio.");
    private readonly Button _permission;

    private readonly NearnessMeter _meter = new();
    private readonly TextBlock _near = Look.Text("Sin señal", 20, true, align: TextAlignment.Center);
    private readonly Ellipse _pulse = new() { Fill = Palette.Blue, Opacity = 0.18, Width = 60, Height = 60 };
    private readonly Grid _radar = new() { Height = 170 };
    private readonly Button _search;
    private readonly DispatcherTimer _clock = new() { Interval = TimeSpan.FromSeconds(1) };
    private bool _searching;

    public FindPage(Services services)
    {
        _services = services;
        _map = new MapView(services.Find) { Margin = new Thickness(0, Look.SectionSpacing, 0, 0) };
        _map.Drawn += () => { if (Parent is FrameworkElement source) LiquidGlassWinUI.GlassCapture.Of(source).Invalidate(); };

        var badge = new Grid { Width = 72, Height = 72, CornerRadius = new CornerRadius(36), Background = Palette.Of(0x2E0A84FF), HorizontalAlignment = HorizontalAlignment.Center };
        FrameworkElement pin = Icons.Draw(Icons.Pin, 36, Palette.Blue);
        badge.Children.Add(pin);
        _activate = Look.Button("Activar", Enable);
        _empty = Look.Card(badge, _emptyTitle, _emptyText, _activate);
        _empty.Margin = new Thickness(0, Look.SectionSpacing, 0, 0);

        Button open = Look.Button("Abrir en el mapa", OpenMap);
        _place = Look.Card(_name, _seen, Look.Text("Es donde estaba este PC la última vez que estuvo conectado a ellos.", 13, false, Palette.TextSecondary), open);
        _place.Margin = new Thickness(0, 12, 0, 0);

        _ring = Look.Button("Hacer sonar", Ring, filled: false);
        _permission = Look.LinkRow("Abrir los permisos de ubicación", () => Links.Open("ms-settings:privacy-location"));
        _delete = Look.LinkRow("Borrar ubicaciones", Delete, Palette.Red);
        _save.Toggled += on =>
        {
            if (on) Enable();
            else _services.Settings.Update(p => p with { SaveLocation = false });
        };

        _radar.Children.Add(_pulse);
        _radar.Children.Add(_near);
        _radar.Show(false);
        _search = Look.Button("Empezar", () => Search(!_searching), filled: false);
        AutomationProperties.SetLiveSetting(_near, Microsoft.UI.Xaml.Automation.Peers.AutomationLiveSetting.Polite);

        Add(Look.PageTitle("Buscar"), _empty, _map, _place,
            Look.Section(Look.SectionTitle("Sonido"), Look.Card(_ring), _ringNote),
            Look.Section(Look.SectionTitle("Encontrar cerca"), Look.Card(_radar, _search),
                Look.Footer("Es orientativo: se guía por la fuerza de la señal. Otros AirPods próximos pueden confundirlo y con el estuche cerrado no emiten.")),
            Look.Section(Look.SectionTitle("Ubicación"), Look.Group(_save, _permission, _delete), _denied,
                Look.Footer("La ubicación es aproximada: un PC la calcula con las redes Wi-Fi, no con GPS. Se guarda solo en este PC. Para mostrar el mapa se consulta a OpenStreetMap.")));

        services.AirPods.Changed += _ => Post(Render);
        services.Sound.Changed += _ => Post(Render);
        services.Find.Changed += () => Post(Render);
        services.Settings.Changed += _ => Post(Render);
        _clock.Tick += (_, _) =>
        {
            if (_searching) ShowNearness(_meter.Current(Environment.TickCount64));
            RenderSeen();
        };
        // Al cambiar de pestaña la página se oculta: se deja de medir y de contar.
        RegisterPropertyChangedCallback(VisibilityProperty, (_, _) =>
        {
            if (Visibility == Visibility.Visible) _clock.Start();
            else { _clock.Stop(); Search(false); }
        });
        Render();
    }

    private void Render()
    {
        LastPlace? last = _services.Find.Last;
        bool saving = _services.Settings.Current.SaveLocation;
        bool denied = _services.Find.Access == LocationAccess.Denied;
        _empty.Show(last is null);
        _map.Show(last is not null);
        _place.Show(last is not null);
        _emptyTitle.Text = saving ? "Aún no hay ubicación" : "¿Dónde los dejaste?";
        _emptyText.Text = saving ? "Se guardará al conectar los audífonos."
            : "La app puede guardar dónde estaba este PC la última vez que estuvo conectado a tus audífonos. Los AirPods no tienen GPS.";
        _activate.Show(!saving);
        _name.Text = _services.AirPods.State.Device?.Name ?? "AirPods";
        RenderSeen();
        if (last is not null) _map.Show(last, $"Mapa. Audífonos: ubicación guardada. {_seen.Text}.");

        var sound = _services.Sound.State;
        _ring.Content = sound.Ringing ? "Parar" : "Hacer sonar";
        _ring.IsEnabled = sound.Active;
        _ringNote.Show(!sound.Active);
        _save.IsOn = saving && !denied;
        _denied.Show(denied);
        _permission.Show(denied);
        _delete.IsEnabled = last is not null;
    }

    private void RenderSeen()
    {
        if (_services.Find.Last is not { } last) return;
        TimeSpan ago = DateTimeOffset.Now - last.Seen;
        _seen.Text = _services.AirPods.State.Connection == ConnectionState.Connected ? "Conectados ahora"
            : ago.TotalMinutes < 1 ? "Vistos hace un momento"
            : ago.TotalHours < 1 ? $"Vistos hace {(int)ago.TotalMinutes} min"
            : ago.TotalDays < 1 ? $"Vistos hace {(int)ago.TotalHours} h"
            : $"Vistos hace {(int)ago.TotalDays} {((int)ago.TotalDays == 1 ? "día" : "días")}";
    }

    private async void Enable()
    {
        await _services.Find.EnableAsync();
        Render();
    }

    private void OpenMap()
    {
        if (_services.Find.Last is not { } last) return;
        string latitude = last.Latitude.ToString("0.#####", CultureInfo.InvariantCulture), longitude = last.Longitude.ToString("0.#####", CultureInfo.InvariantCulture);
        Links.Open($"https://www.openstreetmap.org/?mlat={latitude}&mlon={longitude}#map=17/{latitude}/{longitude}");
    }

    private async void Ring()
    {
        if (_services.Sound.State.Ringing) _services.Sound.StopRinging();
        else if (await Confirm("Antes de hacerlos sonar", "Asegúrate de que nadie los lleva puestos. Los pitidos empiezan suaves, van subiendo y paran a los 30 segundos.", "Hacer sonar"))
            _services.Sound.Ring();
    }

    private async void Delete()
    {
        if (!await Confirm("¿Borrar las ubicaciones?", "Se borrarán la ubicación guardada y el mapa descargado. No se puede deshacer.", "Borrar")) return;
        _services.Find.Delete();
        _map.Clear();
    }

    private async Task<bool> Confirm(string title, string text, string action)
    {
        var dialog = new ContentDialog
        {
            XamlRoot = XamlRoot, Title = title, Content = Look.Text(text, 14), PrimaryButtonText = action, CloseButtonText = "Cancelar",
            DefaultButton = ContentDialogButton.Close, RequestedTheme = ElementTheme.Dark, CornerRadius = new CornerRadius(24),
        };
        return await dialog.ShowAsync() == ContentDialogResult.Primary;
    }

    private void OnSignal(int power) => Post(() => { if (_searching) ShowNearness(_meter.Offer(power, Environment.TickCount64)); });

    private void Search(bool on)
    {
        if (_searching == on) return;
        _searching = on;
        // Mientras alguien escucha la señal, el PC busca también con los audífonos desconectados.
        if (on) _services.AirPods.Signal += OnSignal;
        else _services.AirPods.Signal -= OnSignal;
        _search.Content = on ? "Parar" : "Empezar";
        _radar.Show(on);
        if (on) ShowNearness(_meter.Current(Environment.TickCount64));
    }

    private void ShowNearness(Nearness level)
    {
        (string text, var color) = level switch
        {
            Nearness.VeryNear => ("Muy cerca", Palette.Green),
            Nearness.Near => ("Cerca", Palette.Blue),
            Nearness.Far => ("Lejos", Palette.Amber),
            _ => ("Sin señal", Palette.StatusGray),
        };
        if (_near.Text != text) _near.Text = text;
        _pulse.Fill = color;
        _pulse.Width = _pulse.Height = 60 + 110 * _meter.Strength;
    }
}
