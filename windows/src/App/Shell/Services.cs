using System.Diagnostics;
using ControlAirPods.Core;
using ControlAirPods.Core.Audio;
using ControlAirPods.Core.Bluetooth;
using ControlAirPods.Core.Location;
using ControlAirPods.Core.Update;
using Microsoft.Win32;

namespace ControlAirPods.Shell;

/// <summary>Todo lo que no es interfaz. Vive mientras vive la app.</summary>
internal sealed class Services(Settings settings, IAirPodsService airPods, ISoundService sound, IFindService find, IUpdateService updates) : IDisposable
{
    public Settings Settings { get; } = settings;
    public IAirPodsService AirPods { get; } = airPods;
    public ISoundService Sound { get; } = sound;
    public IFindService Find { get; } = find;
    public IUpdateService Updates { get; } = updates;

    public static Services Create()
    {
        var settings = new Settings();
        var airPods = new AirPodsService(settings);
        string version = typeof(Services).Assembly.GetName().Version!.ToString(3);
        return new Services(settings, airPods, new SoundService(settings, airPods), new FindService(settings, airPods), new UpdateService(settings, version));
    }

    public void Dispose()
    {
        // El sonido se cierra antes: deja los dos canales igualados mientras sabe cuáles son los audífonos.
        Sound.Dispose();
        Find.Dispose();
        AirPods.Dispose();
    }
}

internal static class Links
{
    public const string Repository = "https://github.com/JUANJOPROGRAM/AirPodsControllerAndroid";
    public const string Releases = Repository + "/releases";

    public static void Open(string address)
    {
        try
        {
            Process.Start(new ProcessStartInfo(address) { UseShellExecute = true })?.Dispose();
        }
        catch (Exception e) when (e is System.ComponentModel.Win32Exception or InvalidOperationException)
        {
            // Sin navegador o con esa pantalla de Windows bloqueada no hay nada que abrir.
        }
    }
}

/// <summary>«Abrir al iniciar Windows»: arranca solo junto al reloj.</summary>
internal static class Startup
{
    public const string Background = "--segundo-plano";
    private const string Key = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string Name = "ControlAirPods";

    public static bool IsOn
    {
        get
        {
            using RegistryKey? key = Registry.CurrentUser.OpenSubKey(Key);
            return key?.GetValue(Name) is string;
        }
    }

    public static void Set(bool on)
    {
        try
        {
            using RegistryKey key = Registry.CurrentUser.CreateSubKey(Key);
            if (on) key.SetValue(Name, $"\"{Environment.ProcessPath}\" {Background}");
            else key.DeleteValue(Name, throwOnMissingValue: false);
        }
        catch (Exception e) when (e is UnauthorizedAccessException or IOException)
        {
            // Lo impide una directiva del equipo: el interruptor vuelve solo a su sitio.
        }
    }
}
