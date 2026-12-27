import { describe, expect, it } from 'vitest'
import { bookAmount, openingBalance, stepBookAmount, toggleBalanceSign } from './bookMoney'

describe('记账金额与两端原生表单共用的输入口径', () => {
  it('金额上限、分和小数点', () => {
    expect(bookAmount(99999999.99)).toBe(99999999.99)
    expect(bookAmount(' 00．08 ')).toBe(0.08)
    expect(bookAmount('.1')).toBe(0.1)
    expect(bookAmount('15。')).toBe(15)
  })
  it('拒绝被截断、钳位或自动取整的金额', () => {
    for (const raw of [null, '', '0', '00.00', '..2', '1e3', '1.239', '100000000', '-5', '12元', '1,00', Infinity]) {
      expect(bookAmount(raw)).toBeNull()
    }
  })
  it('余额可以留空或为负数，仅允许完整的千分位格式', () => {
    expect(openingBalance(' ')).toBe(0)
    expect(openingBalance('￥－999，999，999，999。99')).toBe(-999999999999.99)
    expect(openingBalance('−.01')).toBe(-0.01)
    expect(openingBalance('+100.00')).toBe(100)
    for (const raw of ['abc', '-', '￥', '1,00', '2.345', '1e+3', '1000000000000', '-+12']) expect(openingBalance(raw)).toBeNull()
  })
  it('符号键保留已经输入的小数和币种标记', () => {
    expect(toggleBalanceSign('')).toBe('-')
    expect(toggleBalanceSign('−')).toBe('')
    expect(toggleBalanceSign('¥+1,200.20')).toBe('¥-1,200.20')
    expect(toggleBalanceSign('￥－0.')).toBe('￥0.')
    expect(toggleBalanceSign('2..0')).toBeNull()
  })
  it('步进按整数分计算，保留最小一分，不修改非法输入', () => {
    expect(stepBookAmount(undefined, 10)).toBe('10.00')
    expect(stepBookAmount('0.01', 100)).toBe('100.01')
    expect(stepBookAmount('8.50', -10)).toBe('0.01')
    expect(stepBookAmount('0.01', -100)).toBeNull()
    expect(stepBookAmount('99999990.00', 10)).toBeNull()
    expect(stepBookAmount('1.234', 100)).toBeNull()
  })
})
