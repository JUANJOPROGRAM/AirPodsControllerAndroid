using System.Text.RegularExpressions;

namespace ControlAirPods.Core.Audio;

/// <summary>Cálculo del límite de volumen.</summary>
internal static class VolumeLimit
{
    public const int MinPercent = 30;
    public const int MaxPercent = 95;
    public const int StepPercent = 5;

    public static int SanitizePercent(int percent)
    {
        int inRange = Math.Clamp(percent, MinPercent, MaxPercent);
        return MinPercent + (inRange - MinPercent + StepPercent / 2) / StepPercent * StepPercent;
    }

    /// <summary>Se redondea hacia abajo y nunca es menor que 1.</summary>
    public static int MaxIndex(int max, int percent) => Math.Max(max * SanitizePercent(percent) / 100, 1);

    /// <summary>Nivel al que hay que bajar, o null si no hay que tocar nada. Nunca sube.</summary>
    public static int? Target(bool enabled, int current, int max, int percent)
    {
        if (!enabled) return null;
        int limit = MaxIndex(max, percent);
        return current > limit ? limit : null;
    }
}

/// <summary>Decide cuándo avisar de que el volumen está muy alto.</summary>
internal sealed class LoudVolumeMonitor
{
    public sealed record Check(bool Alert = false, long? WaitMs = null);

    public const int LoudPercent = 85;
    public const int LoweredPercent = 70;
    public const long SustainMs = 5_000;
    public const long RepeatMs = 10 * 60_000;

    private long? _loudSince;
    private long? _lastAlert;
    // Tras un aviso no hay otro hasta que el volumen baje del umbral.
    private bool _armed = true;

    public Check Update(long nowMs, int current, int max, bool musicActive)
    {
        if (!IsLoud(current, max))
        {
            _loudSince = null;
            _armed = true;
            return new Check();
        }
        if (!musicActive)
        {
            _loudSince = null;
            return new Check();
        }
        if (!_armed) return new Check();
        long since = _loudSince ??= nowMs;
        long due = Math.Max(since + SustainMs, _lastAlert is long last ? last + RepeatMs : 0);
        if (nowMs < due) return new Check(WaitMs: due - nowMs);
        _armed = false;
        _loudSince = null;
        _lastAlert = nowMs;
        return new Check(Alert: true);
    }

    public static bool IsLoud(int current, int max) => max > 0 && current * 100 >= max * LoudPercent;

    public static int? LoweredIndex(int current, int max)
    {
        int lowered = Math.Max(max * LoweredPercent / 100, 1);
        return current > lowered ? lowered : null;
    }
}

/// <summary>«Volumen al conectar»: una sola vez por conexión.</summary>
internal sealed class ConnectVolume
{
    private bool _done;

    public bool ShouldApply(bool headphonesOutput)
    {
        if (!headphonesOutput || _done) return false;
        _done = true;
        return true;
    }

    public void Reset() => _done = false;

    /// <summary>Nivel que hay que poner, sin pasar del límite, o null si está apagado.</summary>
    public static int? Index(Preferences prefs, int max)
    {
        if (!prefs.StartVolumeEnabled || max <= 0) return null;
        int wanted = (int)Math.Round(max * Math.Clamp(prefs.StartVolume, 0, 100) / 100.0, MidpointRounding.AwayFromZero);
        return prefs.LimitVolume ? Math.Min(wanted, VolumeLimit.MaxIndex(max, prefs.MaxVolume)) : wanted;
    }
}

/// <summary>
/// Niveles por lado. Windows muestra como volumen general el del canal más alto, así que el volumen
/// «de la app» es el general dividido entre el nivel del lado más alto.
/// </summary>
internal static class EarLevels
{
    private const float Tolerance = 0.005f;

    public static (float Left, float Right) Channels(float volume, int left, int right) =>
        (volume * Math.Clamp(left, 0, 100) / 100f, volume * Math.Clamp(right, 0, 100) / 100f);

    /// <summary>Volumen que corresponde al general que se lee; previous si ya cuadra o no se puede saber.</summary>
    public static float Volume(float master, int left, int right, float previous)
    {
        float top = Math.Clamp(Math.Max(left, right), 0, 100) / 100f;
        if (top <= 0 || Math.Abs(master - previous * top) <= Tolerance) return previous;
        return Math.Min(master / top, 1f);
    }
}

/// <summary>El pitido de búsqueda, igual que en Android.</summary>
internal static class RingTone
{
    public const int Seconds = 30;
    private const double StartLevel = 0.008;
    private const double PeakLevel = 0.35;

    public static double Level(double seconds) =>
        StartLevel * Math.Pow(PeakLevel / StartLevel, Math.Min(Math.Max(seconds, 0), 10) / 10);

    /// <summary>Grupos de tres pitidos cortos cada 1,2 s, sin chasquidos.</summary>
    public static double Sample(long index, int sampleRate)
    {
        double time = (double)index / sampleRate;
        double inCycle = time % 1.2;
        int beep = (int)(inCycle / 0.2);
        double inBeep = inCycle - beep * 0.2;
        if (beep > 2 || inBeep > 0.12) return 0;
        double fade = Math.Min(1, Math.Min(inBeep, 0.12 - inBeep) / 0.012);
        double frequency = beep == 1 ? 2093 : 2637;
        return Math.Sin(2 * Math.PI * frequency * time) * fade * Level(time);
    }
}

/// <summary>Una salida de audio, con los textos de sus propiedades.</summary>
internal sealed record OutputInfo(string Id, string Name, int Channels, IReadOnlyList<string> Properties);

/// <summary>Elige cuál de las salidas es la de los audífonos.</summary>
internal static partial class OutputMatch
{
    [GeneratedRegex("(?<![0-9a-f])(?:(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}|[0-9a-f]{12})(?![0-9a-f])", RegexOptions.IgnoreCase)]
    private static partial Regex Address();

    /// <summary>La dirección de los audífonos dentro de su identificador; en él, la del equipo va primero.</summary>
    public static string? AddressIn(string deviceId) =>
        Address().Matches(deviceId) is { Count: > 0 } found
            ? found[^1].Value.Replace(":", "").Replace("-", "")
            : null;

    public static string? Choose(IEnumerable<OutputInfo> outputs, string deviceId, string deviceName)
    {
        // Solo salidas Bluetooth: un altavoz con un nombre parecido no se toca nunca.
        var bluetooth = outputs.Where(o => Has(o, "BTH")).ToList();
        string? address = AddressIn(deviceId);
        var found = address is null ? [] : bluetooth.Where(o => Has(o, address)).ToList();
        if (found.Count == 0 && !string.IsNullOrWhiteSpace(deviceName))
        {
            found = bluetooth.Where(o => o.Name.Contains(deviceName, StringComparison.OrdinalIgnoreCase)).ToList();
        }
        return found
            .OrderBy(o => Has(o, "BTHHFENUM"))
            .ThenByDescending(o => o.Channels >= 2)
            .FirstOrDefault()?.Id;

        static bool Has(OutputInfo o, string text) => o.Properties.Any(p => p.Contains(text, StringComparison.OrdinalIgnoreCase));
    }
}
