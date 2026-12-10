using System.Security.Cryptography;
using System.Text;

namespace Twinbuzz.Core;

/// <summary>
/// Same rules as the Android app (Pairing.kt): a 12-character code is the group's only secret.
/// The ntfy topic and the AES key are both derived from it.
/// </summary>
public static class Pairing
{
    public const string Alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private const int Length = 12;
    private static readonly byte[] Salt = Encoding.UTF8.GetBytes("twinbuzz-key-v1");
    private const int Iterations = 100_000;

    public static string NewCode()
    {
        var sb = new StringBuilder(Length);
        for (var i = 0; i < Length; i++) sb.Append(Alphabet[RandomNumberGenerator.GetInt32(Alphabet.Length)]);
        return Format(sb.ToString());
    }

    /// <summary>Accepts any casing, spaces or dashes; null if invalid.</summary>
    public static string? Normalize(string input)
    {
        var raw = new string(input.ToUpperInvariant().Where(c => Alphabet.Contains(c)).ToArray());
        return raw.Length == Length ? Format(raw) : null;
    }

    private static string Format(string raw) => $"{raw[..4]}-{raw[4..8]}-{raw[8..12]}";

    public static string Topic(string code)
    {
        var hash = SHA256.HashData(Encoding.UTF8.GetBytes("twinbuzz-topic:" + code));
        return "tb" + Convert.ToHexString(hash).ToLowerInvariant()[..30];
    }

    private static (string code, byte[] key)? _cached;
    private static readonly object Lock = new();

    /// <summary>32-byte AES key (PBKDF2-SHA256, slow on purpose, cached per code).</summary>
    public static byte[] Key(string code)
    {
        lock (Lock)
        {
            if (_cached is { } c && c.code == code) return c.key;
            var key = Rfc2898DeriveBytes.Pbkdf2(Encoding.UTF8.GetBytes(code), Salt, Iterations, HashAlgorithmName.SHA256, 32);
            _cached = (code, key);
            return key;
        }
    }
}
