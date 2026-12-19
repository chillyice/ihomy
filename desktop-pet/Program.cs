using System;
using System.Diagnostics;
using System.IO;
using System.Threading;
using System.Windows;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Threading;
using Forms = System.Windows.Forms;

namespace Ihomy.DesktopPet
{
    internal static class Program
    {
        [STAThread]
        public static void Main()
        {
            bool first;
            using (var instance = new Mutex(true, @"Local\ihomy.DesktopPet", out first))
            {
                if (!first)
                {
                    MessageBox.Show(Ui.T("桌宠已在运行。点击任务栏托盘中的 ihomy 图标可以找回它。",
                        "The pet is running. Click ihomy in the system tray to bring it back."), "ihomy");
                    return;
                }
                var app = new Application { ShutdownMode = ShutdownMode.OnMainWindowClose };
                Ui.Theme();
                var pet = new PetWindow(Preferences.Load());
                using (var dogIcon = LoadTrayIcon("tray.ico"))
                using (var catIcon = LoadTrayIcon("tray-cat.ico"))
                using (var tray = new Forms.NotifyIcon { Text = "ihomy · " + Ui.T("桌面宠物", "Desktop pet") })
                using (var actions = new Forms.ContextMenuStrip())
                {
                    Action updateIcon = delegate {
                        tray.Icon = pet.Species == Preferences.CatSpecies ? catIcon : dogIcon;
                    };
                    pet.SpeciesChanged = updateIcon;
                    updateIcon();
                    actions.Items.Add(Ui.T("回到主屏", "Return to main screen"), null, delegate { pet.Recall(); });
                    actions.Items.Add(Ui.T("编辑宠物", "Edit pet"), null, delegate { pet.Edit(); });
                    actions.Items.Add(Ui.T("退出桌宠", "Quit pet"), null, delegate { pet.Close(); });
                    tray.ContextMenuStrip = actions;
                    tray.MouseClick += delegate(object sender, Forms.MouseEventArgs e) {
                        if (e.Button == Forms.MouseButtons.Left) pet.Recall();
                    };
                    tray.Visible = true;
                    app.Run(pet);
                    tray.Visible = false;
                }
            }
        }

        private static System.Drawing.Icon LoadTrayIcon(string name)
        {
            using (var stream = typeof(Program).Assembly.GetManifestResourceStream(name))
            {
                if (stream != null) return new System.Drawing.Icon(stream, Forms.SystemInformation.SmallIconSize);
            }
            return (System.Drawing.Icon)System.Drawing.SystemIcons.Application.Clone();
        }
    }

    internal sealed class PetWindow : Window
    {
        private readonly Roaming path = new Roaming(new Random());
        private readonly Moods moods = new Moods(new Random());
        private PetView pet;
        private int species = Preferences.DogSpecies;
        internal Action SpeciesChanged;
        internal int Species { get { return species; } }
        private readonly DispatcherTimer timer = new DispatcherTimer(DispatcherPriority.Background);
        private readonly Stopwatch clock = Stopwatch.StartNew();
        private bool rendering;
        private TimeSpan lastFrame;
        private TranslateTransform subpixel;
        private Preferences prefs;
        private Window menu, settings;
        private Editor editor;
        private DesktopApi api;
        private DesktopWindow desktop;
        private Rect? desktopBounds;
        private Point? editorLocation;
        private Rect workArea;
        private Matrix toDip;
        private Point pressedAt;
        private Vector offset;
        private bool held, dragging;
        private double lastTick, checkScreen, lastDismiss = -1;
        private Point stillAnchor, pounceStart, pounceTo;
        private double stillTime, gazeX, gazeY;
        private bool pouncing, gazeActive;

        internal PetWindow(Preferences initial)
        {
            Title = Ui.T("ihomy 桌面宠物", "ihomy Desktop Pet");
            WindowStyle = WindowStyle.None;
            ResizeMode = ResizeMode.NoResize;
            AllowsTransparency = true;
            Background = Brushes.Transparent;
            Topmost = true;
            ShowInTaskbar = ShowActivated = false;
            Cursor = Cursors.Hand;
            Left = Top = 0;
            Apply(initial);
            SourceInitialized += delegate {
                var source = HwndSource.FromHwnd(new WindowInteropHelper(this).Handle);
                toDip = source.CompositionTarget.TransformFromDevice;
                Recall();
            };
            MouseLeftButtonDown += Press;
            MouseMove += delegate { if (held) UpdateDrag(); };
            MouseLeftButtonUp += Release;
            LostMouseCapture += delegate { held = dragging = false; };
            MouseRightButtonUp += delegate { if (!held) Edit(); };
            KeyDown += delegate(object sender, KeyEventArgs e) {
                if (e.Key == Key.Space || e.Key == Key.Enter) ShowMenu();
            };
            timer.Interval = TimeSpan.FromMilliseconds(70);
            timer.Tick += Tick;
            Loaded += delegate { timer.Start(); };
            Closed += delegate {
                timer.Stop();
                if (rendering) CompositionTarget.Rendering -= Tick;
                rendering = false;
                if (api != null) api.Dispose();
            };
        }

