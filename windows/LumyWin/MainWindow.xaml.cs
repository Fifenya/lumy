using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using Microsoft.Win32;

namespace LumyWin
{
    public partial class MainWindow : Window
    {
        private Remote _chat;
        private Api.Me _me;
        private readonly List<KeyValuePair<string, bool>> _hist = new List<KeyValuePair<string, bool>>();
        private bool _busy, _ready;
        private LumyInfo _file;
        private int _requests;
        private DateTime _lastRequest;
        private readonly System.Windows.Threading.DispatcherTimer _timer = new System.Windows.Threading.DispatcherTimer { Interval = TimeSpan.FromSeconds(15) };

        private static readonly string[][] Accents =
        {
            new[] { "#7C5CFF", "#4ECBFF" }, new[] { "#FF6B35", "#FFB627" }, new[] { "#4CAF50", "#8BC34A" },
            new[] { "#E91E63", "#FF5A6E" }, new[] { "#00B4D8", "#7C5CFF" }, new[] { "#B388FF", "#4ECBFF" }
        };

        public MainWindow()
        {
            InitializeComponent();
            RemoteStore.Load();
            Prefs.Load();
            ApplyPrefs();
            BuildSwatches();
            SizeSlider.Value = Prefs.FontSize;
            VersionText.Text = "v" + (typeof(MainWindow).Assembly.GetName().Version.ToString(3));
            RefreshLists();
            _ready = true;
            _timer.Tick += async (s, e) => { if (_chat != null && !_busy) await PingAsync(); };
            _timer.Start();
            if (App.StartupLink != null)
            {
                // запуск по ссылке-приглашению: открываем «Подключения» с заполненными полями
                NavConn.IsChecked = true;
                ConnUrl.Text = App.StartupLink;
            }
            else NavChat.IsChecked = true;
        }

        // ─── навигация ─────────────────────────────────────────────

        private void Nav_Checked(object sender, RoutedEventArgs e)
        {
            if (PageSet == null) return;
            PageChat.Visibility = NavChat.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
            PageConn.Visibility = NavConn.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
            PageFile.Visibility = NavFile.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
            PageSet.Visibility = NavSet.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
        }

        private static Brush Res(string key) { return (Brush)Application.Current.FindResource(key); }

        private void ApplyPrefs()
        {
            try
            {
                Application.Current.Resources["AccentAC"] = (Color)ColorConverter.ConvertFromString(Prefs.Accent);
                Application.Current.Resources["AccentBC"] = (Color)ColorConverter.ConvertFromString(Prefs.Accent2);
            }
            catch { }
            FontSize = Prefs.FontSize;
        }

        private void RefreshLists()
        {
            var keep = ConnList.SelectedItem as Remote;
            ConnList.ItemsSource = null;
            ConnList.ItemsSource = RemoteStore.Items;
            ChatRemotes.ItemsSource = null;
            ChatRemotes.ItemsSource = RemoteStore.Items;
            if (keep != null && RemoteStore.Items.Contains(keep)) ConnList.SelectedItem = keep;
        }

        // ─── чат ───────────────────────────────────────────────────

        private static string PermText(Api.Me m)
        {
            var sb = new StringBuilder();
            sb.Append(m.Chat ? "переписка: можно" : "переписка: нельзя");
            sb.Append("  ·  ");
            sb.Append(!m.Learn ? "обучение: нельзя" : m.Approval ? "обучение: с одобрением владельца" : "обучение: можно");
            if (m.Learn && m.Left >= 0) sb.Append("  ·  осталось сегодня " + m.Left);
            return sb.ToString();
        }

        private async void ChatRemotes_Changed(object sender, SelectionChangedEventArgs e)
        {
            _chat = ChatRemotes.SelectedItem as Remote;
            _me = null;
            Msgs.Children.Clear();
            _hist.Clear();
            if (_chat == null) { SetStatus(null, false); ActivityText.Text = ""; return; }
            _requests = 0;
            ActivityText.Text = "";
            var current = _chat;
            ChatTitle.Text = current.Name;
            ChatPerm.Foreground = Res("Dim");
            ChatPerm.Text = "Проверяю права…";
            try
            {
                var me = await Api.GetMe(current);
                if (current != _chat) return;
                _me = me;
                ChatPerm.Text = PermText(me);
                SetStatus("на связи · " + current.Name, true);
            }
            catch (Exception ex)
            {
                if (current != _chat) return;
                ChatPerm.Foreground = Res("Danger");
                ChatPerm.Text = "Нет связи: " + ex.Message;
                SetStatus("нет связи · " + current.Name, false);
            }
        }

