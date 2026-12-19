using System;
using System.Windows;

namespace Ihomy.DesktopPet
{
    // Work in the dog's sagittal plane, in drawing units. X goes towards
    // the nose and Y is height above the ground. Project only after solving.
    internal static class DogRig
    {
        internal struct Step
        {
            public double Offset, Lift, Roll;
            public bool Planted;

            internal Step Blend(double amount, double rest)
            {
                return new Step { Offset = rest + (Offset - rest) * amount,
                    Lift = Lift * amount, Roll = Roll * amount, Planted = Planted || amount == 0 };
            }
        }

        internal struct Leg
        {
            public Point Root, Joint, Ankle, Pad;
        }

        internal static double Ease(double t)
        {
            return t <= 0 ? 0 : t >= 1 ? 1 : t * t * (3 - 2 * t);
        }

        // Walking retains the captured order of the four contacts. In a trot
        // opposite paws move as a pair. Boundaries of a route can cut a swing
        // short, so fit it between the actual first and last ground contacts.
        internal static Step Foot(bool front, bool left, bool trot, double cycles,
            double travelled = double.PositiveInfinity, double remaining = double.PositiveInfinity)
        {
            double mid = trot ? (front == left ? .25 : .75) : .16 + MocapGait.Phase(front, left);
            double local = cycles - mid + .5;
            local -= Math.Floor(local);
            double stance = trot ? .49 : .60;
            double start = Math.Max(stance * .5, local - travelled);
            double end = Math.Min(1 - stance * .5, local + remaining);
            double u = local - travelled > .5 ? 1 : local + remaining < .5 ? 0 :
                local <= start ? 0 : local >= end ? 1 : (local - start) / (end - start);
            // Interpolate between two *world* footprints, never between two
            // leg angles. Quintic easing gives zero speed and acceleration
            // at both ends of flight, including at the phase wrap.
            double blend = u * u * u * (10 + u * (-15 + 6 * u));
            double a = Math.Max(-local, -travelled);
            double b = Math.Min(1 - local, remaining);
            double arc = 4 * u * (1 - u);
            double lift = arc * arc * (1 + (front ? .65 : -.48) * (.5 - u));
            return new Step {
                Offset = Stride.Length * (a + (b - a) * blend),
                Lift = lift * (front ? 18 : 15) * (trot ? 1.33 : 1),
                Roll = lift * (front ? .55 : .44) * (1.25 - 2 * u),
                Planted = u == 0 || u == 1
            };
        }

        // The elbow bends back, the stifle bends forward. The lower joint
        // (carpus or hock) rolls over the pad independently. At full reach
        // slide the shoulder/hip slightly instead of stretching either bone.
        internal static Leg Solve(bool front, Step step, double height, double forward)
        {
            double reach = step.Offset;
            var pad = new Point((front ? 67 : -66) + reach, 9 + step.Lift);
            double length = front ? 20 : 34;
            double angle = front ? -.23 + .007 * reach + step.Roll * 1.4 :
                -.43 - .008 * reach + step.Roll * .8;
            var ankle = pad + new Vector(length * Math.Sin(angle), length * Math.Cos(angle));
            var root = new Point((front ? 66 : -61) + forward + reach * (front ? .32 : .15), height);
            return Solve(front, root, ankle, pad);
        }

        internal static Leg Solve(bool front, Point root, Point ankle, Point pad)
        {
            double upper = front ? 40 : 45, lower = front ? 44 : 46;
            Vector axis = ankle - root;
            double distance = Math.Max(.001, axis.Length);
            axis /= distance;
            distance = Math.Max(Math.Abs(upper - lower) + .1, Math.Min(upper + lower - .25, distance));
            root = ankle - axis * distance;
            double along = (upper * upper - lower * lower + distance * distance) / (2 * distance);
            double bend = Math.Sqrt(Math.Max(0, upper * upper - along * along));
            var normal = new Vector(-axis.Y, axis.X);
            var joint = root + axis * along + normal * (front ? -bend : bend);
            return new Leg { Root = root, Joint = joint, Ankle = ankle, Pad = pad };
        }
    }
}
