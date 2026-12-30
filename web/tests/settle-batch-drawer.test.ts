// @vitest-environment jsdom
// 主站批次抽屉契约 (计划档 §3.1): W4 页脚按状态/权限出钮 · W6 商务聚合按周期分块 (PM/门户零块) ·
// W7 待供应商确认确认徽标/进度/管理员代确认 · W8 历史分叉批警示且只留关闭 · W10 mock 整批同落 + API 写后重拉。
import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import ApprovalFlow from '@/components/ApprovalFlow.vue'
import { PROJECTS, type Project } from '@/data/projects'
import { SETTLE_APPLIES, SETTLE_BILLS, passApply, rejectApply, resubmitApplyBatch } from '@/data/settles'
import type { SettleApply, SettleStep } from '@/data/settles'
import {
  applyBatchKey,
  batchApplyFlow,
  batchLabel,
  confirmProgress,
  groupApplyBatches,
} from '@/biz/settleBatch'
import { useAuthStore } from '@/stores/auth'
import { flushPromises } from './helpers/flushPromises'

const ADMIN = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'], can: [] as string[] }
const PM = { user: 'shen', name: '沈枭雄', role: '项目经理', can: ['settle.apply'] }
const OTHER = { user: 'li', name: '李四', role: '项目经理', can: ['settle.apply'] }
const BIZ = { user: 'bai', name: '白慧娟', role: '商务专员', can: [] as string[] }

const SEED = SETTLE_APPLIES.map((a) => ({ ...a }))
function seed(rows: SettleApply[]): void {
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...rows.map((r) => ({ ...r })))
}
afterAll(() => { SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...SEED) })
beforeEach(() => { document.body.innerHTML = '' })
afterEach(() => { document.body.innerHTML = ''; localStorage.removeItem('oa-copy.session') })

