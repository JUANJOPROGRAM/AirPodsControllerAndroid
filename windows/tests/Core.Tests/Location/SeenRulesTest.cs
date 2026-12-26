using ControlAirPods.Core.Location;

namespace ControlAirPods.Core.Tests.Location;

public class SeenRulesTest
{
    private static LastSeen Seen(
        double lat = 48.8584, float accuracy = 20f, long time = 0, SeenEvent kind = SeenEvent.InUse) =>
        new(lat, 2.2945, accuracy, time, kind);

    [Fact]
    public void FusionaPuntosAMenosDe60Metros()
    {
        var first = Seen(accuracy: 10f);
        // 0,0003 grados de latitud son unos 33 m.
        var second = Seen(lat: 48.8587, accuracy: 30f, time: 5_000, kind: SeenEvent.Disconnected);
        var history = SeenHistory.Add([first], second);
        Assert.Single(history);
        Assert.Equal(5_000L, history[0].TimeMs);
        Assert.Equal(SeenEvent.Disconnected, history[0].Event);
        // Se queda la posición más precisa.
        Assert.Equal(48.8584, history[0].Lat, 1e-9);
    }

    [Fact]
    public void SoloConservaLaMasReciente()
    {
        IReadOnlyList<LastSeen> history = [];
        for (int i = 0; i < 25; i++) history = SeenHistory.Add(history, Seen(lat: 48.0 + i * 0.01, time: i * 1_000L));
        Assert.Single(history);
        Assert.Equal(24_000L, history[0].TimeMs);
    }

    [Fact]
    public void IgnoraUnaPosicionMalaSiHayOtraRecienteMejor()
    {
        LastSeen[] good = [Seen()];
        var bad = Seen(lat: 48.9, accuracy: 900f, time: 60_000);
        Assert.Equal(good, SeenHistory.Add(good, bad));
        // Pasado un rato ya sirve.
        var later = bad with { TimeMs = SeenHistory.RecentMs + 1 };
        Assert.Equal([later], SeenHistory.Add(good, later));
    }

    [Fact]
    public void IgnoraAvisosAtrasadosYPosicionesImposibles()
    {
        LastSeen[] history = [Seen(time: 10_000)];
        Assert.Equal(history, SeenHistory.Add(history, Seen(lat: 49.0, time: 5_000)));
        Assert.Equal(history, SeenHistory.Add(history, Seen(lat: 120.0, time: 20_000)));
    }

    [Fact]
    public void CodificaYDescodificaIgnorandoLineasDanadas()
    {
        LastSeen[] history = [Seen(time: 2), Seen(lat: -33.4, time: 1, kind: SeenEvent.Connected)];
        Assert.Equal(history, SeenHistory.Decode(SeenHistory.Encode(history) + "\nbasura;1;2"));
    }

    [Fact]
    public void ElTextoNoMuestraCoordenadas() => Assert.DoesNotContain("48", Seen().ToString());

    [Fact]
    public void DistanciaConocida() =>
        // Torre Eiffel a Notre-Dame: unos 4,1 km.
        Assert.InRange(SeenHistory.DistanceMeters(48.8584, 2.2945, 48.8530, 2.3499), 4_000.0, 4_200.0);

    [Fact]
    public void TiempoRelativo()
    {
        Assert.Equal(new Age.Now(), Age.Of(0, 59_999));
        Assert.Equal(new Age.Minutes(12), Age.Of(0, 12 * 60_000L));
        Assert.Equal(new Age.Hours(3), Age.Of(0, 3 * 3_600_000L + 5));
        Assert.Equal(new Age.Days(2), Age.Of(0, 49 * 3_600_000L));
        Assert.Equal(new Age.Now(), Age.Of(10_000, 0));
    }
}
