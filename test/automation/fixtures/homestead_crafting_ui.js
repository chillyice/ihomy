import { createApp, h, reactive } from "vue";
import { createI18n } from "vue-i18n";
import { ElSelect, ElOptionGroup, ElOption } from "element-plus";
import "element-plus/dist/index.css";
import { homesteadApi } from "@/api";
import zh from "@/i18n/zh-CN";
import BlueprintBook from "@/views/games/homestead/BlueprintBook.vue";
import GearPane from "@/views/games/homestead/GearPane.vue";
import WorkshopPane from "@/views/games/homestead/WorkshopPane.vue";

const state = reactive({
  kind: "workshop",
  tier: 1,
  coins: 100,
  qty: 3,
  queueFull: false,
  stance: "FAST",
});
const calls = [];
const name = (value) => String(value);
const wood = { item: "WOOD_A", tier: 1, line: "A", name: "白蜡木" };
const stone = { item: "STONE_C", tier: 1, line: "C", name: "石英" };
const input = (id, code, extra = {}) => ({
  id,
  code,
  name: code,
  enhance: 4,
  craftSpec: {},
  ...extra,
});
const gear = [
  input(1, "OPEN"),
  input(2, "GUARD"),
  input(3, "OPEN", { locked: true }),
  input(4, "OPEN", { wornSlot: "WEAPON" }),
  input(5, "OPEN", { reservedForMerge: true }),
  input(6, "OPEN", { pending: true }),
  input(7, "OPEN", { affixText: "攻速" }),
  input(8, "OPEN", { inSavedLoadout: true }),
];
const blueprint = {
  workshop: "SMITH",
  level: 37,
  source: "BATTLE",
  coins: 10,
  materials: [{ item: "CORD", qty: 2 }],
};
homesteadApi.blueprints = async () => ({
  blueprints: [
    {
      ...blueprint,
      code: "BP_OPEN",
      output: "OPEN",
      type: "CRAFT",
      unlocked: true,
      name: "开锋刀",
    },
    {
      ...blueprint,
      code: "BP_LOCKED",
      output: "LOCKED",
      type: "CRAFT",
      unlocked: false,
      name: "护手刀",
    },
    {
      ...blueprint,
      code: "BP_FOLD",
      output: "FOLD",
      type: "MERGE",
      unlocked: true,
      name: "折锋刀",
      inputs: ["OPEN", "GUARD"],
    },
  ],
});
homesteadApi.gearQuote = async (code, selected) => {
  calls.push(["quote", code, { ...selected }]);
  const material = selected?.structure || selected?.process;
  return {
    code,
    tier: state.tier,
    mainMaterial: "LOG",
    optionalMaterial: true,
    materials: [
      { item: "LOG", qty: 3, have: 10 },
      ...(material ? [{ item: material, qty: 1, have: state.qty }] : []),
    ],
    stockCoins: 100,
    coins: 2,
    maxQty: 3,
    ready: true,
    unlocked: true,
    options: { structure: [wood], process: [stone] },
    craftSpec: {
      selections: selected,
      stats: material ? { ATK_SPEED: 100 } : {},
    },
  };
};
homesteadApi.toolQuote = async (code, selected, replace) => {
  calls.push(["toolQuote", code, { ...selected }, replace]);
  const material = selected?.structure || selected?.process || wood.item;
  const same = replace && !state.legacy && material === wood.item;
  const doubled = replace || material !== wood.item;
  return {
    code, tier: replace ? state.tier : state.tier + 1,
    mainMaterial: "LOG", currentMaterial: state.legacy ? "" : wood.item, sameMaterial: same, doubled,
    materials: [
      { item: "LOG", qty: 6, have: 12 },
      { item: material, qty: doubled ? 4 : 2, have: 5 },
    ],
    stockCoins: 100, coins: 8, maxQty: 1,
    ready: !same, unlocked: true,
    options: {
      structure: [wood],
      process: [stone, { ...stone, item: "STONE_C4", tier: 4, name: "青玉" }],
    },
    craftSpec: { selections: { [material === wood.item ? 'structure' : 'process']: material } },
  };
};
const record =
  (kind) =>
  (...args) => {
    calls.push([kind, ...args]);
    return true;
  };
Object.assign(window, { fixture: state, fixtureCalls: calls });
const app = createApp({
  render() {
    if (state.kind === "book") {
      return h(BlueprintBook, {
        gear,
        coins: state.coins,
        inventory: { CORD: state.qty },
        queueFull: state.queueFull,
        itemName: name,
        skillName: name,
        merge: record("merge"),
        onCraft: (row) => record("navigate")(row.code),
      });
    }
    if (state.kind === "gear") {
      const piece = {
        id: 21,
        code: "BLADE_FOLD",
        name: "折锋刀",
        family: "WEAPON",
        wornSlot: "WEAPON",
        enhance: 3,
        quality: "COMMON",
        craftSpec: {
          stance: state.stance,
          stances: {
            FAST: { stats: { ATK_SPEED: 100 } },
            PIERCE: { stats: { PIERCE: 100 } },
          },
        },
      };
      return h(GearPane, {
        itemName: name,
        slotName: name,
        compact: name,
        gearInstRows: [piece],
        slotRows: [{ code: "WEAPON", name: "武器格", gear: piece }],
        sellTotal: { count: 0, coins: 0 },
        changeStance: (id, stance) => {
          record("stance")(id, stance);
          state.stance = stance;
        },
      });
    }
    return h(WorkshopPane, {
      key: state.tier,
      customCraft: true,
      itemName: name,
      tools: [{code:"T_WOOD", name:"拾柴斧", skillName:"拾柴",tier:state.tier,max:9,maxed:state.tier===9}],
      craftTool: record("tool"),
      gemRows: [],
      gear: [
        {
          code: "OPEN",
          name: "开锋刀",
          family: "WEAPON",
          requireLevel: 1,
          ok: true,
          maxQty: 3,
        },
      ],
      craftGear: record("craft"),
      queueFull: state.queueFull,
      etaText: name,
    });
  },
});
app.use(
  createI18n({ legacy: false, locale: "zh-CN", messages: { "zh-CN": zh } }),
);
app.component("ElDialog", {
  props: ["modelValue", "title"],
  setup:
    (props, { slots }) =>
    () =>
      props.modelValue
        ? h("section", { role: "dialog", "aria-label": props.title }, [
            slots.default?.(),
            slots.footer?.(),
          ])
        : null,
});
app.component("ElSelect", ElSelect);
app.component("ElOptionGroup", ElOptionGroup);
app.component("ElOption", ElOption);
app.mount("#app");