function mk(id: string, over: Partial<SettleApply> = {}): SettleApply {
  return {
    id, at: '2026-12-08 10:00', pm: '沈枭雄', sup: 'S001', supplierName: '成都云标数据服务有限公司',
    proj: 'PRJ-D101', month: '2026-12', payMonth: '2027-01', payer: '镇江嘉创', way: '月末全付',
    state: '待商务审批', ver: 1, note: '', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.9, amount: 90, coef: 100, bonus: 0, note: '' }],
    ...over,
  } as SettleApply
}
function batch(over: Partial<SettleApply> = {}): SettleApply[] {
  return [
    mk('SA-2612-101', { batch: 'BT-202612-001', sup: 'S001', supplierName: '成都云标数据服务有限公司', ...over }),
    mk('SA-2612-102', { batch: 'BT-202612-001', sup: 'S002', supplierName: '西安数联标注科技有限公司', month: '2026-11', ...over }),
  ]
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

type M = { app: App, el: HTMLDivElement, emit: (name: string) => number }
async function mountModal(props: Record<string, unknown>, account: Record<string, unknown> = ADMIN): Promise<M> {
  const pinia = createPinia()
  setActivePinia(pinia)
  useAuthStore().adopt(account as never)
  const calls: string[] = []
  const app = createApp(SettleDetailModal as never, {
    ...props,
    onPass: () => calls.push('pass'),
    onReject: () => calls.push('reject'),
    onForceReturn: () => calls.push('forceReturn'),
    onSubmit: () => calls.push('submit'),
    onEdit: () => calls.push('edit'),
    onEditDraft: () => calls.push('editDraft'),
    onDel: () => calls.push('del'),
    onWithdraw: () => calls.push('withdraw'),
  })
  app.use(pinia)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await tick()
  return { app, el, emit: (name) => calls.filter((c) => c === name).length }
}
function teardown(m: M): void {
  m.app.unmount()
  m.el.remove()
}
/** 底栏操作按钮词面 (剔除顶栏「打印汇总」与审批条「展开完整轨迹」) */
function btnTexts(m: M): string[] {
  return [...m.el.querySelectorAll('button')]
    .filter((b) => !b.classList.contains('pager-nav') && !b.classList.contains('pager-num') && !b.classList.contains('pager-size'))
    .map((b) => (b.textContent ?? '').trim())
    .filter((t) => Boolean(t) && t !== '打印汇总' && t !== '展开完整轨迹' && t !== '收起完整轨迹' && !/^\d{4}-\d{2}$/.test(t))
}
async function clickBtn(m: M, text: string): Promise<void> {
  const b = [...m.el.querySelectorAll('button')].find((x) => (x.textContent ?? '').trim() === text)
  if (!b) throw new Error(`找不到按钮「${text}」; 实有: ${btnTexts(m).join(' / ')}`)
  b.click()
  await tick()
}
const countOf = (s: string, sub: string): number => s.split(sub).length - 1

describe('biz/settleBatch 纯函数', () => {
  it('groupApplyBatches: 批内单号升序 / 批序按各批最新一张入参位次 / 合计与去重 / 分叉 uniform=false', () => {
    const rows = [
      mk('SA-2612-102', { batch: 'BT-202612-001', month: '2026-12', sup: 'S002', supplierName: '西安数联标注科技有限公司' }),
      mk('SA-2612-101', { batch: 'BT-202612-001', month: '2026-11', payMonth: '2027-01' }),
      mk('SA-2612-090'),
    ]
    const gs = groupApplyBatches(rows)
    expect(gs.map((g) => g.key)).toEqual(['BT-202612-001', 'SA-2612-090'])
    expect(gs[0]!.rows.map((r) => r.id)).toEqual(['SA-2612-101', 'SA-2612-102'])
    expect(gs[0]!.sups).toEqual(['成都云标数据服务有限公司', '西安数联标注科技有限公司'])
    expect(gs[0]!.months).toEqual(['2026-12', '2026-11'])
    expect(gs[0]!.payMonths).toEqual(['2027-01'])
    expect(gs[0]!.total).toBe(180)
    expect(gs[0]!.state).toBe('待商务审批')
    expect(gs[0]!.uniform).toBe(true)
    const fork = groupApplyBatches([mk('SA-1', { batch: 'BT-X', state: '待商务审批' }), mk('SA-2', { batch: 'BT-X', state: '待总经办审批' })])[0]!
    expect(fork.uniform).toBe(false)
    expect(fork.state).toBe('')
  })

  it('applyBatchKey/batchLabel/confirmProgress', () => {
    expect(applyBatchKey({ id: 'SA-1' })).toBe('SA-1')
    expect(applyBatchKey({ id: 'SA-1', batch: 'BT-9' })).toBe('BT-9')
    expect(batchLabel('BT-202612-001')).toBe('申请批次 BT-202612-001')
    expect(batchLabel('SA-2612-011')).toBe('单张申请 SA-2612-011')
    expect(confirmProgress([{ supplierConfirmed: true }, { supplierConfirmed: false }, {}])).toEqual({ confirmed: 1, total: 3 })
  })
})

describe('W4 底栏按状态出钮 (零多余输入框, 可审批态内联意见)', () => {
  const W4_ADMIN = { ...ADMIN, name: '沈枭雄' }
  const cases: Array<[string, string[], boolean]> = [
    ['草稿', ['撤回'.replace('撤回', '编辑'), '删除', '提交', '关闭'], false],
    ['已回退', ['删除', '修改重提', '关闭'], false],
    ['待商务审批', ['撤回', '删除', '驳回', '商务通过'], true],
    ['待供应商确认', ['删除', '驳回', '确认无误'], true],
    ['待总经办审批', ['删除', '驳回', '总经办通过'], true],
    ['待财务审批', ['删除', '驳回', '财务通过'], true],
    ['已结算', ['财务驳回'], true],
  ]
  for (const [state, want, hasOpinion] of cases) {
    it(`${state} → ${want.join('/')} (opinion=${hasOpinion})`, async () => {
      const rows = batch({ state, pm: '沈枭雄' })
      const m = await mountModal({ rows }, W4_ADMIN)
      expect(btnTexts(m)).toEqual(want)
      expect(!!m.el.querySelector('input[type="text"]')).toBe(hasOpinion)
      teardown(m)
    })
  }

  it('单张与多家均保留统一 9 列供应商色块结构; 标题规模胶囊区分 1 家 / 2 家', async () => {
    const single = await mountModal({ rows: [mk('SA-2612-090')] }, W4_ADMIN)
    expect(single.el.textContent).toContain('1 家 · 1 项')
    expect(single.el.querySelector('table.sd-tbl thead th')?.textContent?.trim()).toBe('供应商（分组）')
    expect(single.el.querySelector('tfoot')?.textContent).toContain('申请合计')
    teardown(single)
    const multi = await mountModal({ rows: batch() }, W4_ADMIN)
    expect(multi.el.textContent).toContain('2 家 · 2 项')
    expect(multi.el.querySelector('table.sd-tbl thead th')?.textContent?.trim()).toBe('供应商（分组 · 小计）')
    expect(multi.el.querySelector('tfoot')?.textContent).toContain('本批合计')
    teardown(multi)
  })
})

describe('执行侧合计置底对齐 & 全列间竖线 & 内联意见', () => {
  it('单家主站、多家批次、全状态、只读态、分叉批与门户形态均在 tfoot 纵向对齐总额，且带列间竖线', async () => {
    const single = await mountModal({ rows: [mk('SA-2612-090')] }, ADMIN)
    expect(single.el.querySelector('tfoot')?.textContent).toContain('90.00')
    expect(single.el.querySelectorAll('thead th.border-r').length).toBeGreaterThanOrEqual(8)
    expect(single.el.querySelectorAll('tfoot td.border-r').length).toBeGreaterThanOrEqual(4)
    teardown(single)

    const multiRows = [
      mk('SA-2612-101', {
        batch: 'BT-202612-001',
        sup: 'S001',
        supplierName: '成都云标数据服务有限公司',
        lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1.25, amount: 125, coef: 100, bonus: 10.2, note: '' }],
      }),
      mk('SA-2612-102', {
        batch: 'BT-202612-001',
        sup: 'S002',
        supplierName: '西安数联标注科技有限公司',
        lines: [{ type: '违规归类', unit: '条', stage: '质检', qty: 200, price: 0.6, amount: 120, coef: 90, bonus: -2.7, note: '' }],
      }),
    ]
    for (const state of ['草稿', '待商务审批', '待供应商确认', '待总经办审批', '待财务审批', '已结算', '已回退']) {
      const m = await mountModal({ rows: multiRows.map((r) => ({ ...r, state })) }, ADMIN)
      expect(m.el.querySelector('tfoot')?.textContent, state).toContain('240.50')
      expect(countOf(m.el.textContent ?? '', '本批合计'), state).toBe(1)
      teardown(m)
    }

    const ro = await mountModal({ rows: multiRows, readonly: true }, PM)
    expect(ro.el.querySelector('tfoot')?.textContent).toContain('240.50')
    expect(btnTexts(ro)).toEqual(['关闭'])
    teardown(ro)

    const fork = await mountModal({
      rows: [
        { ...multiRows[0]!, state: '待商务审批' },
        { ...multiRows[1]!, state: '待财务审批' },
      ],
    }, ADMIN)
    expect(fork.el.querySelector('tfoot')?.textContent).toContain('240.50')
    expect(btnTexts(fork)).toEqual(['关闭'])
    teardown(fork)

    const portal = await mountModal({ apply: multiRows[0]!, portal: true }, ADMIN)
    expect(portal.el.querySelector('tfoot')?.textContent).toContain('135.20')
    teardown(portal)
  })
})

