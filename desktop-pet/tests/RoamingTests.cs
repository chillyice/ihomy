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
            DogMotion();
        }

        private static void StrideContacts()
        {
            var still = new Stride(-1);
            Check(still.Foot(true, true) == 81 && still.Foot(false, false) == -72
                && !still.Swings(true, true) && still.Lift(true, true) == 0
                && still.BodyBob == 0 && still.HeadBob == 0 && still.Impact == 0, "Rest pose");
            Check(Math.Abs(Stride.CyclesPerSecond(50, 120) * 1.44 - 1) < 1e-10
                && Stride.CyclesPerSecond(100, 80) <= 2.1, "Reference tempo and upper limit");
            Check(MocapGait.PhaseLH < MocapGait.PhaseLF && MocapGait.PhaseLF < MocapGait.PhaseRH
                && MocapGait.PhaseRH < MocapGait.PhaseRF && MocapGait.Duty > .5 && MocapGait.Duty < .7,
                "Mocap four-beat footfall order");
            Check(Math.Abs(new Stride(3).Travel - 3 * Stride.Length) < 1e-9, "Linear body travel");

            var legs = new[] { new[] { true, true }, new[] { true, false }, new[] { false, true }, new[] { false, false } };
            double range = MocapGait.Duty * Stride.Length;
            double minBody = 0, maxBody = 0, minHead = 0, maxHead = 0;
            for (int cycle = 0; cycle < 8; ++cycle)
            {
                foreach (bool[] leg in legs)
                {
                    bool front = leg[0], left = leg[1];
                    double axis = front ? 81 : -72;
                    double phase = cycle + MocapGait.Phase(front, left);
                    Check(!new Stride(phase + MocapGait.Duty * .5).Swings(front, left)
                        && new Stride(phase + MocapGait.Duty * .5).Lift(front, left) == 0, "Stance pose");
                    var middle = new Stride(phase + MocapGait.Duty + (1 - MocapGait.Duty) * .5);
                    Check(middle.Swings(front, left) && Math.Abs(middle.Turn(front, left)) < 1e-9
                        && middle.Lift(front, left) > .5, "Mid-swing pose");
                    var start = new Stride(phase + MocapGait.Duty + 1e-9);
                    var end = new Stride(phase + 1 - 1e-6);
                    Check(start.Swings(front, left) && start.Lift(front, left) < 1e-6
                        && Math.Abs(start.Foot(front, left) - (axis - range / 2)) < 1e-5
                        && Math.Abs(end.Foot(front, left) - (axis + range / 2)) < 1e-3
                        && end.Lift(front, left) < 1e-4, "Swing lifts off and lands smoothly");
                }
                for (int frame = 0; frame < 64; ++frame)
                {
                    double clock = cycle + frame / 64.0;
                    var gait = new Stride(clock);
                    minBody = Math.Min(minBody, gait.BodyBob);
                    maxBody = Math.Max(maxBody, gait.BodyBob);
                    minHead = Math.Min(minHead, gait.HeadBob);
                    maxHead = Math.Max(maxHead, gait.HeadBob);
                    Check(gait.Impact >= 0 && gait.Impact <= 1, "Compression stays bounded");
                    foreach (bool[] leg in legs)
                        if (!gait.Swings(leg[0], leg[1]))
                        {
                            double phase = MocapGait.Phase(leg[0], leg[1]);
                            double planted = gait.Foot(leg[0], leg[1]) + gait.Travel;
                            double axis = leg[0] ? 81 : -72;
                            double footprint = axis + range / 2
                                + Stride.Length * (phase + Math.Floor(clock - phase));
                            Check(Math.Abs(planted - footprint) < 1e-8,
                                "Supporting paws stay planted through stance");
                        }
                }
            }
            Check(maxBody - minBody > .5 && maxHead - minHead > 1, "Mocap body bob and head nod");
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
            Check(pet.Position == tiny.TopRight && !pet.Walking, "Stop at the edge when a cycle cannot fit");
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
                Point beforePosition = pet.Position;
                double beforeCycles = pet.Cycles;
                var beforeStride = new Stride(beforeCycles);
                pet.Tick(.18, area, true, 50, size);
                Check(pet.Walking && pet.View == view, "Keep the view for the whole walk");
                var afterStride = new Stride(pet.Cycles);
                bool checkedPaw = false;
                foreach (bool front in new[] { false, true })
                    foreach (bool left in new[] { false, true })
                    {
                        double phase = MocapGait.Phase(front, left);
                        if (beforeStride.Swings(front, left) || afterStride.Swings(front, left)
                            || Math.Floor(beforeCycles - phase) != Math.Floor(pet.Cycles - phase)) continue;
                        Point planted = beforePosition + scale * beforeStride.Foot(front, left);
                        Point later = pet.Position + scale * afterStride.Foot(front, left);
                        Check((later - planted).Length < 1e-8, "No screen-space slip for any heading or size");
                        checkedPaw = true;
                    }
                Check(checkedPaw, "A supporting paw covers the whole step");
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
                    Check(pet.Cycles == Math.Floor(pet.Cycles), "Finish on a complete cycle");
                }
                if (pet.Walking) Check(pet.RestTime == 0, "Reset idle clock");
                if (pet.RestTime >= 10) napped = true;
            }
            Check(stops >= 4 && napped, "Alternate walks with rests and naps");
        }

        private static void DogMotion()
        {
            Check(Math.Abs(Stride.DogCyclesPerSecond(50, 120, false) * 1.44 - 1) < 1e-10
                && Math.Abs(Stride.DogCyclesPerSecond(50, 120, true) * .88 - 1) < 1e-10
                && Stride.DogCyclesPerSecond(100, 80, true) <= 2.1, "Dog walk and trot tempos");
            var random = new Random(73);
            var area = new Rect(-500, -300, 1000, 600);
            bool walked = false, trotted = false;
            for (int i = 0; i < 50; i++)
            {
                var dog = new Roaming(random);
                dog.Place(new Point(), area);
                dog.Tick(1.69, area, true, 50, dog: true);
                Check(dog.Walking && dog.Position == new Point() && dog.RoutePhase == 0
                    && Math.Abs(dog.TurnProgress - .5) < 1e-9, "Dog turns in place");
                double length = dog.CyclesLeft;
                double period = dog.Brisk ? .88 : 1.44;
                walked |= !dog.Brisk;
                trotted |= dog.Brisk;
                dog.Tick(.19 + .125 * period, area, true, 50, dog: true);
                Check(dog.TurnProgress == 1 && dog.RoutePhase > 0 && dog.RoutePhase < .0625, "Ease into first step");
                double first = dog.RoutePhase;
                double scale = dog.Distance / first;
                dog.Tick(.25 * period, area, true, 50, dog: true);
                Check(Math.Abs(dog.RoutePhase - .25) < 1e-9, "Dog reaches cruise speed");
                dog.Tick(.1 * period, area, true, 50, dog: true);
                Check(Math.Abs(dog.RoutePhase - .35) < 1e-9
                    && Math.Abs(dog.Distance - scale * dog.RoutePhase) < 1e-8, "Dog stride follows displacement");
                dog.Tick((length - .35 - .25) * period, area, true, 50, dog: true);
                Check(Math.Abs(dog.CyclesLeft - .25) < 1e-9, "Dog before braking");
                dog.Tick(.25 * period, area, true, 50, dog: true);
                Check(Math.Abs(dog.CyclesLeft - first) < 1e-9
                    && Math.Abs(dog.Distance - scale * dog.RoutePhase) < 1e-8, "Dog brakes without sliding");
                dog.Tick(.125 * period + .1, area, true, 50, dog: true);
                Check(!dog.Walking && Math.Abs(dog.RestTime - .1) < 1e-9
                    && Math.Abs(dog.Distance - scale * length) < 1e-8
                    && double.IsPositiveInfinity(dog.RoutePhase) && double.IsPositiveInfinity(dog.CyclesLeft),
                    "Dog completes the route and carries over excess time");
            }
            Check(walked && trotted, "Dog uses both speeds");
        }

        private static void Check(bool condition, string message)
        {
            if (!condition) throw new InvalidOperationException("Roaming: " + message);
        }
    }
}
