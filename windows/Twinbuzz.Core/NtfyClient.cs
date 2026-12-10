using System.Net.Http.Headers;
using System.Text;
using System.Text.Json.Nodes;

namespace Twinbuzz.Core;

/// <summary>
/// Keeps one streaming connection to ntfy (GET /topic/json) and posts encrypted messages.
/// Reconnects with backoff and resumes after the last message id it saw.
/// </summary>
public sealed class NtfyClient : IDisposable
{
    private readonly HttpClient _stream = new() { Timeout = Timeout.InfiniteTimeSpan };
    private readonly HttpClient _post = new() { Timeout = TimeSpan.FromSeconds(20) };
    private readonly HashSet<string> _seen = [];
    private readonly Queue<string> _seenOrder = new();
    private CancellationTokenSource? _conn;
    private CancellationTokenSource? _life;

    /// <summary>Current server, code and resume point; read on every (re)connect.</summary>
    public Func<(string server, string? code, string? since)> Config { get; set; } = () => ("https://ntfy.sh", null, null);
    public Action<Payload>? OnMessage { get; set; }
    public Action<string>? OnMessageId { get; set; }
    public Action<string>? OnState { get; set; }
    public string State { get; private set; } = "stopped";

    public void Start()
    {
        _life = new CancellationTokenSource();
        _ = Task.Run(() => Loop(_life.Token));
    }

    /// <summary>Drop the current connection and reconnect now (code changed, network back…).</summary>
    public void Reconnect() => _conn?.Cancel();

    private void SetState(string s) { State = s; OnState?.Invoke(s); }

    private async Task Loop(CancellationToken life)
    {
        var backoff = TimeSpan.FromSeconds(1);
        while (!life.IsCancellationRequested)
        {
            var (server, code, since) = Config();
            if (code is null) { SetState("not paired"); await Delay(TimeSpan.FromSeconds(3), life); continue; }
            var key = Pairing.Key(code);
            var url = server.TrimEnd('/') + "/" + Pairing.Topic(code) + "/json" + (since is null ? "" : "?since=" + since);
            _conn = CancellationTokenSource.CreateLinkedTokenSource(life);
            try
            {
                SetState("connecting");
                using var resp = await _stream.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, _conn.Token);
                resp.EnsureSuccessStatusCode();
                SetState("connected");
                backoff = TimeSpan.FromSeconds(1);
                await using var s = await resp.Content.ReadAsStreamAsync(_conn.Token);
                using var reader = new StreamReader(s, Encoding.UTF8);
                while (!_conn.IsCancellationRequested)
                {
                    _conn.CancelAfter(TimeSpan.FromSeconds(90)); // ntfy keepalives arrive well within this
                    var line = await reader.ReadLineAsync(_conn.Token);
                    if (line is null) break;
                    if (Config().code != code) break;
                    Handle(line, key);
                }
            }
            catch (Exception) when (!life.IsCancellationRequested)
            {
                // connection dropped / timed out / cancelled for reconnect
            }
            catch (Exception) { break; }
            if (life.IsCancellationRequested) break;
            SetState("reconnecting");
            await Delay(backoff, life);
            backoff = TimeSpan.FromSeconds(Math.Min(backoff.TotalSeconds * 2, 30));
        }
        SetState("stopped");
    }

    private void Handle(string line, byte[] key)
    {
        if (string.IsNullOrWhiteSpace(line)) return;
        JsonObject o;
        try { o = JsonNode.Parse(line)!.AsObject(); } catch { return; }
        if (o["event"]?.GetValue<string>() != "message") return;
        var id = o["id"]?.GetValue<string>() ?? "";
        if (id.Length > 0)
        {
            OnMessageId?.Invoke(id);
            if (!_seen.Add(id)) return;
            _seenOrder.Enqueue(id);
            if (_seenOrder.Count > 500) _seen.Remove(_seenOrder.Dequeue());
        }
        var plain = Crypto.Decrypt(key, o["message"]?.GetValue<string>() ?? "");
        if (plain is null || Payload.FromJson(plain) is not { } p) return;
        if (DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() - p.Time > TimeSpan.FromHours(12).TotalMilliseconds) return;
        try { OnMessage?.Invoke(p); } catch { /* never let a bad message kill the stream */ }
    }

    /// <summary>Encrypts and posts [p] on the channel of [code]. Retries a few times.</summary>
    public async Task<bool> Send(string server, string code, Payload p)
    {
        var body = Crypto.Encrypt(Pairing.Key(code), p.ToJson());
        var url = server.TrimEnd('/') + "/" + Pairing.Topic(code);
        for (var attempt = 0; attempt < 5; attempt++)
        {
            try
            {
                using var content = new StringContent(body, Encoding.UTF8);
                content.Headers.ContentType = new MediaTypeHeaderValue("text/plain") { CharSet = "utf-8" };
                using var req = new HttpRequestMessage(HttpMethod.Post, url) { Content = content };
                req.Headers.Add("Firebase", "no");
                using var resp = await _post.SendAsync(req);
                if (resp.IsSuccessStatusCode) return true;
            }
            catch { }
            await Task.Delay(TimeSpan.FromSeconds(2 << attempt));
        }
        return false;
    }

    private static async Task Delay(TimeSpan t, CancellationToken ct)
    {
        try { await Task.Delay(t, ct); } catch (OperationCanceledException) { }
    }

    public void Dispose()
    {
        _life?.Cancel();
        _stream.Dispose();
        _post.Dispose();
    }
}
