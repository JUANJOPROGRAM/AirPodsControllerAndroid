using ControlAirPods.Core.Model;

namespace ControlAirPods.Scene;

internal enum SceneMesh { CaseBody, CaseLid, Bud, Shadow }

internal sealed record DrawItem(SceneMesh Mesh, float[] Model, float Alpha = 1f);

/// <summary>Todo lo que el render necesita para un fotograma.</summary>
internal sealed record SceneFrame(float[] ViewProjection, float[] Camera, float Fade, IReadOnlyList<DrawItem> Items);

/// <summary>
/// Lógica de la animación, separada del render. Se usa desde un solo hilo.
/// Unidades en milímetros; el origen del estuche es su centro.
/// </summary>
internal sealed class SceneAnimator
{
    private const float MaxFrame = 1f / 20f;
    private const float LidDelay = 0.85f;
    private const float ExitDelay = 1.55f;
    private const float FadeTime = 0.28f;
    private const float ReturnDelay = 2.2f;
    private const float SpinSpeed = MathF.Tau / 9f;
    private const float SpinHomeResponse = 0.38f;
    private const float Retreat = -12f;

    // Geometría compartida con tools/model3d/sdf.js
    private const float DockX = 16.1f;
    private const float DockY = 12.1f;
    private const float DockZ = 0.4f;
    private const float HingeY = 9.8f;
    private const float HingeZ = -10f;
    private const float PivotX = 1.5f;
    private const float PivotY = -8.5f;

    private const float LidAngle = 1.95f;
    private const float Rise = 26f;
    private const float ArcDepth = 27f;
    private const float CaseSway = 0.12f;
    private const float CaseDrop = -7f;
    private const float CaseScaleAlone = 1.13f;
    private const float CaseScaleShared = 0.93f;
    private static readonly float[] CaseXs = [0f, 17f, 29f];
    private const float SlotSingle = -32f;
    private const float SlotLeft = -44f;
    private const float SlotRight = -16f;
    private const float FloatY = -2f;
    private const float BudScale = 1.15f;
    private const float FloorY = -35f;

    private const float CameraDistance = 320f;
    private const float CameraPitch = 0.27f;
    private const float HalfHeight = 37f;
    private const float HalfWidth = 62f;

    private sealed class Bud(float mirror)
    {
        public readonly float Mirror = mirror;
        /// <summary>0 = guardado, 1 = flotando fuera.</summary>
        public readonly Spring Travel = new(0f, response: 1.45f, damping: 0.95f);
        public readonly Spring SlotX = new(SlotSingle, response: 0.7f, damping: 0.9f);
        public readonly Spring Retreat = new(0f, response: 0.5f, damping: 1f);
        public bool WantsOut;
        public float Spin;
        public float SpinVelocity;
        public float FloatTime;
    }

    private readonly record struct Pose(float[] Model, float X, float Z, float Away);

    private readonly bool _intro;
    private readonly bool _reducedMotion;
    private readonly Bud[] _buds = [new(1f), new(-1f)];
    private readonly Spring _appear;
    private readonly Spring _lid = new(0f, response: 0.85f, damping: 0.82f);
    private readonly Spring _caseX = new(0f, response: 0.85f, damping: 0.95f);
    private readonly Spring _caseScale = new(CaseScaleAlone, response: 0.85f, damping: 0.95f);
    private float _time;
    private bool _placed;
    private bool _wantsOpen;
    private float _dragYaw;
    private float _dragVelocity;
    private bool _dragging;
    private float _idle;

    public SceneAnimator(bool intro = true, bool reducedMotion = false)
    {
        _intro = intro;
        _reducedMotion = reducedMotion;
        _appear = new Spring(intro ? 0f : 1f, response: 0.5f, damping: 0.82f) { Target = 1f };
        if (reducedMotion) Settle();
    }

