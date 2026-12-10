using System;
using System.Security.Cryptography;
using System.Text;
using Microsoft.Toolkit.Uwp.Notifications;
using Twinbuzz.Core;

namespace Twinbuzz;

/// <summary>Windows toasts for mirrored notifications: app icon, per-app header (groups), same buttons, reply box.</summary>
public static class Toasts
{
    private static string Short(string s) =>
        Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(s)))[..16];

    public static void Show(Payload p)
    {
        var app = p.AppLabel.Length > 0 ? p.AppLabel : "Twinbuzz";
        var b = new ToastContentBuilder()
            .AddArgument("open", "1")
            // Header = one group per source app and phone in the notification centre
            .AddHeader(Short(p.From + "|" + p.Pkg), $"{app} · {p.DeviceName}", "open=1")
            .AddAppLogoOverride(new Uri(Icons.PathFor(p.Pkg)), ToastGenericAppLogoCrop.Circle)
            .AddText(p.Title.Length > 0 ? p.Title : app)
            .AddAttributionText("from " + p.DeviceName);
        if (p.Time > 0) b.AddCustomTimeStamp(DateTimeOffset.FromUnixTimeMilliseconds(p.Time).LocalDateTime);
        if (p.Text.Length > 0) b.AddText(p.Text);

        var hasInput = false;
        for (var i = 0; i < p.Actions.Count && i < 3; i++)
        {
            var a = p.Actions[i];
            if (a.Input && hasInput) continue; // Windows allows one text box per toast
            var btn = new ToastButton()
                .SetContent(a.Title)
                .AddArgument("act", "a")
                .AddArgument("key", p.Key)
                .AddArgument("idx", i)
                .AddArgument("to", p.From)
                .SetBackgroundActivation();
            if (a.Input)
            {
                b.AddInputTextBox("reply", a.Label.Length > 0 ? a.Label : a.Title);
                btn.SetTextBoxId("reply");
                hasInput = true;
            }
            b.AddButton(btn);
        }

        b.Show(t =>
        {
            t.Tag = Short(p.From + "|" + p.Key);
            t.Group = Short(p.From + "|" + p.Pkg);
        });
    }

    public static void Notice(string title, string text) =>
        new ToastContentBuilder()
            .AddAppLogoOverride(new Uri(Icons.Logo), ToastGenericAppLogoCrop.Circle)
            .AddText(title)
            .AddText(text)
            .Show();
}
