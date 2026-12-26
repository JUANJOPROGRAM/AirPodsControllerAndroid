using System.Security.Cryptography;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace ControlAirPods.Core.Update;

/// <summary>Versión numérica: "v1.2.3" o "1.2". Las etiquetas con sufijos no son válidas.</summary>
internal sealed partial record AppVersion(int Major, int Minor, int Patch, int Revision) : IComparable<AppVersion>
{
    [GeneratedRegex(@"\A[vV]?([0-9]{1,9}(?:\.[0-9]{1,9}){0,3})\z")]
    private static partial Regex Pattern();

    public static AppVersion? Parse(string text)
    {
        var match = Pattern().Match(text.Trim());
        if (!match.Success) return null;
        int[] parts = [.. match.Groups[1].Value.Split('.').Select(int.Parse), 0, 0, 0];
        return new AppVersion(parts[0], parts[1], parts[2], parts[3]);
    }

    public int CompareTo(AppVersion? other) => other is null
        ? 1
        : (Major, Minor, Patch, Revision).CompareTo((other.Major, other.Minor, other.Patch, other.Revision));

    public override string ToString() => Revision == 0 ? $"{Major}.{Minor}.{Patch}" : $"{Major}.{Minor}.{Patch}.{Revision}";
}

internal static class DownloadRules
{
    public static bool IsAllowedUrl(string url) => Uri.TryCreate(url, UriKind.Absolute, out var parsed) && IsAllowed(parsed);

    public static bool IsAllowed(Uri url)
    {
        if (!url.IsAbsoluteUri) return false;
        string host = url.IdnHost.ToLowerInvariant();
        return url.Scheme == Uri.UriSchemeHttps &&
            url.UserInfo.Length == 0 &&
            url.Port == 443 &&
            (host == "github.com" || host.EndsWith(".githubusercontent.com", StringComparison.Ordinal));
    }

    public static string Sha256(string file)
    {
        using var input = File.OpenRead(file);
        return Convert.ToHexStringLower(SHA256.HashData(input));
    }

    public static bool Matches(string file, long sizeBytes, string sha256)
    {
        var info = new FileInfo(file);
        return info.Exists && info.Length == sizeBytes && Sha256(file).Equals(sha256, StringComparison.OrdinalIgnoreCase);
    }
}

/// <summary>El .exe adjunto. Sha256 es null si GitHub no publica un resumen válido.</summary>
internal sealed record ExeAsset(string Url, long SizeBytes, string? Sha256);

internal sealed record ReleaseInfo(AppVersion Version, string Notes, ExeAsset? Exe, string PageUrl)
{
    private const long MaxExeBytes = 500L * 1024 * 1024;

    /// <summary>Solo se instala lo que se puede comprobar.</summary>
    public bool Installable => Exe is { Sha256: not null } &&
        Exe.SizeBytes is >= 1 and <= MaxExeBytes &&
        DownloadRules.IsAllowedUrl(Exe.Url);
}

internal sealed class InvalidReleaseException(Exception? cause = null) : Exception("Respuesta no válida", cause);

internal static partial class ReleaseParser
{
    public const string ReleasesUrl = "https://github.com/JUANJOPROGRAM/AirPodsControllerAndroid/releases";
    public const string TagPrefix = "pc-v";
    public const string AssetPrefix = "ControlAirPods-PC-";

    [GeneratedRegex(@"\Asha256:([0-9a-fA-F]{64})\z")]
    private static partial Regex Digest();

    /// <summary>La versión de PC mayor de la lista, o null si no hay ninguna.</summary>
    public static ReleaseInfo? Newest(string json)
    {
        try
        {
            using var document = JsonDocument.Parse(json);
            ReleaseInfo? best = null;
            foreach (var release in document.RootElement.EnumerateArray())
            {
                if (Parse(release) is { } info && (best is null || info.Version.CompareTo(best.Version) > 0)) best = info;
            }
            return best;
        }
        catch (Exception e) when (e is JsonException or InvalidOperationException or KeyNotFoundException or FormatException)
        {
            throw new InvalidReleaseException(e);
        }
    }

    private static ReleaseInfo? Parse(JsonElement release)
    {
        string tag = release.GetProperty("tag_name").GetString() ?? "";
        if (Flag(release, "draft") || Flag(release, "prerelease")) return null;
        // Las de Android (v2.1.2) comparten repositorio y nunca valen para el PC.
        if (!tag.StartsWith(TagPrefix, StringComparison.Ordinal)) return null;
        string number = tag[TagPrefix.Length..];
        if (number.Length == 0 || !char.IsAsciiDigit(number[0]) || AppVersion.Parse(number) is not { } version) return null;

        ExeAsset? exe = null;
        if (release.TryGetProperty("assets", out var assets) && assets.ValueKind == JsonValueKind.Array)
        {
            foreach (var asset in assets.EnumerateArray())
            {
                string name = Text(asset, "name");
                if (!name.StartsWith(AssetPrefix, StringComparison.OrdinalIgnoreCase) ||
                    !name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) continue;
                long size = asset.TryGetProperty("size", out var value) && value.ValueKind == JsonValueKind.Number ? value.GetInt64() : 0;
                var digest = Digest().Match(Text(asset, "digest"));
                exe = new ExeAsset(Text(asset, "browser_download_url"), size,
                    digest.Success ? digest.Groups[1].Value.ToLowerInvariant() : null);
                break;
            }
        }

        // El enlace que se abre en el navegador nunca sale del repositorio propio.
        string page = Text(release, "html_url");
        if (!page.StartsWith(ReleasesUrl + "/", StringComparison.Ordinal)) page = ReleasesUrl;
        return new ReleaseInfo(version, PlainNotes(Text(release, "body")), exe, page);
    }

    private static bool Flag(JsonElement element, string name) =>
        element.TryGetProperty(name, out var value) && value.ValueKind == JsonValueKind.True;

    private static string Text(JsonElement element, string name) =>
        element.TryGetProperty(name, out var value) && value.ValueKind == JsonValueKind.String ? value.GetString()! : "";

    /// <summary>Quita las marcas de Markdown más comunes; las notas se muestran como texto.</summary>
    private static string PlainNotes(string body) =>
        Regex.Replace(body.Replace("\r\n", "\n"), "(?m)^#{1,6}[ \t]+", "").Replace("**", "").Replace("`", "").Trim();
}
