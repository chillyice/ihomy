using System;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Cat
    {
        private sealed partial class Pose
        {
            private void Sit()
            {
                double nap = Hello || Lifted ? 0 : Math.Max(0, Math.Min(1, Rest - 6));
                nap = nap * nap * (3 - 2 * nap);
                double breath = Math.Sin(Time * 2.45) * 1.65;
                double swing = Lifted ? .05 * Math.Sin(Time * 5) : 0;
                double nod = breath + nap * 13 - (Hello ? 3 : 0);

                if (!Lifted)
                {
                    Oval(152, 247, 84, 11, Solid("#6b3a1a14"));
                    Oval(160, 248, 56, 7, Solid("#6b3a1a22"));
                }

                Layer(160, Lifted ? -13 : 0, swing);
                RestingTail(nap);
                for (int side = -1; side <= 1; side += 2)
                {
                    Layer(0, 0, 0, side, 1);
                    Haunch();
                    Pop();
                }

                // 呼吸只带动上半身，坐着时脚底始终留在原处。
                Layer(0, nod * 1.6, 0, 1, 1 - nod * 1.6 / 244);
                const string chest = "M-29 118 C-24 144 -48 162 -40 203 Q-37 240 -16 243 Q0 247 16 243 Q37 240 40 203 C48 162 24 144 29 118Z";
                Fill(chest, Mantle);
                Fill("M-24 135 Q-21 151 -28 169 L-22 165 Q-24 178 -18 192 L-19 182 Q-12 210 0 220 Q12 210 19 182 L18 192 Q24 178 22 165 L28 169 Q21 151 24 135Z",
                    Gradient(0, 138, 0, 222, Solid("#efb977"), Solid("#fff0d5"), Solid("#ffe4b4")));
                Grain(chest);
                Pop();

                Layer(0, 0, 0, -1, 1);
                RestingArm(nap);
                Pop();
                if (Hello && !Lifted) WavePaw();
                else RestingArm(nap);

                double tilt = Lifted ? swing : Hello ? -.1 : -.14 * nap;
                Bell(0, 158 + nod, 1);
                Layer(0, 108 + nod, tilt, 1.35, 1.35);
                DrawFace();
                Pop();
                if (Sleeping && !Lifted && !Hello) SleepMarks();
                Pop();
            }

            private void RestingTail(double nap)
            {
                double flick = .16 * Math.Sin(Time * 2.7) * (1 - .7 * nap);
                Layer(-35, 221, flick - .21 * nap - (Lifted ? .48 : 0));
                const string tail = "M8 14 C-30 30 -77 11 -81 -31 C-82 -48 -68 -53 -62 -41 C-56 -27 -59 -18 -46 -10 Q-26 3 4 -8Z";
                Fill(tail, Gradient(-74, -33, -22, 18, Fur("#f3ad60"), Fur("#e58944"), Fur("#e8994f")));
                Stroke(tail, Fur("#c6753f5c"), .8);
                Clip(tail);
                Fill("M-85 -19 Q-77 -29 -58 -26 L-53 -55 L-85 -54Z", Solid("#fff0d5"));
                Fill("M-80 -12 Q-69 -20 -57 -19 L-52 -11 Q-66 -10 -76 -2Z M-68 5 Q-59 -4 -49 -8 L-42 -3 Q-54 4 -58 12Z M-49 20 Q-45 8 -34 -3 L-26 1 Q-36 11 -37 23Z", Fur("#be6436"));
                Pop();
                Grain(tail);
                Pop();
            }

            private void Haunch()
            {
                Layer(33, 187, Lifted ? .19 : 0, 1, Lifted ? 1.28 : 1);
                const string hind = "M-11 0 Q11 -24 22 -2 C32 16 28 44 14 53 Q0 57 -13 40Z";
                Fill(hind, Gradient(0, -8, 0, 55, Fur("#e99a4a"), Fur("#e98a45"), Fur("#be6436")));
                Clip(hind);
                Fill("M3 -1 Q12 -6 22 -3 L26 6 Q16 0 3 4Z M8 12 Q23 8 32 13 L32 23 Q24 17 8 17Z M8 23 L29 24 L28 31 Q18 26 8 28Z", Fur("#bb5e33b2"));
                Pop();
                Grain(hind);
                Layer(6, 52, -.08, 1.12, .9);
                RestingToes();
                Pop();
                Pop();
            }

            private void RestingArm(double nap)
            {
                Layer(22, 171, Lifted ? .08 : -.06 * nap, 1, Lifted ? 1.14 : 1);
                const string arm = "M-11 -7 Q7 -20 16 0 C19 22 6 36 6 71 Q-4 82 -16 74 C-17 42 -19 20 -11 -7Z";
                Fill(arm, Gradient(0, -8, 0, 70, Fur("#f5b765"), Fur("#f3a558"), Fur("#e38c47")));
                Clip(arm);
                Fill("M18 -3 Q11 6 -8 6 Q4 13 19 6Z M18 14 Q9 21 -10 19 Q1 26 17 22Z M14 29 Q5 33 -10 31 Q-2 37 13 36Z", Fur("#c86a32ad"));
                Stroke("M-8 12 L-3 13 M-10 27 L-7 28", Fur("#ffcf89"), 1.6);
                Fill("M-23 51 Q-13 57 -6 49 Q-2 45 4 50 L14 45 L12 85 L-23 85Z", Solid("#fff0d5"));
                Pop();
                Grain(arm);
                Layer(-5, 74);
                RestingToes();
                Pop();
                Pop();
            }

            private void RestingToes()
            {
                const string paw = "M-13 1 C-13 -6 -6 -10 1 -10 Q14 -10 14 3 Q14 10 3 10 L-5 10 Q-13 9 -13 1Z";
                Fill(paw, Gradient(0, -6, 0, 10, Solid("#fff0d5"), Solid("#fff2dd"), Solid("#f7dcb6")));
                Stroke("M-13 2 Q-13 9 -5 10 L3 10 Q14 10 14 3 M-4 9 Q-5 6 -4 4 M3 9 Q2 6 3 5", Solid("#ac603268"), 1.35);
                Grain(paw);
            }

            private void WavePaw()
            {
                // 肘部贴住胸侧，转动前臂和朝外的爪心。
                Fill("M13 163 Q28 151 44 168 L55 179 L46 200 Q21 203 13 176Z", Mantle);
                Fill("M31 158 Q33 170 24 176 Q36 173 38 162Z M42 166 Q45 178 33 183 Q45 182 49 173Z", Fur("#c86a32ad"));
                Layer(47, 187, .26 * Math.Sin(Time * 7));
                const string arm = "M-10 -5 Q-5 -14 11 -29 L31 -15 Q19 2 6 10 Q-11 18 -10 -5Z";
                Fill(arm, Fur("#f2a556"));
                Fill("M5 -19 L15 -12 L13 -18 L26 -10 L31 -15 L11 -29Z", Solid("#fff0d5"));
                Grain(arm);
                Layer(22, -27, .23);
                const string paw = "M-16 -5 Q-15 -17 -7 -16 Q-2 -22 5 -17 Q13 -18 16 -7 Q21 14 2 17 Q-19 17 -16 -5Z";
                Fill(paw, Solid("#fff0d5"));
                Stroke(paw, Solid("#c6753f74"), 1);
                var pink = Solid("#e38b79");
                Fill("M-8 7 C-9 4 -5 1 -3 -1 Q0 -4 4 -1 C8 3 12 10 6 11 Q0 9 -4 11 Q-8 11 -8 7Z", pink);
                Oval(-10, -5, 2.8, 4, pink, -.38);
                Oval(-4, -10, 3, 4.2, pink, -.18);
                Oval(4, -10, 3, 4.2, pink, .18);
                Oval(10, -5, 2.8, 4, pink, .38);
                Grain(paw);
                Pop();
                Pop();
            }

            private void SleepMarks()
            {
                for (int i = 0; i < 2; i++)
                {
                    double phase = (Time * .46 + .5 * i) % 1;
                    double size = Math.Min(1, Math.Sin(phase * Math.PI) * 3) * (.85 + .75 * phase);
                    if (size < .05) continue;
                    Layer(55 + phase * 25, 82 - phase * 48, -.12, size, size);
                    Stroke("M0 0 H10 L0 11 H10", Solid("#694334"), 5);
                    Stroke("M0 0 H10 L0 11 H10", Solid("#fff0d5"), 2.6);
                    Pop();
                }
            }
        }
    }
}
