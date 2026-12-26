using ControlAirPods.Core.Model;

namespace ControlAirPods.Core.Bluetooth;

public static class Placement
{
    /// <summary>
    /// Dónde dibujar cada audífono: primero la posición leída por BLE y, si no la hay, la carga.
    /// Desconectados, el estuche está cerrado con los dos dentro; mientras conecta sigue como estaba.
    /// </summary>
    public static PodPlacement From(AirPodsState state)
    {
        bool? open;
        switch (state.Connection)
        {
            case ConnectionState.Connected: open = true; break;
            case ConnectionState.Connecting: open = null; break;
            default: return new PodPlacement(PodSlot.InCase, PodSlot.InCase, false);
        }
        return new PodPlacement(
            ToSlot(state.Positions?.Left) ?? SlotOf(state.Battery.Left),
            ToSlot(state.Positions?.Right) ?? SlotOf(state.Battery.Right),
            open);
    }

    private static PodSlot? ToSlot(EarPosition? position) => position switch
    {
        EarPosition.InEar or EarPosition.OutOfEar => PodSlot.Out,
        EarPosition.InCase => PodSlot.InCase,
        _ => null,
    };

    // Sin detección de oreja: dentro del estuche se carga y fuera se descarga.
    private static PodSlot SlotOf(BudBattery? battery) => battery?.Status switch
    {
        ChargeStatus.Charging => PodSlot.InCase,
        ChargeStatus.Discharging => PodSlot.Out,
        _ => PodSlot.Unknown,
    };
}
