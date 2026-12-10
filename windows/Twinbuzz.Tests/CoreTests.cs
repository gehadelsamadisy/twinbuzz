using Twinbuzz.Core;
using Xunit;

namespace Twinbuzz.Tests;

public class CoreTests
{
    // Same values are asserted by the Android tests (PairingCryptoTest.sharedVectorMatchesWindows).
    [Fact]
    public void SharedVectorMatchesAndroid()
    {
        Assert.Equal("tb9043147b11638488b224e88f993060", Pairing.Topic("K7QM-X2PD-9WFA"));
        Assert.Equal("16459c3c931bbfbbaa03c1a0b095a5a1bfd3615b6ddcc50066ea308e121e9580",
            Convert.ToHexString(Pairing.Key("K7QM-X2PD-9WFA")).ToLowerInvariant());
    }

    [Fact]
    public void CodesNormalize()
    {
        Assert.Equal("K7QM-X2PD-9WFA", Pairing.Normalize(" k7qm x2pd-9wfa "));
        Assert.Null(Pairing.Normalize("K7QM-X2PD"));
        Assert.Matches("^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$", Pairing.NewCode());
    }

    [Fact]
    public void EncryptDecryptRoundTrip()
    {
        var key = Pairing.Key("K7QM-X2PD-9WFA");
        var msg = "WhatsApp · Ahmed: مرحبا 👋";
        var enc = Crypto.Encrypt(key, msg);
        Assert.Equal(msg, Crypto.Decrypt(key, enc));
        Assert.Null(Crypto.Decrypt(Pairing.Key("K7QM-X2PD-9WFB"), enc));
        Assert.Null(Crypto.Decrypt(key, "not base64 !!"));
    }

    [Fact]
    public void PayloadRoundTrip()
    {
        var p = new Payload
        {
            Type = "n", From = "id1", DeviceName = "Pixel 7", Pkg = "com.whatsapp", AppLabel = "WhatsApp",
            Title = "Ahmed", Text = "hi", Key = "0|com.whatsapp|1", Actions = [new Act("Reply", true, "Reply"), new Act("Mark as read", false, "")],
            To = "pc1",
        };
        var back = Payload.FromJson(p.ToJson())!;
        Assert.Equal(p.Title, back.Title);
        Assert.Equal(2, back.Actions.Count);
        Assert.True(back.Actions[0].Input);
        Assert.Equal("pc1", back.To);
    }

    [Fact]
    public void ParsesAndroidStyleJson()
    {
        // As produced by Android's org.json (escaped slashes, numbers, booleans)
        var json = "{\"v\":2,\"type\":\"r\",\"from\":\"a\",\"dev\":\"Galaxy A52\",\"time\":1765370000000,\"key\":\"0|x\\/y\",\"ok\":false,\"to\":\"pc\"}";
        var p = Payload.FromJson(json)!;
        Assert.Equal("r", p.Type);
        Assert.False(p.Ok);
        Assert.Equal("0|x/y", p.Key);
    }

    [Fact]
    public void SwitchedOffDevicesIgnoreNotifications()
    {
        var json = "{\"v\":2,\"type\":\"n\",\"from\":\"a\",\"dev\":\"Galaxy A52\",\"time\":1,\"skip\":[\"pc1\"]}";
        var p = Payload.FromJson(json)!;
        Assert.False(p.IsFor("pc1"));
        Assert.True(p.IsFor("phone2"));
        Assert.Equal(new[] { "pc1" }, Payload.FromJson(p.ToJson())!.Skip);
        Assert.True((p with { Type = "h" }).IsFor("pc1")); // only notifications are skipped
        Assert.False(new Payload { Type = "a", From = "x", To = "other" }.IsFor("pc1"));
    }

    [Fact]
    public void LongTextIsTrimmedToFit()
    {
        var p = new Payload { From = "a", DeviceName = "d", Text = new string('x', 10000) };
        Assert.True(System.Text.Encoding.UTF8.GetByteCount(p.ToJson()) <= 2800);
    }

    [Fact]
    public void PairLinkMatchesAndroidFormat()
    {
        var l = PairLink.Parse("twinbuzz:pair?c=K7QMX2PD9WFA&n=Galaxy+A52+%28Sara%27s%29&k=phone&i=id-1&g=1")!;
        Assert.Equal(new Link("K7QM-X2PD-9WFA", "Galaxy A52 (Sara's)", "phone", "id-1", true), l);
        var mine = PairLink.Parse(PairLink.Build("AAAA-BBBB-CCCC", "OFFICE PC", "pc", "pc-1"))!;
        Assert.Equal("OFFICE PC", mine.Name);
        Assert.False(mine.Group);
    }
}
