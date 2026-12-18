namespace Ihomy.DesktopPet
{
    internal sealed partial class Cat
    {
        private sealed partial class Pose
        {
            private static readonly double[] StripeHeights = { .9, 1.08, .97, 1.2, .82 };

            private string BodyOutline()
            {
                if (Side)
                    return "M57 128 C68 98 89 101 115 100 C146 97 155 94 181 97 Q196 99 206 99 C222 99 225 72 249 68 L273 98 C259 118 262 139 244 158 Q235 182 211 182 C163 175 148 181 121 184 Q90 187 68 164 Q51 151 57 128 Z";
                if (End)
                    return Back
                        ? "M121 153 C116 129 126 78 132 64 Q159 47 188 63 C197 92 204 130 199 153 C195 188 124 188 121 153Z"
                        : "M121 86 Q124 54 160 54 C201 54 200 88 199 129 Q198 176 160 181 C123 176 119 130 121 86Z";
                return Back
                    ? "M77 143 C79 110 118 91 166 75 C193 66 206 46 226 48 Q232 75 250 79 C243 104 233 116 208 132 C186 149 148 174 114 177 C89 179 75 165 77 143Z"
                    : "M81 80 C88 45 121 52 146 64 C176 83 200 95 226 91 L247 132 C232 166 209 180 182 167 C154 155 111 139 92 115 Q77 98 81 80Z";
            }

            private void DrawBody()
            {
                string trunk = BodyOutline();
                Layer(0, Bob);
                Fill(trunk, Mantle);
                Clip(trunk);
                BodyDetails();
                Pop();
                Grain(trunk);
                Pop();
            }

            private void BodyDetails()
            {
                var cream = Solid("#fff0d5");
                if (End)
                {
                    Fill(Back
                        ? "M142 166 Q160 153 177 166 L160 204Z"
                        : "M125 110 Q150 110 160 133 Q170 115 193 111 Q192 166 160 191 Q129 173 125 110Z", cream);
                    for (int i = 0; i < 3; i++)
                    {
                        Layer(160, 77 + i * 16);
                        Fill("M-51 -10 Q-32 -9 -12 7 Q-31 -2 -47 1Z M52 -10 Q31 -8 12 7 Q32 -1 46 2Z", Fur("#cf7235"));
                        Pop();
                    }
                    return;
                }

                // 斑纹和腹毛沿背脊一起倾斜，胸前的白毛单独贴合颈线。
                double tilt = Side ? 0 : Back ? -.42 : .47;
                Layer(Side ? 150 : 155, Side ? 139 : 116, tilt, Diagonal ? .95 : 1);
                Fill("M-87 55 Q-65 19 -29 25 L-38 28 Q-11 25 3 27 Q34 29 62 12 L81 42 L61 68 L-69 74Z", Fur("#ffe4b4"));
                for (int i = -2; i <= 2; i++)
                {
                    Layer(i * 22, -37, i * -.07, 1, StripeHeights[i + 2]);
                    Fill("M-8 -16 Q-9 -4 -6 8 C-6 20 -15 30 -9 48 Q-9 39 -5 33 L-5 41 C-1 35 -3 27 3 16 Q8 3 6 -16Z", Fur("#c86932ce"));
                    Fill("M9 -16 Q11 -2 5 19 Q14 6 13 -16Z", Fur("#e1853e"));
                    Pop();
                }
                Stroke("M-30 3 l-3 6 M-25 8 l-1 3 M-15 17 l-1 3 M13 6 l-3 6 M14 13 l-2 5 M26 17 l-1 4 M31 15 l-1 2", Fur("#ffcf89"), 2);
                Pop();

                if (Side)
                {
                    Fill("M256 95 C263 111 235 140 228 154 L231 150 L222 169 L225 179 L259 186 L287 98Z", cream);
                    Fill("M205 86 Q201 108 223 121 Q211 118 201 107 L205 118 L187 95 Z M228 70 Q219 91 234 109 Q225 107 220 100 L223 105 Q207 96 212 85 Z", Fur("#ca6c34"));
                }
                else if (!Back)
                {
                    Fill("M214 123 Q226 148 191 168 L224 182 L257 138 L242 110Z", cream);
                }
            }

            private string TailOutline()
            {
                if (End && !Back)
                    return "M9 10 C-19 -3 -12 -36 -27 -50 Q-37 -57 -31 -66 C-25 -74 -14 -66 -9 -59 Q2 -43 4 -29 Q7 -11 15 -7Z";
                if (Side)
                    return "M9 10 C-25 1 -42 -30 -42 -65 C-42 -86 -31 -99 -20 -99 C-9 -99 -9 -88 -18 -83 C-34 -71 -17 -16 11 -11 Q24 -3 9 10Z";
                return Back
                    ? "M6 12 C-32 10 -47 -19 -45 -61 C-45 -83 -63 -83 -58 -96 C-53 -107 -36 -98 -30 -82 C-19 -52 -37 -21 7 -10 Q22 -2 6 12Z"
                    : "M6 12 C-24 13 -41 -4 -48 -30 C-52 -42 -68 -44 -62 -55 C-57 -63 -40 -56 -33 -43 C-24 -24 -20 -10 8 -11 Q18 -4 6 12Z";
            }

            private void DrawTail()
            {
                int x = Side ? 69 : End ? 160 : 104;
                int y = Side ? 120 : End ? (Back ? 131 : 76) : (Back ? 134 : 79);
                Layer(x, y + Bob, TailWave * .115, End && Back ? -1.25 : 1, End && !Back ? .92 : 1);
                string shape = TailOutline();
                Fill(shape, Gradient(-48, -65, -6, 9, Fur("#f3ad60"), Fur("#e58944"), Fur("#e8994f")));
                if (!Back) Stroke(shape, Fur("#c6753f5c"), .75);
                Clip(shape);
                TailDetails();
                Pop();
                Grain(shape);
                Pop();
            }

            private void TailDetails()
            {
                var cream = Solid("#fff0d5");
                var rust = Fur("#be6436");
                if (Side)
                {
                    Fill("M-53 -70 Q-37 -78 -17 -67 L-1 -104 L-48 -104Z", cream);
                    Fill("M-55 -62 Q-30 -67 -19 -61 L-17 -52 Q-36 -57 -51 -51Z M-51 -41 Q-27 -43 -19 -50 L-13 -40 Q-29 -31 -43 -30Z M-33 -16 Q-18 -26 -7 -32 L-4 -21 L-26 -7Z", rust);
                }
                else if (!Back)
                {
                    Layer(End ? 23 : 0, 0, End ? .19 : 0);
                    Fill("M-60 -29 Q-38 -31 -30 -48 L-45 -87 L-80 -79Z", cream);
                    Fill("M-55 -23 Q-36 -28 -29 -40 L-22 -31 Q-24 -20 -45 -14Z M-43 -4 Q-23 -10 -24 -22 L-11 -20 Q-12 -7 -30 5Z", rust);
                    Pop();
                }
                else
                {
                    Fill("M-70 -67 Q-42 -81 -21 -78 L-31 -123 L-76 -104Z", cream);
                    Fill("M-53 -68 Q-38 -72 -17 -64 L-21 -53 Q-34 -61 -52 -55Z M-52 -44 Q-34 -41 -22 -46 L-19 -34 Q-40 -29 -49 -33Z M-42 -21 Q-24 -20 -15 -33 L-9 -21 Q-16 -9 -39 -9Z", rust);
                }
            }
        }
    }
}
