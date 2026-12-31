// @vitest-environment jsdom
// 发起 / 修改重提弹窗的渲染契约 (diff-R13 §7 47–48, F86)：
// 六字段提示逐字、付款日预显、价未定的红注只说不拦、手改过的格子换月不冲、重提态对不上显式挡住 ——
// 这几格都得在浏览器里点一遍才看得见，jsdom 里直接钉住。
import { createApp, h, nextTick, reactive } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import ProjSettleInitModal from '@/components/ProjSettleInitModal.vue'
import { PROJECTS, type Project } from '@/data/projects'
import { SETTLE_APPLIES, supName } from '@/data/settles'
import type { SettleApply } from '@/data/settles'
import { SUPPLIERS, supUsableOf } from '@/data/suppliers'
import { SUPPLIER_STATES } from '@/biz/state-texts.gen'
import { toasts } from '@/stores/toast'
// 打款公司下拉单源 = 字典 payer 行 (2026-12-17 打款公司指向字典刀): 注入系统配置域演示行 (PAY_COMPANIES)
import { injectSystemDemo } from './fixtures/system-demo'

injectSystemDemo()

const D101 = PROJECTS.find((p) => p.id === 'PRJ-D101') as Project

/** 一行的六枚格子：数量 / 定价 / 金额 / 系数 / 奖惩 / 备注 */
function mountModal(p: { project?: Project | null, supId?: string, exist?: SettleApply | null, batch?: SettleApply[] | null } = {}): {
  el: HTMLDivElement,
  open: () => Promise<void>,
  text: () => string,
  errLine: () => string,
  buttons: () => string[],
  rows: () => HTMLTableRowElement[],
  cells: (n?: number) => HTMLInputElement[],
  pick: (i: number, val: string, nth?: number) => Promise<void>,
  cur: (label: string, nth?: number) => string,
  monthPick: (n: number, val: string) => Promise<void>,
  monthVal: (n: number) => string,
  fill: (input: HTMLInputElement, v: string) => Promise<void>,
  click: (t: string) => Promise<void>,
  saved: () => number,
  closed: () => number,
  projOpenNames: () => Promise<string[]>,
  projPick: (name: string) => Promise<void>,
  projCurText: () => string,
  projLocked: () => boolean,
  supOptions: (nth?: number) => Promise<string[]>,
  supCur: () => string,
  supId: () => string,
  supLocked: () => boolean,
  companyOptions: () => Promise<string[]>,
  companyCur: () => string,
} {
  const el = document.createElement('div')
  document.body.appendChild(el)
  let saved = 0
  let closed = 0
  // 真实调用方都是「先挂着一枚 false 的 open，点了才翻 true」，这里同形（弹窗内部按 open 铺初值）
  const props = reactive({
    open: false,
    project: p.project ?? null,
    supId: p.supId ?? '',
    exist: p.exist ?? null,
    batch: p.batch ?? null,
  })
  createApp({
    render: () => h(ProjSettleInitModal, {
      ...props,
      onSaved: () => { saved += 1 },
      onClose: () => { closed += 1 },
    }),
  }).mount(el)
  // —— 六处下拉读数口径（2026-11-05 统一刀：项目/供应商/结算周期/打款公司/付款方式/付款月份
  //    全换装 OaSelect，原生 select 零命中）—— 逐格按字段标签点名：每格 = label div 与 .oas 壳
  //    同住一个字段 div，不按 DOM 位置数死。值/标签分离后的读法：
  //    候选词面 = 点壳开面板后的 .oa-opt 文本；当前值词面 = .oas-cur；未选/空值 = 壳内 input
  //    的 placeholder（空值槽词面）；禁用 = .dis 档（点壳不展开面板）。
  function oasOf(label: string, nth = 0): HTMLElement {
    const hits = [...el.querySelectorAll('.oas')].filter((b) =>
      (b.parentElement?.firstElementChild?.textContent ?? '').trim().startsWith(label))
    const hit = hits[nth]
    if (!hit) throw new Error(`弹窗里找不到第 ${nth + 1} 个「${label}」字段的下拉壳`)
    return hit as HTMLElement
  }
  /** 当前值词面：有值 = .oas-cur；未选 = input placeholder；禁用且空值 = .oas-none */
  function oasTextOf(box: HTMLElement): string {
    const cur = box.querySelector('.oas-cur')
    if (cur) return cur.textContent?.trim() ?? ''
    const inp = box.querySelector('input')
    if (inp) return inp.getAttribute('placeholder') ?? ''
    return box.querySelector('.oas-none')?.textContent?.trim() ?? ''
  }
  function popOf(box: HTMLElement): Element | null {
    const id = box.getAttribute('aria-controls')
    return (id ? document.getElementById(id) : null) ?? box.querySelector('.oa-pop')
  }
  /** 候选词面 = 点壳开面板后的 .oa-opt 文本；当前值词面 = .oas-cur；未选/空值 = 壳内 input
   *  的 placeholder（空值槽词面）；禁用 = .dis 档（点壳不展开面板）。nth = 同名字段的第 n 个条目 (V236 批次化) */
  async function openOptsOf(box: HTMLElement): Promise<string[]> {
    if (!popOf(box)) box.click() // 点壳是开合切换 (2026-11-06): 已开着不再点
    await tick()
    const pop = popOf(box)
    return pop ? [...pop.querySelectorAll('.oa-opt')].map((o) => o.textContent?.trim() ?? '') : []
  }
  /** 选值 = 点壳开面板（已开着不再点）→ mousedown 点候选行（词面精确匹配优先，兼容「短名 · 工商全称」按短名子串点选） */
  async function pickByLabel(label: string, val: string, nth = 0): Promise<void> {
    const box = oasOf(label, nth)
    if (!popOf(box)) box.click()
    await tick()
    const pop = popOf(box)
    const opts = pop ? [...pop.querySelectorAll('.oa-opt')] : []
    const opt = opts.find((o) => {
      const t = o.textContent?.trim() ?? ''
      return t === val || t.includes(val)
    })
    if (!opt) throw new Error(`「${label}」下拉里没有候选「${val}」; 实有: ${opts.map((o) => o.textContent?.trim() ?? '').join(' / ')}`)
    opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    return tick()
  }
  // 五处表单下拉的字段标签（沿用原 select 索引映射的点名版；项目格另有 proj* 助手）
  const FIELD_LABELS = ['供应商', '结算周期', '打款公司', '付款方式', '付款月份'] as const
  const api = {
    el,
    open() { props.open = true; return tick() },
    text: () => el.textContent ?? '',
    // 那一格是弹窗里唯一一句「说不下去」的话（p.text-down），行内红注与 badge 都是 div/span
    errLine: () => el.querySelector('p.text-down')?.textContent?.trim() ?? '',
    // 右上角那枚关闭按钮没有文字（只有图标），按钮条只看有字的三枚
    // （刀4批B 结算明细迁 OaTable 后内建分页条的上一页/页码/下一页钮进 DOM, 按钮条按 pager-nav/pager-num 类排除；
    //   V236 批次化后「添加供应商」是条目区操作钮不是页脚动作, 一并排除 —— 页脚三枚断言意图不变；
    //   2026-12-17 附件刀「添加附件」同属表单区操作钮, 同样排除）
    buttons: () => [...el.querySelectorAll('button')].filter((b) => !b.classList.contains('pager-nav') && !b.classList.contains('pager-num') && !b.classList.contains('pager-size') && b.textContent?.trim() !== '添加供应商' && b.textContent?.trim() !== '添加附件').map((b) => b.textContent?.trim() ?? '').filter((t) => t !== ''),
    // 明细行 = 带输入框的那些 tr（合计迁至 #summary 汇总条，空态行没有输入框）
    rows: () => [...el.querySelectorAll('tbody tr')].filter((tr) => tr.querySelector('input')) as HTMLTableRowElement[],
    cells: (n = 0) => [...api.rows()[n]!.querySelectorAll('input')] as HTMLInputElement[],
    // 五处表单下拉沿用原索引映射：[0]供应商 / [1]结算周期 / [2]打款公司 / [3]付款方式 / [4]付款月份；nth = 条目序 (V236)
    pick: (i: number, val: string, nth = 0) => pickByLabel(FIELD_LABELS[i]!, val, nth),
    // 当前值词面，逐格点名（付款方式默认档等回显断言用）；nth = 同名字段的第 n 个条目 (V236 批次化)
    cur: (label: string, nth = 0) => oasTextOf(oasOf(label, nth)),
    // 月份格 n=0 结算周期 / 1 付款月份，按字段标签点名（原「options 里有 YYYY-MM 值」识别随原生 select 退役）
    monthPick: (n: number, val: string) => pickByLabel(n === 0 ? '结算周期' : '付款月份', val),
    monthVal: (n: number) => oasTextOf(oasOf(n === 0 ? '结算周期' : '付款月份')),
    /** 两个事件都发：v-model 听 input，`@change`（付款月份那格打「人动过」标）听 change */
    async fill(input: HTMLInputElement, v: string) {
      input.value = v
      input.dispatchEvent(new Event('input', { bubbles: true }))
      input.dispatchEvent(new Event('change', { bubbles: true }))
      return tick()
    },
    async click(t: string) {
      const b = [...el.querySelectorAll('button')].find((x) => x.textContent?.trim() === t)!
      b.click()
      return tick()
    },
    saved: () => saved,
    closed: () => closed,
    // 项目格（OaSelect 通用单选下拉）：点壳开面板 / mousedown 点选 / .oas-cur 回显 / .dis 锁死档
    projOpenNames: () => openOptsOf(oasOf('项目')),
    async projPick(name: string) {
      const box = oasOf('项目')
      if (!popOf(box)) box.click()
      await tick()
      const pop = popOf(box)
      // 2026-11-07 数据源单源刀: 候选词面走 projOptionText「名（id)」, 按名字前缀匹配
      const opt = [...(pop?.querySelectorAll('.oa-opt') ?? [])].find((o) => o.textContent?.trim().startsWith(`${name}（`))
      if (!opt) throw new Error(`项目下拉里没有候选「${name}」`)
      opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
      return tick()
    },
    projCurText: () => oasTextOf(oasOf('项目')),
    projLocked: () => oasOf('项目').classList.contains('dis'),
    // 供应商格：值不落 DOM —— 候选读词面（supName 取自供应商档案，可反查 id），空态词面显在壳上
    supOptions: (nth = 0) => openOptsOf(oasOf('供应商', nth)),
    supCur: () => oasTextOf(oasOf('供应商')),
    supId: () => {
      const t = oasTextOf(oasOf('供应商'))
      return SUPPLIERS.find((s) => supName(s.id) === t)?.id ?? t
    },
    supLocked: () => oasOf('供应商').classList.contains('dis'),
    // 打款公司格：候选词面带工商全称，落库值仍是短名（值级钉在「提交落库」用例的 payer 上）
    companyOptions: () => openOptsOf(oasOf('打款公司')),
    companyCur: () => oasTextOf(oasOf('打款公司')),
  }
  return api
}
async function tick(): Promise<void> {
  await nextTick()
  await nextTick()
  await nextTick()
}

