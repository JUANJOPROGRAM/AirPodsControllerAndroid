using System.Globalization;

namespace ControlAirPods.Core.Location;

public readonly record struct TileId(int Z, int X, int Y);

/// <summary>Tesela y dónde se dibuja, en píxeles desde la esquina superior izquierda.</summary>
public sealed record PlacedTile(TileId Id, double Left, double Top, double Size);

/// <summary>Lo que se ve: centro (0..1) y zoom continuo. scale es la densidad de la pantalla.</summary>
public sealed record MapCamera(double X, double Y, double Zoom)
{
    /// <summary>Píxeles que ocupa el mundo entero.</summary>
    public double WorldPixels(float scale) => MapProjection.TileSize * scale * Math.Pow(2.0, Zoom);

    public MapCamera Panned(float dxPx, float dyPx, float scale)
    {
        double world = WorldPixels(scale);
        return this with { X = MapProjection.Mod(X - dxPx / world, 1.0), Y = Math.Clamp(Y - dyPx / world, 0.0, 1.0) };
    }

    /// <summary>Cambia el zoom dejando quieto el punto que está a esa distancia del centro.</summary>
    public MapCamera Zoomed(double factor, float fromCenterX, float fromCenterY, float scale)
    {
        double next = Math.Clamp(Zoom + Math.Log(factor) / Math.Log(2.0), MapProjection.MinZoom, MapProjection.MaxZoom);
        double before = WorldPixels(scale);
        double after = (this with { Zoom = next }).WorldPixels(scale);
        return new MapCamera(
            MapProjection.Mod(X + fromCenterX / before - fromCenterX / after, 1.0),
            Math.Clamp(Y + fromCenterY / before - fromCenterY / after, 0.0, 1.0),
            next);
    }

    public static MapCamera At(double lat, double lon, double zoom = 16.0) =>
        new(MapProjection.Mod(MapProjection.LonToWorld(lon), 1.0), MapProjection.LatToWorld(lat), zoom);

    // Sin coordenadas, por si acaba en un registro.
    public override string ToString() => $"MapCamera(zoom={Zoom})";
}

/// <summary>Cuentas de Mercator web. El mundo va de 0 a 1 en cada eje.</summary>
public static class MapProjection
{
    public const int TileSize = 256;
    public const double MinZoom = 3.0;
    public const double MaxZoom = 19.0;
    private const double MaxLat = 85.05112878;

    public static double LonToWorld(double lon) => (lon + 180.0) / 360.0;

    public static double LatToWorld(double lat)
    {
        double radians = double.DegreesToRadians(Math.Clamp(lat, -MaxLat, MaxLat));
        return (1.0 - Math.Log(Math.Tan(radians) + 1.0 / Math.Cos(radians)) / Math.PI) / 2.0;
    }

    public static double WorldToLon(double x) => x * 360.0 - 180.0;

    public static double WorldToLat(double y) =>
        double.RadiansToDegrees(Math.Atan(Math.Sinh(Math.PI * (1.0 - 2.0 * y))));

    public static IReadOnlyList<PlacedTile> VisibleTiles(MapCamera camera, int width, int height, float scale)
    {
        if (width <= 0 || height <= 0) return [];
        int z = Math.Clamp((int)Math.Floor(camera.Zoom + 0.5), (int)MinZoom, (int)MaxZoom);
        int count = 1 << z;
        double world = camera.WorldPixels(scale);
        double size = world / count;
        double originX = camera.X * world - width / 2.0;
        double originY = camera.Y * world - height / 2.0;
        int firstX = (int)Math.Floor(originX / size);
        int lastX = (int)Math.Floor((originX + width) / size);
        int firstY = Math.Max((int)Math.Floor(originY / size), 0);
        int lastY = Math.Min((int)Math.Floor((originY + height) / size), count - 1);
        var tiles = new List<PlacedTile>();
        for (int y = firstY; y <= lastY; y++)
        {
            for (int x = firstX; x <= lastX; x++)
            {
                // El mundo se repite en horizontal.
                var id = new TileId(z, ((x % count) + count) % count, y);
                tiles.Add(new PlacedTile(id, x * size - originX, y * size - originY, size));
            }
        }
        return tiles;
    }

    /// <summary>Metros que mide un píxel de pantalla a esa latitud.</summary>
    public static double MetersPerPixel(double lat, double zoom, float scale) =>
        40_075_016.686 * Math.Cos(double.DegreesToRadians(lat)) / (TileSize * scale * Math.Pow(2.0, zoom));

    /// <summary>«120 m» o «2,3 km».</summary>
    public static string DistanceText(double meters, CultureInfo? culture = null) =>
        meters < 995
            ? $"{(int)Math.Floor(meters / 10 + 0.5) * 10} m"
            : string.Create(culture ?? CultureInfo.CurrentCulture, $"{meters / 1000:0.0} km");

    internal static double Mod(double value, double modulus)
    {
        double rest = value % modulus;
        return rest < 0 ? rest + modulus : rest;
    }
}
