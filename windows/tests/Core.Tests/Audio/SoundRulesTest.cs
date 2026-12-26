using ControlAirPods.Core.Audio;

namespace ControlAirPods.Core.Tests.Audio;

public class VolumeLimitTest
{
    [Fact]
    public void RedondeaHaciaAbajo()
    {
        Assert.Equal(12, VolumeLimit.MaxIndex(15, 80));
        Assert.Equal(14, VolumeLimit.MaxIndex(15, 95));
        Assert.Equal(7, VolumeLimit.MaxIndex(15, 50));
        Assert.Equal(70, VolumeLimit.MaxIndex(100, 70));
    }

    [Fact]
    public void ElLimiteNuncaEsMenorQueUno()
    {
        Assert.Equal(1, VolumeLimit.MaxIndex(1, 30));
        Assert.Equal(1, VolumeLimit.MaxIndex(3, 30));
    }

    [Fact]
    public void BajaHastaElLimite() => Assert.Equal(12, VolumeLimit.Target(true, 15, 15, 80));

    [Fact]
    public void NuncaSube()
    {
        Assert.Null(VolumeLimit.Target(true, 12, 15, 80));
        Assert.Null(VolumeLimit.Target(true, 5, 15, 80));
        Assert.Null(VolumeLimit.Target(true, 0, 15, 30));
    }

    [Fact]
    public void DesactivadoNoHaceNada() => Assert.Null(VolumeLimit.Target(false, 15, 15, 30));

    [Fact]
    public void SaneaElPorcentaje()
    {
        Assert.Equal(30, VolumeLimit.SanitizePercent(-10));
        Assert.Equal(30, VolumeLimit.SanitizePercent(0));
        Assert.Equal(95, VolumeLimit.SanitizePercent(100));
        Assert.Equal(95, VolumeLimit.SanitizePercent(int.MaxValue));
        Assert.Equal(80, VolumeLimit.SanitizePercent(82));
        Assert.Equal(85, VolumeLimit.SanitizePercent(83));
        Assert.Equal(VolumeLimit.MaxIndex(20, 95), VolumeLimit.MaxIndex(20, 500));
    }
}

public class LoudVolumeMonitorTest
{
    private readonly LoudVolumeMonitor _monitor = new();

    private LoudVolumeMonitor.Check At(long ms, int current = 15, bool music = true) => _monitor.Update(ms, current, 15, music);

    [Fact]
    public void AltoDesdeEl85PorCiento()
    {
        Assert.False(LoudVolumeMonitor.IsLoud(12, 15));
        Assert.True(LoudVolumeMonitor.IsLoud(13, 15));
        Assert.False(LoudVolumeMonitor.IsLoud(84, 100));
        Assert.True(LoudVolumeMonitor.IsLoud(85, 100));
        Assert.False(LoudVolumeMonitor.IsLoud(0, 0));
    }

    [Fact]
    public void AvisaTrasCincoSegundosSeguidos()
    {
        Assert.Equal(new(WaitMs: 5_000), At(1_000));
        Assert.Equal(new(WaitMs: 1), At(5_999));
        Assert.Equal(new(Alert: true), At(6_000));
    }

    [Fact]
    public void SinMusicaNoCuentaNiEspera()
    {
        Assert.Equal(new(), At(0, music: false));
        At(1_000);
        Assert.Equal(new(), At(3_000, music: false));
        Assert.Equal(new(WaitMs: 5_000), At(4_000));
    }

    [Fact]
    public void BajarReiniciaLaCuenta()
    {
        At(0);
        Assert.Equal(new(), At(4_000, current: 12));
        Assert.Equal(new(WaitMs: 5_000), At(5_000));
    }

    [Fact]
    public void NoRepiteSiElVolumenNoBaja()
    {
        At(0);
        Assert.True(At(5_000).Alert);
        Assert.Equal(new(), At(3_600_000));
        At(3_600_001, music: false);
        Assert.Equal(new(), At(3_700_000));
    }

    [Fact]
    public void EntreAvisosPasanDiezMinutos()
    {
        At(0);
        Assert.True(At(5_000).Alert);
        At(10_000, current: 10);
        Assert.Equal(new(WaitMs: 585_000), At(20_000));
        Assert.False(At(604_999).Alert);
        Assert.True(At(605_000).Alert);
    }

