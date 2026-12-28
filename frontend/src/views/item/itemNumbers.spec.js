import { describe, expect, it } from 'vitest'
import axios from 'axios'
import { prepareItemResponse, preserveItemIntegers } from '@/api/itemNumbers'
import { orderMatches, sameId } from '@/utils/itemLookup'
import { updateSelection } from './itemLocation'

describe('物品接口的长编号', () => {
  it('保留相邻大整数，排序、筛选和选中状态可区分两件物品', async () => {
    const data =
      '[{"id":9007199254740992,"house_id":9223372036854775806,"name":"钥匙"},{"id":9007199254740993,"house_id":9223372036854775807,"name":"钥匙"}]'
    const client = axios.create({ adapter: async (config) => ({ status: 200, config, data }) })
    client.interceptors.request.use((config) => {
      prepareItemResponse(config)
      prepareItemResponse(config)
      expect(config.transformResponse.filter((f) => f === preserveItemIntegers)).toHaveLength(1)
      return config
    })
    const response = await client.get('/item/list')
    const rows = orderMatches(response.data, '钥匙', '9223372036854775807')
    expect(rows.map((r) => r.id)).toEqual(['9007199254740993', '9007199254740992'])
    expect(sameId(rows[0].id, rows[1].id)).toBe(false)
    expect(updateSelection([rows[1].id], rows[0].id, true)).toEqual([rows[1].id, rows[0].id])
  })
  it('不修改普通整数、带引号的备注、几何、指数和小数', () => {
    const name = JSON.stringify('器材 "9007199254740993" \\ 9007199254740993, 原样')
    const source =
      '{"id":9007199254740991,"note":' +
      name +
      ',"geometry":"[{\\"x\\":9007199254740993}]","rel_x":0.50000000000000001,"scale":12345678901234567e-15}'
    expect(preserveItemIntegers(source)).toBe(source)
    expect(preserveItemIntegers(null)).toBeNull()
    expect(preserveItemIntegers({ id: 42 })).toEqual({ id: 42 })
    expect(JSON.parse(preserveItemIntegers('{"resultId":9223372036854775807,"planVersion":9007199254740999}'))).toEqual({
      resultId: '9223372036854775807',
      planVersion: '9007199254740999',
    })
  })
  it('只为物品模块及共享家庭列表安装响应处理，不修改共享转换列表', () => {
    const steps = [JSON.parse]
    for (const url of ['/item', '/item/operations/uuid', '/auth/families', '/itemized', '/other/item/list']) {
      const config = { url, transformResponse: steps }
      prepareItemResponse(config)
      expect(config.transformResponse[0]).toBe(
        url === '/item' || url === '/auth/families' || url.startsWith('/item/') ? preserveItemIntegers : JSON.parse,
      )
    }
    expect(steps).toEqual([JSON.parse])
  })
})
