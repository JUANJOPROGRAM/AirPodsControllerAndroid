using ControlAirPods.Core.Model;

namespace ControlAirPods.Scene.Tests;

public class SceneAnimatorTests
{
    private static readonly PodPlacement InCase = new(PodSlot.InCase, PodSlot.InCase);
    private static readonly PodPlacement LeftOut = new(PodSlot.Out, PodSlot.InCase);
    private static readonly PodPlacement RightOut = new(PodSlot.InCase, PodSlot.Out);
    private static readonly PodPlacement BothOut = new(PodSlot.Out, PodSlot.Out);
    private static readonly PodPlacement Closed = new(PodSlot.InCase, PodSlot.InCase, Open: false);

    private static void Run(SceneAnimator animator, float seconds)
    {
        for (var i = 0; i < (int)(seconds * 60); i++) animator.Update(1f / 60f);
    }

    private static SceneAnimator Placed(PodPlacement placement, bool intro = true)
    {
        var animator = new SceneAnimator(intro);
        animator.SetPlacement(placement);
        return animator;
    }

    private static DrawItem[] Buds(SceneFrame frame) => frame.Items.Where(i => i.Mesh == SceneMesh.Bud).ToArray();
    private static DrawItem Case(SceneFrame frame) => frame.Items.First(i => i.Mesh == SceneMesh.CaseBody);
    private static float X(DrawItem item) => item.Model[12];

    /// <summary>Coseno del giro de la tapa respecto al cuerpo: 1 = cerrada.</summary>
    private static float LidCos(SceneFrame frame)
    {
        var body = Case(frame).Model;
        var lid = frame.Items.First(i => i.Mesh == SceneMesh.CaseLid).Model;
        var dot = body[4] * lid[4] + body[5] * lid[5] + body[6] * lid[6];
        return dot / (body[4] * body[4] + body[5] * body[5] + body[6] * body[6]);
    }

    [Fact]
    public void IntroShowsClosedCaseThenOpens()
    {
        var animator = Placed(BothOut);
        Assert.Equal(0f, animator.Frame(1.7f).Fade);
        Run(animator, 0.7f);
        Assert.Equal(1f, LidCos(animator.Frame(1.7f)), 0.001f);
        Run(animator, 1.6f);
        Assert.True(LidCos(animator.Frame(1.7f)) < 0f);
    }

    [Fact]
    public void StaysClosedUntilConnectedThenOpensWithBudsInside()
    {
        var animator = Placed(new PodPlacement(Open: null));
        Run(animator, 5f);
        Assert.Equal(1f, LidCos(animator.Frame(1.7f)), 0.001f);
        animator.SetPlacement(new PodPlacement());
        Run(animator, 3f);
        var frame = animator.Frame(1.7f);
        Assert.True(LidCos(frame) < 0f);
        Assert.All(Buds(frame), bud => Assert.True(Math.Abs(X(bud) - X(Case(frame))) < 25f));
    }

    [Fact]
    public void DisconnectingStoresBudsBeforeClosing()
    {
        var animator = Placed(BothOut);
        Run(animator, 6f);
        animator.SetPlacement(Closed);
        for (var i = 0; i < 360; i++)
        {
            animator.Update(1f / 60f);
            var frame = animator.Frame(1.7f);
            // Nunca se cierra con un audífono fuera.
            if (LidCos(frame) > 0f) Assert.All(Buds(frame), bud => Assert.True(Math.Abs(X(bud) - X(Case(frame))) < 25f));
        }
        Assert.Equal(1f, LidCos(animator.Frame(1.7f)), 0.001f);
    }

    [Fact]
    public void WithoutIntroStartsClosedWhenDisconnectedAndOpensAnimated()
    {
        var animator = Placed(Closed, intro: false);
        Assert.Equal(1f, LidCos(animator.Frame(1.7f)), 0.001f);
        animator.SetPlacement(InCase);
        Assert.Equal(1f, LidCos(animator.Frame(1.7f)), 0.001f);
        Run(animator, 2f);
        Assert.True(LidCos(animator.Frame(1.7f)) < 0f);
    }

    [Fact]
    public void BudsWaitForTheLid()
    {
        var animator = Placed(BothOut);
        Run(animator, 1.4f);
        var frame = animator.Frame(1.7f);
        Assert.All(Buds(frame), bud => Assert.True(Math.Abs(X(bud) - X(Case(frame))) < 20f));
    }

    [Fact]
    public void BothOutEndLeftOfTheCaseInOrder()
    {
        var animator = Placed(BothOut);
        Run(animator, 6f);
        var frame = animator.Frame(1.7f);
        var buds = Buds(frame);
        Assert.True(X(buds[0]) < X(buds[1]));
        Assert.True(X(buds[1]) < 0f);
        Assert.True(X(Case(frame)) > 20f);
    }

    [Fact]
    public void OneOutGoesLeftAndTheOtherStays()
    {
        var animator = Placed(RightOut);
        Run(animator, 6f);
        var buds = Buds(animator.Frame(1.7f));
        Assert.True(X(buds[1]) < -20f);
        Assert.True(X(buds[0]) > 0f);
    }

    [Fact]
    public void UnknownKeepsTheLastPosition()
    {
        var animator = Placed(LeftOut);
        Run(animator, 5f);
        animator.SetPlacement(new PodPlacement());
        Run(animator, 3f);
        Assert.True(X(Buds(animator.Frame(1.7f))[0]) < -20f);
    }

