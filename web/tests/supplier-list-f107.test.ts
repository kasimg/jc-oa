// @vitest-environment jsdom
// F107 · 供应商列表页九处 + 邀约/重发两弹窗（依据 diff-R16 §3, SRC pages/Suppliers.vue、components/SupplierInvite.vue、SupplierResend.vue、biz/supplier.js）
// 九处里能在断言里钉死的六处口径：
// ① 警示条只数**筛选后**的行、三项各按自己的非零出现 (SRC :54-56,121-128) —— 拿全表计数会在筛完只剩两档时还写「八家要处理」;
// ② 红名**只给已过期** (SRC :164 `danger: _lv === 'expired'`), 临近到期靠行首橙条 + warn 标;
// ③ 能力标签列 = 派生 ∪ 申请、只铺 4 枚 + 「+N」(SRC :174-183), 筛选池同这一份 (此前筛的是静态清单, 派生标签既看不见也筛不出);
// ④⑤「有效合同」列与材料合同行 2026-11-07 随合同假台账撤 (台账无后端表, 材料过期只看真材料);
// ⑥ 表头五列真能排序 (SRC :76-88), 本仓此前只在表头摆了个「↕」符号不生效。
// 另两处 (空态两句、尾注 info 卡) 与邀约/重发两弹窗按 SRC 文案钉 DOM。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, nextTick, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { router } from '@/router'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'
import SuppliersView from '@/views/suppliers/index.vue'
import SupplierResendModal from '@/components/SupplierResendModal.vue'
import { INVITE_NAME_MSG, SUPPLIERS, inviteSupplier, type Supplier } from '@/data/suppliers'
import { derivedCapTags } from '@/data/projects'
import { COPY_FAIL_MSG, copyText, legacyCopy } from '@/utils/clipboard'
import { toasts } from '@/stores/toast'
import { capTagPool, capTags, matDaysLeft, matLevel, matText, materialRows, type SupMatRow } from '@/biz/supplier'

/** 材料口径的纯函数用例一律显式传今天: 断言不随真实日期漂移 */
const TODAY = '2026-09-30'
const src = (p: string): string => readFileSync(join(process.cwd(), p), 'utf8')

/**
 * jsdom 压根没有 document.execCommand（未实现），而本仓的退路靠它存在与否判定 ——
 * 按 http 页面实测补一个可控返回值。spyOn 不行：属性本来不存在，spy 造不出「浏览器给不给这一手」的差别。
 */
function withExec(ret: boolean): () => void {
  Object.defineProperty(document, 'execCommand', { value: () => ret, configurable: true, writable: true })
  return () => { delete (document as unknown as Record<string, unknown>).execCommand }
}

