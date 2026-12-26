namespace ControlAirPods.Core.Location;

public enum Nearness { NoSignal, Far, Near, VeryNear }

/// <summary>
/// Suaviza la señal y la convierte en cercanía. Con histéresis para que el texto no salte
/// entre dos niveles. Es orientativo: la señal no mide metros. No es seguro entre hilos.
/// </summary>
public sealed class NearnessMeter(long lostMs = 8_000, float hysteresisDb = 4f)
{
    private const float VeryNearDbm = -55f;
    private const float NearDbm = -72f;

    private float _smoothed;
    private long? _lastAt;
    private Nearness _level = Nearness.NoSignal;

    /// <summary>Señal suavizada de 0 (muy débil) a 1 (pegado), para la animación.</summary>
    public float Strength { get; private set; }

    public Nearness Offer(int rssi, long nowMs)
    {
        if (Current(nowMs) == Nearness.NoSignal)
        {
            _smoothed = rssi;
            _level = Classify(_smoothed, 0f);
        }
        else
        {
            _smoothed += (rssi - _smoothed) * 0.3f;
            _level = Classify(_smoothed, hysteresisDb);
        }
        _lastAt = nowMs;
        Strength = Math.Clamp((_smoothed + 100f) / 60f, 0f, 1f);
        return _level;
    }

    /// <summary>Nivel en nowMs: sin anuncios durante un rato, no hay señal.</summary>
    public Nearness Current(long nowMs)
    {
        if (_lastAt is not { } last || nowMs - last > lostMs)
        {
            _level = Nearness.NoSignal;
            Strength = 0f;
            _lastAt = null;
        }
        return _level;
    }

    // Para cambiar de nivel hay que pasar el límite por «margin».
    private Nearness Classify(float rssi, float margin)
    {
        float veryNear = _level == Nearness.VeryNear ? VeryNearDbm - margin : VeryNearDbm + margin;
        float near = _level >= Nearness.Near ? NearDbm - margin : NearDbm + margin;
        return rssi >= veryNear ? Nearness.VeryNear : rssi >= near ? Nearness.Near : Nearness.Far;
    }
}
