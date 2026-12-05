using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Net;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Windows.Forms;

namespace TwitchMcSetup
{
    internal static class Program
    {
        public const string ModFileName = "twitchminecraft-1.0.1.jar";
        public const string ModMenuFileName = "modmenu-20.0.4.jar";

        private const uint SND_ASYNC = 0x0001;
        private const uint SND_NODEFAULT = 0x0002;
        private const uint SND_PURGE = 0x0040;
        private const uint SND_LOOP = 0x0008;
        private const uint SND_FILENAME = 0x00020000;

        [DllImport("winmm.dll", CharSet = CharSet.Unicode)]
        private static extern bool PlaySound(string sound, IntPtr module, uint flags);

        [STAThread]
        private static int Main(string[] args)
        {
            if (args.Length > 0 && (args[0] == "/silent" || args[0] == "/s" || args[0] == "-silent"))
            {
                string target = args.Length > 1 ? args[1] : DefaultModsDir();
                try
                {
                    Install(target, Log);
                    return 0;
                }
                catch (Exception error)
                {
                    Log("ОШИБКА: " + error.Message);
                    return 1;
                }
            }

            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new InstallerForm());
            return 0;
        }

        public static string MusicPath()
        {
            try
            {
                string folder = Path.Combine(Path.GetTempPath(), "twitchmc-setup");
                Directory.CreateDirectory(folder);
                string file = Path.Combine(folder, "music.wav");
                if (!File.Exists(file) || new FileInfo(file).Length < 1000)
                {
                    using (Stream stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("music.wav"))
                    {
                        if (stream == null)
                        {
                            return null;
                        }
                        using (FileStream output = File.Create(file))
                        {
                            stream.CopyTo(output);
                        }
                    }
                }
                return file;
            }
            catch (Exception error)
            {
                Log("Музыка недоступна: " + error.Message);
                return null;
            }
        }

        public static void PlayMusic()
        {
            string file = MusicPath();
            if (file == null)
            {
                return;
            }
            try
            {
                PlaySound(file, IntPtr.Zero, SND_FILENAME | SND_ASYNC | SND_LOOP | SND_NODEFAULT);
            }
            catch (Exception error)
            {
                Log("Не удалось включить музыку: " + error.Message);
            }
        }

        public static void StopMusic()
        {
            try
            {
                PlaySound(null, IntPtr.Zero, SND_PURGE);
            }
            catch
            {
            }
        }

        public const string CurrentVersion = "1.0.1";
        public const string DefaultUpdateSource = "https://github.com/s09693075-jpg/TwitchMinecraft";

        internal class UpdateInfo
        {
            public string Version;
            public string Url;
            public string Notes;

            public bool IsJar
            {
                get { return Url != null && Url.EndsWith(".jar", StringComparison.OrdinalIgnoreCase); }
            }
        }

