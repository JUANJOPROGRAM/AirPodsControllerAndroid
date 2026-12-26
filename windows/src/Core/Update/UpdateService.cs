using System.ComponentModel;
using System.Diagnostics;
using System.Net;

namespace ControlAirPods.Core.Update;

public sealed class UpdateService : IUpdateService
{
    private const string ListUrl = "https://api.github.com/repos/JUANJOPROGRAM/AirPodsControllerAndroid/releases?per_page=100";
    private const string UserAgent = "AirPodsController-Updater";
    private const int MaxRedirects = 5;
    private const int MaxResponseBytes = 2 * 1024 * 1024;
    private static readonly TimeSpan CheckInterval = TimeSpan.FromHours(12);
    private static readonly TimeSpan Silence = TimeSpan.FromSeconds(20);

    private readonly Settings _settings;
    private readonly HttpClient _http;
    private readonly string? _processPath;
    private readonly Action<string> _launch;
    private readonly Lock _lock = new();
    private UpdateState _state = new(UpdateStage.Idle);
    private ReleaseInfo? _release;
    private string? _verified;
    private Task _check = Task.CompletedTask;
    private Task _download = Task.CompletedTask;
    private CancellationTokenSource? _cancel;
    private bool _reportCheckErrors;

    public UpdateService(Settings settings, string installedVersion, HttpMessageHandler? handler = null)
        : this(settings, installedVersion, handler, Environment.ProcessPath, Launch)
    {
    }

    internal UpdateService(Settings settings, string installedVersion, HttpMessageHandler? handler, string? processPath, Action<string> launch)
    {
        _settings = settings;
        InstalledVersion = installedVersion;
        _processPath = processPath;
        _launch = launch;
        // Las redirecciones se siguen a mano para comprobar cada destino.
        _http = new HttpClient(handler ?? new SocketsHttpHandler { AllowAutoRedirect = false, UseCookies = false, ConnectTimeout = Silence })
        {
            Timeout = Timeout.InfiniteTimeSpan,
        };
    }

    public string InstalledVersion { get; }
    public UpdateState State { get { lock (_lock) return _state; } }
    public event Action<UpdateState>? Changed;

    private string DownloadFolder => Path.Combine(_settings.Folder, "actualizacion");

    /// <summary>Borra el ejecutable anterior. El proceso viejo puede tardar en cerrarse: reintenta un rato.</summary>
    public static void CleanUp()
    {
        string? path = Environment.ProcessPath;
        if (!ExecutableSwap.IsOwnExecutable(path)) return;
        _ = Task.Run(async () =>
        {
            for (int i = 0; i < 20 && !ExecutableSwap.RemoveBackup(path!); i++) await Task.Delay(500);
            RemoveOldExtractions(AppContext.BaseDirectory);
        });
    }

    /// <summary>
    /// El .exe único se extrae en %TEMP%\.net\(nombre del .exe)\(código de la versión): al cambiar de
    /// versión, la carpeta anterior ya no sirve y ocupa unos 200 MB.
    /// </summary>
    internal static void RemoveOldExtractions(string current)
    {
        var folder = new DirectoryInfo(Path.TrimEndingDirectorySeparator(current));
        if (folder.Parent is not { Parent.Name: ".net" } versions || !versions.Name.StartsWith("ControlAirPods", StringComparison.OrdinalIgnoreCase)) return;
        foreach (DirectoryInfo old in versions.EnumerateDirectories().Where(d => !d.Name.Equals(folder.Name, StringComparison.OrdinalIgnoreCase)))
        {
            try
            {
                old.Delete(recursive: true);
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException)
            {
                // Otra copia la está usando: se borrará en otro arranque.
            }
        }
    }