/** 造一张已回退的单（不塞进 SETTLE_APPLIES：重提写的是对象本身，不污染种子档） */
function mkReturned(over: Partial<SettleApply> = {}): SettleApply {
  return {
    id: 'SA-T-001', at: '2026-07-31 18:20', pm: '沈枭雄', sup: 'S001', proj: 'PRJ-D101',
    month: '2026-07', payMonth: '2026-08', payer: '镇江嘉创', way: '月中月末各半',
    state: '已回退', ver: 2, note: '合格率未达标，请重核数量', lines: [
      { type: '内容审核', unit: '条', stage: '标注', qty: 120, price: 0.85, amount: 102, coef: 100, bonus: 0, note: '上轮核过 120 条', priceEdited: true, amountEdited: false },
    ],
    steps: [], logs: [], ...over,
  } as unknown as SettleApply
}

/** 造一张草稿批内行 (V236 刀③ 编辑批次预填用): 数量 120 / 价 0.85; 明细类型随供应商 (组合 key 要对上) */
function mkDraftBatchRow(id: string, sup: string, over: Partial<SettleApply> = {}): SettleApply {
  return {
    id, at: '2026-11-10 10:00', pm: '沈枭雄', sup, proj: 'PRJ-D101',
    month: '2026-10', payMonth: '2026-11', payer: '镇江嘉创', way: '月末全付',
    state: '草稿', ver: 1, note: '一批三家核对用', batch: 'BT-202611-009',
    lines: [
      { type: sup === 'S001' ? '内容审核' : '违规归类', unit: '条', stage: '标注', qty: 120, price: 0.85, amount: 102, coef: 100, bonus: 0, note: '', priceEdited: false, amountEdited: false },
    ],
    steps: [], logs: [], ...over,
  } as unknown as SettleApply
}

// 时钟冻结 (2026-11-16 修): splitBatch 按「付款月 15 号是否已过」改口径, 断言里写死了
// 「月中批 2026-11-15 / 月末批 2026-11-30」—— 不冻时钟则过了 15 号必红, 与本文件无关的代码零改动。
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date('2026-11-01T09:00:00'))
  D101.bizOwners = ['林川']
  document.body.innerHTML = ''
})

