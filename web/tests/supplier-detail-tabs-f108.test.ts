// @vitest-environment jsdom
// F108 · 供应商详情其余页签口径（依据 diff-R16 §3, SRC pages/SupplierDetail.vue:100-135,594-620 + biz/daily.js、biz/settle.js）
// 钉四组：
// ① 承接与结算的「已完成量」**由日报派生**（done = baseDone + Σ日报，与后端契约 §5-B 读侧现算同式），
//    不读计价行上存的 done —— 存值与派生读法两处不同源就迟早分叉（历史按供应商日报才会加存值, 汇总单轨后 addDaily 已不动 done）；
// ② 结算申请最新优先取**单号降序**（沿用 biz/settle 那一份 appliesNewestFirst，不再立第二枚 helper）；
//    结算单「支付失败」吃红态（SRC :619-620 —— 失败不是「还没办」，橙点会把要重发的单看成一堆在途）；
//    进了项目但没配计价条目仍出一行「未维护计价明细」；
// ③ 能力标签三区：来源项目附各自标签、申请区给重复项注「（已由项目派生）」、最终区标题全角「（派生 ∪ 申请）」、三处空态各一句；
// ④ 联系人「系统账号」按联系人显示名逐个匹配（页头那枚问「这家有没有账号」、这一列问「这个人有没有账号」），
//    收款账户空态补「没有账户就没法生成付款批次」。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, nextTick, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { router } from '@/router'
import SupplierView from '@/views/supplier/index.vue'
import { PROJECTS, addDaily, derivedCapTags, supplierTagProjects, type DailyEntry, type ProjParty, type Project } from '@/data/projects'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import { FIELD_LABELS, QUAL_ROWS, SUPPLIERS, type Supplier } from '@/data/suppliers'
import { appliesNewestFirst } from '@/biz/settle'
import { capTags } from '@/biz/supplier'
import { dailyDoneMap, partyDoneItems } from '@/biz/daily'
import { supplierPersons } from '@/biz/people'
import { injectSystemBaseline } from './fixtures/system-baseline'

// 账号表出厂恒空 (2026-10-21 演示行清出 src): 「开过号的给账号」两枚用例吃 SYS_ACCOUNTS, 模块顶层灌夹具基线
injectSystemBaseline()

const VIEW = 'src/views/supplier/index.vue'
const src = (p: string): string => readFileSync(join(process.cwd(), p), 'utf8').replace(/\r\n/g, '\n')
// 2026-10-14 巨页拆分: 合同/信息变更/承接/标签四页签抽出, 扫描面=view+四组件并集 (文案单源钉照旧)
// 2026-11-01 巨页续拆: 基础与资质/项目参与记录两页签抽出, 并集追加两新件
// 2026-11-07 假入口清账: 「合同」假台账页签下线, SupplierContractTab 出并集
// 2026-11-18 页面模板统一刀3: 概览签 (KpiStrip+SupplierProfileTab) 抽 SupplierOverviewTab, 并集追加新件
const view = (): string => [VIEW, 'src/components/SupplierChangeTab.vue', 'src/components/SupplierSettleTab.vue', 'src/components/SupplierTagsTab.vue', 'src/components/SupplierProfileTab.vue', 'src/components/SupplierProjLogTab.vue', 'src/views/supplier/SupplierOverviewTab.vue']
  .map((f) => src(f)).join('')

/** 只喂 biz 纯函数用的假项目 (数据由调用方传进来, biz 不 import reactive —— 分层约定) */
function fakeProj(parties: ProjParty[], daily: DailyEntry[]): Project {
  return { id: 'P', name: '假项目', parties, daily } as unknown as Project
}

const item = (type: string, unit: string, done: number, baseDone?: number): { type: string, unit: string, stage: string, ap: number, done: number, baseDone: number | undefined } =>
  ({ type, unit, stage: '标注', ap: 1, done, baseDone })

const daily = (date: string, sup: string, type: string, unit: string, qty: number): DailyEntry =>
  ({ date, sup, by: '管理员', quality: '', items: [{ type, unit, qty }], heads: {} })

let mounted: { app: VueApp, host: HTMLElement } | null = null
const restores: Array<() => void> = []

