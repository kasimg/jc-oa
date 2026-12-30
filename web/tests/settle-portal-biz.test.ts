// 门户（供应商视角）结算词面映射单源测试 —— 计划档 §3.3 F1–F3。
// F1 状态/色档/确认/单节点全表；F2 结算单行与留痕；F3 全部映射输出禁内部词。
import { describe, expect, it } from 'vitest'
import {
  PORTAL_APPLY_STATES, PORTAL_BILL_STATES,
  applyPortalStatus, applyPortalTone, applyPortalConfirm, applyPortalFlow, applyPortalBillLine,
  billPortalStatus, billPortalTone, billPortalHint, billPortalSteps, portalBillLog,
} from '@/biz/settlePortal'
import type { SettleApply, SettleBill } from '@/data/settles'

const ap = (over: Partial<SettleApply> = {}): SettleApply => ({
  id: 'A1', at: '2026-12-22 10:00', pm: 'PM甲', sup: 'S001', proj: 'P1', month: '2026-11',
  payMonth: '2026-12', payer: '镇江嘉创', way: '月中（15日）全付', state: '已结算', ver: 1,
  note: '', steps: [], lines: [], ...over,
} as SettleApply)

const step = (node: string, ok: boolean, who: string, at: string, note = '') =>
  ({ node, ok, who, at, role: '供应商', note, acct: '' })

const bill = (over: Partial<SettleBill> = {}): SettleBill => ({
  id: 'SB-2612-S001', sup: 'S001', payer: '镇江嘉创', month: '2026-11', payMonth: '2026-12',
  amount: 100, bonus: 0, state: '待财务审批', mid: 100, end: 0, bank: '', acct: '', applies: ['A1'],
  released: [], genAt: '2026-12-01', genBy: '供应商', batchNote: '', payNote: '', payNoteLogs: [],
  costAt: '', costNode: '', agreementNo: '', periods: ['2026-11'], supplement: false, ver: 1,
  rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [], ...over,
} as SettleBill)

const INTERNAL_APPLY_STATES = ['草稿', '待商务审批', '待供应商确认', '待总经办审批', '待财务审批', '已结算', '已回退']
const INTERNAL_BILL_STATES = [
  '待财务审批', '待供应商上传确认', '待财务确认', '待付款', '支付中',
  '支付成功', '支付失败', '已驳回', '已退回',
]
const FORBIDDEN_WORDS = [
  '草稿', '待商务审批', '待总经办审批', '待财务审批', '待财务确认', '待供应商确认', '待供应商上传确认',
  'PM 提交', '商务审批', '总经办审批', '财务审批', '财务确认', '财务驳回',
  '成本计入', '生产成本', '外协采购',
]