describe('发起形态（新建）', () => {
  it('顶栏展示面包屑、家数/项数规模徽标与商务负责人；遮罩判脏协议生效', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    expect(m.text()).toContain('结算管理')
    expect(m.text()).toContain('1 家 · 1 项')
    expect(m.text()).toContain('林川')
    expect(m.el.innerHTML).toContain('width: min(1600px, 96vw)')

    // 未改动点遮罩直接关闭
    m.el.querySelector<HTMLElement>('.bg-ink\\/35')!.click()
    await tick()
    expect(m.closed()).toBe(1)

    // 有改动点遮罩弹放弃确认
    const m2 = mountModal({ project: D101 })
    await m2.open()
    await m2.fill(m2.cells()[0]!, '88')
    m2.el.querySelector<HTMLElement>('.bg-ink\\/35')!.click()
    await tick()
    expect(m2.closed()).toBe(0)
    expect(m2.text()).toContain('放弃')
  })

  it('发起形态（新建）标题逐字；页脚那句「提交后明细就锁定了」带三枚按钮（2026-11-02 提示文案精简：新建态副题已删，锁定句属不可逆安全信息保留）', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    expect(m.text()).toContain('发起结算申请')
    expect(m.text()).toContain('提交后明细就锁定了，只有被退回时才能改')
    expect(m.buttons()).toEqual(['取消', '存草稿', '提交审批'])
    // 2026-11-05 统一刀：六处下拉（项目/供应商/结算周期/打款公司/付款方式/付款月份）全换装 OaSelect
    // —— 原生 select 零命中（逐枚点名口径见 mountModal 的 oasOf 助手）;
    // 列表优化刀 (2026-11-12): OaTable 分页条「每页」改文字链下拉退役 OaSelect —— .oas 恰六枚 (全为表单)
    expect(m.el.querySelectorAll('select')).toHaveLength(0)
    expect(m.el.querySelectorAll('.oas')).toHaveLength(6)
  })
  // 2026-11-02 提示文案精简: 供应商/结算周期/打款公司/付款方式/付款月份 五处字段旁小字与
  // 结算明细区块顶部说明 (含「最终金额 = Σ(...)」) 已删, 原「六字段的提示逐字照 SRC」钉随之撤。
  it('全局入口的下拉包含已终止/已完结项目（不再过滤，选中时二次确认, ADR 0011）', async () => {
    const m = mountModal({})
    await m.open()
    const names = await m.projOpenNames()
    const locked = PROJECTS.filter((p) => p.state === '已终止' || p.state === '已收款')
    expect(locked.length).toBeGreaterThan(0)
    expect(names.some((n) => locked.some((p) => n.startsWith(`${p.name}（`)))).toBe(true)
    const first = PROJECTS[0]!
    expect(m.projCurText()).toBe(`${first.name}（${first.id}）`)
  })
  it('全局入口无任何项目时提示当前没有可发起结算的项目', async () => {
    const saved = PROJECTS.splice(0, PROJECTS.length)
    try {
      const m = mountModal({})
      await m.open()
      expect(m.text()).toContain('当前没有可发起结算的项目')
      await m.click('提交审批')
      expect(m.errLine()).toContain('当前没有可发起结算的项目')
      expect(m.saved()).toBe(0)
    } finally {
      PROJECTS.push(...saved)
    }
  })
  it('打款公司下拉显「短名 · 工商全称」（SRC 同形），值仍是短名 —— 结算单按它聚合', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    // 头部空值槽词面照原 <option value="">（未选时显在壳的 placeholder 上）
    expect(m.companyCur()).toBe('请选择打款公司')
    const opts = await m.companyOptions()
    expect(opts[0]).toBe('请选择打款公司')
    expect(opts).toContain('镇江嘉创 · 镇江嘉创网络科技有限公司')
    await m.pick(2, '镇江嘉创')
    // 值/标签分离：回显词面带工商全称；落库值=短名的值级钉在「提交落库」用例的 payer 上
    expect(m.companyCur()).toBe('镇江嘉创 · 镇江嘉创网络科技有限公司')
  })
  it('明细表九列（合并环节/队列与数据类型/日报参考，新增实时「结算小计」列），行只从该供应商的计价组合展开', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    expect([...m.el.querySelectorAll('thead th')].map((t) => t.textContent?.trim())).toEqual([
      '执行环节 / 队列', '数据类型 / 单位 · 日报参考', '结算数量', '定价（含税）', '结算金额', '系数（%）', '奖惩金额', '结算小计', '备注',
    ])
    expect(m.el.querySelector('thead th.sub-col')?.textContent?.trim()).toBe('结算小计')
    expect(m.rows().length).toBe(1)
    expect(m.text()).toContain('内容审核')
    expect(m.text()).toContain('该供应商可结算的计价明细：1 条（内容审核/条）')
  })
  it('结算数量默认 0：显示为空（placeholder 默认值 0），点击直接键入即可覆盖，不自动全选', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    const qty = m.cells()[0]!
    expect(qty.value).toBe('')
    expect(qty.placeholder).toBe('0')
    await m.fill(qty, '100')
    expect(qty.value).toBe('100')
    // 手敲的 0 不是默认值，照常显示
    await m.fill(qty, '0')
    expect(qty.value).toBe('0')
  })
  it('项目详情入口项目锁死、结算周期可改；付款方式默认「月中月末各半」不是下拉第一项', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    expect(m.projLocked()).toBe(true)
    // 付款方式值=词面（码表固定值），回显即值；BR-STL-13 缺省落在 METHODS[2] 不是第一项
    expect(m.cur('付款方式')).toBe('月中月末各半')
  })
  it('付款日预显随付款方式与付款月份改口（同一份 splitBatch，不再在弹窗里自己拼日期）', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    await m.monthPick(1, '2026-11')
    expect(m.text()).toContain('月中月末各半 · 月中批 2026-11-15 · 月末批 2026-11-30')
    await m.pick(3, '月末全付')
    expect(m.text()).toContain('付款日：月末全付（2026-11-30）')
  })
  it('项目没指定商务负责人时表单即阻断并指引补充（对齐后端 STL-0026）', async () => {
    D101.bizOwners = []
    const m = mountModal({ project: D101 })
    await m.open()
    expect(m.text()).toContain('尚未指定商务负责人')
    const submitBtn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.includes('提交审批'))!
    const draftBtn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.includes('存草稿'))!
    expect(submitBtn.disabled).toBe(true)
    expect(draftBtn.disabled).toBe(true)
  })
  it('该期没有生效价格区间：仅中性提示手填，正式提交正数量行缺单价/合计不大于零被拦', async () => {
    const prevBiz = D101.bizOwners
    D101.bizOwners = ['林川']
    try {
      const m = mountModal({ project: D101 })
      await m.open()
      await m.monthPick(0, '2026-06')
      expect(m.text()).toContain('当期无参考价，请手动填写执行结算单价')
      expect(m.text()).not.toContain('无生效价格区间 —— 去项目详情补一条再结算')
      expect(m.cells()[1]!.placeholder).toBe('待定')
      expect(m.cells()[1]!.value).toBe('')
      await m.pick(2, '镇江嘉创')
      await m.fill(m.cells()[0], '100')
      await m.click('提交审批')
      expect(m.errLine()).toContain('未填写执行结算单价')
      expect(m.saved()).toBe(0)
      await m.fill(m.cells()[1], '0')
      await m.click('提交审批')
      expect(m.errLine()).toContain('金额合计必须大于 0')
      expect(m.saved()).toBe(0)
      await m.fill(m.cells()[1], '1')
      await m.click('提交审批')
      expect(m.saved()).toBe(1)
    } finally {
      D101.bizOwners = prevBiz
    }
  })
  it('手改过的定价与数量，换结算周期不许被新月份的自动值冲掉', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    await m.monthPick(0, '2026-07')
    await m.fill(m.cells()[0], '100')
    await m.fill(m.cells()[1], '0.85')
    expect(m.cells()[2]!.value).toBe('85')
    await m.monthPick(0, '2026-09')
    expect(m.cells()[1]!.value).toBe('0.85')
    expect(m.cells()[0]!.value).toBe('100')
    expect(m.cells()[2]!.value).toBe('85')
  })
  it('没手改过的格子跟着新月份重取价（2026-07 档 0.8 → 2026-09 档 0.9）', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    await m.monthPick(0, '2026-07')
    expect(m.cells()[1]!.value).toBe('0.8')
    await m.monthPick(0, '2026-09')
    expect(m.cells()[1]!.value).toBe('0.9')
  })
  it('付款月份没人动过就跟着结算周期走，人点过一次之后不再跟着改（省得每次手动对齐，也别覆盖手选的）', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    await m.monthPick(0, '2027-03')
    expect(m.monthVal(1)).toBe('2027-03')
    await m.monthPick(1, '2027-06')
    await m.monthPick(0, '2027-04')
    expect(m.monthVal(1)).toBe('2027-06')
  })
  it('付款月份早于结算周期月 → 提交被挡并说清是哪两个月（BR-STL-16.2）', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    await m.monthPick(0, '2026-07')
    await m.pick(2, '镇江嘉创')
    await m.fill(m.cells()[0], '100')
    await m.monthPick(1, '2026-05')
    await m.click('提交审批')
    expect(m.errLine()).toBe('付款月份（2026-05）不能早于结算周期月（2026-07）')
    expect(m.saved()).toBe(0)
  })
  it('全局入口换项目 → 旧供应商不属于新项目时回落新项目可发起档第一家（启用 ∧ 材料未过期），明细按新组合重铺', async () => {
    const m = mountModal({})
    await m.open()
    const cur = m.supId()
    const target = PROJECTS.find((p) =>
      p.parties.length && p.state !== '已终止' && p.state !== '已收款'
      && !p.parties.some((q) => q.sup === cur) && p.parties.some((q) => supUsableOf(q.sup)))
    expect(target).toBeTruthy()
    await m.projPick(target!.name)
    const first = target!.parties.find((q) => supUsableOf(q.sup))!
    expect(m.supId()).toBe(first.sup)
    expect(m.rows().length).toBe(first.items.length)
  })
  it('换项目 → 旧供应商仍属于新项目则保留（旧逻辑一律换第一家，会把共享供应商冲掉）', async () => {
    const m = mountModal({})
    await m.open()
    // PMU446KKY 与 PRJ-D101 共享 S001：先换到 D101 回落第一家 S001，再换回来时 S001 仍属于 PMU446KKY
    const shared = PROJECTS.find((p) => p.parties.length >= 2 && p.parties.some((q) => q.sup === 'S001'))!
    expect(shared.parties[0]!.sup).not.toBe('S001')
    await m.projPick(D101.name)
    expect(m.supId()).toBe('S001')
    await m.projPick(shared.name)
    expect(m.supId()).toBe('S001')
  })
  it('行内带入的供应商属于该项目 → 首开保留（旧 watcher 会把它覆盖成第一家，本刀修的就是这个）', async () => {
    const m = mountModal({ project: D101, supId: 'S002' })
    await m.open()
    expect(D101.parties[1]!.sup).toBe('S002')
    expect(m.supId()).toBe('S002')
  })
  it('带入值不属于该项目（含全局入口空值）→ 回落启用档第一家', async () => {
    const m = mountModal({ project: D101, supId: 'S004' })
    await m.open()
    expect(m.supId()).toBe(D101.parties[0]!.sup)
  })
  it('供应商下拉只列可发起档（非启用/材料过期不出现在 options，B4 材料闸同滤）；全不可发起时给显式空态', async () => {
    const s1 = SUPPLIERS.find((x) => x.id === 'S001')!
    const s2 = SUPPLIERS.find((x) => x.id === 'S002')!
    const keep1 = s1.status
    const keep2 = s2.status
    try {
      s2.status = SUPPLIER_STATES.pending
      const m = mountModal({ project: D101 })
      await m.open()
      // 候选读弹层词面（值=词面的单射映射 supName，同原 option value 的值级口径）
      expect(await m.supOptions()).toEqual([supName('S001')])
      s1.status = SUPPLIER_STATES.disabled
      const m2 = mountModal({ project: D101 })
      await m2.open()
      // 全不可发起 = 显式空值槽：词面照原 <option value=""> 文案，现显在壳的 placeholder 上
      // （placeholder 不进 textContent，原 m2.text() 断言随 DOM 口径一并换成壳上读词面）
      expect(m2.supCur()).toBe('该项目的供应商均不可发起结算（非启用或材料已过期）')
    } finally {
      s1.status = keep1
      s2.status = keep2
    }
  })
  it('供应商启用但材料过期 → 同样不进下拉（B4 材料闸, 后端 STL-0022 前端口径）', async () => {
    // S002 种子即「启用 ∧ 执照过期」: D101 下拉只剩 S001
    const m = mountModal({ project: D101 })
    await m.open()
    expect(await m.supOptions()).toEqual([supName('S001')])
  })
  it('编辑在途单的现值已是非启用档 → 追加在 options 尾部保显示，不显空白', async () => {
    const s = SUPPLIERS.find((x) => x.id === 'S001')!
    const keep = s.status
    try {
      s.status = SUPPLIER_STATES.pending
      const m = mountModal({ exist: mkReturned() })
      await m.open()
      // 锁死 = .dis 档（禁用壳点不开面板，词面断言走回显）
      expect(m.supLocked()).toBe(true)
      // 回显 = supName 词面：若 S001 没被追加进 options，labelTextOf 会回退裸值 'S001' ——
      // 显成 supName 词面本身就证明「追加在尾部保显示，不显空白」成立
      expect(m.supCur()).toBe(supName('S001'))
    } finally {
      s.status = keep
    }
  })
  it('提交前拦截缺失门户账号与合计金额不大于零 (对齐后端 STL-0043/STL-0044)', async () => {
    const party = D101.parties.find((q) => q.sup === 'S001')!
    const prev = party.supAccount
    const snapshot = SETTLE_APPLIES.map((a) => a)
    try {
      party.supAccount = false
      const m = mountModal({ project: D101 })
      await m.open()
      await m.monthPick(0, '2026-07')
      await m.pick(2, '镇江嘉创')
      await m.fill(m.cells()[0], '100')
      await m.click('提交审批')
      expect(m.errLine()).toContain('系统账号')
      expect(m.errLine()).toContain('门户账号')
      expect(m.errLine()).not.toContain('请先')
      expect(m.errLine()).not.toContain('联系')
      expect(m.saved()).toBe(0)
      await m.click('存草稿')
      expect(m.saved()).toBe(1)
    } finally {
      party.supAccount = prev
      SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...snapshot)
    }
    const m2 = mountModal({ project: D101 })
    await m2.open()
    await m2.monthPick(0, '2026-07')
    await m2.pick(2, '镇江嘉创')
    await m2.fill(m2.cells()[0], '100')
    await m2.fill(m2.cells()[1], '0')
    await m2.click('提交审批')
    expect(m2.errLine()).toContain('金额合计必须大于 0')
    expect(m2.saved()).toBe(0)
  })
  it('提交落库：明细走当期带出价，铺好的金额不算「手动覆盖」，系数归一化成 100', async () => {
    const before = SETTLE_APPLIES.length
    const m = mountModal({ project: D101 })
    await m.open()
    await m.monthPick(0, '2026-07')
    await m.pick(2, '镇江嘉创')
    await m.fill(m.cells()[0], '100')
    await m.click('提交审批')
    expect(SETTLE_APPLIES.length).toBe(before + 1)
    const row = SETTLE_APPLIES[0]!
    expect(row.state).toBe('待商务审批')
    // 打款公司落库值 = 短名（下拉词面带工商全称，值/标签分离 —— 「值仍是短名，结算单按它聚合」的值级钉）
    expect(row.payer).toBe('镇江嘉创')
    expect(row.lines[0]).toMatchObject({ qty: 100, price: 0.8, amount: 80, coef: 100, priceEdited: false, amountEdited: false })
  })
  it('回执由表单自己发（SRC write 同位）：提交 / 存草稿两句话，两处入口不会漏一处', async () => {
    toasts.splice(0)
    const m = mountModal({ project: D101 })
    await m.open()
    await m.monthPick(0, '2026-07')
    await m.pick(2, '镇江嘉创')
    await m.fill(m.cells()[0], '100')
    await m.click('存草稿')
    expect(toasts.map((t) => t.msg)).toContain('已存为草稿')
    await m.fill(m.cells()[0], '100')
    await m.click('提交审批')
    expect(toasts.map((t) => t.msg)).toContain('已提交，进入商务审批')
  })
  it('存草稿同样要求打款公司 (2026-12-17 刀 2): 未选即红不落库', async () => {
    const before = SETTLE_APPLIES.length
    const m = mountModal({ project: D101 })
    await m.open()
    await m.fill(m.cells()[0], '100')
    await m.click('存草稿')
    expect(m.errLine()).toBe('打款公司必填，请手动选择')
    expect(m.saved()).toBe(0)
    expect(SETTLE_APPLIES.length).toBe(before)
  })
  it('批次化（V236）: 添加供应商 ⇒ 第二条明细默认下一家未占用的可发起档；同批已选供应商在下拉里不再出现', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    await m.click('添加供应商')
    expect(m.text()).toContain('供应商 2')
    expect(m.text()).toContain('2 家 ·')
    // D101 可发起档只有 S001（S002 材料过期）→ 第二条没有未占用档, 供应商空
    // 2026-11-12: 下拉里直接滤掉其他条目已选的供应商 —— 重复选不出来 (后端 STL-0033 兜直调)。
    expect(m.cur('供应商', 0)).toContain(supName('S001'))
    const opts1 = await m.supOptions(1)
    expect(opts1.some((t) => t.includes(supName('S001')))).toBe(false)
  })
  it('批次化（V236）: 两家一批提交 ⇒ 两张申请各落各的供应商, 备注整批同份, Σ总价可见', async () => {
    const s2 = SUPPLIERS.find((x) => x.id === 'S002')!
    const keep = { status: s2.status, creditExp: s2.creditExp, licenseExp: s2.licenseExp, legalIdExp: s2.legalIdExp }
    try {
      // 状态与三源材料一并放开 (supUsableOf = 启用 ∧ 三源任一未过期)
      s2.status = SUPPLIER_STATES.active
      s2.creditExp = '2030-12-31'
      s2.licenseExp = '2030-12-31'
      s2.legalIdExp = '2030-12-31'
      const before = SETTLE_APPLIES.length
      const m = mountModal({ project: D101 })
      await m.open()
      await m.click('添加供应商')
      // 第二条默认下一家未占用 = S002（本用例临时放开材料闸）
      await m.pick(2, '镇江嘉创')
      await m.pick(2, '镇江嘉创', 1)
      await m.fill(m.cells()[0], '100')
      await m.fill(m.cells(1)[0], '50')
      expect(m.text()).toContain('本批合计（2 家）')
      await m.click('提交审批（2 家）')
      expect(SETTLE_APPLIES.length).toBe(before + 2)
      const sups = [SETTLE_APPLIES[0]!.sup, SETTLE_APPLIES[1]!.sup].sort()
      expect(sups).toEqual(['S001', 'S002'])
      expect(SETTLE_APPLIES[0]!.note).toBe(SETTLE_APPLIES[1]!.note)
    } finally {
      s2.status = keep.status
      s2.creditExp = keep.creditExp
      s2.licenseExp = keep.licenseExp
      s2.legalIdExp = keep.legalIdExp
    }
  })
})