/** 相对真实今天偏移 N 天的 YYYY-MM-DD (DOM 用例的到期日全按现算, 写死日期的用例会在下个季度 rot) */
function addDays(n: number): string {
  const d = new Date()
  d.setHours(12, 0, 0, 0)
  d.setDate(d.getDate() + n)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

const row = (k: Partial<SupMatRow>): SupMatRow => ({ k: 'credit', label: '信用报告', exp: '', left: null, state: 'none', ...k })
const sup = (id: string): Supplier => {
  const s = SUPPLIERS.find((x) => x.id === id)
  if (!s) throw new Error(`种子缺供应商 ${id}`)
  return s
}

describe('材料三行口径 @/biz/supplier (F107)', () => {
  const base = { type: '企业', creditExp: '', licenseExp: '', idExp: '', legalIdExp: '' } as unknown as Supplier

  it('三行行名与顺序逐字 (SRC materialStatus 的本仓口径: 信用报告 / 营业执照 / 法人证件; 合同行 2026-11-07 撤)', () => {
    expect(materialRows(base, TODAY).map((r) => r.label)).toEqual(['信用报告', '营业执照', '法人证件'])
  })

  it('个人类型不出营业执照: 是 none 不是 expired', () => {
    const person = materialRows({ ...base, type: '个人' } as unknown as Supplier, TODAY)
    expect(person.find((r) => r.k === 'license')?.state).toBe('none')
    expect(matLevel(person)).toBeNull()
  })

  it('三档边界: 过期 / 提前量 30 天内 / 正常; 没有到期日 = none', () => {
    expect(matDaysLeft('2026-09-29', TODAY)).toBe(-1)
    expect(matDaysLeft('2026-10-30', TODAY)).toBe(30)
    expect(matDaysLeft('2026-10-31', TODAY)).toBe(31)
    expect(matDaysLeft('', TODAY)).toBeNull()
    const one = (exp: string): SupMatRow['state'] => materialRows({ ...base, creditExp: exp } as unknown as Supplier, TODAY)[0].state
    expect(one('2026-09-29')).toBe('expired')
    expect(one('2026-10-30')).toBe('soon')
    expect(one('2026-10-31')).toBe('ok')
    expect(one('')).toBe('none')
  })

  it('matLevel: 过期优先于临近到期, 全正常给 null', () => {
    expect(matLevel([row({ state: 'soon' }), row({ state: 'expired' })])).toBe('expired')
    expect(matLevel([row({ state: 'ok' }), row({ state: 'soon' })])).toBe('soon')
    expect(matLevel([row({ state: 'ok' }), row({ state: 'none' })])).toBeNull()
  })

  it('悬停文案逐字: 「{材料} {日期} 已过期」/「… 还有 N 天」以「；」相连, 正常与未维护不进句', () => {
    const rows = [
      row({ k: 'credit', label: '信用报告', exp: '2026-09-01', left: -29, state: 'expired' }),
      row({ k: 'license', label: '营业执照', exp: '2026-10-10', left: 10, state: 'soon' }),
      row({ k: 'legalId', label: '法人证件', exp: '2027-01-01', left: 93, state: 'ok' }),
    ]
    expect(matText(rows)).toBe('信用报告 2026-09-01 已过期；营业执照 2026-10-10 还有 10 天')
    expect(matText([row({ state: 'ok' })])).toBe('')
  })
})

describe('能力标签 派生 ∪ 申请 (F107)', () => {
  it('派生在前、去重', () => {
    expect(capTags(['中文', '语音转写'], ['语音转写', '夜班'])).toEqual(['中文', '语音转写', '夜班'])
    expect(capTags([], ['图像标注'])).toEqual(['图像标注'])
  })

  it('筛选池 = 各家最终标签全集, 中文升序', () => {
    // localeCompare('zh') 走拼音序: 图(tu) < 夜(ye) < 中(zhong) —— 不是笔画序也不是插入序
    expect(capTagPool([['夜班', '中文'], ['中文', '图像标注'], []])).toEqual(['图像标注', '夜班', '中文'])
  })
})

describe('复制退路 src/utils/clipboard (F107)', () => {
  it('空串不复制', async () => {
    expect(await copyText('')).toBe(false)
  })

  it('navigator.clipboard 在裸 IP + http 页面上整个不存在 → 退 execCommand; 两条都不成才回 false', async () => {
    Object.defineProperty(navigator, 'clipboard', { value: undefined, configurable: true })
    const off = withExec(true)
    await expect(copyText('http://x/invite/t')).resolves.toBe(true)
    off()
    const off2 = withExec(false)
    await expect(copyText('http://x/invite/t')).resolves.toBe(false)
    off2()
  })

  it('安全上下文走 navigator.clipboard.writeText', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true })
    await expect(copyText('http://x/invite/t')).resolves.toBe(true)
    expect(writeText).toHaveBeenCalledWith('http://x/invite/t')
    Object.defineProperty(navigator, 'clipboard', { value: undefined, configurable: true })
  })

  it('退路用一次性 textarea, 复制完不留 DOM 残留', () => {
    const n = document.body.children.length
    const off = withExec(true)
    expect(legacyCopy('abc')).toBe(true)
    expect(document.body.children.length).toBe(n)
    off()
  })
})

// —— 列表页 DOM ——
let mounted: { app: VueApp, host: HTMLElement } | null = null
const restores: Array<() => void> = []

