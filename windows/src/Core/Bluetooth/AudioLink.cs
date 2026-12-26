using System.Runtime.InteropServices;

namespace ControlAirPods.Core.Bluetooth;

/// <summary>
/// Conecta o desconecta el audio de un dispositivo Bluetooth ya emparejado, pidiéndoselo a su
/// controlador de audio (la misma orden que usa la Configuración de Windows).
/// </summary>
internal static class AudioLink
{
    private const uint Active = 0x1, Unplugged = 0x8;
    private const uint ClsctxAll = 0x17;
    private const uint PropertyTypeGet = 0x1;
    private static readonly Guid BtAudio = new("7FA06C40-B8F6-4C7E-8556-E8C33A12E54D");
    private static readonly Guid DeviceTopologyId = new("2A07407E-6497-4A18-9787-32F79BD0D98F");
    private static readonly Guid KsControlId = new("28F54685-06FD-11D2-B27A-00A0C9223196");

    /// <summary>Devuelve cuántos extremos de audio del dispositivo han aceptado la orden.</summary>
    public static int Send(ulong bluetoothAddress, bool connect)
    {
        // La ruta del controlador de cada extremo Bluetooth incluye la dirección del dispositivo.
        string address = bluetoothAddress.ToString("X12");
        var done = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        int accepted = 0;
        // No se libera a mano: el envoltorio COM puede ser el mismo que usa la parte de sonido.
        var enumerator = (IMMDeviceEnumerator)new MMDeviceEnumerator();
        // 2 = salidas y entradas: el perfil de manos libres tiene su propio extremo.
        if (enumerator.EnumAudioEndpoints(2, Active | Unplugged, out var endpoints) != 0) return 0;
        endpoints.GetCount(out uint count);
        for (uint i = 0; i < count; i++)
        {
            try
            {
                if (endpoints.Item(i, out var endpoint) != 0) continue;
                string? filterId = FilterOf(endpoint);
                if (filterId is null || !filterId.Contains(address, StringComparison.OrdinalIgnoreCase)) continue;
                if (!done.Add(filterId)) continue;
                if (SendTo(enumerator, filterId, connect)) accepted++;
            }
            catch (Exception e) when (e is COMException or InvalidCastException)
            {
                // Un extremo que desaparece o no tiene topología no impide probar los demás.
            }
        }
        return accepted;
    }

    private static string? FilterOf(IMMDevice endpoint)
    {
        var iid = DeviceTopologyId;
        if (endpoint.Activate(ref iid, ClsctxAll, 0, out var activated) != 0) return null;
        var topology = (IDeviceTopology)activated;
        if (topology.GetConnector(0, out var connector) != 0) return null;
        return connector.GetDeviceIdConnectedTo(out string id) == 0 ? id : null;
    }

    private static bool SendTo(IMMDeviceEnumerator enumerator, string filterId, bool connect)
    {
        if (enumerator.GetDevice(filterId, out var filter) != 0) return false;
        var iid = KsControlId;
        if (filter.Activate(ref iid, ClsctxAll, 0, out var activated) != 0) return false;
        // Id 0: reconectar; id 1: desconectar.
        var property = new KsPropertyRequest { Set = BtAudio, Id = connect ? 0u : 1u, Flags = PropertyTypeGet };
        return ((IKsControl)activated).KsProperty(
            ref property, (uint)Marshal.SizeOf<KsPropertyRequest>(), 0, 0, out _) == 0;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct KsPropertyRequest
    {
        public Guid Set;
        public uint Id;
        public uint Flags;
    }

    // Los métodos sin usar solo guardan su sitio en la tabla de la interfaz COM.
    [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
    private class MMDeviceEnumerator;

    [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IMMDeviceEnumerator
    {
        [PreserveSig] int EnumAudioEndpoints(int dataFlow, uint stateMask, out IMMDeviceCollection devices);
        [PreserveSig] int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice device);
        [PreserveSig] int GetDevice([MarshalAs(UnmanagedType.LPWStr)] string id, out IMMDevice device);
    }

    [ComImport, Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IMMDeviceCollection
    {
        [PreserveSig] int GetCount(out uint count);
        [PreserveSig] int Item(uint index, out IMMDevice device);
    }

    [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IMMDevice
    {
        [PreserveSig]
        int Activate(ref Guid iid, uint context, nint parameters, [MarshalAs(UnmanagedType.IUnknown)] out object result);
    }

    [ComImport, Guid("2A07407E-6497-4A18-9787-32F79BD0D98F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IDeviceTopology
    {
        [PreserveSig] int GetConnectorCount(out uint count);
        [PreserveSig] int GetConnector(uint index, out IConnector connector);
    }

    [ComImport, Guid("9C2C4058-23F5-41DE-877A-DF3AF236A09E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IConnector
    {
        [PreserveSig] int GetConnectorType(out int type);
        [PreserveSig] int GetDataFlow(out int flow);
        [PreserveSig] int ConnectTo(IConnector other);
        [PreserveSig] int Disconnect();
        [PreserveSig] int IsConnected(out int connected);
        [PreserveSig] int GetConnectedTo(out IConnector other);
        [PreserveSig] int GetConnectorIdConnectedTo([MarshalAs(UnmanagedType.LPWStr)] out string id);
        [PreserveSig] int GetDeviceIdConnectedTo([MarshalAs(UnmanagedType.LPWStr)] out string id);
    }

    [ComImport, Guid("28F54685-06FD-11D2-B27A-00A0C9223196"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IKsControl
    {
        [PreserveSig]
        int KsProperty(ref KsPropertyRequest property, uint propertyLength, nint data, uint dataLength, out uint returned);
    }
}
