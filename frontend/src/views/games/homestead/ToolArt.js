import { defineComponent, h } from 'vue'
import { hasArt, sprite } from './yardLandmark'
export const isTieredTool = (code) => !!code && code.startsWith('T_') && hasArt(code)
export default defineComponent({
  name: 'ToolArt',
  props: { code: String, tier: Number, crowned: Boolean },
  setup(props) {
    return () => {
      if (!isTieredTool(props.code)) return null
      const tier = Math.max(0, Math.min(9, Math.floor(props.tier) || 0))
      const crowned = tier === 9 && props.crowned
      return h(
        'span',
        {
          'aria-hidden': true,
          'data-tool': props.code,
          'data-tier': tier,
          class: 'tool-sprite',
          style: { position: 'relative', ...sprite(props.code, tier, 5, 2), opacity: tier === 0 ? 0.69 : 1 },
        },
        crowned
          ? [
              h('span', {
                class: 'tool-crown',
                style: { ...sprite('DECOR', 24, 5, 5), position: 'absolute', left: '-5%', top: '-5%', width: '46%', height: '46%' },
              }),
            ]
          : [],
      )
    }
  },
})
