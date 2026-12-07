using System.Linq;
using System.Windows;

namespace LumyWin
{
    public partial class App : Application
    {
        /// <summary>Ссылка lumy://join?…, с которой запустили программу (нажатие на приглашение).</summary>
        public static string StartupLink;

        protected override void OnStartup(StartupEventArgs e)
        {
            StartupLink = e.Args.FirstOrDefault(a => a.StartsWith("lumy:", System.StringComparison.OrdinalIgnoreCase));
            base.OnStartup(e);
        }
    }
}
