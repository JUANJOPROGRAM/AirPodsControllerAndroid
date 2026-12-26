using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Diagnostics;
using System.Numerics;
using Microsoft.UI;
using Microsoft.UI.Input;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Markup;
using Microsoft.UI.Xaml.Media;
using Windows.Foundation;
using Windows.UI;

namespace LiquidGlassWinUI;

/// <summary>Muelle que avanza fotograma a fotograma: el destino puede cambiar en cada uno.</summary>
public sealed class Spring(double value)
{
    public double Value { get; private set; } = value;
    public double Velocity { get; private set; }

    public void Snap(double target) => (Value, Velocity) = (target, 0);

    /// <returns>true cuando ha llegado y está quieto.</returns>
    public bool Step(double target, double seconds, double stiffness, double damping)
    {
        double friction = 2 * Math.Sqrt(stiffness) * damping;
        double total = Math.Clamp(seconds, 0, 0.05);
        int steps = Math.Max(1, (int)Math.Ceiling(total / 0.004));
        double dt = total / steps;
        for (int i = 0; i < steps; i++)
        {
            Velocity += (stiffness * (target - Value) - friction * Velocity) * dt;
            Value += Velocity * dt;
        }
        if (Math.Abs(target - Value) >= 0.001 || Math.Abs(Velocity) >= 0.02) return false;
        Snap(target);
        return true;
    }
}

/// <summary>Una pestaña. <see cref="Icon"/> es un carácter de Segoe Fluent Icons.</summary>
public sealed partial class GlassTab
{
    public string Icon { get; set; } = "";
    public string Text { get; set; } = "";
}

/// <summary>Barra de pestañas de cristal. Se toca o, al mantener pulsado, sale una gota que se arrastra.</summary>
[ContentProperty(Name = nameof(Tabs))]
public partial class LiquidGlassTabBar : Grid
{
    private const double Inset = 4;
    private const double Space = 40;               // lo que la gota puede recoger a su alrededor
    private const double HoldMilliseconds = 130;
    private const double Slop = 5;
    private static readonly Lazy<Style> TabStyle = new(MakeTabStyle);

    private static readonly SolidColorBrush White = new(Colors.White);
    private readonly LiquidGlass _bar = new();
    private readonly Border _pill = new() { Background = new SolidColorBrush(Color.FromArgb(33, 255, 255, 255)), HorizontalAlignment = HorizontalAlignment.Left, RenderTransform = new TranslateTransform() };
    private readonly Grid _row = new() { Margin = new Thickness(Inset) };
    private readonly Canvas _stage = new() { IsHitTestVisible = false };
    private readonly List<RadioButton> _buttons = [];
    private readonly DispatcherTimer _hold = new() { Interval = TimeSpan.FromMilliseconds(HoldMilliseconds) };
    private readonly Spring _position = new(0);
    private readonly Spring _lift = new(0);
    private LensLayer? _drop;
    private double _pressX;
    private double _finger;
    private Pointer? _pointer;
    private bool _pressed;
    private bool _dragging;
    private bool _running;
    private long _last;
    private int _nearest = -1;

    public ObservableCollection<GlassTab> Tabs { get; } = [];
    public event EventHandler? SelectionChanged;

    public static readonly DependencyProperty SelectedIndexProperty = DependencyProperty.Register(
        nameof(SelectedIndex), typeof(int), typeof(LiquidGlassTabBar),
        new PropertyMetadata(0, (d, _) => ((LiquidGlassTabBar)d).OnSelected()));

    public static readonly DependencyProperty SourceProperty = DependencyProperty.Register(
        nameof(Source), typeof(FrameworkElement), typeof(LiquidGlassTabBar), new PropertyMetadata(null, (d, _) => ((LiquidGlassTabBar)d).Rebuild()));

    public static readonly DependencyProperty AccentProperty = DependencyProperty.Register(
        nameof(Accent), typeof(Brush), typeof(LiquidGlassTabBar), new PropertyMetadata(new SolidColorBrush(Color.FromArgb(255, 0x4A, 0xA3, 0xFF))));

    public int SelectedIndex { get => (int)GetValue(SelectedIndexProperty); set => SetValue(SelectedIndexProperty, value); }
    public FrameworkElement? Source { get => (FrameworkElement?)GetValue(SourceProperty); set => SetValue(SourceProperty, value); }
    public Brush Accent { get => (Brush)GetValue(AccentProperty); set => SetValue(AccentProperty, value); }

