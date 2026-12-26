using System;
using System.Collections.Generic;
using System.Numerics;
using System.Runtime.CompilerServices;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.WindowsRuntime;
using System.Text;
using Microsoft.Graphics.Canvas;
using Microsoft.Graphics.Canvas.Effects;
using Microsoft.Graphics.Canvas.UI.Xaml;
using Microsoft.UI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Imaging;
using Windows.Foundation;
using Windows.Graphics.DirectX;
using Windows.Storage.Streams;
using Windows.UI;

namespace LiquidGlassWinUI;

/// <summary>Ajustes del cristal en un nivel de 0 (muy opaco) a 100 (muy translúcido).</summary>
public readonly record struct GlassMaterial(double Blur, double Veil, double Dim, double Power, double Tone)
{
    // Tres puntos de referencia; entre ellos se pasa de forma continua.
    private static readonly GlassMaterial Opaque = new(14, 0.88, 0.72, 0.6, 0.27);
    private static readonly GlassMaterial Balanced = new(2.5, 0.17, 0.62, 1, 0.27);
    // El más translúcido lleva un velo blanco suave (Tone = 1), medido en el cristal de iOS.
    private static readonly GlassMaterial Clear = new(0.5, 0.15, 0.57, 1.1, 1);

    public static GlassMaterial At(double clarity)
    {
        double level = (double.IsNaN(clarity) ? 50 : Math.Clamp(clarity, 0, 100)) / 50;
        return level < 1 ? Mix(Opaque, Balanced, level) : Mix(Balanced, Clear, level - 1);
    }

    private static GlassMaterial Mix(GlassMaterial a, GlassMaterial b, double f) => new(
        a.Blur + (b.Blur - a.Blur) * f,
        a.Veil + (b.Veil - a.Veil) * f,
        a.Dim + (b.Dim - a.Dim) * f,
        a.Power + (b.Power - a.Power) * f,
        a.Tone + (b.Tone - a.Tone) * f);
}

/// <summary>Nivel general, de 0 a 100, para todos los cristales sin nivel propio.</summary>
public static class GlassLevel
{
    private static double _clarity = 50;
    public static event Action? Changed;

    public static double Clarity
    {
        get => _clarity;
        set
        {
            _clarity = double.IsNaN(value) ? 50 : Math.Clamp(value, 0, 100);
            Changed?.Invoke();
        }
    }
}

/// <summary>
/// Copia de lo que se ve a través del cristal. WinUI no deja aplicar un shader propio a contenido en vivo,
/// así que se copia cuando cambia: al recolocarse, al desplazarse o al llamar a <see cref="Invalidate"/>.
/// Los cristales con la misma fuente comparten copia. La fuente no debe tener hijos que sobresalgan de ella.
/// </summary>
public sealed class GlassCapture
{
    private static readonly ConditionalWeakTable<FrameworkElement, GlassCapture> All = [];
    private readonly FrameworkElement _source;
    private readonly HashSet<ScrollViewer> _scrollers = [];
    private int _users;
    private bool _busy;
    private bool _dirty;

    internal byte[]? Pixels { get; private set; }
    internal int Width { get; private set; }
    internal int Height { get; private set; }
    internal int Version { get; private set; }
    internal event Action? Updated;

    public static GlassCapture Of(FrameworkElement source) => All.GetValue(source, key => new GlassCapture(key));

    private GlassCapture(FrameworkElement source) => _source = source;

    internal void Enter(Action updated)
    {
        Updated += updated;
        if (_users++ > 0) return;
        _source.LayoutUpdated += OnLayout;
        Invalidate();
    }

    internal void Leave(Action updated)
    {
        Updated -= updated;
        if (--_users > 0) return;
        _source.LayoutUpdated -= OnLayout;
        foreach (ScrollViewer scroller in _scrollers) scroller.ViewChanging -= OnScroll;
        _scrollers.Clear();
        Pixels = null;
    }

    private void OnLayout(object? sender, object e)
    {
        Watch(_source, 0);
        Invalidate();
    }

    private void OnScroll(object? sender, ScrollViewerViewChangingEventArgs e) => Invalidate();

    // Desplazarse no avisa con LayoutUpdated.
    private void Watch(DependencyObject element, int depth)
    {
        if (element is ScrollViewer scroller && _scrollers.Add(scroller)) scroller.ViewChanging += OnScroll;
        if (depth > 6) return;
        for (int i = 0; i < VisualTreeHelper.GetChildrenCount(element); i++) Watch(VisualTreeHelper.GetChild(element, i), depth + 1);
    }

