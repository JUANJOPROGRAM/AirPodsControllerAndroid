namespace ControlAirPods.Core.Update;

public enum UpdateStage { Idle, Checking, UpToDate, Available, Downloading, Ready, Failed }

/// <summary>Problem es un texto para el usuario y solo existe en Failed.</summary>
public sealed record UpdateState(UpdateStage Stage, string? Version = null, string? Notes = null, long SizeBytes = 0, int Percent = 0, string? PageUrl = null, string? Problem = null);

public interface IUpdateService
{
    string InstalledVersion { get; }
    UpdateState State { get; }
    event Action<UpdateState>? Changed;
    /// <summary>Con automatic, como mucho una consulta cada 12 horas y sin mostrar errores.</summary>
    Task CheckAsync(bool automatic);
    Task DownloadAsync();
    void Cancel();
    /// <summary>Cambia el ejecutable por el descargado y lo abre. Después la app debe cerrarse. false si no se pudo.</summary>
    bool Install();
}
