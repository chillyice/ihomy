import { createApp, h, reactive } from "vue";
import { createI18n } from "vue-i18n";
import "@/styles/main.css";
import "@/styles/homestead-game.css";
import zh from "@/i18n/zh-CN";
import YardPane from "@/views/games/homestead/YardPane.vue";

document
  .querySelector(".hs-shell")
  .style.setProperty("--gs-accent", "var(--color-green)");

// 真实场地目录由 homestead_yard_ui.py 注入。各段都展示不同建造阶段。
const buildingRows = reactive(
  window.yardCatalog.map(
    ({ code, name, skill, group, max_level: maxLevel }, i) => ({
      code,
      name,
      skill,
      group,
      maxLevel,
      level: (i * 3) % (maxLevel + 1),
      ok: true,
      materials: [],
    }),
  ),
);

createApp({
  render: () =>
    h(YardPane, {
      buildingRows,
      initialCode: "FISH_POND",
      itemName: String,
      upgradeBuilding(code) {
        buildingRows.find((row) => row.code === code).level++;
      },
    }),
})
  .use(
    createI18n({ legacy: false, locale: "zh-CN", messages: { "zh-CN": zh } }),
  )
  .mount("#app");
