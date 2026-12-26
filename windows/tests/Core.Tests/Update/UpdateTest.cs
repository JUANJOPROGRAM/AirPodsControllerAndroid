using System.Net;
using System.Text;
using System.Text.Json;
using ControlAirPods.Core.Update;

namespace ControlAirPods.Core.Tests.Update;

public sealed class UpdateTest : IDisposable
{
    private const string Hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private const string ExeUrl = ReleaseParser.ReleasesUrl + "/download/pc-v0.2.0/ControlAirPods-PC-0.2.0.exe";

    private readonly string _folder = Directory.CreateTempSubdirectory("act").FullName;

    public void Dispose() => Directory.Delete(_folder, recursive: true);

    private static object Release(string tag = "pc-v0.2.0", bool prerelease = false, bool draft = false,
        string? digest = "sha256:" + Hash, string asset = "ControlAirPods-PC-0.2.0.exe") => new
    {
        tag_name = tag,
        draft,
        prerelease,
        html_url = $"{ReleaseParser.ReleasesUrl}/tag/{tag}",
        body = "## Cambios\r\n- **Nuevo**",
        assets = new[] { new { name = asset, browser_download_url = ExeUrl, size = 3, digest } },
    };

    private static string List(params object[] releases) => JsonSerializer.Serialize(releases);