    [Fact]
    public void NoJumpsEvenWhenInterrupted()
    {
        var animator = new SceneAnimator();
        (PodPlacement, float)[] script =
        [
            (BothOut, 2.2f), (LeftOut, 0.4f), (BothOut, 4f), (InCase, 0.5f),
            (RightOut, 3f), (Closed, 1f), (BothOut, 2f), (Closed, 4f),
        ];
        SceneFrame? previous = null;
        foreach (var (placement, seconds) in script)
        {
            animator.SetPlacement(placement);
            for (var step = 0; step < (int)(seconds * 60); step++)
            {
                animator.Update(1f / 60f);
                var frame = animator.Frame(1.7f);
                if (previous is not null)
                {
                    for (var item = 0; item < 4; item++)
                    {
                        for (var i = 0; i < 16; i++)
                        {
                            var limit = i >= 12 ? 6f : 0.35f;
                            var jump = Math.Abs(previous.Items[item].Model[i] - frame.Items[item].Model[i]);
                            Assert.True(jump < limit, $"salto en {frame.Items[item].Mesh}[{i}]");
                        }
                    }
                }
                previous = frame;
            }
        }
    }

    [Fact]
    public void ReturningBudEndsDockedAndAligned()
    {
        var animator = Placed(LeftOut);
        Run(animator, 7f);
        animator.SetPlacement(InCase);
        Run(animator, 5f);
        var docked = Placed(InCase);
        Run(docked, 12f);
        // El balanceo depende del tiempo: se compara respecto al estuche.
        static float Offset(SceneFrame f) => X(Buds(f)[0]) - X(Case(f));
        Assert.Equal(Offset(docked.Frame(1.7f)), Offset(animator.Frame(1.7f)), 3f);
    }

    [Fact]
    public void ReducedMotionShowsFinalPoseAtOnceAndStaysStill()
    {
        var animator = new SceneAnimator(reducedMotion: true);
        animator.SetPlacement(BothOut);
        var first = animator.Frame(1.7f);
        Run(animator, 3f);
        var later = animator.Frame(1.7f);
        Assert.Equal(1f, first.Fade);
        Assert.All(Buds(first), bud => Assert.True(X(bud) < 0f));
        Assert.All(first.Items.Zip(later.Items), pair => Assert.Equal(pair.First.Model, pair.Second.Model));
        Assert.True(animator.IsSettled);
    }

    [Fact]
    public void WithoutIntroStartsOpenAndPlaced()
    {
        var frame = Placed(LeftOut, intro: false).Frame(1.7f);
        Assert.True(LidCos(frame) < 0f);
        Assert.True(X(Buds(frame)[0]) < -20f);
    }

    [Fact]
    public void DragTurnsWithInertiaAndComesBack()
    {
        var animator = new SceneAnimator(intro: false);
        float Angle() => animator.Frame(1.7f).Items.Last(i => i.Mesh == SceneMesh.Shadow).Model[2];
        animator.StartDrag();
        animator.Drag(0.5f);
        animator.EndDrag(3f);
        var released = Angle();
        Run(animator, 0.2f);
        Assert.True(Math.Abs(Angle()) > Math.Abs(released));
        Run(animator, 12f);
        Assert.Equal(0f, Angle(), 0.5f);
    }

    /// <summary>Posición y orientación del audífono vistas desde el estuche.</summary>
    private static float[] RelativeToCase(SceneFrame frame, DrawItem bud)
    {
        var m = Case(frame).Model;
        var size = m[4] * m[4] + m[5] * m[5] + m[6] * m[6];
        return Enumerable.Range(0, 16).Select(i =>
        {
            if (i % 4 == 3) return 0f;
            var column = i / 4 * 4;
            var axis = i % 4 * 4;
            var sum = 0f;
            for (var k = 0; k < 3; k++)
            {
                var value = bud.Model[column + k] - (column == 12 ? m[12 + k] : 0f);
                sum += m[axis + k] * value / size;
            }
            return sum;
        }).ToArray();
    }

    [Fact]
    public void TurningMovesCaseAndBudsAsOnePiece()
    {
        foreach (var placement in new[] { InCase, LeftOut, BothOut })
        {
            var reference = Placed(placement);
            Run(reference, 6f);
            var still = reference.Frame(1.7f);
            foreach (var angle in new[] { 0.4f, 1.2f, 2.5f, -1.8f, 3.14f })
            {
                var animator = Placed(placement);
                animator.StartDrag();
                animator.Drag(angle);
                Run(animator, 6f);
                var turned = animator.Frame(1.7f);
                foreach (var (a, b) in Buds(still).Zip(Buds(turned)))
                {
                    var expected = RelativeToCase(still, a);
                    var actual = RelativeToCase(turned, b);
                    for (var i = 0; i < 16; i++) Assert.Equal(expected[i], actual[i], 0.02f);
                }
            }
        }
    }

    [Theory]
    [InlineData(true)]
    [InlineData(false)]
    public void SettlesOnlyWhenNothingIsInTransition(bool intro)
    {
        var animator = Placed(Closed, intro);
        Run(animator, 4f);
        Assert.True(animator.IsSettled);
        foreach (var placement in new[] { BothOut, LeftOut, InCase, Closed })
        {
            animator.SetPlacement(placement);
            animator.Update(1f / 60f);
            Assert.False(animator.IsSettled);
            Run(animator, 10f);
            Assert.True(animator.IsSettled);
        }
        animator.StartDrag();
        animator.Drag(1f);
        animator.EndDrag(4f);
        Assert.False(animator.IsSettled);
        Run(animator, 12f);
        Assert.True(animator.IsSettled);
    }
}