function unmount(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

async function mountList(): Promise<HTMLElement> {
  unmount()
  const app = createApp(SuppliersView)
  app.use(createPinia())
  app.use(router)
  app.directive('oa-tip', vOaTip)
  const host = document.createElement('div')
  document.body.appendChild(host)
  app.mount(host)
  mounted = { app, host }
  await nextTick()
  await nextTick()
  return host
}

const nt = (el: Element | null | undefined): string => el?.textContent?.replace(/\s+/g, ' ').trim() ?? ''

function trOf(host: HTMLElement, name: string): HTMLTableRowElement {
  const tr = [...host.querySelectorAll('tbody tr')].find((t) => nt(t.children[0]).startsWith(name))
  if (!tr) throw new Error(`表里没有这一档: ${name}`)
  return tr as HTMLTableRowElement
}
/** 列序: 0 名称 1 类型 2 分类 3 人数 4 联系人 5 标签 6 税点 7 有效合同 8 材料状态 9 状态 10 操作 */
const cell = (host: HTMLElement, name: string, i: number): HTMLElement => [...trOf(host, name).children][i] as HTMLElement

function setKeyword(host: HTMLElement, v: string): Promise<void> {
  const inp = host.querySelector('input[placeholder="搜索…"]') as HTMLInputElement
  inp.value = v
  inp.dispatchEvent(new Event('input'))
  inp.dispatchEvent(new Event('blur')) // 刀2 起 OaSearch 输入防抖 300ms: 失焦立即落值
  return nextTick()
}

/** 警示条: 有任一项要处理才在 (F107); 页面上唯一一枚带这层底色的横幅 (Banner warn) */
const warnBar = (host: HTMLElement): HTMLElement | null => host.querySelector('div.bg-warn-soft')

/** 改一枚种子字段并登记还原 */
function patch<K extends keyof Supplier>(s: Supplier, k: K, v: Supplier[K]): void {
  const old = s[k]
  restores.push(() => { (s as unknown as Record<string, unknown>)[k as string] = old })
  ;(s as unknown as Record<string, unknown>)[k as string] = v
}

describe('供应商列表页 DOM (F107 九处)', () => {
  beforeEach(() => { restores.length = 0; toasts.splice(0) })
  afterEach(() => {
    unmount()
    while (restores.length) restores.pop()!()
  })

  it('① 警示条只数筛选后的行: 筛到两档时那两个数字是这两档的', async () => {
    const host = await mountList()
    expect(nt(warnBar(host)!)).toContain('家材料临近到期或已过期')
    await setKeyword(host, '言构') // 贵州言构 + 言构技术公司: 无材料日期、各 0 位联系人、都停在待供应商完善
    const line = nt(warnBar(host)!)
    expect(line).not.toContain('家材料临近到期或已过期')
    expect(line).toContain('2 家联系人不足 2 位')
    expect(line).toContain('2 家建了号从未登录过')
    expect(line.match(/家/g)).toHaveLength(2) // 三项变两项, 「·」分隔跟着少一枚
  })

  it('① 三项全为零 ⇒ 整条警示条不出现, 台账回到第一屏', async () => {
    const host = await mountList()
    await setKeyword(host, '成都云标') // 材料都远、2 位联系人、存量档没开号
    expect(warnBar(host)).toBeNull()
    expect(nt(host)).toContain('成都云标数据服务有限公司')
  })

  it('① 待确认变更摘出侧栏: 横幅 accent 段 + 行内「变更 N」红标 (U02 同口径)', async () => {
    patch(sup('S001'), 'changeReqs', [{
      id: 'SRt-test', at: '2026-10-16 10:00:00', by: '成都云标数据服务有限公司',
      state: '待商务确认', fields: [],
    }])
    const host = await mountList()
    expect(nt(warnBar(host)!)).toContain('1 家信息变更等你确认')
    // 行内红标挂在名称正后方 (名称列链接退役, 页面模板统一线刀3: 整行 row-click 进详情)
    const badge = trOf(host, '成都云标数据服务有限公司').querySelector('strong')!.nextElementSibling!
    expect(nt(badge)).toContain('变更 1')
    expect(badge.className).toContain('bg-down')
  })

  it('② 红名只给已过期; 临近到期名称不着红', async () => {
    patch(sup('S001'), 'licenseExp', addDays(10)) // 恰好只剩「临近到期」这一档
    const host = await mountList()
    const soon = trOf(host, '成都云标数据服务有限公司')
    expect(nt(soon.children[7])).toContain('临近到期')
    expect(nt(soon.querySelector('strong')!)).toBe('成都云标数据服务有限公司')
    expect(soon.querySelector('strong')!.className).not.toContain('text-down')
    expect(soon.className).toContain('risk-mat') // 行首那条还是给的
    expect(cell(host, '数点科技有限公司', 0).querySelector('strong')!.className).toContain('text-down')
  })

  it('③ 能力标签列铺 派生∪申请 的前 4 枚并给「+N」, 两种色两种 tooltip', async () => {
    patch(sup('S001'), 'tags', ['图像标注', '点云标注', '中文', '24h 排班', '夜班', '方言'])
    const host = await mountList()
    const want = capTags(derivedCapTags('S001'), sup('S001').tags)
    const chips = [...cell(host, '成都云标数据服务有限公司', 5).querySelectorAll('.tag-chip')]
    expect(want.length).toBeGreaterThan(4)
    expect(chips.map(nt)).toEqual(want.slice(0, 4))
    expect(nt(cell(host, '成都云标数据服务有限公司', 5))).toContain(`+${want.length - 4}`)
    const derived = new Set(derivedCapTags('S001'))
    const d = chips.filter((c) => derived.has(nt(c)))
    expect(d.length).toBeGreaterThan(0)
    for (const c of chips) {
      // 派生那枚的底色自 F108 起收进 main.css 的 `.tag-chip.derived`（照抄 original.css 同名类），
      // 列表页与详情页两页共用一份样式 ⇒ 这里钉类名，不再钉一串 utility 字面量
      if (derived.has(nt(c))) expect(c.className).toContain('derived')
      else expect(c.getAttribute('title')).toBe('供应商申请并经商务审核通过')
    }
  })

  it('③ 标签为空的档给「—」而不是空盒', async () => {
    const host = await mountList()
    expect(nt(cell(host, '贵州言构', 5))).toBe('—')
  })

  it('③ 表头能力标签分面 = 各家最终标签全集(含派生), 勾选单标签后计数跟着命中走', async () => {
    const host = await mountList()
    const pool = capTagPool(SUPPLIERS.map((s) => capTags(derivedCapTags(s.id), s.tags)))
    const tagsTrigger = host.querySelector<HTMLElement>('[data-col-key="tags"]')!
    expect(tagsTrigger).toBeTruthy()
    tagsTrigger.click()
    await flushPromises()
    await nextTick()
    const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')!
    expect(pop).toBeTruthy()
    for (const tag of pool) expect(pop.textContent).toContain(tag)

    // 派生标签在表头候选项里摆得出来 (此前那份静态清单压根没有它)
    const applied = new Set(SUPPLIERS.flatMap((s) => s.tags))
    const derivedOnly = pool.filter((t) => !applied.has(t))
    expect(derivedOnly.length).toBeGreaterThan(0)
    const t = derivedOnly[0]!
    const hit = SUPPLIERS.filter((s) => capTags(derivedCapTags(s.id), s.tags).includes(t)).length
    const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes(t))!
      .querySelector<HTMLInputElement>('input[type="checkbox"]')!
    chk.click()
    await nextTick()
    ;[...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => nt(b) === '确定')!.click()
    await flushPromises()
    await nextTick()
    expect(nt(host)).toContain(`共 ${hit} 条`)
    expect([...host.querySelectorAll('tbody tr')]).toHaveLength(hit)
  })

  it('④⑤ 材料状态只看真材料, 过期 badge 不含合同 (合同列/合同行 2026-11-07 随假台账撤)', async () => {
    // 成都云标本档真材料都远 ⇒ 正常; 给 S001 一张过期信用报告后 badge 翻「已过期」,
    // 悬停串里没有「供应商合同」(行清单已三行), 名称链接翻红
    patch(sup('S001'), 'creditExp', addDays(-3))
    const host = await mountList()
    expect(nt(cell(host, '成都云标数据服务有限公司', 7))).toBe('已过期')
    expect(cell(host, '成都云标数据服务有限公司', 7).querySelector('span')!.getAttribute('title') ?? '').not.toContain('供应商合同')
    expect(cell(host, '成都云标数据服务有限公司', 0).querySelector('strong')!.className).toContain('text-down')
    expect(nt(cell(host, '贵州言构', 7))).not.toContain('已过期') // 无材料日期的档不吃这一档
  })

  it('⑤ 列表用的是真今天(与详情、合同域同一把钟): 昨天到期就是「已过期」而不是「临近到期」', async () => {
    patch(sup('S004'), 'creditExp', addDays(-1)) // 旧钟冻在 2026-09-21 ⇒ 这一格会被当成还有 8 天
    const host = await mountList()
    expect(nt(cell(host, '马尼拉 BPO Data Services Inc.', 7))).toBe('已过期')
    expect(nt(cell(host, '马尼拉 BPO Data Services Inc.', 7))).not.toContain('临近到期')
  })

  it('⑥ 所有数据列经表头合并浮层排序: 「人数」先从小到大再从大到小，仅操作列无触发器', async () => {
    const host = await mountList()
    const peopleTrigger = host.querySelector<HTMLElement>('[data-col-key="people"]')!
    peopleTrigger.click()
    await nextTick()
    const pop1 = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')!
    ;[...pop1.querySelectorAll<HTMLButtonElement>('button')].find((b) => nt(b) === '从小到大')!.click()
    await nextTick()
    const asc = [...host.querySelectorAll('tbody tr')].map((t) => Number(nt(t.children[3]))).filter((n) => !Number.isNaN(n))
    expect([...asc].sort((a, b) => a - b)).toEqual(asc)

    peopleTrigger.click()
    await nextTick()
    const pop2 = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')!
    ;[...pop2.querySelectorAll<HTMLButtonElement>('button')].find((b) => nt(b) === '从大到小')!.click()
    await nextTick()
    const desc = [...host.querySelectorAll('tbody tr')].map((t) => Number(nt(t.children[3])))
    expect([...desc].sort((a, b) => b - a)).toEqual(desc)
    expect(peopleTrigger.dataset.filterState).toBe('sort')

    const plain = [...host.querySelectorAll('thead th')].filter((t) => !t.querySelector('[data-col-key]')).map(nt)
    expect(plain).toEqual(['操作'])
  })

  it('⑦ 空态两句都在, 且占满整行', async () => {
    const host = await mountList()
    await setKeyword(host, '这一档压根不存在')
    const tr = host.querySelector('tbody tr')!
    expect(nt(tr)).toContain('没有符合条件的供应商')
    expect(nt(tr)).toContain('换个标签筛选试试')
    expect((tr.children[0] as HTMLElement).getAttribute('colspan')).toBe('10')
  })

  it('⑧ 重发钮只给建过号的, 且只有「建了号从未登录」那一家是 primary', async () => {
    const host = await mountList()
    // 操作列自 V327 起还有删除申请钮（权限闸，与账号无关）—— 本用例只钉「重发口令」那枚
    const resend = (name: string): HTMLButtonElement | null => cell(host, name, 9).querySelector('button[aria-label="重发口令"]')
    expect(resend('贵州言构')!.className).toContain('primary')
    expect(resend('数点科技有限公司')!.className).not.toContain('primary')
    expect(resend('成都云标数据服务有限公司')).toBeNull()
  })

  it('⑨ 列表尾注 info 卡已随提示文案精简整卡删除（2026-11-02）', async () => {
    const host = await mountList()
    expect([...host.querySelectorAll('div')].some((d) => nt(d).startsWith('双通道'))).toBe(false)
    expect(nt(host)).not.toContain('商务 / 管理员在这里维护')
  })
})

