using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace Ihomy.DesktopPet
{
    internal static class Tests
    {
        private static void Check(bool success, string message)
        {
            if (!success) throw new Exception(message);
        }

        // Exercise the real WPF drawing and embedded templates without a visible window.
        private static void Render(FrameworkElement view, string file, int width, int height)
        {
            view.Measure(new Size(width, height));
            view.Arrange(new Rect(0, 0, width, height));
            view.UpdateLayout();
            var target = new RenderTargetBitmap(width, height, 96, 96, PixelFormats.Pbgra32);
            target.Render(view);
            var encoder = new PngBitmapEncoder();
            encoder.Frames.Add(BitmapFrame.Create(target));
            using (var stream = File.Create(Path.Combine(AppDomain.CurrentDomain.BaseDirectory, file + ".png")))
                encoder.Save(stream);
        }

        private static void RenderCats()
        {
            var gallery = new UniformGrid { Columns = 4, Background = Brushes.OldLace };
            for (int i = 0; i < 16; ++i)
            {
                gallery.Children.Add(new Cat {
                    Coat = i % 4, Accessory = i % 4, Time = .35 * i, Right = i % 4 < 2,
                    Walking = i >= 4, Distance = 14 * i, Rest = i == 2 ? 8 : 0,
                    View = (Heading)Math.Max(0, i / 4 - 1), Lifted = i == 3, Hello = i == 1
                });
            }
            Render(gallery, "poses", 800, 800);
        }

        private static IEnumerable<T> Children<T>(DependencyObject root) where T : DependencyObject
        {
            for (int i = 0; i < VisualTreeHelper.GetChildrenCount(root); i++)
            {
                var child = VisualTreeHelper.GetChild(root, i);
                if (child is T) yield return (T)child;
                foreach (var nested in Children<T>(child)) yield return nested;
            }
        }

        private static void Click(FrameworkElement view, string caption)
        {
            var button = Children<ButtonBase>(view).First(item => AutomationProperties.GetName(item) == caption);
            button.RaiseEvent(new RoutedEventArgs(ButtonBase.ClickEvent));
        }

        private static void RenderPanels(bool dark)
        {
            Ui.Theme(dark);
            var prefs = Preferences.Defaults();
            bool closed = false;
            Preferences saved = null;
            string action = "";
            var editor = new Editor(prefs, p => { saved = p; return true; }, 900);
            editor.Close = () => closed = true;
            var menu = Menu.Build(prefs, p => action = p, () => action = "edit", () => action = "stay",
                () => action = "exit", () => action = "close");
            string theme = dark ? "-dark" : "";
            Render(editor.View, "editor" + theme, 510, 650);
            Render(menu, "menu" + theme, 300, 270);

            foreach (var item in Preferences.Catalog.Take(6))
            {
                Click(menu, Ui.T(item.Label, item.English));
                Check(action == item.Path, "Wrong menu target");
            }
            Click(menu, Ui.T("编辑宠物", "Edit pet"));
            Check(action == "edit", "Edit action");
            Click(menu, Ui.T("停在这里", "Stay here"));
            Check(action == "stay", "Pause action");
            var fields = Children<TextBox>(editor.View).ToArray();
            fields[0].Text = "可可";
            fields[1].Text = "file:///test";
            Click(editor.View, Ui.T("保存", "Save"));
            Check(!closed && saved == null, "Reject bad site before closing");
            fields[1].Text = "http://localhost:5173";
            Children<RadioButton>(editor.View).ElementAt(2).IsChecked = true;
            Children<RadioButton>(editor.View).ElementAt(5).IsChecked = true;
            var sliders = Children<Slider>(editor.View).ToArray();
            sliders[0].Value = 175;
            sliders[1].Value = 75;
            var shortcuts = Children<ToggleButton>(editor.View).Where(b => b.GetType() == typeof(ToggleButton)).ToArray();
            foreach (var toggle in new[] { shortcuts[0], shortcuts[1], shortcuts[7] })
            {
                toggle.IsChecked = !toggle.IsChecked;
                toggle.RaiseEvent(new RoutedEventArgs(ButtonBase.ClickEvent));
            }
            Check(prefs.Name == "团子" && prefs.Shortcuts[0] == "/home", "Uncommitted edits leaked");
            Click(editor.View, Ui.T("保存", "Save"));
            Check(closed && saved.Name == "可可" && saved.Coat == 2 && saved.Accessory == 1, "Save appearance");
            Check(saved.Size == 175 && saved.Speed == 75 && !saved.Roam, "Save motion");
            Check(saved.Shortcuts.Last() == "/music" && !saved.Shortcuts.Contains("/home"), "Save menu");

            var compact = new Editor(saved, p => false, 480);
            compact.View.Measure(new Size(510, double.PositiveInfinity));
            Check(compact.View.DesiredSize.Height <= 480, "Editor exceeds a short screen");
            var popup = Ui.Popup("Menu", menu, 300, false);
            new WindowInteropHelper(popup).EnsureHandle();
            popup.Close();
        }

        private static void ScreenBounds()
        {
            var host = new PetWindow(Preferences.Defaults());
            new WindowInteropHelper(host).EnsureHandle();
            Check(host.Topmost && host.AllowsTransparency && !host.ShowInTaskbar, "Overlay window");
            var areas = System.Windows.Forms.Screen.AllScreens.Select(s => s.WorkingArea)
                .Select(r => new Rect(r.Left, r.Top, r.Width, r.Height)).ToList();
            Console.WriteLine("Work areas: " + string.Join(" / ", areas));
            areas.Add(new Rect(-1280, -100, 1280, 480));
            foreach (var work in areas)
            {
                Rect limits = PetWindow.Limits(work, 200);
                foreach (var point in new[] { limits.TopLeft, limits.TopRight, limits.BottomLeft, limits.BottomRight,
                    new Point(limits.Left + limits.Width / 2, limits.Top + limits.Height / 2) })
                {
                    Rect pet = new Rect(point, new Size(200, 200));
                    var panel = new Size(300, 270);
                    var popup = new Rect(Menu.Anchor(work, pet, panel), panel);
                    Check(work.Contains(pet) && work.Contains(popup), "Window outside the work area");
                }
            }
            host.Close();
        }

        [STAThread]
        public static int Main()
        {
            try
            {
                new Application { ShutdownMode = ShutdownMode.OnExplicitShutdown };
                RoamingTests.Run();
                PreferencesTests.Run();
                RenderCats();
                RenderPanels(false);
                RenderPanels(true);
                ScreenBounds();
                Console.WriteLine("Desktop pet tests passed.");
                return 0;
            }
            catch (Exception e)
            {
                Console.Error.WriteLine(e);
                return 1;
            }
        }
    }
}
