namespace ControlAirPods.Core.Model;

public enum Side { Left, Right }
public enum ChargeStatus { Unknown, Charging, Discharging, Disconnected }
public enum EarPosition { InEar, OutOfEar, InCase, Unknown }

/// <summary>Batería de una pieza. Level es null si el valor recibido no tiene sentido.</summary>
public sealed record BudBattery(int? Level, ChargeStatus Status);

public sealed record BatteryState(BudBattery? Left = null, BudBattery? Right = null, BudBattery? Case = null, Side? Primary = null)
{
    /// <summary>Un anuncio puede traer solo algunas piezas: se conserva lo anterior.</summary>
    public BatteryState MergedWith(BatteryState newer) =>
        new(newer.Left ?? Left, newer.Right ?? Right, newer.Case ?? Case, newer.Primary ?? Primary);
}

public sealed record SidePositions(EarPosition Left, EarPosition Right);
public sealed record ProximityReading(BatteryState Battery, SidePositions Positions);

public enum PodSlot { InCase, Out, Unknown }

/// <summary>Dónde dibujar cada audífono. Unknown y Open null conservan lo que se veía.</summary>
public sealed record PodPlacement(PodSlot Left = PodSlot.Unknown, PodSlot Right = PodSlot.Unknown, bool? Open = true);
