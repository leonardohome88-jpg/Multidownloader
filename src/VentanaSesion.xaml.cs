using System.Windows;
using Microsoft.Web.WebView2.Core;

namespace MultiDownloaderPro;

/// <summary>Navegador interno para iniciar sesión en YouTube una sola vez.</summary>
public partial class VentanaSesion : Window
{
    private const string UrlLogin =
        "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Ddesktop%26next%3Dhttps%253A%252F%252Fwww.youtube.com%252F";

    public bool SesionIniciada { get; private set; }

    public VentanaSesion()
    {
        InitializeComponent();
        Loaded += async (_, _) => await IniciarAsync();
    }

    private async Task IniciarAsync()
    {
        try
        {
            await Web.EnsureCoreWebView2Async(await SesionYouTube.EntornoAsync());
            Web.CoreWebView2.NavigationCompleted += async (_, _) => await RevisarAsync();
            Web.CoreWebView2.NewWindowRequested += (_, e) =>
            {
                // ventanas emergentes de Google: abrirlas en la misma vista
                e.Handled = true;
                Web.CoreWebView2.Navigate(e.Uri);
            };
            TxtCargando.Visibility = Visibility.Collapsed;
            if (await SesionYouTube.HaySesionAsync(Web.CoreWebView2))
            {
                Web.CoreWebView2.Navigate("https://www.youtube.com/");
                MarcarIniciada();
            }
            else Web.CoreWebView2.Navigate(UrlLogin);
        }
        catch (Exception ex)
        {
            TxtCargando.Text = "No se pudo abrir el navegador interno.\n" +
                               "Instala «Microsoft Edge WebView2 Runtime» desde la página de Microsoft.\n\n" + ex.Message;
        }
    }

    private async Task RevisarAsync()
    {
        if (SesionIniciada || Web.CoreWebView2 == null) return;
        if (await SesionYouTube.HaySesionAsync(Web.CoreWebView2)) MarcarIniciada();
    }

    private void MarcarIniciada()
    {
        SesionIniciada = true;
        TxtTitulo.Text = "✔ Sesión iniciada en YouTube";
        TxtAyuda.Text = "Listo. Ya puedes cerrar esta ventana: el programa usará esta sesión y la mantendrá al día solo.";
        TxtBtnListo.Text = "Listo, cerrar";
    }

    private async void BtnListo_Click(object sender, RoutedEventArgs e)
    {
        if (!SesionIniciada && Web.CoreWebView2 != null)
            SesionIniciada = await SesionYouTube.HaySesionAsync(Web.CoreWebView2);
        DialogResult = SesionIniciada;
    }
}
