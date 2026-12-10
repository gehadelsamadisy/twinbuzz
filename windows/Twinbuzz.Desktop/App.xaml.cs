using System;
using System.Linq;
using System.Threading;
using Microsoft.Toolkit.Uwp.Notifications;
using Microsoft.Win32;
using WinForms = System.Windows.Forms;

namespace Twinbuzz;

/// <summary>Tray app: one instance per user, toasts for mirrored notifications, buttons sent back to the phone.</summary>
public partial class App : System.Windows.Application
{
    private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private Mutex? _mutex;
    private EventWaitHandle? _showSignal;
    private WinForms.NotifyIcon? _tray;
    private WinForms.ToolStripMenuItem? _pauseItem, _startupItem;
    private MainWindow? _window;

    public Twin Twin { get; private set; } = null!;

    protected override void OnStartup(System.Windows.StartupEventArgs e)
    {
        base.OnStartup(e);
        var user = Environment.UserName;
        _mutex = new Mutex(true, "Twinbuzz-" + user, out var first);
        _showSignal = new EventWaitHandle(false, EventResetMode.AutoReset, "Twinbuzz-show-" + user);
        if (!first)
        {
            // Already running: bring its window up and quit.
            if (!ToastNotificationManagerCompat.WasCurrentProcessToastActivated()) _showSignal.Set();
            Shutdown();
            return;
        }
        new Thread(() =>
        {
            while (_showSignal.WaitOne()) Dispatcher.BeginInvoke(ShowWindow);
        }) { IsBackground = true }.Start();

        Icons.Init();
        var s = Settings.Load();
        if (!s.StartupConfigured)
        {
            SetStartup(true);
            s.StartupConfigured = true;
            s.Save();
        }

        Twin = new Twin(s);
        Twin.Notification += Toasts.Show;
        Twin.Notice += Toasts.Notice;
        Twin.Paired += name => Toasts.Notice("Paired with " + name, "Its notifications will show up here.");
        Twin.Changed += () => Dispatcher.BeginInvoke(RefreshTray);

        ToastNotificationManagerCompat.OnActivated += OnToast;
        BuildTray();
        Twin.Start();
        if (Twin.InGroup) Twin.Hello();

        var tray = e.Args.Contains("--tray") || ToastNotificationManagerCompat.WasCurrentProcessToastActivated();
        if (!tray) ShowWindow();
    }

    private void OnToast(ToastNotificationActivatedEventArgsCompat e)
    {
        var args = ToastArguments.Parse(e.Argument);
        if (args.TryGetValue("act", out var act) && act == "a"
            && args.TryGetValue("key", out var key) && args.TryGetValue("to", out var to)
            && args.TryGetValue("idx", out var idxText) && int.TryParse(idxText, out var idx))
        {
            var reply = e.UserInput.TryGetValue("reply", out var r) ? r as string ?? "" : "";
            Twin.SendAction(key, idx, reply, to);
            return;
        }
        Dispatcher.BeginInvoke(ShowWindow);
    }

    public void ShowWindow()
    {
        _window ??= new MainWindow(Twin);
        _window.Show();
        if (_window.WindowState == System.Windows.WindowState.Minimized) _window.WindowState = System.Windows.WindowState.Normal;
        _window.Activate();
    }

    private void BuildTray()
    {
        var menu = new WinForms.ContextMenuStrip();
        menu.Items.Add("Open Twinbuzz", null, (_, _) => ShowWindow());
        menu.Items.Add("Send a test buzz", null, (_, _) => Twin.SendTest());
        menu.Items.Add(new WinForms.ToolStripSeparator());
        _pauseItem = new WinForms.ToolStripMenuItem("Pause notifications", null, (_, _) => SetPaused(!Twin.S.Paused));
        _startupItem = new WinForms.ToolStripMenuItem("Start with Windows", null, (_, _) => SetStartup(!IsStartup()));
        menu.Items.Add(_pauseItem);
        menu.Items.Add(_startupItem);
        menu.Items.Add(new WinForms.ToolStripSeparator());
        menu.Items.Add("Quit", null, (_, _) => Quit());

        _tray = new WinForms.NotifyIcon
        {
            Icon = System.Drawing.Icon.ExtractAssociatedIcon(Environment.ProcessPath!) ?? System.Drawing.SystemIcons.Application,
            ContextMenuStrip = menu,
            Visible = true,
        };
        _tray.MouseClick += (_, a) => { if (a.Button == WinForms.MouseButtons.Left) ShowWindow(); };
        RefreshTray();
    }

    public void RefreshTray()
    {
        if (_tray is null) return;
        _pauseItem!.Checked = Twin.S.Paused;
        _startupItem!.Checked = IsStartup();
        var text = Twin.InGroup ? "Twinbuzz: " + Twin.OthersLabel : "Twinbuzz: not paired";
        if (Twin.S.Paused) text += " (paused)";
        _tray.Text = text.Length > 63 ? text[..63] : text;
        _window?.Refresh();
    }

    public void SetPaused(bool paused)
    {
        Twin.S.Paused = paused;
        Twin.S.Save();
        RefreshTray();
    }

    public static bool IsStartup()
    {
        using var k = Registry.CurrentUser.OpenSubKey(RunKey);
        return k?.GetValue("Twinbuzz") is string;
    }

    public void SetStartup(bool on)
    {
        using var k = Registry.CurrentUser.CreateSubKey(RunKey);
        if (on) k.SetValue("Twinbuzz", $"\"{Environment.ProcessPath}\" --tray");
        else k.DeleteValue("Twinbuzz", false);
        if (_tray is not null) RefreshTray();
    }

    public void Quit()
    {
        if (_tray is not null) { _tray.Visible = false; _tray.Dispose(); }
        Twin.Dispose();
        Shutdown();
    }

    protected override void OnExit(System.Windows.ExitEventArgs e)
    {
        _mutex?.Dispose();
        base.OnExit(e);
    }
}
