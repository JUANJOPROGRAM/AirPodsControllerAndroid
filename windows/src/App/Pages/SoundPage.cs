using ControlAirPods.Core.Audio;
using ControlAirPods.Shell;
using ControlAirPods.Ui;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;

namespace ControlAirPods.Pages;

/// <summary>Sonido: volumen, nivel de cada audífono, volumen al conectar y cuidado de la audición.</summary>
internal sealed partial class SoundPage : TabPage
{
    private readonly Services _services;
    private readonly TextBlock _status = Look.Text("", 14, false, Palette.TextSecondary);
    private readonly TextBlock _volumeTitle = Look.SectionTitle("Volumen");
    private readonly SliderRow _volume = new("Volumen");
    private readonly SliderRow _left = new("Izquierdo");
    private readonly SliderRow _right = new("Derecho");
    private readonly Button _match;
    private readonly TextBlock _earsNote = Look.Footer("Esta salida no deja separar los dos audífonos.");
    private readonly SwitchRow _start = new("Empezar siempre igual");
    private readonly SliderRow _startLevel = new("Volumen inicial", 5, 100, 5);
    private readonly SwitchRow _limit = new("Limitar el volumen");
    private readonly SliderRow _maximum = new("Volumen máximo", 30, 95, 5);
    private readonly SwitchRow _warn = new("Avisar si está muy alto");

    public SoundPage(Services services)
    {
        _services = services;
        ISoundService sound = services.Sound;
        _status.Margin = new Thickness(18, 4, 18, 0);
        _match = Look.LinkRow("Igualar", () => sound.SetEars(100, 100));

        _volume.Moving += sound.SetVolume;
        _left.Moving += value => sound.SetEars(value, sound.State.Right);
        _right.Moving += value => sound.SetEars(sound.State.Left, value);
        _start.Toggled += on => services.Settings.Update(p => p with { StartVolumeEnabled = on });
        _startLevel.Settled += value => services.Settings.Update(p => p with { StartVolume = value });
        _limit.Toggled += on => services.Settings.Update(p => p with { LimitVolume = on });
        _maximum.Settled += value => services.Settings.Update(p => p with { MaxVolume = value });
        _warn.Toggled += on => services.Settings.Update(p => p with { WarnLoud = on });

        Add(Look.PageTitle("Sonido"), _status,
            Look.Section(_volumeTitle, Look.Group(_volume)),
            Look.Section(Look.SectionTitle("Cada audífono"), Look.Group(_left, _right, _match), _earsNote),
            Look.Section(Look.SectionTitle("Volumen al conectar"), Look.Group(_start, _startLevel),
                Look.Footer("Al conectar los AirPods se pone este volumen una sola vez, sin pasar del límite de audición.")),
            Look.Section(Look.SectionTitle("Cuidado de la audición"), Look.Group(_limit, _maximum, _warn),
                Look.Footer("Mientras uses los AirPods, el volumen no pasará de este límite. Es un porcentaje del volumen máximo, no una medida en decibelios. Si escuchas muy alto durante un rato, aparecerá un aviso.")));

        sound.Changed += _ => Post(Render);
        services.Settings.Changed += _ => Post(Render);
        Render();
    }

    private void Render()
    {
        SoundState state = _services.Sound.State;
        var preferences = _services.Settings.Current;
        bool equal = state.Left == 100 && state.Right == 100;
        _status.Text = !state.Active ? "Se aplicará al conectarlos"
            : equal ? "Sin cambios: el sonido está como siempre" : "Se aplica ahora a tus AirPods";
        _volumeTitle.Text = state.Active ? "Volumen" : "Volumen de este PC";
        _volume.Show(state.Volume);
        _left.Show(state.Left);
        _right.Show(state.Right);
        _match.Show(!equal);
        _earsNote.Show(state.Active && !state.CanSplitEars);
        _start.IsOn = preferences.StartVolumeEnabled;
        _startLevel.Show(preferences.StartVolumeEnabled);
        _startLevel.Show(preferences.StartVolume);
        _limit.IsOn = preferences.LimitVolume;
        _maximum.Show(preferences.LimitVolume);
        _maximum.Show(preferences.MaxVolume);
        _warn.IsOn = preferences.WarnLoud;
    }
}
