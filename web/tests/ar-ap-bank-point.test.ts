// 按钮权限刀5-F3: /ar(7) + /ap(2) + /bank(9) 写入口按 writeAcl 点显隐 ——
// · /ar: 手动录入/录入完成/客户结算单/名称映射(custmap-add|update)=ar.entry、开票=ar.invoice、
//   确认收款=ar.receipt、催收=dunning —— seed 树点 act:ar.entry/ar.invoice/ar.receipt/act:dunning 同名对齐。
// · /ap: 「标记付款结果」族走 markPaid 域路由两端点 (结算 /settle/mark-paid=settle.pay、报销
//   /api/reim/mark-paid=reim.pay) = hasAnyPoint any-of; 工资行本地置态无端点随行不单闸。
// · /bank: 导入流水/手工录入/解析流程/批次确认剔除=bank.import、规则增改启停=bank.rule、
//   核销两入口=flow.match; 树点 act:bank.classify/act:bank.pull 无 writeAcl 端点对应, 不发明闸 (留档)。
// · mock 轨形态不变: can 非数组 hasPoint 恒真 (!AUTH_API_ON)。判定逐钮扫描钉 (照 F2 形态),
//   点集对照 permission-policy.json writeAcl + seed auth.sql。
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
// mock 轨语义 (biz-settle-list 先例): 缺省(未设置 VITE_API_DOMAINS)=全实 API, 须显式 stub 'mock'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { AUTH_API_ON } from '@/data/auth'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')
/** stores/auth hasPoint 同构复算 (store 本体已由 auth-chain 钉过): can 非数组 = 兜底 !AUTH_API_ON */
function hasPointWith(can: string[] | undefined, point: string): boolean {
  if (!Array.isArray(can)) return !AUTH_API_ON
  return can.includes(point)
}

describe('/ar 收款管理 (views/ar/index.vue + CustMapPanel 共用组件)', () => {
  const view = src('views/ar/index.vue')
  it('页头(顶栏动作): 手动录入=ar.entry、开票=ar.invoice (manual-entry/invoice-launch)', () => {
    expect(view).toContain("auth.hasPoint(PT['ar.entry'])")
    expect(view).toContain("auth.hasPoint(PT['ar.invoice'])")
  })
  it('行内: 客户结算单/录入完成=ar.entry (upload-settle/finish-entry), 确认收款=ar.receipt, 催收=dunning (writeAcl 单点)', () => {
    expect(view.match(/auth\.hasPoint\(PT\['ar\.entry'\]\)/g)?.length).toBe(4) // 顶栏手动录入+客户结算单+录入完成+新增映射
    expect(view).toContain('v-if="auth.hasPoint(PT[\'ar.receipt\'])"')
    expect(view.match(/v-if="auth\.hasPoint\(PT\['dunning'\]\)"/g)?.length).toBe(2) // 整理中/已录入两态各一枚
  })
  it('销项发票·新增映射=ar.entry (custmap-add); CustMapPanel 行内编辑同点 (共用 /invoices 同收)', () => {
    expect(view).toContain('@click="custMapRef?.openAdd()"')
    // 刀3批3 迁 OaTable: 行内「编辑」收编 actions 列, ar.entry 闸随 acts 出列判据 (词面 v-if 随壳退役)
    expect(src('components/CustMapPanel.vue')).toContain("auth.hasPoint(PT['ar.entry'])")
  })
})

describe('/ap 付款管理 (views/ap/index.vue + ApPayDetailDrawer 共判据)', () => {
  const view = src('views/ap/index.vue')
  it('批量标记与行内标记付款 = hasAnyPoint(settle.pay, reim.pay) (markPaid 域路由两端点)', () => {
    expect(view).toContain("auth.hasAnyPoint([PT['settle.pay'], PT['reim.pay']])")
    expect(view).toContain('v-if="canMarkPay"')
    // 刀3批4 迁 OaTable: 行内「标记付款」收编 actions 列, r.canMark && canMarkPay 随 acts 出列判据 (词面 v-if 随壳退役)
    expect(view).toContain('r.canMark && canMarkPay')
  })
  it('详情抽屉「标记付款」同一份判据 (双路径同源, settle/reim 双行可标)', () => {
    const d = src('components/ApPayDetailDrawer.vue')
    expect(d).toContain("auth.hasAnyPoint([PT['settle.pay'], PT['reim.pay']])")
    expect(d).toContain('v-if="row && canMarkPay && payGroupOf(row.state) === PAY_GROUPS.pending"')
  })
})