describe('批量条目稳定键与文本格校验', () => {
  it('删除首家供应商不清空后续供应商已填明细（稳定唯一键）', async () => {
    const s2 = SUPPLIERS.find((x) => x.id === 'S002')!
    const keep = { status: s2.status, creditExp: s2.creditExp, licenseExp: s2.licenseExp, legalIdExp: s2.legalIdExp }
    try {
      s2.status = SUPPLIER_STATES.active
      s2.creditExp = '2030-12-31'
      s2.licenseExp = '2030-12-31'
      s2.legalIdExp = '2030-12-31'
      const m = mountModal({ project: D101 })
      await m.open()
      await m.click('添加供应商')
      expect(m.supCur()).toBe(supName('S001'))
      expect(m.cur('供应商', 1)).toContain(supName('S002'))
      await m.fill(m.cells(1)[0]!, '50')
      const dels = [...m.el.querySelectorAll<HTMLButtonElement>('tfoot button')].filter((b) => (b.textContent ?? '').trim() === '删除此家')
      expect(dels.length).toBe(2)
      dels[0]!.click()
      await tick()
      expect(m.rows().length).toBe(1)
      expect(m.cells(0)[0]!.value).toBe('50')
      expect(m.supCur()).toBe(supName('S002'))
    } finally {
      s2.status = keep.status
      s2.creditExp = keep.creditExp
      s2.licenseExp = keep.licenseExp
      s2.legalIdExp = keep.legalIdExp
    }
  })

  it('提交前校验数量/单价/手填金额/奖惩为合法十进制且数量单价金额非负', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    await m.monthPick(0, '2026-07')
    await m.pick(2, '镇江嘉创')
    await m.fill(m.cells()[0]!, '-1')
    await m.click('提交审批')
    expect(m.errLine()).toContain('结算数量不能小于 0')
    await m.fill(m.cells()[0]!, '100')
    await m.fill(m.cells()[1]!, 'abc')
    await m.click('提交审批')
    expect(m.errLine()).toContain('执行结算单价不是数字')
    await m.fill(m.cells()[1]!, '-0.5')
    await m.click('提交审批')
    expect(m.errLine()).toContain('执行结算单价不能小于 0')
    await m.fill(m.cells()[1]!, '0.8')
    await m.fill(m.cells()[2]!, 'abc')
    await m.click('提交审批')
    expect(m.errLine()).toContain('结算金额不是数字')
    await m.fill(m.cells()[2]!, '-1')
    await m.click('提交审批')
    expect(m.errLine()).toContain('结算金额不能小于 0')
    await m.fill(m.cells()[2]!, '80')
    await m.fill(m.cells()[4]!, 'abc')
    await m.click('提交审批')
    expect(m.errLine()).toContain('奖惩金额不是数字')
    expect(m.saved()).toBe(0)
  })

  it('奖惩允许负数（罚填负数）并与 App 方向选择同口径；提交前拦截文案零操作指引', async () => {
    const snapshot = SETTLE_APPLIES.map((a) => a)
    try {
      const m = mountModal({ project: D101 })
      await m.open()
      await m.monthPick(0, '2026-07')
      await m.pick(2, '镇江嘉创')
      await m.fill(m.cells()[0]!, '100')
      await m.fill(m.cells()[1]!, '0.8')
      await m.fill(m.cells()[4]!, '-5')
      await m.click('提交审批')
      expect(m.saved()).toBe(1)
      expect(SETTLE_APPLIES[0]!.lines[0]!.bonus).toBe(-5)
    } finally {
      SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...snapshot)
    }
  })
})

