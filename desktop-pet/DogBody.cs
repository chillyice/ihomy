using System;
using System.Windows;
using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Dog
    {
        private sealed partial class Pose
        {
            private static readonly Brush FloorShade = MakeFloorShade();

            private static Brush MakeFloorShade()
            {
                var shade = new RadialGradientBrush(Color.FromArgb(52, 124, 74, 35), Color.FromArgb(0, 124, 74, 35));
                shade.Freeze();
                return shade;
            }

            // The five views share seven cubic spans. Their landmarks run
            // from the rump over the back and neck, then down the breast
            // and along the belly. Left-facing views mirror this drawing.
            private static readonly double[][] Profiles = {
                // Back
                new double[] { 119,148, 117,122,119,104,126,87, 130,76,138,69,147,65,
                    154,62,165,62,173,65, 182,69,190,76,194,87, 201,104,203,122,201,148,
                    199,199,186,202,160,202, 134,202,121,199,119,148 },
                // Walking away
                new double[] { 73,164, 73,136,100,119,139,103, 163,93,177,89,188,77,
                    197,64,207,60,220,60, 238,68,244,89,237,103, 232,120,225,143,206,151,
                    181,164,157,175,133,190, 101,211,73,196,73,164 },
                // Profile
                new double[] { 52,132, 52,107,70,94,98,94, 125,94,146,101,175,97,
                    197,94,199,76,222,68, 242,62,262,85,255,103, 246,126,244,169,211,174,
                    181,179,156,154,118,161, 86,169,52,166,52,132 },
                // Approaching
                new double[] { 74,95, 78,68,102,57,126,68, 147,77,165,96,185,96,
                    201,96,218,87,234,98, 249,112,246,132,237,149, 229,174,216,195,191,191,
                    166,187,154,156,125,146, 98,136,69,126,74,95 },
                // Front
                new double[] { 119,120, 119,89,122,72,133,62, 140,56,148,54,154,54,
                    158,53,162,53,166,54, 172,54,180,56,187,62, 198,72,201,89,201,120,
                    201,166,196,191,160,191, 124,191,119,166,119,120 },
                // Sitting
                new double[] { 115,191, 115,148,118,126,133,116, 140,111,148,111,154,111,
                    158,110,162,110,166,111, 172,111,180,111,187,116, 202,126,205,148,205,191,
                    205,227,217,259,160,259, 103,259,115,227,115,191 },
                // Curled up
                new double[] { 56,207, 56,182,75,169,105,169, 129,169,150,178,171,178,
                    187,178,201,178,216,184, 232,191,244,210,239,229, 234,244,222,246,203,246,
                    180,246,147,247,118,247, 83,247,56,242,56,207 },
                // Play bow
                new double[] { 54,132, 54,105,74,88,100,94, 130,101,152,145,176,154,
                    195,162,210,151,226,162, 245,174,247,199,236,220, 230,239,211,246,192,241,
                    163,232,157,180,115,169, 86,161,54,168,54,132 }
            };

            private Geometry Torso()
            {
                double view = Math.Atan2(s, c) * 4 / Math.PI + 2;
                int index = Math.Max(0, Math.Min(3, (int)view));
                double weight = view - index;
                var a = Profiles[index];
                var b = Profiles[index + 1];
                var points = new Point[a.Length / 2];
                double lift = (bob + 35 * jump + 10 * carry - 12 * crouch) * vertical;
                for (int i = 0; i < a.Length; i += 2)
                {
                    double x = Mix(a[i], b[i], weight), y = Mix(a[i + 1], b[i + 1], weight);
                    x = Mix(Mix(Mix(x, Profiles[5][i], sitting), Profiles[6][i], sleep), Profiles[7][i], stretch);
                    y = Mix(Mix(Mix(y, Profiles[5][i+1], sitting), Profiles[6][i+1], sleep), Profiles[7][i+1], stretch);
                    points[i / 2] = new Point(x, y - lift * (1 - .65 * sleep));
                }
                var body = new StreamGeometry();
                using (var p = body.Open())
                {
                    p.BeginFigure(points[0], true, true);
                    for (int i = 1; i < points.Length; i += 3)
                        p.BezierTo(points[i], points[i+1], points[i+2], true, true);
                }
                body.Freeze();
                return body;
            }

            // All adjacent surfaces are filled in one pass. Matching winding
            // keeps the overlapping upper legs opaque without a joint line.
            private Geometry CoatOutline(Limb[] legs)
            {
                var skin = new GeometryGroup { FillRule = FillRule.Nonzero };
                skin.Children.Add(Torso());
                foreach (var leg in legs) if (leg.Near) skin.Children.Add(leg.Outline);
                skin.Freeze();
                return skin;
            }

            private void DrawBody(Limb[] legs)
            {
                Geometry skin = CoatOutline(legs);
                Vector spine = chest - rump;
                double top = Math.Min(rump.Y - 41, chest.Y - 45);
                double bottom = Math.Max(chest.Y, rump.Y) + 86;
                var coat = Gradient(center, top, center, bottom, Fur("#ffca79"),
                    Fur("#f6ac54"), Fur("#ee943f"), Fur("#e48839"));
                dc.DrawGeometry(coat, null, skin);
                dc.PushClip(skin);

                // The light along the back follows the spine.
                Layer(rump.X, rump.Y, Math.Atan2(spine.Y, spine.X), spine.Length / 102, 1);
                dc.PushOpacity(c);
                Fill("M-12 -41 C17 -46 53 -37 100 -51 Q83 -34 55 -32 L65 -35 " +
                    "Q44 -29 17 -30 Q4 -31 -12 -41Z", Fur("#ffda8b9b"));
                Stroke("M15 -24 L22 -25 M25 -22 L30 -23 M44 -29 L49 -29", Fur("#ffdfa371"), 2.6);
                Pop();
                Pop();
                Pop();

                var flank = Towards(rump, chest, .52);
                dc.DrawGeometry(Gradient(0, flank.Y - 18, 0, flank.Y + 88,
                    Fur("#b3512100"), Fur("#b3512110"), Fur("#b3512160"), Fur("#b3512100")), null, skin);
                foreach (var leg in legs) if (leg.Near) Muscle(leg);
                dc.DrawGeometry(Paper, null, skin);
            }

            // Light fades to zero above the elbow or stifle. No wash or
            // contour crosses the shoulder, hip or neck at its top edge.
            private void Muscle(Limb leg)
            {
                double y = leg.Root.Y;
                double length = Math.Max(33, leg.Joint.Y - y);
                var light = Gradient(0, y - 9, 0, y + length + 29,
                    Fur("#ffcb7800"), Fur("#f7b25824"), Fur("#f7ab4edb"), Fur("#ed9946c4"), Fur("#ed994600"));
                dc.DrawGeometry(light, null, leg.Outline);
            }

            private void DrawCollar()
            {
                var root = chest + new Vector(8 * c, -2);
                Vector neck = head - root;
                double angle = Math.Atan2(neck.Y, neck.X) + Math.PI / 2;
                if (s > -.71)
                {
                    dc.PushOpacity(1 - rear);
                    Layer(root.X + 26 * c, root.Y + 1, .06 * c, 1 - .39 * c, 1 + .34 * sitting);
                    const string bib = "M-27 -25 Q-19 -5 -32 10 L-27 8 Q-30 20 -16 31 L-17 26 " +
                        "Q-14 40 0 46 Q13 42 17 31 L19 35 Q33 20 30 3 L34 8 Q32 -17 23 -30Z";
                    Fill(bib, Gradient(0, -18, 0, 39, Solid("#ffe2aa"), Solid("#fff3d4"), Solid("#ffdfae")));
                    Stroke("M-11 19 Q-4 30 6 27 M8 18 L14 14", Solid("#fffae7ad"), 2.3);
                    Pop();
                    Pop();
                }
                if (accessory != 0) return;
                Point collar = root + neck * (.22 - .16 * sitting);
                Layer(collar.X, collar.Y, angle * .77, 1 + .19 * sitting, 1);
                Fill("M-35 -7 Q-4 5 35 -7 L36 4 Q3 17 -37 4Z",
                    Gradient(-34, 0, 35, 0, Solid("#355c50"), Solid("#59957c"), Solid("#326552")));
                Stroke("M-34 -4 Q1 7 34 -4", Solid("#9bcea6"), 1.6);
                Pop();
                if (rear < 1)
                {
                    dc.PushOpacity(1 - rear);
                    Bell(root.X + 31 * c, root.Y + (c * 8) + 10 * sitting, 1 + .14 * sitting);
                    Pop();
                }
            }

            private void DrawTail()
            {
                // Three joints follow the pelvis with a progressively later beat.
                double tip = Mix(Math.Sin(Time * 4.1 - .73), Math.Sin(phase - 1.27), move);
                var tailRoot = Project(-82 + 4 * sitting, -sway, hips + 12);
                // Bend in camera space after the root is projected. Even when
                // looking along the spine the tip must not fold over the base.
                double turn = -c * 44 + 39 * s * tip;
                double length = 55 + 10 * tip + 10 * rear;
                var middle = tailRoot + new Vector(-34 * c + 16 * s * wag, -14 - 7 * wag - 10 * rear);
                var end = tailRoot + new Vector(turn, -length);
                if (sitting > 0 || sleep > 0)
                {
                    double lie = Math.Max(sitting, sleep);
                    int flank = mirror ? 1 : -1;
                    tailRoot = Towards(tailRoot, new Point(rump.X + flank * 16, floor - 28), lie);
                    middle = Towards(middle, new Point(rump.X + flank * 62, floor - 12), lie);
                    end = Towards(end, new Point(rump.X + flank * (91 - 7 * wag), floor - 53 - 15 * wag), lie);
                    end = Towards(end, new Point(center - 2, floor - 19), sleep);
                    middle = Towards(middle, new Point(rump.X - 40, floor - 11), sleep);
                }
                var strand = new StreamGeometry();
                var v = end - middle;
                if (v.Length < .001) return;
                v.Normalize();
                var n = new Vector(-v.Y, v.X);
                Vector u = middle - tailRoot;
                if (u.Length < .001) return;
                u.Normalize();
                Vector h = v + u;
                if (h.Length < .001) return;
                h.Normalize();
                var w = new Vector(-u.Y, u.X);
                var m = new Vector(-h.Y, h.X);
                double l = Math.Min(21, (end - middle).Length * .45);
                using (var p = strand.Open())
                {
                    p.BeginFigure(tailRoot - w * 10, true, true);
                    p.BezierTo(tailRoot + u * 18 - w * 11, middle - h * 16 - m * 15, middle - m * 15, true, true);
                    p.BezierTo(middle + h * l - m * 15, end - v * 8 - n * 13, end - n * 8, true, true);
                    p.BezierTo(end + v * 10 - n * 3, end + v * 10 + n * 6, end + n * 8, true, true);
                    p.BezierTo(end + n * 11 - v * 7, middle + h * l + m * 11, middle + m * 11, true, true);
                    p.BezierTo(middle - h * 12 + m * 11, tailRoot + u * 16 + w * 11, tailRoot + w * 9, true, true);
                    p.BezierTo(tailRoot + w * 9 - u * 11, tailRoot - w * 10 - u * 11, tailRoot - w * 10, true, true);
                }
                strand.Freeze();
                dc.DrawGeometry(Gradient(tailRoot.X, tailRoot.Y, end.X, end.Y,
                    Fur("#ed963f"), Fur("#fcaf52"), Fur("#ffcd75")), null, strand);
                dc.PushClip(strand);
                Layer(end.X, end.Y, Math.Atan2(v.Y, v.X));
                Fill("M-16 -20 L-12 -4 L-17 -6 Q-9 4 -14 15 L-11 20 H14 V-24Z", Solid("#fff2d6"));
                Pop();
                Pop();
                dc.DrawGeometry(Paper, null, strand);
            }

            private static Point Towards(Point from, Point to, double amount) { return from + (to - from) * amount; }
        }
    }
}
