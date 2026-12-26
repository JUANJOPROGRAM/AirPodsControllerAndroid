namespace ControlAirPods.Core.Update;

/// <summary>Cambia un ejecutable en uso por otro. Windows deja renombrarlo, pero no sobrescribirlo.</summary>
internal static class ExecutableSwap
{
    public const string BackupSuffix = ".anterior";
    private const string StagedSuffix = ".nuevo";

    public static bool IsOwnExecutable(string? path) =>
        path is not null &&
        path.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) &&
        !Path.GetFileName(path).Equals("dotnet.exe", StringComparison.OrdinalIgnoreCase);

    /// <summary>
    /// Copia lo descargado junto al actual, lo comprueba con verify, hace el cambio y llama a launch.
    /// Si algo falla deja todo como estaba y relanza la excepción.
    /// </summary>
    public static void Replace(string current, string downloaded, Func<string, bool> verify, Action<string> launch)
    {
        string staged = current + StagedSuffix;
        string backup = current + BackupSuffix;
        try
        {
            // Copiar primero descubre una carpeta sin permisos antes de tocar el ejecutable.
            File.Copy(downloaded, staged, overwrite: true);
            if (!verify(staged)) throw new InvalidDataException();
            File.Move(current, backup, overwrite: true);
            try
            {
                File.Move(staged, current);
                launch(current);
            }
            catch
            {
                File.Move(backup, current, overwrite: true);
                throw;
            }
        }
        finally
        {
            TryDelete(staged);
        }
    }

    /// <summary>false si el anterior sigue ahí.</summary>
    public static bool RemoveBackup(string current) => TryDelete(current + BackupSuffix);

    private static bool TryDelete(string file)
    {
        try
        {
            File.Delete(file);
            return true;
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            return false;
        }
    }
}
