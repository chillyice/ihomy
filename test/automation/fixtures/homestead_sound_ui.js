import { createApp, h, ref } from "vue";
import { createI18n } from "vue-i18n";
import { ElButton, ElDialog, ElIcon } from "element-plus";
import "element-plus/es/components/dialog/style/css";
import "element-plus/es/components/button/style/css";
import "element-plus/es/components/icon/style/css";
import zh from "@/i18n/zh-CN";
import en from "@/i18n/en";
import "@/styles/main.css";
import "@/styles/homestead-game.css";
import SoundSettings from "@/views/games/homestead/SoundSettings.vue";
import CurrentWork from "@/views/games/homestead/CurrentWork.vue";
import { useWorkGains } from "@/views/games/homestead/useWorkGains";
import { workTiming } from "@/views/games/homestead/workProgress";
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
      paused = ref(true),
      service = ref(false),
      finished = ref(false),
      timer = ref(null);
    const names = { FLINT: "燧石", ESSENCE_STONE: "采矿精华", SMALL_TIMBER: "小径原木" };
    const { workGain, showGains } = useWorkGains((code) => names[code]);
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
      service,
      timer,
      finished,
      showGains,
      start(serviceJob = false) {
        finished.value = false;
        paused.value = false;
        service.value = serviceJob;
        timer.value = workTiming(
          performance.now(),
          4000,
          0,
          serviceJob ? 1 : Infinity,
        );
      },
      sound,
      lang: i18n.global.locale,
      exit: () => app.unmount(),
    };
    return () =>
      h("div", [
        h("button", { onClick: () => (open.value = true) }, "Mix"),
        (!finished.value || workGain.value) && h(CurrentWork, {
          currentAction: service.value || finished.value ? null : { skill: skill.value },
          currentPerMs: 4000,
          workGain: workGain.value,
          serviceRunRows: service.value
            ? { kind: "TRADE", runs: [{ no: 1, ok: true, coins: 101 }] }
            : null,
          serviceRunText: () => "多卖 1 铜板",
          currentTimer: timer.value,
          currentMaterialsOut: paused.value,
          perText: (ms) => ms / 1000,
          pickName: () => "采集",
          queuePending: [],
          readBuffs: () => [],
          serviceKindText: () => "交易",
          serviceTargetName: "木料",
          serviceJob: service.value
            ? { kind: "TRADE", perMs: 4000, done: 0, qty: 1 }
            : null,
          rushTicket: { name: "加急券", qty: 1 },
        }),
        h(SoundSettings, {
          modelValue: open.value,
          "onUpdate:modelValue": (v) => (open.value = v),
        }),
      ]);
  },
});
app.use(i18n);
app.component("ElButton", ElButton);
app.component("ElDialog", ElDialog);
app.component("ElIcon", ElIcon);
app.mount("#app");