// —— 邀约 / 重发两弹窗 ——
const openInvite = async (host: HTMLElement): Promise<HTMLElement> => {
  ;[...host.querySelectorAll('button')].find((b) => nt(b) === '邀请供应商入驻')!.click()
  await nextTick()
  return host
}
const nameBox = (): HTMLInputElement => document.querySelector('input[placeholder="如 杭州某某数据服务有限公司"]') as HTMLInputElement
const errLine = (): string => [...document.querySelectorAll('.text-down')].map(nt).find((t) => t.includes('必填')) ?? ''

describe('邀约弹窗 (F107 四处)', () => {
  beforeEach(() => { restores.length = 0; toasts.splice(0) })
  afterEach(() => {
    unmount()
    while (restores.length) restores.pop()!()
    // 本组用例可能建了档, 按 name 前缀清干净
    for (let i = SUPPLIERS.length - 1; i >= 0; i--) if (SUPPLIERS[i].name.startsWith('F107 ')) SUPPLIERS.splice(i, 1)
  })

  it('空名按 Enter 走的是同一条校验, 措辞取数据层那一句、且没建任何档', async () => {
    const host = await openInvite(await mountList())
    const n = SUPPLIERS.length
    nameBox().dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', bubbles: true }))
    await nextTick()
    expect(errLine()).toContain(INVITE_NAME_MSG)
    expect(SUPPLIERS.length).toBe(n)
    expect(host.querySelector('table')).toBeTruthy()
  })

  it('填上名字按 Enter 就出链接; 补字即让路', async () => {
    await openInvite(await mountList())
    const inp = nameBox()
    inp.value = 'F107 Enter 建号档'
    inp.dispatchEvent(new Event('input'))
    await nextTick()
    expect(errLine()).toBe('')
    inp.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', bubbles: true }))
    await nextTick()
    await nextTick()
    expect(nt(document.body)).toContain('邀请链接已生成')
    expect(SUPPLIERS.some((s) => s.name === 'F107 Enter 建号档')).toBe(true)
  })

  it('左注先说「名称不能与已有供应商重复」; 「取消」关掉后什么都没发生', async () => {
    const host = await openInvite(await mountList())
    const n = SUPPLIERS.length
    expect(nt(document.body)).toContain('名称不能与已有供应商重复')
    ;[...document.querySelectorAll('button')].find((b) => nt(b) === '取消')!.click()
    await nextTick()
    expect(document.querySelector('input[placeholder="如 杭州某某数据服务有限公司"]')).toBeNull()
    expect(SUPPLIERS.length).toBe(n)
    expect(host.querySelector('table')).toBeTruthy()
  })

  it('复制不出来就说「链接已选中」并按 err 报, 不谎称已复制', async () => {
    await openInvite(await mountList())
    const inp = nameBox()
    inp.value = 'F107 复制探针档'
    inp.dispatchEvent(new Event('input'))
    await nextTick()
    ;[...document.querySelectorAll('button')].find((b) => nt(b) === '生成邀请链接')!.click()
    await nextTick()
    await nextTick()
    expect(nt(document.body)).toContain('邀请链接')
    const off = withExec(false)
    ;[...document.querySelectorAll('button')].find((b) => nt(b) === '复制')!.click()
    await nextTick()
    await nextTick()
    expect(toasts.map((t) => t.msg)).toContain(COPY_FAIL_MSG)
    expect(toasts.find((t) => t.msg === COPY_FAIL_MSG)!.kind).toBe('err')
    expect([...document.querySelectorAll('button')].map(nt)).not.toContain('已复制')
    // 「链接已选中」这一句必须真成立，否则人照着做也复制不了：链接那一格是抽屉里第一枚 readonly 输入
    const box = document.querySelectorAll('input[readonly]')[0] as HTMLInputElement
    expect(box.value).toContain('/invite/')
    expect(box.selectionEnd).toBe(box.value.length)
    off()
  })
})

