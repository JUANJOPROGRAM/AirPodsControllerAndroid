using System.Runtime.InteropServices;

namespace ControlAirPods.Shell;

/// <summary>Icono junto al reloj. Un clic abre la app; el derecho, un menú.</summary>
internal sealed class TrayIcon : IDisposable
{
    private const uint Message = Native.WmApp + 7;
    private const uint Add = 0, Modify = 1, Delete = 2, Flags = 1 | 2 | 4;
    private readonly IntPtr _window;
    private readonly IntPtr _icon;
    private readonly uint _taskbarCreated = Native.RegisterWindowMessage("TaskbarCreated");
    private string _tip = "Control AirPods";

    // Windows llama a esta función: si el recolector se la llevara, la app se cerraría.
    private readonly Native.SubclassProc _proc;

    public event Action? Open;
    public Func<IReadOnlyList<(string Text, Action Run)>> Menu { get; set; } = () => [];

    public TrayIcon(IntPtr window, string iconFile)
    {
        _window = window;
        _proc = OnMessage;
        _icon = Native.LoadImage(IntPtr.Zero, iconFile, 1, 32, 32, 0x10);
        Native.SetWindowSubclass(window, _proc, 7, 0);
        Send(Add);
    }

    public string Tip
    {
        get => _tip;
        set
        {
            value = value.Length > 127 ? value[..127] : value;
            if (value == _tip) return;
            _tip = value;
            Send(Modify);
        }
    }

    private void Send(uint message)
    {
        var data = new Native.NotifyIcon
        {
            Size = Marshal.SizeOf<Native.NotifyIcon>(), Window = _window, Id = 1, Flags = Flags,
            Callback = Message, Icon = _icon, Tip = _tip, Info = "", InfoTitle = "",
        };
        Native.ShellNotifyIcon(message, ref data);
    }

    private IntPtr OnMessage(IntPtr window, uint message, IntPtr w, IntPtr l, nuint id, nuint data)
    {
        if (message == Message)
        {
            uint mouse = (uint)(l.ToInt64() & 0xFFFF);
            if (mouse == Native.WmLButtonUp) Open?.Invoke();
            else if (mouse == Native.WmRButtonUp) ShowMenu();
            return IntPtr.Zero;
        }
        // Si el explorador se reinicia, olvida los iconos.
        if (message == _taskbarCreated) Send(Add);
        return Native.DefSubclassProc(window, message, w, l);
    }

    private void ShowMenu()
    {
        IReadOnlyList<(string Text, Action Run)> items = Menu();
        IntPtr menu = Native.CreatePopupMenu();
        for (int i = 0; i < items.Count; i++) Native.AppendMenu(menu, 0, (nuint)(i + 1), items[i].Text);
        Native.GetCursorPos(out Native.Point at);
        // Sin esto, el menú no se cierra al pulsar fuera.
        Native.SetForegroundWindow(_window);
        int chosen = Native.TrackPopupMenu(menu, 0x0100 | 0x0002, at.X, at.Y, 0, _window, IntPtr.Zero);
        Native.DestroyMenu(menu);
        if (chosen > 0) items[chosen - 1].Run();
    }

    public void Dispose()
    {
        Send(Delete);
        Native.DestroyIcon(_icon);
    }
}
