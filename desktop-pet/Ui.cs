using System;
using System.Collections.Generic;
using System.Globalization;
using System.Reflection;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Markup;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;
using Microsoft.Win32;

namespace Ihomy.DesktopPet
{
    internal static class Ui
    {
        internal static string T(string zh, string en)
        {
            return CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "zh" ? zh : en;
        }

        internal static object Resource(string name)
        {
            using (var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream(name))
                return XamlReader.Load(stream);
        }

        internal static void Theme(bool? darkOverride = null)
        {
            bool dark = darkOverride ?? object.Equals(0, Registry.GetValue(
                @"HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize",
                "AppsUseLightTheme", 1));
            var colors = new Dictionary<string, string[]> {
                { "Paper", new[] { "#FFF9EC", "#332922" } }, { "Pad", new[] { "#F3E9D7", "#44382E" } },
                { "Line", new[] { "#DFD1B8", "#675440" } }, { "Ink", new[] { "#483729", "#FFF2D8" } },
                { "Dim", new[] { "#71604D", "#D6C3A6" } }, { "Tint", new[] { "#E8EAD2", "#474934" } },
                { "Accent", new[] { "#556735", "#C7D69A" } }, { "Focus", new[] { "#A45734", "#FFC380" } },
                { "Alert", new[] { "#A14132", "#FFA797" } }, { "Sky", new[] { "#EBE2C8", "#505166" } },
                { "Hill", new[] { "#9AA26A", "#646B51" } }, { "Sun", new[] { "#FFE5AA", "#F6D6A4" } },
            };
            var resources = (ResourceDictionary)Resource("Theme.xaml");
            foreach (var color in colors)
                resources[color.Key] = new SolidColorBrush((Color)ColorConverter.ConvertFromString(color.Value[dark ? 1 : 0]));
            Application.Current.Resources = resources;
        }

        internal static Brush ColorOf(string key) { return (Brush)Application.Current.Resources[key]; }

        internal static TextBlock Text(string text, double size = 14, string color = "Ink", bool bold = false)
        {
            return new TextBlock { Text = text, Foreground = ColorOf(color), FontSize = size,
                VerticalAlignment = VerticalAlignment.Center, FontWeight = bold ? FontWeights.SemiBold : FontWeights.Normal };
        }

        internal static StackPanel Row()
        {
            return new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
        }

        internal static DockPanel Pair(UIElement left, UIElement right)
        {
            var panel = new DockPanel();
            DockPanel.SetDock(right, Dock.Right);
            panel.Children.Add(right);
            panel.Children.Add(left);
            return panel;
        }

        // All icons share a 24 x 24 view box. Paths match the registered ihomy routes.
        private static readonly Dictionary<string, string> Icons = new Dictionary<string, string> {
            { "/home", "M3 10 L12 3 21 10 V21 H15 V14 H9 V21 H3 Z" },
            { "/plan", "M3 6 Q3 5 5 5 H19 Q21 5 21 7 V19 Q21 21 19 21 H5 Q3 21 3 19 Z M7 3 V7 M17 3 V7 M3 10 H21 M8 15 L11 18 16 13" },
            { "/album", "M3 4 H21 V20 H3 Z M3 17 L8 12 11 15 16 10 21 15 M9 9 A1.5 1.5 0 1 1 6 9 A1.5 1.5 0 1 1 9 9" },
            { "/book", "M20 9 V7 H5 Q2 7 4 5 L17 2 V7 M3 6 V18 Q3 20 5 20 H20 V16 M21 11 H16 Q11 13.5 16 16 H21 Z" },
            { "/weather", "M17 12 A5 5 0 1 1 7 12 A5 5 0 1 1 17 12 M12 2 V4 M12 20 V22 M2 12 H4 M20 12 H22 M5 5 L6 6 M18 18 L19 19 M5 19 L6 18 M18 6 L19 5" },
            { "/chat", "M4 16 C-3 2 22 -3 22 11 Q22 21 10 19 L4 22 Z M8 10 V11 M12 10 V11 M16 10 V11" },
            { "/music", "M9 18 V5 L20 3 V16 M9 9 L20 7 M9 18 A3 3 0 1 1 3 18 A3 3 0 1 1 9 18 M20 16 A3 3 0 1 1 14 16 A3 3 0 1 1 20 16" },
            { "/cinema", "M2 5 H22 V19 H2 Z M10 9 L15 12 10 15 Z" },
            { "/task", "M8 5 H4 V21 H20 V5 H16 M8 3 H16 V7 H8 Z M8 14 L11 17 16 11" },
            { "/kitchen", "M5 13 C-2 12 2 3 7 6 Q12 -2 17 6 C22 3 26 12 19 13 V21 H5 Z M5 17 H19" },
            { "/tools", "M14 4 Q11 0 8 4 L12 8 8 12 4 8 Q0 16 10 15 L16 21 Q22 23 21 17 L14 10 Q16 7 14 4 Z" },
            { "/games", "M2 16 L4 8 Q5 5 8 6 H16 Q20 5 20 9 L22 16 Q21 22 16 16 H8 Q2 22 2 16 Z M6 11 H10 M8 9 V13 M15 12 V12.5 M18 10 V10.5" },
            { "edit", "M4 16 L17 3 21 7 8 20 3 21 Z M14 6 L18 10" },
            { "exit", "M12 2 V11 M6 5 A9 9 0 1 0 18 5" },
            { "close", "M6 6 L18 18 M18 6 L6 18" },
            { "pause", "M8 5 V19 M16 5 V19" }, { "go", "M6 4 L20 12 6 20 Z" },
            { "check", "M4 12 L10 18 L20 6" },
            { "back", "M15 5 L8 12 L15 19" },
            { "reload", "M20 12 A8 8 0 1 1 17 6 M17 2 V7 H12" },
            { "external", "M14 4 H20 V10 M20 4 L11 13 M9 6 H5 Q3 6 3 8 V19 Q3 21 5 21 H16 Q18 21 18 19 V15" },
            { "min", "M6 12 H18" },
            { "login", "M14 4 H19 Q21 4 21 6 V18 Q21 20 19 20 H14 M3 12 H15 M11 8 L15 12 11 16" }
        };