        private Rect WorkArea(Forms.Screen screen)
        {
            var bounds = screen.WorkingArea;
            return new Rect(toDip.Transform(new Point(bounds.Left, bounds.Top)),
                            toDip.Transform(new Point(bounds.Right, bounds.Bottom)));
        }

        internal static Rect Limits(Rect work, double size)
        {
            return new Rect(work.X, work.Y, Math.Max(0, work.Width - size), Math.Max(0, work.Height - size));
        }

        // A pounce hops toward the pointer without landing on it or leaving the work area.
        internal static Point PounceTarget(Point position, Point cursor, double size, Rect limits)
        {
            const double stop = 108, reach = 46;
            Point center = new Point(position.X + size * .5, position.Y + size * .5);
            Vector to = cursor - center;
            double distance = to.Length;
            Point next = position;
            if (distance > stop)
            {
                Vector step = to * (Math.Min(reach, distance - stop) / distance);
                next = new Point(center.X + step.X - size * .5, center.Y + step.Y - size * .5);
            }
            return new Point(Math.Max(limits.Left, Math.Min(next.X, limits.Right)),
                             Math.Max(limits.Top, Math.Min(next.Y, limits.Bottom)));
        }

        internal void Recall()
        {
            if (menu != null) menu.Close();
            workArea = WorkArea(Forms.Screen.PrimaryScreen);
            Place(new Point(workArea.Right - Width - 70, workArea.Bottom - Height - 32));
            if (settings != null)
            {
                settings.Activate();
            }
        }

        private void Place(Point position)
        {
            path.Place(position, Limits(workArea, Width));
            MoveTo(path.Position);
        }

        private void MoveTo(Point position)
        {
            if (subpixel == null)
            {
                Left = position.X;
                Top = position.Y;
                return;
            }
            // HWND positions are integral device pixels. Give the dog the
            // fractional remainder so slow steps don't stutter between pixels.
            double x = Math.Round(position.X / toDip.M11) * toDip.M11;
            double y = Math.Round(position.Y / toDip.M22) * toDip.M22;
            if (Left != x) Left = x;
            if (Top != y) Top = y;
            subpixel.X = position.X - Left;
            subpixel.Y = position.Y - Top;
        }

        private void FrameClock(bool active)
        {
            if (rendering == active) return;
            rendering = active;
            if (active)
            {
                timer.Stop();
                lastFrame = TimeSpan.MinValue;
                CompositionTarget.Rendering += Tick;
            }
            else
            {
                CompositionTarget.Rendering -= Tick;
                timer.Start();
            }
        }