    public Task CheckAsync(bool automatic)
    {
        UpdateState previous;
        lock (_lock)
        {
            if (_state.Stage == UpdateStage.Checking)
            {
                // Si ya había una búsqueda silenciosa, ahora sus errores se muestran.
                if (!automatic) _reportCheckErrors = true;
                return _check;
            }
            if (_state.Stage == UpdateStage.Downloading) return Task.CompletedTask;
            if (automatic)
            {
                if (_state.Stage is not (UpdateStage.Idle or UpdateStage.UpToDate)) return Task.CompletedTask;
                if (DateTimeOffset.UtcNow - _settings.Current.LastUpdateCheck is { } elapsed &&
                    elapsed >= TimeSpan.Zero && elapsed < CheckInterval) return Task.CompletedTask;
            }
            _reportCheckErrors = !automatic;
            previous = _state;
            var checking = _state = new UpdateState(UpdateStage.Checking);
            // El aviso sale desde la propia tarea para que no llegue después del resultado.
            return _check = Task.Run(() =>
            {
                Changed?.Invoke(checking);
                return Check(previous);
            });
        }
    }

    public Task DownloadAsync()
    {
        ReleaseInfo release;
        CancellationTokenSource cancel;
        lock (_lock)
        {
            if (_state.Stage == UpdateStage.Downloading) return _download;
            if (_state.Stage is not (UpdateStage.Available or UpdateStage.Failed) || _release is not { Installable: true }) return Task.CompletedTask;
            release = _release;
            _verified = null;
            cancel = _cancel = new CancellationTokenSource();
            var first = _state = Downloading(release, 0);
            return _download = Task.Run(() =>
            {
                if (!cancel.IsCancellationRequested) Changed?.Invoke(first);
                return Download(release, cancel.Token);
            });
        }
    }

    public void Cancel()
    {
        UpdateState next;
        lock (_lock)
        {
            if (_state.Stage is not (UpdateStage.Downloading or UpdateStage.Ready) || _release is null) return;
            _cancel?.Cancel();
            _verified = null;
            next = _state = Available(_release);
        }
        Changed?.Invoke(next);
    }

    public bool Install()
    {
        ReleaseInfo release;
        string file;
        lock (_lock)
        {
            if (_state.Stage != UpdateStage.Ready || _release?.Exe is null || _verified is null) return false;
            (release, file) = (_release, _verified);
        }
        if (!ExecutableSwap.IsOwnExecutable(_processPath)) return false;
        var exe = release.Exe!;
        string problem;
        try
        {
            ExecutableSwap.Replace(_processPath!, file, staged => DownloadRules.Matches(staged, exe.SizeBytes, exe.Sha256!), _launch);
            return true;
        }
        catch (InvalidDataException)
        {
            TryDelete(file);
            problem = "El archivo descargado no coincide con el publicado y se ha borrado.";
        }
        catch (FileNotFoundException)
        {
            problem = "Ya no está el archivo descargado. Vuelve a descargarlo.";
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            problem = "No se puede escribir en la carpeta de la app. Muévela a una carpeta tuya (por ejemplo, Documentos) o descarga la versión desde GitHub.";
        }
        catch (Exception e) when (e is Win32Exception or InvalidOperationException)
        {
            problem = "Windows no pudo abrir la versión nueva. Se ha dejado la anterior.";
        }
        Set(Failed(release, problem));
        return false;
    }

    private static void Launch(string path)
    {
        using var process = Process.Start(new ProcessStartInfo(path, "--actualizada")
        {
            UseShellExecute = false,
            WorkingDirectory = Path.GetDirectoryName(path),
        });
    }

    private async Task Check(UpdateState previous)
    {
        try
        {
            var found = ReleaseParser.Newest(await FetchList().ConfigureAwait(false));
            var installed = AppVersion.Parse(InstalledVersion);
            if (found is not null && installed is not null && found.Version.CompareTo(installed) > 0)
            {
                lock (_lock) _release = found;
                Set(Available(found));
                return;
            }
            // La espera solo cuenta si no hay nada nuevo: una versión pendiente se avisa siempre.
            Remember();
            lock (_lock) _release = null;
            try
            {
                if (Directory.Exists(DownloadFolder)) Directory.Delete(DownloadFolder, recursive: true);
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException)
            {
                // Se volverá a intentar en la próxima búsqueda.
            }
            Set(new UpdateState(UpdateStage.UpToDate, InstalledVersion));
        }
        catch (Exception e)
        {
            var (problem, offline) = Describe(e);
            // Si el servidor respondió, se respeta la espera; sin conexión se reintenta al abrir.
            if (!offline) Remember();
            bool report;
            lock (_lock) report = _reportCheckErrors;
            Set(report ? new UpdateState(UpdateStage.Failed, Problem: problem) : previous);
        }
    }

