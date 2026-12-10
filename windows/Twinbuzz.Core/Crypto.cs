using System.Security.Cryptography;
using System.Text;

namespace Twinbuzz.Core;

/// <summary>AES-256-GCM. Wire format = base64(12-byte nonce ‖ ciphertext ‖ 16-byte tag), same as Java's GCM output.</summary>
public static class Crypto
{
    public static string Encrypt(byte[] key, string plain)
    {
        var nonce = RandomNumberGenerator.GetBytes(12);
        var data = Encoding.UTF8.GetBytes(plain);
        var ct = new byte[data.Length];
        var tag = new byte[16];
        using var aes = new AesGcm(key, 16);
        aes.Encrypt(nonce, data, ct, tag);
        return Convert.ToBase64String([.. nonce, .. ct, .. tag]);
    }

    /// <summary>Null for a wrong key, tampered or foreign data.</summary>
    public static string? Decrypt(byte[] key, string encoded)
    {
        try
        {
            var all = Convert.FromBase64String(encoded.Trim());
            if (all.Length < 12 + 16) return null;
            var nonce = all.AsSpan(0, 12);
            var ct = all.AsSpan(12, all.Length - 28);
            var tag = all.AsSpan(all.Length - 16, 16);
            var plain = new byte[ct.Length];
            using var aes = new AesGcm(key, 16);
            aes.Decrypt(nonce, ct, tag, plain);
            return Encoding.UTF8.GetString(plain);
        }
        catch
        {
            return null;
        }
    }
}
