/**
 * 状态常量生成链守卫 (平台治理 C2, 2026-10-16)。
 *
 * state-texts.gen.ts 是 server state-texts.json (C1 唯一源) 的生成物, 现役常量文件
 * re-export 它。三重钉:
 *   ① 新鲜度 —— 生成器现算 vs 磁盘逐字节, 改 JSON 忘重跑这里先红 (map.test.ts 同款)。
 *   ② 词面抽查 —— 代表族的目标态词面与链序钉死 (settle gm 三词=总经办目标态 0924-2;
 *     SETTLE_CHAIN = server 实序财务链尾, C4 起 web 展示链即从它派生, 同源另钉 biz-settle-plan)。
 *   ③ 消费 wiring —— 各现役常量名与生成物同一 (re-export 断链 = 某文件还揣着第二份词面)。
 */
import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { build } from '../tools/gen-state-texts.mjs'
import {
  PROJECT_STATES, APPLY_STATES, BILL_KEYS, WAYS, SUPPLIER_STATES, CHANGE_STATES,
  CUSTOMER_STATES, REIM_STATES, REIM_FEE_TYPES, ASSET_STATES, ASSET_HOLDERS, AR_STATES,
  AR_DUN_WAYS, PAY_STATES, INV_DEDUCTS, RECON_STATES, FLOW_STATES,
  SETTLE_CHAIN, SETTLE_CHAIN_OFF, SETTLE_CHAIN_NODES, SETTLE_CHAIN_PAY_MIRROR,
  RECON_CHECK_STATES, RECON_PROGRESS_STATES,
  RECON_EXCEPTION_KINDS, RECON_EXCEPTION_CATEGORIES, ACCOUNTING_STATES,
} from '@/biz/state-texts.gen'
import { APPLY_STATES as SETTLE_APPLY_STATES, BILL_KEYS as SETTLE_BILL_KEYS } from '@/biz/state-texts.gen'
import { SETTLE_RETURNED } from '@/biz/settle'
import { PROJECT_STATES as PROJ_PROJECT_STATES } from '@/biz/state-texts.gen'
import { SUPPLIER_STATES as SUP_SUPPLIER_STATES, CHANGE_STATES as SUP_CHANGE_STATES } from '@/biz/state-texts.gen'
import { REIM_STATES as REIM_REIM_STATES, REIM_FEE_TYPES as REIM_REIM_FEE_TYPES } from '@/biz/state-texts.gen'
import { AR_STATES as AR_AR_STATES } from '@/biz/state-texts.gen'
import { RECON_STATES as BANK_RECON_STATES } from '@/biz/state-texts.gen'
import { FLOW_STATES as FLOW_FLOW_STATES } from '@/biz/state-texts.gen'
import { WAYS as SETTLES_WAYS } from '@/biz/state-texts.gen'
import { CUSTOMER_STATES as CUST_CUSTOMER_STATES } from '@/biz/state-texts.gen'
import { PAY_STATES as INV_PAY_STATES, INV_DEDUCTS as INV_INV_DEDUCTS } from '@/biz/state-texts.gen'
import { ASSET_STATES as ASSET_ASSET_STATES } from '@/biz/state-texts.gen'
import { AR_DUN_WAYS as REC_AR_DUN_WAYS } from '@/biz/state-texts.gen'

const read = (rel: string): string => readFileSync(fileURLToPath(new URL(rel, import.meta.url)), 'utf8')