describe('重发弹窗 (F107 补无账号警示行)', () => {
  afterEach(() => unmount())

  async function mountModal(s: Supplier): Promise<HTMLElement> {
    unmount()
    const app = createApp(SupplierResendModal, { sup: s })
    app.use(createPinia())
    const host = document.createElement('div')
    document.body.appendChild(host)
    mounted = { app, host }
    app.mount(host)
    await nextTick()
    return host
  }

  it('名下没有门户账号时给警示句而不是空下拉（2026-11-02 提示文案精简：黑话分句已删）', async () => {
    const host = await mountModal(sup('S001')) // 存量导入档: createdAt 空 ⇒ 演示口径没开号
    expect(nt(host)).toContain('这家供应商名下没有门户账号。')
    expect(host.querySelector('.oas')).toBeNull() // 换装 OaSelect (2026-11-05): 下拉壳是 .oas div, 无账号支整段 v-else 不渲染
    expect(nt(host)).not.toContain('重发给哪个账号')
  })

  it('有账号那一支照旧: 唯一账号默认选中, 不停在「请选择」', async () => {
    const host = await mountModal(sup('S-0001'))
    expect(nt(host)).toContain('重发给哪个账号')
    // 换装 OaSelect (2026-11-05): 默认选中不再读 select.value —— 回显走 .oas-cur 词面 (账号 · 供应商名), 「请选择」只在未选时才现 placeholder
    expect(host.querySelector('.oas')).toBeTruthy()
    expect(host.querySelector('.oas-cur')?.textContent?.replace(/\s+/g, ' ').trim()).toContain('s0001')
    expect(nt(host)).not.toContain('请选择')
    expect(nt(host)).not.toContain('名下没有门户账号')
  })
})