    /// <summary>Pide otra copia. Llámalo si algo cambia sin recolocarse, como un color o una animación.</summary>
    public async void Invalidate()
    {
        _dirty = true;
        if (_busy) return;
        _busy = true;
        try
        {
            while (_dirty && _users > 0)
            {
                _dirty = false;
                if (!_source.IsLoaded || _source.ActualWidth < 1 || _source.ActualHeight < 1) break;
                var bitmap = new RenderTargetBitmap();
                await bitmap.RenderAsync(_source);
                IBuffer pixels = await bitmap.GetPixelsAsync();
                if (_users == 0 || bitmap.PixelWidth == 0) break;
                byte[] copy = pixels.ToArray();
                // Redibujar el cristal también avisa con LayoutUpdated. Sin esta comparación, dos cristales
                // con fuentes distintas se despertarían el uno al otro sin fin.
                if (Pixels is not null && Width == bitmap.PixelWidth && copy.AsSpan().SequenceEqual(Pixels)) continue;
                Pixels = copy;
                (Width, Height) = (bitmap.PixelWidth, bitmap.PixelHeight);
                Version++;
                Updated?.Invoke();
            }
        }
        catch (Exception e) when (e is COMException or ArgumentException)
        {
            // La ventana se está cerrando o el elemento acaba de salir de pantalla: vale la copia anterior.
        }
        finally
        {
            _busy = false;
        }
    }
}

/// <summary>Dibuja una zona de otros elementos a través de la lente. Base del panel y de la gota.</summary>
internal sealed partial class LensLayer : Grid
{
    private const string Source = """
        Texture2D content : register(t0);
        SamplerState smooth : register(s0);
        cbuffer Settings : register(b0)
        {
            float2 center;  // todo en píxeles
            float2 extent;
            float radius;
            float edge;
            float bend;
            float spread;
            float dim;
            float veil;
            float magnify;
            float drop;     // 1 = gota
            float unit;     // píxeles por unidad
            float veilTone; // claridad del velo
        };

        // xy: hacia fuera; z: distancia al borde, negativa dentro.
        float3 rounded(float2 q)
        {
            float2 a = abs(q) - (extent - radius);
            float2 side = q < 0 ? -1 : 1;
            float len = max(length(max(a, 0)), 0.001);
            float3 corner = float3(a / len * side, len - radius);
            float3 flat = a.x > a.y ? float3(side.x, 0, a.x - radius) : float3(0, side.y, a.y - radius);
            return (a.x > 0 && a.y > 0) ? corner : flat;
        }

        float4 main(float4 position : SV_POSITION, float4 scene : SCENE_POSITION, float4 uv : TEXCOORD0) : SV_TARGET
        {
            float2 q = scene.xy - center;
            float3 shape = rounded(q);
            float cover = saturate(0.5 - shape.z);
            float t = saturate(1 + shape.z / edge);
            float push = bend * (1 - sqrt(saturate(1 - t * t)));
            float2 from = -q * magnify;
            float2 along = shape.xy * push * (drop > 0.5 ? 1 : -1);

            // Tonos del rojo al violeta, cada uno desviado un poco más que el anterior.
            float3 sum = 0;
            float3 total = 0;
            [unroll] for (int i = 0; i < 12; i++)
            {
                float f = (i + 0.5) / 12;
                float3 hue = float3(max(1 - 2 * f, 0), 1 - abs(2 * f - 1), max(2 * f - 1, 0));
                float2 offset = from + along * (1 + spread * (f * 2 - 1));
                sum += content.SampleLevel(smooth, uv.xy + offset * uv.zw, 0).rgb * hue;
                total += hue;
            }
            float3 color = sum / total;
            float grey = dot(color, float3(0.299, 0.587, 0.114));
            // Lo muy claro se apaga según su luminosidad: así se lee lo de encima.
            float3 panel = lerp(grey.xxx, color, 1.35) * (1 - dim * grey);
            panel = lerp(panel, float3(veilTone, veilTone, veilTone + 0.02), veil);
            color = drop > 0.5 ? color + 0.05 + 0.05 * t * t : panel;

            float glint = abs(dot(shape.xy, normalize(float2(-0.55, -0.84))));
            float rim = smoothstep(-1.1 * unit, -0.2 * unit, shape.z) * (0.05 + 0.20 * glint * glint * glint);
            color += rim * (drop > 0.5 ? 1.5 : 1);
            return float4(saturate(color), 1) * cover;
        }
        """;

