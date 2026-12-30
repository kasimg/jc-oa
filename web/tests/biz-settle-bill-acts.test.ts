// 结算单动作面 (diff-R13 §4 25–39, F82) —— 页签② 重建后视图只渲染，判据全在 src/biz/settle.ts:
// 时间线落点(链内 + 链外三态各有落点)、留痕认节点、徽标色、行按钮集、支出归集四支、
// 以及发起结算单按供应商聚合。SRC 把这几样散在 BillChain.vue 的模板里，本仓收进规则层钉住。
import { describe, expect, it, vi } from 'vitest'
// 落库段与种子都是 mock 轨语义: 缺省(未设置 VITE_API_DOMAINS)=全实 API, 须显式 stub 'mock'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  BILL_FINAL, BILL_FLOW, BILL_NODES, BILL_OFF, BILL_STATES,
  billFlow, billMatchLine, billRowActs, billSteps, billTone,
} from '@/biz/settle'
import { SETTLE_BILLS } from '@/data/settles'
import type { SettleBill } from '@/data/settles'

vi.stubGlobal('localStorage', {
  getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
  setItem: () => undefined,
  removeItem: () => undefined,
})

function mk(p: Partial<SettleBill> & { state: string }): SettleBill {
  return {
    id: 'SB-T-001', sup: 'S001', payer: '镇江嘉创', month: '2026-07', payMonth: '2026-07',
    amount: 1000, bonus: 0, mid: 500, end: 500, bank: '工行', acct: '6222',
    applies: ['SA-T-001'], released: [], genAt: '2026-08-01', genBy: '张云', batchNote: '',
    payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-07'],
    supplement: false, ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [],
    ...p,
  } as SettleBill
}

const names = (b: SettleBill): string[] => billFlow(b).map((n) => `${n.n}:${n.st}`)