    public LiquidGlassTabBar()
    {
        Height = 64;
        Children.Add(_bar);
        Children.Add(_stage);
        _row.Children.Add(_pill);
        _bar.Children.Add(_row);
        Tabs.CollectionChanged += (_, _) => Rebuild();
        SizeChanged += (_, _) => { _bar.Radius = ActualHeight / 2; Draw(); };
        Loaded += (_, _) => Rebuild();
        Unloaded += (_, _) => { Release(cancel: true); Stop(); };
        _hold.Tick += (_, _) => BeginDrag();
        // Mantener el dedo no debe abrir menús ni desplazar la página.
        IsHoldingEnabled = false;
        ManipulationMode = ManipulationModes.None;

        // Los botones se quedan con estos eventos: hay que pedirlos aunque ya estén atendidos.
        AddHandler(PointerPressedEvent, new PointerEventHandler((_, e) =>
        {
            PointerPoint point = e.GetCurrentPoint(this);
            if (_pressed || !point.Properties.IsLeftButtonPressed) return;
            _pointer = e.Pointer;
            Press(point.Position.X);
        }), true);
        AddHandler(PointerMovedEvent, new PointerEventHandler((_, e) =>
        {
            if (e.Pointer.PointerId == _pointer?.PointerId) Drag(e.GetCurrentPoint(this).Position.X);
        }), true);
        AddHandler(PointerReleasedEvent, new PointerEventHandler((_, e) =>
        {
            if (e.Pointer.PointerId == _pointer?.PointerId) Release();
        }), true);
        // También sube hasta aquí el aviso del botón al que se le quita el puntero: ese no cuenta.
        PointerCaptureLost += (_, e) => { if (_dragging && ReferenceEquals(e.OriginalSource, this)) Release(cancel: true); };
    }

