using System.Runtime.InteropServices;
using ControlAirPods.Pages;
using ControlAirPods.Ui;
using LiquidGlassWinUI;
using Microsoft.UI;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Windows.Graphics;

namespace ControlAirPods.Shell;

/// <summary>Ventana principal: las pestañas y, encima, la barra de cristal.</summary>
internal sealed partial class MainWindow : Window
{
    private const int MinWidth = 400, MinHeight = 560;
    private readonly Services _services;
    private readonly Grid _content = new() { Background = Palette.Black };
    private readonly LiquidGlassTabBar _bar = new() { MaxWidth = 420, VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(20, 0, 20, 20), Accent = Palette.Blue };
    private readonly TabPage[] _pages;
    private readonly Native.SubclassProc _proc;

    /// <summary>true cuando se cierra de verdad y no solo se esconde junto al reloj.</summary>
    public bool Closing { get; set; }

    /// <summary>true si es la ventana que se está usando ahora.</summary>
    public bool InUse { get; private set; }

    public MainWindow(Services services, string iconFile)
    {
        _services = services;
        _proc = OnMessage;
        Title = "Control AirPods";
        AppWindow.SetIcon(iconFile);
        Native.SetWindowSubclass(Handle, _proc, 1, 0);
        double scale = Native.GetDpiForWindow(Handle) / 96.0;
        RectInt32 work = DisplayArea.GetFromWindowId(AppWindow.Id, DisplayAreaFallback.Primary).WorkArea;
        int width = (int)Math.Min(480 * scale, work.Width), height = (int)Math.Min(880 * scale, work.Height * 0.94);
        AppWindow.MoveAndResize(new RectInt32(work.X + (work.Width - width) / 2, work.Y + (work.Height - height) / 2, width, height));

        ExtendsContentIntoTitleBar = true;
        AppWindowTitleBar bar = AppWindow.TitleBar;
        (bar.ButtonBackgroundColor, bar.ButtonInactiveBackgroundColor) = (Colors.Transparent, Colors.Transparent);
        (bar.ButtonForegroundColor, bar.ButtonInactiveForegroundColor) = (Colors.White, Colors.Gray);
        (bar.ButtonHoverBackgroundColor, bar.ButtonHoverForegroundColor) = (Palette.CardSecondary.Color, Colors.White);
        (bar.ButtonPressedBackgroundColor, bar.ButtonPressedForegroundColor) = (Palette.Card.Color, Colors.White);

        var home = new HomePage(services);
        home.SceneMoved += () => GlassCapture.Of(_content).Invalidate();
        _pages = [home, new SoundPage(services), new FindPage(services), new SettingsPage(services)];
        foreach (TabPage page in _pages) _content.Children.Add(page);

        _bar.Source = _content;
        foreach ((string icon, string text) in new[] { ("\uE7F6", "Inicio"), ("\uE9E9", "Sonido"), ("\uE819", "Buscar"), ("\uE713", "Ajustes") })
            _bar.Tabs.Add(new GlassTab { Icon = icon, Text = text });
        _bar.SelectionChanged += (_, _) => Select(_bar.SelectedIndex);

        var root = new Grid { Background = Palette.Black, RequestedTheme = ElementTheme.Dark };
        var drag = new Grid { Height = 40, VerticalAlignment = VerticalAlignment.Top, Background = new Microsoft.UI.Xaml.Media.SolidColorBrush(Colors.Transparent) };
        root.Children.Add(_content);
        root.Children.Add(drag);
        root.Children.Add(_bar);
        Content = root;
        SetTitleBar(drag);
        Select(0);

        Activated += (_, e) => InUse = e.WindowActivationState != WindowActivationState.Deactivated;
        AppWindow.Closing += (_, e) =>
        {
            if (Closing || !_services.Settings.Current.KeepInTray) return;
            e.Cancel = true;
            AppWindow.Hide();
        };
    }

    public IntPtr Handle => WinRT.Interop.WindowNative.GetWindowHandle(this);

    public void Open()
    {
        AppWindow.Show();
        if (AppWindow.Presenter is OverlappedPresenter { State: OverlappedPresenterState.Minimized } presenter) presenter.Restore();
        Activate();
        Native.SetForegroundWindow(Handle);
    }

    /// <summary>Solo se ve una página; las demás no gastan nada.</summary>
    public void Select(int index)
    {
        if (_bar.SelectedIndex != index) _bar.SelectedIndex = index;
        for (int i = 0; i < _pages.Length; i++) _pages[i].Show(i == index);
        if (index < 0) return;
        _pages[index].Opacity = 0;
        var fade = new Microsoft.UI.Xaml.Media.Animation.Storyboard();
        var animation = new Microsoft.UI.Xaml.Media.Animation.DoubleAnimation { From = 0, To = 1, Duration = TimeSpan.FromMilliseconds(180) };
        Microsoft.UI.Xaml.Media.Animation.Storyboard.SetTarget(animation, _pages[index]);
        Microsoft.UI.Xaml.Media.Animation.Storyboard.SetTargetProperty(animation, "Opacity");
        fade.Children.Add(animation);
        // El fundido no recoloca nada: el cristal necesita una copia al terminar.
        fade.Completed += (_, _) => GlassCapture.Of(_content).Invalidate();
        fade.Begin();
    }

    private IntPtr OnMessage(IntPtr window, uint message, IntPtr w, IntPtr l, nuint id, nuint data)
    {
        if (message == Native.WmGetMinMaxInfo)
        {
            double scale = Native.GetDpiForWindow(window) / 96.0;
            var info = Marshal.PtrToStructure<Native.MinMaxInfo>(l);
            info.MinTrack = new Native.Point { X = (int)(MinWidth * scale), Y = (int)(MinHeight * scale) };
            Marshal.StructureToPtr(info, l, false);
            return IntPtr.Zero;
        }
        return Native.DefSubclassProc(window, message, w, l);
    }
}