        /// <summary>Строка состояния в боковой панели: точка и текст. null — подключение не выбрано.</summary>
        private void SetStatus(string text, bool online)
        {
            if (text == null)
            {
                StatusDot.Fill = Res("Dim");
                StatusText.Text = "нет подключения";
                return;
            }
            StatusDot.Fill = online ? new SolidColorBrush((Color)Application.Current.Resources["AccentBC"]) : Res("Danger");
            StatusText.Text = text;
        }

        private async Task PingAsync()
        {
            var current = _chat;
            if (current == null) return;
            try
            {
                var me = await Api.GetMe(current);
                if (current != _chat) return;
                _me = me;
                SetStatus("на связи · " + current.Name, true);
            }
            catch
            {
                if (current == _chat) SetStatus("нет связи · " + current.Name, false);
            }
        }

        private void AddBubble(string text, bool user, bool system = false, string question = null)
        {
            var tb = new TextBlock
            {
                Text = text, TextWrapping = TextWrapping.Wrap,
                Foreground = user ? Res("Bg") : system ? Res("Dim") : Res("Text")
            };
            var bubble = new Border
            {
                Child = tb, CornerRadius = new CornerRadius(12), Padding = new Thickness(14, 10, 14, 10), MaxWidth = 560,
                Background = user ? Res("AccentGrad") : system ? Brushes.Transparent : Res("Bg"),
                BorderBrush = Res("Line"), BorderThickness = new Thickness(user || system ? 0 : 1)
            };
            var holder = new StackPanel
            {
                HorizontalAlignment = user ? HorizontalAlignment.Right : HorizontalAlignment.Left,
                Margin = new Thickness(0, 0, 0, 10)
            };
            holder.Children.Add(bubble);

            if (!user && !system && question != null && _me != null && _me.Learn)
            {
                var link = new TextBlock
                {
                    Text = "Научить правильному", FontSize = 11, Foreground = Res("Dim"),
                    Cursor = Cursors.Hand, Margin = new Thickness(4, 4, 0, 0)
                };
                link.MouseEnter += (s, a) => link.Foreground = Res("AccentA");
                link.MouseLeave += (s, a) => link.Foreground = Res("Dim");
                link.MouseLeftButtonUp += async (s, a) => await TeachAsync(question);
                holder.Children.Add(link);
            }
            Msgs.Children.Add(holder);
            MsgScroll.ScrollToEnd();
        }

        private async Task TeachAsync(string question)
        {
            if (_chat == null) return;
            var answer = PromptWindow.Ask(this, "Как нужно было ответить?", "Правильный ответ");
            if (string.IsNullOrWhiteSpace(answer)) return;
            try
            {
                var status = await Api.Learn(_chat, question, answer.Trim());
                AddBubble(status == "pending" ? "Отправлено владельцу на одобрение." : "Lumy выучила.", false, true);
                _me = await Api.GetMe(_chat);
                ChatPerm.Text = PermText(_me);
            }
            catch (Exception ex) { AddBubble("Не принято: " + ex.Message, false, true); }
        }

        private async Task SendAsync()
        {
            var t = InputBox.Text.Trim();
            if (t.Length == 0 || _busy) return;
            if (_chat == null) { AddBubble("Сначала выбери подключение слева.", false, true); return; }
            InputBox.Clear();
            _hist.Add(new KeyValuePair<string, bool>(t, true));
            AddBubble(t, true);
            _busy = true;
            SendBtn.IsEnabled = false;
            ActivityText.Text = "запрос выполняется…";
            try
            {
                var a = await Api.Chat(_chat, _hist);
                _requests++;
                _lastRequest = DateTime.Now;
                SetStatus("на связи · " + _chat.Name, true);
                if (a.Trim().Length == 0) a = "…";
                _hist.Add(new KeyValuePair<string, bool>(a, false));
                AddBubble(a, false, false, t);
            }
            catch (Exception ex)
            {
                AddBubble("Ошибка: " + ex.Message, false, true);
                SetStatus("нет связи · " + _chat.Name, false);
            }
            finally
            {
                _busy = false; SendBtn.IsEnabled = true; InputBox.Focus();
                ActivityText.Text = _requests == 0 ? "" : "запросов: " + _requests + " · " + _lastRequest.ToString("HH:mm:ss");
            }
        }