describe('修改重提形态（传 exist）', () => {
  it('标题点明是哪张单，副题点明版本与「五个审批节点全部重走」，顶上复述上一轮意见', async () => {
    const m = mountModal({ exist: mkReturned() })
    await m.open()
    expect(m.text()).toContain('修改并重新提交：SA-T-001')
    expect(m.text()).toContain('同一实例重提，版本 v2 · 五个审批节点全部重走')
    expect(m.text()).toContain('上一轮意见：合格率未达标，请重核数量')
  })
  it('没有「存草稿」（重提是走链不是回草稿），主按钮改叫「重新提交」', async () => {
    const m = mountModal({ exist: mkReturned() })
    await m.open()
    expect(m.buttons()).toEqual(['取消', '重新提交'])
  })
  it('明细用单子上原来的数而不是日报新值；上一轮改过的定价换月也不动', async () => {
    const m = mountModal({ exist: mkReturned() })
    await m.open()
    expect(m.cells()[0]!.value).toBe('120')
    expect(m.cells()[1]!.value).toBe('0.85')
    await m.monthPick(0, '2026-09')
    expect(m.cells()[1]!.value).toBe('0.85')
    expect(m.cells()[0]!.value).toBe('120')
  })
  it('重提时供应商与项目都锁死（换供应商 = 换一批组合，那张单就不是原来那张）', async () => {
    const m = mountModal({ exist: mkReturned() })
    await m.open()
    // 项目/供应商两格都挂 OaSelect：锁死 = .dis 档；锁死态面板开不了，唯一项以当前回显词面钉（= 本张项目名）
    expect(m.projLocked()).toBe(true)
    expect(m.projCurText()).toBe(`${D101.name}（${D101.id}）`)
    expect(m.supLocked()).toBe(true)
  })
  it('原供应商已被移出项目 → 显式挡住并说清是谁，不静默换成别人的组合', async () => {
    const m = mountModal({ exist: mkReturned({ sup: 'S004' }) })
    await m.open()
    expect(m.text()).toContain('原供应商「')
    expect(m.text()).toContain('已不在本项目的供应商列表里，无法在此修改重提')
    await m.click('重新提交')
    expect(m.errLine()).toContain('无法在此修改重提')
    expect(m.saved()).toBe(0)
  })
  it('原明细的某个组合已被从计价明细里删掉 → 点名是哪一条', async () => {
    const m = mountModal({ exist: mkReturned({ lines: [{ type: '别的类型', unit: '组', stage: '标注', qty: 1, price: 1, amount: 1, coef: 100, bonus: 0, note: '' } as never] }) })
    await m.open()
    expect(m.text()).toContain('「别的类型 · 组」')
    expect(m.text()).toContain('已不在该供应商的计价明细里，不能直接重提')
  })
  it('提交重提：这一轮改的话写进行里，状态回「待商务审批」全链重走', async () => {
    const e = mkReturned()
    const m = mountModal({ exist: e })
    await m.open()
    await m.fill(m.cells()[0], '150')
    await m.click('重新提交')
    expect(m.saved()).toBe(1)
    expect(e.state).toBe('待商务审批')
    expect(e.lines[0]).toMatchObject({ qty: 150, price: 0.85, amount: 127.5, coef: 100 })
    expect(e.steps.some((s) => s.node === 'PM 提交' || s.node === 'PM 重新提交')).toBe(true)
    // 重提的回执与新建不同句：这一趟是全链重走，不是「进入商务审批」那一句
    expect(toasts.map((t) => t.msg)).toContain('已重新提交，版本留痕，全链路重走')
  })
  it('明细表新增实时「结算小计」列与按列对齐的 tfoot 合计行，编辑数量/单价/金额/系数/奖惩实时联动行小计、本家小计与底栏总额；单家/重提隐藏删除钮', async () => {
    const m = mountModal({ exist: mkReturned({ lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 120, price: 0.85, amount: 102, coef: 100, bonus: 0, note: '超长备注文本悬停显示全量', priceEdited: true, amountEdited: false }] }) })
    await m.open()
    expect(m.el.querySelector('.oa-sum-bar')).toBeNull()
    const tfoot = m.el.querySelector('tfoot') as HTMLElement | null
    expect(tfoot).not.toBeNull()
    expect(tfoot!.textContent).toContain('本家合计')
    expect(tfoot!.textContent).toContain('102.00')
    // 重提态隐藏「删除此家」
    expect([...m.el.querySelectorAll('button')].some((b) => (b.textContent ?? '').includes('删除此家'))).toBe(false)
    // 行小计格高亮
    const subCell = m.rows()[0]!.querySelector('td.sub-cell') as HTMLElement
    expect(subCell.textContent?.trim()).toBe('102.00')

    await m.fill(m.cells()[0]!, '100')
    await m.fill(m.cells()[1]!, '2')
    await m.fill(m.cells()[3]!, '50')
    await m.fill(m.cells()[4]!, '-10')
    expect(subCell.textContent?.trim()).toBe('90.00')
    expect(tfoot!.textContent).toContain('200.00')
    expect(tfoot!.textContent).toContain('100.00')
    expect(tfoot!.textContent).toContain('-10.00')
    expect(tfoot!.querySelector('td.sub-foot')?.textContent?.trim()).toBe('90.00')
    expect(m.text()).toMatch(/本家小计\s*90\.00/)

    // 手改结算金额联动行小计与 tfoot
    await m.fill(m.cells()[2]!, '300')
    expect(subCell.textContent?.trim()).toBe('140.00')
    expect(tfoot!.querySelector('td.sub-foot')?.textContent?.trim()).toBe('140.00')
    expect(m.text()).toMatch(/本家小计\s*140\.00/)
    expect(m.text()).toContain('结算申请总额：140.00')
  })

  it('多家供应商分组卡 4 色循环区分且序号徽标与「删除此家」在 tfoot 右侧格', async () => {
    const s2 = SUPPLIERS.find((x) => x.id === 'S002')!
    const keep = { status: s2.status, creditExp: s2.creditExp, licenseExp: s2.licenseExp, legalIdExp: s2.legalIdExp }
    try {
      s2.status = SUPPLIER_STATES.active
      s2.creditExp = '2030-12-31'
      s2.licenseExp = '2030-12-31'
      s2.legalIdExp = '2030-12-31'
      const m = mountModal({ project: D101 })
      await m.open()
      // 单家不显示删除钮
      expect([...m.el.querySelectorAll('button')].some((b) => (b.textContent ?? '').includes('删除此家'))).toBe(false)
      await m.click('添加供应商')
      expect(m.text()).toContain('供应商 1')
      expect(m.text()).toContain('供应商 2')
      // ADR 0025: 供应商多卡按有序低饱和色盘轮转区分（3.5px 左色条）
      const cards = [...m.el.querySelectorAll<HTMLElement>('.rounded-\\[10px\\].border.border-line-2.bg-bg')]
        .filter((c) => c.style.borderLeftWidth === '3.5px')
      expect(cards.length).toBeGreaterThanOrEqual(2)
      expect(new Set(cards.map((c) => c.style.borderLeftColor)).size).toBeGreaterThanOrEqual(2)
      const tfoots = [...m.el.querySelectorAll('tfoot')]
      expect(tfoots).toHaveLength(2)
      for (const tf of tfoots) {
        const lastCell = tf.querySelector('tr td:last-child')
        expect(lastCell?.textContent?.trim()).toBe('删除此家')
      }
    } finally {
      s2.status = keep.status
      s2.creditExp = keep.creditExp
      s2.licenseExp = keep.licenseExp
      s2.legalIdExp = keep.legalIdExp
    }
  })
})

