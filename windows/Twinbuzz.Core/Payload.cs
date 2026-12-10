using System.Text;
using System.Text.Json.Nodes;

namespace Twinbuzz.Core;

/// <summary>One button of the original notification.</summary>
public record Act(string Title, bool Input, string Label);

/// <summary>
/// The message format shared with Android (Payload.kt). Short JSON field names on purpose.
/// Types: n notification, t test, i icon, h hello, ha hello answer, a action, r action result,
/// j join (code), rk new code (key = removed device), rm removed, lv leaving.
/// </summary>
public record Payload
{
    public string Type { get; init; } = "n";
    public string From { get; init; } = "";
    public string DeviceName { get; init; } = "";
    public string Pkg { get; init; } = "";
    public string AppLabel { get; init; } = "";
    public string Title { get; init; } = "";
    public string Text { get; init; } = "";
    public string Key { get; init; } = "";
    public long Time { get; init; } = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
    public IReadOnlyList<Act> Actions { get; init; } = [];
    public int Idx { get; init; } = -1;
    public string Reply { get; init; } = "";
    public bool Ok { get; init; } = true;
    public string Icon { get; init; } = "";
    public string To { get; init; } = "";
    public string Kind { get; init; } = "";
    public string Code { get; init; } = "";
    /// <summary>Devices the sender switched off: they ignore its notifications (n, t).</summary>
    public IReadOnlyList<string> Skip { get; init; } = [];

    /// <summary>False when the message is addressed to another device, or the sender switched this one off.</summary>
    public bool IsFor(string deviceId) =>
        (To.Length == 0 || To == deviceId) && !(Type is "n" or "t" && Skip.Contains(deviceId));

    public string ToJson(int maxBytes = 2800)
    {
        var title = Title.Length > 300 ? Title[..300] : Title;
        var body = Text.Length > 4000 ? Text[..4000] : Text;
        while (true)
        {
            var o = new JsonObject
            {
                ["v"] = 2, ["type"] = Type, ["from"] = From, ["dev"] = DeviceName, ["time"] = Time,
            };
            void Put(string k, string v) { if (v.Length > 0) o[k] = v; }
            Put("pkg", Pkg); Put("app", AppLabel); Put("title", title); Put("text", body); Put("key", Key);
            if (Actions.Count > 0)
            {
                var arr = new JsonArray();
                foreach (var a in Actions) arr.Add(new JsonObject { ["t"] = a.Title, ["in"] = a.Input, ["l"] = a.Label });
                o["acts"] = arr;
            }
            if (Idx >= 0) o["idx"] = Idx;
            Put("reply", Reply.Length > 1000 ? Reply[..1000] : Reply);
            if (!Ok) o["ok"] = false;
            Put("icon", Icon); Put("to", To); Put("kind", Kind); Put("code", Code);
            if (Skip.Count > 0) { var sk = new JsonArray(); foreach (var id in Skip) sk.Add(id); o["skip"] = sk; }
            var json = o.ToJsonString();
            if (Encoding.UTF8.GetByteCount(json) <= maxBytes || body.Length == 0) return json;
            body = body[..(int)(body.Length * 0.8)].TrimEnd() + "…";
            if (body.Length <= 1) body = "";
        }
    }

    public static Payload? FromJson(string s)
    {
        try
        {
            var o = JsonNode.Parse(s)!.AsObject();
            string Str(string k, string d = "") => o[k]?.GetValue<string>() ?? d;
            var acts = new List<Act>();
            if (o["acts"] is JsonArray arr)
                foreach (var a in arr.OfType<JsonObject>())
                    acts.Add(new Act(a["t"]?.GetValue<string>() ?? "", a["in"]?.GetValue<bool>() ?? false, a["l"]?.GetValue<string>() ?? ""));
            return new Payload
            {
                Type = Str("type", "n"),
                From = o["from"]!.GetValue<string>(),
                DeviceName = Str("dev", "Device"),
                Pkg = Str("pkg"), AppLabel = Str("app"), Title = Str("title"), Text = Str("text"), Key = Str("key"),
                Time = o["time"]?.GetValue<long>() ?? DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                Actions = acts,
                Idx = o["idx"]?.GetValue<int>() ?? -1,
                Reply = Str("reply"),
                Ok = o["ok"]?.GetValue<bool>() ?? true,
                Icon = Str("icon"), To = Str("to"), Kind = Str("kind"), Code = Str("code"),
                Skip = o["skip"] is JsonArray sa ? sa.Select(x => x?.GetValue<string>() ?? "").ToList() : [],
            };
        }
        catch
        {
            return null;
        }
    }
}
