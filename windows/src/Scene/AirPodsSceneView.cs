using ControlAirPods.Core.Model;
using Microsoft.Graphics.Canvas.UI;
using Microsoft.Graphics.Canvas.UI.Xaml;
using Microsoft.UI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Markup;
using Microsoft.UI.Xaml.Media;
using Windows.Foundation;
using Windows.UI.ViewManagement;

namespace ControlAirPods.Scene;

/// <summary>Estuche y audífonos en 3D. Se gira arrastrando en horizontal.</summary>
public sealed partial class AirPodsSceneView : Grid
{
    private const float RadiansPerDip = 0.012f;
    private static readonly TimeSpan MinFrame = TimeSpan.FromMilliseconds(14);
    // Tras la última transición el vaivén sigue un momento y luego se congela.
    private static readonly TimeSpan Linger = TimeSpan.FromSeconds(3);

    private readonly SceneDescription _description = new();
    private SceneAnimator? _animator;
    private PodPlacement? _placement;
    private CanvasControl? _canvas;
    private SceneRenderer? _renderer;
    private XamlRoot? _root;
    private TimeSpan? _lastFrame;
    private TimeSpan? _settledSince;
    private bool _hostVisible = true;
    private bool _looping;
    private bool _reducedMotion;
    private bool _failed;
    private bool _ambientMotion;

    public AirPodsSceneView()
    {
        SceneRenderer.Prepare();
        // Sin fondo no habría dónde agarrar para girar.
        Background = new SolidColorBrush(Colors.Transparent);
        // System deja al ScrollViewer el arrastre vertical; la rueda no se toca.
        ManipulationMode = ManipulationModes.TranslateX | ManipulationModes.System;
        AutomationProperties.SetName(this, _description.Describe(new PodPlacement(Open: null)));
        Loaded += OnLoaded;
        Unloaded += OnUnloaded;
        ManipulationStarted += (_, _) => Change(a => a.StartDrag());
        ManipulationDelta += (_, e) => Change(a => a.Drag((float)e.Delta.Translation.X * RadiansPerDip));
        // La velocidad llega en píxeles independientes por milisegundo.
        ManipulationCompleted += (_, e) => Change(a => a.EndDrag((float)e.Velocities.Linear.X * 1000f * RadiansPerDip));
    }

    /// <summary>Se produce tras cada fotograma mostrado.</summary>
    public event EventHandler? FrameDrawn;

    /// <summary>Dónde está cada audífono y si el estuche está abierto; lo desconocido se conserva.</summary>
    public PodPlacement Placement
    {
        get => _placement ?? new PodPlacement(Open: null);
        set
        {
            ArgumentNullException.ThrowIfNull(value);
            if (value == _placement) return;
            _placement = value;
            AutomationProperties.SetName(this, _description.Describe(value));
            Change(a => a.SetPlacement(value));
        }
    }

    /// <summary>true: aparece cerrado y luego se abre. Solo cuenta antes de mostrarse por primera vez.</summary>
    public bool Intro { get; set; } = true;

    /// <summary>
    /// true: el vaivén de reposo no se detiene nunca, como en Android. Por defecto se congela unos segundos
    /// después de la última transición y no se dibuja nada más.
    /// </summary>
    public bool AmbientMotion
    {
        get => _ambientMotion;
        set
        {
            _ambientMotion = value;
            Resume();
        }
    }

    protected override AutomationPeer OnCreateAutomationPeer() => new Peer(this);

    private void OnLoaded(object sender, RoutedEventArgs e)
    {
        // Al cambiar de padre puede llegar un Loaded repetido.
        if (!IsLoaded || _root is not null) return;
        _root = XamlRoot;
        _root.Changed += OnRootChanged;
        _hostVisible = _root.IsHostVisible;
        if (_animator is null)
        {
            _reducedMotion = !AnimationsEnabled();
            _animator = new SceneAnimator(Intro, _reducedMotion);
            if (_placement is not null) _animator.SetPlacement(_placement);
        }
        if (_failed) return;
        try
        {
            _canvas = new CanvasControl { IsHitTestVisible = false };
            _canvas.CreateResources += OnCreateResources;
            _canvas.Draw += OnDraw;
            Children.Add(_canvas);
        }
        catch (Exception error)
        {
            Fail(error);
        }
        Resume();
    }

    private void OnUnloaded(object sender, RoutedEventArgs e)
    {
        if (IsLoaded) return;
        StopLoop();
        if (_root is not null) _root.Changed -= OnRootChanged;
        _root = null;
        ReleaseCanvas();
    }

    private void OnRootChanged(XamlRoot sender, XamlRootChangedEventArgs args)
    {
        if (sender.IsHostVisible != _hostVisible)
        {
            _hostVisible = sender.IsHostVisible;
            if (_hostVisible) Resume();
            else StopLoop();
        }
        else
        {
            _canvas?.Invalidate();
        }
    }

    private void Change(Action<SceneAnimator> action)
    {
        if (_animator is null) return;
        action(_animator);
        Resume();
    }

    private void Resume()
    {
        _settledSince = null;
        if (_canvas is null || !_hostVisible) return;
        _canvas.Invalidate();
        if (_looping || _reducedMotion) return;
        _looping = true;
        _lastFrame = null;
        CompositionTarget.Rendering += OnRendering;
    }

    private void StopLoop()
    {
        if (!_looping) return;
        _looping = false;
        CompositionTarget.Rendering -= OnRendering;
    }