describe('固定页脚总额（四形态统一）', () => {
  function footerText(m: ReturnType<typeof mountModal>): string {
    const cancelBtn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '取消')
    return cancelBtn?.parentElement?.textContent ?? ''
  }

  it('新建 / 编辑草稿与批次 / 单张重提 / 整批重提统一在固定页脚常驻总额且实时重算', async () => {
    const mn = mountModal({ project: D101 })
    await mn.open()
    expect(footerText(mn)).toContain('结算申请总额：0.00')

    const m = mountModal({ exist: mkReturned({ lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 120, price: 0.85, amount: 102, coef: 100, bonus: 0, note: '', priceEdited: true, amountEdited: false }] }) })
    await m.open()
    expect(footerText(m)).toContain('结算申请总额：102.00')
    await m.fill(m.cells()[0]!, '200')
    expect(footerText(m)).toContain('结算申请总额：170.00')

    const md = mountModal({ batch: [mkDraftBatchRow('SA-2611-211', 'S001')] })
    await md.open()
    expect(footerText(md)).toContain('结算申请总额：102.00')

    const mdb = mountModal({ batch: [mkDraftBatchRow('SA-2611-212', 'S001'), mkDraftBatchRow('SA-2611-213', 'S002')] })
    await mdb.open()
    expect(footerText(mdb)).toContain('本批合计（2 家）：204.00')
    expect(mdb.text().match(/本批合计/g)).toHaveLength(1)

    const rows = [
      mkReturned({ id: 'SA-2612-311', batch: 'BT-202612-311', sup: 'S001', lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, coef: 100, bonus: 0, note: '', priceEdited: true, amountEdited: false }] }),
      mkReturned({ id: 'SA-2612-312', batch: 'BT-202612-311', sup: 'S002', lines: [{ type: '违规归类', unit: '条', stage: '质检', qty: 50, price: 2, amount: 100, coef: 100, bonus: 0, note: '', priceEdited: false, amountEdited: false }] }),
    ]
    const mb = mountModal({ batch: rows })
    await mb.open()
    expect(footerText(mb)).toContain('本批合计（2 家）：200.00')
    // 整页仅出现一次「本批合计」，正文不再重复
    expect(mb.text().match(/本批合计/g)).toHaveLength(1)
  })
})

