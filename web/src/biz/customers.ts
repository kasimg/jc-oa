// 客户域显示帮手 (数据源单源刀, 2026-11-07): 客户下拉选项词面单源。
// 词面 = 「简称（客户代号)」, 简称缺省回全称吃 utils/format 的 custShortText 单源;
// 代号缺省回 id (重名/脏数据场景仍能消歧)。原三处散写 (short+code 两处 / name+id 三处) 收编至此,
// 写侧下拉一律走这里, 不许再拼词面。打码档 short/name 喂的是服务端换装后的行 (代号词),
// 本函数不做任何权限判定 (custShortText 同口径)。
import type { Customer } from '@/data/customers'
import { custShortText } from '@/utils/format'

/** 客户下拉选项词面: 「简称（代号)」; 简称空回全称, 代号空回 id */
export function custOptionText(c: Pick<Customer, 'id' | 'code' | 'name' | 'short'>): string {
  const base = custShortText(c.short, c.name)
  const tag = String(c.code).trim() || String(c.id).trim()
  return tag ? `${base}（${tag}）` : base
}
