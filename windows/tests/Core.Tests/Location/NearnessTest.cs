using ControlAirPods.Core.Location;

namespace ControlAirPods.Core.Tests.Location;

public class NearnessTest
{
    [Fact]
    public void ClasificaPorLaSenal()
    {
        Assert.Equal(Nearness.VeryNear, new NearnessMeter().Offer(-40, 0));
        Assert.Equal(Nearness.Near, new NearnessMeter().Offer(-65, 0));
        Assert.Equal(Nearness.Far, new NearnessMeter().Offer(-90, 0));
    }

    [Fact]
    public void LaHistéresisEvitaSaltos()
    {
        var meter = new NearnessMeter();
        meter.Offer(-57, 0);
        // Oscila alrededor del límite de «muy cerca» sin cambiar.
        for (int i = 0; i < 10; i++) Assert.Equal(Nearness.Near, meter.Offer(i % 2 == 0 ? -53 : -57, i * 100L));
        for (int i = 0; i < 10; i++) meter.Offer(-45, 2_000 + i * 100L);
        Assert.Equal(Nearness.VeryNear, meter.Current(3_000));
        Assert.Equal(Nearness.VeryNear, meter.Offer(-58, 3_100));
    }

    [Fact]
    public void SinAnunciosNoHaySenal()
    {
        var meter = new NearnessMeter();
        Assert.Equal(Nearness.NoSignal, meter.Current(0));
        meter.Offer(-50, 1_000);
        Assert.Equal(Nearness.VeryNear, meter.Current(8_000));
        Assert.Equal(Nearness.NoSignal, meter.Current(10_000));
        Assert.Equal(0f, meter.Strength);
    }
}