describe('整批重提形态（传 batch 且全为已回退, 2026-12-21 批次抽屉刀）', () => {
  it('按批内全部供应商预填多条目: 标题点名批次键, 供应商锁定、不可增删条目; 提交后整批回待商务审批', async () => {
    const rows = [
      mkReturned({ id: 'SA-2612-301', batch: 'BT-202612-301', sup: 'S001', lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 120, price: 0.85, amount: 102, coef: 100, bonus: 0, note: '上轮核过 120 条', priceEdited: true, amountEdited: false }] }),
      mkReturned({ id: 'SA-2612-302', batch: 'BT-202612-301', sup: 'S002', note: '两批一起回退', lines: [{ type: '违规归类', unit: '条', stage: '质检', qty: 50, price: 1.2, amount: 60, coef: 100, bonus: 0, note: '', priceEdited: false, amountEdited: false }] }),
    ]
    const m = mountModal({ batch: rows })
    await m.open()
    expect(m.text()).toContain('修改并重新提交：BT-202612-301')
    expect(m.text()).toContain('同一实例重提，版本 v2 · 五个审批节点全部重走')
    expect(m.text()).toContain('上一轮意见：合格率未达标，请重核数量')
    expect(m.buttons()).toEqual(['取消', '重新提交'])
    expect(m.buttons()).not.toContain('添加供应商')
    expect(m.supLocked()).toBe(true)
    expect(m.projLocked()).toBe(true)
    expect(m.cells()[0]!.value).toBe('120')
    await m.click('重新提交')
    expect(m.saved()).toBe(1)
    expect(rows.every((r) => r.state === '待商务审批')).toBe(true)
    expect(rows.every((r) => r.steps.at(-1)?.node === 'PM 提交')).toBe(true)
  })
})

describe('编辑草稿批次形态（传 batch, V236 刀③）', () => {
  /** 临时放开 S002 材料闸 (照「两家一批提交」用例的做法), 让批内两行用两家供应商 */
  function withS2Usable(): { s2: typeof SUPPLIERS[number], restore: () => void } {
    const s2 = SUPPLIERS.find((x) => x.id === 'S002')!
    const keep = { status: s2.status, creditExp: s2.creditExp, licenseExp: s2.licenseExp, legalIdExp: s2.legalIdExp }
    s2.status = SUPPLIER_STATES.active
    s2.creditExp = '2030-12-31'
    s2.licenseExp = '2030-12-31'
    s2.legalIdExp = '2030-12-31'
    return { s2, restore: () => { s2.status = keep.status; s2.creditExp = keep.creditExp; s2.licenseExp = keep.licenseExp; s2.legalIdExp = keep.legalIdExp } }
  }
  it('按批内草稿行预填多条目: 标题点名批次号, 项目锁死, 各条目回填草稿的 供应商/周期/打款口径, 备注整批同份', async () => {
    const { restore } = withS2Usable()
    try {
      const m = mountModal({ batch: [mkDraftBatchRow('SA-2611-201', 'S001'), mkDraftBatchRow('SA-2611-202', 'S002')] })
      await m.open()
      expect(m.text()).toContain('编辑结算批次：BT-202611-009')
      expect(m.projLocked()).toBe(true)
      expect(m.text()).toContain('供应商 2')
      expect(m.supCur()).toBe(supName('S001'))
      expect(m.cur('付款方式', 1)).toBe('月末全付')
      // 整批补充说明内联于底栏输入框 (非 textarea)
      expect((m.el.querySelector<HTMLInputElement>('input[placeholder*="补充说明"]')!).value).toBe('一批三家核对用')
      // 页脚照新建形态 (存草稿/提交审批 N 家) —— 编辑批次是「立新批」, 不是重提
      // (条目卡右上角的「删除」钮在 buttons() 前排, 取页脚三枚)
      expect(m.buttons().slice(-3)).toEqual(['取消', '存草稿', '提交审批（2 家）'])
    } finally {
      restore()
    }
  })
  it('明细按草稿数回填 (prefillLines, 不按日报现铺); 提交走 create-batch 立新批, 旧批由列表侧收', async () => {
    const { restore } = withS2Usable()
    try {
      const before = SETTLE_APPLIES.length
      const m = mountModal({ batch: [mkDraftBatchRow('SA-2611-201', 'S001'), mkDraftBatchRow('SA-2611-202', 'S002')] })
      await m.open()
      // 草稿行已填的数 (120 × 0.85) 回填, 不是日报的现值
      expect(m.cells()[0]!.value).toBe('120')
      expect(m.cells()[1]!.value).toBe('0.85')
      expect(m.cells(1)[0]!.value).toBe('120')
      await m.click('提交审批（2 家）')
      expect(m.saved()).toBe(1)
      expect(SETTLE_APPLIES.length).toBe(before + 2)
      const fresh = [SETTLE_APPLIES[0]!, SETTLE_APPLIES[1]!]
      expect(fresh.every((a) => a.state === '待商务审批')).toBe(true)
      // 新批不带旧批号 (批次号换新), 备注整批同份照带
      expect(fresh.every((a) => a.batch !== 'BT-202611-009')).toBe(true)
      expect(fresh[0]!.note).toBe('一批三家核对用')
    } finally {
      restore()
    }
  })
})

