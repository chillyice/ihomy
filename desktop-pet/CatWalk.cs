using System;
using System.Windows;
using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Cat
    {
        private sealed partial class Pose
        {
            // u points to the nose, v to the animal's left, z up from the floor.
            private Point Project(double u, double v, double z)
            {
                return new Point(origin.X + u * c + v * s, origin.Y + pitch * (s * u - c * v) - zScale * z);
            }

            private struct Leg
            {
                public bool Near, Front;
                public double Lift, Turn, Reach, Depth;
                public Point Root, Joint, Ankle, Pad, Contact;
            }

            private Leg PositionLeg(bool front, int flank)
            {
                bool near = End ? front != Back : flank < 0;
                // Mirroring flips the visible flank, but not the stepping order.
                bool left = mirrored ? flank < 0 : flank > 0;
                bool swing = Walking && stride.Swings(front, left);
                double l = swing ? stride.Lift(front, left) : 0;
                double turn = swing ? stride.Turn(front, left) : 0;
                double axis = front ? 81 : -72;
                double dx = Walking ? stride.Foot(front, left) - axis
                    : front ? (Side ? -19 - flank * 11 : -11) : Side ? flank * 13 : 0;
                double toe = axis + dx + (!Walking && Diagonal ? flank * 3 : 0);
                double v = flank * (Walking ? 15.5 : front ? 16 : 19);
                double root = flank * (End ? 15 : front ? 17 : 20);
                var leg = new Leg {
                    Near = near, Front = front, Lift = l, Turn = turn, Reach = dx / (Stride.Length / 4),
                    Depth = toe * s - v * c, Contact = Project(toe, v, 0),
                    Pad = Project(toe, v, 7 + l * (front ? 21 : 18))
                };
                if (front)
                {
                    // Shoulder blade slides, elbow folds back and the wrist leads the paw.
                    leg.Root = Project(67 + dx * .21, root, 120 - Bob);
                    leg.Joint = Project(58 + dx * .33 + 4 * l, root, 76 + 9 * l - Bob * .55);
                    leg.Ankle = Project(73 + dx * .78 + 10 * l - 4 * turn * l, v, 23 + 24 * l);
                }
                else
                {
                    // Hip, forward stifle, backward hock, then the heel-to-toe segment.
                    leg.Root = Project(-65 + dx * .09, root, 119 - Bob - (near ? 0 : 10));
                    leg.Joint = Project(-60 + dx * .42 + 7 * l, root, 77 + 11 * l - Bob * .4);
                    leg.Ankle = Project(-84 + dx * .79 + 4 * l, v, 36 + 15 * l + 3 * turn * l);
                }
                return leg;
            }

            // Curve controls are offsets from joints. Only their transverse width
            // changes with the camera, so limbs stay attached throughout the cycle.
            private struct Anchor
            {
                private readonly Point point;
                private readonly double width;
                public Anchor(Point point, double width) { this.point = point; this.width = width; }
                public Point At(double x, double y) { return new Point(point.X + x * width, point.Y + y); }
            }

            private Geometry LegOutline(Leg leg)
            {
                double upper = End ? (leg.Near ? .71 : .5) : Diagonal ? (leg.Near ? .89 : .69) : 1;
                double lower = End ? .93 : Diagonal ? .96 : 1;
                var a = new Anchor(leg.Root, Side && !leg.Near ? .78 : upper);
                var b = new Anchor(leg.Joint, upper);
                var d = new Anchor(leg.Ankle, lower);
                var f = new Anchor(leg.Pad, lower);
                var outline = new StreamGeometry { FillRule = FillRule.Nonzero };
                using (var path = outline.Open())
                {
                    if (End)
                    {
                        double mass = leg.Front ? 24 : 27;
                        path.BeginFigure(a.At(-mass, -3), true, true);
                        path.BezierTo(a.At(-mass, 17), b.At(-19, -10), b.At(-17, 0), true, true);
                        path.BezierTo(b.At(-11, 15), d.At(-8, -11), d.At(-8, 0), true, true);
                        path.BezierTo(d.At(-8, 9), f.At(-9, -7), f.At(-9, 1), true, true);
                        path.BezierTo(f.At(-9, 7), f.At(9, 7), f.At(9, 1), true, true);
                        path.BezierTo(f.At(9, -7), d.At(8, 9), d.At(8, 0), true, true);
                        path.BezierTo(d.At(8, -11), b.At(11, 15), b.At(17, 0), true, true);
                        path.BezierTo(b.At(19, -10), a.At(mass, 17), a.At(mass, -3), true, true);
                        path.BezierTo(a.At(mass, -29), a.At(-mass, -29), a.At(-mass, -3), true, true);
                    }
                    else if (leg.Front)
                    {
                        double bend = (leg.Pad.X - leg.Joint.X) * .105;
                        path.BeginFigure(a.At(-24, -2), true, true);
                        path.BezierTo(a.At(-22, 14), b.At(-17, -9), b.At(-15, 0), true, true);
                        path.BezierTo(b.At(-11, 19), d.At(-8.7 - bend, -8), d.At(-8, 0), true, true);
                        path.BezierTo(d.At(-7 + bend, 7), f.At(-9, -5), f.At(-8, 1), true, true);
                        path.BezierTo(f.At(-7, 9), f.At(7, 9), f.At(9, 1), true, true);
                        path.BezierTo(f.At(10, -4), d.At(8 + bend, 8), d.At(8, 0), true, true);
                        path.BezierTo(d.At(8 - bend, -10), b.At(13, 16), b.At(16, 0), true, true);
                        path.BezierTo(b.At(18, -16), a.At(25, 14), a.At(22, -3), true, true);
                        path.BezierTo(a.At(18, -28), a.At(-20, -29), a.At(-24, -2), true, true);
                    }
                    else
                    {
                        double flex = Math.Max(0, leg.Reach);
                        double lead = Diagonal && !Back ? 18 : 22;
                        double rise = Diagonal && !Back ? 6 : 15;
                        path.BeginFigure(a.At(-29, -7), true, true);
                        path.BezierTo(a.At(-36, 12), b.At(-24 - flex * 3, -15), b.At(-24 - flex * 3, -5), true, true);
                        path.BezierTo(b.At(-24 - flex * 3, 7), d.At(-10, Diagonal && !Back ? -6 : -11), d.At(-9, 0), true, true);
                        path.BezierTo(d.At(-9, 10), f.At(-10, -6), f.At(-9, 1), true, true);
                        path.BezierTo(f.At(-8, 8), f.At(7, 9), f.At(9, 1), true, true);
                        path.BezierTo(f.At(10, -5), d.At(7, 6), d.At(10, 0), true, true);
                        path.BezierTo(d.At(13, -10), b.At(lead - 5, rise), b.At(lead, -1), true, true);
                        path.BezierTo(b.At(lead + 4, -13), a.At(32, 1), a.At(30, -10), true, true);
                        path.BezierTo(a.At(24, -29), a.At(-20, -32), a.At(-29, -7), true, true);
                    }
                }
                outline.Freeze();
                return outline;
            }

            private void PaintLeg(Leg leg)
            {
                Point a = leg.Root, b = leg.Joint, d = leg.Ankle, f = leg.Pad;
                var shape = LegOutline(leg);
                var hair = leg.Near ? Mantle : Gradient(a.X, a.Y, a.X, f.Y,
                    Fur("#a65231"), Fur("#c87240"), Fur("#db8a4c"));
                var sock = leg.Near ? Gradient(d.X, d.Y, f.X, f.Y + 6,
                    Solid("#ffe5b4"), Solid("#fff2dd"), Solid("#ffebc9")) : Solid("#eabc8b");
                dc.DrawGeometry(hair, null, shape);
                dc.PushClip(shape);
                if (!End && leg.Near)
                {
                    Layer(a.X, a.Y);
                    Fill(leg.Front
                        ? "M-32 -11 Q-19 -6 -4 -13 Q-8 -7 -20 -6 L-16 -4 Q-23 0 -31 0Z M-34 5 Q-17 8 -7 2 Q-12 9 -26 11Z"
                        : "M-40 -15 Q-18 -14 -2 -1 Q-9 -3 -12 -3 Q-19 -7 -36 -6 Z M-40 1 Q-26 -3 -9 11 Q-23 7 -39 10Z",
                        Fur("#ce7038ac"));
                    Stroke(leg.Front ? "M-17 15 Q-9 13 -5 10 M-18 17 L-13 16" : "M-20 1 L-14 3 M-23 14 L-19 15",
                        Fur("#ffd187"), 1.8);
                    Pop();
                }
                var stripe = Fur(leg.Near ? "#c86a32ad" : "#a1523091");
                double tilt = -Math.Atan2(d.X - b.X, d.Y - b.Y);
                Layer(b.X, b.Y - 5, tilt * .48, End && !leg.Front ? .69 : 1, .82);
                Fill("M-29 -6 Q-9 4 9 2 Q-6 10 -24 4 Z M-26 5 Q-11 13 4 10 Q-6 16 -18 13Z M27 -4 Q15 2 7 3 Q16 6 23 3Z", stripe);
                Stroke("M-13 6 Q-6 9 -3 8", Fur("#ffce855e"), 1.8);
                Pop();
                Layer(f.X, f.Y, -Math.Atan2(f.X - d.X, f.Y - d.Y));
                Fill("M-36 -9 Q-11 -7 -8 -12 Q-3 -16 2 -12 Q7 -11 9 -15 L24 -7 L21 13 L-34 10Z", sock);
                Pop();
                Pop();
                dc.DrawGeometry(Paper, null, shape);

                Layer(f.X, f.Y, c * leg.Lift * (leg.Front ? .68 : .47) * (leg.Turn + .25), End ? .94 : 1.04);
                const string tip = "M-9 1 C-9 -4 -6 -7 -2 -7 C4 -7 11 -5 11 2 Q11 7 6 7 L-3 7 Q-9 7 -9 1Z";
                Fill(tip, sock);
                Stroke("M-9 1 Q-9 7 -3 7 L6 7 Q11 7 11 2", Solid("#b6734252"), .95);
                Clip(tip);
                Fill("M-10 -3 Q-7 6 10 5 L11 9 L-10 9Z", Solid("#9b4b2429"));
                Stroke("M7 6 Q7 3 6 2 M2 6 Q2 4 1 3", Solid("#ac603259"));
                Pop();
                Pop();
            }

            private static readonly Brush FloorShade = MakeFloorShade();

            private static Brush MakeFloorShade()
            {
                var shade = new RadialGradientBrush(Color.FromArgb(36, 164, 102, 57), Color.FromArgb(0, 164, 102, 57));
                shade.Freeze();
                return shade;
            }

            private void DrawOnPaws()
            {
                double squashX = .055 * StopSettle + .045 * PreSit + .03 * stride.Impact * WalkEase;
                double squashY = .075 * StopSettle + .055 * PreSit + .04 * stride.Impact * WalkEase;
                bool squash = squashX > .0001 || squashY > .0001;
                if (squash) ScaleAbout(origin.X, origin.Y, 1 + squashX, 1 - squashY);
                var legs = new[] { PositionLeg(false, 1), PositionLeg(false, -1), PositionLeg(true, 1), PositionLeg(true, -1) };
                Array.Sort(legs, (a, b) => a.Depth.CompareTo(b.Depth));
                Layer(origin.X, origin.Y, Math.Atan2(s * pitch, c), 1, Side ? .123 : .28);
                Oval(0, 0, 113, 113, FloorShade);
                Pop();
                foreach (var leg in legs)
                {
                    dc.PushOpacity(.18 - .14 * leg.Lift);
                    Oval(leg.Contact.X, leg.Contact.Y + .5, 12 - leg.Lift * 3, Side ? 2.45 : 3.5, Solid("#6b3a1a"));
                    Pop();
                }
                if (!Back) DrawTail();
                foreach (var leg in legs) if (!leg.Near) PaintLeg(leg);
                if (Back) Head();
                DrawBody();
                foreach (var leg in legs) if (leg.Near) PaintLeg(leg);
                if (!Back) Head();
                if (Back) DrawTail();
                if (squash) Pop();
            }
        }
    }
}
