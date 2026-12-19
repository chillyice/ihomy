using System;
using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Dog
    {
        private sealed partial class Pose
        {
            // The skull turns around the neck. Ears are attached at the
            // temples and hang outside the eyes, with a delayed pendulum swing.
            private void DrawHead()
            {
                double profile = c * (1 - .28 * sleep);
                double front = Math.Max(0, s);
                double turn = profile;
                double angle = headTilt - .04 * yawn;
                Layer(head.X, head.Y, angle, headSize, headSize);
                double ear = -42 + 23 * profile + 8 * profile * rear;
                double far = 42 - (12 + 37 * rear) * profile;
                Ear(far, -28, 1, 1 - .20 * profile, .1 * profile);
                // At a rear three-quarter angle the nose peeks beyond the
                // outline while the far ear stays behind the skull.
                double snout = Ease((rear - .76) / .24) * Ease((profile - .1) / .55);
                if (snout > 0)
                {
                    Layer(-15 * (1 - snout), 0);
                    const string cheek = "M33 -6 Q44 -11 54 -4 Q59 10 41 18 L28 15Z";
                    Fill(cheek, Gradient(38, -7, 42, 17, Solid("#ffdc99"), Solid("#ffeac4")));
                    Stroke(cheek, Fur("#a0502940"), 1);
                    Fill("M44 -7 Q50 -12 56 -7 Q58 -2 48 2Z", Solid("#563428"));
                    Pop();
                }
                const string skull = "M-47 -5 C-48 -25 -34 -44 -15 -45 Q-10 -52 2 -51 L-2 -47 " +
                    "Q8 -49 15 -44 C33 -41 44 -26 45 -10 Q46 2 50 9 L47 9 " +
                    "Q50 16 45 22 Q36 39 9 42 C-16 46 -44 36 -48 14 Q-52 8 -47 -5Z";
                Fill(skull, Gradient(-9, -42, 8, 41, Fur("#ffce78"), Fur("#f9b555"), Fur("#ec9039")));
                Clip(skull);
                Fill("M-56 -25 Q-38 15 -24 19 L-28 15 Q-16 23 10 29 Q40 34 57 -11 L63 63 H-65Z",
                    Fur("#b9562745"));
                Fill("M-37 -29 Q-28 -44 -12 -42 Q-25 -37 -30 -27 L-29 -32Z", Fur("#fff0b19c"));
                if (rear < .99)
                {
                    dc.PushOpacity(1 - rear);
                    Layer(32 * turn, 0, -.10 * turn, 1 - .28 * turn, 1);
                    Fill("M-8 -47 C-5 -28 -3 -20 -10 -4 Q-14 8 -30 11 Q-47 15 -50 31 " +
                        "Q-7 58 47 37 L50 18 Q32 20 18 5 Q6 -5 6 -29 L5 -49Z", Solid("#ffedc5"));
                    Pop();
                    Pop();
                }
                Pop();
                Grain(skull);
                Stroke(skull, Fur("#a0502940"), 1.15);
                if (rear < .999)
                {
                    // Soft cream cheeks and a short, projecting retriever muzzle.
                    double noseX = 53 * turn - 2 * front * turn;
                    double near = -20 + 37 * turn + 34 * rear;
                    double eyeY = -4 - 3 * turn;
                    double farEye = 20 + 17 * turn;
                    if (front > .16)
                    {
                        dc.PushOpacity(Ease((front - .16) / .41));
                        Eye(farEye, -4 - turn * 6, 1 - .39 * turn, 1);
                        Pop();
                    }
                    if (near < 43) Eye(near, eyeY, (1 - .04 * turn) * (1 - rear), -1);
                    Oval(near - 5, eyeY + 13, 8 * (1 - rear), 3.6 * (1 - rear), Solid("#ee85546b"), -.1);
                    if (front > .48) Oval(farEye, 8 - 3 * turn, 6 * front, 3, Solid("#ef7d5059"));
                    if (rear < .82)
                    {
                        dc.PushOpacity(1 - Ease((rear - .50) / .32));
                        Layer(37 * turn + 16 * rear, 15 - 5 * turn, -.08 * turn, (1 - .06 * turn) * (1 - rear), 1 - rear * .75);
                        Muzzle(turn, noseX - 37 * turn);
                        Pop();
                        Pop();
                    }
                }
                if (rear > 0)
                {
                    dc.PushOpacity(rear);
                    Fill("M-28 19 Q-11 34 18 27 L14 30 Q25 29 36 21 Q20 42 -6 41 Q-25 39 -28 19Z",
                        Fur("#cb6f3039"));
                    Pop();
                }

                Ear(ear, -29, -1, 1 + .11 * profile, -.09 * profile);
                // Seen from behind, the opposite ear comes back into view.
                double visible = Ease((Math.Abs(s) - .80) / .20);
                if (visible > 0)
                {
                    dc.PushOpacity(visible);
                    Ear(far, -28, 1, 1 - .20 * profile, .1 * profile);
                    Pop();
                }
                Ornament(ear - 2, -28, -5, -36, .86);
                Pop();
            }

            private void Ear(double x, double y, int sign, double scale, double offset)
            {
                double swing = earSwing + .04 * Wave + flick * (sign < 0 ? .38 : -.17);
                Layer(x, y, offset + swing, -sign * scale, scale);
                const string shape = "M6 -3 C-5 -14 -21 -7 -28 6 Q-37 25 -28 46 " +
                    "Q-22 60 -10 56 C2 52 6 36 8 21 Q12 4 6 -3Z";
                Fill(shape, Gradient(-17, -10, -5, 57, Fur("#d67a38"), Fur("#b75e2c"), Fur("#914322")));
                Clip(shape);
                Fill("M-31 16 C-22 -4 -2 -12 7 3 Q-19 2 -23 31 L-25 23 L-30 34Z", Fur("#ed9a505e"));
                Fill("M-32 31 Q-18 60 -3 29 Q-3 40 -10 46 Q1 42 13 12 L13 70 H-36Z", Fur("#73301b52"));
                Stroke("M-25 14 Q-22 5 -14 2 M-28 20 L-27 18", Fur("#ffcc8679"), 2.2);
                Pop();
                Stroke(shape, Fur("#7436195c"), 1.3);
                Grain(shape);
                Pop();
            }

            private void Eye(double x, double y, double scale, int sign)
            {
                Layer(x, y, sign * .07, scale, 1);
                Oval(0, -13 - yawn * 3, 6.7, 3.2, Solid("#ffe1a3"), sign * .16);
                if (blink < .89)
                {
                    Layer(0, 0, 0, 1, 1 - blink);
                    Oval(0, .7, 8.6, 9.3, Solid("#fff3d3"));
                    Layer(gazeX * 1.6, gazeY * 1.4);
                    Oval(0, 0, 7.7, 8.7, Solid("#412515"));
                    Oval(.1, .7, 6.6, 7.3, Gradient(0, -2, 0, 8, Solid("#24191c"), Solid("#95512b")));
                    Oval(-.4, -1, 5.1, 6.3, Solid("#251a1b"));
                    Oval(-2, -3.4, 2.6, 2.65, Solid("#fffdf2"));
                    Oval(3.1, 2.1, 1.05, 1, Solid("#ffe6b7"));
                    Pop();
                    Pop();
                }
                else Stroke("M-7 1 Q0 6 7 0", Solid("#462722"), 2.8);
                Pop();
            }

            private void Muzzle(double profile, double nose)
            {
                const string cheeks = "M-27 1 C-27 -9 -12 -16 0 -16 C17 -17 29 -15 29 -3 " +
                    "Q30 8 20 15 Q11 24 -7 21 Q-24 19 -27 1Z";
                Fill(cheeks, Gradient(0, -9, 0, 22, Solid("#fff6df"), Solid("#ffe7be")));
                Stroke("M-26 7 Q-19 23 0 22 Q20 21 26 9", Solid("#9b4d2440"), 1.3);
                double open = (1 - blink) * (.36 + .42 * move + .12 * Wave + .15 * hello) + yawn;
                Layer(4 * profile, 2, 0, 1 - .18 * profile, 1);
                if (open > .03)
                {
                    Layer(0, 3, 0, 1, open);
                    Fill("M-15 -2 Q0 2 14 -2 Q10 15 0 15 Q-11 15 -15 -2Z", Solid("#522826"));
                    Layer(-2 * profile, 6 + 2 * yawn, 0, .98, 1 + .27 * move);
                    Fill("M-8 1 Q0 -3 8 1 L7 7 C6 17 -8 16 -8 7Z",
                        Gradient(0, 1, 0, 13, Solid("#cf5f58"), Solid("#ff9890")));
                    Stroke("M0 1 L0 7", Solid("#b343446b"), 1.3);
                    Pop();
                    Pop();
                }
                Stroke("M-17 0 Q-10 8 0 3 Q8 8 15 0", Solid("#683826"), 2.1);
                Pop();
                Layer(nose, -7, .07 * profile, 1 - .08 * profile, 1);
                Fill("M-11 -3 C-10 -9 9 -9 11 -3 Q13 3 3 9 Q0 11 -3 9 Q-13 3 -11 -3Z",
                    Gradient(-2, -8, 0, 7, Solid("#65423a"), Solid("#2e1f20")));
                Oval(-3, -3.5, 4, 1.6, Solid("#c8a493b8"), -.16);
                Oval(-6, 1.8, 2.4, 1.55, Solid("#251817"), .4);
                Oval(6, 1.8, 2.4, 1.55, Solid("#251817"), -.4);
                Pop();
            }
        }
    }
}