function unmount(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

async function mountView(supId: string, mode: 'admin' | 'supplier' = 'admin'): Promise<HTMLElement> {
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

/**
 * 点页签。带角标的那枚（「信息变更 1」）innerText 不是纯页签名 ⇒ 用前缀匹配，
 * 并把「点到了」本身钉成断言（F106 探针假红的教训：漏点会让整条用例空跑）。
 */
async function clickTab(host: HTMLElement, name: string): Promise<void> {
  const btn = [...host.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(name))
  expect(btn, `页签「${name}」没找到`).toBeTruthy()
  btn!.dispatchEvent(new Event('click', { bubbles: true }))
  await nextTick()
  await nextTick()
}

const flat = (host: HTMLElement): string => host.textContent?.replace(/\s+/g, ' ') ?? ''
const cells = (tr: HTMLTableRowElement): string[] =>
  [...tr.cells].map((c) => c.textContent?.replace(/\s+/g, ' ').trim() ?? '')

/** 表体里的数据行 (排除 colspan 空态行)；按首列表头认表，避免三张表混在一起 */
function bodyRows(host: HTMLElement, firstTh: string): HTMLTableRowElement[] {
  const table = [...host.querySelectorAll('table')]
    .find((t) => t.querySelectorAll('thead th')[0]?.textContent?.trim() === firstTh)
  expect(table, `找不到首列为「${firstTh}」的表`).toBeTruthy()
  return [...table!.querySelectorAll<HTMLTableRowElement>('tbody tr')].filter((tr) => !tr.querySelector('td[colspan]'))
}

/** 在指定表里按「列索引 + 该列文本」找行 (首列是单号/项目名这种可定位的值) */
function rowWhere(host: HTMLElement, firstTh: string, col: number, text: string): HTMLTableRowElement {
  const tr = bodyRows(host, firstTh).find((r) => cells(r)[col]?.includes(text))
  expect(tr, `「${firstTh}」表里没有第 ${col} 列含「${text}」的行`).toBeTruthy()
  return tr!
}

function sup(id: string): Supplier {
  const s = SUPPLIERS.find((x) => x.id === id)
  if (!s) throw new Error(`种子缺供应商 ${id}`)
  return s
}

function proj(id: string): Project {
  const p = PROJECTS.find((x) => x.id === id)
  if (!p) throw new Error(`种子缺项目 ${id}`)
  return p
}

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

describe('完成量派生 · biz/daily (F108①)', () => {
  it('dailyDoneMap 按「供应商|类型|单位」聚合，跨日期累加，单位不同不互加', () => {
    const p = fakeProj([], [
      daily('2026-09-01', 'S001', '内容审核', '条', 100),
      daily('2026-09-02', 'S001', '内容审核', '条', 50),
      daily('2026-09-02', 'S002', '内容审核', '条', 7),
    ])
    const sums = dailyDoneMap(p)
    expect(sums['S001|内容审核|条']).toBe(150)
    expect(sums['S002|内容审核|条']).toBe(7)
    expect(sums['S001|内容审核|帧']).toBeUndefined()
  })

  it("month 传 'YYYY-MM' 只算该月，不传算全部", () => {
    const p = fakeProj([], [daily('2026-08-31', 'S001', '语音', '条', 9), daily('2026-09-01', 'S001', '语音', '条', 1)])
    expect(dailyDoneMap(p, '2026-09')['S001|语音|条']).toBe(1)
    expect(dailyDoneMap(p)['S001|语音|条']).toBe(10)
  })

  it('「汇总填写」(sup=__ALL__) 的量不进任何一家供应商', () => {
    const p = fakeProj([{ sup: 'S001', items: [item('语音', '条', 0, 10)] }], [daily('2026-09-05', '__ALL__', '语音', '条', 500)])
    expect(partyDoneItems(p.parties[0]!, dailyDoneMap(p))[0]!.done).toBe(10)
  })

  it('partyDoneItems = baseDone + Σ日报；无日报退回 baseDone；缺 baseDone 当 0', () => {
    const sums = { 'S001|A|条': 25 }
    expect(partyDoneItems({ sup: 'S001', items: [item('A', '条', 999, 100)] }, sums)[0]!.done).toBe(125)
    expect(partyDoneItems({ sup: 'S001', items: [item('B', '条', 999, 40)] }, sums)[0]!.done).toBe(40)
    expect(partyDoneItems({ sup: 'S001', items: [item('A', '条', 999)] }, sums)[0]!.done).toBe(25)
  })

  it('同组合重复行只在首行计日报量 —— 平摊是编数，两行都加会把合计翻倍', () => {
    const rows = partyDoneItems({ sup: 'S001', items: [item('A', '条', 0, 10), item('A', '条', 0, 20)] }, { 'S001|A|条': 25 })
    expect(rows.map((r) => r.done)).toEqual([35, 20])
  })

  it('不改入参：计价行上存的 done 一个字不动（派生值只落在返回的副本上）', () => {
    const it = item('A', '条', 999, 10)
    partyDoneItems({ sup: 'S001', items: [it] }, { 'S001|A|条': 5 })
    expect(it.done).toBe(999)
  })

  it('种子全量满足恒等式：派生读法 == 计价行上存的 done（两处不同源就是两个钟）', () => {
    for (const p of PROJECTS) {
      const sums = dailyDoneMap(p)
      for (const q of p.parties) {
        expect(partyDoneItems(q, sums).map((i) => i.done), `${p.id} / ${q.sup}`).toEqual(q.items.map((i) => i.done))
      }
    }
  })

  it('汇总单轨后 addDaily 不再动供应商 done（汇总行不进任何一家, 日报汇总单轨定案8）, 两读法仍相等', async () => {
    const p = proj('PRJ-D101')
    const q = p.parties.find((x) => x.sup === 'S001')!
    const it = q.items.find((x) => x.type === '内容审核')!
    const oldDaily = [...(p.daily ?? [])]
    const oldDone = it.done
    restores.push(() => {
      p.daily = oldDaily
      it.done = oldDone
    })
    await addDaily('PRJ-D101', '2026-09-28', '', [{ type: '内容审核', unit: '条', qty: 1000 }], {}, '')
    expect(it.done).toBe(oldDone)
    expect(partyDoneItems(q, dailyDoneMap(p))[0]!.done).toBe(it.done)
  })
})

describe('结算申请「最新优先」两轨都成立 (F108②)', () => {
  it('按单号降序取，不反转数组：mock 新建走 unshift、API 轨后端本就降序', () => {
    const seed = SETTLE_APPLIES.map((a) => a.id)
    expect(seed).toEqual([...seed].sort((a, b) => a.localeCompare(b)))
    const desc = [...seed].sort((a, b) => b.localeCompare(a))
    // 种子正序 ⇒ 降序即「最新在前」
    expect(appliesNewestFirst(SETTLE_APPLIES).map((a) => a.id)).toEqual(desc)
    // 新建 unshift 到最前：反转会把它翻到末位，降序不会
    const withNew = [{ id: 'SA-2699-999' }, ...SETTLE_APPLIES] as typeof SETTLE_APPLIES
    expect(appliesNewestFirst(withNew)[0]!.id).toBe('SA-2699-999')
    // API 轨（后端已按单号降序下发）输入即输出
    expect(appliesNewestFirst([...SETTLE_APPLIES].reverse()).map((a) => a.id)).toEqual(desc)
  })

  it('不改原数组（列表每次现算，不能把数据层那一行倒过来）', () => {
    const rows = [...SETTLE_APPLIES]
    appliesNewestFirst(rows)
    expect(rows.map((a) => a.id)).toEqual(SETTLE_APPLIES.map((a) => a.id))
  })

  it('视图吃 biz/settle 那一份，不另立第二枚「最新优先」helper（一处算、两处对）', () => {
    const biz = src('src/biz/settle.ts')
    expect(biz).not.toMatch(/export function appliesNewest\b/)
    expect((biz.match(/export function appliesNewestFirst/g) ?? []).length).toBe(1)
    expect(view()).toContain('appliesNewestFirst(')
  })
})

describe('派生标签与账号匹配的单源 (F108③④)', () => {
  it('详情三区与列表页吃同一份 capTags（视图不自己拼并集）', () => {
    expect(view()).toContain('capTags(')
    const derived = derivedCapTags('S001')
    const applied = sup('S001').tags
    expect(capTags(derived, applied)).toEqual([...new Set([...derived, ...applied])])
    // 派生 ∩ 申请 非空：这一枚既是项目标签又是申请标签，才测得出「（已由项目派生）」那句
    expect(derived.filter((t) => applied.includes(t)).length).toBeGreaterThan(0)
  })

  it('来源项目 = 参与项目全集，含无标签那档（PMU446KKY 项目标签为空）', () => {
    const list = supplierTagProjects('S001')
    expect(list.map((p) => p.id)).toContain('PMU446KKY')
    expect(list.find((p) => p.id === 'PMU446KKY')!.tags.length).toBe(0)
    expect(list.find((p) => p.id === 'PRJ-D101')!.tags).toEqual(['短视频', '24h 排班'])
  })

  it('系统账号逐个匹配吃 biz/people 那一份 supplierPersons（页头「有没有账号」与本列「这人有没有账号」是两条）', () => {
    expect(view()).toContain('supplierPersons(')
    expect(supplierPersons('S001').map((a) => a.acct)).toContain('yunbiao')
  })

  it('「法人证件有效期」措辞在数据层一处，行表与字典吃同一份 (2026-10-30 并轨冠「法人」)', () => {
    expect(FIELD_LABELS.idExp).toBe('法人证件有效期')
    expect(QUAL_ROWS.find((r) => r.k === 'idExp')!.label).toBe(FIELD_LABELS.idExp)
  })
})

describe('承接与结算 页签 DOM (F108①②)', () => {
  it('已完成量出派生值、应付 = 完成量 × 当前生效区间价', async () => {
    const host = await mountView('S001')
    await clickTab(host, '承接与结算')
    const c = cells(rowWhere(host, '项目', 3, '内容审核'))
    expect(c[2]).toBe('标注')
    expect(c[3]).toBe('内容审核 · 条')
    expect(c[4]).toBe('0.90')
    expect(c[5]).toBe('186,000 条')
    expect(c[6]).toBe('167,400.00')
  })

  it('只认日报不认存值：往数据里插一条日报（不经过 addDaily），这一格跟着长', async () => {
    const p = proj('PRJ-D101')
    const old = [...(p.daily ?? [])]
    restores.push(() => { p.daily = old })
    const host = await mountView('S001')
    await clickTab(host, '承接与结算')
    // 计价行上存的 done 仍是 186,000；只有派生读法会给出 187,000
    expect(p.parties.find((x) => x.sup === 'S001')!.items[0]!.done).toBe(186000)
    p.daily!.unshift(daily('2026-09-28', 'S001', '内容审核', '条', 1000))
    await nextTick()
    await nextTick()
    const c = cells(rowWhere(host, '项目', 3, '内容审核'))
    expect(c[5]).toBe('187,000 条')
    expect(c[6]).toBe('168,300.00')
  })

  it('进了项目但没配计价条目：出一行「未维护计价明细」，三格给 —（不是整行消失）', async () => {
    const p = proj('PRJ-D105')
    const q = p.parties.find((x) => x.sup === 'S001')!
    const old = [...q.items]
    restores.push(() => { q.items.splice(0, q.items.length, ...old) })
    q.items.splice(0, q.items.length)
    const host = await mountView('S001')
    await clickTab(host, '承接与结算')
    const tr = rowWhere(host, '项目', 3, '未维护计价明细')
    expect(cells(tr)[0]).toContain(p.name)
    expect(cells(tr).slice(4)).toEqual(['—', '—', '—'])
    // 这一行不计入合计：项目参与记录那格的累计已完成量不受它影响
    expect(flat(host)).toContain('未维护计价明细')
  })

  it('结算申请最新优先：首行是单号最大的那张，整列降序', async () => {
    const host = await mountView('S001')
    await clickTab(host, '承接与结算')
    const ids = bodyRows(host, '申请单号').map((r) => cells(r)[0])
    expect(ids[0]).toContain('SA-2612-013')
    expect(ids).toEqual([...ids].sort((a, b) => b.localeCompare(a)))
  })

  it('结算单「支付失败」吃红点，支付成功仍绿、在途橙', async () => {
    const b = SETTLE_BILLS.find((x) => x.sup === 'S001')!
    const old = b.state
    restores.push(() => { b.state = old })
    const host = await mountView('S001')
    await clickTab(host, '承接与结算')
    const dot = (): string => rowWhere(host, '结算单号', 0, b.id)
      .querySelector('span[class*="rounded-full"]')!.className
    b.state = '支付失败'
    await nextTick()
    await nextTick()
    expect(dot()).toContain('bg-down')
    b.state = '支付成功'
    await nextTick()
    await nextTick()
    expect(dot()).toContain('bg-up')
    b.state = '待付款'
    await nextTick()
    await nextTick()
    expect(dot()).toContain('bg-warn')
  })
})

describe('联系人 / 收款账户 页签 DOM (F108④)', () => {
  it('系统账号按联系人显示名逐个匹配：开过号的给账号，没开的给「未开通」', async () => {
    const host = await mountView('S001')
    await clickTab(host, '联系人')
    expect(cells(rowWhere(host, '姓名', 0, '张云'))[5]).toBe('yunbiao')
    expect(cells(rowWhere(host, '姓名', 0, '刘珊'))[5]).toBe('未开通')
  })

  it('收款账户空态句 + 空态行 colspan 跟列数；有账户时换出账户行（2026-11-02 提示文案精简：后果说明句已删；列表控件统一刀3批2 起空态格为 OaTable 统一壳）', async () => {
    const s = sup('S001')
    const old = [...s.accounts]
    restores.push(() => { s.accounts.splice(0, s.accounts.length, ...old) })
    s.accounts.splice(0, s.accounts.length)
    const host = await mountView('S001')
    await clickTab(host, '收款账户')
    expect(flat(host)).toContain('还没有收款账户')
    const td = host.querySelector('td[colspan]')!
    expect(td.getAttribute('colspan')).toBe('7')
    expect(td.className).toContain('py-8') // OaTable 统一空态格 (原手写空态行的 padding:0 内联样式随壳退役)
    s.accounts.push(...old)
    await nextTick()
    await nextTick()
    expect(flat(host)).toContain(old[0].bank)
  })
})

describe('能力标签 页签 DOM (F108③)', () => {
  it('三区：派生区与最终区的派生枚换底色、来源项目带各自标签、申请区给重复项注一句、最终区全角标题', async () => {
    const host = await mountView('S001')
    await clickTab(host, '能力标签')
    const derived = derivedCapTags('S001')
    expect(flat(host)).toContain('最终能力标签')
    // 带 derived 底色的是派生区全部 + 最终区里属于派生的那些（申请区那几枚不沾色，它是人申请的）
    const tinted = [...host.querySelectorAll('.tag-chip.derived')].map((c) => c.textContent?.trim())
    expect(tinted).toEqual([...derived, ...derived])
    // 来源项目：三档都在，无标签那档写「（无标签）」
    expect(flat(host)).toContain('声谷·智能标注一期（无标签）')
    expect(flat(host)).toContain('[演示]快手·短视频内容审核三期（短视频、24h 排班）')
    // 申请区：与派生重复的那几枚各注一句，不重复的不注
    const noted = [...host.querySelectorAll('.tag-chip')]
      .filter((c) => c.textContent?.includes('（已由项目派生）'))
      .map((c) => c.textContent!.replace('（已由项目派生）', '').trim())
      .sort()
    expect(noted).toEqual(derived.filter((t) => sup('S001').tags.includes(t)).sort())
    expect(noted.length).toBeGreaterThan(0)
  })

  it('三处空态各一句（无派生 / 无申请 / 无最终），且不出「来源项目：」', async () => {
    const s = sup('S-0025')
    expect(s.tags.length).toBe(0)
    expect(supplierTagProjects(s.id).length).toBe(0)
    const host = await mountView('S-0025')
    await clickTab(host, '能力标签')
    expect(flat(host)).toContain('该供应商参与的项目都还没有打标签')
    expect(flat(host)).toContain('还没有申请通过的标签')
    expect(flat(host)).toContain('暂无')
    expect(flat(host)).not.toContain('来源项目：')
    await clickTab(host, '承接与结算')
    expect(flat(host)).toContain('暂无承接任务 —— 还没有被加入任何项目的计价明细')
  })
})

describe('概览 页签 DOM (样式统一刀3)', () => {
  /** KpiStrip 的格 = 带 min-w-[172px] 的那层 div (组件内部版式, 只作定位用) */
  const kpiCells = (host: HTMLElement): HTMLElement[] =>
    [...host.querySelectorAll<HTMLElement>('div')].filter((d) => d.className.includes('min-w-[172px]'))

  it('首签概览 = 看板形态: KpiStrip 数字 + KvGrid 含框架协议', async () => {
    const host = await mountView('S001')
    const text = flat(host)
    // KPI 带五格: 数字取本页已有 computed, 不新造调用
    const cells = kpiCells(host)
    expect(cells.length).toBe(5)
    expect(cells.map((c) => c.textContent ?? '')).toEqual([
      expect.stringContaining('待确认变更'),
      expect.stringContaining('已过期材料'),
      expect.stringContaining('临近到期材料'),
      expect.stringContaining('联系人'),
      expect.stringContaining('收款账户'),
    ])
    // 五格都带下钻语义 (可点)
    expect(cells.every((c) => c.className.includes('cursor-pointer'))).toBe(true)
    expect(text).toContain('框架协议')
    expect(text).toContain('KJ-2023-0412')
    expect(text).toContain('基础信息')
    expect(text).toContain('资质 / 税务')
    expect(host.querySelectorAll('.kv').length).toBe(3)
  })

  it('点 KPI 卡跳对应业务签 (数字卡下钻)', async () => {
    const host = await mountView('S001')
    expect(flat(host)).not.toContain('信息变更申请')
    kpiCells(host)[0]!.dispatchEvent(new Event('click', { bubbles: true }))
    await nextTick()
    await nextTick()
    expect(flat(host)).toContain('信息变更申请')
  })
})

describe('源码扫描钉 (F108)', () => {
  // 样式统一刀3 (2026-11-16): 客户/项目/供应商三详情同构 —— 概览签居首, 原「基础与资质」改名「概览」
  // 并就地升级成看板形态 (KpiStrip + KvGrid V2), 签数与其余签序不变。
  it('11 签不变, 首签 = 概览 (原「基础与资质」不再作为签名词面)', () => {
    const v = view()
    const tabsSrc = src('src/views/supplier/supplierDetailTabs.ts')
    expect(tabsSrc).toContain(`export const SUPPLIER_DETAIL_TABS = [
  { key: 'base', label: '概览', shortLabel: '概览' },
  { key: 'materials', label: '材料有效期', shortLabel: '材料' },
  { key: 'change', label: '信息变更', shortLabel: '变更' },
  { key: 'contacts', label: '联系人', shortLabel: '联系人' },
  { key: 'accounts', label: '收款账户', shortLabel: '账户' },
  { key: 'files', label: '资质附件', shortLabel: '附件' },
  { key: 'settle', label: '承接与结算', shortLabel: '结算' },
  { key: 'projlogs', label: '项目参与记录', shortLabel: '项目' },
  { key: 'tags', label: '能力标签', shortLabel: '标签' },
  { key: 'taxfiles', label: '完税凭证', shortLabel: '完税' },
  { key: 'changelogs', label: '变更日志', shortLabel: '日志' },
] as const`)
    expect(v).toContain('SUPPLIER_DETAIL_TABS')
    expect(v).not.toContain("label: '基础与资质'")
    expect(tabsSrc).not.toContain("label: '基础与资质'")
    // 概览 = 看板: KpiStrip 在概览签内, 数字带下钻语义
    expect(v).toContain('<KpiStrip')
    expect(v).toMatch(/jump: \{ pane: 'change' \}/)
  })

  it('视图不再自己拼账号（旧的按 supId 造 s00xx 那枚 regex 已删）', () => {
    const v = view()
    expect(v).not.toContain('accountUser')
    expect(v).not.toMatch(/`s0\$\{/)
  })

  it('派生标签的底色只在 main.css 一份，两页共用同一个类', () => {
    const css = src('src/assets/main.css')
    expect((css.match(/\.tag-chip\.derived/g) ?? []).length).toBe(1)
    for (const f of [VIEW, 'src/views/suppliers/index.vue']) {
      expect(src(f)).not.toMatch(/border-transparent[\s\S]{0,40}bg-info-soft/)
    }
  })

  it('最终区标题用全角括号，不写回原站那串半角/拉丁 U', () => {
    const v = view()
    expect(v).not.toContain('最终能力标签(')
    expect(v).not.toContain('派生 U 申请')
  })

  it('「未维护计价明细」措辞只出现一次（2026-11-02 提示文案精简：收款账户后果句已删）', () => {
    const v = view()
    expect((v.match(/未维护计价明细/g) ?? []).length).toBe(1)
  })

  it('日报聚合不在视图里重写（派生的家在 biz/daily，视图只读它算好的行）', () => {
    const v = view()
    expect(v).toContain('dailyDoneMap(')
    expect(v).toContain('partyDoneItems(')
    // 视图里唯一一处碰 p.daily 的是「参与期间」取日期，不许出现按日报累加产量
    expect(v).not.toMatch(/\.daily[^\n]*qty/)
  })
})
