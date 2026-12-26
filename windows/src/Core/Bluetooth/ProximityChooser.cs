namespace ControlAirPods.Core.Bluetooth;

/// <summary>
/// Elige el auricular propio entre los que se anuncian cerca. La dirección BLE es aleatoria,
/// así que manda la señal: la más fuerte, y solo se cambia si otra la supera con claridad un
/// rato o la elegida desaparece. No es seguro entre hilos.
/// </summary>
public sealed class ProximityChooser(
    int minRssi = -70, int marginDb = 8, long settleMs = 4_000, long switchMs = 5_000, long lostMs = 15_000)
{
    private sealed class Seen { public int Rssi; public long At; }

    // Ordenado por llegada: en un empate de señal gana el primero, como en Android.
    private readonly OrderedDictionary<string, Seen> _seen = new();
    private string? _chosen;
    private long _waitingSince;
    private string? _challenger;
    private long _challengedSince;

    /// <summary>Devuelve true si el anuncio es del auricular elegido.</summary>
    public bool Offer(string id, int rssi, long nowMs)
    {
        foreach (var key in _seen.Where(s => nowMs - s.Value.At > lostMs).Select(s => s.Key).ToList())
            _seen.Remove(key);
        if (_chosen != null && !_seen.ContainsKey(_chosen)) _chosen = null;
        if (rssi < minRssi) return false;
        if (_seen.Count == 0) _waitingSince = nowMs;
        if (_seen.TryGetValue(id, out var entry))
        {
            // Media suavizada para que un pico aislado no decida.
            entry.Rssi = (entry.Rssi + rssi) / 2;
            entry.At = nowMs;
        }
        else
        {
            _seen.Add(id, new Seen { Rssi = rssi, At = nowMs });
        }

        var best = _seen.MaxBy(s => s.Value.Rssi);
        if (_chosen is null)
        {
            _challenger = null;
            // Una breve espera para oír a todos antes de elegir.
            if (nowMs - _waitingSince < settleMs) return false;
            _chosen = best.Key;
        }
        else if (best.Key != _chosen && best.Value.Rssi >= _seen[_chosen].Rssi + marginDb)
        {
            if (_challenger != best.Key)
            {
                _challenger = best.Key;
                _challengedSince = nowMs;
            }
            else if (nowMs - _challengedSince >= switchMs)
            {
                _chosen = best.Key;
                _challenger = null;
            }
        }
        else
        {
            _challenger = null;
        }
        return id == _chosen;
    }

    public void Reset()
    {
        _seen.Clear();
        _chosen = null;
        _challenger = null;
    }
}
