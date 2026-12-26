using System.Numerics;
using ControlAirPods.Core.Location;
using Microsoft.Graphics.Canvas;
using Microsoft.Graphics.Canvas.Effects;
using Microsoft.Graphics.Canvas.Geometry;
using Microsoft.Graphics.Canvas.UI.Xaml;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Windows.Foundation;
using Windows.UI;

namespace ControlAirPods.Ui;

/// <summary>Mapa oscuro de OpenStreetMap. Se arrastra; la rueda y el doble clic acercan.</summary>
internal sealed partial class MapView : Grid
{
    private const int MaxTiles = 120;
    private static readonly Color Paper = Color.FromArgb(255, 0x17, 0x19, 0x1D);
    private static readonly Color Accent = Color.FromArgb(255, 0x0A, 0x84, 0xFF);

    // Claridad invertida y color apagado, para que destaquen los audífonos.
    private static readonly Matrix5x4 Dark = new()
    {
        M11 = 0.02f, M21 = -0.75f, M31 = -0.15f, M51 = 246 / 255f,
        M12 = -0.38f, M22 = -0.35f, M32 = -0.15f, M52 = 247 / 255f,
        M13 = -0.38f, M23 = -0.75f, M33 = 0.25f, M53 = 251 / 255f,
        M44 = 1,
    };

    private readonly IFindService _find;
    private readonly CanvasControl _canvas = new();
    private readonly Dictionary<TileId, CanvasRenderTarget> _tiles = [];
    private readonly HashSet<TileId> _loading = [];
    private readonly DispatcherTimer _retry = new() { Interval = TimeSpan.FromSeconds(20) };
    private CancellationTokenSource _cancel = new();
    private CanvasGeometry? _icon;
    private MapCamera _camera = MapCamera.At(0, 0);
    private LastPlace? _place;
    private Point? _grab;
    private bool _moved;

    /// <summary>Se ha vuelto a dibujar: el cristal de encima necesita otra copia.</summary>
    public event Action? Drawn;

    public MapView(IFindService find)
    {
        _find = find;
        Height = 300;
        CornerRadius = new CornerRadius(24);
        Children.Add(_canvas);

        var credit = new HyperlinkButton
        {
            Content = Look.Text("© OpenStreetMap", 11, false, Palette.TextSecondary), Padding = new Thickness(8, 2, 8, 2), CornerRadius = new CornerRadius(9),
            Background = Palette.Of(0x99000000), Margin = new Thickness(14, 0, 0, 10), HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Bottom,
            NavigateUri = new Uri("https://www.openstreetmap.org/copyright"),
        };
        Children.Add(credit);

        var center = new Button
        {
            Content = Icons.Draw(Icons.Pin, 20, Palette.Blue), Style = (Style)Application.Current.Resources["PillButton"], Background = Palette.Of(0xEB1C1C1E),
            Width = 44, Height = 44, Padding = new Thickness(0), HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(12),
        };
        AutomationProperties.SetName(center, "Centrar el mapa en los audífonos");
        center.Click += (_, _) => { _moved = false; Center(16); };
        Children.Add(center);

        _canvas.CreateResources += (_, _) => Clear();
        _canvas.Draw += Draw;
        _canvas.SizeChanged += (_, _) => LoadTiles();
        _canvas.PointerPressed += (_, e) => { _grab = e.GetCurrentPoint(_canvas).Position; _canvas.CapturePointer(e.Pointer); e.Handled = true; };
        _canvas.PointerMoved += OnMove;
        _canvas.PointerReleased += (_, e) => { _grab = null; _canvas.ReleasePointerCapture(e.Pointer); };
        _canvas.PointerCaptureLost += (_, _) => _grab = null;
        _canvas.PointerWheelChanged += OnWheel;
        _canvas.DoubleTapped += (_, e) => Zoom(2, e.GetPosition(_canvas));
        _canvas.ManipulationMode = ManipulationModes.None;
        _retry.Tick += (_, _) => LoadTiles();
        Loaded += (_, _) => { _cancel = new CancellationTokenSource(); _retry.Start(); LoadTiles(); };
        Unloaded += (_, _) => { _retry.Stop(); _cancel.Cancel(); };
    }

