using ControlAirPods.Core.Bluetooth;
using ControlAirPods.Core.Model;

namespace ControlAirPods.Core.Tests.Bluetooth;

// Cabeceras sin cifrar de capturas publicadas; la parte cifrada se rellena con ceros.
public class ProximityParserTest
{
    private static byte[] Hex(string text) => Convert.FromHexString(text.Replace(" ", ""));

    private static byte[] Advert(string status, string pods, string flagsAndCase) =>
        Hex($"07 19 01 0E 20 {status} {pods} {flagsAndCase} 31 00 00" + string.Concat(Enumerable.Repeat(" 00", 16)));

    private static ProximityReading Parse(string status, string pods, string flagsAndCase) =>
        ProximityParser.Parse(Advert(status, pods, flagsAndCase))!;

    [Fact]
    public void LeftPrimaryUsesLowNibbleForLeft()
    {
        var reading = Parse("2B", "89", "54");
        Assert.Equal(90, reading.Battery.Left?.Level);
        Assert.Equal(80, reading.Battery.Right?.Level);
        Assert.Equal(40, reading.Battery.Case?.Level);
        Assert.Equal(Side.Left, reading.Battery.Primary);
        Assert.Equal(new SidePositions(EarPosition.InEar, EarPosition.InEar), reading.Positions);
    }

    [Fact]
    public void RightPrimarySwapsSides()
    {
        var reading = Parse("0B", "98", "94");
        Assert.Equal(90, reading.Battery.Left?.Level);
        Assert.Equal(80, reading.Battery.Right?.Level);
        Assert.Equal(Side.Right, reading.Battery.Primary);
    }

    [Fact]
    public void EarBitsFollowThePrimary()
    {
        Assert.Equal(new SidePositions(EarPosition.InEar, EarPosition.OutOfEar), Parse("22", "AA", "B5").Positions);
        Assert.Equal(new SidePositions(EarPosition.InEar, EarPosition.OutOfEar), Parse("09", "AA", "B5").Positions);
    }

    [Fact]
    public void SenderInCase()
    {
        // Principal derecho dentro del estuche y cargando.
        var right = Parse("51", "89", "94");
        Assert.Equal(EarPosition.InCase, right.Positions.Right);
        Assert.Equal(EarPosition.OutOfEar, right.Positions.Left);
        Assert.Equal(ChargeStatus.Charging, right.Battery.Right?.Status);
        Assert.Equal(ChargeStatus.Discharging, right.Battery.Left?.Status);
        // Principal izquierdo dentro.
        var left = Parse("71", "98", "94");
        Assert.Equal(EarPosition.InCase, left.Positions.Left);
        Assert.Equal(ChargeStatus.Charging, left.Battery.Left?.Status);
        Assert.Equal(ChargeStatus.Discharging, left.Battery.Right?.Status);
    }

    [Fact]
    public void OtherPodInCase()
    {
        var reading = Parse("31", "98", "A4");
        Assert.Equal(EarPosition.InCase, reading.Positions.Right);
        Assert.Equal(EarPosition.OutOfEar, reading.Positions.Left);
        Assert.Equal(ChargeStatus.Charging, reading.Battery.Right?.Status);
    }

    [Fact]
    public void BothInCaseAndCaseCharging()
    {
        var reading = Parse("75", "A9", "F4");
        Assert.Equal(new SidePositions(EarPosition.InCase, EarPosition.InCase), reading.Positions);
        Assert.Equal(ChargeStatus.Charging, reading.Battery.Case?.Status);
    }

    [Fact]
    public void UnknownLevels()
    {
        var reading = Parse("00", "F8", "8F");
        Assert.Null(reading.Battery.Left);
        Assert.Equal(80, reading.Battery.Right?.Level);
        Assert.Null(reading.Battery.Case);
        Assert.Equal(new SidePositions(EarPosition.Unknown, EarPosition.OutOfEar), reading.Positions);
    }

    [Fact]
    public void InvalidDataIsIgnored()
    {
        Assert.Null(ProximityParser.Parse([]));
        Assert.Null(ProximityParser.Parse(Hex("07 19 01 0E 20 2B")));
        Assert.Null(ProximityParser.Parse(Hex("10 05 01 0E 20 2B 89 54 31 00 00")));
        Assert.Null(ProximityParser.Parse(Hex("07 19 07 0E 20 2B 89 54 31 00 00")));
        var full = Advert("2B", "89", "54");
        for (int size = 0; size <= full.Length; size++) ProximityParser.Parse(full.AsSpan(0, size));
    }

    /// <summary>Lecturas reales de la copia: los dos dentro, sale cada uno por separado, salen los dos.</summary>
    [Fact]
    public void LaCopiaSeSitúaPorLaCarga()
    {
        static ProximityReading Read(byte status, byte levels, byte flags)
        {
            var data = new byte[27];
            byte[] head = [0x07, 0x19, 0x01, 0x27, 0x20, status, levels, flags, 0x34, 0x00, 0x04];
            head.CopyTo(data, 0);
            return ProximityParser.Parse(data)!;
        }
        const EarPosition inside = EarPosition.InCase;
        const EarPosition outside = EarPosition.OutOfEar;

        var both = Read(0x75, 0x9A, 0x33);
        Assert.Equal(new SidePositions(inside, inside), both.Positions);
        Assert.Equal(90, both.Battery.Left?.Level);
        Assert.Equal(100, both.Battery.Right?.Level);
        Assert.Equal(30, both.Battery.Case?.Level);

        // Fuera el derecho y, después, fuera el izquierdo.
        Assert.Equal(new SidePositions(inside, outside), Read(0x75, 0x9A, 0x11).Positions);
        Assert.Equal(new SidePositions(outside, inside), Read(0x75, 0x9A, 0x21).Positions);

        var none = Read(0x71, 0x9A, 0x0C);
        Assert.Equal(new SidePositions(outside, outside), none.Positions);
        Assert.Null(none.Battery.Case);
    }
}
