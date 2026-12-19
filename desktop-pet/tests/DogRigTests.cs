using System;
using System.Windows;
using System.Windows.Controls.Primitives;
using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    // Test-only access to the actual projected joints used by the illustrator.
    internal sealed partial class Dog
    {
        private sealed partial class Pose
        {
            // The body and upper limb must actually overlap, and the shared
            // fill must stay opaque there (opposite winding would cut a hole).
            internal void CheckJoins()
            {
                var legs = Contours();
                var torso = Torso();
                var skin = CoatOutline(legs);
                foreach (var leg in legs)
                {
                    Point anchor = Towards(leg.Root, leg.Fore ? chest : rump, .25);
                    foreach (int side in new[] { -1, 0, 1 })
                    {
                        Point at = anchor + new Vector(side * 4, 0);
                        if (!torso.FillContains(at) || !leg.Outline.FillContains(at) || !skin.FillContains(at))
                            throw new Exception("Incomplete " + (leg.Fore ? "shoulder" : "hip")
                                + " at " + at + ", heading " + s + ", phase " + cycle + ", near " + leg.Near);
                    }
                }
            }

            internal Point[] Bones(bool fore, int flank)
            {
                var leg = PositionLeg(fore, flank);
                var points = new[] { leg.Root, leg.Joint, leg.Ankle, leg.Pad };
                if (mirror)
                    for (int i = 0; i < points.Length; i++) points[i].X = 320 - points[i].X;
                return points;
            }
        }

        internal void CheckJoins()
        {
            new Pose(this, null).CheckJoins();
        }

        internal Point[] Bones(bool fore, int flank)
        {
            return new Pose(this, null).Bones(fore, flank);
        }

        internal sealed class RigView : FrameworkElement
        {
            internal Dog Puppy;

            protected override void OnRender(DrawingContext dc)
            {
                Puppy.Measure(RenderSize);
                Puppy.Arrange(new Rect(RenderSize));
                dc.PushOpacity(.62);
                Puppy.OnRender(dc);
                dc.Pop();
                dc.PushTransform(new ScaleTransform(ActualWidth / 320, ActualHeight / 320));
                foreach (int flank in new[] { 1, -1 })
                {
                    var color = flank > 0 ? Brushes.IndianRed : Brushes.Teal;
                    var pen = new Pen(color, 3.2);
                    var hind = Puppy.Bones(false, flank);
                    var fore = Puppy.Bones(true, flank);
                    dc.DrawLine(pen, hind[0], fore[0]);
                    foreach (var chain in new[] { hind, fore })
                    {
                        for (int i = 1; i < chain.Length; i++) dc.DrawLine(pen, chain[i-1], chain[i]);
                        foreach (var joint in chain) dc.DrawEllipse(Brushes.OldLace, pen, joint, 4.4, 4.4);
                    }
                }
                dc.Pop();
            }
        }
    }

    internal static class DogRigTests
    {
        private static void Equal(double a, double b, string name)
        {
            if (double.IsNaN(a) || Math.Abs(a - b) > 1e-7) throw new Exception(name + ": " + a + " != " + b);
        }

        public static void Run()
        {
            foreach (bool trot in new[] { false, true })
            foreach (bool fore in new[] { false, true })
            foreach (bool left in new[] { false, true })
            {
                var previous = new DogRig.Step();
                for (int i = 0; i <= 1440; ++i)
                {
                    double t = i / 480.0;
                    var step = DogRig.Foot(fore, left, trot, t, t, 3 - t);
                    var leg = DogRig.Solve(fore, step, (fore ? 105 : 112) + 6 * Math.Sin(t * Math.PI * 4), 0);
                    Equal((leg.Root - leg.Joint).Length, fore ? 40 : 45, "Upper bone");
                    Equal((leg.Joint - leg.Ankle).Length, fore ? 44 : 46, "Lower bone");
                    Equal((leg.Pad - leg.Ankle).Length, fore ? 20 : 34, "Pastern");
                    if (i == 0 || i == 1440) Equal(step.Lift, 0, "Airborne at start or stop");
                    if (i > 0)
                    {
                        if (step.Planted && previous.Planted)
                            Equal(step.Offset - previous.Offset, -Stride.Length / 480, "Sliding paw");
                        if (Math.Abs(step.Offset - previous.Offset) > 1.5 || Math.Abs(step.Lift - previous.Lift) > 1.5)
                            throw new Exception("Discontinuous paw motion");
                    }
                    previous = step;
                }
            }

            // Test in screen space, including animation, foreshortening and
            // mirroring. The projection in the window must match the drawing.
            foreach (bool trot in new[] { false, true })
            foreach (bool right in new[] { false, true })
            foreach (Heading view in Enum.GetValues(typeof(Heading)))
            {
                var dog = new Dog { Walking = true, View = view, Right = right, Brisk = trot };
                for (int i = 0; i < 32; ++i)
                {
                    dog.Cycles = i / 32.0;
                    dog.CheckJoins();
                }
                bool end = view == Heading.Back || view == Heading.Front;
                double x = end ? 0 : (right ? 1 : -1) * (view == Heading.Side ? 1 : Math.Sqrt(.5));
                double y = view == Heading.Side ? 0 : (view == Heading.Back || view == Heading.Away ? -1 : 1)
                    * (end ? .49 : Math.Sqrt(.5) * .56);
                foreach (int flank in new[] { 1, -1 })
                foreach (bool fore in new[] { false, true })
                {
                    bool grounded = false;
                    Point previous = new Point();
                    for (int i = 0; i <= 96; i++)
                    {
                        dog.Cycles = i / 96.0;
                        bool left = !right && !end ? flank < 0 : flank > 0;
                        var step = DogRig.Foot(fore, left, trot, dog.Cycles);
                        var pad = dog.Bones(fore, flank)[3] + new Vector(x, y) * (Stride.Length * dog.Cycles);
                        if (step.Planted && grounded) Equal((pad - previous).Length, 0, "Projected slide");
                        grounded = step.Planted;
                        previous = pad;
                    }
                }
            }
        }
    }

    internal static partial class Tests
    {
        private static void RenderTransitions()
        {
            var gallery = new UniformGrid { Columns = 8, Background = Brushes.OldLace };
            for (int row = 0; row < 4; ++row)
            for (int i = 0; i < 8; ++i)
            {
                var dog = new Dog { View = Heading.Away, Right = false, Rest = 3, Time = 2 };
                dog.Animate(.02);
                dog.Walking = true;
                dog.Rest = 0;
                dog.CyclesLeft = 1;
                dog.RoutePhase = 0;
                dog.TurnProgress = row == 0 ? i / 7.0 : 1;
                dog.Animate(.38 * dog.TurnProgress);
                if (row > 0)
                {
                    dog.Cycles = dog.RoutePhase = 1;
                    dog.CyclesLeft = 0;
                    dog.Animate(1.44);
                    dog.Walking = false;
                    dog.Rest = row == 1 ? i * .05 : 1.48;
                    dog.Animate(dog.Rest);
                    if (row >= 2)
                    {
                        for (int tick = 0; tick < i * 6; tick++)
                        {
                            dog.Rest += 1.0 / 60;
                            dog.Animate(1.0 / 60);
                        }
                    }
                    if (row == 3)
                    {
                        dog.Rest = 3;
                        dog.Animate(1);
                        dog.Sleeping = true;
                        dog.Animate(i * .07);
                    }
                }
                gallery.Children.Add(dog);
            }
            Render(gallery, "dog-transitions", 1440, 720);
        }

        private static void RenderRig()
        {
            var gallery = new UniformGrid { Columns = 4, Background = Brushes.OldLace };
            foreach (bool brisk in new[] { false, true })
            for (int i = 0; i < 4; ++i)
            {
                var dog = new Dog { Walking = true, Brisk = brisk, View = Heading.Side, Cycles = .25 * i };
                gallery.Children.Add(new Dog.RigView { Puppy = dog });
            }
            Render(gallery, "dog-rig", 1120, 560);
            RenderTransitions();
        }
    }
}
