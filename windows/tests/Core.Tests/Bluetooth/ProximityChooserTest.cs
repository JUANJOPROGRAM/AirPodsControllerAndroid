using ControlAirPods.Core.Bluetooth;

namespace ControlAirPods.Core.Tests.Bluetooth;

public class ProximityChooserTest
{
    private readonly ProximityChooser _chooser = new();

    [Fact]
    public void PicksTheStrongestAfterWaiting()
    {
        Assert.False(_chooser.Offer("vecino", -65, 0));
        Assert.False(_chooser.Offer("mio", -45, 500));
        Assert.False(_chooser.Offer("vecino", -65, 4_500));
        Assert.True(_chooser.Offer("mio", -45, 4_600));
    }

    [Fact]
    public void WeakSignalsAreIgnored()
    {
        Assert.False(_chooser.Offer("lejos", -80, 0));
        Assert.False(_chooser.Offer("lejos", -80, 10_000));
    }

    [Fact]
    public void SwitchesOnlyWhenClearlyStrongerForAWhile()
    {
        _chooser.Offer("a", -60, 0);
        Assert.True(_chooser.Offer("a", -60, 4_000));
        // Apenas más fuerte: nunca cambia.
        for (long t = 5_000; t <= 20_000; t += 1_000)
        {
            Assert.False(_chooser.Offer("b", -56, t));
            Assert.True(_chooser.Offer("a", -60, t));
        }
        // Claramente más fuerte: cambia al cabo de unos segundos.
        Assert.False(_chooser.Offer("c", -40, 21_000));
        Assert.True(_chooser.Offer("a", -60, 22_000));
        Assert.False(_chooser.Offer("c", -40, 23_000));
        Assert.True(_chooser.Offer("c", -40, 26_000));
        Assert.False(_chooser.Offer("a", -60, 26_100));
    }

    [Fact]
    public void ReplacesTheOneThatDisappears()
    {
        _chooser.Offer("a", -50, 0);
        Assert.True(_chooser.Offer("a", -50, 4_000));
        Assert.False(_chooser.Offer("b", -60, 5_000));
        Assert.False(_chooser.Offer("b", -60, 15_000));
        Assert.True(_chooser.Offer("b", -60, 20_000));
    }
}
