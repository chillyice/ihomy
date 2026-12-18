using System;
using System.Windows;

namespace Ihomy.DesktopPet
{
    internal static class RoamingTests
    {
        public static void Run()
        {
            StrideContacts();
            PlaceAndPause();
            NarrowWorkAreas();
            WalkDirections();
            WalkAndRest();
        }

        private static void StrideContacts()
        {
            var still = new Stride(-1);
            Check(still.Foot(true, true) == 81 && still.Foot(false, false) == -72
                && !still.Swings(true, true) && still.Lift == 0, "Rest pose");
            Check(Math.Abs(Stride.CyclesPerSecond(50, 120) * 1.44 - 1) < 1e-10
                && Stride.CyclesPerSecond(100, 80) <= 2.1, "Reference tempo and upper limit");

            for (int beat = 0; beat < 8; ++beat)
            {
                double start = beat * .5;
                bool left = beat % 2 == 0;
                var middle = new Stride(start + 13.0 / 64);
                Check(middle.Swings(true, left) && middle.Swings(false, !left)
                    && !middle.Swings(true, !left) && !middle.Swings(false, left), "Diagonal paw pair");
                Check(middle.Lift == 1 && middle.Turn == 0, "Mid-swing pose");
                var land = new Stride(start + 13.0 / 32);
                var hind = new Stride(start + 1.5 + 13.0 / 32);
                Check(land.Lift == 0 && land.Travel == 51 * (beat + 1), "All feet land before switching pairs");
                var impact = new Stride(13.0 / 32 + beat * .5);
                Check(Math.Abs(impact.Impact - 1) < 1e-9, "Landing impact peaks on the hold");
                Check(new Stride(.25 + beat * .5).Impact == 0, "No impact in mid-swing");
                Check(land.Foot(true, left) + land.Travel == hind.Foot(false, left) + hind.Travel,
                    "Hind paw lands in the same-side foreprint three beats later");
                for (int frame = 0; frame < 32; ++frame)
                {
                    var gait = new Stride(start + frame / 64.0);
                    Check(Math.Abs(gait.Foot(true, !left) + gait.Travel - (106.5 + beat * 51)) < 1e-8
                        && Math.Abs(gait.Foot(false, left) + gait.Travel - (-46.5 + beat * 51)) < 1e-8,
                        "Supporting paws stay planted through swing and hold");
                }
            }
        }

        private static void PlaceAndPause()
        {
            var pet = new Roaming(new Random(5));
            var area = new Rect(-1200, -180, 1100, 800);
            pet.Place(new Point(-1300, 900), area);
            Check(pet.Position == area.BottomLeft && pet.Distance == 0, "Place outside work area");
            pet.Tick(1, area, true, 50);
            Check(!pet.Walking && pet.RestTime == 1, "Rest after placement");
            pet.Tick(0.6, area, true, 50);
            Check(pet.Walking && pet.Distance > 0 && pet.Distance < 5, "Start gently");

            Point here = pet.Position;
            double distance = pet.Distance;
            double cycles = pet.Cycles;
            pet.Tick(1, area, false, 50);
            pet.Tick(10, area, false, 50);
            Check(!pet.Walking && pet.RestTime == 11 && pet.Position == here
                && pet.Cycles == cycles && pet.Distance == distance, "Stationary idle freezes gait");
            pet.Tick(0.05, area, true, 50);
            Check(pet.Walking && pet.Distance > distance, "Resume roaming");

            here = pet.Position;
            pet.Tick(.05, area, true, 50, 180);
            Check(!pet.Walking && pet.Position == here, "Size change cancels the old projection");
            pet.Tick(1.6, area, true, 50, 180);
            Check(pet.Walking, "Resume at the new scale");
            distance = pet.Distance;
            var anotherScreen = new Rect(0, 0, 750, 400);
            pet.Tick(0.1, anotherScreen, true, 50, 180);
            Check(!pet.Walking && anotherScreen.Contains(pet.Position), "Work area changed");
            pet.Place(anotherScreen.BottomRight, anotherScreen);
            Check(pet.Distance == distance && pet.RestTime == 0, "Dragging does not count as walking");
        }

