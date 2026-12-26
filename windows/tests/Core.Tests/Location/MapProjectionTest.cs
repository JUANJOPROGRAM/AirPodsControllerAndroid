using System.Globalization;
using ControlAirPods.Core.Location;
using static ControlAirPods.Core.Location.MapProjection;

namespace ControlAirPods.Core.Tests.Location;

// Las dos pruebas de los pitidos de la versión Android pertenecen a la parte de audio.
public class MapProjectionTest
{
    [Fact]
    public void ProyeccionDeIdaYVuelta()
    {
        Assert.Equal(0.5, LonToWorld(0.0), 1e-9);
        Assert.Equal(0.5, LatToWorld(0.0), 1e-9);
        Assert.Equal(48.8584, WorldToLat(LatToWorld(48.8584)), 1e-9);
        Assert.Equal(2.2945, WorldToLon(LonToWorld(2.2945)), 1e-9);
    }

    [Fact]
    public void TeselaConocida()
    {
        // La Torre Eiffel está en la tesela 16/33185/22545.
        var tiles = VisibleTiles(MapCamera.At(48.8584, 2.2945), 2, 2, 1f);
        Assert.Contains(new TileId(16, 33185, 22545), tiles.Select(t => t.Id));
    }

    [Fact]
    public void LasTeselasCubrenLaVista()
    {
        var tiles = VisibleTiles(MapCamera.At(48.8584, 2.2945, 15.4), 1000, 800, 2.75f);
        Assert.All(tiles, t => Assert.Equal(15, t.Id.Z));
        Assert.True(tiles.Min(t => t.Left) <= 0 && tiles.Max(t => t.Left + t.Size) >= 1000);
        Assert.True(tiles.Min(t => t.Top) <= 0 && tiles.Max(t => t.Top + t.Size) >= 800);
    }

    [Fact]
    public void ElMundoSeRepiteEnHorizontalYNoEnVertical()
    {
        var tiles = VisibleTiles(new MapCamera(0.0, 0.0, 3.0), 600, 600, 1f);
        Assert.All(tiles, t => Assert.True(t.Id.X is >= 0 and <= 7 && t.Id.Y is >= 0 and <= 7));
        Assert.Contains(tiles, t => t.Id.X == 7);
        Assert.Contains(tiles, t => t.Id.X == 0);
    }

    [Fact]
    public void ElZoomDejaQuietoElPuntoPulsadoYTieneLimites()
    {
        var camera = MapCamera.At(48.8584, 2.2945, 10.0);
        var zoomed = camera.Zoomed(2.0, 100f, 50f, 1f);
        Assert.Equal(11.0, zoomed.Zoom, 1e-9);
        Assert.Equal(camera.X + 100 / camera.WorldPixels(1f), zoomed.X + 100 / zoomed.WorldPixels(1f), 1e-12);
        Assert.Equal(MaxZoom, camera.Zoomed(1e9, 0f, 0f, 1f).Zoom);
        Assert.Equal(MinZoom, camera.Zoomed(1e-9, 0f, 0f, 1f).Zoom);
    }

    [Fact]
    public void MetrosPorPixel() => Assert.Equal(156_543.03, MetersPerPixel(0.0, 0.0, 1f), 0.1);

    [Fact]
    public void TextoDeDistancia()
    {
        var culture = CultureInfo.GetCultureInfo("en-US");
        Assert.Equal("120 m", DistanceText(123.0, culture));
        Assert.Equal("2.3 km", DistanceText(2_300.0, culture));
    }
}