describe('/bank 银行流水 (views/bank/index.vue + 三子面板)', () => {
  it('页头三钮 (导入/手工录入/解析流程) = bank.import (batch-add/flow-add/flow-exclude)', () => {
    const v = src('views/bank/index.vue')
    expect(v).toContain("if (auth.hasPoint(PT['bank.import']))")
    expect(v).toContain("id: 'bank-import'")
    expect(v).toContain("id: 'bank-manual'")
  })
  it('流水行核销 = flow.match (writeoff)', () => {
    // 刀3批3 迁 OaTable: 核销钮走 cell-proj 槽, 行变量随槽名 row (判据词面不变)
    expect(src('views/bank/index.vue')).toContain("row.state === RECON_STATES.toWrite && auth.hasPoint(PT['flow.match'])")
  })
  it('BankBatchPanel 确认落表/剔除 = bank.import (batch-settle); 上传钮迁顶栏同闸', () => {
    const p = src('components/BankBatchPanel.vue')
    // 刀4 卡头退役: 上传 label 迁 /bank 顶栏 useTopbarActions, 面板只余行内确认/剔除组
    expect(p.match(/auth\.hasPoint\(PT\['bank\.import'\]\)/g)?.length).toBe(1)
    const v = src('views/bank/index.vue')
    expect(v).toContain("if (tab.value === 'batch' && auth.hasPoint(PT['bank.import']))")
  })
  it('BankRulesPanel 编辑/启停 = bank.rule (rule-save/rule-toggle); 新增规则钮迁顶栏同闸', () => {
    const p = src('components/BankRulesPanel.vue')
    // 刀4 卡头退役: 新增规则钮迁 /bank 顶栏 useTopbarActions, 面板只余行内操作组
    expect(p.match(/auth\.hasPoint\(PT\['bank\.rule'\]\)/g)?.length).toBe(1)
    const v = src('views/bank/index.vue')
    expect(v).toContain("if (tab.value === 'rules' && auth.hasPoint(PT['bank.rule']))")
  })
  it('BankWriteoffPanel 核销候选 = flow.match; 导出 CSV 纯前端不闸', () => {
    const p = src('components/BankWriteoffPanel.vue')
    // 刀3批3 迁 OaTable: 「候选」收编 actions 列, flow.match 闸随 acts 出列判据 (词面 v-if 随壳退役)
    expect(p).toContain("auth.hasPoint(PT['flow.match'])")
    expect(p).not.toContain("hasPoint('bank")
  })
})

describe('auth store 轨形态 (hasPoint 底座, 与 F2 同构)', () => {
  it('mock 轨 (无 can 字段): 恒真 —— ar/ap/bank 各钮照旧全显', () => {
    expect(hasPointWith(undefined, 'ar.entry')).toBe(true)
    expect(hasPointWith(undefined, 'flow.match')).toBe(true)
  })
  it('真轨商务会话 (seed role2 切片): 持 ar.entry/dunning 显录入催收, 无 ar.invoice/ar.receipt/ap.pay/flow.match', () => {
    const bizCan = ['ar.entry', 'dunning']
    expect(hasPointWith(bizCan, 'ar.entry')).toBe(true)
    expect(hasPointWith(bizCan, 'dunning')).toBe(true)
    expect(hasPointWith(bizCan, 'ar.invoice')).toBe(false)
    expect(hasPointWith(bizCan, 'ar.receipt')).toBe(false)
    expect(hasPointWith(bizCan, 'settle.pay')).toBe(false)
    expect(hasPointWith(bizCan, 'flow.match')).toBe(false)
  })
  it('真轨财务会话 (seed role5 切片): 持 ar.invoice/ar.receipt/ap.pay/bank 全族, 无 ar.entry/dunning', () => {
    const finCan = ['ar.invoice', 'ar.receipt', 'ap.pay', 'bank.pull', 'bank.classify', 'bank.rule', 'bank.import', 'flow.match', 'settle.pay', 'reim.pay']
    for (const pt of finCan) expect(hasPointWith(finCan, pt)).toBe(true)
    expect(hasPointWith(finCan, 'ar.entry')).toBe(false)
    expect(hasPointWith(finCan, 'dunning')).toBe(false)
  })
})
