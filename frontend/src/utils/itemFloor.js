// 与服务端 Integer 一致。忽略超界、缺失和保留的非楼层元数据。
export const isFloorNumber = (value) =>
  (typeof value === 'number' || (typeof value === 'string' && /^-?\d+$/.test(value))) &&
  Number.isInteger(Number(value)) &&
  Number(value) >= -2147483648 &&
  Number(value) <= 2147483647