describe('billFlow 落点 (五节点 + 链外三态各有落点)', () => {
  it('链内四态: 当前位置 = 状态在链里的下标 + 1（「供应商发起」恒为已过）', () => {
    expect(names(mk({ state: '待财务审批' }))).toEqual(
      ['供应商发起:done', '财务审批:cur', '供应商上传材料:wait', '财务确认:wait', '付款:wait'])
    expect(names(mk({ state: '待供应商上传确认' }))).toEqual(
      ['供应商发起:done', '财务审批:done', '供应商上传材料:cur', '财务确认:wait', '付款:wait'])
    expect(names(mk({ state: '待财务确认' })).filter((x) => x.endsWith(':done'))).toHaveLength(3)
    expect(names(mk({ state: '待付款' }))[4]).toBe('付款:cur')
  })
  it('终态 = 五格全过，没有 wait（列表「后续」由此自然为空，不需要特判）', () => {
    const ns = names(mk({ state: BILL_FINAL }))
    expect(ns.every((x) => x.endsWith(':done'))).toBe(true)
    expect(ns.filter((x) => x.endsWith(':wait'))).toHaveLength(0)
  })
  it('链外三态: 已退回标在财务审批、已驳回标在财务确认、支付失败标在付款; 撤回标在供应商发起', () => {
    expect(names(mk({ state: BILL_OFF.back })).find((x) => x.endsWith(':no'))).toBe('财务审批:no')
    expect(names(mk({ state: BILL_OFF.reject })).find((x) => x.endsWith(':no'))).toBe('财务确认:no')
    expect(names(mk({ state: BILL_OFF.fail })).find((x) => x.endsWith(':no'))).toBe('付款:no')
    const withdrawn = mk({
      state: BILL_OFF.back,
      logs: [
        { at: '2026-08-02 10:20', act: '发起结算单', who: '张云', acct: 's001', detail: '' },
        { at: '2026-08-02 10:30', act: '撤回结算单', who: '张云', acct: 's001', detail: '（1 张申请已释放，可重新发起）' },
      ],
    })
    expect(names(withdrawn)).toEqual(['供应商发起:no', '财务审批:wait', '供应商上传材料:wait', '财务确认:wait', '付款:wait'])
  })
  it('链外态只把「卡住的那一格」标 no，其后的格子仍是 wait（SRC 同式）—— 作废单的「后续」因此照链子念', () => {
    for (const s of [BILL_OFF.back, BILL_OFF.reject, BILL_OFF.fail]) {
      const ns = names(mk({ state: s }))
      expect(ns.filter((x) => x.endsWith(':no'))).toHaveLength(1)
      const no = ns.findIndex((x) => x.endsWith(':no'))
      expect(ns.slice(0, no).every((x) => x.endsWith(':done'))).toBe(true)
      expect(ns.slice(no + 1).every((x) => x.endsWith(':wait'))).toBe(true)
    }
  })
  it('链外态的成因文案: 有意见读意见，没意见给一句兜底（不留空格）', () => {
    expect(billFlow(mk({ state: BILL_OFF.back, rejectNote: '打款公司选错' }))[1].note).toBe('打款公司选错')
    expect(billFlow(mk({ state: BILL_OFF.back }))[1].note).toContain('申请已释放')
    expect(billFlow(mk({ state: BILL_OFF.reject, rejectNote: '抬头不一致' }))[3].note).toBe('抬头不一致')
    expect(billFlow(mk({ state: BILL_OFF.fail, payNote: '账户户名不符' }))[4].note).toBe('账户户名不符')
  })
  it('链外态节点显示实际处置人（姓名/账号/时间/动作）', () => {
    const back = billFlow(mk({
      state: BILL_OFF.back,
      rejectNote: '打款公司选错',
      logs: [
        { at: '2026-08-02 10:20', act: '发起结算单', who: '张云', acct: 's001', detail: '' },
        { at: '2026-08-03 09:00', act: '财务审批退回', who: '周敏', acct: 'zhoumin', detail: '打款公司选错（1 张申请已释放，可重新发起）' },
      ],
    }))
    expect(back[1]).toMatchObject({ st: 'no', act: '已退回', who: '周敏', acct: 'zhoumin', at: '2026-08-03 09:00', note: '打款公司选错' })

    const rejected = billFlow(mk({
      state: BILL_OFF.reject,
      rejectNote: '抬头不一致',
      logs: [
        { at: '2026-08-02 10:20', act: '发起结算单', who: '张云', acct: 's001', detail: '' },
        { at: '2026-08-03 09:00', act: '财务审批通过', who: '周敏', acct: 'zhoumin', detail: '' },
        { at: '2026-08-04 10:00', act: '上传材料并确认', who: '张云', acct: 's001', detail: '' },
        { at: '2026-08-05 11:00', act: '财务驳回', who: '王芳', acct: 'wangfang', detail: '抬头不一致（第 1 轮材料已归档）' },
      ],
    }))
    expect(rejected[3]).toMatchObject({ st: 'no', act: '已驳回', who: '王芳', acct: 'wangfang', at: '2026-08-05 11:00', note: '抬头不一致' })
    expect(rejected[2]).toMatchObject({ st: 'done', who: '张云', acct: 's001' })

    const failed = billFlow(mk({
      state: BILL_OFF.fail,
      logs: [
        { at: '2026-08-02 10:20', act: '发起结算单', who: '张云', acct: 's001', detail: '' },
        { at: '2026-08-09 16:20', act: '付款结果', who: '刘洋', acct: 'liuyang', detail: '支付失败：银行退回：账户户名不符' },
      ],
    }))
    expect(failed[4]).toMatchObject({ st: 'no', act: '支付失败', who: '刘洋', acct: 'liuyang', at: '2026-08-09 16:20', note: '银行退回：账户户名不符' })

    const withdrawn = billFlow(mk({
      state: BILL_OFF.back,
      logs: [
        { at: '2026-08-02 10:20', act: '发起结算单', who: '张云', acct: 's001', detail: '' },
        { at: '2026-08-02 10:30', act: '撤回结算单', who: '张云', acct: 's001', detail: '' },
      ],
    }))
    expect(withdrawn[0]).toMatchObject({ st: 'no', act: '已撤回', who: '张云', acct: 's001', at: '2026-08-02 10:30' })
    // 没有撤回留痕的老单：rejectNote 是撤回文案时也落「供应商发起」格
    const legacyWithdraw = billFlow(mk({ state: BILL_OFF.back, rejectNote: '供应商撤回，申请已释放，可重新发起' }))
    expect(legacyWithdraw[0]).toMatchObject({ st: 'no', act: '已撤回' })
  })
  it('枚举外状态（脏数据/后端新增态）落回财务审批，不抛', () => {
    expect(names(mk({ state: '待某个没听过的状态' }))[1]).toBe('财务审批:cur')
  })
  it('节点定义与链对应: 除「供应商发起」外每格有自己的等待态; 支付中与待付款同停「付款」格 (V296)', () => {
    expect(BILL_NODES).toHaveLength(BILL_FLOW.length - 1)
    expect(BILL_NODES.slice(1).map((d) => d.state)).toEqual(BILL_FLOW.slice(0, 4))
    expect(names(mk({ state: '支付中' }))[4]).toBe('付款:cur')
  })
})