    [Fact]
    public void TrasDiezMinutosSiguePidiendoCincoSegundos()
    {
        At(0);
        At(5_000);
        At(10_000, current: 10);
        Assert.Equal(new(WaitMs: 5_000), At(700_000));
        Assert.True(At(705_000).Alert);
    }

    [Fact]
    public void BajaAlSetentaPorCientoSinSubir()
    {
        Assert.Equal(10, LoudVolumeMonitor.LoweredIndex(15, 15));
        Assert.Equal(70, LoudVolumeMonitor.LoweredIndex(100, 100));
        Assert.Equal(1, LoudVolumeMonitor.LoweredIndex(2, 2));
        Assert.Null(LoudVolumeMonitor.LoweredIndex(10, 15));
        Assert.Null(LoudVolumeMonitor.LoweredIndex(3, 15));
        Assert.Null(LoudVolumeMonitor.LoweredIndex(0, 15));
    }
}

public class OutputTest
{
    // Direcciones inventadas.
    private const string Id = "Bluetooth#Bluetooth00:00:00:00:00:01-02:00:00:00:00:0a";

    private static OutputInfo Stereo(string id, string name, string address) =>
        new(id, name, 2, [$@"{{1}}.BTHENUM\x&0&{address}_C00000000"]);

    [Fact]
    public void EmparejaPorDireccionAunqueElNombreNoCoincida()
    {
        OutputInfo[] outputs = [Stereo("otro", "Auriculares (Pod)", "0200000000BB"), Stereo("mio", "Cascos", "02000000000A")];
        Assert.Equal("mio", OutputMatch.Choose(outputs, Id, "Pod"));
    }

    [Fact]
    public void PorNombrePrefiereLaEstereo()
    {
        OutputInfo[] outputs =
        [
            new("manos", "Auriculares (Pod Hands-Free)", 1, [@"{1}.BTHHFENUM\x"]),
            new("estereo", "Auriculares (Pod)", 2, [@"{1}.BTHENUM\x"]),
        ];
        Assert.Equal("estereo", OutputMatch.Choose(outputs, "sin direccion", "Pod"));
    }

    [Fact]
    public void NuncaEligeUnaSalidaQueNoSeaBluetooth()
    {
        OutputInfo[] outputs = [new("altavoz", "Altavoces (Pod)", 2, [@"{1}.HDAUDIO\x"])];
        Assert.Null(OutputMatch.Choose(outputs, Id, "Pod"));
        Assert.Null(OutputMatch.Choose([Stereo("otro", "Otra cosa", "0200000000BB")], Id, ""));
    }

    [Fact]
    public void LosNivelesPorLadoSeConservanAlCambiarElGeneral()
    {
        Assert.Equal((0.5f, 0.25f), EarLevels.Channels(0.5f, 100, 50));
        // Con 80/50 el general es el del lado más alto.
        Assert.Equal(0.5f, EarLevels.Volume(0.4f, 80, 50, 1f), 3);
        Assert.Equal(0.5f, EarLevels.Volume(0.4f, 80, 50, 0.5f));
        Assert.Equal(1f, EarLevels.Volume(0.9f, 80, 50, 0.5f));
        Assert.Equal(0.7f, EarLevels.Volume(0f, 0, 0, 0.7f));
    }

    [Fact]
    public void VolumenAlConectar()
    {
        var connect = new ConnectVolume();
        Assert.False(connect.ShouldApply(false));
        Assert.True(connect.ShouldApply(true));
        Assert.False(connect.ShouldApply(true));
        connect.Reset();
        Assert.True(connect.ShouldApply(true));

        var prefs = new Preferences { StartVolumeEnabled = true, StartVolume = 90 };
        Assert.Equal(90, ConnectVolume.Index(prefs, 100));
        Assert.Equal(60, ConnectVolume.Index(prefs with { LimitVolume = true, MaxVolume = 60 }, 100));
        Assert.Null(ConnectVolume.Index(new Preferences(), 100));
    }

    [Fact]
    public void ElPitidoEmpiezaSuaveYSube()
    {
        Assert.Equal(0.008, RingTone.Level(0), 6);
        Assert.Equal(0.35, RingTone.Level(10), 6);
        Assert.Equal(0.35, RingTone.Level(25), 6);
        Assert.Equal(0, RingTone.Sample((long)(0.9 * 48_000), 48_000));
    }
}