    /// <summary>
    /// true cuando ya no queda ninguna transición: solo seguiría el vaivén de reposo, así que se puede
    /// dejar de dibujar sin que se vea un salto al reanudar.
    /// </summary>
    public bool IsSettled
    {
        get
        {
            if (_reducedMotion) return true;
            if (_dragging || (_intro && _time < ExitDelay)) return false;
            var home = MathF.Round(_dragYaw / MathF.Tau) * MathF.Tau;
            if (MathF.Abs(home - _dragYaw) > 0.002f || MathF.Abs(_dragVelocity) > 0.01f) return false;
            if (!_appear.AtRest || !_caseX.AtRest || !_caseScale.AtRest) return false;
            if (!_lid.AtRest || _lid.Value != (_wantsOpen ? 1f : 0f)) return false;
            foreach (var bud in _buds)
            {
                var goal = bud.WantsOut && _wantsOpen ? 1f : 0f;
                if (!bud.Travel.AtRest || bud.Travel.Value != goal || !bud.SlotX.AtRest || !bud.Retreat.AtRest) return false;
            }
            return true;
        }
    }

    /// <summary>Unknown y una tapa null conservan lo último conocido.</summary>
    public void SetPlacement(PodPlacement placement)
    {
        if (placement.Left != PodSlot.Unknown) _buds[0].WantsOut = placement.Left == PodSlot.Out;
        if (placement.Right != PodSlot.Unknown) _buds[1].WantsOut = placement.Right == PodSlot.Out;
        if (placement.Open is { } open) _wantsOpen = open;
        // Sin entrada, lo primero que se sabe se muestra ya colocado.
        var snapNow = _reducedMotion || (!_intro && !_placed);
        _placed = true;
        if (snapNow) Settle();
    }

    public void StartDrag()
    {
        _dragging = true;
        _dragVelocity = 0f;
    }

    /// <summary><paramref name="radians"/> es el giro que corresponde al desplazamiento del dedo.</summary>
    public void Drag(float radians)
    {
        _dragYaw += radians;
        _idle = 0f;
    }

    public void EndDrag(float radiansPerSecond)
    {
        _dragging = false;
        _idle = 0f;
        _dragVelocity = _reducedMotion ? 0f : Math.Clamp(radiansPerSecond, -12f, 12f);
    }

    public void Update(float seconds)
    {
        // Tras una pausa larga no se salta: se avanza como mucho un paso corto.
        var dt = Math.Clamp(seconds, 0f, MaxFrame);
        if (_reducedMotion)
        {
            Settle();
            return;
        }
        _time += dt;
        _appear.Step(dt);
        // Se cierra solo cuando los dos están ya guardados.
        if (!_wantsOpen)
        {
            if (_buds.All(b => b.Travel.Value <= 0.001f)) _lid.Target = 0f;
        }
        else if (!_intro || _time >= LidDelay)
        {
            _lid.Target = 1f;
        }
        _lid.Step(dt);
        UpdateTargets();
        var moving0 = _buds[0].Travel.Value is > 0.02f and < 0.98f;
        var moving1 = _buds[1].Travel.Value is > 0.02f and < 0.98f;
        UpdateBud(_buds[0], moving1, dt);
        UpdateBud(_buds[1], moving0, dt);
        _caseX.Step(dt);
        _caseScale.Step(dt);
        UpdateDrag(dt);
    }

    private void UpdateTargets()
    {
        var canLeave = _wantsOpen && _lid.Value > 0.9f && (!_intro || _time >= ExitDelay);
        var left = _buds[0];
        var right = _buds[1];
        foreach (var bud in _buds)
        {
            if (!bud.WantsOut || !_wantsOpen)
            {
                // Si el otro va por el aire más cerca de su hueco, se le deja entrar primero.
                var other = bud == left ? right : left;
                var yields = other.Travel.Value is >= 0.2f and <= 0.9f && other.Travel.Value < bud.Travel.Value;
                if (!yields) bud.Travel.Target = 0f;
            }
            else if (canLeave)
            {
                // Si salen los dos, el derecho espera un instante.
                var waits = bud == right && left.WantsOut && left.Travel.Value < 0.45f && bud.Travel.Value == 0f;
                if (!waits) bud.Travel.Target = 1f;
            }
        }
        // El estuche no se mueve hasta que el que vuelve está ya sobre su hueco.
        var outCount = _buds.Count(b => b.Travel.Target == 1f || b.Travel.Value > 0.4f);
        foreach (var bud in _buds)
        {
            if (bud.Travel.Target != 1f) continue;
            bud.SlotX.Target = outCount < 2 ? SlotSingle : bud == left ? SlotLeft : SlotRight;
            // Mientras está guardado el hueco no se ve: se coloca sin animar.
            if (bud.Travel.Value == 0f) bud.SlotX.Snap();
        }
        _caseX.Target = CaseXs[outCount];
        _caseScale.Target = outCount == 0 ? CaseScaleAlone : CaseScaleShared;
    }

