namespace ControlAirPods.Scene;

/// <summary>
/// Muelle amortiguado al estilo iOS: <c>response</c> es el periodo en segundos y <c>damping</c> la fracción
/// de amortiguamiento. Cambiar <see cref="Target"/> a media animación conserva posición y velocidad.
/// </summary>
internal sealed class Spring(float value, float response, float damping)
{
    private const float MaxStep = 1f / 240f;
    private const float Rest = 0.0005f;

    public float Value { get; private set; } = value;
    public float Target { get; set; } = value;
    public float Velocity { get; private set; }
    public bool AtRest => Value == Target && Velocity == 0f;

    public void Step(float dt)
    {
        if (dt <= 0f) return;
        var omega = MathF.Tau / response;
        // Subpasos cortos: estable aunque se pierdan fotogramas.
        var steps = Math.Max((int)MathF.Ceiling(dt / MaxStep), 1);
        var h = dt / steps;
        for (var i = 0; i < steps; i++)
        {
            Velocity += (omega * omega * (Target - Value) - 2f * damping * omega * Velocity) * h;
            Value += Velocity * h;
        }
        if (MathF.Abs(Target - Value) < Rest && MathF.Abs(Velocity) < Rest * 10f) Snap();
    }

    public void Snap() => Snap(Target);

    public void Snap(float to)
    {
        Target = to;
        Value = to;
        Velocity = 0f;
    }
}
