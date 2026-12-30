// 按钮权限刀5-F1: /settle 行级按钮逐节点对号 ——
// · APPLY_PASS_NODE_POINT 与后端 SettleApplyService.gateNode 逐格收点同构 (D2): 商务格 settle.bizApprove /
//   总经办格 settle.approve / 财务格 settle.finApprove; 供应商格归门户不出键, 主站只认管理员 (2026-12-21)。
// · applyRowActs/billRowActs holds 注入按 writeAcl 点过滤, holds 缺省 = 不闸 (mock 轨形态不变)。
// · 报销半边 (canReimReject 与 D2 ReimFlowService.gateNode 同构) 随刀3切片②写端点退役删除。
// 点集对照 writeAcl(permission-policy.json) + seed auth.sql 各角色 points。
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
// mock 轨语义 (biz-settle-list 先例): 缺省(未设置 VITE_API_DOMAINS)=全实 API, 须显式 stub 'mock'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { APPLY_STATES } from '@/biz/state-texts.gen';
import {
  APPLY_PASS_NODE_POINT,
  SETTLE_RETURNED,
  applyRowActs,
  billRowActs,
  canApplyPass,
} from '@/biz/settle'
import type { SettleBill } from '@/data/settles'
import { useAuthStore } from '@/stores/auth'

const ap = (state: string): { state: string } => ({ state })

function mk(state: string, invFiles: { id?: string }[] = []): SettleBill {
  return { state, invFiles } as SettleBill
}
const ks = (acts: { k: string }[]): string[] => acts.map((x) => x.k)
/** seed 各角色点集的结算切片 (auth.sql roleId=2/3/4/5; 2026-12-21 商务补 reject, 2026-12-23 供应商补 reject) */
const SEED = {
  biz: ['settle.apply', 'settle.bizApprove', 'settle.reject'],
  pm: ['settle.apply'],
  supplier: ['settle.confirm', 'settle.reject', 'bill.gen', 'bill.upload'],
  finance: ['settle.finApprove', 'settle.reject', 'settle.pay', 'settle.urge', 'bill.confirm', 'bill.note'],
}

describe('APPLY_PASS_NODE_POINT 节点×点矩阵 (与 gateNode 逐格收点同构)', () => {
  it('商务/总经办/财务三格各对一点, 供应商格无键 (主站不闸), 链外态无键', () => {
    expect(APPLY_PASS_NODE_POINT[APPLY_STATES.biz]).toBe('settle.bizApprove')
    expect(APPLY_PASS_NODE_POINT[APPLY_STATES.gm]).toBe('settle.approve')
    expect(APPLY_PASS_NODE_POINT[APPLY_STATES.fin]).toBe('settle.finApprove')
    expect(APPLY_PASS_NODE_POINT[APPLY_STATES.sup]).toBeUndefined()
    expect(APPLY_PASS_NODE_POINT[APPLY_STATES.draft]).toBeUndefined()
    expect(APPLY_PASS_NODE_POINT[APPLY_STATES.done]).toBeUndefined()
    expect(APPLY_PASS_NODE_POINT[SETTLE_RETURNED]).toBeUndefined()
  })
  it('canApplyPass: 持格点显, 缺格点不显; 供应商格只认管理员 (第三参)', () => {
    const holdsFin = (pt: string): boolean => pt === 'settle.finApprove'
    expect(canApplyPass(APPLY_STATES.fin, holdsFin)).toBe(true)
    expect(canApplyPass(APPLY_STATES.gm, holdsFin)).toBe(false)
    expect(canApplyPass(APPLY_STATES.biz, holdsFin)).toBe(false)
    expect(canApplyPass(APPLY_STATES.sup, (): boolean => false)).toBe(false)
    expect(canApplyPass(APPLY_STATES.sup, (): boolean => false, true)).toBe(true)
  })
})