describe('计价项停用 (ticket 03): 新申请只列可用项, 草稿/已回退含停用项保留输入并阻断至移除改用有效项', () => {
  const AVAIL_ID = 'PRJ-AVAIL-EDIT-1'
  function availProject(): Project {
    const detail = (id: string, type: string, disabled: boolean) => ({
      id, comboId: id, customerPricingId: 'CP-A', stage: '标', type, unit: '条',
      queue: null, remark: null, ap: 1, baseDone: 0, doneManual: 0, done: 0,
      keyLocked: false, keyLockReasons: [], deleteLocked: false, deleteLockReasons: [],
      pricedSuppliers: [], mountedSuppliers: [], disabled, available: !disabled,
    })
    return {
      id: AVAIL_ID, name: '可用性编辑项目', pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['林川'],
      state: '执行中', customer: 'C101', started: '2026-12-01', deadline: '', accuracy: '',
      createdAt: '2026-12-01 10:00', tags: [], insiders: 0, stages: ['标'],
      customerStageIds: ['1'], customerStageNames: ['标+检'], pricing: [], logs: [],
      pricingRows: [{
        id: 'CP-A', customerPricingId: 'CP-A', customerStageId: '1', customerStageName: '标+检',
        type: '内容审核', unit: '条', queue: null, ar: 10, est: 10, people: 1, remark: null,
        keyLocked: false, keyLockReasons: [], deleteLocked: false, deleteLockReasons: [],
        disabled: false, available: true,
        stages: [{ stage: '标', details: [detail('d1', '内容审核', false), detail('d2', '文本情感', true)] }],
      }],
      parties: [{
        sup: 'S001', items: [
          { comboId: 'd1', type: '内容审核', unit: '条', stage: '标', ap: 1, done: 0 },
          { comboId: 'd2', type: '文本情感', unit: '条', stage: '标', ap: 2, done: 0 },
        ],
      }],
    } as unknown as Project
  }
  function seedProject(): Project {
    const p = availProject()
    PROJECTS.push(p)
    return p
  }
  function cleanup(): void {
    const i = PROJECTS.findIndex((p) => p.id === AVAIL_ID)
    if (i >= 0) PROJECTS.splice(i, 1)
  }
  const disabledLine = {
    comboId: 'd2', type: '文本情感', unit: '条', stage: '标', qty: 120, price: 0.85,
    amount: 102, coef: 100, bonus: 0, note: '原备注', priceEdited: false, amountEdited: false,
  }

  it('新建申请只列可用执行明细 (停用项不出现)', async () => {
    const p = seedProject()
    try {
      const m = mountModal({ project: p })
      await m.open()
      expect(m.rows()).toHaveLength(1)
      expect(m.text()).toContain('内容审核')
      expect(m.text()).not.toContain('文本情感')
    } finally {
      cleanup()
    }
  })

  it('编辑草稿含停用项: 保留输入并明确提示核对, 原样提交被拦; 移除后改用有效项可提交', async () => {
    seedProject()
    try {
      const draft = mkDraftBatchRow('SA-2612-9501', 'S001', {
        proj: AVAIL_ID, month: '2026-12', payMonth: '2026-12', lines: [disabledLine],
      })
      const m = mountModal({ batch: [draft] })
      await m.open()
      expect(m.rows()).toHaveLength(2)
      const disabledRow = m.rows()[1]!
      expect(disabledRow.textContent).toContain('文本情感')
      expect(disabledRow.textContent).toContain('停用')
      expect(disabledRow.textContent).toContain('不可原样提交')
      expect((disabledRow.querySelectorAll('input')[0] as HTMLInputElement).value).toBe('120')
      expect((disabledRow.querySelectorAll('input')[1] as HTMLInputElement).value).toBe('0.85')
      await m.click('提交审批')
      expect(m.errLine()).toContain('文本情感 · 条')
      expect(m.errLine()).toContain('停用')
      expect(m.saved()).toBe(0)
      await m.click('移除')
      expect(m.rows()).toHaveLength(1)
      await m.fill(m.cells()[0]!, '5')
      await m.fill(m.cells()[1]!, '1')
      await m.click('提交审批')
      expect(m.saved()).toBe(1)
      expect(SETTLE_APPLIES[0]!.lines[0]).toMatchObject({ comboId: 'd1', listPrice: 1 })
    } finally {
      cleanup()
    }
  })

  it('已回退申请含停用项: 不能原样重提, 移除后改用有效项可重新提交', async () => {
    seedProject()
    try {
      const exist = mkReturned({ proj: AVAIL_ID, sup: 'S001', lines: [disabledLine as never] })
      const m = mountModal({ exist })
      await m.open()
      expect(m.text()).toContain('停用')
      expect(m.rows()).toHaveLength(2)
      const disabledRow = m.rows()[1]!
      expect((disabledRow.querySelectorAll('input')[0] as HTMLInputElement).value).toBe('120')
      expect((disabledRow.querySelectorAll('input')[1] as HTMLInputElement).value).toBe('0.85')
      await m.click('重新提交')
      expect(m.errLine()).toContain('文本情感 · 条')
      expect(m.errLine()).toContain('停用')
      expect(m.saved()).toBe(0)
      await m.click('移除')
      await m.fill(m.cells()[0]!, '5')
      await m.fill(m.cells()[1]!, '1')
      await m.click('重新提交')
      expect(m.saved()).toBe(1)
      expect(exist.lines[0]).toMatchObject({ comboId: 'd1', listPrice: 1 })
    } finally {
      cleanup()
    }
  })
})