        private async void Send_Click(object sender, RoutedEventArgs e) { await SendAsync(); }

        private async void Input_KeyDown(object sender, KeyEventArgs e)
        {
            if (e.Key == Key.Enter && (Keyboard.Modifiers & ModifierKeys.Shift) == 0)
            {
                e.Handled = true;
                await SendAsync();
            }
        }

        // ─── подключения ───────────────────────────────────────────

        private void ConnList_Changed(object sender, SelectionChangedEventArgs e)
        {
            var r = ConnList.SelectedItem as Remote;
            if (r == null) return;
            ConnName.Text = r.Name;
            ConnUrl.Text = r.Url;
            ConnKey.Text = r.Key;
        }

        private void ConnUrl_Changed(object sender, TextChangedEventArgs e)
        {
            var inv = RemoteStore.ParseInvite(ConnUrl.Text);
            if (inv == null) return;
            ConnName.Text = inv.Item1;
            ConnUrl.Text = inv.Item2;
            ConnKey.Text = inv.Item3;
        }

        private void ConnAdd_Click(object sender, RoutedEventArgs e)
        {
            if (ConnUrl.Text.Trim().Length == 0 || ConnKey.Text.Trim().Length == 0)
            {
                SetConnStatus("Нужны адрес и ключ.", true);
                return;
            }
            RemoteStore.Add(ConnName.Text, ConnUrl.Text, ConnKey.Text);
            ConnName.Clear(); ConnUrl.Clear(); ConnKey.Clear();
            RefreshLists();
            SetConnStatus("Подключение добавлено.", false);
        }

        private void ConnDel_Click(object sender, RoutedEventArgs e)
        {
            var r = ConnList.SelectedItem as Remote;
            if (r == null) { SetConnStatus("Выбери подключение в списке.", true); return; }
            if (MessageBox.Show(this, "Удалить «" + r.Name + "»?", "Lumy", MessageBoxButton.YesNo, MessageBoxImage.Question) != MessageBoxResult.Yes) return;
            RemoteStore.Remove(r);
            RefreshLists();
            SetConnStatus("Удалено.", false);
        }

        private async void ConnCheck_Click(object sender, RoutedEventArgs e)
        {
            var r = ConnList.SelectedItem as Remote ?? (ConnUrl.Text.Trim().Length > 0 && ConnKey.Text.Trim().Length > 0
                ? new Remote { Name = ConnName.Text, Url = RemoteStore.Normalize(ConnUrl.Text), Key = ConnKey.Text.Trim() }
                : null);
            if (r == null) { SetConnStatus("Выбери подключение или введи адрес и ключ.", true); return; }
            SetConnStatus("Проверяю…", false);
            try
            {
                var m = await Api.GetMe(r);
                SetConnStatus("Связь есть. Модель: " + m.Model + "\n" + PermText(m), false);
            }
            catch (Exception ex) { SetConnStatus("Нет связи: " + ex.Message, true); }
        }

        private void SetConnStatus(string text, bool error)
        {
            ConnStatus.Foreground = Res(error ? "Danger" : "Dim");
            ConnStatus.Text = text;
        }

        // ─── файл .lumy ────────────────────────────────────────────

        private void FileOpen_Click(object sender, RoutedEventArgs e)
        {
            var dlg = new OpenFileDialog { Filter = "Lumy (*.lumy)|*.lumy|Все файлы|*.*" };
            if (dlg.ShowDialog(this) != true) return;
            try
            {
                _file = LumyFile.Read(dlg.FileName);
                FileInfoText.Foreground = Res("Dim");
                FileInfoText.Text = "Подпись верна  ·  " + _file.Name + "  ·  параметров: " + LumyFile.ParamsLabel(_file.Params) +
                                "  ·  словарь: " + _file.Vocab + "  ·  шагов обучения: " + _file.Steps +
                                "  ·  записей памяти: " + _file.Memory.Count +
                                "  ·  " + (_file.Bytes / 1048576.0).ToString("0.0") + " МБ  ·  создан " + _file.Created.ToString("dd.MM.yyyy HH:mm");
                MemList.ItemsSource = _file.Memory;
                FileSaveBtn.IsEnabled = true;
            }
            catch (Exception ex)
            {
                _file = null;
                MemList.ItemsSource = null;
                FileSaveBtn.IsEnabled = false;
                FileInfoText.Foreground = Res("Danger");
                FileInfoText.Text = "Не открыт: " + ex.Message;
            }
        }

