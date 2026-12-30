// 结算单(bill)状态机单源枚举一致性 (OPT-17, 0924-01 链改五格 + 链外三态, diff-R13 §4 F78) —— SRC 同病前车之鉴:
// SRC biz/settle.js 把 bill 状态机在一处文件里四处各写一遍, 且 billActions 引用了不在
// BILL_STATES 枚举内的态(「已驳回」「支付失败」); 本仓克隆时同样长出三份链表 + 一份弹窗推断。
// 收拢进 src/biz/settle.ts 单源后, 这里钉: 全集⊇链⊇转移表可达态、种子无枚举外态、
// data 再导出与 biz 同引用、三个纯函数(时间线下标/后续文案/流程卡高亮)逐态行为。
import { describe, expect, it, vi } from 'vitest'
// 落库段与种子都是 mock 轨语义: 缺省(未设置 VITE_API_DOMAINS)=全实 API, 须显式 stub 'mock'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  BILL_FINAL, BILL_FIRST, BILL_FLOW, BILL_OFF, BILL_STATES, BILL_TRANSITIONS, BILL_UPLOAD_FROM,
  billFlowActiveState, billNextText, billNodeIdx,
} from '@/biz/settle'
import { SETTLE_BILLS } from '@/data/settles'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

vi.stubGlobal('localStorage', {
  getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
  setItem: () => undefined,
  removeItem: () => undefined,
})

describe('枚举一致性 (SRC billActions 引用枚举外态的前车之鉴)', () => {
  it('BILL_FLOW 是 BILL_STATES 的前缀子集且顺序一致', () => {
    expect(BILL_STATES.slice(0, BILL_FLOW.length)).toEqual([...BILL_FLOW])
  })
  it('全集恰 9 态: 链内 6 + 链外 3 (「支付失败/已驳回/已退回」各有动作入口, 不是纯展示态)', () => {
    expect([...BILL_STATES]).toEqual(['待财务审批', '待供应商上传确认', '待财务确认', '待付款', '支付中', '支付成功', '支付失败', '已驳回', '已退回'])
  })
  it('首态 = 待财务审批(供应商发起后财务在第一格审批), 链外落态各归其位', () => {
    expect(BILL_FIRST).toBe('待财务审批')
    expect(BILL_FLOW[0]).toBe(BILL_FIRST)
    expect(BILL_TRANSITIONS.approve).toEqual({ from: BILL_FIRST, to: '待供应商上传确认' })
    expect(BILL_OFF).toEqual({ back: '已退回', reject: '已驳回', fail: '支付失败' })
    // 驳回的那一轮要能重传: 可上传态 = 链内上传前格 + 已驳回
    expect([...BILL_UPLOAD_FROM]).toEqual(['待供应商上传确认', '已驳回'])
  })
  it('终态 = 链末项, 链内唯一', () => {
    expect(BILL_FLOW.at(-1)).toBe(BILL_FINAL)
    expect(BILL_FLOW.filter((s) => s === BILL_FINAL)).toHaveLength(1)
  })
  it('转移表 from/to 都在全集内, to 恰是链中 from 的下一格', () => {
    for (const t of Object.values(BILL_TRANSITIONS)) {
      expect(BILL_STATES).toContain(t.from)
      expect(BILL_STATES).toContain(t.to)
    }
    const { upload, confirm, pay, payOff } = BILL_TRANSITIONS
    expect(BILL_FLOW[BILL_FLOW.indexOf(BILL_TRANSITIONS.approve.from) + 1]).toBe(BILL_TRANSITIONS.approve.to)
    expect(BILL_FLOW[BILL_FLOW.indexOf(upload.from) + 1]).toBe(upload.to)
    expect(BILL_FLOW[BILL_FLOW.indexOf(confirm.from) + 1]).toBe(confirm.to)
    // V296 分次付款: pay = 待付款→支付中 (链中下一格), payOff = 支付中→终态; 整额付清直落终态由 patch 现算
    expect(BILL_FLOW[BILL_FLOW.indexOf(pay.from) + 1]).toBe(pay.to)
    expect(BILL_FLOW[BILL_FLOW.indexOf(payOff.from) + 1]).toBe(payOff.to)
    expect(payOff.to).toBe(BILL_FINAL)
  })
  it('种子数据没有枚举外状态 (防 billActions 病复发)', () => {
    for (const b of SETTLE_BILLS) expect(BILL_STATES, `${b.id} state=${b.state}`).toContain(b.state)
  })
  it('data/settles 不再转发 biz 名 (2026-10 转发层已拆, 回归即红)', () => {
    const src = readFileSync(fileURLToPath(new URL('../src/data/settles.ts', import.meta.url)), 'utf8')
    expect(src).not.toMatch(/export \{[^}]*\} from '@\/biz\/settle'/)
  })
})

describe('billNodeIdx (详情弹窗时间线下标)', () => {
  it('链内各态给下标 0..5', () => {
    BILL_FLOW.forEach((s, i) => expect(billNodeIdx(s)).toBe(i))
  })
  it('链外态/未知态 -1 (链外停在第几格由视图按 SRC cur 覆盖规则判, 属 F82)', () => {
    expect(billNodeIdx('支付失败')).toBe(-1)
    expect(billNodeIdx('已驳回')).toBe(-1)
    expect(billNodeIdx('已退回')).toBe(-1)
    expect(billNodeIdx('不存在的态')).toBe(-1)
  })
})

describe('billNextText (列表「后续」列, 照原站「后续：财务确认 → 付款」)', () => {
  it('首节点后续四格, 去「待」前缀、终态不计入', () => {
    expect(billNextText('待财务审批')).toBe('后续：供应商上传确认 → 财务确认 → 付款 → 支付中')
    expect(billNextText('待供应商上传确认')).toBe('后续：财务确认 → 付款 → 支付中')
  })
  it('中段只余后格; 支付中与终态已无后续', () => {
    expect(billNextText('待财务确认')).toBe('后续：付款 → 支付中')
    expect(billNextText('待付款')).toBe('后续：支付中')
    expect(billNextText('支付中')).toBe('—')
    expect(billNextText('支付成功')).toBe('—')
  })
  it('链外态 —', () => {
    expect(billNextText('支付失败')).toBe('—')
    expect(billNextText('已驳回')).toBe('—')
    expect(billNextText('已退回')).toBe('—')
  })
})

describe('billFlowActiveState (流程卡高亮)', () => {
  it('集合里最早未完成节点胜出', () => {
    expect(billFlowActiveState(['待财务确认', '待付款'])).toBe('待财务确认')
  })
  it('只含终态或空集 → 空串(无高亮)', () => {
    expect(billFlowActiveState(['支付成功'])).toBe('')
    expect(billFlowActiveState([])).toBe('')
  })
  it('链外态不参与高亮', () => {
    expect(billFlowActiveState(['支付失败', '已驳回'])).toBe('')
    expect(billFlowActiveState(['已驳回', '待财务确认'])).toBe('待财务确认')
  })
})