    public void Show(LastPlace place, string description)
    {
        AutomationProperties.SetName(_canvas, description);
        if (_place == place) return;
        _place = place;
        // Si se está mirando otra zona, no se le quita de delante.
        if (!_moved) Center(16);
        _canvas.Invalidate();
    }

    /// <summary>Al borrar las ubicaciones tampoco debe quedar el mapa en memoria.</summary>
    public void Clear()
    {
        foreach (CanvasRenderTarget tile in _tiles.Values) tile.Dispose();
        _tiles.Clear();
        _icon?.Dispose();
        _icon = null;
        LoadTiles();
    }

    private void Center(double zoom)
    {
        if (_place is null) return;
        _camera = MapCamera.At(_place.Latitude, _place.Longitude, zoom);
        LoadTiles();
        _canvas.Invalidate();
    }

    private void OnMove(object sender, PointerRoutedEventArgs e)
    {
        if (_grab is not { } from) return;
        Point to = e.GetCurrentPoint(_canvas).Position;
        _camera = _camera.Panned((float)(to.X - from.X), (float)(to.Y - from.Y), 1);
        _grab = to;
        _moved = true;
        LoadTiles();
        _canvas.Invalidate();
    }

    private void OnWheel(object sender, PointerRoutedEventArgs e)
    {
        var point = e.GetCurrentPoint(_canvas);
        Zoom(Math.Pow(2, point.Properties.MouseWheelDelta / 240.0), point.Position);
        e.Handled = true;
    }

    private void Zoom(double factor, Point at)
    {
        _camera = _camera.Zoomed(factor, (float)(at.X - _canvas.ActualWidth / 2), (float)(at.Y - _canvas.ActualHeight / 2), 1);
        _moved = true;
        LoadTiles();
        _canvas.Invalidate();
    }

    private IReadOnlyList<PlacedTile> Visible() => _place is null ? [] : MapProjection.VisibleTiles(_camera, (int)_canvas.ActualWidth, (int)_canvas.ActualHeight, 1);

    private void LoadTiles()
    {
        if (!IsLoaded || !_canvas.ReadyToDraw) return;
        foreach (PlacedTile tile in Visible())
            if (!_tiles.ContainsKey(tile.Id) && _loading.Add(tile.Id)) _ = LoadAsync(tile.Id, _cancel.Token);
    }

    private async Task LoadAsync(TileId id, CancellationToken cancel)
    {
        try
        {
            byte[]? png = await _find.TileAsync(id.Z, id.X, id.Y, cancel);
            if (png is null || cancel.IsCancellationRequested) return;
            using var stream = new MemoryStream(png);
            using CanvasBitmap image = await CanvasBitmap.LoadAsync(_canvas, stream.AsRandomAccessStream());
            // Se oscurece una sola vez, al llegar.
            var dark = new CanvasRenderTarget(_canvas, image.SizeInPixels.Width, image.SizeInPixels.Height, 96);
            using (CanvasDrawingSession session = dark.CreateDrawingSession())
            using (var effect = new ColorMatrixEffect { Source = image, ColorMatrix = Dark, ClampOutput = true })
                session.DrawImage(effect);
            if (_tiles.Count >= MaxTiles) Trim();
            if (_tiles.Remove(id, out CanvasRenderTarget? old)) old.Dispose();
            _tiles[id] = dark;
            _canvas.Invalidate();
        }
        catch (Exception e) when (e is OperationCanceledException or System.Runtime.InteropServices.COMException or ArgumentException)
        {
            // Una tesela dañada o una tarjeta gráfica reiniciada: se vuelve a pedir después.
        }
        finally
        {
            _loading.Remove(id);
        }
    }