    private sealed class Fake(Func<HttpRequestMessage, HttpResponseMessage> answer) : HttpMessageHandler
    {
        public List<Uri> Requests { get; } = [];

        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            Requests.Add(request.RequestUri!);
            return Task.FromResult(answer(request));
        }
    }

    private static HttpResponseMessage Ok(string text) => new(HttpStatusCode.OK) { Content = new StringContent(text) };

    private static HttpResponseMessage Redirect(string to)
    {
        var response = new HttpResponseMessage(HttpStatusCode.Found);
        response.Headers.Location = new Uri(to);
        return response;
    }

    private static Fake Server(string list, Func<HttpRequestMessage, HttpResponseMessage>? download = null) =>
        new(r => r.RequestUri!.Host == "api.github.com" ? Ok(list) : (download ?? (_ => Ok("abc")))(r));

    private UpdateService Service(HttpMessageHandler handler, string installed = "0.1.0", string? process = null, Action<string>? launch = null) =>
        new(new Settings(_folder), installed, handler, process, launch ?? (_ => Assert.Fail("No debía abrir nada")));

    [Fact]
    public void AlLimpiarSoloQuedaLaCarpetaDeLaVersionEnUso()
    {
        string root = Directory.CreateTempSubdirectory().FullName;
        try
        {
            string current = Directory.CreateDirectory(Path.Combine(root, ".net", "ControlAirPods-PC-1.0.0", "nueva")).FullName;
            string old = Directory.CreateDirectory(Path.Combine(root, ".net", "ControlAirPods-PC-1.0.0", "vieja")).FullName;
            string other = Directory.CreateDirectory(Path.Combine(root, ".net", "OtraApp")).FullName;
            UpdateService.RemoveOldExtractions(current + Path.DirectorySeparatorChar);
            Assert.True(Directory.Exists(current) && Directory.Exists(other));
            Assert.False(Directory.Exists(old));

            // Fuera de esa estructura no se toca nada.
            UpdateService.RemoveOldExtractions(other);
            Assert.True(Directory.Exists(current));
        }
        finally
        {
            Directory.Delete(root, true);
        }
    }

    [Fact]
    public void ComparaVersionesComoNumeros()
    {
        static AppVersion V(string text) => AppVersion.Parse(text)!;
        Assert.True(V("0.10.0").CompareTo(V("0.9.0")) > 0);
        Assert.True(V("v1.0.0").CompareTo(V("0.99.99")) > 0);
        Assert.True(V("0.2.1").CompareTo(V("0.2")) > 0);
        Assert.Equal(V("v0.2.0"), V("0.2"));
        Assert.Equal("0.2.0", V("V0.2.0").ToString());
        foreach (var text in new[] { "", "v", "latest", "1.0-beta", "1..0", "1.2.3.4.5", "99999999999" }) Assert.Null(AppVersion.Parse(text));
    }

    [Fact]
    public void LeeUnaVersionCompleta()
    {
        var info = ReleaseParser.Newest(List(Release()))!;
        Assert.Equal(AppVersion.Parse("0.2.0"), info.Version);
        Assert.Equal("Cambios\n- Nuevo", info.Notes);
        Assert.Equal(new ExeAsset(ExeUrl, 3, Hash), info.Exe);
        Assert.Equal(ReleaseParser.ReleasesUrl + "/tag/pc-v0.2.0", info.PageUrl);
        Assert.True(info.Installable);
    }

    [Fact]
    public void EligeLaMayorDePcYNuncaLaDeAndroid()
    {
        var info = ReleaseParser.Newest(List(
            Release("v2.1.2"), Release("pc-v1.2.0"), Release("pc-v1.10.0"), Release("pc-v3.0.0", draft: true),
            Release("pc-v4.0.0", prerelease: true), Release("pc-vnightly"), Release("pc-v1.9.0")))!;
        Assert.Equal("1.10.0", info.Version.ToString());
        Assert.Null(ReleaseParser.Newest(List(Release("v2.1.2", asset: "app.apk"))));
        Assert.Null(ReleaseParser.Newest("[]"));
    }

    [Fact]
    public async Task UnaVersionDeAndroidNoSeOfrece()
    {
        var service = Service(Server(List(Release("v2.1.2"))));
        await service.CheckAsync(automatic: false);
        Assert.Equal(UpdateStage.UpToDate, service.State.Stage);
    }

    [Fact]
    public async Task SinResumenNoSeDescarga()
    {
        foreach (var digest in new[] { null, "md5:abc", "sha256:abc" })
        {
            var server = Server(List(Release(digest: digest)));
            var service = Service(server);
            await service.CheckAsync(automatic: false);
            await service.DownloadAsync();
            Assert.Equal(UpdateStage.Available, service.State.Stage);
            Assert.Equal(0, service.State.SizeBytes);
            Assert.NotNull(service.State.PageUrl);
            Assert.Single(server.Requests);
        }
    }

    [Fact]
    public void RechazaRespuestasDanadas()
    {
        foreach (var json in new[] { "", "<html>", "{}", "[{}]", "[1]", """[{"tag_name":"pc-v1","assets":[1]}]""", List(Release())[..^5] })
        {
            Assert.Throws<InvalidReleaseException>(() => ReleaseParser.Newest(json));
        }
    }

    [Fact]
    public void SoloAdmiteGitHubPorHttps()
    {
        foreach (var url in new[]
        {
            ExeUrl, "https://objects.githubusercontent.com/a?x=1",
            "https://release-assets.githubusercontent.com/a", "https://GitHub.com:443/a",
        }) Assert.True(DownloadRules.IsAllowedUrl(url), url);
        foreach (var url in new[]
        {
            "http://github.com/a", "https://github.com.evil.com/a", "https://evilgithubusercontent.com/a",
            "https://githubusercontent.com/a", "https://api.github.com/a", "https://github.com@evil.com/a",
            "https://evil.com@github.com/a", "https://github.com:8443/a", "https://evil.com/github.com",
            "file:///c:/a.exe", "no es una url",
        }) Assert.False(DownloadRules.IsAllowedUrl(url), url);
    }

    [Fact]
    public void ComprobacionDeTamanoYSha256()
    {
        string file = Path.Combine(_folder, "sha.bin");
        File.WriteAllText(file, "abc");
        Assert.Equal(Hash, DownloadRules.Sha256(file));
        Assert.True(DownloadRules.Matches(file, 3, Hash.ToUpperInvariant()));
        Assert.False(DownloadRules.Matches(file, 4, Hash));
        Assert.False(DownloadRules.Matches(file, 3, new string('0', 64)));
        File.Delete(file);
        Assert.False(DownloadRules.Matches(file, 3, Hash));
    }

    [Fact]
    public async Task UnaRedireccionAOtroSitioSeDetiene()
    {
        var server = Server(List(Release()), _ => Redirect("https://example.com/malo.exe"));
        var service = Service(server);
        await service.CheckAsync(automatic: false);
        await service.DownloadAsync();
        Assert.Equal(UpdateStage.Failed, service.State.Stage);
        Assert.Contains("no permitido", service.State.Problem);
        Assert.DoesNotContain(server.Requests, u => u.Host == "example.com");
    }

    [Fact]
    public async Task UnResumenQueNoCoincideBorraElArchivo()
    {
        var service = Service(Server(List(Release()), _ => Ok("abd")));
        await service.CheckAsync(automatic: false);
        await service.DownloadAsync();
        Assert.Equal(UpdateStage.Failed, service.State.Stage);
        Assert.Contains("no coincide", service.State.Problem);
        Assert.Empty(Directory.GetFiles(Path.Combine(_folder, "actualizacion")));
    }

    [Fact]
    public async Task LaBusquedaAutomaticaCallaYEsperaDoceHoras()
    {
        var server = new Fake(_ => new HttpResponseMessage(HttpStatusCode.Forbidden));
        var service = Service(server);
        await service.CheckAsync(automatic: true);
        Assert.Equal(UpdateStage.Idle, service.State.Stage);
        await service.CheckAsync(automatic: true);
        Assert.Single(server.Requests);
        await service.CheckAsync(automatic: false);
        Assert.Equal(UpdateStage.Failed, service.State.Stage);
        Assert.Contains("limitado", service.State.Problem);
    }

    [Fact]
    public async Task DescargaSiguiendoRedireccionesEInstala()
    {
        string process = Path.Combine(_folder, "App.exe");
        File.WriteAllText(process, "viejo");
        string? launched = null;
        var server = Server(List(Release()), r => r.RequestUri!.Host == "github.com"
            ? Redirect("https://release-assets.githubusercontent.com/a")
            : Ok("abc"));
        var service = Service(server, process: process, launch: p => launched = p);
        await service.CheckAsync(automatic: false);
        await service.DownloadAsync();
        Assert.Equal(UpdateStage.Ready, service.State.Stage);
        Assert.True(service.Install());
        Assert.Equal(process, launched);
        Assert.Equal("abc", File.ReadAllText(process));
        Assert.Equal("viejo", File.ReadAllText(process + ".anterior"));
        Assert.True(ExecutableSwap.RemoveBackup(process));
        Assert.False(File.Exists(process + ".anterior"));
    }

    [Fact]
    public async Task SiElArchivoCambiaAntesDeInstalarNoSeInstala()
    {
        string process = Path.Combine(_folder, "App.exe");
        File.WriteAllText(process, "viejo");
        var service = Service(Server(List(Release())), process: process);
        await service.CheckAsync(automatic: false);
        await service.DownloadAsync();
        File.WriteAllText(Path.Combine(_folder, "actualizacion", "update-0.2.0.exe"), "abd");
        Assert.False(service.Install());
        Assert.Equal(UpdateStage.Failed, service.State.Stage);
        Assert.Equal("viejo", File.ReadAllText(process));
    }

    [Theory]
    [InlineData("dotnet.exe")]
    [InlineData("app.dll")]
    public async Task FueraDelEjecutablePropioNoHaceNada(string name)
    {
        string process = Path.Combine(_folder, name);
        File.WriteAllText(process, "viejo");
        var service = Service(Server(List(Release())), process: process);
        await service.CheckAsync(automatic: false);
        await service.DownloadAsync();
        Assert.False(service.Install());
        Assert.Equal("viejo", File.ReadAllText(process));
        Assert.Equal(UpdateStage.Ready, service.State.Stage);
    }

    [Fact]
    public void SiNoSePuedeAbrirSeDeshaceElCambio()
    {
        string current = Path.Combine(_folder, "App.exe");
        string downloaded = Path.Combine(_folder, "nuevo.bin");
        File.WriteAllText(current, "viejo");
        File.WriteAllBytes(downloaded, Encoding.ASCII.GetBytes("nuevo"));
        Assert.Throws<InvalidOperationException>(() =>
            ExecutableSwap.Replace(current, downloaded, _ => true, _ => throw new InvalidOperationException()));
        Assert.Equal("viejo", File.ReadAllText(current));
        Assert.False(File.Exists(current + ".anterior"));
        Assert.False(File.Exists(current + ".nuevo"));
    }
}