        private void Tick(object sender, EventArgs e)
        {
            var frame = e as RenderingEventArgs;
            if (frame != null)
            {
                if (!rendering || frame.RenderingTime == lastFrame) return;
                lastFrame = frame.RenderingTime;
            }
            var dog = pet as Dog;
            double now = clock.Elapsed.TotalSeconds;
            double dt = Math.Min(dog != null && rendering ? .05 : .15, now - lastTick);
            lastTick = now;
            if (now >= checkScreen && !held)
            {
                var handle = new WindowInteropHelper(this).Handle;
                if (dog != null) toDip = HwndSource.FromHwnd(handle).CompositionTarget.TransformFromDevice;
                workArea = WorkArea(Forms.Screen.FromHandle(handle));
                checkScreen = now + 1;
            }

            // A press on an outline may leave the hit area before the drag threshold.
            if (held && !dragging) UpdateDrag();
            bool busy = held || IsMouseOver || menu != null || settings != null;
            if (!busy && !pouncing)
            {
                path.Tick(dt, Limits(workArea, Width), prefs.Roam, prefs.Speed, Width, dog != null);
                MoveTo(path.Position);
            }
            pet.Time += dt;
            pet.Right = path.FacingRight;
            pet.View = path.View;
            pet.Walking = path.Walking && !busy;
            pet.Cycles = path.Cycles;
            pet.Brisk = path.Brisk;
            pet.WalkTime = pet.Walking ? pet.WalkTime + dt : 0;
            // Even while parked, alternate between looking around and short naps.
            pet.Rest = busy ? 0 : (prefs.Roam ? path.RestTime : path.RestTime % 16);
            pet.Hello = menu != null || (IsMouseOver && !held && settings == null);
            pet.Lifted = dragging;

            Point pointer = Pointer();
            Point center = new Point(Left + Width * .5, Top + Height * .5);
            double range = Math.Max(110, Width);
            double targetX = Math.Max(-1, Math.Min(1, (pointer.X - center.X) / range));
            double targetY = Math.Max(-1, Math.Min(1, (pointer.Y - center.Y) / range));
            double ease = 1 - Math.Exp(-dt * 7);
            gazeX += (targetX - gazeX) * ease;
            gazeY += (targetY - gazeY) * ease;
            gazeActive = Math.Abs(targetX - gazeX) > .04 || Math.Abs(targetY - gazeY) > .04;
            pet.GazeX = gazeX;
            pet.GazeY = gazeY;

            bool seated = !pet.Walking && pet.Rest >= 2 && !busy;
            if (!pouncing && seated && moods.Motion != PetMotion.Stretch && !moods.Sleeping)
            {
                double distance = (pointer - center).Length;
                if (distance >= 80 && distance <= 230)
                {
                    if ((pointer - stillAnchor).Length > 6)
                    {
                        stillAnchor = pointer;
                        stillTime = 0;
                    }
                    stillTime += dt;
                    if (stillTime >= .75 && moods.TryPounce())
                    {
                        stillTime = 0;
                        pouncing = true;
                        pounceStart = new Point(Left, Top);
                        pounceTo = PounceTarget(pounceStart, pointer, Width, Limits(workArea, Width));
                    }
                }
                else
                {
                    stillAnchor = pointer;
                    stillTime = 0;
                }
            }

            moods.Update(dt, seated, busy, pet.Rest);
            if (pouncing)
            {
                if (moods.Motion == PetMotion.Pounce && !busy)
                {
                    double u = Moods.PounceMove(moods.Progress);
                    MoveTo(pounceStart + (pounceTo - pounceStart) * u);
                }
                else
                {
                    pouncing = false;
                    Place(new Point(Left, Top));
                    pet.Rest = 0;
                }
            }
            pet.Sleeping = moods.Sleeping;
            pet.Motion = moods.Motion;
            pet.MotionProgress = moods.Progress;
            if (dog != null)
            {
                dog.RoutePhase = dog.Walking ? path.RoutePhase : double.PositiveInfinity;
                dog.CyclesLeft = dog.Walking ? path.CyclesLeft : double.PositiveInfinity;
                dog.TurnProgress = dog.Walking ? path.TurnProgress : 1;
                dog.Animate(dt);
            }
            pet.InvalidateVisual();
            if (editor != null && SystemParameters.ClientAreaAnimation) editor.Animate(dt);

            bool active = pet.Walking || dragging || pet.Hello || pouncing || gazeActive
                || moods.Motion != PetMotion.None || (editor != null && (dog == null || SystemParameters.ClientAreaAnimation));
            FrameClock(dog != null && (active || dog.Transitioning));
            if (rendering) return;
            int ms = active ? 32 : 85;
            if (timer.Interval.TotalMilliseconds != ms) timer.Interval = TimeSpan.FromMilliseconds(ms);
        }

        private Point Pointer()
        {
            var p = Forms.Cursor.Position;
            return toDip.Transform(new Point(p.X, p.Y));
        }

        private void Press(object sender, MouseButtonEventArgs e)
        {
            if (settings != null) { settings.Activate(); return; }
            if (menu != null) { menu.Close(); return; }
            if (clock.Elapsed.TotalSeconds - lastDismiss < .15) return;
            pressedAt = Pointer();
            offset = pressedAt - new Point(Left, Top);
            held = true;
            dragging = false;
        }

        private void UpdateDrag()
        {
            if ((Forms.Control.MouseButtons & Forms.MouseButtons.Left) == 0)
            {
                held = false;
                if (IsMouseCaptured) ReleaseMouseCapture();
                return;
            }
            Point point = Pointer();
            if (!dragging)
            {
                if ((point - pressedAt).Length < Math.Max(4, SystemParameters.MinimumHorizontalDragDistance)) return;
                if (!CaptureMouse()) { held = false; return; }
                dragging = true;
            }
            workArea = WorkArea(Forms.Screen.FromPoint(Forms.Cursor.Position));
            Place(point - offset);
        }

