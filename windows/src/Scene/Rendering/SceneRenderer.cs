using System.Runtime.InteropServices;
using Microsoft.Graphics.Canvas;
using Vortice.D3DCompiler;
using Vortice.Direct3D;
using Vortice.Direct3D11;
using Vortice.DXGI;
using Vortice.Mathematics;

namespace ControlAirPods.Scene;

/// <summary>
/// Dibuja un <see cref="SceneFrame"/> en una textura fuera de pantalla y la entrega como mapa de bits de
/// Win2D. Usa el dispositivo del propio CanvasDevice, con un estado de contexto aparte para no alterar el
/// de Direct2D.
/// </summary>
internal sealed class SceneRenderer : IDisposable
{
    private const Format ColorFormat = Format.B8G8R8A8_UNorm;
    private const int Constants = 40;

    private sealed record GpuMesh(ID3D11Buffer Vertices, ID3D11Buffer Indices, uint Count, float Scale);

    private static readonly Lazy<byte[]> VertexCode = new(() => CompileShader("VertexMain", "vs_4_0"));
    private static readonly Lazy<byte[]> PixelCode = new(() => CompileShader("PixelMain", "ps_4_0"));

    private readonly CanvasDevice _canvasDevice;
    private readonly List<IDisposable> _owned = [];
    private readonly Dictionary<SceneMesh, GpuMesh> _meshes = [];
    private readonly float[] _constants = new float[Constants];
    private readonly ID3D11Device _device;
    private readonly ID3D11DeviceContext1 _context;
    private readonly ID3DDeviceContextState _state;
    private readonly ID3D11VertexShader _vertexShader;
    private readonly ID3D11PixelShader _pixelShader;
    private readonly ID3D11InputLayout _layout;
    private readonly ID3D11Buffer _buffer;
    private readonly ID3D11BlendState _blend;
    private readonly ID3D11DepthStencilState _depthWrite;
    private readonly ID3D11DepthStencilState _depthRead;
    private readonly ID3D11RasterizerState _rasterizer;
    private readonly uint _samples;

    private ID3D11Texture2D? _color;
    private ID3D11Texture2D? _depth;
    private ID3D11Texture2D? _resolved;
    private ID3D11RenderTargetView? _colorView;
    private ID3D11DepthStencilView? _depthView;
    private CanvasBitmap? _bitmap;
    private int _width;
    private int _height;
    private float _dpi;

    /// <summary>Compila los sombreadores fuera del hilo de la interfaz para no retrasar el primer fotograma.</summary>
    public static void Prepare() =>
        // Si falla, el error vuelve a salir en el constructor, que es quien lo trata.
        Task.Run(() => VertexCode.Value.Length + PixelCode.Value.Length);

    public SceneRenderer(CanvasDevice canvasDevice)
    {
        _canvasDevice = canvasDevice;
        try
        {
            using var canvasLock = canvasDevice.Lock();
            _device = Own(Direct3DInterop.DeviceOf(canvasDevice));
            using (var immediate = _device.ImmediateContext)
                _context = Own(immediate.QueryInterface<ID3D11DeviceContext1>());
            using (var device1 = _device.QueryInterface<ID3D11Device1>())
                _state = Own(device1.CreateDeviceContextState<ID3D11Device1>(
                    CreateDeviceContextStateFlags.None, [_device.FeatureLevel], out _));
            _vertexShader = Own(_device.CreateVertexShader(VertexCode.Value));
            _pixelShader = Own(_device.CreatePixelShader(PixelCode.Value));
            _layout = Own(_device.CreateInputLayout(
            [
                // No hay formato de tres int16: se leen cuatro y se ignora el último.
                new InputElementDescription("POSITION", 0, Format.R16G16B16A16_SInt, 0, 0),
                new InputElementDescription("MATERIAL", 0, Format.R8G8_UInt, 6, 0),
                new InputElementDescription("NORMAL", 0, Format.R8G8B8A8_SNorm, 8, 0),
            ], VertexCode.Value));
            _buffer = Own(_device.CreateBuffer(new BufferDescription(
                Constants * sizeof(float), BindFlags.ConstantBuffer, ResourceUsage.Dynamic, CpuAccessFlags.Write)));

            // Alfa premultiplicada: es lo que espera Win2D.
            var blend = new BlendDescription(Blend.One, Blend.InverseSourceAlpha);
            _blend = Own(_device.CreateBlendState(blend));
            _depthWrite = Own(_device.CreateDepthStencilState(
                new DepthStencilDescription(true, DepthWriteMask.All, ComparisonFunction.Less)));
            _depthRead = Own(_device.CreateDepthStencilState(
                new DepthStencilDescription(true, DepthWriteMask.Zero, ComparisonFunction.Less)));
            // Sin descartar caras, como en Android: el audífono derecho está reflejado.
            _rasterizer = Own(_device.CreateRasterizerState(new RasterizerDescription(CullMode.None, FillMode.Solid)
            {
                MultisampleEnable = true,
                DepthClipEnable = true,
            }));
            _samples = _device.CheckMultisampleQualityLevels(ColorFormat, 4) > 0 ? 4u : 1u;

            foreach (var id in Enum.GetValues<SceneMesh>())
            {
                var data = MeshData.Parse(Resource(MeshName(id)));
                _meshes[id] = new GpuMesh(
                    Own(_device.CreateBuffer<byte>(data.Vertices, BindFlags.VertexBuffer)),
                    Own(_device.CreateBuffer<byte>(data.Indices, BindFlags.IndexBuffer)),
                    (uint)data.IndexCount,
                    data.PositionScale);
            }
        }
        catch
        {
            Dispose();
            throw;
        }
    }