    private static void UpdateBud(Bud bud, bool otherMoving, float dt)
    {
        bud.Travel.Step(dt);
        bud.SlotX.Step(dt);
        var u = bud.Travel.Value;
        // El que ya flota se aparta hacia atrás mientras el otro pasa.
        bud.Retreat.Target = otherMoving && u > 0.98f ? Retreat : 0f;
        bud.Retreat.Step(dt);
        if (bud.Travel.Target == 1f)
        {
            var speed = u > 0.8f ? SpinSpeed : 0f;
            bud.SpinVelocity += (speed - bud.SpinVelocity) * (1f - MathF.Exp(-2.5f * dt));
            bud.Spin = Wrap(bud.Spin + bud.SpinVelocity * dt);
        }
        else
        {
            // De vuelta: se alinea por el camino corto antes de entrar.
            var omega = MathF.Tau / SpinHomeResponse;
            bud.SpinVelocity += (-omega * omega * bud.Spin - 2f * omega * bud.SpinVelocity) * dt;
            bud.Spin += bud.SpinVelocity * dt;
        }
        if (u <= 0f)
        {
            bud.Spin = 0f;
            bud.SpinVelocity = 0f;
            bud.FloatTime = 0f;
        }
        else if (u > 0.8f)
        {
            bud.FloatTime += dt;
        }
    }

    private void UpdateDrag(float dt)
    {
        if (_dragging) return;
        _idle += dt;
        _dragYaw += _dragVelocity * dt;
        _dragVelocity *= MathF.Exp(-2.4f * dt);
        if (_idle > ReturnDelay && MathF.Abs(_dragVelocity) < 0.4f)
        {
            var home = MathF.Round(_dragYaw / MathF.Tau) * MathF.Tau;
            var omega = MathF.Tau / 1.4f;
            _dragVelocity += (omega * omega * (home - _dragYaw) - 2f * omega * _dragVelocity) * dt;
        }
    }

    /// <summary>Estado final sin animación.</summary>
    private void Settle()
    {
        _appear.Snap(1f);
        _lid.Snap(_wantsOpen ? 1f : 0f);
        foreach (var bud in _buds) bud.Travel.Snap(bud.WantsOut && _wantsOpen ? 1f : 0f);
        var outCount = _buds.Count(b => b.Travel.Value == 1f);
        foreach (var bud in _buds)
        {
            bud.SlotX.Snap(outCount < 2 ? SlotSingle : bud == _buds[0] ? SlotLeft : SlotRight);
            bud.Retreat.Snap(0f);
            bud.Spin = 0f;
            bud.SpinVelocity = 0f;
            bud.FloatTime = 0f;
        }
        _caseX.Snap(CaseXs[outCount]);
        _caseScale.Snap(outCount == 0 ? CaseScaleAlone : CaseScaleShared);
    }

