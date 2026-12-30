// @vitest-environment jsdom
// F103 · 供应商详情头部与四态横幅（对照 SRC pages/SupplierDetail.vue:346-348,354-363,374-391）
// ① 重发门户口令「建过号才给」：0 账号那档改显灰字「主档由供应商自己维护，我方在「信息变更」里确认」，
//    判据与重发弹窗的账号下拉逐字同源 (createdAt ? accountOf(id) : '')，两处不同判就会出现「有钮、点开没号可发」；
// ② 受限 / 临近到期两条横幅无角色条件 (SRC :374,381)——本仓原来挂了 !isSupplier，供应商本人看不到自己的材料到期；
// ③ 首填 / 待确认两态文案照源码 (SRC :354-363)，首填那条带行内「完善我的信息」钮、表单不自动弹；
// ④「有 N 条待你确认」是我方侧那条 (SRC 条件 pendingReq.length && canEdit)，供应商侧不再出本仓自拟的「你已提交 N 条」。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, nextTick, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { router } from '@/router'
import SupplierView from '@/views/supplier/index.vue'
import { SUPPLIERS, accountOf, type ChangeReq, type Supplier } from '@/data/suppliers'

let mounted: { app: VueApp, host: HTMLElement } | null = null
/** 用例改动的种子行 (材料到期日 / changeReqs / createdAt) 用完还原，不污染共享种子与下一条用例 */
const restores: Array<() => void> = []