        internal static Viewbox Icon(string key, double size, string color)
        {
            var canvas = new Canvas { Width = 24, Height = 24 };
            canvas.Children.Add(new Path { Data = Geometry.Parse(Icons[key]), Stroke = ColorOf(color),
                StrokeThickness = 2, StrokeLineJoin = PenLineJoin.Round, StrokeStartLineCap = PenLineCap.Round,
                StrokeEndLineCap = PenLineCap.Round });
            return new Viewbox { Width = size, Height = size, Child = canvas };
        }

        internal static StackPanel Caption(string icon, string label, string color)
        {
            var row = Row();
            row.Children.Add(Icon(icon, 16, color));
            var text = Text(label, 13, color);
            text.Margin = new Thickness(5, 0, 0, 0);
            row.Children.Add(text);
            return row;
        }

        internal static Button Action(string label, object content, Action click)
        {
            var button = new Button { Content = content };
            AutomationProperties.SetName(button, label);
            button.Click += delegate { click(); };
            return button;
        }

        internal static Border Sheet(UIElement child, double padding)
        {
            return new Border { Style = (Style)Application.Current.Resources["Sheet"], Child = child,
                Padding = new Thickness(padding) };
        }

        internal static Window Popup(string title, Border content, double width, bool editor)
        {
            var window = new Window {
                Title = title, Width = width, SizeToContent = SizeToContent.Height, Content = content,
                AllowsTransparency = true, Background = Brushes.Transparent, WindowStyle = WindowStyle.None,
                ShowInTaskbar = editor, ResizeMode = ResizeMode.NoResize, Topmost = true,
                FontFamily = new FontFamily("Segoe UI, Microsoft YaHei UI"), FontSize = 14,
                UseLayoutRounding = true, SnapsToDevicePixels = true
            };
            window.PreviewKeyDown += delegate(object sender, KeyEventArgs args) {
                if (args.Key == Key.Escape) { args.Handled = true; window.Close(); }
            };
            return window;
        }

        internal static ImageSource WindowIcon()
        {
            try
            {
                using (var stream = typeof(Ui).Assembly.GetManifestResourceStream("tray.ico"))
                {
                    if (stream == null) return null;
                    var decoder = new IconBitmapDecoder(stream, BitmapCreateOptions.None, BitmapCacheOption.OnLoad);
                    BitmapFrame best = null;
                    foreach (var frame in decoder.Frames)
                        if (best == null || frame.PixelWidth > best.PixelWidth) best = frame;
                    if (best != null && best.CanFreeze) best.Freeze();
                    return best;
                }
            }
            catch (Exception)
            {
                return null;
            }
        }

        // Drag a frameless window from non-interactive areas such as a title bar.
        internal static void DragWindow(UIElement handle)
        {
            Window window = null;
            double left = 0, top = 0;
            Point start = new Point();
            bool dragging = false;
            Action stop = delegate {
                dragging = false;
                window = null;
                if (handle.IsMouseCaptured) handle.ReleaseMouseCapture();
            };
            handle.MouseLeftButtonDown += delegate(object sender, MouseButtonEventArgs e) {
                if (e.ChangedButton != MouseButton.Left || e.Handled) return;
                if (Interactive(e.OriginalSource as DependencyObject)) return;
                Window target = Window.GetWindow(handle);
                if (target == null) return;
                window = target;
                left = target.Left;
                top = target.Top;
                start = CursorPosition(handle);
                dragging = true;
                if (!handle.CaptureMouse())
                {
                    dragging = false;
                    window = null;
                    return;
                }
                e.Handled = true;
            };
            handle.MouseMove += delegate(object sender, MouseEventArgs e) {
                if (!dragging || window == null) return;
                if (e.LeftButton != MouseButtonState.Pressed) { stop(); return; }
                Point now = CursorPosition(handle);
                window.Left = left + (now.X - start.X);
                window.Top = top + (now.Y - start.Y);
            };
            handle.MouseLeftButtonUp += delegate(object sender, MouseButtonEventArgs e) {
                if (dragging) stop();
            };
            handle.LostMouseCapture += delegate { dragging = false; window = null; };
        }

        private static Point CursorPosition(Visual visual)
        {
            var cursor = System.Windows.Forms.Cursor.Position;
            var source = PresentationSource.FromVisual(visual);
            if (source == null || source.CompositionTarget == null) return new Point(cursor.X, cursor.Y);
            return source.CompositionTarget.TransformFromDevice.Transform(new Point(cursor.X, cursor.Y));
        }

        private static bool Interactive(DependencyObject source)
        {
            while (source != null)
            {
                if (source is ButtonBase || source is TextBoxBase || source is Slider || source is ScrollBar) return true;
                if (source is ContentElement)
                {
                    var content = (ContentElement)source;
                    DependencyObject parent = ContentOperations.GetParent(content);
                    if (parent == null)
                    {
                        var framework = content as FrameworkContentElement;
                        if (framework != null) parent = framework.Parent;
                    }
                    source = parent;
                }
                else if (source is Visual || source is System.Windows.Media.Media3D.Visual3D)
                {
                    source = VisualTreeHelper.GetParent(source);
                }
                else
                {
                    source = LogicalTreeHelper.GetParent(source);
                }
            }
            return false;
        }
    }
}