    private void OnRendering(object? sender, object e)
    {
        var time = ((RenderingEventArgs)e).RenderingTime;
        // La entrada no empieza hasta que se puede ver.
        if (_renderer is null) return;
        // En pantallas de 90/120 Hz o más se salta el vsync sobrante.
        if (_lastFrame is { } last && time - last < MinFrame) return;
        var seconds = _lastFrame is { } previous ? (float)(time - previous).TotalSeconds : 0f;
        _lastFrame = time;
        _animator!.Update(seconds);
        _canvas?.Invalidate();

        if (_ambientMotion || !_animator.IsSettled)
        {
            _settledSince = null;
            return;
        }
        _settledSince ??= time;
        if (time - _settledSince >= Linger) StopLoop();
    }

    private void OnCreateResources(CanvasControl sender, CanvasCreateResourcesEventArgs args)
    {
        // También llega tras perderse el dispositivo o cambiar la escala.
        _renderer?.Dispose();
        _renderer = null;
        try
        {
            _renderer = new SceneRenderer(sender.Device);
        }
        catch (Exception error)
        {
            if (sender.Device.IsDeviceLost(error.HResult)) sender.Device.RaiseDeviceLost();
            else DispatcherQueue.TryEnqueue(() => Fail(error));
        }
    }

    private void OnDraw(CanvasControl sender, CanvasDrawEventArgs args)
    {
        if (_renderer is null || _animator is null || _root is null) return;
        var scale = (float)_root.RasterizationScale;
        var width = (int)Math.Round(sender.ActualWidth * scale);
        var height = (int)Math.Round(sender.ActualHeight * scale);
        if (width <= 0 || height <= 0) return;
        try
        {
            var frame = _animator.Frame((float)width / height);
            var bitmap = _renderer.Render(frame, width, height, 96f * scale);
            args.DrawingSession.DrawImage(bitmap, new Rect(0, 0, sender.ActualWidth, sender.ActualHeight));
        }
        catch (Exception error)
        {
            if (sender.Device.IsDeviceLost(error.HResult)) sender.Device.RaiseDeviceLost();
            else DispatcherQueue.TryEnqueue(() => Fail(error));
            return;
        }
        // Se avisa cuando el lienzo ya ha entregado el dibujo.
        DispatcherQueue.TryEnqueue(() => FrameDrawn?.Invoke(this, EventArgs.Empty));
    }

    private void ReleaseCanvas()
    {
        _renderer?.Dispose();
        _renderer = null;
        if (_canvas is null) return;
        _canvas.CreateResources -= OnCreateResources;
        _canvas.Draw -= OnDraw;
        _canvas.RemoveFromVisualTree();
        Children.Remove(_canvas);
        _canvas = null;
    }

    /// <summary>Alternativa fija si Direct3D no está disponible.</summary>
    private void Fail(Exception error)
    {
        if (_failed) return;
        _failed = true;
        System.Diagnostics.Debug.WriteLine($"No se pudo dibujar la escena 3D: {error}");
        StopLoop();
        ReleaseCanvas();
        Children.Add(Illustration());
    }

    private static StackPanel Illustration()
    {
        const string bud = "M4.8,6.2C3.9,6.4 3.4,7.2 3.4,8.2C3.4,9.2 3.9,10 4.8,10.2Z " +
            "M11,4C7.7,4 5.5,5.8 5.5,8.2C5.5,10.6 7.7,12.3 11,12.3H12.8V19.5C12.8,20.3 13.5,21 14.3,21" +
            "C15.1,21 15.8,20.3 15.8,19.5V8.5C15.8,5.8 13.8,4 11,4Z";
        const string budCase = "M7.5,5H16.5C19,5 21,7 21,9.5V9.7H3V9.5C3,7 5,5 7.5,5Z " +
            "M3,10.7H21V14.5C21,17 19,19 16.5,19H7.5C5,19 3,17 3,14.5Z M12,12.2A1,1 0,1 0,12 14.2A1,1 0,1 0,12 12.2Z";

        static Viewbox Icon(string data, double size, double mirror, Windows.UI.Color color)
        {
            var canvas = new Canvas { Width = 24, Height = 24 };
            canvas.Children.Add(new Microsoft.UI.Xaml.Shapes.Path
            {
                Data = (Geometry)XamlBindingHelper.ConvertValue(typeof(Geometry), data),
                Fill = new SolidColorBrush(color),
            });
            return new Viewbox
            {
                Width = size,
                Height = size,
                Child = canvas,
                RenderTransformOrigin = new Point(0.5, 0.5),
                RenderTransform = new ScaleTransform { ScaleX = mirror },
            };
        }

        var row = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 14,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        row.Children.Add(Icon(bud, 56, 1, Colors.White));
        row.Children.Add(Icon(bud, 56, -1, Colors.White));
        row.Children.Add(Icon(budCase, 72, 1, Colors.LightGray));
        return row;
    }

    private static bool AnimationsEnabled()
    {
        try
        {
            return new UISettings().AnimationsEnabled;
        }
        catch (Exception)
        {
            return true;
        }
    }

    private sealed partial class Peer(AirPodsSceneView owner) : FrameworkElementAutomationPeer(owner)
    {
        protected override AutomationControlType GetAutomationControlTypeCore() => AutomationControlType.Image;
        protected override string GetClassNameCore() => nameof(AirPodsSceneView);
    }
}