    private void Remember() => _settings.Update(p => p with { LastUpdateCheck = DateTimeOffset.UtcNow });

    private async Task<string> FetchList()
    {
        using var limit = new CancellationTokenSource(Silence);
        try
        {
            using var response = await Send(new Uri(ListUrl), "application/vnd.github+json", limit.Token).ConfigureAwait(false);
            if (response.StatusCode != HttpStatusCode.OK) throw HttpError(response.StatusCode);
            using var input = await response.Content.ReadAsStreamAsync(limit.Token).ConfigureAwait(false);
            using var output = new MemoryStream();
            var buffer = new byte[32 * 1024];
            int read;
            while ((read = await input.ReadAsync(buffer, limit.Token).ConfigureAwait(false)) > 0)
            {
                output.Write(buffer, 0, read);
                if (output.Length > MaxResponseBytes) throw new InvalidReleaseException();
                limit.CancelAfter(Silence);
            }
            return System.Text.Encoding.UTF8.GetString(output.GetBuffer(), 0, (int)output.Length);
        }
        catch (Exception e) when (e is HttpRequestException or IOException or OperationCanceledException)
        {
            throw new UpdateException(Offline, offline: true);
        }
    }

    private Task<HttpResponseMessage> Send(Uri url, string? accept, CancellationToken token)
    {
        var request = new HttpRequestMessage(HttpMethod.Get, url);
        request.Headers.UserAgent.ParseAdd(UserAgent);
        if (accept is not null) request.Headers.Accept.ParseAdd(accept);
        return _http.SendAsync(request, HttpCompletionOption.ResponseHeadersRead, token);
    }

    private async Task Download(ReleaseInfo release, CancellationToken token)
    {
        var exe = release.Exe!;
        try
        {
            string target = Path.Combine(DownloadFolder, $"update-{release.Version}.exe");
            // Nombre propio: una descarga recién cancelada puede tener aún el suyo abierto.
            string part = $"{target}.{Guid.NewGuid():N}.part";
            Storage(() =>
            {
                Directory.CreateDirectory(DownloadFolder);
                foreach (string other in Directory.GetFiles(DownloadFolder).Where(f => f != target)) TryDelete(other);
            });
            // Si ya se descargó y coincide, no se vuelve a bajar.
            if (!File.Exists(target) || !DownloadRules.Matches(target, exe.SizeBytes, exe.Sha256!))
            {
                try
                {
                    await Fetch(release, part, token).ConfigureAwait(false);
                    if (!DownloadRules.Matches(part, exe.SizeBytes, exe.Sha256!))
                    {
                        throw new UpdateException("El archivo descargado no coincide con el publicado y se ha borrado.");
                    }
                    Storage(() => File.Move(part, target, overwrite: true));
                }
                finally
                {
                    TryDelete(part);
                }
            }
            UpdateState ready = new(UpdateStage.Ready, release.Version.ToString(), release.Notes, exe.SizeBytes, 100);
            lock (_lock)
            {
                if (token.IsCancellationRequested) return;
                _verified = target;
                _state = ready;
            }
            Changed?.Invoke(ready);
        }
        catch (Exception e)
        {
            UpdateState failed = Failed(release, Describe(e).Problem);
            lock (_lock)
            {
                if (token.IsCancellationRequested) return;
                _state = failed;
            }
            Changed?.Invoke(failed);
        }
    }

