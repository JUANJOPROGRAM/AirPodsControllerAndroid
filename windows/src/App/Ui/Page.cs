using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;

namespace ControlAirPods.Ui;

/// <summary>Una pestaña: columna centrada que se desplaza y deja sitio a la barra de cristal.</summary>
internal abstract partial class TabPage : Grid
{
    public const double BarSpace = 112;
    private readonly StackPanel _column = new() { MaxWidth = 620, Padding = new Thickness(20, 52, 20, BarSpace) };

    protected TabPage()
    {
        Background = Palette.Black;
        Children.Add(new ScrollViewer
        {
            HorizontalScrollMode = ScrollMode.Disabled,
            VerticalScrollBarVisibility = ScrollBarVisibility.Hidden,
            Content = _column,
        });
    }

    protected void Add(params FrameworkElement[] parts)
    {
        foreach (FrameworkElement part in parts) _column.Children.Add(part);
    }

    /// <summary>Ejecuta en el hilo de la interfaz lo que llega de los servicios.</summary>
    protected void Post(Action action) => DispatcherQueue.TryEnqueue(DispatcherQueuePriority.Normal, () => action());
}
