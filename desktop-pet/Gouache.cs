using System;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace Ihomy.DesktopPet
{
    // Generate a small dry-brush wash once. The pigment is in each part's local
    // coordinates, so it travels with the ear, head or paw without frame noise.
    internal static class Gouache
    {
        private const int Width = 160, Height = 128;
        private static readonly double[] Grain = MakeGrain();

        private static double[] MakeGrain()
        {
            var random = new Random(89);
            var grain = new double[Width * Height];
            // Layer fibre, broken brush strokes, and broad patches of uneven pigment.
            foreach (int scale in new[] { 1, 3, 10, 24 })
            {
                var noise = new double[(Width + 2) * (Height + Width / 4 + 2)];
                for (int i = 0; i < noise.Length; ++i) noise[i] = random.NextDouble() - .5;
                for (int y = 0; y < Height; ++y)
                for (int x = 0; x < Width; ++x)
                {
                    double u = (double)x / scale;
                    double v = (y + .24 * x) / scale;
                    if (scale == 3) u *= .38;
                    int row = Width + 2;
                    int at = (int)u + (int)v * row;
                    u -= (int)u;
                    v -= (int)v;
                    double a = noise[at] * (1 - u) + noise[at + 1] * u;
                    double b = noise[at + row] * (1 - u) + noise[at + row + 1] * u;
                    grain[x + y * Width] += ((1 - v) * a + v * b) * (scale == 1 ? 36 : 17);
                }
            }
            return grain;
        }

        private static byte Tint(byte a, byte b, double mix, double fleck)
        {
            return (byte)Math.Max(0, Math.Min(255, a + (b - a) * mix + fleck));
        }

        public static Brush Wash(string light, string shade)
        {
            var a = (Color)ColorConverter.ConvertFromString(light);
            var b = (Color)ColorConverter.ConvertFromString(shade);
            var pixels = new byte[Width * Height * 4];
            for (int y = 0; y < Height; ++y)
            for (int x = 0; x < Width; ++x)
            {
                double dx = x / (double)Width - .32, dy = y / (double)Height - .22;
                double mix = Math.Min(1, dx * dx * .8 + dy * dy * 1.15 + .18);
                int i = x + y * Width;
                double fleck = Grain[i];
                pixels[i * 4] = Tint(a.B, b.B, mix, fleck);
                pixels[i * 4 + 1] = Tint(a.G, b.G, mix, fleck);
                pixels[i * 4 + 2] = Tint(a.R, b.R, mix, fleck);
                pixels[i * 4 + 3] = 255;
            }
            var image = BitmapSource.Create(Width, Height, 96, 96, PixelFormats.Bgra32, null, pixels, Width * 4);
            var brush = new ImageBrush(image) { Stretch = Stretch.Fill };
            brush.Freeze();
            return brush;
        }
    }
}
