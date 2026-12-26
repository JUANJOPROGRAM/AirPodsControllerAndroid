using ControlAirPods.Core.Model;

namespace ControlAirPods.Core.Bluetooth;

/// <summary>
/// Anuncio BLE de proximidad (datos de fabricante 0x004C): tipo, longitud y 25 bytes, de los
/// que solo se usan los primeros, sin cifrar. Nunca lanza excepciones.
/// </summary>
public static class ProximityParser
{
    public const ushort AppleCompanyId = 0x004C;
    public const int Type = 0x07;
    public const int Length = 0x19;
    private const int Prefix = 0x01;

    // Posiciones dentro de los datos de fabricante.
    private const int Model = 3;
    private const int Status = 5;
    private const int PodsBattery = 6;
    private const int FlagsAndCase = 7;

    // Modelo que anuncia la copia con la que se ha medido (el mismo que los AirPods Pro 3).
    private const int CloneModelLow = 0x27;
    private const int CloneModelHigh = 0x20;

    /// <summary>Bytes sin cifrar tras tipo y longitud.</summary>
    public const int PublicBytes = 9;

    // Bits del byte de estado.
    private const int BothInCase = 0x04;
    private const int SecondaryInEarBit = 0x08;
    private const int PrimaryInEarBit = 0x02;
    private const int OneInCase = 0x10;
    private const int LeftIsPrimary = 0x20;
    private const int SenderInCase = 0x40;

    /// <summary>null si no es un anuncio de estado válido.</summary>
    public static ProximityReading? Parse(ReadOnlySpan<byte> data)
    {
        if (data.Length < 2 + PublicBytes) return null;
        if (data[0] != Type || data[1] != Length || data[2] != Prefix) return null;

        if (data[Model] == CloneModelLow && data[Model + 1] == CloneModelHigh) return ParseClone(data);

        int status = data[Status];
        bool leftPrimary = Has(status, LeftIsPrimary);
        bool senderInCase = Has(status, SenderInCase);
        bool bothInCase = Has(status, BothInCase);

        // El que emite es el principal; sus datos van en la mitad baja.
        int levels = data[PodsBattery];
        int flags = data[FlagsAndCase] >> 4;
        int? primaryLevel = Level(levels & 0x0F);
        int? secondaryLevel = Level(levels >> 4);
        bool primaryCharging = Has(flags, 0x01);
        bool secondaryCharging = Has(flags, 0x02);

        bool primaryInCase = bothInCase || senderInCase;
        bool secondaryInCase = bothInCase || (Has(status, OneInCase) && !senderInCase);

        // Los bits de oreja se intercambian según el principal y si el emisor está en el estuche.
        bool swapped = !leftPrimary ^ senderInCase;
        bool leftInEar = Has(status, swapped ? SecondaryInEarBit : PrimaryInEarBit);
        bool rightInEar = Has(status, swapped ? PrimaryInEarBit : SecondaryInEarBit);

        int? leftLevel = leftPrimary ? primaryLevel : secondaryLevel;
        int? rightLevel = leftPrimary ? secondaryLevel : primaryLevel;
        bool leftCharging = leftPrimary ? primaryCharging : secondaryCharging;
        bool rightCharging = leftPrimary ? secondaryCharging : primaryCharging;

        return new ProximityReading(
            new BatteryState(
                Left: Battery(leftLevel, leftCharging),
                Right: Battery(rightLevel, rightCharging),
                Case: Battery(Level(data[FlagsAndCase] & 0x0F), Has(flags, 0x04)),
                Primary: leftPrimary ? Side.Left : Side.Right),
            new SidePositions(
                Position(leftPrimary ? primaryInCase : secondaryInCase, leftInEar, leftLevel),
                Position(leftPrimary ? secondaryInCase : primaryInCase, rightInEar, rightLevel)));
    }

    /// <summary>
    /// Medido en una copia real: el byte de estado casi no cambia (sigue diciendo «los dos en el
    /// estuche» al sacar uno), así que la posición sale de la carga. Ojo: el nivel del izquierdo va
    /// en la mitad alta, pero su carga en el bit bajo. Comprobado sacando cada uno por separado. El
    /// nivel del estuche desaparece cuando no queda ninguno dentro.
    /// </summary>
    private static ProximityReading ParseClone(ReadOnlySpan<byte> data)
    {
        int levels = data[PodsBattery];
        int flags = data[FlagsAndCase] >> 4;
        int? leftLevel = Level(levels >> 4);
        int? rightLevel = Level(levels & 0x0F);
        bool leftCharging = Has(flags, 0x01);
        bool rightCharging = Has(flags, 0x02);
        int? caseLevel = Level(data[FlagsAndCase] & 0x0F);
        // Con el estuche a la vista y ninguno cargando no se sabe: pueden estar dentro y llenos.
        bool unclear = !leftCharging && !rightCharging && caseLevel != null;

        EarPosition SideOf(bool charging) =>
            charging ? EarPosition.InCase : unclear ? EarPosition.Unknown : EarPosition.OutOfEar;

        return new ProximityReading(
            new BatteryState(
                Left: Battery(leftLevel, leftCharging),
                Right: Battery(rightLevel, rightCharging),
                Case: Battery(caseLevel, Has(flags, 0x04))),
            new SidePositions(SideOf(leftCharging), SideOf(rightCharging)));
    }

    /// <summary>Décimas: 0 a 10. El resto (15) es desconocido.</summary>
    private static int? Level(int nibble) => nibble <= 10 ? nibble * 10 : null;

    private static BudBattery? Battery(int? level, bool charging) =>
        level is null ? null : new BudBattery(level, charging ? ChargeStatus.Charging : ChargeStatus.Discharging);

    private static EarPosition Position(bool inCase, bool inEar, int? level) =>
        inCase ? EarPosition.InCase
        : inEar ? EarPosition.InEar
        : level != null ? EarPosition.OutOfEar
        : EarPosition.Unknown;

    private static bool Has(int value, int mask) => (value & mask) != 0;
}
