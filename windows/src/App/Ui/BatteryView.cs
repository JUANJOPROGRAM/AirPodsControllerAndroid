using System.Diagnostics;
using ControlAirPods.Core.Model;
using LiquidGlassWinUI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Windows.Foundation;

namespace ControlAirPods.Ui;

/// <summary>Los tres anillos: izquierdo, derecho y estuche.</summary>
internal sealed partial class BatteryView : Grid
{
    private readonly Ring _left = new("Izquierdo", "L");
    private readonly Ring _right = new("Derecho", "R");
    private readonly Ring _case = new("Estuche", null);

    public BatteryView()
    {
        Padding = new Thickness(10, 18, 10, 16);
        int column = 0;
        foreach (Ring ring in new[] { _left, _right, _case })
        {
            ColumnDefinitions.Add(new ColumnDefinition());
            SetColumn(ring, column++);
            Children.Add(ring);
        }
    }

    public void Show(BatteryState battery)
    {
        _left.Show(battery.Left);
        _right.Show(battery.Right);
        _case.Show(battery.Case);
    }

    private sealed partial class Ring : StackPanel
    {
        private const double Size = 54;
        private const double Radius = 23;
        private readonly string _name;
        private readonly Microsoft.UI.Xaml.Shapes.Path _arc = new() { StrokeThickness = 4.5, StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round };
        private readonly FrameworkElement _bolt = Icons.Draw(Icons.Bolt, 22, Palette.Green);
        private readonly TextBlock _value = Look.Text("–", 14, false, Palette.TextSecondary);
        private readonly Spring _fill = new(0);
        private double _target;
        private long _last;
        private bool _running;

        public Ring(string name, string? badge)
        {
            _name = name;
            Spacing = 8;
            HorizontalAlignment = HorizontalAlignment.Center;
            var ring = new Grid { Width = Size, Height = Size };
            ring.Children.Add(new Ellipse { Width = 2 * Radius + 4.5, Height = 2 * Radius + 4.5, Stroke = Palette.CardSecondary, StrokeThickness = 4.5 });
            ring.Children.Add(_arc);
            ring.Children.Add(_bolt);
            _bolt.Show(false);
            FrameworkElement mark = badge is null
                ? Icons.Draw(Icons.Case, 12, Palette.Black)
                : new TextBlock { Text = badge, FontSize = 11, FontWeight = Microsoft.UI.Text.FontWeights.Bold, Foreground = Palette.Black, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
            var label = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 5, HorizontalAlignment = HorizontalAlignment.Center };
            label.Children.Add(new Border { Width = 18, Height = 18, CornerRadius = new CornerRadius(9), Background = Palette.StatusGray, Child = mark });
            label.Children.Add(_value);
            Children.Add(ring);
            Children.Add(label);
            Loaded += (_, _) => Run();
            Unloaded += (_, _) => Stop();
            Show(null);
        }

        public void Show(BudBattery? battery)
        {
            int? level = battery is { Status: not ChargeStatus.Disconnected } ? battery.Level : null;
            bool charging = battery?.Status == ChargeStatus.Charging;
            _value.Text = level is null ? "–" : $"{level} %";
            _bolt.Show(charging && level is not null);
            _arc.Stroke = level switch { <= 10 => Palette.Red, <= 20 => Palette.Yellow, _ => Palette.Green };
            _target = (level ?? 0) / 100.0;
            AutomationProperties.SetName(this, $"{_name}: {(level is null ? "desconocido" : $"{level} %")}{(charging ? ", cargando" : "")}");
            Run();
        }

        private void Run()
        {
            if (_running || !IsLoaded) return;
            _running = true;
            _last = Stopwatch.GetTimestamp();
            CompositionTarget.Rendering += OnFrame;
        }

        private void Stop()
        {
            if (_running) CompositionTarget.Rendering -= OnFrame;
            _running = false;
        }

        private void OnFrame(object? sender, object e)
        {
            long now = Stopwatch.GetTimestamp();
            bool done = _fill.Step(_target, (now - _last) / (double)Stopwatch.Frequency, 60, 0.9);
            _last = now;
            Draw(Math.Clamp(_fill.Value, 0, 1));
            if (done) Stop();
        }

        private void Draw(double part)
        {
            if (part < 0.005)
            {
                _arc.Data = null;
                return;
            }
            // Un arco completo empieza y acaba en el mismo punto y no se dibujaría.
            double angle = 2 * Math.PI * Math.Min(part, 0.9995);
            var figure = new PathFigure { StartPoint = new Point(Size / 2, Size / 2 - Radius) };
            figure.Segments.Add(new ArcSegment
            {
                Point = new Point(Size / 2 + Radius * Math.Sin(angle), Size / 2 - Radius * Math.Cos(angle)),
                Size = new Size(Radius, Radius),
                IsLargeArc = part > 0.5,
                SweepDirection = SweepDirection.Clockwise,
            });
            _arc.Data = new PathGeometry { Figures = { figure } };
        }
    }
}
