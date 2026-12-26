using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Controls.Primitives;
using Microsoft.UI.Xaml.Markup;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Windows.UI;

namespace ControlAirPods.Ui;

/// <summary>Colores de la app, los mismos que en Android.</summary>
internal static class Palette
{
    public static readonly SolidColorBrush Card = Of(0xFF1C1C1E);
    public static readonly SolidColorBrush CardSecondary = Of(0xFF2C2C2E);
    public static readonly SolidColorBrush Text = Of(0xFFFFFFFF);
    public static readonly SolidColorBrush TextSecondary = Of(0xFF98989F);
    public static readonly SolidColorBrush Green = Of(0xFF30D158);
    public static readonly SolidColorBrush Yellow = Of(0xFFFFD60A);
    public static readonly SolidColorBrush Red = Of(0xFFFF453A);
    public static readonly SolidColorBrush Amber = Of(0xFFFF9F0A);
    public static readonly SolidColorBrush Blue = Of(0xFF0A84FF);
    public static readonly SolidColorBrush StatusGray = Of(0xFF8E8E93);
    public static readonly SolidColorBrush Separator = Of(0xFF38383A);
    public static readonly SolidColorBrush Black = Of(0xFF000000);

    public static SolidColorBrush Of(uint argb) =>
        new(Color.FromArgb((byte)(argb >> 24), (byte)(argb >> 16), (byte)(argb >> 8), (byte)argb));
}

/// <summary>Iconos propios, en un lienzo de 24 × 24.</summary>
internal static class Icons
{
    public const string Case = "M7.5,5H16.5C19,5 21,7 21,9.5V9.7H3V9.5C3,7 5,5 7.5,5Z M3,10.7H21V14.5C21,17 19,19 16.5,19H7.5C5,19 3,17 3,14.5Z M12,12.2A1,1 0 1 0 12,14.2A1,1 0 1 0 12,12.2Z";
    public const string Earbud = "M4.8,6.2C3.9,6.4 3.4,7.2 3.4,8.2C3.4,9.2 3.9,10 4.8,10.2Z M11,4C7.7,4 5.5,5.8 5.5,8.2C5.5,10.6 7.7,12.3 11,12.3H12.8V19.5C12.8,20.3 13.5,21 14.3,21C15.1,21 15.8,20.3 15.8,19.5V8.5C15.8,5.8 13.8,4 11,4Z";
    public const string Bolt = "M13,2L4.5,13.5H11.5L10.5,22L19.5,10.5H12.5Z";
    public const string Pin = "M12,2C7.9,2 4.5,5.3 4.5,9.4C4.5,14.7 10.2,20.4 11.4,21.6C11.7,21.9 12.3,21.9 12.6,21.6C13.8,20.4 19.5,14.7 19.5,9.4C19.5,5.3 16.1,2 12,2ZM12,6.4A3,3 0 1 1 12,12.4A3,3 0 1 1 12,6.4Z";
    public const string Close = "M6.4,5L5,6.4L10.6,12L5,17.6L6.4,19L12,13.4L17.6,19L19,17.6L13.4,12L19,6.4L17.6,5L12,10.6Z";
    public const string Target = "M12,2V6M12,18V22M2,12H6M18,12H22";

    public static FrameworkElement Draw(string data, double size, Brush fill) => new Viewbox
    {
        Width = size,
        Height = size,
        Child = new Canvas { Width = 24, Height = 24, Children = { new Microsoft.UI.Xaml.Shapes.Path { Data = Geometry(data), Fill = fill } } },
    };

    public static Geometry Geometry(string data) => (Geometry)XamlBindingHelper.ConvertValue(typeof(Geometry), data);
}

/// <summary>Piezas con el estilo de los ajustes de iOS.</summary>
internal static class Look
{
    public const double SectionSpacing = 26;

    public static TextBlock Text(string text, double size = 15, bool bold = false, Brush? color = null, TextAlignment align = TextAlignment.Left) => new()
    {
        Text = text,
        FontSize = size,
        FontWeight = bold ? FontWeights.SemiBold : FontWeights.Normal,
        Foreground = color ?? Palette.Text,
        TextAlignment = align,
        TextWrapping = TextWrapping.WrapWholeWords,
        VerticalAlignment = VerticalAlignment.Center,
    };

    public static TextBlock PageTitle(string text)
    {
        TextBlock title = Text(text, 32, true);
        title.FontWeight = FontWeights.Bold;
        title.Margin = new Thickness(18, 0, 18, 0);
        AutomationProperties.SetHeadingLevel(title, AutomationHeadingLevel.Level1);
        return title;
    }

    public static TextBlock SectionTitle(string text)
    {
        TextBlock title = Text(text, 14, true, Palette.TextSecondary);
        title.Margin = new Thickness(18, 0, 18, 8);
        AutomationProperties.SetHeadingLevel(title, AutomationHeadingLevel.Level2);
        return title;
    }

    public static TextBlock Footer(string text)
    {
        TextBlock footer = Text(text, 12.5, false, Palette.TextSecondary);
        footer.Margin = new Thickness(18, 8, 18, 0);
        return footer;
    }

    /// <summary>Tarjeta redondeada con filas y una línea fina entre ellas.</summary>
    public static Border Group(params FrameworkElement[] rows)
    {
        var stack = new StackPanel();
        foreach (FrameworkElement row in rows)
        {
            if (stack.Children.Count > 0) stack.Children.Add(Line(row));
            stack.Children.Add(row);
        }
        return new Border { Background = Palette.Card, CornerRadius = new CornerRadius(24), Child = stack };
    }