        private static void NarrowWorkAreas()
        {
            var pet = new Roaming(new Random(8));
            var point = new Rect(5, 6, 0, 0);
            pet.Place(new Point(), point);
            pet.Tick(30, point, true, 100);
            Check(!pet.Walking && pet.Position == point.Location && pet.RestTime == 30, "No room");
            var line = new Rect(5, 6, 0, 80);
            pet.Tick(0.2, line, true, 100);
            Check(pet.Position.X == 5 && pet.Position.Y > 6 && pet.View == Heading.Front, "Walk down");
            pet.Place(line.BottomLeft, line);
            pet.Tick(1.6, line, true, 50);
            Check(pet.Position.X == 5 && pet.Position.Y < line.Bottom && pet.View == Heading.Back, "Walk up");
            line = new Rect(-25, 6, 40, 0);
            pet.Place(line.TopRight, line);
            pet.Tick(1.6, line, true, 20);
            Check(pet.Position.Y == 6 && pet.Position.X < line.Right && !pet.FacingRight
                && pet.View == Heading.Side, "Horizontal walk");
            var tiny = new Rect(-4, 0, 3, 0);
            pet.Place(tiny.TopLeft, tiny);
            pet.Tick(1.9, tiny, true, 100, 200);
            Check(pet.Position == tiny.TopRight && !pet.Walking, "Stop at the edge when a beat cannot fit");
            var fractional = new Rect(0, .1, 0, .2);
            pet.Place(fractional.TopLeft, fractional);
            pet.Tick(1.9, fractional, true, 100, 200);
            pet.Tick(1, fractional, true, 100, 200);
            Check(pet.Position == fractional.BottomLeft && !pet.Walking && pet.RestTime >= 1,
                "Fractional screen bounds do not restart the idle clock");
        }

        private static void WalkDirections()
        {
            var random = new Random(29);
            var area = new Rect(-500, -300, 1000, 600);
            var seen = new System.Collections.Generic.HashSet<Vector>();
            for (int i = 0; i < 120; i++)
            {
                var pet = new Roaming(random);
                double size = i % 3 == 0 ? 80 : i % 3 == 1 ? 120 : 200;
                pet.Place(new Point(0, 0), area);
                pet.Tick(1.6, area, true, 50, size);
                Heading view = pet.View;
                double sign = pet.FacingRight ? 1 : -1;
                Vector axis = view == Heading.Side ? new Vector(sign, 0)
                    : view == Heading.Back ? new Vector(0, -.49)
                    : view == Heading.Front ? new Vector(0, .49)
                    : new Vector(sign, view == Heading.Away ? -.56 : .56) * Math.Sqrt(.5);
                seen.Add(axis);
                Vector scale = axis * (size / 320);
                Point planted = pet.Position + scale * new Stride(pet.Cycles).Foot(true, false);
                pet.Tick(.18, area, true, 50, size);
                Check(pet.Walking && pet.View == view, "Keep the view for the whole walk");
                Point later = pet.Position + scale * new Stride(pet.Cycles).Foot(true, false);
                Check((later - planted).Length < 1e-8, "No screen-space slip for any heading or size");
            }
            Check(seen.Count == 8, "All eight directions occur in open space");
        }

        private static void WalkAndRest()
        {
            var pet = new Roaming(new Random(11));
            var area = new Rect(-850, -200, 820, 600);
            pet.Place(area.TopRight, area);
            const double dt = 1.0 / 30;
            int stops = 0;
            bool napped = false;
            double distance = 0;
            for (int i = 0; i < 30 * 120; i++)
            {
                Point from = pet.Position;
                bool walking = pet.Walking;
                pet.Tick(dt, area, true, 70);
                double step = (pet.Position - from).Length;
                distance += step;
                Check(area.Contains(pet.Position), "Stay in bounds");
                Check(step <= 70 * dt + 1e-8, "Maximum speed");
                Check(Math.Abs(distance - pet.Distance) < 1e-8, "Stride distance");
                if (walking && !pet.Walking)
                {
                    ++stops;
                    Check(pet.Cycles * 2 == Math.Floor(pet.Cycles * 2), "Finish on a complete beat");
                }
                if (pet.Walking) Check(pet.RestTime == 0, "Reset idle clock");
                if (pet.RestTime >= 10) napped = true;
            }
            Check(stops >= 4 && napped, "Alternate walks with rests and naps");
        }

        private static void Check(bool condition, string message)
        {
            if (!condition) throw new InvalidOperationException("Roaming: " + message);
        }
    }
}
