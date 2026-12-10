using System;
using System.IO;
using System.Linq;
using System.Windows;
using SkiaSharp;

namespace Twinbuzz;

/// <summary>App icons sent by the phones (WebP), stored as PNG for Windows toasts.</summary>
public static class Icons
{
    private static readonly string Dir = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Twinbuzz", "icons");

    public static string Logo => Path.Combine(Dir, "_twinbuzz.png");

    /// <summary>Copies our own logo out of the exe so toasts can reference it as a file.</summary>
    public static void Init()
    {
        Directory.CreateDirectory(Dir);
        if (File.Exists(Logo)) return;
        var res = Application.GetResourceStream(new Uri("pack://application:,,,/Assets/logo.png"));
        if (res is null) return;
        using var f = File.Create(Logo);
        res.Stream.CopyTo(f);
    }

    private static string FileFor(string pkg) =>
        Path.Combine(Dir, new string(pkg.Select(c => char.IsLetterOrDigit(c) || c == '.' || c == '_' ? c : '_').ToArray()) + ".png");

    public static void Save(string pkg, string base64)
    {
        try
        {
            using var bmp = SKBitmap.Decode(Convert.FromBase64String(base64));
            if (bmp is null) return;
            using var img = SKImage.FromBitmap(bmp);
            using var png = img.Encode(SKEncodedImageFormat.Png, 100);
            File.WriteAllBytes(FileFor(pkg), png.ToArray());
        }
        catch { }
    }

    public static string PathFor(string pkg)
    {
        if (pkg.Length > 0)
        {
            var f = FileFor(pkg);
            if (File.Exists(f)) return f;
        }
        return Logo;
    }
}
