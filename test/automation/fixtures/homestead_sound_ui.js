import { createApp, h, ref } from "vue";
import { createI18n } from "vue-i18n";
import { ElDialog, ElIcon } from "element-plus";
import "element-plus/es/components/dialog/style/css";
import "element-plus/es/components/icon/style/css";
import zh from "@/i18n/zh-CN";
import en from "@/i18n/en";
import "@/styles/main.css";
import "@/styles/homestead-game.css";
import SoundSettings from "@/views/games/homestead/SoundSettings.vue";
import WorkIllustration from "@/views/games/homestead/WorkIllustration.vue";
import { provideHomesteadAudio } from "@/views/games/homestead/useHomesteadAudio";

const stats = (window.soundStats = { starts: 0, contexts: 0 });
window.AudioContext = class extends window.AudioContext {
  constructor() {
    super();
    stats.contexts++;
    window.audioInstance = this;
  }
  createOscillator() {
    stats.starts++;
    return super.createOscillator();
  }
};
const i18n = createI18n({
  legacy: false,
  locale: "zh-CN",
  messages: { "zh-CN": zh, en },
});
const app = createApp({
  setup() {
    const open = ref(false),
      otherMusic = ref(false),
      skill = ref("WOOD"),
      paused = ref(true);
    const sound = provideHomesteadAudio({
      shellEl: ref({ pageEl: document.querySelector(".hs-shell") }),
      pane: ref("WORK"),
      activeSkill: skill,
      activity: ref(null),
      otherMusic,
    });
    window.demo = {
      open,
      otherMusic,
      skill,
      paused,
      sound,
      lang: i18n.global.locale,
      exit: () => app.unmount(),
    };
    return () =>
      h("div", [
        h("button", { onClick: () => (open.value = true) }, "Mix"),
        h(WorkIllustration, { skill: skill.value, paused: paused.value }),
        h(SoundSettings, {
          modelValue: open.value,
          "onUpdate:modelValue": (v) => (open.value = v),
        }),
      ]);
  },
});
app.use(i18n);
app.component("ElDialog", ElDialog);
app.component("ElIcon", ElIcon);
app.mount("#app");