describe('页脚权限负例 (后端 resolved.can 纯映射)', () => {
  it('非发起人看待商务批: 不显撤回 (无点也看不到通过/驳回)', async () => {
    const m = await mountModal({ rows: batch({ pm: '沈枭雄' }) }, OTHER)
    expect(btnTexts(m)).toEqual(['关闭'])
    teardown(m)
  })
  it('非发起人持 settle.reject: 显驳回, 不显撤回与商务通过', async () => {
    const m = await mountModal({ rows: batch({ pm: '沈枭雄' }) }, { ...OTHER, can: ['settle.apply', 'settle.reject'] })
    expect(btnTexts(m)).toEqual(['驳回'])
    teardown(m)
  })
  it('不持 settle.reject 的商务: 显商务通过, 不显驳回', async () => {
    const m = await mountModal({ rows: batch() }, { ...PM, can: ['settle.apply', 'settle.bizApprove'] })
    expect(btnTexts(m)).toEqual(['撤回', '商务通过'])
    teardown(m)
  })
  it('待供应商确认: 确认无误仅管理员; 非管理员即使持驳回点也不显确认无误', async () => {
    const rows = batch({ state: '待供应商确认' })
    const nonAdmin = await mountModal({ rows }, { ...PM, can: ['settle.apply', 'settle.reject'] })
    expect(btnTexts(nonAdmin)).toEqual(['驳回'])
    teardown(nonAdmin)
    const admin = await mountModal({ rows }, ADMIN)
    expect(btnTexts(admin)).toEqual(['删除', '驳回', '确认无误'])
    teardown(admin)
  })
  it('删除按钮权限分离: 草稿看 settle.apply, 提交后看 settle.delete', async () => {
    const draftPm = await mountModal({ rows: batch({ state: '草稿' }) }, { ...PM, can: ['settle.apply'] })
    expect(btnTexts(draftPm)).toContain('删除')
    teardown(draftPm)
    const draftDeleter = await mountModal({ rows: batch({ state: '草稿' }) }, { ...PM, can: ['settle.delete'] })
    expect(btnTexts(draftDeleter)).not.toContain('删除')
    teardown(draftDeleter)
    const submittedPm = await mountModal({ rows: batch({ state: '待商务审批', pm: '沈枭雄' }) }, { ...PM, can: ['settle.apply'] })
    expect(btnTexts(submittedPm)).not.toContain('删除')
    teardown(submittedPm)
    const submittedDeleter = await mountModal({ rows: batch({ state: '待财务审批' }) }, { ...PM, can: ['settle.delete'] })
    expect(btnTexts(submittedDeleter)).toEqual(['删除', '关闭'])
    teardown(submittedDeleter)
  })
  it('分叉批只留关闭: 不显示删除', async () => {
    const rows = [mk('SA-2612-201', { batch: 'BT-FORK', state: '待商务审批' }), mk('SA-2612-202', { batch: 'BT-FORK', state: '待财务审批' })]
    const m = await mountModal({ rows }, ADMIN)
    expect(btnTexts(m)).toEqual(['关闭'])
    teardown(m)
  })
  it('挂在用结算单待财务批: 不给直接删除 (须先作废结算单)', async () => {
    const rows = batch({ state: '待财务审批' })
    SETTLE_BILLS.push({
      id: 'SB-GUARD-001', state: '待付款', amount: 180, paidAmount: 0,
      applies: rows.map((r) => r.id),
    } as never)
    try {
      const m = await mountModal({ rows }, ADMIN)
      expect(btnTexts(m)).not.toContain('删除')
      teardown(m)
    } finally {
      const i = SETTLE_BILLS.findIndex((b) => b.id === 'SB-GUARD-001')
      if (i >= 0) SETTLE_BILLS.splice(i, 1)
    }
  })
  it('已结算不持 settle.reject: 只留关闭', async () => {
    const m = await mountModal({ rows: batch({ state: '已结算' }) }, PM)
    expect(btnTexts(m)).toEqual(['关闭'])
    teardown(m)
  })
})