describe('applyRowActs holds 注入 (申请链行按钮按 writeAcl 点过滤)', () => {
  it('mock 轨形态 (holds 缺省) 全量不变: 待商务审批 = 通过+驳回+撤回', () => {
    expect(ks(applyRowActs(ap(APPLY_STATES.biz)))).toEqual(['pass', 'reject', 'withdraw'])
  })
  it('pm (seed 只持 settle.apply): 草稿=提交、已回退=修改重提; 待商务审批只剩撤回 (通过要 bizApprove、驳回要 reject)', () => {
    const holds = (pt: string): boolean => SEED.pm.includes(pt)
    expect(ks(applyRowActs(ap(APPLY_STATES.draft), holds))).toEqual(['submit'])
    expect(ks(applyRowActs(ap(SETTLE_RETURNED), holds))).toEqual(['edit'])
    expect(ks(applyRowActs(ap(APPLY_STATES.biz), holds))).toEqual(['withdraw'])
  })
  it('商务 (bizApprove + settle.apply + settle.reject): 待商务审批=通过+驳回+撤回 —— 2026-12-21 计划档 §3.3 补商务驳回点', () => {
    const holds = (pt: string): boolean => SEED.biz.includes(pt)
    expect(ks(applyRowActs(ap(APPLY_STATES.biz), holds))).toEqual(['pass', 'reject', 'withdraw'])
  })
  it('财务 (finApprove + settle.reject): 待财务审批=通过+驳回; 已结算只剩财务驳回; 供应商格只认管理员 (第四参)', () => {
    const holds = (pt: string): boolean => SEED.finance.includes(pt)
    expect(ks(applyRowActs(ap(APPLY_STATES.fin), holds))).toEqual(['pass', 'reject'])
    expect(ks(applyRowActs(ap(APPLY_STATES.done), holds))).toEqual(['reject'])
    expect(ks(applyRowActs(ap(APPLY_STATES.sup), holds))).toEqual(['reject'])
    expect(ks(applyRowActs(ap(APPLY_STATES.sup), holds, undefined, true))).toEqual(['pass', 'reject'])
  })
})

describe('billRowActs holds 注入 (结算单行按钮按 writeAcl 点过滤)', () => {
  it('mock 轨形态 (holds 缺省) 全量不变', () => {
    expect(ks(billRowActs(mk('待财务审批')))).toEqual(['download', 'aprOk', 'aprNo'])
  })
  it('财务 (seed role5, 无 bill.upload): 待财务审批=审批通过/退回; 上传材料不出 (bill.upload 是供应商点)', () => {
    const holds = (pt: string): boolean => SEED.finance.includes(pt)
    expect(ks(billRowActs(mk('待财务审批'), holds))).toEqual(['download', 'aprOk', 'aprNo'])
    expect(ks(billRowActs(mk('待供应商上传确认'), holds))).toEqual(['download', 'void'])
    expect(ks(billRowActs(mk('待财务确认'), holds))).toEqual(['download', 'finOk', 'finNo', 'void'])
    expect(ks(billRowActs(mk('待付款'), holds))).toEqual(['download', 'mark', 'fail', 'note', 'void'])
    expect(ks(billRowActs(mk('支付中'), holds))).toEqual(['download', 'mark', 'fail', 'note'])
    expect(ks(billRowActs(mk('支付失败'), holds))).toEqual(['download', 'repay', 'note', 'void'])
  })
  it('供应商 (seed role4: bill.upload/bill.gen): 待供应商上传确认=上传材料并确认; 审批/付款各钮不出', () => {
    const holds = (pt: string): boolean => SEED.supplier.includes(pt)
    expect(ks(billRowActs(mk('待供应商上传确认'), holds))).toEqual(['download', 'upload'])
    expect(ks(billRowActs(mk('待财务审批'), holds))).toEqual(['download'])
  })
})

describe('auth store 真轨形态 (adopt 落 can, 同 proj-edge-point 先例)', () => {
  it('财务会话: 待财务审批申请显通过+驳回, 待总经办申请只剩驳回', () => {
    vi.stubGlobal('localStorage', {
      getItem: () => null,
      setItem: () => undefined,
      removeItem: () => undefined,
    })
    setActivePinia(createPinia())
    const auth = useAuthStore()
    auth.adopt({ user: 'linchuan', name: '林川', role: '财务', can: [...SEED.finance] })
    expect(ks(applyRowActs(ap(APPLY_STATES.fin), auth.hasPoint))).toEqual(['pass', 'reject'])
    expect(ks(applyRowActs(ap(APPLY_STATES.gm), auth.hasPoint))).toEqual(['reject'])
  })
  it('管理员会话 (menus 含 *): 待供应商确认显通过+驳回', () => {
    vi.stubGlobal('localStorage', {
      getItem: () => null,
      setItem: () => undefined,
      removeItem: () => undefined,
    })
    setActivePinia(createPinia())
    const auth = useAuthStore()
    auth.adopt({ user: 'admin', name: '管理员', role: '管理员', menus: ['*'], can: [] })
    expect(auth.isAdminSession()).toBe(true)
    expect(ks(applyRowActs(ap(APPLY_STATES.sup), auth.hasPoint, undefined, auth.isAdminSession()))).toEqual(['pass', 'reject'])
  })
  it('非管理员会话: 待供应商确认只剩驳回', () => {
    vi.stubGlobal('localStorage', {
      getItem: () => null,
      setItem: () => undefined,
      removeItem: () => undefined,
    })
    setActivePinia(createPinia())
    const auth = useAuthStore()
    auth.adopt({ user: 'linchuan', name: '林川', role: '财务', menus: ['settle'], can: [...SEED.finance] })
    expect(auth.isAdminSession()).toBe(false)
    expect(ks(applyRowActs(ap(APPLY_STATES.sup), auth.hasPoint, undefined, auth.isAdminSession()))).toEqual(['reject'])
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })
})