        public static string StateDir()
        {
            string dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "twitchmc");
            Directory.CreateDirectory(dir);
            return dir;
        }

        public static string LoadUpdateSource()
        {
            try
            {
                string file = Path.Combine(StateDir(), "update-source.txt");
                if (File.Exists(file))
                {
                    string saved = File.ReadAllText(file, Encoding.UTF8).Trim();
                    if (saved.Length > 0)
                    {
                        return saved;
                    }
                }
            }
            catch (Exception error)
            {
                Log("Не удалось прочитать источник обновлений: " + error.Message);
            }
            return LocalFeed();
        }

        private static string LocalFeed()
        {
            try
            {
                string exeDir = Path.GetDirectoryName(Application.ExecutablePath);
                if (exeDir != null)
                {
                    string feed = Path.Combine(exeDir, "update.json");
                    if (File.Exists(feed))
                    {
                        return feed;
                    }
                }
            }
            catch
            {
            }
            return DefaultUpdateSource;
        }

        public static void SaveUpdateSource(string source)
        {
            try
            {
                File.WriteAllText(Path.Combine(StateDir(), "update-source.txt"), (source ?? string.Empty).Trim(), Encoding.UTF8);
            }
            catch (Exception error)
            {
                Log("Не удалось сохранить источник обновлений: " + error.Message);
            }
        }

        private static WebClient CreateClient()
        {
            try
            {
                ServicePointManager.SecurityProtocol = (SecurityProtocolType) 3072;
            }
            catch
            {
            }
            WebClient client = new WebClient();
            client.Encoding = Encoding.UTF8;
            client.Headers["User-Agent"] = "TwitchMinecraft-Setup/" + CurrentVersion;
            client.Headers["Accept"] = "application/json, text/plain, */*";
            return client;
        }

        private static string DownloadText(string url)
        {
            if (url.StartsWith("file:", StringComparison.OrdinalIgnoreCase) || File.Exists(url))
            {
                string path = url.StartsWith("file:", StringComparison.OrdinalIgnoreCase)
                        ? new Uri(url).LocalPath
                        : url;
                return File.ReadAllText(path, Encoding.UTF8);
            }
            using (WebClient client = CreateClient())
            {
                return client.DownloadString(url);
            }
        }

        public static UpdateInfo CheckUpdates(string source)
        {
            string value = (source ?? string.Empty).Trim();
            if (value.Length == 0)
            {
                throw new InvalidOperationException("Источник обновлений не задан.");
            }
            Log("Проверка обновлений: " + value);

            string slug = ModrinthSlug(value);
            if (slug != null)
            {
                string json = DownloadText("https://api.modrinth.com/v2/project/" + slug + "/version");
                string version = ExtractJsonValue(json, "version_number", null);
                string file = ExtractJsonValue(json, "url", "cdn.modrinth.com");
                if (file == null)
                {
                    file = ExtractJsonValue(json, "url", ".jar");
                }
                if (version == null || file == null)
                {
                    throw new InvalidOperationException("Modrinth не вернул версию или файл.");
                }
                UpdateInfo modrinth = new UpdateInfo();
                modrinth.Version = version;
                modrinth.Url = file;
                modrinth.Notes = "Мод с Modrinth, установится в папку mods.";
                return modrinth;
            }

            string repo = GitHubRepo(value);
            if (repo != null)
            {
                string json = DownloadText("https://api.github.com/repos/" + repo + "/releases/latest");
                string version = ExtractJsonValue(json, "tag_name", null);
                string file = ExtractJsonValue(json, "browser_download_url", ".exe");
                if (file == null)
                {
                    file = ExtractJsonValue(json, "browser_download_url", ".jar");
                }
                if (version == null || file == null)
                {
                    throw new InvalidOperationException("В последнем релизе GitHub нет файла .exe или .jar.");
                }
                UpdateInfo github = new UpdateInfo();
                github.Version = version;
                github.Url = file;
                github.Notes = "Релиз GitHub " + repo + ".";
                return github;
            }

            string feed = DownloadText(value);
            string feedVersion = ExtractJsonValue(feed, "version", null);
            string feedUrl = ExtractJsonValue(feed, "url", null);
            if (feedVersion != null && feedUrl != null)
            {
                UpdateInfo custom = new UpdateInfo();
                custom.Version = feedVersion;
                custom.Url = feedUrl;
                custom.Notes = ExtractJsonValue(feed, "notes", null);
                return custom;
            }
            return null;
        }

        private static string ModrinthSlug(string url)
        {
            int index = url.IndexOf("modrinth.com/", StringComparison.OrdinalIgnoreCase);
            if (index < 0)
            {
                return null;
            }
            string rest = url.Substring(index + "modrinth.com/".Length);
            string[] parts = rest.Split('/');
            if (parts.Length >= 2 && (parts[0] == "mod" || parts[0] == "project" || parts[0] == "datapack"))
            {
                return CleanSegment(parts[1]);
            }
            return parts.Length > 0 ? CleanSegment(parts[0]) : null;
        }

        private static string GitHubRepo(string url)
        {
            int index = url.IndexOf("github.com/", StringComparison.OrdinalIgnoreCase);
            if (index < 0)
            {
                return null;
            }
            string rest = url.Substring(index + "github.com/".Length);
            int stop = rest.IndexOfAny(new[] { '?', '#' });
            if (stop >= 0)
            {
                rest = rest.Substring(0, stop);
            }
            string[] parts = rest.Trim('/').Split('/');
            if (parts.Length < 2 || parts[0].Length == 0 || parts[1].Length == 0)
            {
                return null;
            }
            string repo = CleanSegment(parts[1]);
            if (repo.EndsWith(".git", StringComparison.OrdinalIgnoreCase))
            {
                repo = repo.Substring(0, repo.Length - 4);
            }
            return parts[0] + "/" + repo;
        }

        private static string CleanSegment(string value)
        {
            if (value == null)
            {
                return null;
            }
            int stop = value.IndexOfAny(new[] { '?', '#', '/' });
            string result = stop >= 0 ? value.Substring(0, stop) : value;
            return result.Length == 0 ? null : result;
        }

        private static string ExtractJsonValue(string json, string key, string mustContain)
        {
            if (string.IsNullOrEmpty(json))
            {
                return null;
            }
            int search = 0;
            while (search < json.Length)
            {
                int keyIndex = json.IndexOf("\"" + key + "\"", search, StringComparison.OrdinalIgnoreCase);
                if (keyIndex < 0)
                {
                    return null;
                }
                int colon = json.IndexOf(':', keyIndex);
                if (colon < 0)
                {
                    return null;
                }
                int start = json.IndexOf('"', colon + 1);
                if (start < 0)
                {
                    return null;
                }
                StringBuilder value = new StringBuilder();
                int position = start + 1;
                while (position < json.Length && json[position] != '"')
                {
                    if (json[position] == '\\' && position + 1 < json.Length)
                    {
                        position++;
                    }
                    value.Append(json[position]);
                    position++;
                }
                string text = value.ToString();
                search = position + 1;
                if (mustContain == null ||
                        text.IndexOf(mustContain, StringComparison.OrdinalIgnoreCase) >= 0)
                {
                    return text;
                }
            }
            return null;
        }

        public static bool IsNewer(string candidate, string current)
        {
            int[] incoming = ParseVersion(candidate);
            int[] installed = ParseVersion(current);
            int length = Math.Max(incoming.Length, installed.Length);
            for (int i = 0; i < length; i++)
            {
                int left = i < incoming.Length ? incoming[i] : 0;
                int right = i < installed.Length ? installed[i] : 0;
                if (left != right)
                {
                    return left > right;
                }
            }
            return false;
        }

        private static int[] ParseVersion(string value)
        {
            if (string.IsNullOrEmpty(value))
            {
                return new int[0];
            }
            string clean = value.Trim().TrimStart('v', 'V');
            string[] parts = clean.Split('.', '-', '+', ' ');
            int[] numbers = new int[parts.Length];
            for (int i = 0; i < parts.Length; i++)
            {
                int number = 0;
                bool digits = false;
                foreach (char symbol in parts[i])
                {
                    if (!char.IsDigit(symbol))
                    {
                        break;
                    }
                    number = number * 10 + (symbol - '0');
                    digits = true;
                }
                numbers[i] = digits ? number : 0;
            }
            return numbers;
        }

        public static string DownloadUpdate(UpdateInfo info)
        {
            if (info == null || string.IsNullOrEmpty(info.Url))
            {
                throw new InvalidOperationException("Нет ссылки на файл обновления.");
            }
            string name = info.Url;
            int slash = name.LastIndexOf('/');
            if (slash >= 0)
            {
                name = name.Substring(slash + 1);
            }
            int stop = name.IndexOfAny(new[] { '?', '#' });
            if (stop >= 0)
            {
                name = name.Substring(0, stop);
            }
            if (name.Length == 0 || name.IndexOf('.') < 0)
            {
                name = "TwitchMinecraft-Setup-" + info.Version + ".exe";
            }
            string folder = Path.Combine(Path.GetTempPath(), "twitchmc-update");
            Directory.CreateDirectory(folder);
            string target = Path.Combine(folder, name);
            if (File.Exists(target))
            {
                File.Delete(target);
            }
            using (WebClient client = CreateClient())
            {
                client.DownloadFile(info.Url, target);
            }
            Log("Скачано обновление: " + target);
            return target;
        }

        public static string InstallJar(string file, string modsPath)
        {
            string mods = NormalizeTarget(modsPath);
            Directory.CreateDirectory(mods);
            foreach (string existing in Directory.GetFiles(mods, "twitchminecraft-*.jar"))
            {
                try
                {
                    File.Delete(existing);
                }
                catch (Exception error)
                {
                    Log("Не удалось удалить старый мод: " + error.Message);
                }
            }
            string destination = Path.Combine(mods, Path.GetFileName(file));
            File.Copy(file, destination, true);
            Log("Мод обновлён: " + destination);
            return destination;
        }

        public static void Log(string message)
        {            try
            {
                string folder = Path.Combine(Path.GetTempPath(), "twitchmc-setup");
                Directory.CreateDirectory(folder);
                File.AppendAllText(Path.Combine(folder, "install.log"),
                        DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + "  " + message + Environment.NewLine);
            }
            catch
            {
            }
        }

        public static string DefaultModsDir()
        {
            string appData = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
            return Path.Combine(Path.Combine(appData, ".minecraft"), "mods");
        }

        public static string NormalizeTarget(string path)
        {
            string value = path == null ? string.Empty : path.Trim().Trim('"');
            if (value.Length == 0)
            {
                value = DefaultModsDir();
            }
            value = Environment.ExpandEnvironmentVariables(value);
            if (value.Length == 0)
            {
                return DefaultModsDir();
            }

            string trimmed = value.TrimEnd('\\', '/');
            string leaf = Path.GetFileName(trimmed);
            if (string.Equals(leaf, ".minecraft", StringComparison.OrdinalIgnoreCase))
            {
                trimmed = Path.Combine(trimmed, "mods");
            }
            return trimmed;
        }

        public static string Install(string targetPath, Action<string> report)
        {
            string mods = NormalizeTarget(targetPath);
            Directory.CreateDirectory(mods);
            Log("Папка назначения: " + mods);
            RemoveOldMods(mods);

            int copied = 0;
            if (CopyResource("twitchmc.jar", Path.Combine(mods, ModFileName)))
            {
                copied++;
                report("Мод: " + ModFileName);
            }
            if (CopyResource("modmenu.jar", Path.Combine(mods, ModMenuFileName)))
            {
                copied++;
                report("Mod Menu: " + ModMenuFileName);
            }

            string summary = "Файлов установлено: " + copied + Environment.NewLine +
                    "Папка: " + mods + Environment.NewLine +
                    "Нужен Fabric Loader 0.19.3+ и Fabric API для Minecraft 26.2.";
            Log(summary);
            return summary;
        }

        public static void OpenFolder(string path)
        {
            try
            {
                Process.Start("explorer.exe", "\"" + NormalizeTarget(path) + "\"");
            }
            catch (Exception error)
            {
                Log("Не удалось открыть папку: " + error.Message);
            }
        }

        private static void RemoveOldMods(string mods)
        {
            foreach (string existing in Directory.GetFiles(mods, "twitchminecraft-*.jar"))
            {
                if (string.Equals(Path.GetFileName(existing), ModFileName, StringComparison.OrdinalIgnoreCase))
                {
                    continue;
                }
                try
                {
                    File.Delete(existing);
                    Log("Удалён старый мод: " + existing);
                }
                catch (Exception error)
                {
                    Log("Не удалось удалить " + existing + ": " + error.Message);
                }
            }
        }

        private static bool CopyResource(string resourceName, string destination)
        {
            using (Stream stream = Assembly.GetExecutingAssembly().GetManifestResourceStream(resourceName))
            {
                if (stream == null)
                {
                    Log("Ресурс не найден: " + resourceName);
                    return false;
                }
                string temp = destination + ".tmp";
                using (FileStream file = File.Create(temp))
                {
                    stream.CopyTo(file);
                }
                if (File.Exists(destination))
                {
                    File.Delete(destination);
                }
                File.Move(temp, destination);
                Log("Скопировано: " + destination);
                return true;
            }
        }
    }

    internal class ArtPanel : Panel
    {
        public ArtPanel()
        {
            DoubleBuffered = true;
            ResizeRedraw = true;
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint, true);
        }
    }

    internal class InstallerForm : Form
    {
        private readonly TextBox pathBox;
        private readonly CheckBox openFolder;
        private readonly CheckBox musicBox;
        private readonly Label status;
        private readonly Button installButton;
        private readonly Button updateButton;
        private readonly Panel art;
        private readonly Timer animationTimer;
        private readonly Image artImage;

        private double phase;

        public InstallerForm()
        {
            Text = "Twitch Minecraft — установка";
            ClientSize = new Size(600, 430);
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            StartPosition = FormStartPosition.CenterScreen;
            Font = new Font("Segoe UI", 9f);
            BackColor = Color.FromArgb(18, 14, 28);

            using (Stream iconStream = Assembly.GetExecutingAssembly().GetManifestResourceStream("app.ico"))
            {
                if (iconStream != null)
                {
                    Icon = new Icon(iconStream);
                }
            }

            using (Stream imageStream = Assembly.GetExecutingAssembly().GetManifestResourceStream("app.png"))
            {
                if (imageStream != null)
                {
                    artImage = Image.FromStream(imageStream);
                }
            }

            art = new ArtPanel();
            art.SetBounds(0, 0, ClientSize.Width, 140);
            art.Paint += PaintArt;
            Controls.Add(art);

            Label hint = new Label();
            hint.Text = "Папка mods вашего Minecraft (можно указать .minecraft — добавится \\mods):";
            hint.ForeColor = Color.FromArgb(210, 205, 225);
            hint.SetBounds(20, 152, 560, 20);
            Controls.Add(hint);

            pathBox = new TextBox();
            pathBox.SetBounds(20, 176, 460, 24);
            pathBox.Text = Program.DefaultModsDir();
            Controls.Add(pathBox);

            Button browse = new Button();
            browse.Text = "Обзор...";
            browse.SetBounds(488, 175, 90, 26);
            browse.Click += BrowseClick;
            StyleButton(browse);
            Controls.Add(browse);

            openFolder = new CheckBox();
            openFolder.Text = "Открыть папку mods после установки";
            openFolder.ForeColor = Color.FromArgb(210, 205, 225);
            openFolder.SetBounds(20, 210, 320, 22);
            openFolder.Checked = true;
            Controls.Add(openFolder);

            musicBox = new CheckBox();
            musicBox.Text = "Музыка";
            musicBox.ForeColor = Color.FromArgb(210, 205, 225);
            musicBox.SetBounds(348, 210, 120, 22);
            musicBox.Checked = true;
            musicBox.CheckedChanged += MusicToggled;
            Controls.Add(musicBox);

            installButton = new Button();
            installButton.Text = "Установить";
            installButton.SetBounds(20, 242, 160, 34);
            installButton.Click += InstallClick;
            StyleButton(installButton);
            Controls.Add(installButton);

            Button fabric = new Button();
            fabric.Text = "Скачать Fabric API";
            fabric.SetBounds(192, 242, 160, 34);
            fabric.Click += FabricClick;
            StyleButton(fabric);
            Controls.Add(fabric);

            updateButton = new Button();
            updateButton.Text = "Обновления";
            updateButton.SetBounds(364, 242, 130, 34);
            updateButton.Click += UpdateClick;
            StyleButton(updateButton);
            Controls.Add(updateButton);

            status = new Label();
            status.SetBounds(20, 286, 558, 120);
            status.ForeColor = Color.FromArgb(225, 222, 235);
            status.Text = "Готов к установке.\r\nМод ставится в папку mods вместе с Mod Menu.";
            Controls.Add(status);

            animationTimer = new Timer();
            animationTimer.Interval = 33;
            animationTimer.Tick += AnimationTick;
            animationTimer.Start();

            Shown += FormShown;
            FormClosed += FormClosedHandler;
        }

        private void FormShown(object sender, EventArgs e)
        {
            Program.PlayMusic();
            StartBackgroundUpdateCheck();
        }

        private void StartBackgroundUpdateCheck()
        {
            string source = Program.LoadUpdateSource();
            if (source.Length == 0)
            {
                return;
            }
            System.Threading.ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    Program.UpdateInfo info = Program.CheckUpdates(source);
                    if (info == null || !Program.IsNewer(info.Version, Program.CurrentVersion))
                    {
                        return;
                    }
                    if (IsDisposed || !IsHandleCreated)
                    {
                        return;
                    }
                    BeginInvoke((MethodInvoker) delegate
                    {
                        status.Text = "Вышло обновление мода " + info.Version + " (у вас " +
                                Program.CurrentVersion + ").\r\nНажмите «Обновления», чтобы скачать.";
                        updateButton.Text = "Обновления (есть!)";
                    });
                }
                catch (Exception error)
                {
                    Program.Log("Проверка обновлений не удалась: " + error.Message);
                }
            });
        }

        private void UpdateClick(object sender, EventArgs e)
        {
            using (UpdateForm form = new UpdateForm(pathBox.Text))
            {
                form.ShowDialog(this);
            }
        }

        private void FormClosedHandler(object sender, FormClosedEventArgs e)
        {
            Program.StopMusic();
        }

        internal static void StyleButton(Button button)
        {
            button.FlatStyle = FlatStyle.Flat;
            button.FlatAppearance.BorderSize = 1;
            button.FlatAppearance.BorderColor = Color.FromArgb(132, 82, 214);
            button.FlatAppearance.MouseOverBackColor = Color.FromArgb(58, 42, 88);
            button.FlatAppearance.MouseDownBackColor = Color.FromArgb(74, 52, 112);
            button.BackColor = Color.FromArgb(40, 30, 62);
            button.ForeColor = Color.FromArgb(238, 233, 252);
            button.UseVisualStyleBackColor = false;
            button.Font = new Font("Segoe UI", 9f, FontStyle.Bold);
            button.Cursor = Cursors.Hand;
        }

        private void MusicToggled(object sender, EventArgs e)
        {
            if (musicBox.Checked)
            {
                Program.PlayMusic();
            }
            else
            {
                Program.StopMusic();
            }
        }

        private void AnimationTick(object sender, EventArgs e)
        {
            phase += 0.075;
            art.Invalidate();
        }

        private void PaintArt(object sender, PaintEventArgs e)
        {
            Graphics g = e.Graphics;
            g.SmoothingMode = SmoothingMode.AntiAlias;
            Rectangle area = art.ClientRectangle;

            using (LinearGradientBrush background = new LinearGradientBrush(
                    new Point(0, 0), new Point(area.Width, area.Height),
                    Shade(phase, 0.0), Shade(phase, 2.2)))
            {
                g.FillRectangle(background, area);
            }

            int size = 80;
            int centerX = 62;
            int centerY = 62;
            int pulse = (int) (Math.Sin(phase * 1.6) * 5);

            for (int ring = 3; ring >= 1; ring--)
            {
                int extra = pulse + ring * 7;
                using (SolidBrush glow = new SolidBrush(Color.FromArgb(26, 145, 70, 255)))
                {
                    g.FillEllipse(glow, centerX - size / 2 - extra, centerY - size / 2 - extra,
                            size + extra * 2, size + extra * 2);
                }
            }

            if (artImage != null)
            {
                g.DrawImage(artImage, new Rectangle(centerX - size / 2, centerY - size / 2, size, size));
            }

            using (Font titleFont = new Font("Segoe UI", 17f, FontStyle.Bold))
            using (Font subFont = new Font("Segoe UI", 9f))
            using (SolidBrush titleBrush = new SolidBrush(Color.White))
            using (SolidBrush subBrush = new SolidBrush(Color.FromArgb(215, 200, 235)))
            {
                g.DrawString("Twitch Minecraft", titleFont, titleBrush, 126f, 30f);
                g.DrawString("чат стрима прямо в игре  ·  Minecraft 26.2  ·  Fabric", subFont, subBrush, 128f, 62f);
                g.DrawString("автор: OCA__B_TPYCAX", subFont, subBrush, 128f, 82f);
            }

            int bars = 26;
            int barWidth = 5;
            int gap = 4;
            int baseline = area.Height - 12;
            for (int i = 0; i < bars; i++)
            {
                double wave = Math.Abs(Math.Sin(phase * 2.4 + i * 0.55));
                int height = (int) (6 + wave * 24);
                int alpha = 120 + (int) (wave * 110);
                using (SolidBrush barBrush = new SolidBrush(Color.FromArgb(alpha, 145, 70, 255)))
                {
                    g.FillRectangle(barBrush, 150 + i * (barWidth + gap), baseline - height, barWidth, height);
                }
            }

            using (SolidBrush lineBrush = new SolidBrush(Color.FromArgb(80, 145, 70, 255)))
            {
                g.FillRectangle(lineBrush, 0, area.Height - 3, area.Width, 3);
            }
        }

        private static Color Shade(double time, double offset)
        {
            int r = (int) (36 + 26 * Math.Sin(time * 0.7 + offset));
            int gr = (int) (16 + 16 * Math.Sin(time * 0.6 + offset + 2.1));
            int b = (int) (74 + 46 * Math.Sin(time * 0.8 + offset + 4.2));
            return Color.FromArgb(255, Clamp(r), Clamp(gr), Clamp(b));
        }

        private static int Clamp(int value)
        {
            return Math.Max(0, Math.Min(255, value));
        }

        private void BrowseClick(object sender, EventArgs e)
        {
            using (FolderBrowserDialog dialog = new FolderBrowserDialog())
            {
                dialog.Description = "Выберите папку mods (или папку .minecraft)";
                dialog.ShowNewFolderButton = true;
                if (Directory.Exists(pathBox.Text))
                {
                    dialog.SelectedPath = pathBox.Text;
                }
                if (dialog.ShowDialog(this) == DialogResult.OK)
                {
                    pathBox.Text = dialog.SelectedPath;
                }
            }
        }

        private void InstallClick(object sender, EventArgs e)
        {
            installButton.Enabled = false;
            status.Text = "Устанавливаю...";
            try
            {
                Action<string> report = delegate(string message)
                {
                    status.Text = message;
                    status.Refresh();
                };
                string result = Program.Install(pathBox.Text, report);
                status.Text = result;
                if (openFolder.Checked)
                {
                    Program.OpenFolder(pathBox.Text);
                }
            }
            catch (Exception error)
            {
                status.Text = "Ошибка: " + error.Message;
                MessageBox.Show(this, error.Message, "Ошибка установки", MessageBoxButtons.OK, MessageBoxIcon.Error);
            }
            finally
            {
                installButton.Enabled = true;
            }
        }

        private void FabricClick(object sender, EventArgs e)
        {
            try
            {
                Process.Start("https://modrinth.com/mod/fabric-api/versions?g=26.2");
            }
            catch (Exception error)
            {
                MessageBox.Show(this, error.Message, "Не удалось открыть браузер", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            }
        }
    }

    internal class UpdateForm : Form
    {
        private readonly string modsPath;
        private readonly TextBox sourceBox;
        private readonly Label statusLabel;
        private readonly Button checkButton;
        private readonly Button downloadButton;

        private Program.UpdateInfo pending;

        public UpdateForm(string modsPath)
        {
            this.modsPath = modsPath;

            Text = "Обновления Twitch Minecraft";
            ClientSize = new Size(540, 392);
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            MinimizeBox = false;
            StartPosition = FormStartPosition.CenterParent;
            Font = new Font("Segoe UI", 9f);
            BackColor = Color.FromArgb(18, 14, 28);

            Label heading = new Label();
            heading.Text = "Обновления мода";
            heading.Font = new Font("Segoe UI", 14f, FontStyle.Bold);
            heading.ForeColor = Color.FromArgb(238, 233, 252);
            heading.SetBounds(20, 14, 300, 30);
            Controls.Add(heading);

            Label current = new Label();
            current.Text = "Установленная версия мода: " + Program.CurrentVersion;
            current.ForeColor = Color.FromArgb(200, 195, 220);
            current.SetBounds(20, 46, 400, 20);
            Controls.Add(current);

            Label sourceCaption = new Label();
            sourceCaption.Text = "Источник обновлений — ссылка Modrinth, GitHub или адрес update.json:";
            sourceCaption.ForeColor = Color.FromArgb(210, 205, 225);
            sourceCaption.SetBounds(20, 76, 500, 20);
            Controls.Add(sourceCaption);

            sourceBox = new TextBox();
            sourceBox.SetBounds(20, 98, 396, 24);
            sourceBox.Text = Program.LoadUpdateSource();
            Controls.Add(sourceBox);

            checkButton = new Button();
            checkButton.Text = "Проверить";
            checkButton.SetBounds(424, 97, 96, 26);
            checkButton.Click += CheckClick;
            InstallerForm.StyleButton(checkButton);
            Controls.Add(checkButton);

            Label examples = new Label();
            examples.Text = "Например: https://modrinth.com/mod/twitchminecraft  ·  https://github.com/пользователь/репозиторий  ·  https://сайт.ru/update.json";
            examples.ForeColor = Color.FromArgb(160, 152, 185);
            examples.SetBounds(20, 128, 500, 34);
            Controls.Add(examples);

            statusLabel = new Label();
            statusLabel.SetBounds(20, 170, 500, 108);
            statusLabel.ForeColor = Color.FromArgb(225, 222, 235);
            statusLabel.Text = "Нажмите «Проверить», чтобы узнать о новой версии.";
            Controls.Add(statusLabel);

            downloadButton = new Button();
            downloadButton.Text = "Скачать обновление";
            downloadButton.SetBounds(20, 288, 230, 36);
            downloadButton.Enabled = false;
            downloadButton.Click += DownloadClick;
            InstallerForm.StyleButton(downloadButton);
            Controls.Add(downloadButton);

            Button closeButton = new Button();
            closeButton.Text = "Закрыть";
            closeButton.SetBounds(400, 288, 120, 36);
            closeButton.Click += delegate { Close(); };
            InstallerForm.StyleButton(closeButton);
            Controls.Add(closeButton);

            Label footer = new Label();
            footer.Text = "Обновление мода приходит сюда же: файл скачивается этой кнопкой и ставится в папку mods.";
            footer.ForeColor = Color.FromArgb(150, 143, 175);
            footer.SetBounds(20, 336, 500, 40);
            Controls.Add(footer);

            Shown += delegate
            {
                if (sourceBox.Text.Trim().Length > 0)
                {
                    BeginCheck(sourceBox.Text.Trim());
                }
            };
        }

        private void SetBusy(bool busy)
        {
            checkButton.Enabled = !busy;
            if (busy)
            {
                downloadButton.Enabled = false;
            }
        }

        private void CheckClick(object sender, EventArgs e)
        {
            string source = sourceBox.Text.Trim();
            if (source.Length == 0)
            {
                statusLabel.ForeColor = Color.FromArgb(255, 170, 120);
                statusLabel.Text = "Вставьте ссылку на источник обновлений.";
                return;
            }
            Program.SaveUpdateSource(source);
            BeginCheck(source);
        }

        private void BeginCheck(string source)
        {
            SetBusy(true);
            pending = null;
            statusLabel.ForeColor = Color.FromArgb(225, 222, 235);
            statusLabel.Text = "Проверяю обновления...";
            System.Threading.ThreadPool.QueueUserWorkItem(delegate
            {
                Program.UpdateInfo info = null;
                string error = null;
                try
                {
                    info = Program.CheckUpdates(source);
                }
                catch (Exception exception)
                {
                    error = exception.Message;
                }
                if (IsDisposed)
                {
                    return;
                }
                try
                {
                    BeginInvoke((MethodInvoker) delegate { ApplyCheck(info, error); });
                }
                catch
                {
                }
            });
        }

        private void ApplyCheck(Program.UpdateInfo info, string error)
        {
            SetBusy(false);
            pending = null;
            downloadButton.Enabled = false;
            downloadButton.Text = "Скачать обновление";

            if (error != null)
            {
                statusLabel.ForeColor = Color.FromArgb(255, 130, 130);
                statusLabel.Text = "Не удалось проверить обновления:\r\n" + error;
                return;
            }
            if (info == null || string.IsNullOrEmpty(info.Version))
            {
                statusLabel.ForeColor = Color.FromArgb(255, 170, 120);
                statusLabel.Text = "Источник не сообщил версию. Проверьте ссылку или формат update.json.";
                return;
            }
            if (!Program.IsNewer(info.Version, Program.CurrentVersion))
            {
                statusLabel.ForeColor = Color.FromArgb(150, 220, 160);
                statusLabel.Text = "Обновлений нет: у вас свежая версия " + Program.CurrentVersion + ".";
                return;
            }

            pending = info;
            statusLabel.ForeColor = Color.FromArgb(190, 165, 255);
            string notes = string.IsNullOrEmpty(info.Notes)
                    ? "Доступна новая версия мода."
                    : info.Notes;
            statusLabel.Text = "Вышло обновление: " + Program.CurrentVersion + " → " + info.Version + "\r\n" +
                    notes + "\r\nФайл: " + info.Url;
            downloadButton.Text = "Скачать обновление " + info.Version;
            downloadButton.Enabled = true;
            System.Media.SystemSounds.Asterisk.Play();
        }

        private void DownloadClick(object sender, EventArgs e)
        {
            if (pending == null)
            {
                return;
            }
            Program.UpdateInfo info = pending;
            SetBusy(true);
            statusLabel.ForeColor = Color.FromArgb(225, 222, 235);
            statusLabel.Text = "Скачиваю обновление " + info.Version + "...";
            System.Threading.ThreadPool.QueueUserWorkItem(delegate
            {
                string file = null;
                string error = null;
                try
                {
                    file = Program.DownloadUpdate(info);
                }
                catch (Exception exception)
                {
                    error = exception.Message;
                }
                if (IsDisposed)
                {
                    return;
                }
                try
                {
                    BeginInvoke((MethodInvoker) delegate { FinishDownload(info, file, error); });
                }
                catch
                {
                }
            });
        }

        private void FinishDownload(Program.UpdateInfo info, string file, string error)
        {
            SetBusy(false);
            if (error != null)
            {
                statusLabel.ForeColor = Color.FromArgb(255, 130, 130);
                statusLabel.Text = "Не удалось скачать обновление:\r\n" + error;
                downloadButton.Enabled = true;
                return;
            }

            if (info.IsJar)
            {
                try
                {
                    string placed = Program.InstallJar(file, modsPath);
                    pending = null;
                    downloadButton.Enabled = false;
                    downloadButton.Text = "Скачать обновление";
                    statusLabel.ForeColor = Color.FromArgb(150, 220, 160);
                    statusLabel.Text = "Обновление " + info.Version + " установлено:\r\n" + placed +
                            "\r\nПерезапустите Minecraft, чтобы мод обновился.";
                }
                catch (Exception exception)
                {
                    statusLabel.ForeColor = Color.FromArgb(255, 170, 120);
                    statusLabel.Text = "Скачано, но установить не удалось: " + exception.Message +
                            "\r\nФайл: " + file;
                }
                return;
            }

            statusLabel.ForeColor = Color.FromArgb(150, 220, 160);
            statusLabel.Text = "Скачано: " + file;
            DialogResult answer = MessageBox.Show(this,
                    "Обновление скачано:\r\n" + file + "\r\n\r\nЗапустить установщик обновления?",
                    "Обновление готово", MessageBoxButtons.YesNo, MessageBoxIcon.Question);
            if (answer == DialogResult.Yes)
            {
                try
                {
                    Process.Start(file);
                }
                catch (Exception exception)
                {
                    MessageBox.Show(this, exception.Message, "Не удалось запустить",
                            MessageBoxButtons.OK, MessageBoxIcon.Warning);
                }
            }
        }
    }
}
