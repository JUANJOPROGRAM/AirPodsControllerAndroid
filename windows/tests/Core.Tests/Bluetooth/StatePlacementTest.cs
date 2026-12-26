using ControlAirPods.Core.Bluetooth;
using ControlAirPods.Core.Model;

namespace ControlAirPods.Core.Tests.Bluetooth;

// Windows no tiene canal AAP: el estado «Limitado» de Android equivale aquí a «Connected».
public class StatePlacementTest
{
    private static AirPodsState State(
        ConnectionState connection, BatteryState? battery = null, SidePositions? positions = null) =>
        new(connection, null, [], battery ?? new(), positions, null);

    private static readonly BatteryState Charging = new(Left: new BudBattery(80, ChargeStatus.Charging));

    [Fact]
    public void ConnectedWithoutDataKeepsThemInTheOpenCase() =>
        Assert.Equal(new PodPlacement(Open: true), Placement.From(State(ConnectionState.Connected)));

    [Theory]
    [InlineData(ConnectionState.Disconnected)]
    [InlineData(ConnectionState.BluetoothOff)]
    [InlineData(ConnectionState.NoDevice)]
    public void DisconnectedIsAClosedCase(ConnectionState connection) =>
        Assert.Equal(new PodPlacement(PodSlot.InCase, PodSlot.InCase, false), Placement.From(State(connection)));

    [Fact]
    public void ConnectingKeepsTheCaseAsItWas() =>
        Assert.Equal(new PodPlacement(Open: null), Placement.From(State(ConnectionState.Connecting)));

    [Fact]
    public void PositionsDecideBothSides() =>
        Assert.Equal(
            new PodPlacement(PodSlot.InCase, PodSlot.Out),
            Placement.From(State(ConnectionState.Connected, Charging,
                new SidePositions(EarPosition.InCase, EarPosition.InEar))));

    [Fact]
    public void BlePositionsWin() =>
        Assert.Equal(
            new PodPlacement(PodSlot.Out, PodSlot.InCase),
            Placement.From(State(ConnectionState.Connected, Charging,
                new SidePositions(EarPosition.InEar, EarPosition.InCase))));

    [Fact]
    public void UnknownBleSideFallsBack() =>
        Assert.Equal(
            new PodPlacement(PodSlot.InCase, PodSlot.Unknown),
            Placement.From(State(ConnectionState.Connected, Charging,
                new SidePositions(EarPosition.Unknown, EarPosition.Unknown))));
}