describe('措辞与单源扫描 (F107)', () => {
  const list = (): string => src('src/views/suppliers/index.vue')
  const detail = (): string => src('src/views/supplier/index.vue')

  it('必填那句只写一遍: 视图取数据层那一句, 数据层自己也不留第二处字面量', () => {
    expect(list()).toContain('INVITE_NAME_MSG')
    // 刀D2 拆分: 措辞单源随校验族住 supChecks.ts (hub 转发保引名不变)
    expect(src('src/data/supChecks.ts')).toContain("export const INVITE_NAME_MSG = '供应商名称必填'")
    expect(src('src/data/suppliers.ts')).toContain("INVITE_NAME_MSG")
    // 视图侧连中文常量都不许出现（写了就等于第二处口径）
    expect(list()).not.toMatch(/供应商名称必填/)
    // 数据层除定义那一格外，别的 return / throw 都得引用常量 (hub 与 checks 两文件都不许散字面)
    expect(src('src/data/suppliers.ts')).not.toMatch(/(return|throw new Error)\('供应商名称必填'/)
    expect(src('src/data/supChecks.ts')).not.toMatch(/(return|throw new Error)\('供应商名称必填'/)
    expect(list()).not.toMatch(/请填写供应商名称/)
  })

  it('两处复制都走 copyText, 不留裸的 writeText 调用', () => {
    const modal = src('src/components/SupplierResendModal.vue')
    expect(list()).toContain('copyText')
    expect(modal).toContain('copyText')
    // 只扫调用点：注释里写明「navigator.clipboard 在 http 页面不存在」正是这段退路的理由，不该被自家说明文挡下
    expect(list()).not.toMatch(/navigator\.clipboard\.writeText\(/)
    expect(modal).not.toMatch(/navigator\.clipboard\.writeText\(|document\.execCommand\(/)
    expect(list()).toContain('COPY_FAIL_MSG')
    expect(modal).toContain('COPY_FAIL_MSG')
  })

  it('材料三行与提前量只在 biz 写一遍: 两个视图都不再自带 30 与行清单', () => {
    expect(list()).toContain('materialRows')
    expect(detail()).toContain('materialRows')
    expect(detail()).toContain('MAT_LEAD_DAYS')
    expect(detail()).not.toMatch(/REMIND_LEAD_DAYS = 30/)
    expect(detail()).not.toMatch(/mat: '信用报告'/)
    // SRC 的行清单/旧助手名只许出现在注释里，调用点一律走 biz
    expect(list()).not.toMatch(/materialStatus\s*\(|matTooltip\s*\(|const MAT_ROWS = \[/)
  })

  it('「有效合同」列已随合同台账撤干净 (2026-11-07): 列头与取值都不回潮', () => {
    expect(list()).not.toContain('有效合同')
    expect(list()).not.toContain('signedContract')
  })

  it('能力标签静态清单已删: 池子只从各家最终标签现算', () => {
    expect(src('src/data/suppliers.ts')).not.toContain('SUPPLIER_TAGS')
    expect(list()).not.toContain('SUPPLIER_TAGS')
    expect(list()).toContain('finalTags')
    expect(list()).toContain("filterType: 'multi'")
    expect(src('src/biz/supplier.ts')).toContain('capTagPool')
  })

  it('邀约链接仍不含口令 (AGENTS 有意偏离不回退)', async () => {
    const res = await inviteSupplier('F107 单源扫描档')
    expect(res.url).toMatch(/^http:\/\/localhost:5175\/invite\//)
    expect(res.url).not.toMatch(/password|口令/)
    SUPPLIERS.splice(SUPPLIERS.findIndex((s) => s.name === 'F107 单源扫描档'), 1)
  })
})