describe('billSteps (留痕里按动作认节点)', () => {
  it('五格按节点顺序排满，「供应商发起」取 genBy/genAt', () => {
    const st = billSteps(mk({ state: '待付款' }))
    expect(st.map((x) => x.node)).toEqual(BILL_NODES.map((d) => d.n))
    expect(st[0]).toMatchObject({ who: '张云', at: '2026-08-01' })
  })
  it('认得出的动作各归其位，认不出的（退回/驳回/重发）不污染判定', () => {
    const st = billSteps(mk({
      state: '待付款',
      logs: [
        { at: '2026-08-02 09:00', who: '周敏', act: '财务审批通过', detail: '' },
        { at: '2026-08-03 09:00', who: '张云', act: '上传材料并确认', detail: '' },
        { at: '2026-08-04 09:00', who: '王敏', act: '财务确认', detail: '' },
        { at: '2026-08-05 09:00', who: '周敏', act: '财务审批退回', detail: '不该出现在链上' },
      ] as SettleBill['logs'],
    }))
    expect(st[1]).toMatchObject({ who: '周敏', at: '2026-08-02 09:00' })
    expect(st[2].who).toBe('张云')
    expect(st[3].who).toBe('王敏')
    expect(st[4].who).toBe('')
  })
  it('同一节点过两次（驳回后重传）以最后一轮为准 —— 本仓 logs 时间正序', () => {
    const st = billSteps(mk({
      state: '待财务确认',
      logs: [
        { at: '2026-08-03 09:00', who: '张云', act: '上传材料并确认', detail: '' },
        { at: '2026-08-06 09:00', who: '张云', act: '上传材料并确认', detail: '' },
      ] as SettleBill['logs'],
    }))
    expect(st[2].at).toBe('2026-08-06 09:00')
  })
  it('真种子: 每张单的留痕都能落到节点上，且「已过」不含未来时点', () => {
    for (const b of SETTLE_BILLS) {
      const st = billSteps(b)
      expect(st).toHaveLength(5)
      expect(st[0].who).toBe(b.genBy)
      const doneN = billFlow(b as SettleBill).filter((n) => n.st === 'done').length
      expect(st.filter((x) => x.who).length).toBeLessThanOrEqual(doneN)
    }
  })
})

describe('billTone (徽标色)', () => {
  it('九态全覆盖: 终态绿、三个链外落态红、待付款/支付中蓝、其余橙', () => {
    expect(billTone(BILL_FINAL)).toBe('up')
    expect([BILL_OFF.back, BILL_OFF.reject, BILL_OFF.fail].map(billTone)).toEqual(['down', 'down', 'down'])
    expect(billTone('待付款')).toBe('info')
    expect(billTone('支付中')).toBe('info')
    expect(['待财务审批', '待供应商上传确认', '待财务确认'].map(billTone)).toEqual(['warn', 'warn', 'warn'])
  })
  it('枚举外状态落 warn，不落 undefined（模板 :class 拿到 undefined 会掉样式）', () => {
    expect(BILL_STATES.every((s) => billTone(s))).toBe(true)
    expect(billTone('没听过')).toBe('warn')
  })
})