function unmount(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

async function mountView(supId: string, mode: 'admin' | 'supplier'): Promise<HTMLElement> {
  unmount()
  const app = createApp(SupplierView, { id: supId, mode })
  app.use(createPinia())
  app.use(router)
  const host = document.createElement('div')
  document.body.appendChild(host)
  app.mount(host)
  mounted = { app, host }
  await nextTick()
  await nextTick()
  return host
}

const flat = (host: HTMLElement): string => host.textContent?.replace(/\s+/g, ' ') ?? ''
const hasBtn = (host: HTMLElement, label: string): boolean =>
  [...host.querySelectorAll('button')].some((b) => b.textContent?.trim() === label)
const btnCount = (host: HTMLElement, label: string): number =>
  [...host.querySelectorAll('button')].filter((b) => b.textContent?.trim() === label).length

function sup(id: string): Supplier {
  const s = SUPPLIERS.find((x) => x.id === id)
  if (!s) throw new Error(`种子缺供应商 ${id}`)
  return s
}

function addPendingReq(s: Supplier): void {
  const q: ChangeReq = { id: `f103-${s.id}-${Date.now()}`, at: '2026-09-30 09:00:00', by: '演示对接人', state: '待商务确认', fields: [] }
  s.changeReqs.push(q)
  restores.push(() => {
    const i = s.changeReqs.indexOf(q)
    if (i >= 0) s.changeReqs.splice(i, 1)
  })
}

/** 材料到期日改指定位 (横幅由 MAT_ROWS 现算) */
function setExp(s: Supplier, key: 'creditExp' | 'licenseExp' | 'idExp' | 'legalIdExp', value: string): void {
  const old = s[key]
  s[key] = value
  restores.push(() => { s[key] = old })
}

function setCreatedAt(s: Supplier, value: string): void {
  const old = s.createdAt
  s.createdAt = value
  restores.push(() => { s.createdAt = old })
}

/** 距今 n 天的 YYYY-MM-DD */
function dayFromNow(n: number): string {
  const d = new Date()
  d.setDate(d.getDate() + n)
  const p = (x: number): string => String(x).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

/** 横幅内那颗行内钮: 取含该文案最里层的 div (外层容器也含文案，会连头部那颗一起数进来) */
function inlineBtnInBanner(host: HTMLElement, bannerText: string, label: string): HTMLButtonElement | undefined {
  const nodes = [...host.querySelectorAll('div')].filter((d) => d.textContent?.includes(bannerText))
  const inner = nodes[nodes.length - 1]
  return inner ? [...inner.querySelectorAll('button')].find((b) => b.textContent?.trim() === label) : undefined
}

describe('供应商详情 · 头部与四态横幅 (F103)', () => {
  beforeEach(() => {
    vi.stubGlobal('localStorage', {
      getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
      setItem: () => undefined,
      removeItem: () => undefined,
    })
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    unmount()
    for (const fn of restores.splice(0)) fn()
  })

  /** 页面上现算的横幅/按钮随种子行变动重算: 改完必须 nextTick 再断言 */
  async function tick(): Promise<void> {
    await nextTick()
    await nextTick()
  }

  it('我方侧 · 建过号那档给「重发门户口令」钮，不出灰字', async () => {
    const s = sup('S-0001')
    expect(s.createdAt && accountOf(s.id)).toBeTruthy()
    const host = await mountView('S-0001', 'admin')
    expect(hasBtn(host, '重发门户口令')).toBe(true)
    expect(flat(host)).not.toContain('主档由供应商自己维护')
  })

  it('我方侧 · 0 账号那档不给钮（2026-11-02 提示文案精简：灰字说明句已删）', async () => {
    // S001–S004 = 存量导入档, 演示口径下没开门户账号 (与弹窗账号下拉同一判据, 见 views/suppliers/index.vue acctCount)
    expect(sup('S001').createdAt).toBe('')
    const host = await mountView('S001', 'admin')
    expect(hasBtn(host, '重发门户口令')).toBe(false)
    expect(flat(host)).not.toContain('主档由供应商自己维护')
  })

  it('账号判据两处同源：把 createdAt 补上，钮就回来（弹窗那侧同一步换出账号）', async () => {
    const host = await mountView('S001', 'admin')
    expect(hasBtn(host, '重发门户口令')).toBe(false)
    setCreatedAt(sup('S001'), '2026-09-30 08:00')
    await tick()
    expect(hasBtn(host, '重发门户口令')).toBe(true)
    expect(flat(host)).not.toContain('主档由供应商自己维护')
  })

  it('受限横幅无角色条件：供应商本人也看得到自己哪份材料已过期', async () => {
    const host = await mountView('S004', 'supplier')
    setExp(sup('S004'), 'licenseExp', dayFromNow(-2))
    await tick()
    expect(flat(host)).toContain('该供应商账号已受限')
    expect(flat(host)).toContain('已过期')
    // 受限范围文案对齐实际行为 (B4): 不能进新项目 + 不能发起新结算, 在途照常
    expect(flat(host)).toContain('不能被添加进新项目、不能发起新的结算申请')
    expect(flat(host)).toContain('已在途的结算照常走完')
  })

  it('临近到期横幅同样对供应商本人可见（天数现算）', async () => {
    const host = await mountView('S004', 'supplier')
    setExp(sup('S004'), 'legalIdExp', dayFromNow(5)) // S004 企业档: 材料行并轨后吃 legalIdExp
    await tick()
    expect(flat(host)).toContain('还有 5 天到期')
    // 2026-11-02 提示文案精简: 横幅解释句「提前期内每天提醒」已删, 状态行保留
    expect(flat(host)).not.toContain('提前期内每天提醒')
  })

  it('首填态：待完善的本人看到源码文案 + 行内「完善我的信息」钮，点了才开抽屉', async () => {
    const s = sup('S-0025')
    expect(s.status).toBe('待供应商完善')
    expect(s.changeReqs.some((q) => q.state === '待商务确认')).toBe(false)
    const host = await mountView('S-0025', 'supplier')
    expect(flat(host)).toContain('还没有完善')
    expect(flat(host)).toContain('完善并经我方确认之后才能参与项目与结算')
    expect(flat(host)).not.toContain('正在等待我方确认')
    // 行内那颗是第二颗 (头部主钮同名)：两处在，缺一处就是「一半有一半没有」
    expect(btnCount(host, '完善我的信息')).toBe(2)
    expect(host.querySelector('.fixed.inset-0')).toBeNull()
    const inline = inlineBtnInBanner(host, '还没有完善', '完善我的信息')
    expect(inline).toBeTruthy()
    inline?.dispatchEvent(new Event('click', { bubbles: true }))
    await nextTick()
    expect(host.querySelector('.fixed.inset-0')).toBeTruthy()
  })

  it('待确认态：提交过第一版的待完善档只说「正在等待我方确认」，不出首填那条', async () => {
    const host = await mountView('S-0025', 'supplier')
    addPendingReq(sup('S-0025'))
    await tick()
    expect(flat(host)).toContain('你提交的资料正在等待我方确认，确认后自动生效，不需要重复提交')
    expect(flat(host)).not.toContain('还没有完善')
    expect(flat(host)).not.toContain('你已提交')
  })

  it('两态只属本人侧：我方看同一家待完善档不出这两条，出的是「有 N 条待你确认」', async () => {
    const host = await mountView('S-0025', 'admin')
    addPendingReq(sup('S-0025'))
    await tick()
    expect(flat(host)).not.toContain('正在等待我方确认')
    expect(flat(host)).not.toContain('还没有完善')
    expect(flat(host)).toContain('有 1 条供应商发起的信息变更申请待你确认，见「信息变更」页签')
  })

  it('已完善档：我方收「待你确认」那条，本人不再收本仓自拟的「你已提交 N 条」', async () => {
    const s = sup('S004')
    expect(s.status).toBe('启用')
    const adminHost = await mountView('S004', 'admin')
    addPendingReq(s)
    await tick()
    expect(flat(adminHost)).toContain('待你确认，见「信息变更」页签')
    const selfHost = await mountView('S004', 'supplier')
    await tick()
    expect(flat(selfHost)).not.toContain('你已提交')
    expect(flat(selfHost)).not.toContain('待你确认')
  })

  it('待完善档的我方侧不受本行影响：给重发钮、不给停用位 (SRC statusAct 不含待完善)', async () => {
    const host = await mountView('S-0025', 'admin')
    expect(hasBtn(host, '重发门户口令')).toBe(true)
    expect(hasBtn(host, '停用')).toBe(false)
    expect(hasBtn(host, '启用')).toBe(false)
  })
})