    /// <summary>Devuelve el fotograma; el mapa de bits sigue siendo de este objeto.</summary>
    public CanvasBitmap Render(SceneFrame frame, int width, int height, float dpi)
    {
        using var canvasLock = _canvasDevice.Lock();
        if (width != _width || height != _height || dpi != _dpi) CreateTargets(width, height, dpi);

        var previous = _context.SwapDeviceContextState(_state);
        try
        {
            Draw(frame);
        }
        finally
        {
            // Sin referencias colgando en nuestro estado antes de devolver el de Direct2D.
            _context.ClearState();
            using var ours = _context.SwapDeviceContextState(previous);
            previous.Dispose();
        }
        return _bitmap!;
    }

    private void Draw(SceneFrame frame)
    {
        _context.OMSetRenderTargets(_colorView!, _depthView);
        _context.ClearRenderTargetView(_colorView!, new Color4(0f, 0f, 0f, 0f));
        _context.ClearDepthStencilView(_depthView!, DepthStencilClearFlags.Depth, 1f, 0);
        _context.RSSetViewport(0, 0, _width, _height);
        _context.RSSetState(_rasterizer);
        _context.OMSetBlendState(_blend);
        _context.IASetPrimitiveTopology(PrimitiveTopology.TriangleList);
        _context.IASetInputLayout(_layout);
        _context.VSSetShader(_vertexShader);
        _context.PSSetShader(_pixelShader);
        _context.VSSetConstantBuffer(0, _buffer);
        _context.PSSetConstantBuffer(0, _buffer);

        frame.ViewProjection.CopyTo(_constants, 0);
        frame.Camera.CopyTo(_constants, 32);
        foreach (var item in frame.Items)
        {
            var mesh = _meshes[item.Mesh];
            item.Model.CopyTo(_constants, 16);
            _constants[35] = mesh.Scale;
            _constants[36] = item.Alpha * frame.Fade;
            var mapped = _context.Map(_buffer, MapMode.WriteDiscard);
            Marshal.Copy(_constants, 0, mapped.DataPointer, Constants);
            _context.Unmap(_buffer);

            _context.OMSetDepthStencilState(item.Mesh == SceneMesh.Shadow ? _depthRead : _depthWrite);
            _context.IASetVertexBuffer(0, mesh.Vertices, MeshData.Stride);
            _context.IASetIndexBuffer(mesh.Indices, Format.R16_UInt, 0);
            _context.DrawIndexed(mesh.Count, 0, 0);
        }

        if (_samples > 1) _context.ResolveSubresource(_resolved!, 0, _color!, 0, ColorFormat);
        else _context.CopyResource(_resolved!, _color!);
    }

    private void CreateTargets(int width, int height, float dpi)
    {
        ReleaseTargets();
        _color = _device.CreateTexture2D(new Texture2DDescription(
            ColorFormat, (uint)width, (uint)height, 1, 1, BindFlags.RenderTarget, sampleCount: _samples));
        _depth = _device.CreateTexture2D(new Texture2DDescription(
            Format.D24_UNorm_S8_UInt, (uint)width, (uint)height, 1, 1, BindFlags.DepthStencil, sampleCount: _samples));
        _resolved = _device.CreateTexture2D(new Texture2DDescription(
            ColorFormat, (uint)width, (uint)height, 1, 1, BindFlags.RenderTarget | BindFlags.ShaderResource));
        _colorView = _device.CreateRenderTargetView(_color);
        _depthView = _device.CreateDepthStencilView(_depth);
        _bitmap = Direct3DInterop.Wrap(_canvasDevice, _resolved, dpi);
        (_width, _height, _dpi) = (width, height, dpi);
    }

    private void ReleaseTargets()
    {
        _bitmap?.Dispose();
        _colorView?.Dispose();
        _depthView?.Dispose();
        _color?.Dispose();
        _depth?.Dispose();
        _resolved?.Dispose();
        _bitmap = null;
        _colorView = null;
        _depthView = null;
        _color = _depth = _resolved = null;
        _width = _height = 0;
    }

    public void Dispose()
    {
        ReleaseTargets();
        for (var i = _owned.Count - 1; i >= 0; i--) _owned[i].Dispose();
        _owned.Clear();
        _meshes.Clear();
    }

    private T Own<T>(T resource) where T : IDisposable
    {
        _owned.Add(resource);
        return resource;
    }

    private static string MeshName(SceneMesh mesh) => mesh switch
    {
        SceneMesh.CaseBody => "models.case_body.mesh",
        SceneMesh.CaseLid => "models.case_lid.mesh",
        SceneMesh.Bud => "models.bud.mesh",
        _ => "models.shadow.mesh",
    };

    private static byte[] Resource(string name)
    {
        using var stream = typeof(SceneRenderer).Assembly.GetManifestResourceStream("ControlAirPods.Scene." + name)
            ?? throw new InvalidOperationException("Falta el recurso " + name);
        var bytes = new byte[stream.Length];
        stream.ReadExactly(bytes);
        return bytes;
    }

    private static byte[] CompileShader(string entryPoint, string profile) =>
        Compiler.Compile(System.Text.Encoding.UTF8.GetString(Resource("scene.hlsl")), entryPoint, "scene.hlsl", profile)
            .ToArray();
}
