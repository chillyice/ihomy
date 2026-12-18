using System;

namespace Ihomy.DesktopPet
{
    internal sealed partial class Cat
    {
        private sealed partial class Pose
        {
            private void Sit()
            {
                double breath = Math.Sin(Time * 2.45) * 1.65;
                double swing = Lifted ? .05 * Math.Sin(Time * 5) : 0;
                double crouch = Pouncing ? Moods.PounceCrouch(ActionT) : 0;
                double air = Pouncing ? Moods.PounceAir(ActionT) : 0;
                double land = Pouncing ? Moods.PounceLand(ActionT) : 0;
                double squash = 1 - .07 * crouch + .045 * air - .06 * land;
                double nod = breath - (Hello ? 3 : 0) + 1.2 * land;
                double lift = Lifted ? -13 : -25 * air;

                if (!Lifted)
                {
                    if (Pouncing) dc.PushOpacity(1 - .4 * air);
                    double shrink = 1 - .28 * air;
                    Oval(152, 247, 84 * shrink, 11 * shrink, Solid("#6b3a1a14"));
                    Oval(160, 248, 56 * shrink, 7 * shrink, Solid("#6b3a1a22"));
                    if (Pouncing) Pop();
                }

                Layer(160, lift + 2 * SitSettle, swing);
                ScaleAbout(0, 248, 1 + (1 - squash) * .5, squash);

                RestingTail();
                for (int side = -1; side <= 1; side += 2)
                {
                    Layer(0, 0, 0, side, 1);
                    Haunch();
                    Pop();
                }

                // 呼吸只带动上半身，坐着时脚底始终留在原处。
                double inhale = Action == PetMotion.Yawn ? MouthOpen : 0;
                double bodyNod = nod * 1.6 - 2.2 * inhale;
                Layer(0, bodyNod, 0, 1 + .02 * inhale, 1 - bodyNod / 244);
                const string chest = "M-29 118 C-24 144 -48 162 -40 203 Q-37 240 -16 243 Q0 247 16 243 Q37 240 40 203 C48 162 24 144 29 118Z";
                Fill(chest, Mantle);
                Fill("M-24 135 Q-21 151 -28 169 L-22 165 Q-24 178 -18 192 L-19 182 Q-12 210 0 220 Q12 210 19 182 L18 192 Q24 178 22 165 L28 169 Q21 151 24 135Z",
                    Gradient(0, 138, 0, 222, Solid("#efb977"), Solid("#fff0d5"), Solid("#ffe4b4")));
                Grain(chest);
                Pop();

                double kneadEnv = Action == PetMotion.Knead
                    ? Smooth(Clamp01(ActionT / .14)) * (1 - Smooth(Clamp01((ActionT - .86) / .14))) : 0;
                double kneadBeat = Math.Sin(ActionT * Math.PI * 6) * kneadEnv;
                double armL = Math.Max(0, -kneadBeat);
                double armR = Math.Max(0, kneadBeat);
                if (Pouncing)
                {
                    double reach = 1.5 * air;
                    armL = Math.Max(armL, reach);
                    armR = Math.Max(armR, reach);
                }
                Layer(0, 0, 0, -1, 1);
                RestingArm(armL, -.12 * armL);
                Pop();
                bool grooming = Action == PetMotion.Groom && !Lifted;
                if (Hello && !Lifted) WavePaw();
                else if (!grooming) RestingArm(armR, -.12 * armR);

                double headX = 0, headY = 0, tilt = Lifted ? swing : Hello ? -.1 : 0;
                if (!Hello && !Lifted)
                {
                    if (Action == PetMotion.None || Action == PetMotion.Knead)
                    {
                        headX += GazeX * 3.2;
                        headY += GazeY * 1.8;
                        tilt += GazeX * .05;
                    }
                    else if (Action == PetMotion.Yawn)
                    {
                        headY -= 6.5 * MouthOpen;
                        tilt -= .035 * MouthOpen;
                    }
                    else if (Action == PetMotion.LookAround)
                    {
                        double env = Math.Sin(Math.PI * ActionT);
                        double look = Math.Sin(ActionT * Math.PI * 2) * env;
                        headX += 4 * look;
                        headY -= 1.2 * env;
                        tilt += .085 * look;
                    }
                    else if (Action == PetMotion.EarFlick)
                    {
                        double env = Math.Sin(Math.PI * ActionT);
                        double flick = Math.Sin(ActionT * Math.PI * 4) * env;
                        headX += 1.4 * flick;
                        headY -= 1.6 * env;
                        tilt += .09 * flick;
                    }
                    else if (Action == PetMotion.Groom)
                    {
                        double raise = Smooth(Clamp01(ActionT / .2)) * (1 - Smooth(Clamp01((ActionT - .82) / .18)));
                        headX += 1.6 * raise;
                        headY += 1.2 * raise;
                        tilt += .055 * raise;
                    }
                    else if (Pouncing)
                    {
                        headX += GazeX * 4;
                        headY += 1.5 * crouch - 1.5 * air;
                        tilt += GazeX * .055;
                    }
                }

                Bell(headX * .5, 158 + nod + headY * .5, 1);
                Layer(headX, 108 + nod + headY, tilt, 1.35, 1.35);
                DrawFace();
                Pop();
                if (grooming) GroomPaw(ActionT);
                Pop();
                Pop();
            }

            private void RestingTail()
            {
                double speed = Action == PetMotion.Knead ? 5.4 : Pouncing ? 1.2 : 2.7;
                double amp = Action == PetMotion.Knead ? .22 : Action == PetMotion.Groom ? .13 : .16;
                double flick = amp * Math.Sin(Time * speed) * (Pouncing ? .4 : 1);
                double raise = Pouncing ? .42 * Moods.PounceAir(ActionT) : 0;
                Layer(-35, 221, flick + raise - (Lifted ? .48 : 0));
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

            private void RestingArm(double lift, double swing)
            {
                Layer(22, 171 - lift * 10, swing, 1, Lifted ? 1.14 : 1);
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

            private void GroomPaw(double t)
            {
                double raise = Smooth(Clamp01(t / .2)) * (1 - Smooth(Clamp01((t - .82) / .18)));
                if (raise <= .01) return;
                double wipe = t > .2 && t < .82 ? Math.Sin(Clamp01((t - .2) / .62) * Math.PI * 4) : 0;
                double down = (1 - raise) * 64;
                // 立起的前臂沿脸侧上下擦洗，爪心朝里。
                Fill("M14 168 Q26 148 44 156 L54 174 L42 190 Q24 194 14 178Z", Mantle);
                Fill("M30 158 Q33 171 23 177 Q36 173 38 164Z", Fur("#c86a32ad"));
                Layer(27, 159 + down + 4 * wipe, -.75 + .16 * wipe + (1 - raise) * .45);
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
        }
    }
}