    private async Task Fetch(ReleaseInfo release, string part, CancellationToken token)
    {
        var exe = release.Exe!;
        var url = new Uri(exe.Url);
        using var limit = CancellationTokenSource.CreateLinkedTokenSource(token);
        for (int hop = 0; hop <= MaxRedirects; hop++)
        {
            if (!DownloadRules.IsAllowed(url)) throw new UpdateException(BlockedHost);
            limit.CancelAfter(Silence);
            try
            {
                using var response = await Send(url, null, limit.Token).ConfigureAwait(false);
                if ((int)response.StatusCode is 301 or 302 or 303 or 307 or 308)
                {
                    var location = response.Headers.Location ?? throw new InvalidReleaseException();
                    url = new Uri(url, location);
                    continue;
                }
                if (response.StatusCode != HttpStatusCode.OK) throw HttpError(response.StatusCode);
                using var input = await response.Content.ReadAsStreamAsync(limit.Token).ConfigureAwait(false);
                // Los fallos al escribir son de almacenamiento, no de conexión.
                using var output = Storage(() => File.Create(part));
                var buffer = new byte[32 * 1024];
                long written = 0;
                int percent = 0;
                int read;
                while ((read = await input.ReadAsync(buffer, limit.Token).ConfigureAwait(false)) > 0)
                {
                    limit.CancelAfter(Silence);
                    written += read;
                    if (written > exe.SizeBytes) throw new InvalidReleaseException();
                    Storage(() => output.Write(buffer, 0, read));
                    int now = (int)(written * 100 / exe.SizeBytes);
                    if (now != percent) Progress(release, percent = now, token);
                }
                return;
            }
            catch (Exception e) when (e is HttpRequestException or IOException ||
                (e is OperationCanceledException && !token.IsCancellationRequested))
            {
                throw new UpdateException(Offline, offline: true);
            }
        }
        throw new InvalidReleaseException();
    }

    private void Progress(ReleaseInfo release, int percent, CancellationToken token)
    {
        UpdateState next = Downloading(release, percent);
        lock (_lock)
        {
            if (token.IsCancellationRequested || _state.Stage != UpdateStage.Downloading) return;
            _state = next;
        }
        Changed?.Invoke(next);
    }

    private void Set(UpdateState next)
    {
        lock (_lock) _state = next;
        Changed?.Invoke(next);
    }

    private static UpdateState Available(ReleaseInfo info) => new(
        UpdateStage.Available,
        info.Version.ToString(),
        info.Notes,
        info.Installable ? info.Exe!.SizeBytes : 0,
        PageUrl: info.Installable ? null : info.PageUrl);

    private static UpdateState Downloading(ReleaseInfo info, int percent) =>
        new(UpdateStage.Downloading, info.Version.ToString(), info.Notes, info.Exe!.SizeBytes, percent);

    private static UpdateState Failed(ReleaseInfo info, string problem) =>
        new(UpdateStage.Failed, info.Version.ToString(), info.Notes, info.Exe?.SizeBytes ?? 0, PageUrl: info.PageUrl, Problem: problem);

    private const string Offline = "Sin conexión. Revisa Internet e inténtalo de nuevo.";
    private const string BlockedHost = "La descarga apunta a un sitio no permitido y se ha detenido.";
    private const string NoStorage = "No hay espacio suficiente o no se pudo guardar el archivo.";

    private static UpdateException HttpError(HttpStatusCode code) => new((int)code switch
    {
        403 or 429 => "GitHub ha limitado las consultas. Inténtalo más tarde.",
        404 => "Todavía no hay versiones publicadas.",
        _ => $"GitHub respondió con un error ({(int)code}).",
    });

    private static (string Problem, bool Offline) Describe(Exception error) => error switch
    {
        UpdateException e => (e.Message, e.IsOffline),
        InvalidReleaseException => ("La respuesta de GitHub no es válida.", false),
        IOException or UnauthorizedAccessException => (NoStorage, false),
        _ => ("No se pudo completar la actualización.", false),
    };

    private static void Storage(Action action) => Storage(() =>
    {
        action();
        return true;
    });

    private static T Storage<T>(Func<T> action)
    {
        try
        {
            return action();
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            throw new UpdateException(NoStorage);
        }
    }

    private static void TryDelete(string file)
    {
        try
        {
            File.Delete(file);
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            // Se sobrescribirá o se borrará en otra ocasión.
        }
    }

    /// <summary>El mensaje es el texto que ve el usuario.</summary>
    private sealed class UpdateException(string message, bool offline = false) : Exception(message)
    {
        public bool IsOffline { get; } = offline;
    }
}
