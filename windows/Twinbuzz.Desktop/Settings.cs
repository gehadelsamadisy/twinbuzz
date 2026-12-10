using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace Twinbuzz;

public record DeviceInfo(string Name, string Kind, long Seen);

/// <summary>Stored in %APPDATA%\Twinbuzz\settings.json. The pairing code is encrypted for the current Windows user (DPAPI).</summary>
public sealed class Settings
{
    public static readonly string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Twinbuzz");
    private static readonly string FilePath = Path.Combine(Dir, "settings.json");
    private static readonly object Lock = new();

    public string DeviceId { get; set; } = Guid.NewGuid().ToString();
    public string DeviceName { get; set; } = Environment.MachineName;
    public string? CodeProtected { get; set; }
    public string Server { get; set; } = "https://ntfy.sh";
    public string? LastMsgId { get; set; }
    public long PairedAt { get; set; }
    /// <summary>Name from the device that brought us in, until its hello answer arrives.</summary>
    public string? Placeholder { get; set; }
    public Dictionary<string, DeviceInfo> Devices { get; set; } = new();
    public bool Paused { get; set; }
    public bool StartupConfigured { get; set; }

    [JsonIgnore]
    public string? Code
    {
        get
        {
            if (CodeProtected is null) return null;
            try
            {
                return Encoding.UTF8.GetString(ProtectedData.Unprotect(Convert.FromBase64String(CodeProtected), null, DataProtectionScope.CurrentUser));
            }
            catch { return null; }
        }
        set => CodeProtected = value is null ? null
            : Convert.ToBase64String(ProtectedData.Protect(Encoding.UTF8.GetBytes(value), null, DataProtectionScope.CurrentUser));
    }

    public static Settings Load()
    {
        try
        {
            if (File.Exists(FilePath))
                return JsonSerializer.Deserialize<Settings>(File.ReadAllText(FilePath)) ?? new Settings();
        }
        catch { }
        return new Settings();
    }

    public void Save()
    {
        lock (Lock)
        {
            Directory.CreateDirectory(Dir);
            var tmp = FilePath + ".tmp";
            File.WriteAllText(tmp, JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true }));
            File.Move(tmp, FilePath, true);
        }
    }
}