describe('F1 · 申请五态 / 色档 / 确认 / 单节点', () => {
  it('内部七态与 supplierConfirmed 真假映射到五词；供应商词幂等透传', () => {
    const cases: [string, boolean, string][] = [
      ['草稿', false, '未开始'],
      ['待商务审批', false, '未开始'],
      ['待供应商确认', false, '待确认'],
      ['待供应商确认', true, '已确认'],
      ['待总经办审批', false, '已确认'],
      ['待总经办审批', true, '已确认'],
      ['待财务审批', false, '已确认'],
      ['已结算', false, '已结算'],
      ['已回退', false, '已回退'],
    ]
    for (const [state, supplierConfirmed, want] of cases) {
      expect(applyPortalStatus({ state, supplierConfirmed }), `${state}/${supplierConfirmed}`).toBe(want)
    }
    for (const word of PORTAL_APPLY_STATES) {
      expect(applyPortalStatus({ state: word, supplierConfirmed: false }), `${word}/false`).toBe(word)
      expect(applyPortalStatus({ state: word, supplierConfirmed: true }), `${word}/true`).toBe(word)
    }
    expect(applyPortalStatus({ state: '未知内部态', supplierConfirmed: false })).toBe('未开始')
  })

  it('五态色档逐项一致', () => {
    const want: [string, string][] = [
      ['未开始', 'mute'], ['待确认', 'warn'], ['已确认', 'up'], ['已结算', 'up'], ['已回退', 'down'],
    ]
    for (const [word, tone] of want) expect(applyPortalTone(word), word).toBe(tone)
  })

  it('确认留痕只看最后一条驳回之后的本轮「供应商确认」ok 记录', () => {
    const stale = ap({
      steps: [
        step('供应商确认', false, '旧甲', 't1'),
        step('供应商确认', true, '供应商甲', 't2'),
        step('商务审批', true, '商务乙', 't3'),
        step('供应商确认', false, '驳回丙', 't4'),
      ],
    })
    expect(applyPortalConfirm(stale)).toEqual({ who: '', at: '' })
    const fresh = ap({
      steps: [
        step('供应商确认', true, '旧轮', 't0'),
        step('供应商确认', false, '驳回丙', 't1'),
        step('供应商确认', true, '供应商乙', 't2'),
      ],
    })
    expect(applyPortalConfirm(fresh)).toEqual({ who: '供应商乙', at: 't2' })
    expect(applyPortalConfirm(ap({ steps: [] }))).toEqual({ who: '', at: '' })
  })

  it('重提后旧确认不残留: 待商务审批节点无旧确认人/时间', () => {
    const a = ap({
      state: '待商务审批',
      steps: [
        step('供应商确认', true, '旧确认', 't1'),
        step('供应商确认', false, '驳回丙', 't2', '数量核对有误'),
      ],
    })
    expect(applyPortalFlow(a)[0]).toMatchObject({ st: 'wait', act: '未开始', who: '', at: '' })
  })

  it('底部单节点「供应商确认」四态、动作词与回退意见', () => {
    const cases: [Partial<SettleApply>, string, string, string][] = [
      [{ state: '草稿' }, 'wait', '未开始', ''],
      [{ state: '待供应商确认', supplierConfirmed: false }, 'cur', '待确认', ''],
      [{ state: '待供应商确认', supplierConfirmed: true }, 'done', '已确认', ''],
      [{ state: '已结算' }, 'done', '已确认', ''],
      [{ state: '已回退', note: '数量核对有误' }, 'no', '已回退', '数量核对有误'],
    ]
    for (const [over, st, act, note] of cases) {
      const flow = applyPortalFlow(ap({
        ...over,
        steps: [step('商务审批', true, '忽略', 't0'), step('供应商确认', true, '供应商甲', 't5')],
      }))
      expect(flow).toHaveLength(1)
      expect(flow[0]).toMatchObject({
        n: '供应商确认', kind: '业务', role: '供应商', st, act, who: '供应商甲', at: 't5', note,
      })
    }
    const noConfirm = applyPortalFlow(ap({ state: '未开始', steps: [] }))
    expect(noConfirm[0]).toMatchObject({ who: '', at: '', note: '' })
  })

  it('已回退且有供应商驳回留痕时: 节点显示驳回人/时间与意见', () => {
    const rejected = ap({
      state: '已回退',
      note: '数量核对有误',
      steps: [
        step('供应商确认', true, '旧确认', 't1'),
        step('供应商确认', false, '驳回丙', 't2', '数量核对有误'),
      ],
    })
    expect(applyPortalFlow(rejected)[0]).toMatchObject({
      st: 'no', act: '已回退', who: '驳回丙', at: 't2', note: '数量核对有误',
    })
  })
})

