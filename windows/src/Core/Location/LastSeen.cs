using System.Text.Json;

namespace ControlAirPods.Core.Location;

// Modelo y reglas de guardado. Nunca escribir estas posiciones en un registro.

public enum SeenEvent { Connected, Disconnected, InUse }

/// <summary>Dónde estaba ESTE PC mientras estaba conectado a los audífonos.</summary>
public sealed record LastSeen(double Lat, double Lon, float AccuracyM, long TimeMs, SeenEvent Event)
{
    // Sin coordenadas, por si acaba en un registro.
    public override string ToString() => $"LastSeen({Event})";
}

/// <summary>Solo se conserva la última: guardar por dónde se ha ido no aporta nada aquí.</summary>
public static class SeenHistory
{
    public const int Max = 1;
    public const double MergeMeters = 60.0;
    public const float PoorAccuracyM = 200f;
    public const long RecentMs = 10 * 60_000L;

    /// <summary>Distancia en metros (fórmula del semiverseno).</summary>
    public static double DistanceMeters(double lat1, double lon1, double lat2, double lon2)
    {
        double dLat = double.DegreesToRadians(lat2 - lat1);
        double dLon = double.DegreesToRadians(lon2 - lon1);
        double a = Math.Sin(dLat / 2) * Math.Sin(dLat / 2) +
            Math.Cos(double.DegreesToRadians(lat1)) * Math.Cos(double.DegreesToRadians(lat2)) *
            Math.Sin(dLon / 2) * Math.Sin(dLon / 2);
        return 2 * 6_371_000.0 * Math.Asin(Math.Min(1.0, Math.Sqrt(a)));
    }

    /// <summary>Añade added a history (la más reciente primero) aplicando las reglas.</summary>
    public static IReadOnlyList<LastSeen> Add(IReadOnlyList<LastSeen> history, LastSeen added)
    {
        if (!(added.Lat is >= -90 and <= 90) || !(added.Lon is >= -180 and <= 180)) return history;
        if (history.Count == 0) return [added];
        var last = history[0];
        // Un aviso más antiguo que lo guardado llegó tarde.
        if (added.TimeMs < last.TimeMs) return history;
        // Una posición mala no sustituye a una reciente mejor.
        if (added.AccuracyM > PoorAccuracyM && last.AccuracyM < added.AccuracyM &&
            added.TimeMs - last.TimeMs < RecentMs)
        {
            return history;
        }
        if (DistanceMeters(last.Lat, last.Lon, added.Lat, added.Lon) < MergeMeters)
        {
            // Mismo sitio: hora nueva y la posición más precisa de las dos.
            var merged = last.AccuracyM < added.AccuracyM
                ? added with { Lat = last.Lat, Lon = last.Lon, AccuracyM = last.AccuracyM }
                : added;
            return [merged, .. history.Skip(1)];
        }
        return new[] { added }.Concat(history).Take(Max).ToList();
    }

    /// <summary>Un objeto JSON por línea: con una sola posición, el archivo es un JSON válido.</summary>
    public static string Encode(IReadOnlyList<LastSeen> history) =>
        string.Join("\n", history.Select(seen => JsonSerializer.Serialize(seen)));

    /// <summary>Las líneas dañadas se ignoran.</summary>
    public static IReadOnlyList<LastSeen> Decode(string text)
    {
        var history = new List<LastSeen>();
        foreach (string line in text.Split('\n', StringSplitOptions.RemoveEmptyEntries))
        {
            try
            {
                if (JsonSerializer.Deserialize<LastSeen>(line) is { TimeMs: > 0 } seen &&
                    seen.TimeMs <= DateTimeOffset.MaxValue.ToUnixTimeMilliseconds() &&
                    seen.Lat is >= -90 and <= 90 && seen.Lon is >= -180 and <= 180)
                {
                    history.Add(seen);
                }
            }
            catch (JsonException)
            {
                // Línea dañada.
            }
        }
        return history;
    }
}

/// <summary>Cuánto hace de algo, sin texto: la pantalla pone las palabras.</summary>
public abstract record Age
{
    private Age() { }

    public sealed record Now : Age;
    public sealed record Minutes(int Value) : Age;
    public sealed record Hours(int Value) : Age;
    public sealed record Days(int Value) : Age;

    public static Age Of(long thenMs, long nowMs)
    {
        long minutes = Math.Max(nowMs - thenMs, 0) / 60_000;
        return minutes < 1 ? new Now()
            : minutes < 60 ? new Minutes((int)minutes)
            : minutes < 24 * 60 ? new Hours((int)(minutes / 60))
            : new Days((int)(minutes / (24 * 60)));
    }
}
