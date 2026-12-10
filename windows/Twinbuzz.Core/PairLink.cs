namespace Twinbuzz.Core;

/// <summary>Pairing QR content, same as Android's PairLink: twinbuzz:pair?c=CODE&amp;n=NAME&amp;k=pc&amp;i=ID&amp;g=1</summary>
public record Link(string Code, string Name, string Kind, string Id, bool Group);

public static class PairLink
{
    private const string Prefix = "twinbuzz:pair?";

    public static string Build(string code, string name, string kind = "", string id = "", bool group = false)
    {
        var s = Prefix + "c=" + code.Replace("-", "") + "&n=" + Uri.EscapeDataString(name);
        if (kind.Length > 0) s += "&k=" + Uri.EscapeDataString(kind);
        if (id.Length > 0) s += "&i=" + Uri.EscapeDataString(id);
        if (group) s += "&g=1";
        return s;
    }

    public static Link? Parse(string text)
    {
        var t = text.Trim();
        if (!t.StartsWith(Prefix)) return null;
        var p = t[Prefix.Length..].Split('&')
            .Select(kv => kv.Split('=', 2)).Where(a => a.Length == 2 && a[0].Length > 0)
            .ToDictionary(a => a[0], a => Uri.UnescapeDataString(a[1].Replace('+', ' ')));
        if (!p.TryGetValue("c", out var c) || Pairing.Normalize(c) is not { } code) return null;
        var name = p.TryGetValue("n", out var n) && n.Trim().Length > 0 ? n : "Twin";
        return new Link(code, name, p.GetValueOrDefault("k", ""), p.GetValueOrDefault("i", ""), p.GetValueOrDefault("g") == "1");
    }
}