    private void Trim()
    {
        HashSet<TileId> visible = [.. Visible().Select(tile => tile.Id)];
        foreach (TileId id in _tiles.Keys.Where(id => !visible.Contains(id)).ToArray())
            if (_tiles.Remove(id, out CanvasRenderTarget? tile)) tile.Dispose();
    }

    private void Draw(CanvasControl sender, CanvasDrawEventArgs args)
    {
        CanvasDrawingSession g = args.DrawingSession;
        g.Clear(Paper);
        if (_place is null) return;
        foreach (PlacedTile tile in Visible())
        {
            if (!_tiles.TryGetValue(tile.Id, out CanvasRenderTarget? image)) continue;
            // Bordes en píxeles enteros para que no queden rendijas.
            double left = Math.Floor(tile.Left), top = Math.Floor(tile.Top);
            g.DrawImage(image, new Rect(left, top, Math.Ceiling(tile.Left + tile.Size) - left, Math.Ceiling(tile.Top + tile.Size) - top));
        }

        double world = _camera.WorldPixels(1);
        double dx = MapProjection.LonToWorld(_place.Longitude) - _camera.X;
        dx -= Math.Round(dx);
        var at = new Vector2(
            (float)(sender.ActualWidth / 2 + dx * world),
            (float)(sender.ActualHeight / 2 + (MapProjection.LatToWorld(_place.Latitude) - _camera.Y) * world));
        float halo = Math.Max(34, (float)(_place.Accuracy / MapProjection.MetersPerPixel(_place.Latitude, _camera.Zoom, 1)));
        g.FillCircle(at, halo, Color.FromArgb(41, Accent.R, Accent.G, Accent.B));
        g.DrawCircle(at, halo, Color.FromArgb(115, Accent.R, Accent.G, Accent.B), 1);
        g.FillCircle(at + new Vector2(0, 2), 24, Color.FromArgb(76, 0, 0, 0));
        g.FillCircle(at, 22, Color.FromArgb(255, 255, 255, 255));
        _icon ??= Earbud(sender);
        g.FillGeometry(_icon, at - new Vector2(13, 13), Color.FromArgb(255, 0, 0, 0));
        Drawn?.Invoke();
    }

    /// <summary>El icono del audífono, de 24 a 26 puntos.</summary>
    private static CanvasGeometry Earbud(ICanvasResourceCreator device)
    {
        using var path = new CanvasPathBuilder(device);
        path.BeginFigure(4.8f, 6.2f);
        path.AddCubicBezier(new(3.9f, 6.4f), new(3.4f, 7.2f), new(3.4f, 8.2f));
        path.AddCubicBezier(new(3.4f, 9.2f), new(3.9f, 10), new(4.8f, 10.2f));
        path.EndFigure(CanvasFigureLoop.Closed);
        path.BeginFigure(11, 4);
        path.AddCubicBezier(new(7.7f, 4), new(5.5f, 5.8f), new(5.5f, 8.2f));
        path.AddCubicBezier(new(5.5f, 10.6f), new(7.7f, 12.3f), new(11, 12.3f));
        path.AddLine(12.8f, 12.3f);
        path.AddLine(12.8f, 19.5f);
        path.AddCubicBezier(new(12.8f, 20.3f), new(13.5f, 21), new(14.3f, 21));
        path.AddCubicBezier(new(15.1f, 21), new(15.8f, 20.3f), new(15.8f, 19.5f));
        path.AddLine(15.8f, 8.5f);
        path.AddCubicBezier(new(15.8f, 5.8f), new(13.8f, 4), new(11, 4));
        path.EndFigure(CanvasFigureLoop.Closed);
        using CanvasGeometry shape = CanvasGeometry.CreatePath(path);
        return shape.Transform(Matrix3x2.CreateScale(26 / 24f));
    }
}