    private void Rebuild()
    {
        if (!IsLoaded) return;
        foreach (RadioButton old in _buttons) _row.Children.Remove(old);
        _buttons.Clear();
        _nearest = -1;
        _row.ColumnDefinitions.Clear();
        SetColumnSpan(_pill, Math.Max(Tabs.Count, 1));
        string group = Guid.NewGuid().ToString();
        for (int i = 0; i < Tabs.Count; i++)
        {
            int index = i;
            var icon = new TextBlock { Text = Tabs[i].Icon, FontFamily = new FontFamily("Segoe Fluent Icons, Segoe MDL2 Assets"), FontSize = 21, HorizontalAlignment = HorizontalAlignment.Center };
            var text = new TextBlock { Text = Tabs[i].Text, FontSize = 11, FontWeight = Microsoft.UI.Text.FontWeights.SemiBold, Margin = new Thickness(0, 4, 0, 0), TextTrimming = TextTrimming.CharacterEllipsis, HorizontalAlignment = HorizontalAlignment.Center };
            var button = new RadioButton
            {
                Content = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { icon, text } },
                Style = TabStyle.Value,
                GroupName = group,
                IsChecked = i == SelectedIndex,
            };
            AutomationProperties.SetName(button, Tabs[i].Text);
            button.Checked += (_, _) => SelectedIndex = index;
            _row.ColumnDefinitions.Add(new ColumnDefinition());
            SetColumn(button, i);
            _row.Children.Add(button);
            _buttons.Add(button);
        }
        _bar.Source = Source;
        _stage.Children.Clear();
        _drop = Source is not null && LiquidGlass.Allowed ? new LensLayer(false, _bar.Behind, Source, _bar) : null;
        if (_drop is not null) _stage.Children.Add(_drop);
        _position.Snap(SelectedIndex);
        Draw();
    }

    private void OnSelected()
    {
        if (SelectedIndex >= 0 && SelectedIndex < _buttons.Count) _buttons[SelectedIndex].IsChecked = true;
        Run();
        SelectionChanged?.Invoke(this, EventArgs.Empty);
    }

    // ---- Dedo o ratón ----

    internal void Press(double x)
    {
        if (_buttons.Count == 0) return;
        _pressed = true;
        _pressX = x;
        _finger = TabAt(x);
        // Un toque corto lo atiende el propio botón.
        _hold.Start();
    }

    internal void Drag(double x)
    {
        if (!_pressed) return;
        _finger = TabAt(x);
        if (!_dragging && Math.Abs(x - _pressX) > Slop) BeginDrag();
    }

    private void BeginDrag()
    {
        _hold.Stop();
        if (!_pressed || _dragging) return;
        _dragging = true;
        // Al capturar, el botón pierde el puntero y al soltar no cuenta además como clic.
        if (_pointer is not null) CapturePointer(_pointer);
        Run();
    }

    /// <returns>true si era un arrastre.</returns>
    internal bool Release(bool cancel = false)
    {
        _hold.Stop();
        _pressed = false;
        _pointer = _dragging ? _pointer : null;
        if (!_dragging) return false;
        _dragging = false;
        if (!cancel) SelectedIndex = (int)Math.Round(_finger);
        ReleasePointerCaptures();
        Run();
        return true;
    }

    private double TabWidth => Math.Max((ActualWidth - 2 * Inset) / Math.Max(_buttons.Count, 1), 0);
    private double TabAt(double x) => TabWidth <= 0 ? 0 : Math.Clamp((x - Inset) / TabWidth - 0.5, 0, _buttons.Count - 1);

    // ---- Movimiento ----

    internal double Position => _position.Value;
    internal double Lift => _lift.Value;

    private void Run()
    {
        if (_running || !IsLoaded) return;
        _running = true;
        _last = Stopwatch.GetTimestamp();
        CompositionTarget.Rendering += OnFrame;
    }

    private void Stop()
    {
        if (!_running) return;
        _running = false;
        CompositionTarget.Rendering -= OnFrame;
    }

    private void OnFrame(object? sender, object e)
    {
        long now = Stopwatch.GetTimestamp();
        double seconds = (now - _last) / (double)Stopwatch.Frequency;
        _last = now;
        double target = _dragging ? _finger : SelectedIndex;
        bool still = !new Windows.UI.ViewManagement.UISettings().AnimationsEnabled;
        if (still) _position.Snap(target);
        bool arrived = still || _position.Step(target, seconds, _dragging ? 2000 : 320, _dragging ? 0.9 : 0.72);
        bool up = _dragging || (!still && Math.Abs(_position.Value - SelectedIndex) > 0.04);
        bool settled = _lift.Step(up ? 1 : 0, seconds, 420, still ? 1 : 0.55);
        Draw();
        if (arrived && settled && !_dragging) Stop();
    }

    private void Draw()
    {
        double step = TabWidth;
        if (step <= 0 || _buttons.Count == 0) return;
        double lift = _lift.Value;
        double shown = Math.Clamp(lift, 0, 1);
        double rest = Math.Max(ActualHeight - 2 * Inset, 1);

        _pill.Width = step;
        _pill.CornerRadius = new CornerRadius(rest / 2);
        _pill.Opacity = _drop is null ? 1 : 1 - shown;
        ((TranslateTransform)_pill.RenderTransform).X = step * _position.Value;
        int nearest = (int)Math.Round(_position.Value);
        if (nearest != _nearest)
        {
            _nearest = nearest;
            for (int i = 0; i < _buttons.Count; i++) _buttons[i].Foreground = i == nearest ? Accent : White;
            // Cambiar un color no recoloca nada: hay que pedir otra copia para la gota.
            GlassCapture.Of(_bar).Invalidate();
        }

        if (_drop is null) return;
        _drop.Opacity = shown > 0.01 ? Math.Min(shown / 0.3, 1) : 0;
        if (shown <= 0.01) return;
        // Se estira con la velocidad y, levantada, sobresale de la barra.
        double stretch = Math.Min(Math.Abs(_position.Velocity) * 0.03, 0.28);
        double width = (step + 12 * lift) * (1 + stretch);
        double height = (rest + 22 * lift) * (1 - stretch * 0.45);
        // El lienzo no se mueve: la gota se dibuja donde toca. Moverlo la haría temblar, porque su
        // posición y su dibujo pueden llegar en fotogramas distintos.
        Canvas.SetLeft(_drop, -Space);
        Canvas.SetTop(_drop, -Space);
        _drop.Look(this, new Rect(-Space, -Space, ActualWidth + 2 * Space, ActualHeight + 2 * Space));
        var center = new Vector2((float)(Space + Inset + step * (_position.Value + 0.5)), (float)(Space + ActualHeight / 2));
        _drop.Shape(center, new Vector2((float)width / 2, (float)height / 2), Math.Min(width, height) / 2, 24, 34 * shown, 0.42, magnify: 0.12 * shown);
    }

    private static Style MakeTabStyle() => (Style)XamlReader.Load("""
        <Style xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation" TargetType="RadioButton">
          <Setter Property="MinWidth" Value="0" />
          <Setter Property="HorizontalAlignment" Value="Stretch" />
          <Setter Property="VerticalAlignment" Value="Stretch" />
          <Setter Property="UseSystemFocusVisuals" Value="True" />
          <Setter Property="CornerRadius" Value="28" />
          <Setter Property="Template">
            <Setter.Value>
              <ControlTemplate TargetType="RadioButton">
                <!-- Transparente, no nulo: así responde toda la pestaña. -->
                <Grid Background="Transparent">
                  <ContentPresenter Content="{TemplateBinding Content}" Foreground="{TemplateBinding Foreground}" VerticalAlignment="Center" HorizontalAlignment="Center" />
                </Grid>
              </ControlTemplate>
            </Setter.Value>
          </Setter>
        </Style>
        """);
}