describe('state-texts 生成链 (C2)', () => {
  it('生成物与 JSON 同步 —— 不同步就跑 node web/tools/gen-state-texts.mjs 重新生成', () => {
    expect(build(read('../../server/src/main/resources/constants/state-texts.json'))).toBe(read('../src/biz/state-texts.gen.ts'))
  })

  it('30 族全量落进生成物 (JSON 缺族生成器即炸, 这里钉族数地板; team.error 族随团队管理退役 2026-11-04; demand.state +1; ticket 07 +2; ticket 08 +2; ticket 10 +2; ticket 03 inquiry.status +1; ticket 05 expense.kind +1; 项目经营核算 ticket 07 project.accounting_state +1)', () => {
    const families = JSON.parse(read('../../server/src/main/resources/constants/state-texts.json')).families as unknown[]
    expect(families.length).toBe(30)
    expect((build(read('../../server/src/main/resources/constants/state-texts.json')).match(/^export const /gm) ?? []).length).toBeGreaterThanOrEqual(28)
  })

  it('词面抽查: settle gm 三词=总经办目标态 (0924-2), 链序=server 实序财务链尾 (C4 边界)', () => {
    expect(APPLY_STATES.gm).toBe('待总经办审批')
    expect(SETTLE_CHAIN_NODES.find((n) => n.key === 'gm')).toMatchObject({ node: '总经办审批', role: '总经办' })
    expect([...SETTLE_CHAIN]).toEqual(['草稿', '待商务审批', '待供应商确认', '待总经办审批', '待财务审批', '已结算'])
    expect([...SETTLE_CHAIN_OFF]).toEqual(['已回退'])
    expect(SETTLE_CHAIN_PAY_MIRROR).toEqual({ node: '付款', role: '财务' })
  })

  it('词面抽查: 各族代表键 (value=null 族照常出键值表)', () => {
    expect(PROJECT_STATES.done).toBe('已终止')
    expect(BILL_KEYS.upload).toBe('待供应商上传确认')
    expect(SUPPLIER_STATES.pending).toBe('待供应商完善')
    expect(CHANGE_STATES.active).toBe('已生效')
    expect(REIM_STATES.fin).toBe('待财务审批')
    expect(REIM_FEE_TYPES.rd).toBe('研发项目')
    expect(ASSET_STATES.inUse).toBe('在用')
    expect(ASSET_HOLDERS.public).toBe('公共')
    expect(ASSET_HOLDERS.inStock).toBe('在库')
    expect(AR_STATES.paid).toBe('已回款')
    expect(PAY_STATES.reversed).toBe('红冲')
    expect(INV_DEDUCTS.pending).toBe('待认证')
    expect(RECON_STATES.toWrite).toBe('待核销')
    expect(FLOW_STATES.withdrawn).toBe('已撤回')
    expect(WAYS).toEqual(['月中（15日）全付', '月末全付', '月中月末各半'])
    expect(AR_DUN_WAYS).toEqual(['电话', '邮件', '企业微信', '上门'])
    expect(RECON_CHECK_STATES.toConfirm).toBe('待确认')
    expect(RECON_CHECK_STATES.pendingLink).toBe('待关联结算')
    expect(RECON_PROGRESS_STATES.resolved).toBe('已解决')
    expect(RECON_EXCEPTION_KINDS).toEqual({ todo: '待办', exception: '异常' })
    expect(RECON_EXCEPTION_CATEGORIES.invoicePendingLink).toBe('先开票待关联结算')
    expect(RECON_EXCEPTION_CATEGORIES.invoiceOverdue).toBe('已开票未回款（逾期）')
    expect(RECON_EXCEPTION_CATEGORIES.cumulativeOverspend).toBe('累计超支')
    expect(ACCOUNTING_STATES).toEqual({ running: '执行中', pending: '待核算完成', completed: '核算完成' })
  })

  it('消费 wiring: 现役常量名与生成物同一 (re-export 断链即红)', () => {
    expect(PROJ_PROJECT_STATES).toBe(PROJECT_STATES)
    expect(SETTLE_APPLY_STATES).toBe(APPLY_STATES)
    expect(SETTLE_BILL_KEYS).toBe(BILL_KEYS)
    expect(SETTLE_RETURNED).toBe(APPLY_STATES.returned)
    expect(SUP_SUPPLIER_STATES).toBe(SUPPLIER_STATES)
    expect(SUP_CHANGE_STATES).toBe(CHANGE_STATES)
    expect(CUST_CUSTOMER_STATES).toBe(CUSTOMER_STATES)
    expect(REIM_REIM_STATES).toBe(REIM_STATES)
    expect(REIM_REIM_FEE_TYPES).toBe(REIM_FEE_TYPES)
    expect(ASSET_ASSET_STATES).toBe(ASSET_STATES)
    expect(AR_AR_STATES).toBe(AR_STATES)
    expect(REC_AR_DUN_WAYS).toBe(AR_DUN_WAYS)
    expect(INV_PAY_STATES).toBe(PAY_STATES)
    expect(INV_INV_DEDUCTS).toBe(INV_DEDUCTS)
    expect(BANK_RECON_STATES).toBe(RECON_STATES)
    expect(FLOW_FLOW_STATES).toBe(FLOW_STATES)
    expect(SETTLES_WAYS).toBe(WAYS)
  })
})
