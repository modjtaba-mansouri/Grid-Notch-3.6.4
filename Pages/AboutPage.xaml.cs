using System.Windows;
using System.Windows.Controls;

namespace EasyNotch.Pages;

public partial class AboutPage : UserControl, IPage
{
    readonly PageContext _ctx;

    public AboutPage(PageContext ctx)
    {
        InitializeComponent();
        _ctx = ctx;
        var v = System.Reflection.Assembly.GetExecutingAssembly().GetName().Version!;
        VersionText.Text = $"Version {v.ToString(3)}";
    }

    public void OnShown() { }
    public void OnTick() { }

    void Settings_Click(object sender, RoutedEventArgs e) => _ctx.GoTo("settings");
}