describe('F1 · 结算单九态 / 色档 / 次行 / 三节点', () => {
  it('内部九态映射九词；供应商九词幂等透传', () => {
    const want: [string, string][] = [
      ['待财务审批', '已发起'],
      ['待供应商上传确认', '待上传材料'],
      ['待财务确认', '材料已提交'],
      ['待付款', '待付款'],
      ['支付中', '支付中'],
      ['支付成功', '支付成功'],
      ['支付失败', '支付失败'],
      ['已驳回', '待重新上传'],
      ['已退回', '已退回'],
    ]
    for (const [state, word] of want) expect(billPortalStatus(state), state).toBe(word)
    for (const word of PORTAL_BILL_STATES) expect(billPortalStatus(word), word).toBe(word)
    expect(billPortalStatus('未知内部态')).toBe('已发起')
  })

  it('九态色档逐项一致', () => {
    const want: [string, string][] = [
      ['已发起', 'warn'], ['待上传材料', 'warn'], ['材料已提交', 'warn'],
      ['待付款', 'info'], ['支付中', 'info'],
      ['支付成功', 'up'],
      ['支付失败', 'down'], ['待重新上传', 'down'], ['已退回', 'down'],
    ]
    for (const [word, tone] of want) expect(billPortalTone(word), word).toBe(tone)
    for (const state of INTERNAL_BILL_STATES) {
      expect(billPortalTone(state), state).toBe(billPortalTone(billPortalStatus(state)))
    }
  })

  it('九态次行提示（含驳回/退回意见与空意见兜底）', () => {
    const want: [string, string, string][] = [
      ['待财务审批', '待我方受理', '待我方受理'],
      ['待供应商上传确认', '请上传盖章件与发票', '请上传盖章件与发票'],
      ['待财务确认', '待我方确认', '待我方确认'],
      ['待付款', '待我方安排付款', '待我方安排付款'],
      ['支付中', '付款进行中', '付款进行中'],
      ['支付成功', '已完成', '已完成'],
      ['支付失败', '请联系我方对接人核对账户', '请联系我方对接人核对账户'],
      ['已驳回', '我方已驳回：附件模糊', '我方已驳回：—'],
      ['已退回', '退回意见：金额不对', '退回意见：—'],
    ]
    for (const [state, note, empty] of want) {
      const text = note.replace(/^.*：/, '')
      expect(billPortalHint(bill({ state, rejectNote: text })), state).toBe(note)
      expect(billPortalHint(bill({ state, rejectNote: '' })), `${state}/空`).toBe(empty)
    }
  })

  it('三节点固定名称与九态状态序/动作/备注逐项一致', () => {
    const want: Record<string, [string, string, string][]> = {
      已发起: [['done', '完成', ''], ['wait', '等待', ''], ['wait', '等待', '']],
      待上传材料: [['done', '完成', ''], ['cur', '当前', ''], ['wait', '等待', '']],
      材料已提交: [['done', '完成', ''], ['done', '完成', '待我方确认'], ['wait', '等待', '']],
      待付款: [['done', '完成', ''], ['done', '完成', ''], ['cur', '当前', '']],
      支付中: [['done', '完成', ''], ['done', '完成', ''], ['cur', '当前', '']],
      支付成功: [['done', '完成', ''], ['done', '完成', ''], ['done', '完成', '']],
      支付失败: [['done', '完成', ''], ['done', '完成', ''], ['no', '失败', '']],
      待重新上传: [['done', '完成', ''], ['cur', '当前', '需重新上传'], ['wait', '等待', '']],
      已退回: [['done', '完成', ''], ['wait', '等待', '请重新发起'], ['wait', '等待', '']],
    }
    for (const state of PORTAL_BILL_STATES) {
      const steps = billPortalSteps(state)
      expect(steps.map((x) => x.n), state).toEqual(['发起结算单', '上传盖章件与发票', '付款'])
      expect(steps.map((x) => [x.st, x.act, x.note]), state).toEqual(want[state])
    }
    for (const state of INTERNAL_BILL_STATES) {
      expect(billPortalSteps(state), state).toEqual(billPortalSteps(billPortalStatus(state)))
    }
  })
})

