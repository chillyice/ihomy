using System;
using System.Windows;

namespace Ihomy.DesktopPet
{
    internal static class RoamingTests
    {
        public static void Run()
        {
            PlaceAndPause();
            NarrowWorkAreas();
            WalkDirections();
            WalkAndRest();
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
            Check(pet.Walking && pet.FacingRight && pet.Distance > 0 && pet.Distance < 5, "Start gently");

            Point here = pet.Position;
            double distance = pet.Distance;
            pet.Tick(1, area, false, 50);
            pet.Tick(10, area, false, 50);
            Check(!pet.Walking && pet.RestTime == 11 && pet.Position == here, "Stationary idle");
            pet.Tick(0.05, area, true, 50);
            Check(pet.Walking && pet.Distance > distance, "Resume roaming");

            distance = pet.Distance;
            var anotherScreen = new Rect(0, 0, 750, 400);
            pet.Tick(0.1, anotherScreen, true, 50);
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
            Check(pet.Position.X == 5 && pet.Position.Y > 6 && pet.View == Heading.Toward, "Walk down");
            pet.Place(line.BottomLeft, line);
            pet.Tick(1.6, line, true, 50);
            Check(pet.Position.X == 5 && pet.Position.Y < line.Bottom && pet.View == Heading.Away, "Walk up");
            line = new Rect(-25, 6, 40, 0);
            pet.Place(line.TopRight, line);
            pet.Tick(1.6, line, true, 20);
            Check(pet.Position.Y == 6 && pet.Position.X < line.Right && !pet.FacingRight
                && pet.View == Heading.Side, "Horizontal walk");
        }

        private static void WalkDirections()
        {
            var pet = new Roaming(new Random(29));
            var area = new Rect(-500, -300, 1000, 600);
            int horizontal = 0, shallow = 0, away = 0, toward = 0;
            for (int i = 0; i < 120; i++)
            {
                pet.Place(new Point(0, 0), area);
                pet.Tick(1.6, area, true, 50);
                Heading view = pet.View;
                pet.Tick(0.5, area, true, 50);
                Check(pet.Walking && pet.View == view, "Keep the view for the whole walk");
                double dx = pet.Position.X, dy = pet.Position.Y;
                Check(pet.FacingRight == (dx > 0), "Mirror both side and diagonal poses");
                if (Math.Abs(dy) <= Math.Abs(dx) * Math.Tan(12 * Math.PI / 180))
                {
                    if (dy == 0) ++horizontal;
                    else ++shallow;
                    Check(view == Heading.Side, "Horizontal and shallow walks use the side view");
                }
                else
                {
                    if (dy < 0) ++away;
                    else ++toward;
                    Check(view == (dy < 0 ? Heading.Away : Heading.Toward), "Diagonal view");
                }
            }
            Check(horizontal > 10 && shallow > 0 && away > 0 && toward > 0, "Varied walks in open space");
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
                if (walking && !pet.Walking) ++stops;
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