    public SceneFrame Frame(float aspect)
    {
        var safeAspect = Math.Clamp(aspect, 0.5f, 4f);
        var halfHeight = Math.Max(HalfHeight, HalfWidth / safeAspect);
        var fov = 2f * MathF.Atan(halfHeight / CameraDistance);
        var viewProjection = Mat4.Multiply(
            Mat4.Perspective(fov, safeAspect, CameraDistance - 150f, CameraDistance + 150f),
            Mat4.Translation(0f, 0f, -CameraDistance),
            Mat4.RotationX(CameraPitch));
        float[] camera = [0f, MathF.Sin(CameraPitch) * CameraDistance, CameraDistance * MathF.Cos(CameraPitch)];
        // De lado, la esquina del estuche se acerca a la cámara: se encoge un poco para no salirse.
        var group = Mat4.Multiply(Mat4.RotationY(_dragYaw), Mat4.Scale(1f - 0.12f * MathF.Abs(MathF.Sin(_dragYaw))));

        var entering = _appear.Value;
        // Al cerrarse, el rebote del muelle no puede hundir la tapa en el cuerpo.
        var opening = Math.Max(_lid.Value, 0f);
        var scale = _caseScale.Value * (0.82f + 0.18f * entering);
        var caseY = CaseDrop * opening - 11f * (1f - entering);
        var caseYaw = _reducedMotion ? 0f : CaseSway * MathF.Sin(_time * MathF.Tau / 7f) * entering;
        // Sin el giro del dedo: este se aplica una sola vez, a todo el conjunto, al dibujar.
        var caseModel = Mat4.Multiply(
            Mat4.Translation(_caseX.Value, caseY, 0f),
            Mat4.RotationY(caseYaw),
            Mat4.Scale(scale));
        var lidModel = Mat4.Multiply(
            caseModel,
            Mat4.Translation(0f, HingeY, HingeZ),
            Mat4.RotationX(-LidAngle * opening),
            Mat4.Translation(0f, -HingeY, -HingeZ));

        var items = new List<DrawItem>
        {
            new(SceneMesh.CaseBody, Mat4.Multiply(group, caseModel)),
            new(SceneMesh.CaseLid, Mat4.Multiply(group, lidModel)),
        };
        var shadows = new List<DrawItem>
        {
            Shadow(group, _caseX.Value, 0f, 36f * scale, 17f * scale, 0.6f * Math.Clamp(entering, 0f, 1f)),
        };
        foreach (var bud in _buds)
        {
            var pose = PoseOf(bud, caseModel, scale, caseYaw);
            items.Add(new DrawItem(SceneMesh.Bud, Mat4.Multiply(group, pose.Model)));
            if (pose.Away > 0.01f) shadows.Add(Shadow(group, pose.X, pose.Z, 13f, 10f, 0.4f * pose.Away));
        }
        var fade = _intro && !_reducedMotion ? Math.Clamp(_time / FadeTime, 0f, 1f) : 1f;
        items.AddRange(shadows);
        return new SceneFrame(viewProjection, camera, fade, items);
    }

    private Pose PoseOf(Bud bud, float[] caseModel, float scale, float caseYaw)
    {
        var u = Math.Clamp(bud.Travel.Value, 0f, 1f);
        // 1) sube recto desde su hueco, 2) pasa por delante, 3) va a su sitio.
        var rise = Rise * Smooth(0f, 0.42f, u);
        var away = Smooth(0.42f, 0.96f, u);
        var descent = Smooth(0.66f, 1f, u);
        var arc = ArcDepth * Smooth(0.32f, 0.55f, u) * (1f - Smooth(0.82f, 1f, u));
        var dock = Mat4.TransformPoint(caseModel, bud.Mirror * (-DockX + PivotX), DockY + PivotY + rise, DockZ);
        var phase = bud.FloatTime * MathF.Tau / 4.5f + (bud.Mirror > 0f ? 0f : 1.7f);
        var bob = _reducedMotion ? 0f : 1.3f * MathF.Sin(phase) * away;
        var x = Mix(dock.X, bud.SlotX.Value, away);
        var y = Mix(dock.Y, FloatY + bob, descent);
        var z = Mix(dock.Z, bud.Retreat.Value, away) + arc;
        var yaw = caseYaw * (1f - away) + bud.Mirror * bud.Spin * Smooth(0.38f, 0.72f, u);
        var tilt = _reducedMotion ? 0f : 0.05f * MathF.Sin(phase * 0.8f) * away;
        var size = Mix(scale, BudScale, away);
        var model = Mat4.Multiply(
            Mat4.Translation(x, y, z),
            Mat4.RotationY(yaw),
            Mat4.RotationZ(tilt),
            Mat4.Scale(size * bud.Mirror, size, size),
            Mat4.Translation(-PivotX, -PivotY, 0f));
        return new Pose(model, x, z, away);
    }

    private static DrawItem Shadow(float[] group, float x, float z, float width, float depth, float alpha) => new(
        SceneMesh.Shadow,
        Mat4.Multiply(group, Mat4.Translation(x, FloorY, z), Mat4.Scale(width, 1f, depth)),
        alpha);

    private static float Mix(float a, float b, float t) => a + (b - a) * t;

    private static float Smooth(float from, float to, float value)
    {
        var t = Math.Clamp((value - from) / (to - from), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float Wrap(float angle) => angle - MathF.Round(angle / MathF.Tau) * MathF.Tau;
}
