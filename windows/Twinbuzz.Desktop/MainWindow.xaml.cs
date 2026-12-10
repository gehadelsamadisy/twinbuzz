using System;
using System.ComponentModel;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using QRCoder;

namespace Twinbuzz;

public partial class MainWindow : Window
{
    private readonly Twin _twin;
    private bool _adding;
    private string? _qrFor;

    private App App => (App)Application.Current;

    public MainWindow(Twin twin)
    {
        _twin = twin;
        InitializeComponent();
        Refresh();
    }

    /// <summary>Closing only hides the window; Twinbuzz keeps running in the tray.</summary>
    protected override void OnClosing(CancelEventArgs e)
    {
        e.Cancel = true;
        _adding = false;
        Hide();
    }

    public void Refresh()
    {
        var s = _twin.S;
        var inGroup = _twin.InGroup;
        var devices = _twin.DevicesSnapshot();

        MeName.Text = s.DeviceName;
        TwinName.Text = inGroup ? _twin.OthersLabel : "Your phone";
        TwinCaption.Text = !inGroup ? "Not paired yet" : devices.Count > 1 ? "Your devices" : "Your twin";
        TwinDisc.Visibility = Lens.Visibility = inGroup ? Visibility.Visible : Visibility.Collapsed;
        TwinSlot.Visibility = inGroup ? Visibility.Collapsed : Visibility.Visible;

        Status.Text = _twin.State switch
        {
            "connected" when s.Paused => "Connected. Notifications are paused.",
            "connected" => inGroup ? "Connected. New notifications show up here." : "Connected. Waiting for your phone.",
            "connecting" => "Connecting…",
            "reconnecting" => "No connection. Trying again…",
            _ => "Starting…",
        };

        var showQr = !inGroup || _adding;
        QrBlock.Visibility = showQr ? Visibility.Visible : Visibility.Collapsed;
        PairedBlock.Visibility = inGroup ? Visibility.Visible : Visibility.Collapsed;
        AddButton.Content = _adding ? "Done" : "Add a device";
        LeaveButton.Visibility = inGroup ? Visibility.Visible : Visibility.Collapsed;
        if (showQr)
        {
            QrHint.Text = inGroup
                ? "Scan this with Twinbuzz on the new phone."
                : "Scan this with Twinbuzz on your phone. Already paired? Tap Add a device, then Scan.";
            CodeText.Text = s.Code ?? "";
            var text = _twin.QrText;
            if (text != _qrFor) { Qr.Source = MakeQr(text); _qrFor = text; }
        }

        var cobalt = (Brush)FindResource("Cobalt");
        var pink = (Brush)FindResource("Pink");
        DeviceList.ItemsSource = devices.Select(d => new
        {
            d.Name,
            Detail = (d.Kind == "pc" ? "Computer" : "Phone") + ", seen " + Ago(d.Seen),
            Dot = d.Kind == "pc" ? cobalt : pink,
        }).ToList();

        PauseBox.IsChecked = s.Paused;
        StartupBox.IsChecked = App.IsStartup();
    }

    private static string Ago(long ms)
    {
        var t = DateTimeOffset.UtcNow - DateTimeOffset.FromUnixTimeMilliseconds(ms);
        if (t.TotalMinutes < 2) return "just now";
        if (t.TotalHours < 1) return $"{(int)t.TotalMinutes} min ago";
        if (t.TotalDays < 1) return $"{(int)t.TotalHours} h ago";
        return $"{(int)t.TotalDays} d ago";
    }

    private static BitmapImage MakeQr(string text)
    {
        using var gen = new QRCodeGenerator();
        using var data = gen.CreateQrCode(text, QRCodeGenerator.ECCLevel.M);
        var png = new PngByteQRCode(data).GetGraphic(8, new byte[] { 0x15, 0x16, 0x4A, 0xFF }, new byte[] { 0xFF, 0xFF, 0xFF, 0xFF }, false);
        var img = new BitmapImage();
        img.BeginInit();
        img.CacheOption = BitmapCacheOption.OnLoad;
        img.StreamSource = new MemoryStream(png);
        img.EndInit();
        img.Freeze();
        return img;
    }

    private void Test_Click(object sender, RoutedEventArgs e)
    {
        _twin.SendTest();
        Status.Text = "Test buzz sent to " + _twin.OthersLabel + ".";
    }

    private void Add_Click(object sender, RoutedEventArgs e)
    {
        _adding = !_adding;
        Refresh();
    }

    private void Pause_Click(object sender, RoutedEventArgs e) => App.SetPaused(PauseBox.IsChecked == true);

    private void Startup_Click(object sender, RoutedEventArgs e) => App.SetStartup(StartupBox.IsChecked == true);

    private void Rename_Click(object sender, RoutedEventArgs e)
    {
        NameBox.Text = _twin.S.DeviceName;
        RenameBlock.Visibility = RenameBlock.Visibility == Visibility.Visible ? Visibility.Collapsed : Visibility.Visible;
        if (RenameBlock.Visibility == Visibility.Visible) { NameBox.Focus(); NameBox.SelectAll(); }
    }

    private void SaveName_Click(object sender, RoutedEventArgs e)
    {
        var name = NameBox.Text.Trim();
        if (name.Length > 0)
        {
            _twin.S.DeviceName = name;
            _twin.S.Save();
            if (_twin.InGroup) _twin.Hello();
        }
        RenameBlock.Visibility = Visibility.Collapsed;
        _qrFor = null;
        Refresh();
    }

    private void Leave_Click(object sender, RoutedEventArgs e)
    {
        var ok = MessageBox.Show(this, "This PC stops receiving notifications from " + _twin.OthersLabel + ".",
            "Leave the group?", MessageBoxButton.OKCancel, MessageBoxImage.None);
        if (ok != MessageBoxResult.OK) return;
        _adding = false;
        _twin.Leave();
        Refresh();
    }
}
