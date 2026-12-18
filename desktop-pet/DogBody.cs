namespace Ihomy.DesktopPet
{
    internal sealed partial class Dog
    {
        private sealed partial class Pose
        {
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
                var patch = Fur("#c86932ce");
                if (End)
                {
                    if (Back)
                    {
                        Fill("M124 88 Q159 74 197 88 L199 122 Q160 136 122 122 Z", patch);
                        Fill("M142 166 Q160 153 177 166 L160 204Z", cream);
                    }
                    else
                    {
                        Fill("M125 110 Q150 110 160 133 Q170 115 193 111 Q192 166 160 191 Q129 173 125 110Z", cream);
                        Fill("M124 83 Q135 66 149 64 Q150 76 138 86 Q128 89 124 83 Z M196 83 Q185 66 171 64 Q170 76 182 86 Q192 89 196 83 Z", patch);
                    }
                    return;
                }

                // 斑块贴着背脊，腹毛和胸前的白毛单独沿身体轮廓铺开。
                double tilt = Side ? 0 : Back ? -.42 : .47;
                Layer(Side ? 150 : 155, Side ? 139 : 116, tilt, Diagonal ? .95 : 1);
                Fill("M-87 55 Q-65 19 -29 25 L-38 28 Q-11 25 3 27 Q34 29 62 12 L81 42 L61 68 L-69 74Z", Fur("#ffe4b4"));
                Fill("M-68 -53 Q-47 -61 -23 -56 Q-12 -42 -20 -20 Q-35 -14 -52 -24 Q-65 -34 -68 -53 Z", patch);
                Fill("M-8 -58 Q14 -65 36 -54 Q49 -41 48 -21 Q34 -12 15 -20 Q2 -35 -8 -58 Z", patch);
                Fill("M53 -55 Q67 -49 73 -34 Q67 -20 54 -25 Q46 -39 53 -55 Z", patch);
                Fill("M-47 12 Q-34 4 -21 12 Q-19 25 -34 29 Q-46 25 -47 12 Z", patch);
                Fill("M22 16 Q35 9 47 18 Q44 31 28 28 Q20 24 22 16 Z", patch);
                Stroke("M-28 2 l-2 5 M-14 8 l-1 3 M12 6 l-2 5 M28 14 l-1 3 M-20 34 l-2 4 M34 38 l-1 3", Fur("#ffcf89"), 1.8);
                Pop();

                if (Side)
                {
                    Fill("M256 95 C263 111 235 140 228 154 L231 150 L222 169 L225 179 L259 186 L287 98Z", cream);
                    Fill("M210 84 Q203 104 222 119 Q232 132 220 143 Q199 122 193 96 Z", patch);
                    Fill("M222 64 Q215 82 229 97 Q218 94 212 85 Z", patch);
                }
                else if (!Back)
                {
                    Fill("M214 123 Q226 148 191 168 L224 182 L257 138 L242 110Z", cream);
                    Fill("M214 92 Q213 112 231 124 Q243 116 238 99 Q229 92 214 92 Z", patch);
                }
            }

            private string TailOutline()
            {
                if (End && !Back)
                    return "M9 10 C-16 3 -16 -22 -29 -36 Q-39 -47 -30 -56 C-20 -63 -11 -52 -7 -43 Q3 -28 5 -16 Q8 -6 15 -5Z";
                if (Side)
                    return "M9 12 C-20 4 -36 -15 -41 -37 C-45 -56 -36 -71 -22 -72 C-8 -73 -1 -62 -8 -54 C-18 -44 -18 -25 -6 -15 Q5 -7 14 -6 Q24 -2 9 12Z";
                return Back
                    ? "M6 12 C-28 11 -43 -15 -43 -52 C-43 -72 -59 -74 -55 -87 C-50 -98 -34 -89 -28 -73 C-18 -45 -34 -19 7 -10 Q22 -2 6 12Z"
                    : "M6 12 C-24 13 -41 -4 -48 -30 C-52 -42 -68 -44 -62 -55 C-57 -63 -40 -56 -33 -43 C-24 -24 -20 -10 8 -11 Q18 -4 6 12Z";
            }

            private void DrawTail()
            {
                int x = Side ? 69 : End ? 160 : 104;
                int y = Side ? 120 : End ? (Back ? 131 : 76) : (Back ? 134 : 79);
                Layer(x, y + Bob, TailWave * .115, End && Back ? -1.25 : 1, End && !Back ? .92 : 1);
                string shape = TailOutline();
                Fill(shape, Gradient(-44, -65, -6, 9, Fur("#f3ad60"), Fur("#e58944"), Fur("#e8994f")));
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
                var patch = Fur("#be6436");
                if (Side)
                {
                    Fill("M-55 -44 Q-46 -70 -16 -74 L-10 -100 L-58 -100 Z", cream);
                    Fill("M-49 -29 Q-36 -40 -22 -38 L-17 -28 Q-36 -29 -46 -17 Z M-35 -8 Q-22 -18 -9 -21 L-5 -10 Q-21 -6 -33 5 Z", patch);
                }
                else if (!Back)
                {
                    Layer(End ? 23 : 0, 0, End ? .19 : 0);
                    Fill("M-45 -23 Q-29 -33 -26 -46 L-45 -75 L-75 -70 Z", cream);
                    Fill("M-40 -12 Q-25 -19 -21 -30 L-13 -23 Q-18 -11 -34 -4 Z", patch);
                    Pop();
                }
                else
                {
                    Fill("M-64 -60 Q-42 -76 -22 -74 L-31 -112 L-72 -96 Z", cream);
                    Fill("M-51 -47 Q-36 -58 -19 -55 L-16 -44 Q-35 -48 -50 -34 Z M-45 -22 Q-28 -29 -17 -38 L-11 -28 Q-23 -15 -41 -11 Z", patch);
                }
            }
        }
    }
}
