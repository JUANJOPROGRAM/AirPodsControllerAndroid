using System.Buffers.Binary;

namespace ControlAirPods.Scene;

/// <summary>
/// Malla generada por tools/model3d: cabecera "APM1", vértices de <see cref="Stride"/> bytes (posición int16,
/// material, oclusión, normal int8) e índices de 16 bits. Todo en little endian.
/// </summary>
internal sealed record MeshData(byte[] Vertices, byte[] Indices, int IndexCount, float PositionScale)
{
    public const int Stride = 12;
    private const int Header = 16;

    public static MeshData Parse(byte[] bytes)
    {
        if (bytes.Length < Header || !bytes.AsSpan(0, 4).SequenceEqual("APM1"u8))
            throw new ArgumentException("Malla no válida");
        var vertexCount = BinaryPrimitives.ReadInt32LittleEndian(bytes.AsSpan(4));
        var indexCount = BinaryPrimitives.ReadInt32LittleEndian(bytes.AsSpan(8));
        if (vertexCount is < 1 or > 65535 || indexCount <= 0 ||
            Header + (long)vertexCount * Stride + indexCount * 2L > bytes.Length)
            throw new ArgumentException("Malla incompleta");
        var indexStart = Header + vertexCount * Stride;
        return new MeshData(
            bytes[Header..indexStart],
            bytes[indexStart..(indexStart + indexCount * 2)],
            indexCount,
            BinaryPrimitives.ReadSingleLittleEndian(bytes.AsSpan(12)));
    }
}
