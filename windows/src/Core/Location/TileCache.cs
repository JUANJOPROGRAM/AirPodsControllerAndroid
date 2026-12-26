using System.Net;

namespace ControlAirPods.Core.Location;

/// <summary>Teselas de OpenStreetMap según su política: identificadas, pocas a la vez y con caché.</summary>
internal sealed class TileCache : IDisposable
{
    private const long DiskBytes = 20L * 1024 * 1024;
    private const int MaxTileBytes = 1024 * 1024;
    private static readonly TimeSpan MaxAge = TimeSpan.FromDays(7);
    private static ReadOnlySpan<byte> PngSignature => [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A];

    private readonly string _folder;
    private readonly HttpClient _http;
    private readonly SemaphoreSlim _downloads = new(2);
    private readonly Lock _disk = new();
    private int _saved;
    private int _generation;

    public TileCache(string folder)
    {
        _folder = folder;
        _http = new HttpClient { Timeout = TimeSpan.FromSeconds(8), MaxResponseContentBufferSize = MaxTileBytes };
        string version = typeof(TileCache).Assembly.GetName().Version?.ToString(3) ?? "1.0.0";
        _http.DefaultRequestHeaders.UserAgent.ParseAdd($"ControlAirPods/{version} (Windows)");
    }

    public void Dispose() => _http.Dispose();

    public void Clear()
    {
        lock (_disk)
        {
            _generation++;
            try
            {
                if (Directory.Exists(_folder)) Directory.Delete(_folder, recursive: true);
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException)
            {
                // Algún archivo en uso: caducará solo.
            }
        }
    }

    /// <summary>Del disco o de la red; null si no se puede o se cancela.</summary>
    public async Task<byte[]?> GetAsync(int zoom, int x, int y, CancellationToken cancel)
    {
        if (zoom is < 0 or > (int)MapProjection.MaxZoom) return null;
        if (x < 0 || y < 0 || x >= 1 << zoom || y >= 1 << zoom) return null;
        string file = Path.Combine(_folder, $"{zoom}_{x}_{y}.png");
        bool fresh = File.Exists(file) && DateTime.UtcNow - File.GetLastWriteTimeUtc(file) < MaxAge;
        if (fresh && Read(file) is { } cached) return cached;
        try
        {
            int startedIn = Volatile.Read(ref _generation);
            await _downloads.WaitAsync(cancel).ConfigureAwait(false);
            byte[]? downloaded;
            try
            {
                downloaded = await DownloadAsync($"https://tile.openstreetmap.org/{zoom}/{x}/{y}.png", cancel)
                    .ConfigureAwait(false);
            }
            finally
            {
                _downloads.Release();
            }
            if (downloaded != null) Save(file, downloaded, startedIn);
            // Caducada pero mejor que nada si no hay red.
            return downloaded ?? Read(file);
        }
        catch (Exception e) when (e is OperationCanceledException or ObjectDisposedException)
        {
            return null;
        }
    }

    private async Task<byte[]?> DownloadAsync(string url, CancellationToken cancel)
    {
        try
        {
            using var response = await _http.GetAsync(url, cancel).ConfigureAwait(false);
            if (response.StatusCode != HttpStatusCode.OK) return null;
            byte[] bytes = await response.Content.ReadAsByteArrayAsync(cancel).ConfigureAwait(false);
            return IsPng(bytes) ? bytes : null;
        }
        catch (Exception e) when (e is HttpRequestException or IOException ||
            (e is TaskCanceledException && !cancel.IsCancellationRequested))
        {
            // No se registra: la dirección de la tesela indica la zona.
            return null;
        }
    }

    private static bool IsPng(byte[] bytes) => bytes.AsSpan().StartsWith(PngSignature);

    private static byte[]? Read(string file)
    {
        try
        {
            if (!File.Exists(file)) return null;
            byte[] bytes = File.ReadAllBytes(file);
            return IsPng(bytes) ? bytes : null;
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            return null;
        }
    }

    private void Save(string file, byte[] bytes, int startedIn)
    {
        lock (_disk)
        {
            // Si se borró mientras se descargaba, no se vuelve a escribir.
            if (startedIn != _generation) return;
            try
            {
                Directory.CreateDirectory(_folder);
                File.WriteAllBytes(file + ".nuevo", bytes);
                File.Move(file + ".nuevo", file, overwrite: true);
                // Revisar el tamaño de vez en cuando basta.
                if (_saved++ % 25 == 0) Trim();
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException)
            {
                // Sin caché se vuelve a descargar.
            }
        }
    }

    private void Trim()
    {
        long total = 0;
        foreach (var file in new DirectoryInfo(_folder).GetFiles().OrderByDescending(f => f.LastWriteTimeUtc))
        {
            total += file.Length;
            if (total > DiskBytes) file.Delete();
        }
    }
}
