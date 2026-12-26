using System.Runtime.InteropServices;
using Microsoft.Graphics.Canvas;
using Vortice.Direct3D11;
using Vortice.DXGI;
using Windows.Graphics.DirectX.Direct3D11;
using WinRT;

namespace ControlAirPods.Scene;

/// <summary>Puente entre el dispositivo de Win2D y Direct3D 11.</summary>
internal static partial class Direct3DInterop
{
    [ComImport, Guid("A9B3D012-3DF2-4EE3-B8D1-8695F457D3C1"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IDirect3DDxgiInterfaceAccess
    {
        IntPtr GetInterface(in Guid iid);
    }

    [LibraryImport("d3d11.dll")]
    private static partial int CreateDirect3D11SurfaceFromDXGISurface(IntPtr dxgiSurface, out IntPtr graphicsSurface);

    public static ID3D11Device DeviceOf(CanvasDevice canvasDevice)
    {
        var inspectable = MarshalInterface<IDirect3DDevice>.FromManaged(canvasDevice);
        try
        {
            var access = (IDirect3DDxgiInterfaceAccess)Marshal.GetObjectForIUnknown(inspectable);
            // GetInterface ya suma la referencia que luego libera Dispose.
            return new ID3D11Device(access.GetInterface(typeof(ID3D11Device).GUID));
        }
        finally
        {
            Marshal.Release(inspectable);
        }
    }

    public static CanvasBitmap Wrap(CanvasDevice canvasDevice, ID3D11Texture2D texture, float dpi)
    {
        using var dxgi = texture.QueryInterface<IDXGISurface>();
        Marshal.ThrowExceptionForHR(CreateDirect3D11SurfaceFromDXGISurface(dxgi.NativePointer, out var pointer));
        try
        {
            using var surface = MarshalInterface<IDirect3DSurface>.FromAbi(pointer);
            return CanvasBitmap.CreateFromDirect3D11Surface(canvasDevice, surface, dpi, CanvasAlphaMode.Premultiplied);
        }
        finally
        {
            Marshal.Release(pointer);
        }
    }
}