        private void Release(object sender, MouseButtonEventArgs e)
        {
            if (!held) return;
            bool click = !dragging;
            held = dragging = false;
            if (IsMouseCaptured) ReleaseMouseCapture();
            if (click) ShowMenu();
        }

        private void ShowMenu()
        {
            if (menu != null || settings != null) return;
            if (api == null) api = new DesktopApi(prefs.Site);
            var content = Menu.Build(prefs, api.SignedIn && !api.MustChangePassword, () => Open("/home"),
                Open, Edit, Toggle, Close, () => menu.Close());
            var popup = Ui.Popup(Title, content, 300, false);
            menu = popup;
            popup.Owner = this;
            bool closing = false;
            popup.Closing += delegate { closing = true; };
            popup.Deactivated += delegate {
                if (IsMouseOver) lastDismiss = clock.Elapsed.TotalSeconds;
                if (!closing) popup.Close();
            };
            popup.Closed += delegate { menu = null; };
            content.Measure(new Size(popup.Width, double.PositiveInfinity));
            var anchor = Menu.Anchor(workArea, new Rect(Left, Top, Width, Height),
                new Size(popup.Width, content.DesiredSize.Height));
            popup.Left = anchor.X;
            popup.Top = anchor.Y;
            popup.Show();
            popup.Activate();
        }

        private void Open(string route)
        {
            menu.Close();
            if (desktop == null)
            {
                desktop = new DesktopWindow(api, prefs, workArea, desktopBounds);
                desktop.Owner = this;
                desktop.Closed += delegate {
                    desktopBounds = desktop.LastBounds;
                    desktop = null;
                };
            }
            desktop.Open(route);
        }

        private void Toggle()
        {
            menu.Close();
            var updated = prefs.Copy();
            updated.Roam = !updated.Roam;
            Save(updated);
        }

        internal void Edit()
        {
            if (menu != null) menu.Close();
            if (settings != null) { settings.Activate(); return; }
            editor = new Editor(prefs, Save, workArea.Height);
            settings = Ui.Popup(Ui.T("编辑宠物", "Edit pet"), editor.View, 510, true);
            settings.Owner = this;
            editor.Close = settings.Close;
            settings.Closed += delegate {
                if (settings != null && settings.WindowState == WindowState.Normal)
                    editorLocation = new Point(settings.Left, settings.Top);
                settings = null;
                editor = null;
            };
            CenterEditor();
            settings.Show();
            settings.Activate();
        }

        private void CenterEditor()
        {
            editor.View.Measure(new Size(settings.Width, double.PositiveInfinity));
            double width = settings.Width;
            double height = editor.View.DesiredSize.Height;
            double left = editorLocation.HasValue
                ? editorLocation.Value.X : workArea.Left + (workArea.Width - width) / 2;
            double top = editorLocation.HasValue
                ? editorLocation.Value.Y : workArea.Top + (workArea.Height - height) / 2;
            settings.Left = Math.Max(workArea.Left, Math.Min(left, workArea.Right - width));
            settings.Top = Math.Max(workArea.Top, Math.Min(top, workArea.Bottom - height));
        }

        private void Apply(Preferences p)
        {
            prefs = p;
            Width = Height = p.Size;
            if (pet == null || p.Species != species)
            {
                PetView next;
                if (p.Species == Preferences.CatSpecies)
                {
                    var cat = new Cat();
                    next = cat;
                }
                else
                {
                    var dog = new Dog();
                    next = dog;
                }
                if (pet != null) next.CopyStateFrom(pet);
                species = p.Species;
                pet = next;
                subpixel = pet is Dog ? new TranslateTransform() : null;
                if (subpixel != null) pet.RenderTransform = subpixel;
                Content = pet;
                if (SpeciesChanged != null) SpeciesChanged();
            }
            pet.Coat = p.Coat;
            pet.Accessory = p.Accessory;
            System.Windows.Automation.AutomationProperties.SetName(pet, p.Name);
        }

        private bool Save(Preferences updated)
        {
            try
            {
                updated.Save();
            }
            catch (Exception ex)
            {
                if (!(ex is IOException || ex is UnauthorizedAccessException)) throw;
                MessageBox.Show(settings ?? this, Ui.T("无法保存，请检查本机应用数据目录的写入权限。",
                    "Cannot save. Check the permissions on your local app data folder."), Title);
                return false;
            }
            var position = new Point(Left + (Width - updated.Size) / 2, Top + Height - updated.Size);
            Apply(updated);
            Place(position);
            return true;
        }
    }
}