describe('F2 · 结算单行文案与操作留痕', () => {
  it('已结算申请无单=待你发起结算单；有单按九态（内部/供应商两轨同词）', () => {
    expect(applyPortalBillLine({ id: 'A1' }, [])).toBe('待你发起结算单')
    expect(applyPortalBillLine({ id: 'A1' }, [bill({ applies: ['A2'] })])).toBe('待你发起结算单')
    const portalLines: Record<string, string> = {
      已发起: '已发起（待我方受理）',
      待上传材料: '待上传材料',
      材料已提交: '材料已提交（待我方确认）',
      待付款: '待付款',
      支付中: '支付中',
      支付成功: '支付成功',
      支付失败: '支付失败',
      待重新上传: '待重新上传',
      已退回: '已退回',
    }
    for (const state of PORTAL_BILL_STATES) {
      expect(applyPortalBillLine({ id: 'A1' }, [bill({ state, applies: ['A1'] })]), state).toBe(portalLines[state])
    }
    for (const state of INTERNAL_BILL_STATES) {
      const mapped = billPortalStatus(state)
      expect(applyPortalBillLine({ id: 'A1' }, [bill({ state })]), state).toBe(portalLines[mapped])
    }
  })

  it('留痕动作映射：内部/供应商/未知动作全表', () => {
    const acts: [string, string][] = [
      ['生成结算单', '已发起'],
      ['发起结算单申请', '已发起'],
      ['发起结算单', '已发起'],
      ['上传材料并确认', '你已上传材料并确认'],
      ['财务审批通过', '我方已受理'],
      ['财务确认', '我方已确认材料'],
      ['财务驳回', '待重新上传'],
      ['财务审批退回', '已退回'],
      ['撤回结算单', '已撤回'],
      ['付款结果', '付款结果'],
      ['登记付款', '付款结果'],
      ['重新发起付款', '重新发起付款'],
      ['某个未知动作', '进度更新'],
    ]
    for (const [raw, want] of acts) {
      expect(portalBillLog({ at: 't1', act: raw, who: '操作人甲', detail: '金额 100 元' }).act, raw).toBe(want)
    }
  })

  it('留痕 who：内部动作收为「我方」，供应商侧动作保留原操作人', () => {
    for (const raw of ['财务审批通过', '财务确认', '财务驳回', '财务审批退回', '付款结果', '登记付款', '重新发起付款', '未知动作']) {
      expect(portalBillLog({ at: 't1', act: raw, who: '内部财务王', detail: '' }).who, raw).toBe('我方')
      expect(portalBillLog({ at: 't1', act: raw, who: '', detail: '' }).who, `${raw}/空`).toBe('')
    }
    for (const raw of ['生成结算单', '发起结算单申请', '发起结算单', '上传材料并确认', '撤回结算单']) {
      expect(portalBillLog({ at: 't1', act: raw, who: '供应商小李', detail: '' }).who, raw).toBe('供应商小李')
    }
  })

  it('留痕 detail 分段剥离内部词与成本科目，保留金额/份数/意见', () => {
    const out = portalBillLog({
      at: '2026-12-22 10:00',
      act: '财务确认',
      who: '财务甲',
      detail: '材料齐全，待财务确认；盖章件 2 份 + 发票 1 张，成本计入「生产成本-项目成本 / 外协采购」；财务驳回原因：财务审批待填补',
    })
    expect(out).toEqual({
      at: '2026-12-22 10:00',
      act: '我方已确认材料',
      who: '我方',
      detail: '材料齐全；盖章件 2 份 + 发票 1 张',
    })
    expect(Object.keys(out).sort()).toEqual(['act', 'at', 'detail', 'who'])
    expect(portalBillLog({ at: 't1', act: '付款结果', who: '财务甲', detail: '支付成功；PM 提交 已归档；实付 50 元' }).detail)
      .toBe('支付成功；实付 50 元')
  })
})