    // La línea se va con su fila cuando esta se oculta.
    private static Rectangle Line(FrameworkElement row)
    {
        var line = new Rectangle { Height = 1, Fill = Palette.Separator, Margin = new Thickness(18, 0, 18, 0), Visibility = row.Visibility };
        row.RegisterPropertyChangedCallback(UIElement.VisibilityProperty, (_, _) => line.Visibility = row.Visibility);
        return line;
    }

    public static StackPanel Section(params FrameworkElement[] parts)
    {
        var section = new StackPanel { Margin = new Thickness(0, SectionSpacing, 0, 0) };
        foreach (FrameworkElement part in parts) section.Children.Add(part);
        return section;
    }

    /// <summary>Tarjeta de texto con botones debajo.</summary>
    public static Border Card(params FrameworkElement[] parts)
    {
        var stack = new StackPanel { Spacing = 12, Padding = new Thickness(18, 16, 18, 16) };
        foreach (FrameworkElement part in parts) stack.Children.Add(part);
        return new Border { Background = Palette.Card, CornerRadius = new CornerRadius(24), Child = stack };
    }

    public static Button Button(string text, Action click, bool filled = true)
    {
        var button = new Button { Content = text, Style = (Style)Application.Current.Resources["PillButton"] };
        if (!filled) (button.Background, button.Foreground) = (Palette.CardSecondary, Palette.Blue);
        button.Click += (_, _) => click();
        return button;
    }

    public static Button LinkRow(string text, Action click, Brush? color = null)
    {
        var button = new Button
        {
            Content = Text(text, 15, false, color ?? Palette.Blue),
            Style = (Style)Application.Current.Resources["RowButton"],
        };
        AutomationProperties.SetName(button, text);
        button.Click += (_, _) => click();
        return button;
    }

    public static Grid Row(FrameworkElement left, FrameworkElement right)
    {
        var row = new Grid { MinHeight = 50, Padding = new Thickness(18, 8, 18, 8), ColumnSpacing = 12 };
        row.ColumnDefinitions.Add(new ColumnDefinition());
        row.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        Grid.SetColumn(right, 1);
        row.Children.Add(left);
        row.Children.Add(right);
        return row;
    }

    public static void Show(this UIElement element, bool visible) =>
        element.Visibility = visible ? Visibility.Visible : Visibility.Collapsed;
}

/// <summary>Fila con interruptor. <see cref="Toggled"/> solo salta cuando lo cambia el usuario.</summary>
internal sealed partial class SwitchRow : Grid
{
    private readonly ToggleButton _switch;
    public event Action<bool>? Toggled;

    public SwitchRow(string title)
    {
        (MinHeight, Padding, ColumnSpacing) = (50, new Thickness(18, 8, 14, 8), 12);
        ColumnDefinitions.Add(new ColumnDefinition());
        ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        _switch = new ToggleButton { Style = (Style)Application.Current.Resources["IosSwitch"] };
        AutomationProperties.SetName(_switch, title);
        _switch.Click += (_, _) => Toggled?.Invoke(_switch.IsChecked == true);
        SetColumn(_switch, 1);
        Children.Add(Look.Text(title));
        Children.Add(_switch);
    }

    public bool IsOn { get => _switch.IsChecked == true; set => _switch.IsChecked = value; }
}

/// <summary>Título, valor y deslizador. Mientras se arrastra, <see cref="Show"/> no mueve la cápsula.</summary>
internal sealed partial class SliderRow : StackPanel
{
    private readonly TextBlock _value;
    private readonly Slider _slider;
    private readonly Func<int, string> _format;
    private bool _pressed;
    private bool _showing;

    /// <summary>En cada paso, mientras se mueve.</summary>
    public event Action<int>? Moving;
    /// <summary>Al soltar, o con el teclado.</summary>
    public event Action<int>? Settled;

    public SliderRow(string title, int minimum = 0, int maximum = 100, int step = 1, Func<int, string>? format = null)
    {
        _format = format ?? (value => $"{value} %");
        Padding = new Thickness(18, 12, 18, 8);
        _value = Look.Text("", 15, false, Palette.TextSecondary);
        var header = new Grid();
        header.Children.Add(Look.Text(title));
        _value.HorizontalAlignment = HorizontalAlignment.Right;
        header.Children.Add(_value);
        _slider = new Slider
        {
            Minimum = minimum, Maximum = maximum, StepFrequency = step, SmallChange = step, LargeChange = step * 5,
            Style = (Style)Application.Current.Resources["IosSlider"],
        };
        AutomationProperties.SetName(_slider, title);
        Children.Add(header);
        Children.Add(_slider);

        _slider.AddHandler(PointerPressedEvent, new Microsoft.UI.Xaml.Input.PointerEventHandler((_, _) => _pressed = true), true);
        _slider.AddHandler(PointerReleasedEvent, new Microsoft.UI.Xaml.Input.PointerEventHandler((_, _) => Finish()), true);
        _slider.PointerCaptureLost += (_, _) => Finish();
        _slider.ValueChanged += (_, e) =>
        {
            int value = (int)Math.Round(e.NewValue);
            _value.Text = _format(value);
            if (_showing) return;
            Moving?.Invoke(value);
            if (!_pressed) Settled?.Invoke(value);
        };
        _value.Text = _format(minimum);
    }

    public bool Dragging => _pressed;

    public void Show(int value)
    {
        if (_pressed) return;
        _showing = true;
        _slider.Value = value;
        _value.Text = _format((int)_slider.Value);
        _showing = false;
    }

    private void Finish()
    {
        if (!_pressed) return;
        _pressed = false;
        Settled?.Invoke((int)Math.Round(_slider.Value));
    }
}