describe('billRowActs (行按钮集, 去角色闸)', () => {
  const ks = (b: SettleBill): string[] => billRowActs(b).map((x) => x.k)
  it('每态主按钮 ≤1 —— 两个 primary 等于告诉不出该点哪个', () => {
    for (const s of [...BILL_STATES, '']) {
      const acts = billRowActs(mk({ state: s }))
      expect(acts.filter((x) => x.primary).length).toBeLessThanOrEqual(1)
    }
  })
  it('四关各给对的动作: 审批给通过+退回、上传给传材料、确认给确认+驳回、付款给登记+标失败 (V296)', () => {
    expect(ks(mk({ state: '待财务审批' }))).toEqual(['download', 'aprOk', 'aprNo'])
    expect(ks(mk({ state: '待供应商上传确认' }))).toEqual(['download', 'upload', 'void'])
    expect(ks(mk({ state: '待财务确认' }))).toEqual(['download', 'finOk', 'finNo', 'void'])
    expect(ks(mk({ state: '待付款' }))).toEqual(['download', 'mark', 'fail', 'note', 'void'])
    expect(ks(mk({ state: '支付中' }))).toEqual(['download', 'mark', 'fail', 'note'])
    expect(billRowActs(mk({ state: '待付款' })).find((x) => x.k === 'mark')?.t).toBe('登记付款')
  })
  it('已驳回那一格的话术是「重新上传并确认」（不是第一次上传那套）', () => {
    const a = billRowActs(mk({ state: BILL_OFF.reject }))
    expect(a.find((x) => x.k === 'upload')?.t).toBe('重新上传并确认')
    expect(billRowActs(mk({ state: '待供应商上传确认' })).find((x) => x.k === 'upload')?.t).toBe('上传材料并确认')
  })
  it('支付失败：重新发起付款 + 备注，净已付为零可作废；支付成功只剩备注', () => {
    expect(ks(mk({ state: BILL_OFF.fail }))).toEqual(['download', 'repay', 'note', 'void'])
    expect(ks(mk({ state: BILL_OFF.fail, paidAmount: 50 }))).toEqual(['download', 'repay', 'note'])
    expect(ks(mk({ state: BILL_FINAL }))).toEqual(['download', 'note'])
  })
  it('下载发票只在真有发票文件时出现（没附件的按钮点下去只有一句报错）', () => {
    expect(ks(mk({ state: BILL_FINAL }))).not.toContain('invoices')
    expect(ks(mk({ state: BILL_FINAL, invFiles: [{ id: 'inv-1', name: 'a.pdf', size: 1, type: 'application/pdf', at: '', by: '' }] }))).toContain('invoices')
  })
  it('已退回只剩下载（单子作废，申请已释放回供应商那边重新发起）', () => {
    expect(ks(mk({ state: BILL_OFF.back }))).toEqual(['download'])
  })
  it('真种子每张单都有「详情」之外的落点：动作集非空且键唯一', () => {
    for (const b of SETTLE_BILLS) {
      const acts = billRowActs(b as SettleBill)
      expect(acts.length).toBeGreaterThan(0)
      expect(new Set(acts.map((x) => x.k)).size).toBe(acts.length)
    }
  })
})

describe('billMatchLine (支出归集: 标了已付 ≠ 进了看板)', () => {
  const applies = [{ id: 'SA-T-001', proj: 'PRJ-D101' }]
  const projNameOf = (id: string): string => (id === 'PRJ-D101' ? '快手三期标注' : id)
  it('有全额核销流水 → 已核销 全额，并把项目归属写出来', () => {
    const r = billMatchLine(mk({ state: BILL_FINAL }), [{ writeOffTo: 'SB-T-001', state: '已核销', amount: 1000 }], applies, projNameOf)
    expect(r.badge).toBe('已核销 全额')
    expect(r.text).toContain('快手三期标注')
  })
  it('部分核销 → 「已核销 部分」，金额两个数都在（财务要能看出还差多少）', () => {
    const r = billMatchLine(mk({ state: BILL_FINAL }), [{ writeOffTo: 'SB-T-001', state: '已核销', amount: 400 }], applies, projNameOf)
    expect(r.badge).toBe('已核销 部分')
    expect(r.text).toContain('400.00')
    expect(r.text).toContain('1,000.00')
  })
  it('核销到别的单上的流水不算（按 writeOffTo 精确匹配单号）', () => {
    const r = billMatchLine(mk({ state: BILL_FINAL }), [{ writeOffTo: 'SB-OTHER', state: '已核销', amount: 1000 }], applies, projNameOf)
    expect(r.badge).toBe('已付款 · 待核销')
  })
  it('行上 flowMatched 在场优先吃 (看板后台化: 服务端经 fin 窗口按单下发), flows 空也不假显待核销', () => {
    // 非名单角色 BANK_FLOWS 为空, 本地扫恒 0 → 曾假显「已付款 · 待核销」; 后台合计 400 直出
    const r = billMatchLine(mk({ state: BILL_FINAL }), [], applies, projNameOf, 400)
    expect(r.badge).toBe('已核销 部分')
    expect(r.text).toContain('400.00')
    // 未带行字段 (mock 轨缺键) 回落本地扫, 原语义不变
    expect(billMatchLine(mk({ state: BILL_FINAL }), [], applies, projNameOf, null).badge).toBe('已付款 · 待核销')
  })
  it('四支各归其位: 已付未核销 / 在途 / 未进付款 / 已核销', () => {
    expect(billMatchLine(mk({ state: BILL_FINAL }), [], applies, projNameOf).badge).toBe('已付款 · 待核销')
    expect(billMatchLine(mk({ state: '待付款' }), [], applies, projNameOf).badge).toBe('在途支出')
    expect(billMatchLine(mk({ state: '待财务审批' }), [], applies, projNameOf).badge).toBe('')
    expect(billMatchLine(mk({ state: BILL_FINAL }), [{ writeOffTo: 'SB-T-001', state: '整理中', amount: 1000 }], applies, projNameOf).badge).toBe('已付款 · 待核销')
  })
})