describe('F2 · 后端投影回包已映射词两轨幂等（PB1–PB3）', () => {
  const PROJECTED_WORDS = ['已发起', '你已上传材料并确认', '我方已受理', '我方已确认材料', '待重新上传', '已退回', '已撤回']
  const SUPPLIER_SIDE = new Set(['已发起', '你已上传材料并确认', '已撤回'])

  it('PB1 已投影词原样透传（不为进度更新）、who 安全保留、detail 再清洗', () => {
    for (const word of PROJECTED_WORDS) {
      for (const who of ['我方', '供应商小王', '周敏', '']) {
        const out = portalBillLog({
          at: 't1', act: word, who,
          detail: '待财务审批；盖章件 2 份；成本计入「生产成本 / 外协采购」；财务审批',
        })
        const wantWho = SUPPLIER_SIDE.has(word) ? who : (who ? '我方' : '')
        expect(out, `${word}/${who}`).toEqual({ at: 't1', act: word, who: wantWho, detail: '盖章件 2 份' })
      }
    }
  })

  it('PB2 内部 raw 动作不变：仍按 BILL_LOG_ACT 映射、内部 who 收我方、未知→进度更新', () => {
    const cases: [string, string, string][] = [
      ['财务审批通过', '我方已受理', '我方'],
      ['付款结果', '付款结果', '我方'],
      ['未知动作', '进度更新', '我方'],
      ['未知动作', '进度更新', ''],
    ]
    for (const [raw, wantAct, wantWho] of cases) {
      const who = wantWho ? '财务王' : ''
      expect(portalBillLog({ at: 't1', act: raw, who, detail: '金额 100 元' }), `${raw}/${who}`)
        .toEqual({ at: 't1', act: wantAct, who: wantWho, detail: '金额 100 元' })
    }
  })

  it('PB1 两轨幂等：内部 raw → 已投影词，再过一次 portalBillLog 逐键一致', () => {
    const raws: [string, string, string][] = [
      ['生成结算单', '供应商小李', '已发起'],
      ['发起结算单申请', '供应商小李', '已发起'],
      ['发起结算单', '供应商小李', '已发起'],
      ['上传材料并确认', '供应商小李', '你已上传材料并确认'],
      ['财务审批通过', '周敏', '我方已受理'],
      ['财务确认', '周敏', '我方已确认材料'],
      ['财务驳回', '周敏', '待重新上传'],
      ['财务审批退回', '周敏', '已退回'],
      ['撤回结算单', '供应商小李', '已撤回'],
    ]
    for (const [raw, who, word] of raws) {
      const first = portalBillLog({ at: 't1', act: raw, who, detail: '待财务审批；盖章件 2 份' })
      expect(first.act, raw).toBe(word)
      expect(portalBillLog({ ...first }), raw).toEqual(first)
    }
  })

  it('PB3 已投影词与内部 raw 动作全部输出无内部节点词/内部人名/成本科目', () => {
    const supplierWhoActs = new Set([...SUPPLIER_SIDE, '生成结算单', '发起结算单申请', '发起结算单', '上传材料并确认', '撤回结算单'])
    const acts = [...PROJECTED_WORDS, '生成结算单', '发起结算单申请', '上传材料并确认', '财务审批通过', '财务确认', '财务驳回', '财务审批退回', '撤回结算单', '付款结果', '登记付款', '重新发起付款', '未知动作']
    for (const act of acts) {
      const who = supplierWhoActs.has(act) ? '供应商小李' : '内部审批人赵'
      const out = portalBillLog({
        at: 't1', act, who,
        detail: '待财务审批 财务驳回 成本计入「生产成本 / 外协采购」；金额 100 元',
      })
      const text = JSON.stringify(out)
      expect(FORBIDDEN_WORDS.filter((w) => text.includes(w)), `${act}: ${text}`).toEqual([])
      expect(text, act).not.toContain('内部审批人赵')
    }
  })
})

describe('F3 · 全部映射函数输出禁内部词/内部人名/成本科目', () => {
  const hit = (s: unknown): string[] => {
    const text = typeof s === 'string' ? s : JSON.stringify(s)
    return FORBIDDEN_WORDS.filter((w) => text.includes(w))
  }
  it('申请映射全态输出无禁词', () => {
    for (const state of INTERNAL_APPLY_STATES) {
      for (const supplierConfirmed of [false, true]) {
        const a = ap({ state, supplierConfirmed, note: '待财务审批 财务驳回 成本计入 外协采购' })
        const outputs = [
          applyPortalStatus(a), applyPortalTone(state), applyPortalConfirm(a),
          applyPortalFlow(a), applyPortalBillLine(a, []),
        ]
        for (const out of outputs) expect(hit(out), `${state}/${supplierConfirmed}: ${JSON.stringify(out)}`).toEqual([])
      }
    }
  })

  it('结算单映射全态输出无禁词、内部人名不泄', () => {
    for (const state of INTERNAL_BILL_STATES) {
      const b = bill({ state, rejectNote: '附件模糊，待财务确认；请补发票' })
      const outputs = [
        billPortalStatus(state), billPortalTone(state), billPortalHint(b), billPortalSteps(state),
        applyPortalBillLine({ id: 'A1' }, [b]),
        portalBillLog({
          at: 't1', act: state === '已驳回' ? '财务驳回' : '财务审批通过', who: '内部审批人赵',
          detail: '待财务审批；金额 100 元；财务确认，成本计入「生产成本 / 外协采购」',
        }),
      ]
      for (const out of outputs) {
        expect(hit(out), `${state}: ${JSON.stringify(out)}`).toEqual([])
        expect(JSON.stringify(out), state).not.toContain('内部审批人赵')
      }
    }
  })
})