describe('W6 商务聚合按周期胶囊切换 (置于明细表正下方)', () => {
  const proj: Project = { ...(PROJECTS.find((p) => p.id === 'PRJ-D101') as Project), id: 'PRJ-BATCH-T', name: '批次周期测试项目', bizOwners: ['白慧娟'] }
  beforeEach(() => { PROJECTS.push(proj) })
  afterEach(() => {
    const i = PROJECTS.findIndex((p) => p.id === proj.id)
    if (i >= 0) PROJECTS.splice(i, 1)
  })

  it('商务视角: 单条聚合位于主明细表之后，多周期提供降序切换胶囊', async () => {
    const rows = batch({ proj: proj.id })
    const m = await mountModal({ rows }, BIZ)
    const tbl = m.el.querySelector('table.sd-tbl')!
    expect(m.el.textContent).toContain('结算聚合')
    const aggEl = [...m.el.querySelectorAll('div')].find((d) => !d.className.includes('sd-print-surface') && d.textContent?.includes('结算聚合') && d.className.includes('rounded-[10px]'))!
    expect(tbl.compareDocumentPosition(aggEl) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    const monthBtns = [...aggEl.querySelectorAll('button')]
      .map((b) => b.textContent?.trim())
      .filter((t): t is string => !!t && /^\d{4}-\d{2}$/.test(t))
    expect(monthBtns).toEqual(['2026-12', '2026-11'])
    teardown(m)
  })

  it('PM 视角与门户: 零块结算聚合', async () => {
    const rows = batch({ proj: proj.id })
    const pm = await mountModal({ rows }, PM)
    expect(pm.el.textContent).not.toContain('结算聚合')
    teardown(pm)
    const portal = await mountModal({ apply: rows[0]!, portal: true }, PM)
    expect(portal.el.textContent).not.toContain('结算聚合')
    teardown(portal)
  })
})

describe('W7 待供应商确认批的确认徽标与进度', () => {
  it('A 已确认 / B 待确认; 头部状态带 1/2 进度; 管理员点确认无误 emit pass', async () => {
    const rows = [
      mk('SA-2612-101', { batch: 'BT-202612-001', state: '待供应商确认', sup: 'S001', supplierName: '成都云标数据服务有限公司', supplierConfirmed: true }),
      mk('SA-2612-102', { batch: 'BT-202612-001', state: '待供应商确认', sup: 'S002', supplierName: '西安数联标注科技有限公司', supplierConfirmed: false }),
    ]
    const m = await mountModal({ rows }, ADMIN)
    expect(m.el.textContent).toContain('待供应商确认（1/2）')
    const tbodyRows = [...m.el.querySelectorAll('table.sd-tbl tbody tr')]
    expect(tbodyRows[0]!.textContent).toContain('成都云标数据服务有限公司')
    expect(tbodyRows[0]!.textContent).toContain('已确认')
    expect(tbodyRows[1]!.textContent).toContain('西安数联标注科技有限公司')
    expect(tbodyRows[1]!.textContent).toContain('待确认')
    await clickBtn(m, '确认无误')
    expect(m.emit('pass')).toBe(1)
    teardown(m)
  })
})

describe('W8 历史分叉批', () => {
  it('各块显各自状态 + 警示条; 页脚只留关闭', async () => {
    const rows = [
      mk('SA-2612-101', { batch: 'BT-202612-001', state: '待商务审批', sup: 'S001', supplierName: '成都云标数据服务有限公司' }),
      mk('SA-2612-102', { batch: 'BT-202612-001', state: '待供应商确认', sup: 'S002', supplierName: '西安数联标注科技有限公司' }),
    ]
    const m = await mountModal({ rows }, ADMIN)
    expect(m.el.textContent).toContain('批内状态不一致，不可整批操作')
    expect(m.el.textContent).toContain('待商务审批')
    expect(m.el.textContent).toContain('待供应商确认')
    expect(btnTexts(m)).toEqual(['关闭'])
    teardown(m)
  })
})

describe('W10 数据层整批语义', () => {
  it('mock 轨: passApply 待商务 → 同批同起同落; 待供应商确认只标本家, 全批标齐才推进', async () => {
    const rows = batch()
    seed(rows)
    await passApply(SETTLE_APPLIES[0]!)
    expect(SETTLE_APPLIES.map((r) => r.state)).toEqual(['待供应商确认', '待供应商确认'])
    expect(SETTLE_APPLIES.every((r) => r.steps.at(-1)?.node === '商务审批')).toBe(true)

    await passApply(SETTLE_APPLIES[0]!, '张云')
    expect(SETTLE_APPLIES[0]!.supplierConfirmed).toBe(true)
    expect(SETTLE_APPLIES[1]!.supplierConfirmed).toBeFalsy()
    expect(SETTLE_APPLIES.map((r) => r.state)).toEqual(['待供应商确认', '待供应商确认'])
    expect(SETTLE_APPLIES[0]!.steps.filter((s) => s.node === '供应商确认')).toHaveLength(1)

    await passApply(SETTLE_APPLIES[1]!, '李四')
    expect(SETTLE_APPLIES.map((r) => r.state)).toEqual(['待总经办审批', '待总经办审批'])
  })

  it('mock 轨: rejectApply 整批共用意见同落; resubmitApplyBatch 逐行回填并整批重提', async () => {
    const rows = batch({ state: '待财务审批' })
    seed(rows)
    await rejectApply(SETTLE_APPLIES[0]!, '数量不符')
    expect(SETTLE_APPLIES.map((r) => r.state)).toEqual(['已回退', '已回退'])
    expect(SETTLE_APPLIES.map((r) => r.ver)).toEqual([2, 2])
    expect(SETTLE_APPLIES.every((r) => r.note === '数量不符')).toBe(true)

    await resubmitApplyBatch(SETTLE_APPLIES, [
      { month: '2026-12', payMonth: '2027-01', payer: '镇江嘉创', way: '月末全付', note: '改后', lines: [] },
      { month: '2026-11', payMonth: '2027-01', payer: '镇江嘉创', way: '月末全付', note: '改后', lines: [] },
    ])
    expect(SETTLE_APPLIES.map((r) => r.state)).toEqual(['待商务审批', '待商务审批'])
    expect(SETTLE_APPLIES.map((r) => r.month)).toEqual(['2026-12', '2026-11'])
    expect(SETTLE_APPLIES.every((r) => r.note === '改后')).toBe(true)
  })

  it('API 轨: 写后回灌锚行并重拉 settleApplies/mySettleApplies, 兄弟行不滞留旧状态', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'settle')
    const calls: string[] = []
    const envelope = <T,>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, ok: boolean, data: T }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', ok: true, data }) })
    const a = mk('SA-2612-101', { batch: 'BT-202612-001', state: '待商务审批' })
    const b = mk('SA-2612-102', { batch: 'BT-202612-001', state: '待商务审批' })
    const moved = [{ ...a, state: '待供应商确认' }, { ...b, state: '待供应商确认' }]
    const fetchSpy = vi.fn(async (url: string) => {
      calls.push(url)
      if (url.endsWith('/api/settleApplies')) return envelope({ rows: moved, hiddenColumns: {} })
      if (url.endsWith('/api/settleBills')) return envelope({ rows: [], hiddenColumns: {} })
      if (url.endsWith('/api/urgeLogs')) return envelope({ rows: [], hiddenColumns: {} })
      if (url.startsWith('/api/mySettleApplies')) {
        return envelope({ rows: moved, mine: moved.map((r) => r.id), pending: [], allVisible: true })
      }
      if (url.endsWith('/api/settle/pass')) return envelope(moved[0])
      throw new Error(`未预置的 URL: ${url}`)
    })
    vi.stubGlobal('fetch', fetchSpy)
    try {
      const settles = await import('@/data/settles')
      const store = await import('@/data/settleStore')
      await settles.ensureSettlesBoot()
      calls.length = 0
      await settles.passApply(settles.SETTLE_APPLIES[0]!)
      expect(calls.some((u) => u === '/api/settle/pass')).toBe(true)
      expect(calls.filter((u) => u === '/api/settleApplies').length).toBeGreaterThan(0)
      expect(calls.some((u) => u.startsWith('/api/mySettleApplies'))).toBe(true)
      // 兄弟行随重拉同步, 不滞留旧状态 (集合变更不能只看 anchor)
      expect(settles.SETTLE_APPLIES.map((r) => r.state)).toEqual(['待供应商确认', '待供应商确认'])
      expect(store.MY_SETTLE_APPLIES.map((r) => r.state)).toEqual(['待供应商确认', '待供应商确认'])
    } finally {
      vi.unstubAllGlobals()
      vi.resetModules()
      vi.stubEnv('VITE_API_DOMAINS', 'mock')
    }
  })
})

