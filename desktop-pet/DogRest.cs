using System;
using System.Windows;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Dog
    {
        private sealed partial class Pose
        {
            // Carry the same shoulder, knee and toe landmarks through the sit,
            // play bow and nap. The front paws support the lowering pelvis.
            private void RestLeg(ref Limb limb, int flank)
            {
                bool fore = limb.Fore;
                double up = 35 * jump + 10 * carry;
                if (sitting > 0)
                {
                    double step = fore ? Math.Max(0, flank * knead) : 0;
                    double wave = fore && flank > 0 ? Math.Max(hello, groom) : 0;
                    double x = 160 + flank * (fore ? 25 : 55);
                    double y = floor - up - (fore ? -5 : 3);
                    var pad = new Point(x, y - 9 - 14 * step - 11 * carry);
                    var joint = new Point(x + flank * 4, y - (fore ? 67 : 31) + 8 * crouch);
                    var wrist = new Point(x, y - (fore ? 29 : 14) - 9 * step);
                    var root = new Point(x - flank * (fore ? 1 : 16), fore ? chest.Y + 4 : rump.Y - 4);
                    if (wave > 0)
                    {
                        pad = Towards(pad, new Point(225 - 17 * groom + 6 * Wave, 153 - 32 * groom + 5 * Wave), wave);
                        wrist = Towards(wrist, new Point(213 - 8 * groom, 176 - 25 * groom), wave);
                        joint = Towards(joint, new Point(197, 194 - 18 * groom), wave);
                    }
                    limb.Root = Towards(limb.Root, root, sitting);
                    limb.Joint = Towards(limb.Joint, joint, sitting);
                    limb.Ankle = Towards(limb.Ankle, wrist, sitting);
                    limb.Pad = Towards(limb.Pad, pad, sitting);
                    limb.Ground = Towards(limb.Ground, new Point(x, y), sitting);
                    limb.Lift += sitting * (up + 13 * step + wave * 70);
                    limb.ShowPad = wave * sitting;
                    limb.Roll += -.24 * wave;
                }
                if (sleep > 0 || stretch > 0)
                {
                    double lie = Math.Max(sleep, stretch);
                    if (fore)
                    {
                        double reach = 259 + 12 * stretch + flank * 9;
                        limb.Root = Towards(limb.Root, new Point(195, floor - 37), lie);
                        limb.Joint = Towards(limb.Joint, new Point(205 + flank * 6, floor - 16), lie);
                        limb.Ankle = Towards(limb.Ankle, new Point(reach - 22, floor - 11), lie);
                        limb.Pad = Towards(limb.Pad, new Point(reach, floor - 9 - 4 * flank), lie);
                        limb.Ground = Towards(limb.Ground, new Point(reach, floor - 4 * flank), lie);
                    }
                    else if (sleep > 0)
                    {
                        limb.Root = Towards(limb.Root, new Point(97, floor - 42), sleep);
                        limb.Joint = Towards(limb.Joint, new Point(123, floor - 29), sleep);
                        limb.Ankle = Towards(limb.Ankle, new Point(124, floor - 13), sleep);
                        limb.Pad = Towards(limb.Pad, new Point(151, floor - 9), sleep);
                        limb.Ground = Towards(limb.Ground, new Point(151, floor), sleep);
                    }
                }
            }

            private void Haunches()
            {
                // Fur at the folded knees connects the haunch to the belly.
                dc.PushOpacity(sitting);
                for (int i = -1; i <= 1; i += 2)
                {
                    Layer(160 + i * 44, rump.Y - 5, i * .12, i, 1);
                    Fill("M-4 -28 Q28 -23 27 5 Q28 19 18 27 Q14 16 -3 13Z",
                        Gradient(24, -23, 10, 22, Fur("#f6ac54"), Fur("#dd7933")));
                    Pop();
                }
                Pop();
            }

            private void ShowPaw(double amount)
            {
                double scale = 1 + .42 * amount;
                Layer(0, 0, 0, scale, scale);
                Oval(0, 0, 13, 14, Solid("#fff3d4"));
                Oval(0, 4, 6, 4.7, Solid("#dd8170"));
                for (int i = -1; i <= 1; i++) Oval(i * 6, -6 + 2 * Math.Abs(i), 2.45, 3.3, Solid("#e88c78"), i * .34);
                Pop();
            }

            private void SleepMarks()
            {
                for (int i = 0; i < 2; i++)
                {
                    double u = (Time * .44 + i * .5) % 1;
                    dc.PushOpacity(Math.Sin(u * Math.PI) * sleep);
                    Layer(257 + 19 * u, 130 - 37 * u, -.15, 1 + u * .48, 1 + u * .48);
                    Stroke("M-6 -5 H5 L-5 6 H7", Solid("#955329"), 2.4);
                    Pop();
                    Pop();
                }
            }
        }
    }
}
