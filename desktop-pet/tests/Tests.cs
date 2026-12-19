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
    internal static partial class Tests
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

        private static void RenderDogs()
        {
            var gallery = new UniformGrid { Columns = 4, Background = Brushes.OldLace };
            for (int i = 0; i < 16; ++i)
            {
                gallery.Children.Add(new Dog {
                    Coat = i % 4, Accessory = i % 4, Time = .35 * i, Right = i % 4 < 2,
                    Walking = i >= 4, Cycles = i / 8.0, Rest = i == 2 ? 8 : 3, Sleeping = i == 2,
                    View = (Heading)Math.Max(0, i / 4 - 1), Lifted = i == 3, Hello = i == 1
                });
            }
            Render(gallery, "poses", 800, 800);

            var headings = new[] { Heading.Front, Heading.Back, Heading.Side, Heading.Side,
                Heading.Toward, Heading.Away, Heading.Toward, Heading.Away };
            var angles = new UniformGrid { Columns = 4, Background = Brushes.OldLace };
            for (int i = 0; i < 16; ++i)
            {
                int angle = i % 8;
                angles.Children.Add(new Dog {
                    Accessory = 3, View = headings[angle], Right = angle != 2 && angle != 4 && angle != 5,
                    Walking = i >= 8, Cycles = 0
                });
            }
            Render(angles, "eight-directions", 1120, 1120);
            foreach (var dog in angles.Children.OfType<Dog>().Skip(8))
                CheckWalkCycle(dog.View, dog.Right);
        }

        private static void RenderCats()
        {
            var gallery = new UniformGrid { Columns = 4, Background = Brushes.OldLace };
            for (int i = 0; i < 16; ++i)
            {
                gallery.Children.Add(new Cat {
                    Coat = i % 4, Accessory = i % 4, Time = .35 * i, Right = i % 4 < 2,
                    Walking = i >= 4, Cycles = i / 8.0, Rest = i == 2 ? 8 : 3, Sleeping = i == 2,
                    View = (Heading)Math.Max(0, i / 4 - 1), Lifted = i == 3, Hello = i == 1
                });
            }
            Render(gallery, "poses-cat", 800, 800);
            CheckPose(new Cat { Rest = 3, Motion = PetMotion.Yawn, MotionProgress = .45, Time = 1.2 }, "cat-yawn");
            CheckPose(new Cat { Rest = 3, Motion = PetMotion.Stretch, MotionProgress = .5, Time = .8 }, "cat-stretch");
            CheckPose(new Cat { Rest = 8, Sleeping = true, Time = 1.1 }, "cat-sleep");
            CheckPose(new Cat { Rest = 3, Hello = true, Time = .4 }, "cat-hello");
        }

        private static void CheckPose(PetView pet, string label)
        {
            const int size = 160;
            pet.Measure(new Size(size, size));
            pet.Arrange(new Rect(0, 0, size, size));
            pet.InvalidateVisual();
            pet.UpdateLayout();
            var target = new RenderTargetBitmap(size, size, 96, 96, PixelFormats.Pbgra32);
            target.Render(pet);
            var pixels = new byte[size * size * 4];
            target.CopyPixels(pixels, 4 * size, 0);
            int visible = 0;
            for (int p = 0; p < size * size; ++p)
            {
                if (pixels[4 * p + 3] < 64) continue;
                ++visible;
                if (p % size == 0 || p % size == size - 1 || p < size || p >= size * (size - 1))
                    throw new Exception("Clipped pose " + label);
            }
            Check(visible > size * size / 12, "Missing pose " + label);
        }

        private static void RenderMoods()
        {
            var poses = new[] {
                new Dog { Rest = 3, Motion = PetMotion.LookAround, MotionProgress = .25, Time = .4 },
                new Dog { Rest = 3, Motion = PetMotion.EarFlick, MotionProgress = .5, Time = .9 },
                new Dog { Rest = 3, Motion = PetMotion.Yawn, MotionProgress = .45, Time = 1.2 },
                new Dog { Rest = 3, Motion = PetMotion.Groom, MotionProgress = .5, Time = 1.5 },
                new Dog { Rest = 3, Motion = PetMotion.Knead, MotionProgress = .25, Time = .7 },
                new Dog { Rest = 3, Motion = PetMotion.Pounce, MotionProgress = .15, Time = .2 },
                new Dog { Rest = 3, Motion = PetMotion.Pounce, MotionProgress = .5, Time = .3 },
                new Dog { Rest = 3, Motion = PetMotion.Pounce, MotionProgress = .88, Time = .35 },
                new Dog { Rest = 8, Sleeping = true, Time = 1.1 },
                new Dog { Rest = 8, Sleeping = true, Time = 4.2, Coat = 2, Accessory = 1 },
                new Dog { Rest = 3, Motion = PetMotion.Stretch, MotionProgress = .5, Time = .8 },
                new Dog { Rest = 3, Motion = PetMotion.Stretch, MotionProgress = .2, Time = .4, Coat = 1 },
                new Dog { Rest = 3, GazeX = 1, GazeY = -.4, Time = .1, Accessory = 2 },
                new Dog { Rest = 3, Motion = PetMotion.Yawn, MotionProgress = .45, Coat = 2, Accessory = 1, Time = 2.1 },
                new Dog { Rest = 3, Motion = PetMotion.Groom, MotionProgress = .5, Coat = 3, Accessory = 3, Time = 2.4 },
                new Dog { Rest = 8, Sleeping = true, Coat = 3, Accessory = 2, Time = 2.8 }
            };
            var gallery = new UniformGrid { Columns = 4, Background = Brushes.OldLace };
            foreach (var dog in poses) gallery.Children.Add(dog);
            Render(gallery, "moods", 800, 800);
            CheckPose(new Dog { Rest = 3, Motion = PetMotion.Yawn, MotionProgress = .45, Time = 1.2 }, "yawn");
            CheckPose(new Dog { Rest = 3, Motion = PetMotion.Groom, MotionProgress = .5, Time = 1.5 }, "groom");
            CheckPose(new Dog { Rest = 3, Motion = PetMotion.Pounce, MotionProgress = .5, Time = .3 }, "pounce");
            CheckPose(new Dog { Rest = 8, Sleeping = true, Time = 1.1 }, "sleep");
            CheckPose(new Dog { Rest = 3, Motion = PetMotion.Stretch, MotionProgress = .5, Time = .8 }, "stretch");
            CheckPose(new Dog { Rest = 3, Motion = PetMotion.Stretch, MotionProgress = .25, Time = .4, Coat = 3 }, "stretch-early");
        }

        private static void CheckWalkCycle(Heading view, bool right)
        {
            const int size = 120;
            var dog = new Dog { Walking = true, View = view, Right = right };
            dog.Measure(new Size(size, size));
            dog.Arrange(new Rect(0, 0, size, size));
            var target = new RenderTargetBitmap(size, size, 96, 96, PixelFormats.Pbgra32);
            var pixels = new byte[size * size * 4];
            byte[] contact = null;
            for (int frame = 0; frame < 32; ++frame)
            {
                dog.Cycles = frame / 32.0;
                dog.Time = 1.44 * dog.Cycles;
                dog.InvalidateVisual();
                dog.UpdateLayout();
                target.Clear();
                target.Render(dog);
                target.CopyPixels(pixels, 4 * size, 0);
                int visible = 0;
                for (int p = 0; p < size * size; ++p)
                {
                    if (pixels[4 * p + 3] < 64) continue;
                    ++visible;
                    if (p % size == 0 || p % size == size - 1 || p < size || p >= size * (size - 1))
                        throw new Exception("Clipped dog " + view + " at frame " + frame);
                }
                Check(visible > size * size / 10, "Missing walking dog");
                if (frame == 0) contact = (byte[])pixels.Clone();
                if (frame == 7) Check(!pixels.SequenceEqual(contact), "Static walk " + view);
            }
        }

        private static void RenderWalkCycle()
        {
            var views = new[] { Heading.Side, Heading.Front, Heading.Back, Heading.Toward };
            var gallery = new UniformGrid { Columns = 8, Background = Brushes.OldLace };
            foreach (var view in views)
                for (int i = 0; i < 8; ++i)
                {
                    double cycles = i / 8.0;
                    gallery.Children.Add(new Dog {
                        View = view, Right = true, Walking = true, Cycles = cycles,
                        Time = 1.44 * cycles, Accessory = 3
                    });
                }
            Render(gallery, "walk-cycle", 960, 480);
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
            var menu = Menu.Build(prefs, true, () => action = "login", p => action = p,
                () => action = "edit", () => action = "stay", () => action = "exit", () => action = "close");
            var guest = Menu.Build(prefs, false, () => action = "login", p => action = p,
                () => action = "edit", () => action = "stay", () => action = "exit", () => action = "close");
            string theme = dark ? "-dark" : "";
            Render(editor.View, "editor" + theme, 510, 650);
            Render(menu, "menu" + theme, 300, 270);
            Render(guest, "menu-guest" + theme, 300, 230);
            Click(guest, Ui.T("登录", "Sign in"));
            Check(action == "login", "Login action");
            action = "";

            var dog = Children<Dog>(editor.View).Single();
            var seen = new HashSet<string>();
            for (int i = 0; i < 8; ++i)
            {
                editor.Animate(3);
                Check(dog.Walking && dog.Cycles > 0, "Editor animates the selected coat");
                seen.Add(dog.View + ":" + dog.Right);
            }
            Check(seen.Count == 8, "Editor shows all eight directions");
            editor.Animate(3);
            Check(!dog.Walking && dog.Rest >= 2, "Editor returns to the seated pose");

            var species = Children<RadioButton>(editor.View)
                .Where(b => AutomationProperties.GetName(b).StartsWith(Ui.T("物种", "Species"))).ToArray();
            Check(species.Length == 2, "Editor shows species choices");
            species[1].IsChecked = true;
            var cat = Children<Cat>(editor.View).Single();
            editor.Animate(3.5);
            Check(cat.Walking && cat.Cycles > 0, "Editor previews the cat");
            species[0].IsChecked = true;
            dog = Children<Dog>(editor.View).Single();

            foreach (var item in Preferences.Catalog)
            {
                Click(menu, Ui.T(item.Label, item.English));
                Check(action == item.Path, "Wrong menu target");
            }
            Click(menu, Ui.T("编辑宠物", "Edit pet"));
            Check(action == "edit", "Edit action");
            Click(menu, Ui.T("停在这里", "Stay here"));
            Check(action == "stay", "Pause action");
            var fields = Children<TextBox>(editor.View).ToArray();
            Check(fields.Length == 1, "Editor no longer shows the site field");
            fields[0].Text = " ";
            Click(editor.View, Ui.T("保存", "Save"));
            Check(!closed && saved == null, "Reject empty name before closing");
            fields[0].Text = "可可";
            Children<RadioButton>(editor.View).ElementAt(4).IsChecked = true;
            Children<RadioButton>(editor.View).ElementAt(7).IsChecked = true;
            var sliders = Children<Slider>(editor.View).ToArray();
            sliders[0].Value = 175;
            sliders[1].Value = 75;
            var shortcuts = Children<ToggleButton>(editor.View).Where(b => b.GetType() == typeof(ToggleButton)).ToArray();
            foreach (var toggle in new[] { shortcuts[0], shortcuts[1], shortcuts[2], shortcuts[2] })
            {
                toggle.IsChecked = !toggle.IsChecked;
                toggle.RaiseEvent(new RoutedEventArgs(ButtonBase.ClickEvent));
            }
            Check(prefs.Name == "团子" && prefs.Shortcuts[0] == "/home", "Uncommitted edits leaked");
            Click(editor.View, Ui.T("保存", "Save"));
            Check(closed && saved.Name == "可可" && saved.Coat == 2 && saved.Accessory == 1, "Save appearance");
            Check(saved.Size == 175 && saved.Speed == 75 && !saved.Roam, "Save motion");
            Check(saved.Site == prefs.Site, "Site stays internal");
            Check(saved.Shortcuts.Last() == "/plan" && !saved.Shortcuts.Contains("/home"), "Save menu");

            var compact = new Editor(saved, p => false, 480);
            compact.View.Measure(new Size(510, double.PositiveInfinity));
            Check(compact.View.DesiredSize.Height <= 480, "Editor exceeds a short screen");
            var popup = Ui.Popup("Menu", menu, 300, false);
            new WindowInteropHelper(popup).EnsureHandle();
            popup.Close();
        }

        private static void Icons()
        {
            Check(Ui.WindowIcon() != null, "Window icon missing");
            foreach (string name in new[] { "tray.ico", "tray-cat.ico" })
            {
                using (var stream = typeof(Ui).Assembly.GetManifestResourceStream(name))
                {
                    Check(stream != null, name + " resource missing");
                    if (stream == null) continue;
                    using (var icon = new System.Drawing.Icon(stream, new System.Drawing.Size(16, 16)))
                        Check(icon.Width == 16 && icon.Height == 16, name + " size");
                }
            }
        }

        private static void PageBounds()
        {
            var works = new[] {
                new Rect(0, 0, 1920, 1040), new Rect(-1280, -100, 1280, 480), new Rect(100, 50, 320, 240)
            };
            foreach (var work in works)
            {
                Rect start = DesktopWindow.StartBounds(work);
                Check(work.Contains(start) && start.Width > 0 && start.Height > 0, "Viewer outside work area");
                Rect fit = DesktopWindow.Fit(new Rect(work.Right + 500, work.Bottom + 500, 1000, 800), work);
                Check(work.Contains(fit), "Remembered viewer outside work area");
                Check(fit.Width >= Math.Min(360, work.Width) && fit.Height >= Math.Min(320, work.Height),
                    "Remembered viewer too small");
            }
        }

        private static void ScreenBounds()
        {
            var host = new PetWindow(Preferences.Defaults());
            new WindowInteropHelper(host).EnsureHandle();
            Check(host.Topmost && host.AllowsTransparency && !host.ShowInTaskbar, "Overlay window");
            Check(host.Species == Preferences.DogSpecies && host.Content is Dog, "Default pet is a dog");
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
            var catPrefs = Preferences.Defaults();
            catPrefs.Species = Preferences.CatSpecies;
            var catHost = new PetWindow(catPrefs);
            new WindowInteropHelper(catHost).EnsureHandle();
            Check(catHost.Species == Preferences.CatSpecies && catHost.Content is Cat, "Pet window selects the cat");
            catHost.Close();
        }

        [STAThread]
        public static int Main()
        {
            try
            {
                new Application { ShutdownMode = ShutdownMode.OnExplicitShutdown };
                RoamingTests.Run();
                MoodsTests.Run();
                Icons();
                PageBounds();
                PreferencesTests.Run();
                ApiTests.Run();
                DogRigTests.Run();
                RenderRig();
                RenderDogs();
                RenderCats();
                RenderWalkCycle();
                RenderMoods();
                RenderPanels(false);
                RenderPanels(true);
                DesktopPanels(false);
                DesktopPanels(true);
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
