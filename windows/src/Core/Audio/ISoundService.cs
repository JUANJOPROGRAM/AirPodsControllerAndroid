namespace ControlAirPods.Core.Audio;

/// <summary>Lo que se muestra en Sonido. Porcentajes de 0 a 100.</summary>
public sealed record SoundState(
    /// <summary>true si los audífonos son una salida de audio activa.</summary>
    bool Active,
    int Volume,
    int Left,
    int Right,
    /// <summary>false si la salida no deja separar los dos canales.</summary>
    bool CanSplitEars,
    /// <summary>true mientras suena el pitido de búsqueda.</summary>
    bool Ringing);

/// <summary>
/// Sonido de los audífonos. Con ellos desconectados, Volume se refiere a la salida predeterminada y
/// Left/Right a lo guardado, que se aplicará al conectarlos. Los eventos pueden llegar en cualquier hilo.
/// </summary>
public interface ISoundService : IDisposable
{
    SoundState State { get; }
    event Action<SoundState>? Changed;
    /// <summary>Se ha escuchado muy alto durante un rato: toca enseñar el aviso.</summary>
    event Action? LoudWarning;
    void Start();
    void SetVolume(int percent);
    void SetEars(int left, int right);
    /// <summary>Baja el volumen a un nivel prudente.</summary>
    void LowerVolume();
    /// <summary>Pitido por los audífonos: empieza suave, sube y para solo a los 30 s. false si no son salida de audio.</summary>
    bool Ring();
    void StopRinging();
}
