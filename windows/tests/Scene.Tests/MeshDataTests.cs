using System.Buffers.Binary;

namespace ControlAirPods.Scene.Tests;

public class MeshDataTests
{
    private static readonly string[] Files = new[] { "case_body", "case_lid", "bud", "shadow" }
        .Select(name => Path.Combine(AppContext.BaseDirectory, "models", name + ".mesh"))
        .ToArray();

    [Fact]
    public void GeneratedMeshesAreValidAndSmall()
    {
        foreach (var file in Files)
        {
            var mesh = MeshData.Parse(File.ReadAllBytes(file));
            var vertexCount = mesh.Vertices.Length / MeshData.Stride;
            Assert.True(mesh.IndexCount % 3 == 0, file);
            for (var i = 0; i < mesh.IndexCount; i++)
                Assert.True(BinaryPrimitives.ReadUInt16LittleEndian(mesh.Indices.AsSpan(i * 2)) < vertexCount, file);
        }
        Assert.True(Files.Sum(f => new FileInfo(f).Length) <= 1_500_000L);
    }

    [Fact]
    public void TruncatedMeshIsRejected()
    {
        var bytes = File.ReadAllBytes(Files[0]);
        Assert.Throws<ArgumentException>(() => MeshData.Parse(bytes[..(bytes.Length / 2)]));
        Assert.Throws<ArgumentException>(() => MeshData.Parse(new byte[4]));
    }
}