/* ── 唯一时间轴 (计划档 settle-single-flow §3.1 T1–T8 / N1–N5): 主站块内零时间轴, 抽屉底部一张卡 ── */
const A_NAME = '成都云标数据服务有限公司'
const B_NAME = '西安数联标注科技有限公司'

function sstep(node: string, ok: boolean, note = ok ? '确认' : '驳回'): SettleStep {
  return { node, ok, who: '张云', at: '2026-12-09 10:00', role: '供应商', note }
}
/** 时间轴内「供应商确认」那一行 */
function supItem(host: HTMLElement): HTMLElement {
  const hit = [...host.querySelectorAll<HTMLElement>('.afl-item')]
    .find((x) => (x.querySelector('.afl-name')?.textContent ?? '').trim() === '供应商确认')
  if (!hit) throw new Error('找不到「供应商确认」节点行')
  return hit
}
const supNames = (host: HTMLElement): string[] =>
  [...host.querySelectorAll<HTMLElement>('.afl-sup')].map((x) => (x.textContent ?? '').trim())

describe('唯一时间轴: 横向审批条 + 按需展开完整轨迹 (单份唯一)', () => {
  async function expandTrace(m: M): Promise<HTMLElement> {
    await clickBtn(m, '展开完整轨迹')
    return m.el.querySelector<HTMLElement>('.afl')!
  }

  it('T1 待供应商确认 A 已确认 / B 未确认: 横向条标 1/2家, 展开后逐家名字 + ✓ / 灰字, 节点审批中', async () => {
    const rows = [
      mk('SA-2612-101', { batch: 'BT-202612-001', state: '待供应商确认', sup: 'S001', supplierName: A_NAME, supplierConfirmed: true }),
      mk('SA-2612-102', { batch: 'BT-202612-001', state: '待供应商确认', sup: 'S002', supplierName: B_NAME, supplierConfirmed: false }),
    ]
    const m = await mountModal({ rows }, ADMIN)
    expect(m.el.textContent).toContain('3. 供应商确认（1/2家）')
    const fc = await expandTrace(m)
    const node = supItem(fc)
    expect(node.querySelectorAll('.afl-sups')).toHaveLength(1)
    expect([...node.querySelectorAll('.afl-sup.ok')].map((x) => (x.textContent ?? '').trim())).toEqual([`${A_NAME} ✓`])
    expect([...node.querySelectorAll('.afl-sup.wait')].map((x) => (x.textContent ?? '').trim())).toEqual([B_NAME])
    expect(node.classList.contains('cur')).toBe(true)
    expect(node.querySelector('.afl-act')?.textContent).toContain('审批中')
    teardown(m)
  })

  it('T2 全批已确认 (待总经办审批): 供应商确认节点通过, 各家名字带确认人姓名（账号）+ ✓', async () => {
    const steps = [sstep('商务审批', true), { ...sstep('供应商确认', true), acct: 's0012' }]
    const rows = [
      mk('SA-2612-101', { batch: 'BT-202612-001', state: '待总经办审批', sup: 'S001', supplierName: A_NAME, supplierConfirmed: false, steps }),
      mk('SA-2612-102', { batch: 'BT-202612-001', state: '待总经办审批', sup: 'S002', supplierName: B_NAME, supplierConfirmed: false, steps }),
    ]
    const m = await mountModal({ rows }, ADMIN)
    const node = supItem(await expandTrace(m))
    expect(node.querySelector('.afl-act')?.textContent).toContain('通过')
    expect(node.querySelectorAll('.afl-sup.ok')).toHaveLength(2)
    expect(supNames(node)).toEqual([`${A_NAME} · 张云（s0012） ✓`, `${B_NAME} · 张云（s0012） ✓`])
    teardown(m)
  })

  it('T3 单家申请: 审批条在明细表之后, 展开后唯一一条时间轴', async () => {
    const m = await mountModal({ rows: [mk('SA-2612-090')] }, ADMIN)
    const tbl = m.el.querySelector('table.sd-tbl')!
    const fc = await expandTrace(m)
    expect(m.el.querySelectorAll('.afl')).toHaveLength(1)
    expect(fc.querySelectorAll('.afl-item').length).toBeGreaterThan(0)
    expect(tbl.compareDocumentPosition(fc) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    teardown(m)
  })

  it('T4 已回退批: 整窗唯一一份回退意见横幅, 展开后供应商名均灰字无 ✓', async () => {
    const rows = [
      mk('SA-2612-101', { batch: 'BT-202612-001', state: '已回退', note: '数量不符', sup: 'S001', supplierName: A_NAME }),
      mk('SA-2612-102', { batch: 'BT-202612-001', state: '已回退', note: '数量不符', sup: 'S002', supplierName: B_NAME }),
    ]
    const m = await mountModal({ rows }, ADMIN)
    expect(countOf(m.el.textContent ?? '', '已回退到发起人。意见：数量不符')).toBe(1)
    const node = supItem(await expandTrace(m))
    expect(node.querySelectorAll('.afl-sup.ok')).toHaveLength(0)
    expect(supNames(node)).toEqual([A_NAME, B_NAME])
    teardown(m)
  })

  it('T5 历史分叉批: 警示条仍在, 展开后仍只有一条时间轴 (取批内单号最小行推导)', async () => {
    const rows = [
      mk('SA-2612-101', { batch: 'BT-202612-001', state: '待商务审批', sup: 'S001', supplierName: A_NAME }),
      mk('SA-2612-102', { batch: 'BT-202612-001', state: '待供应商确认', sup: 'S002', supplierName: B_NAME, supplierConfirmed: true }),
    ]
    const m = await mountModal({ rows }, ADMIN)
    expect(m.el.textContent).toContain('批内状态不一致，不可整批操作')
    const fc = await expandTrace(m)
    expect(m.el.querySelectorAll('.afl')).toHaveLength(1)
    const node = supItem(fc)
    expect(node.classList.contains('wait')).toBe(true)
    expect(supNames(node)).toEqual([A_NAME, `${B_NAME} ✓`])
    teardown(m)
  })

  it('T6 门户单家已回退: 仅单节点供应商确认 + 回退意见, 无展开完整轨迹钮', async () => {
    const apply = mk('SA-2612-090', { state: '已回退', note: '数量不符' })
    const m = await mountModal({ apply, portal: true }, ADMIN)
    expect(m.el.textContent).toContain('供应商确认')
    expect(m.el.textContent).toContain('已退回我方发起人。意见：数量不符')
    expect(m.el.textContent).not.toContain('展开完整轨迹')
    teardown(m)
  })
})

describe('唯一时间轴: ApprovalFlow 缺省零变化 + 负例', () => {
  it('T7 其它链节点无 sups: role / who / candidates 行照旧, 无空标记容器', async () => {
    const flow = [
      { n: '提交', kind: '业务', role: '申请人', st: 'done', who: '沈枭雄', acct: 'shen', at: '2026-12-08 10:00', note: '' },
      { n: '财务审批', kind: '财务', role: '财务', st: 'cur', who: '', note: '', cands: [{ name: '白慧娟', acct: 'bai' }], candsNote: '' },
      { n: '总经办审批', kind: '业务', role: '总经办', st: 'wait', who: '', note: '', candsNote: '未配置审批人' },
    ]
    const app = createApp(ApprovalFlow as never, { flow })
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await tick()
    const subs = [...el.querySelectorAll('.afl-sub')].map((x) => (x.textContent ?? '').replace(/\s+/g, ' ').trim())
    expect(subs).toEqual([
      '申请人 · 沈枭雄（shen）',
      '财务 · 审批人：白慧娟（bai）',
      '总经办 · 未配置审批人',
    ])
    expect(el.querySelectorAll('.afl-sups')).toHaveLength(0)
    expect(el.querySelectorAll('.afl-sup')).toHaveLength(0)
    app.unmount()
    el.remove()
  })

  it('T8 待商务审批批 (未到供应商确认): 节点状态待审批, 各家名字均灰字无 ✓', async () => {
    const m = await mountModal({ rows: batch({ state: '待商务审批' }) }, ADMIN)
    await clickBtn(m, '展开完整轨迹')
    expect(m.el.querySelectorAll('.afl')).toHaveLength(1)
    const node = supItem(m.el.querySelector<HTMLElement>('.afl')!)
    expect(node.classList.contains('wait')).toBe(true)
    expect(node.querySelector('.afl-act')?.textContent).toContain('待审批')
    expect(node.querySelectorAll('.afl-sup.ok')).toHaveLength(0)
    expect(supNames(node)).toEqual([A_NAME, B_NAME])
    teardown(m)
  })

  it('N1 已回退在驳回轮之前的确认仍算本轮已确认（驳回关前已过节点照常带人）, 驳回后重提新轮旧确认失效', () => {
    const rows = batch({
      state: '已回退',
      note: '数量不符',
      steps: [sstep('商务审批', true), { ...sstep('供应商确认', true), acct: 's0012' }, sstep('财务审批', false, '数量不符')],
    })
    const node = batchApplyFlow(rows, []).find((x) => x.n === '供应商确认')
    expect(node?.sups).toEqual([
      { name: A_NAME, ok: true, who: '张云', acct: 's0012' },
      { name: B_NAME, ok: true, who: '张云', acct: 's0012' },
    ])
    const resubmitted = batch({
      state: '待商务审批',
      steps: [
        sstep('商务审批', true),
        sstep('供应商确认', true),
        sstep('财务审批', false, '数量不符'),
        sstep('PM 提交', true, '修改后重新提交'),
      ],
    })
    expect(batchApplyFlow(resubmitted, []).find((x) => x.n === '供应商确认')?.sups)
      .toEqual([{ name: A_NAME, ok: false, who: '', acct: '' }, { name: B_NAME, ok: false, who: '', acct: '' }])
  })

  it('N2 展开后全窗仍仅 1 条 .afl 时间轴，回退意见仅 1 份', async () => {
    const rows = [
      mk('SA-2612-101', { batch: 'BT-202612-001', state: '已回退', note: '数量不符', sup: 'S001', supplierName: A_NAME }),
      mk('SA-2612-102', { batch: 'BT-202612-001', state: '已回退', note: '数量不符', sup: 'S002', supplierName: B_NAME }),
    ]
    const m = await mountModal({ rows }, ADMIN)
    await clickBtn(m, '展开完整轨迹')
    expect(m.el.querySelectorAll('.afl')).toHaveLength(1)
    expect(countOf(m.el.textContent ?? '', '已回退到发起人。意见：数量不符')).toBe(1)
    teardown(m)
  })

  it('N3 门户形态: 无内部展开轨, 仅显示供应商确认节点', async () => {
    const m = await mountModal({ apply: mk('SA-2612-090', { state: '已回退', note: '数量不符' }), portal: true }, ADMIN)
    expect(m.el.textContent).not.toContain('展开完整轨迹')
    expect(m.el.textContent).toContain('供应商确认')
    teardown(m)
  })

  it('N4 非供应商确认节点不渲染 .afl-sups / .afl-sup 标记', async () => {
    const m = await mountModal({ rows: batch({ state: '待供应商确认' }) }, ADMIN)
    await clickBtn(m, '展开完整轨迹')
    const items = [...m.el.querySelectorAll<HTMLElement>('.afl-item')]
    expect(items.length).toBeGreaterThan(1)
    for (const it of items) {
      if ((it.querySelector('.afl-name')?.textContent ?? '').trim() === '供应商确认') continue
      expect(it.querySelectorAll('.afl-sups')).toHaveLength(0)
      expect(it.querySelectorAll('.afl-sup')).toHaveLength(0)
    }
    teardown(m)
  })

  it('N5 batchApplyFlow rows 为空: 返回 [] 不抛出', () => {
    expect(batchApplyFlow([], [])).toEqual([])
    expect(batchApplyFlow([], null, { bizOwners: ['白慧娟'] })).toEqual([])
  })

  it('N6 供应商确认关被驳: 展开后节点行显示实际驳回人, 不被 sups 标记盖住', async () => {
    const steps = [
      sstep('PM 提交', true, '提交'),
      sstep('商务审批', true, '通过'),
      { ...sstep('供应商确认', false, '数量对不上'), who: '王强', acct: 's0012' },
    ]
    const m = await mountModal({ rows: batch({ state: '已回退', note: '数量对不上', steps }) }, ADMIN)
    await clickBtn(m, '展开完整轨迹')
    const node = supItem(m.el.querySelector<HTMLElement>('.afl')!)
    expect(node.classList.contains('no')).toBe(true)
    expect([...node.querySelectorAll('.afl-sup')].map((x) => (x.textContent ?? '').trim())).toEqual([A_NAME, B_NAME])
    expect((node.querySelector('.afl-sup-reject')?.textContent ?? '')).toContain('王强（s0012）')
    expect(node.querySelector('.afl-act')?.textContent).toContain('已驳回')
    teardown(m)
  })
})