    // La compila el propio Windows la primera vez.
    private static readonly Lazy<byte[]> Code = new(() => Compile(Source));

    private readonly bool _toned;
    private readonly Color _behind;
    private readonly FrameworkElement[] _sources;
    private readonly GlassCapture[] _captures;
    private readonly CanvasBitmap?[] _bitmaps;
    private readonly int[] _versions;
    private readonly Point[] _offsets;
    private readonly CanvasControl _canvas = new();
    private PixelShaderEffect? _lens;
    private GaussianBlurEffect? _blur;
    private CanvasRenderTarget? _picture;
    private CanvasRenderTarget? _result;
    private Vector2 _center;
    private Vector2 _half;
    private double _radius, _edge, _bend, _spread, _magnify;
    private GlassMaterial _material;
    private bool _entered;

    public LensLayer(bool toned, Color behind, params FrameworkElement[] sources)
    {
        (_toned, _behind, _sources) = (toned, behind, sources);
        _captures = Array.ConvertAll(sources, GlassCapture.Of);
        _bitmaps = new CanvasBitmap?[sources.Length];
        _versions = new int[sources.Length];
        _offsets = new Point[sources.Length];
        IsHitTestVisible = false;
        _canvas.ClearColor = Colors.Transparent;
        _canvas.CreateResources += (_, _) => Forget();
        _canvas.Draw += OnDraw;
        Children.Add(_canvas);
        Loaded += (_, _) =>
        {
            if (_entered) return;
            _entered = true;
            foreach (GlassCapture capture in _captures) capture.Enter(Redraw);
        };
        Unloaded += (_, _) =>
        {
            if (!_entered) return;
            _entered = false;
            foreach (GlassCapture capture in _captures) capture.Leave(Redraw);
            Forget();
        };
    }

    private void Redraw() => _canvas.Invalidate();

    // También al perder la tarjeta gráfica: todo lo de Win2D pertenece a un dispositivo.
    private void Forget()
    {
        _lens?.Dispose();
        _blur?.Dispose();
        _picture?.Dispose();
        _result?.Dispose();
        (_lens, _blur, _picture, _result) = (null, null, null, null);
        for (int i = 0; i < _bitmaps.Length; i++)
        {
            _bitmaps[i]?.Dispose();
            _bitmaps[i] = null;
            _versions[i] = 0;
        }
    }

    /// <summary><paramref name="area"/>, en coordenadas de <paramref name="owner"/>, es lo que se copia.</summary>
    public void Look(UIElement owner, Rect area)
    {
        bool moved = false;
        for (int i = 0; i < _sources.Length; i++)
        {
            if (!_sources[i].IsLoaded) continue;
            Point at = owner.TransformToVisual(_sources[i]).TransformPoint(new Point(area.X, area.Y));
            moved |= at != _offsets[i];
            _offsets[i] = at;
        }
        if (Width != area.Width || Height != area.Height) (Width, Height) = (area.Width, area.Height);
        if (moved) Redraw();
    }

    public void Shape(Vector2 center, Vector2 half, double radius, double edge, double bend, double spread, GlassMaterial? material = null, double magnify = 0)
    {
        (_center, _half, _radius, _spread, _magnify) = (center, half, radius, spread, magnify);
        // Un borde más ancho que el radio partiría la lente en las diagonales.
        _edge = Math.Max(Math.Min(edge, radius), 1);
        _material = material ?? default;
        _bend = bend * (material?.Power ?? 1);
        Redraw();
    }