        private void FileSave_Click(object sender, RoutedEventArgs e)
        {
            if (_file == null) return;
            var dlg = new SaveFileDialog { Filter = "Текст (*.txt)|*.txt", FileName = _file.Name + "_память.txt" };
            if (dlg.ShowDialog(this) != true) return;
            var sb = new StringBuilder();
            foreach (var m in _file.Memory) { sb.AppendLine("[" + m.Title + "]"); sb.AppendLine(m.Body); sb.AppendLine(); }
            File.WriteAllText(dlg.FileName, sb.ToString(), new UTF8Encoding(true));
        }

        // ─── настройки ─────────────────────────────────────────────

        private void BuildSwatches()
        {
            foreach (var pair in Accents)
            {
                var a = pair[0]; var b = pair[1];
                var grad = new LinearGradientBrush((Color)ColorConverter.ConvertFromString(a), (Color)ColorConverter.ConvertFromString(b), 45);
                var sw = new Border
                {
                    Width = 38, Height = 38, CornerRadius = new CornerRadius(9), Background = grad,
                    Margin = new Thickness(0, 0, 10, 10), Cursor = Cursors.Hand
                };
                sw.MouseLeftButtonUp += (s, e) => { Prefs.Accent = a; Prefs.Accent2 = b; Prefs.Save(); ApplyPrefs(); };
                Swatches.Children.Add(sw);
            }
        }

        private void Size_Changed(object sender, RoutedPropertyChangedEventArgs<double> e)
        {
            if (!_ready) return;
            Prefs.FontSize = e.NewValue;
            Prefs.Save();
            ApplyPrefs();
        }

        private void OpenData_Click(object sender, RoutedEventArgs e)
        {
            Directory.CreateDirectory(Paths.Dir);
            Process.Start("explorer.exe", Paths.Dir);
        }
    }

    /// <summary>Маленькое окно с одним полем — для «Научить правильному».</summary>
    internal class PromptWindow : Window
    {
        private readonly TextBox _box = new TextBox { AcceptsReturn = true, TextWrapping = TextWrapping.Wrap, MinHeight = 90, Margin = new Thickness(0, 0, 0, 12) };
        public string Result;

        private PromptWindow(string title, string hint)
        {
            Title = title; Width = 460; SizeToContent = SizeToContent.Height; ResizeMode = ResizeMode.NoResize;
            WindowStartupLocation = WindowStartupLocation.CenterOwner;
            Background = Res("Panel"); Foreground = Res("Text"); FontFamily = new FontFamily("Segoe UI");

            var ok = new Button { Content = "Отправить", Style = (Style)Application.Current.FindResource("BtnPrimary"), IsDefault = false };
            var cancel = new Button { Content = "Отмена", Style = (Style)Application.Current.FindResource("Btn"), IsCancel = true };
            ok.Click += (s, e) => { Result = _box.Text; DialogResult = true; };

            var buttons = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right };
            buttons.Children.Add(ok);
            buttons.Children.Add(cancel);

            var root = new StackPanel { Margin = new Thickness(20) };
            root.Children.Add(new TextBlock { Text = hint, Foreground = Res("Dim"), Margin = new Thickness(0, 0, 0, 8) });
            root.Children.Add(_box);
            root.Children.Add(buttons);
            Content = root;
            Loaded += (s, e) => _box.Focus();
        }

        private static Brush Res(string key) { return (Brush)Application.Current.FindResource(key); }

        public static string Ask(Window owner, string title, string hint)
        {
            var w = new PromptWindow(title, hint) { Owner = owner };
            return w.ShowDialog() == true ? w.Result : null;
        }
    }
}
