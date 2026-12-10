using System;
using System.Linq;
using System.Threading.Tasks;
using Twinbuzz.Core;

namespace Twinbuzz;

/// <summary>
/// This PC as a member of a Twinbuzz group: receives the phones' notifications, answers hellos,
/// follows join / re-key / remove messages. The protocol matches the Android app (ReceiverService.kt, Group.kt).
/// </summary>
public sealed class Twin : IDisposable
{
    public const string Kind = "pc";
    public Settings S { get; }
    private readonly NtfyClient _client = new();
    private readonly object _lock = new();

    public event Action? Changed;
    public event Action<string>? Paired;
    public event Action<Payload>? Notification;
    public event Action<string, string>? Notice; // title, text

    public Twin(Settings s) { S = s; }

    public string State => _client.State;
    public bool InGroup => S.Code is not null && (S.Devices.Count > 0 || S.Placeholder is not null);

    /// <summary>What our QR shows: the group code when in a group, otherwise our own pending code.</summary>
    public string QrText => PairLink.Build(S.Code ?? "", S.DeviceName, Kind, S.DeviceId, InGroup);

    public System.Collections.Generic.List<DeviceInfo> DevicesSnapshot()
    {
        lock (_lock) return S.Devices.Values.OrderBy(x => x.Kind != "phone").ThenBy(x => x.Name).ToList();
    }

    public string OthersLabel
    {
        get
        {
            var d = DevicesSnapshot();
            if (d.Count == 0) return S.Placeholder ?? "Not paired";
            return d.Count == 1 ? d[0].Name : $"{d[0].Name} + {d.Count - 1}";
        }
    }

    public void Start()
    {
        if (S.Code is null) NewPending();
        _client.Config = () => (S.Server, S.Code, S.LastMsgId ?? (S.PairedAt > 0 ? S.PairedAt.ToString() : null));
        _client.OnMessageId = id => { S.LastMsgId = id; S.Save(); };
        _client.OnState = _ => Changed?.Invoke();
        _client.OnMessage = Handle;
        _client.Start();
    }

    /// <summary>Not in any group: make a fresh code and wait for a phone to scan our QR.</summary>
    public void NewPending()
    {
        StartGroup(Pairing.NewCode(), null);
    }

    private void StartGroup(string code, string? placeholder)
    {
        lock (_lock) StartGroupLocked(code, placeholder);
    }

    private void StartGroupLocked(string code, string? placeholder)
    {
        S.Code = code;
        S.Placeholder = placeholder;
        S.Devices.Clear();
        S.LastMsgId = null;
        S.PairedAt = DateTimeOffset.UtcNow.ToUnixTimeSeconds() - 5;
        S.Save();
        _client.Reconnect();
        Changed?.Invoke();
    }

    private void Handle(Payload p)
    {
        lock (_lock) HandleLocked(p);
    }

    private void HandleLocked(Payload p)
    {
        var me = S.DeviceId;
        if (p.From == me) return;
        if (p.To.Length > 0 && p.To != me) return;

        if (p.Type is not ("lv" or "rm") && Upsert(p)) Paired?.Invoke(p.DeviceName);
        if (!p.IsFor(me)) return; // the sending phone switched this PC off

        switch (p.Type)
        {
            case "n":
            case "t":
                if (!S.Paused) Notification?.Invoke(p);
                break;
            case "i":
                if (p.Pkg.Length > 0 && p.Icon.Length > 0) Icons.Save(p.Pkg, p.Icon);
                break;
            case "h":
                Send(new Payload { Type = "ha", From = me, DeviceName = S.DeviceName, Kind = Kind, To = p.From });
                break;
            case "j":
                if (Pairing.Normalize(p.Code) is { } code)
                {
                    StartGroup(code, p.DeviceName);
                    Hello();
                }
                break;
            case "rk":
                if (Pairing.Normalize(p.Code) is { } newCode)
                {
                    if (p.Key.Length > 0) S.Devices.Remove(p.Key);
                    S.Code = newCode;
                    S.LastMsgId = null;
                    S.PairedAt = DateTimeOffset.UtcNow.ToUnixTimeSeconds() - 5;
                    S.Save();
                    _client.Reconnect();
                    Changed?.Invoke();
                }
                break;
            case "rm":
                NewPending();
                Notice?.Invoke("Removed from the group", "Show the QR again to pair this PC.");
                break;
            case "lv":
                if (S.Devices.Remove(p.From)) { S.Save(); Changed?.Invoke(); }
                break;
            case "r":
                if (!p.Ok) Notice?.Invoke("Not sent", $"It's no longer open on {p.DeviceName}.");
                break;
        }
    }

    /// <summary>Remember / refresh a group member. True if it was new.</summary>
    private bool Upsert(Payload p)
    {
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        S.Devices.TryGetValue(p.From, out var old);
        var kind = p.Kind.Length > 0 ? p.Kind : old?.Kind ?? "phone";
        if (old is not null && old.Name == p.DeviceName && old.Kind == kind && now - old.Seen < 60_000) return false;
        S.Devices[p.From] = new DeviceInfo(p.DeviceName, kind, now);
        if (old is null) S.Placeholder = null;
        S.Save();
        Changed?.Invoke();
        return old is null;
    }

    public void Send(Payload p)
    {
        var code = S.Code;
        if (code is null) return;
        _ = Task.Run(() => _client.Send(S.Server, code, p));
    }

    public void Hello() => Send(new Payload { Type = "h", From = S.DeviceId, DeviceName = S.DeviceName, Kind = Kind });

    public void SendTest() => Send(new Payload
    {
        Type = "t", From = S.DeviceId, DeviceName = S.DeviceName, AppLabel = "Twinbuzz",
        Title = "Test buzz", Text = "From " + S.DeviceName, Key = "test-" + DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
    });

    /// <summary>A button was pressed on a toast: ask the phone that owns the notification to press it.</summary>
    public void SendAction(string key, int idx, string reply, string to) => Send(new Payload
    {
        Type = "a", From = S.DeviceId, DeviceName = S.DeviceName, Key = key, Idx = idx, Reply = reply, To = to,
    });

    public void Leave()
    {
        if (InGroup) Send(new Payload { Type = "lv", From = S.DeviceId, DeviceName = S.DeviceName });
        NewPending();
    }

    public void Dispose() => _client.Dispose();
}