    private void OnDraw(CanvasControl sender, CanvasDrawEventArgs args)
    {
        // Todo se calcula en píxeles y se copia al final: así no depende de la escala de pantalla.
        float unit = sender.Dpi / 96;
        float width = MathF.Ceiling((float)sender.ActualWidth * unit);
        float height = MathF.Ceiling((float)sender.ActualHeight * unit);
        if (width < 1 || height < 1 || _captures[0].Pixels is null) return;
        if (_picture is null || _picture.SizeInPixels.Width != (uint)width || _picture.SizeInPixels.Height != (uint)height)
        {
            _picture?.Dispose();
            _result?.Dispose();
            _picture = new CanvasRenderTarget(sender, width, height, 96);
            _result = new CanvasRenderTarget(sender, width, height, 96);
        }

        using (CanvasDrawingSession drawing = _picture.CreateDrawingSession())
        {
            drawing.Clear(_behind);
            for (int i = 0; i < _captures.Length; i++)
            {
                GlassCapture capture = _captures[i];
                if (capture.Pixels is null) continue;
                if (_bitmaps[i] is null || _versions[i] != capture.Version)
                {
                    _bitmaps[i]?.Dispose();
                    _bitmaps[i] = CanvasBitmap.CreateFromBytes(sender, capture.Pixels, capture.Width, capture.Height,
                        DirectXPixelFormat.B8G8R8A8UIntNormalized, 96);
                    _versions[i] = capture.Version;
                }
                drawing.DrawImage(_bitmaps[i], new Rect(-_offsets[i].X * unit, -_offsets[i].Y * unit,
                    _sources[i].ActualWidth * unit, _sources[i].ActualHeight * unit));
            }
        }

        _lens ??= new PixelShaderEffect(Code.Value);
        _blur ??= new GaussianBlurEffect { BorderMode = EffectBorderMode.Hard };
        _blur.Source = _picture;
        _blur.BlurAmount = (float)_material.Blur * unit;
        _lens.Source1 = _toned ? _blur : _picture;
        _lens.Properties["center"] = _center * unit;
        _lens.Properties["extent"] = _half * unit;
        _lens.Properties["radius"] = (float)_radius * unit;
        _lens.Properties["edge"] = (float)_edge * unit;
        _lens.Properties["bend"] = (float)_bend * unit;
        _lens.Properties["spread"] = (float)_spread;
        _lens.Properties["dim"] = (float)_material.Dim;
        _lens.Properties["veil"] = (float)_material.Veil;
        _lens.Properties["magnify"] = (float)_magnify;
        _lens.Properties["drop"] = _toned ? 0f : 1f;
        _lens.Properties["unit"] = unit;
        _lens.Properties["veilTone"] = (float)_material.Tone;
        using (CanvasDrawingSession drawing = _result!.CreateDrawingSession())
        {
            drawing.Clear(Colors.Transparent);
            drawing.DrawImage(_lens);
        }
        args.DrawingSession.DrawImage(_result, new Rect(0, 0, width / unit, height / unit));
    }

    private static byte[] Compile(string code)
    {
        byte[] text = Encoding.ASCII.GetBytes(code);
        int result = D3DCompile(text, text.Length, null, IntPtr.Zero, IntPtr.Zero, "main", "ps_4_0", 0, 0, out IBlob? blob, out IBlob? errors);
        if (result < 0 || blob is null)
            throw new InvalidOperationException("Liquid Glass: " + (errors is null ? $"0x{result:X}" : Marshal.PtrToStringAnsi(errors.GetBufferPointer())));
        var bytes = new byte[(int)blob.GetBufferSize()];
        Marshal.Copy(blob.GetBufferPointer(), bytes, 0, bytes.Length);
        return bytes;
    }

