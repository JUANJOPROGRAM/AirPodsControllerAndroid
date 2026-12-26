using ControlAirPods.Core;
using ControlAirPods.Core.Bluetooth;
using ControlAirPods.Core.Update;
using ControlAirPods.Shell;
using ControlAirPods.Ui;
using LiquidGlassWinUI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;

namespace ControlAirPods.Pages;

/// <summary>Ajustes: dispositivos, cristal, comportamiento en Windows y actualizaciones.</summary>
internal sealed partial class SettingsPage : TabPage
{
    private readonly Services _services;
    private readonly StackPanel _devices = Look.Section();
    private readonly SliderRow _glass = new("Cristal", format: value => $"{(value < 34 ? "Opaco" : value < 67 ? "Equilibrado" : "Translúcido")} · {value}");
    private readonly SwitchRow _popup = new("Ventana al conectar");
    private readonly SwitchRow _tray = new("Seguir junto al reloj al cerrar");
    private readonly SwitchRow _startup = new("Abrir al iniciar Windows");
    private readonly TextBlock _updateText = Look.Text("", 14, false, Palette.TextSecondary);
    private readonly TextBlock _notes = Look.Text("", 13, false, Palette.TextSecondary);
    private readonly ProgressBar _progress = new() { Maximum = 100, Foreground = Palette.Blue };
    private readonly Button _update;
    private readonly Button _page;
    private IReadOnlyList<AirPodsDevice> _shown = [];

    public SettingsPage(Services services)
    {
        _services = services;
        Settings settings = services.Settings;

        // Se ve mientras se arrastra, pero se guarda al soltar.
        _glass.Moving += value => GlassLevel.Clarity = value;
        _glass.Settled += value => settings.Update(p => p with { GlassClarity = value });
        _popup.Toggled += on => settings.Update(p => p with { PopupOnConnect = on });
        _tray.Toggled += on => settings.Update(p => p with { KeepInTray = on });
        _startup.Toggled += on => { Startup.Set(on); _startup.IsOn = Startup.IsOn; };

        var ends = new Grid { Padding = new Thickness(18, 0, 18, 12) };
        TextBlock clear = Look.Text("Más translúcido", 12.5, false, Palette.TextSecondary);
        clear.HorizontalAlignment = HorizontalAlignment.Right;
        ends.Children.Add(Look.Text("Más opaco", 12.5, false, Palette.TextSecondary));
        ends.Children.Add(clear);
        var glass = new StackPanel();
        glass.Children.Add(_glass);
        glass.Children.Add(ends);

        _update = Look.Button("Buscar actualizaciones", UpdateClick, filled: false);
        _page = Look.Button("Abrir la página de la versión", () => Links.Open(_services.Updates.State.PageUrl ?? Links.Releases), filled: false);

        Add(Look.PageTitle("Ajustes"), _devices,
            Look.Section(Look.SectionTitle("Liquid Glass"), Look.Group(glass),
                Look.Footer("Desliza y mira la barra de abajo: cambia al momento.")),
            Look.Section(Look.SectionTitle("En Windows"), Look.Group(_popup, _tray, _startup),
                Look.Footer("La ventana al conectar y el límite de volumen funcionan mientras la app esté abierta o junto al reloj.")),
            Look.Section(Look.SectionTitle("Actualizaciones"),
                Look.Card(Look.Text($"Versión instalada: {services.Updates.InstalledVersion}"), _updateText, _notes, _progress, _update, _page)),
            Look.Section(Look.Group(Look.LinkRow("Ver el proyecto en GitHub", () => Links.Open(Links.Repository))),
                Look.Footer("Proyecto sin relación con Apple. AirPods es una marca de Apple Inc.")));

        services.AirPods.Changed += _ => Post(RenderDevices);
        services.Updates.Changed += _ => Post(RenderUpdate);
        Loaded += (_, _) => _startup.IsOn = Startup.IsOn;
        Preferences current = settings.Current;
        _glass.Show(current.GlassClarity);
        (_popup.IsOn, _tray.IsOn) = (current.PopupOnConnect, current.KeepInTray);
        RenderDevices();
        RenderUpdate();
    }

    private void RenderDevices()
    {
        AirPodsState state = _services.AirPods.State;
        _devices.Show(state.Candidates.Count > 1);
        if (_shown.SequenceEqual(state.Candidates)) return;
        _shown = state.Candidates;
        _devices.Children.Clear();
        _devices.Children.Add(Look.SectionTitle("Dispositivos"));
        _devices.Children.Add(Look.Group([.. state.Candidates.Select(device =>
            Look.LinkRow($"{device.Name} · {(device.IsConnected ? "Conectado" : "Desconectado")}", () => _services.AirPods.Select(device.Id), Palette.Text))]));
    }

    private async void UpdateClick()
    {
        IUpdateService updates = _services.Updates;
        switch (updates.State.Stage)
        {
            case UpdateStage.Available when updates.State.SizeBytes > 0: await updates.DownloadAsync(); break;
            case UpdateStage.Failed when updates.State.Version is not null: await updates.DownloadAsync(); break;
            case UpdateStage.Downloading: updates.Cancel(); break;
            case UpdateStage.Ready: if (updates.Install()) App.Quit(); break;
            default: await updates.CheckAsync(automatic: false); break;
        }
    }

    private void RenderUpdate()
    {
        UpdateState state = _services.Updates.State;
        bool downloadable = state.Stage == UpdateStage.Available && state.SizeBytes > 0;
        _updateText.Text = state.Stage switch
        {
            UpdateStage.Checking => "Buscando actualizaciones…",
            UpdateStage.UpToDate => "Tienes la última versión",
            UpdateStage.Available when downloadable => $"Versión {state.Version} disponible · {state.SizeBytes / 1_000_000.0:0} MB",
            UpdateStage.Available => $"Versión {state.Version} disponible. No trae los datos para comprobar la descarga: puedes verla en GitHub.",
            UpdateStage.Downloading => $"Descargando la versión {state.Version}: {state.Percent} %",
            UpdateStage.Ready => $"Versión {state.Version} lista para instalar",
            UpdateStage.Failed => state.Problem ?? "No se pudo completar la actualización.",
            _ => "",
        };
        _updateText.Foreground = state.Stage == UpdateStage.Failed ? Palette.Red : Palette.TextSecondary;
        _updateText.Show(_updateText.Text.Length > 0);
        _notes.Text = state.Notes ?? "";
        _notes.Show(state.Stage is UpdateStage.Available or UpdateStage.Ready && _notes.Text.Length > 0);
        _progress.Value = state.Percent;
        _progress.Show(state.Stage == UpdateStage.Downloading);
        _update.Content = state.Stage switch
        {
            UpdateStage.Available when downloadable => "Descargar y actualizar",
            UpdateStage.Downloading => "Cancelar",
            UpdateStage.Ready => "Instalar y volver a abrir",
            UpdateStage.Failed => "Reintentar",
            _ => "Buscar actualizaciones",
        };
        _update.IsEnabled = state.Stage != UpdateStage.Checking;
        _page.Show(state.Stage == UpdateStage.Available && !downloadable);
    }
}
