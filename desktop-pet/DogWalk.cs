using System;
using System.Windows;
using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Dog
    {
        private sealed partial class Pose
        {
            private struct Limb
            {
                public bool Fore, Near;
                public Point Root, Joint, Ankle, Pad, Ground;
                public double Roll, Lift, ShowPad;
                public Geometry Outline;
            }

            private Limb PositionLeg(bool fore, int flank)
            {
                bool near = c < .42 ? fore == (s > 0) : flank < 0;
                bool left = mirror ? flank < 0 : flank > 0;
                // The diagonal pairs shuffle in turn while changing heading.
                double gather = turnAmount < 1 ? Ease((turnAmount - (fore == left ? 0 : .42)) / .58) : move;
                var step = DogRig.Foot(fore, left, brisk, cycle, travelled, remaining)
                    .Blend(gather, flank * (fore ? -8 : 9) * c);
                double shift = turnAmount < 1 ? gather : Ease((move - (fore == left ? 0 : .45)) / .55);
                step.Lift += 8 * Math.Sin(Math.PI * shift);
                double height = fore ? shoulders : hips;
                var leg = DogRig.Solve(fore, step, height, 0);
                double lane = flank * (fore ? 19 : 21);
                double root = lane + (fore ? sway : -sway);
                var limb = new Limb {
                    Fore = fore, Near = near, Roll = c * step.Roll, Lift = step.Lift,
                    Root = Project(leg.Root.X, root, leg.Root.Y),
                    Joint = Project(leg.Joint.X, lane, leg.Joint.Y),
                    Ankle = Project(leg.Ankle.X, lane, leg.Ankle.Y),
                    Pad = Project(leg.Pad.X, lane, leg.Pad.Y),
                    Ground = Project(leg.Pad.X, lane, 0)
                };
                RestLeg(ref limb, flank);
                return limb;
            }

            private static Vector Unit(Vector direction)
            {
                return direction.Length < .001 ? new Vector(0, 1) : direction / direction.Length;
            }

            private static Vector Across(Vector v) { return new Vector(-v.Y, v.X); }

            // The painted contours are anchored to the rig. The elbow
            // and stifle sit inside the fur, so the outside of a bent leg
            // follows only part of their excursion. Paws stay on the rig.
            private struct Guide
            {
                private readonly Point center;
                private readonly double width;
                internal Guide(Point center, double width) { this.center = center; this.width = width; }
                internal Point At(double x, double y) { return center + new Vector(x * width, y); }
            }

            // The same eight cubic spans describe a standing and a folded
            // leg. Keep their correspondence when lowering the chest or
            // raising a paw, including when a transition is interrupted.
            private sealed class Outline
            {
                private readonly Point[] points = new Point[25];
                private int count;
                internal void Start(Point a) { points[count++] = a; }
                internal void Curve(Point a, Point b, Point d)
                {
                    points[count++] = a;
                    points[count++] = b;
                    points[count++] = d;
                }

                internal Geometry Finish(Outline folded, double amount)
                {
                    if (folded != null)
                        for (int i = 0; i < count; ++i)
                            points[i] = Towards(points[i], folded.points[i], amount);
                    var shape = new StreamGeometry { FillRule = FillRule.Nonzero };
                    using (var p = shape.Open())
                    {
                        p.BeginFigure(points[0], true, true);
                        for (int i = 1; i < count; i += 3)
                            p.BezierTo(points[i], points[i+1], points[i+2], true, true);
                    }
                    shape.Freeze();
                    return shape;
                }
            }

            private Geometry Silhouette(Limb leg)
            {
                double fold = Math.Max(leg.ShowPad, Math.Max(sleep, leg.Fore ? stretch : sitting));
                var p = new Outline();
                if (fold >= 1) FoldedLeg(leg, p);
                else StandingLeg(leg, p);
                if (fold <= 0 || fold >= 1) return p.Finish(null, 0);
                var other = new Outline();
                FoldedLeg(leg, other);
                return p.Finish(other, Ease(fold));
            }

            private void StandingLeg(Limb leg, Outline p)
            {
                double width = (.73 + .27 * c) * (leg.Near ? 1 : .83);
                double lower = .93 + .07 * c;
                double profile = c * (1 - sitting);
                Point joint = Towards(leg.Root, leg.Pad, .44) + new Vector((leg.Fore ? -9 : 10) * profile, 0);
                joint = Towards(joint, leg.Joint, .39);
                var a = new Guide(leg.Root, width);
                var b = new Guide(joint, width);
                var d = new Guide(leg.Ankle, lower);
                var f = new Guide(leg.Pad, lower);
                if (leg.Fore)
                {
                    // Round breast flowing into a straighter leading edge,
                    // a soft elbow behind it and a narrow, flexible wrist.
                    double lead = (leg.Pad.X - joint.X) * .14;
                    p.Start(a.At(24, -4));
                    p.Curve(a.At(27, 11), b.At(15, -13), b.At(14, 0));
                    p.Curve(b.At(12, 14), d.At(8.7 - lead, -11), d.At(8.7, 0));
                    p.Curve(d.At(9 + lead, 7), f.At(10, -5), f.At(10, 0));
                    p.Curve(f.At(9, 8), f.At(-9, 8), f.At(-10, 0));
                    p.Curve(f.At(-11, -6), d.At(-9 + lead, 7), d.At(-9, 0));
                    p.Curve(d.At(-9 - lead, -10), b.At(-13, 16), b.At(-15, 0));
                    p.Curve(b.At(-17, -15), a.At(-25, 16), a.At(-26, -4));
                    p.Curve(a.At(-25, -31), a.At(20, -35), a.At(24, -4));
                }
                else
                {
                    // Broad haunch, forward knee and swept-back hock.
                    double thigh = 22 + 7 * profile;
                    double reach = 16 + 6 * profile;
                    p.Start(a.At(thigh, -11));
                    p.Curve(a.At(thigh + 2, 8), b.At(reach + 3, -17), b.At(reach, -3));
                    p.Curve(b.At(reach - 2, 10), d.At(9, -11), d.At(9, 0));
                    p.Curve(d.At(9, 10), f.At(9, -9), f.At(10, 0));
                    p.Curve(f.At(10, 8), f.At(-10, 8), f.At(-10, 0));
                    p.Curve(f.At(-11, -8), d.At(-10, 9), d.At(-10, 0));
                    p.Curve(d.At(-10, -10), b.At(-reach - 2, 8), b.At(-reach - 3, -5));
                    p.Curve(b.At(-reach - 4, -18), a.At(-thigh - 7, 9), a.At(-thigh, -9));
                    p.Curve(a.At(-thigh + 6, -33), a.At(thigh - 5, -34), a.At(thigh, -11));
                }
            }

            // In a crouch the wrist may be higher than the elbow. Orient
            // these curves along the folded bones rather than the floor.
            private static void FoldedLeg(Limb leg, Outline p)
            {
                Point a = leg.Root, b = leg.Joint, d = leg.Ankle, f = leg.Pad;
                var u = Unit(b - a);
                var v = Unit(d - b);
                var w = Unit(f - d);
                var elbow = Unit(u + v);
                var wrist = Unit(v + w);
                double mass = leg.Fore ? 17 : 24;
                Vector shoulder = Across(u) * mass;
                Vector knee = Across(elbow) * (leg.Fore ? 13 : 17);
                Vector ankle = Across(wrist) * 9;
                Vector paw = Across(w) * 9;
                double upper = (b - a).Length * .39;
                double lower = (d - b).Length * .4;
                double pastern = (f - d).Length * .4;
                p.Start(a - shoulder);
                p.Curve(a - shoulder + u * upper, b - knee - elbow * upper, b - knee);
                p.Curve(b - knee + elbow * lower, d - ankle - wrist * lower, d - ankle);
                p.Curve(d - ankle + wrist * pastern, f - paw - w * pastern, f - paw);
                p.Curve(f - paw + w * 8, f + paw + w * 8, f + paw);
                p.Curve(f + paw - w * pastern, d + ankle + wrist * pastern, d + ankle);
                p.Curve(d + ankle - wrist * lower, b + knee + elbow * lower, b + knee);
                p.Curve(b + knee - elbow * upper, a + shoulder + u * upper, a + shoulder);
                p.Curve(a + shoulder - u * mass, a - shoulder - u * mass, a - shoulder);
            }

            private void PaintLeg(Limb leg)
            {
                Point a = leg.Root, d = leg.Ankle, f = leg.Pad;
                if (!leg.Near)
                {
                    var shade = Gradient(a.X, a.Y, f.X, f.Y, Fur("#a95129"), Fur("#ca6c2d"), Fur("#dc843e"));
                    dc.DrawGeometry(shade, null, leg.Outline);
                    dc.DrawGeometry(Paper, null, leg.Outline);
                }
                else if (leg.ShowPad >= .1)
                {
                    var arm = Gradient(a.X, a.Y, f.X, f.Y, Fur("#f6ac5400"), Fur("#f4a54d"), Fur("#e99040"));
                    dc.DrawGeometry(arm, null, leg.Outline);
                }
                var sock = leg.Near ? Solid("#fff0cf") : Solid("#ecc18c");
                dc.PushClip(leg.Outline);
                Layer(f.X, f.Y, -Math.Atan2(f.X - d.X, f.Y - d.Y));
                Fill("M-23 -22 Q-9 -16 -4 -21 L-4 -18 Q9 -21 19 -15 V15 H-23Z", sock);
                Pop();
                Pop();
                Layer(f.X, f.Y, leg.Roll, .88 + .07 * c, .96);
                const string paw = "M-12 0 C-12 -7 -8 -10 -2 -10 C8 -10 15 -7 15 2 Q15 9 8 9 L-5 9 Q-13 9 -12 0Z";
                Fill(paw, sock);
                Fill("M-12 1 Q-9 10 15 3 Q15 9 8 9 L-5 9 Q-11 9 -12 1Z", Solid("#c6753f42"));
                Stroke("M3 8 Q3 5 2 3 M9 7 Q9 4 8 3", Solid("#ac603261"), 1.2);
                if (leg.ShowPad > .01) ShowPaw(leg.ShowPad);
                Pop();
            }

            private Limb[] Contours()
            {
                var legs = new[] { PositionLeg(false, 1), PositionLeg(true, 1),
                    PositionLeg(false, -1), PositionLeg(true, -1) };
                for (int i = 0; i < legs.Length; ++i) legs[i].Outline = Silhouette(legs[i]);
                return legs;
            }

            internal void Draw()
            {
                if (mirror) Layer(320, 0, 0, -1, 1);
                var legs = Contours();
                Layer(center, floor, Math.Atan2(s * pitch, c), 1, 1);
                Oval(0, 0, 122 - 39 * (1 - c) - 25 * sitting, 17 + 27 * (1 - c) + 10 * sleep, FloorShade);
                Pop();
                foreach (var leg in legs)
                {
                    if (leg.Lift > 17) continue;
                    dc.PushOpacity(.19 * (1 - leg.Lift / 18));
                    Oval(leg.Ground.X, leg.Ground.Y, 14, 3.2, Solid("#67381b"));
                    Pop();
                }
                bool away = s < -.35;
                if (!away && sleep < .5) DrawTail();
                foreach (var leg in legs) if (!leg.Near) PaintLeg(leg);
                DrawBody(legs);
                DrawCollar();
                foreach (var leg in legs) if (leg.Near && leg.ShowPad < .1) PaintLeg(leg);
                if (sitting > .01) Haunches();
                DrawHead();
                if (away || sleep >= .5) DrawTail();
                foreach (var leg in legs) if (leg.Near && leg.ShowPad >= .1) PaintLeg(leg);
                if (sleep > .6) SleepMarks();
                if (mirror) Pop();
            }
        }
    }
}
