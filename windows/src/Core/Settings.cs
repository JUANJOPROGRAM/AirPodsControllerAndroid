using System.Text.Json;

namespace ControlAirPods.Core;

/// <summary>Preferencias. Se guardan en %LOCALAPPDATA%\ControlAirPods\ajustes.json.</summary>
public sealed record Preferences
{
    public string? DeviceId { get; init; }
    public int GlassClarity { get; init; } = 50;
    public bool PopupOnConnect { get; init; } = true;
    public bool KeepInTray { get; init; } = true;
    public bool SaveLocation { get; init; }
    public bool LimitVolume { get; init; }
    public int MaxVolume { get; init; } = 80;
    public bool WarnLoud { get; init; } = true;
    public bool StartVolumeEnabled { get; init; }
    public int StartVolume { get; init; } = 40;
    public int LeftLevel { get; init; } = 100;
    public int RightLevel { get; init; } = 100;
    public DateTimeOffset? LastUpdateCheck { get; init; }
}

/// <summary>Seguro entre hilos. Changed llega en el hilo que hizo el cambio.</summary>
public sealed class Settings
{
    private static readonly JsonSerializerOptions Options = new() { WriteIndented = true };
    private readonly Lock _lock = new();
    private readonly string _file;
    private Preferences _current;

    public Settings(string? folder = null)
    {
        Folder = folder ?? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "ControlAirPods");
        _file = Path.Combine(Folder, "ajustes.json");
        _current = Load();
    }

    public string Folder { get; }
    public Preferences Current { get { lock (_lock) return _current; } }
    public event Action<Preferences>? Changed;

    public void Update(Func<Preferences, Preferences> change)
    {
        Preferences next;
        lock (_lock)
        {
            next = change(_current);
            if (next == _current) return;
            _current = next;
            Save(next);
        }
        Changed?.Invoke(next);
    }

    private Preferences Load()
    {
        try
        {
            return JsonSerializer.Deserialize<Preferences>(File.ReadAllText(_file)) ?? new Preferences();
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or JsonException)
        {
            // Primer arranque o archivo dañado: se empieza con los valores de fábrica.
            return new Preferences();
        }
    }

    private void Save(Preferences value)
    {
        try
        {
            Directory.CreateDirectory(Folder);
            string temporary = _file + ".nuevo";
            File.WriteAllText(temporary, JsonSerializer.Serialize(value, Options));
            File.Move(temporary, _file, overwrite: true);
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            // Sin disco disponible, el cambio vale hasta cerrar la app.
        }
    }
}