    [ComImport, Guid("8BA5FB08-5195-40e2-AC58-0D989C3A0102"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IBlob
    {
        [PreserveSig] IntPtr GetBufferPointer();
        [PreserveSig] IntPtr GetBufferSize();
    }

    [DllImport("d3dcompiler_47.dll", CharSet = CharSet.Ansi)]
    private static extern int D3DCompile(byte[] source, nint length, string? name, IntPtr defines, IntPtr include,
        string entry, string target, uint flags1, uint flags2, out IBlob? code, out IBlob? errors);
}

/// <summary>
/// Panel de cristal para cualquier control: tarjeta, botón, menú... Su contenido va dentro, como en un Grid.
/// <see cref="Source"/> es lo que se ve a través: debe ser su hermano, nunca un contenedor suyo.
/// </summary>
public partial class LiquidGlass : Grid
{
    private const double Space = 44; // para que el desenfoque no se apague en el borde
    private readonly Border _plain = new() { IsHitTestVisible = false };
    private readonly Canvas _stage = new() { IsHitTestVisible = false };
    private LensLayer? _layer;

    public static readonly DependencyProperty SourceProperty = DependencyProperty.Register(
        nameof(Source), typeof(FrameworkElement), typeof(LiquidGlass), new PropertyMetadata(null, (d, _) => ((LiquidGlass)d).Rebuild()));

    public static readonly DependencyProperty RadiusProperty = Number(nameof(Radius), 24);
    public static readonly DependencyProperty EdgeProperty = Number(nameof(Edge), 22);
    public static readonly DependencyProperty BendProperty = Number(nameof(Bend), 44);
    public static readonly DependencyProperty ClarityProperty = Number(nameof(Clarity), double.NaN);

    private static DependencyProperty Number(string name, double value) => DependencyProperty.Register(
        name, typeof(double), typeof(LiquidGlass), new PropertyMetadata(value, (d, _) => ((LiquidGlass)d).Refresh()));

    public FrameworkElement? Source { get => (FrameworkElement?)GetValue(SourceProperty); set => SetValue(SourceProperty, value); }
    public double Radius { get => (double)GetValue(RadiusProperty); set => SetValue(RadiusProperty, value); }
    public double Edge { get => (double)GetValue(EdgeProperty); set => SetValue(EdgeProperty, value); }
    public double Bend { get => (double)GetValue(BendProperty); set => SetValue(BendProperty, value); }

    /// <summary>Color de la ventana donde el contenido no pinta.</summary>
    public Color Behind { get; set; } = Colors.Black;

    /// <summary>Nivel propio, de 0 a 100. Sin poner, sigue a <see cref="GlassLevel"/>.</summary>
    public double Clarity { get => (double)GetValue(ClarityProperty); set => SetValue(ClarityProperty, value); }

    /// <summary>Falso si el usuario ha quitado las transparencias en Windows.</summary>
    internal static bool Allowed => new Windows.UI.ViewManagement.UISettings().AdvancedEffectsEnabled;

    public LiquidGlass()
    {
        foreach (FrameworkElement part in new FrameworkElement[] { _plain, _stage })
        {
            SetRowSpan(part, 99);
            SetColumnSpan(part, 99);
            Children.Add(part);
        }
        Loaded += (_, _) =>
        {
            GlassLevel.Changed += Refresh;
            LayoutUpdated += OnLayout;
            Rebuild();
        };
        Unloaded += (_, _) =>
        {
            GlassLevel.Changed -= Refresh;
            LayoutUpdated -= OnLayout;
        };
        SizeChanged += (_, _) => Refresh();
    }

    private void OnLayout(object? sender, object e) => Look();

    private void Rebuild()
    {
        if (!IsLoaded) return;
        _stage.Children.Clear();
        _layer = null;
        if (Source is not null && Allowed)
        {
            _layer = new LensLayer(true, Behind, Source);
            Canvas.SetLeft(_layer, -Space);
            Canvas.SetTop(_layer, -Space);
            _stage.Children.Add(_layer);
        }
        Refresh();
    }

    private void Look()
    {
        if (ActualWidth < 1 || ActualHeight < 1) return;
        _layer?.Look(this, new Rect(-Space, -Space, ActualWidth + 2 * Space, ActualHeight + 2 * Space));
    }

    private void Refresh()
    {
        if (!IsLoaded || ActualWidth < 1 || ActualHeight < 1) return;
        double radius = Math.Clamp(Radius, 1, Math.Min(ActualWidth, ActualHeight) / 2);
        GlassMaterial material = GlassMaterial.At(double.IsNaN(Clarity) ? GlassLevel.Clarity : Clarity);
        // Lo que sobresale entraría en la copia de este panel y la encogería.
        _stage.Clip = new RectangleGeometry { Rect = new Rect(0, 0, ActualWidth, ActualHeight) };
        _plain.CornerRadius = new CornerRadius(radius);
        // Sin lente: fondo liso, más o menos opaco según el nivel.
        _plain.Background = _layer is not null
            ? null
            : new SolidColorBrush(Color.FromArgb((byte)(255 * Math.Clamp(0.8 + 0.18 * material.Veil, 0, 1)), 0x2C, 0x2C, 0x2E));
        if (_layer is null) return;
        Look();
        var half = new Vector2((float)ActualWidth / 2, (float)ActualHeight / 2);
        _layer.Shape(half + new Vector2((float)Space), half, radius, Edge, Bend, 0.30, material);
    }
}
