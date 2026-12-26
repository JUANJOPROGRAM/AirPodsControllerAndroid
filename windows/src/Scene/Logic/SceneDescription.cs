using ControlAirPods.Core.Model;

namespace ControlAirPods.Scene;

/// <summary>Texto accesible de lo que se ve: un dato desconocido no lo cambia. Textos de strings_scene.xml.</summary>
internal sealed class SceneDescription
{
    private PodSlot _left = PodSlot.Unknown;
    private PodSlot _right = PodSlot.Unknown;
    private bool _open;

    public string Describe(PodPlacement placement)
    {
        if (placement.Left != PodSlot.Unknown) _left = placement.Left;
        if (placement.Right != PodSlot.Unknown) _right = placement.Right;
        if (placement.Open is { } open) _open = open;
        if (!_open) return "Estuche de los audífonos cerrado";
        return (_left, _right) switch
        {
            (PodSlot.Out, PodSlot.Out) => "Los dos audífonos están fuera del estuche",
            (PodSlot.Out, _) => "Audífono izquierdo fuera del estuche",
            (_, PodSlot.Out) => "Audífono derecho fuera del estuche",
            (PodSlot.InCase, PodSlot.InCase) => "Los dos audífonos están en el estuche",
            _ => "Estuche de los audífonos abierto",
        };
    }
}
