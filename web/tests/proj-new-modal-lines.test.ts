// 计价配置回旧版 (2026-12-16): 新建项目弹窗 = 旧版平铺表单 (与 ProjEditDrawer 同形第二份, 不抽公共组件):
// 顶部客户环节多选 → 每选一个生成一块计价配置 (块内初始自动一条空行) → 块内多条计价行 (数据类型/单位/队列/AR/
// 预估量/人数/备注) + 按本块客户环节的执行环节逐格拆执行价/手填完成量; 提交带 customerStages / pricingRows。
// 口径锚点: docs/任务计划-计价配置回旧版-2026-12-16.md §3.1
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, createProject, type ProjBaseInput } from '@/data/projects'

stubSession()

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

const WEB = fileURLToPath(new URL('..', import.meta.url))
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8').replace(/\r\n/g, '\n')
const MODAL = read('src/components/ProjNewModal.vue')

describe('新建项目弹窗平铺 UI (源码钉, 照 ProjEditDrawer 同款形状)', () => {
  it('客户环节多选吃配置面快照, 分块块序=勾选顺序, 每块带执行环节标签', () => {
    expect(MODAL).toContain('PRICING_CONFIG.customerStages')
    expect(MODAL).toContain('v-model="stageSel"')
    expect(MODAL).toContain('v-for="(b, bi) in form.blocks"')
    expect(MODAL).toContain('v-for="s in stagesOf(b.stageId)"')
    expect(MODAL).not.toContain("findDictRow('acceptStage')")
    expect(MODAL).not.toContain("appendDictValue('acceptStage', q)")
  })

  it('打开弹窗即拉计价配置面快照 (D4② 消费点即拉)', () => {
    expect(MODAL).toContain('void loadPricingConfig().catch(() => {})')
  })

  it('行内字段: 数据类型/单位（OaSelect 字典）+ 队列（≤100）+ 承接单价（AR）+ 预估量 + 人数 + 备注', () => {
    for (const label of ['数据类型', '计价单位', '队列', '承接单价（AR）', '客户预估量', '供应商人数', '备注']) {
      expect(MODAL, label).toContain(label)
    }
    expect(MODAL).toContain('maxlength="100"')
    expect(MODAL).toContain('v-model="r.queue"')
    expect(MODAL).toContain('v-model="r.ar"')
    expect(MODAL).toContain('v-model="r.people"')
  })

  it('每个执行环节可维护多条执行计价明细（独立类型/单位/队列/参考价/完成量）', () => {
    expect(MODAL).toContain('v-for="s in r.stages"')
    expect(MODAL).toContain('v-for="(d, di) in s.details"')
    expect(MODAL).toContain('v-model="d.ap"')
    expect(MODAL).toContain('v-model="d.doneManual"')
    expect(MODAL).toContain('执行环节 · {{ s.stage }}')
    expect(MODAL).toContain('@click="addDetail(s)"')
  })

  it('块内多条计价行: 初始自动一条空行 (newBlock), 至少留一条 (删除钮仅在 rows.length > 1), 「增加计价行」可用', () => {
    expect(MODAL).toContain('const newBlock = (id: string): BlockDraft => ({ stageId: id, rows: [blankRow(stagesOf(id))] })')
    expect(MODAL).toContain('v-if="b.rows.length > 1"')
    expect(MODAL).toContain('@click="addRow(b)"')
    expect(MODAL).toContain('@click="delRow(b, ri)"')
    expect(MODAL).toContain('增加计价行')
  })

  it('旧三层模板/因子选择撤掉: 无组合模板下拉、无组合行、无 legacy pricing[] 提交、无 DictQuickAdd', () => {
    expect(MODAL).not.toContain('templateOpts')
    expect(MODAL).not.toContain('SysPricingComboDrawer')
    expect(MODAL).not.toContain('form.pricing')
    expect(MODAL).not.toContain('<DictQuickAdd')
    expect(MODAL).not.toContain('增加组合行')
  })

  it('提交体带 customerStages / pricingRows / stages (并集), 不发 lines/customerStage/ar/pricing', () => {
    expect(MODAL).toContain('stages: unionStages(form.customerStages, PRICING_CONFIG.customerStages),')
    expect(MODAL).toContain('customerStages: [...form.customerStages],')
    expect(MODAL).toContain('pricingRows: rows,')
    expect(MODAL).not.toContain('\n      lines,')
    expect(MODAL).not.toContain('customerStage: form.customerStage,')
  })

  it('校验: 未选客户环节 → 行内红字 + 聚焦客户环节多选; 平铺缺项走 flatPricingMissing', () => {
    expect(MODAL).toContain("err.value = '请先选择客户环节'")
    expect(MODAL).toContain('nextTick(() => stagePick.value?.focus())')
    expect(MODAL).toContain('const rowMissing = flatPricingMissing(rows, nameOf)')
    expect(MODAL).toContain("err.value = rowMissing.join('；')")
    expect(MODAL).toContain('const ov = stageOverlap(form.customerStages, PRICING_CONFIG.customerStages)')
  })

  it('取消勾选客户环节先确认 (ConfirmBox), 共享执行环节的新选回退并提示', () => {
    expect(MODAL).toContain('title="取消勾选客户环节"')
    expect(MODAL).toContain('@ok="confirmUncheck"')
    expect(MODAL).toContain('共享执行环节「${stage}」，不能同时选择')
  })
})

describe('数据层 mock 轨: createProject 落平铺 (customerStages / pricingRows)', () => {
  const STAGE_SEED = JSON.parse(JSON.stringify(PRICING_CONFIG.customerStages)) as typeof PRICING_CONFIG.customerStages
  const stubStages = (): void => {
    PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
      { id: 'P-NEW', name: '新客户环节', stages: ['新建环节'], sortNo: 0 })
  }
  afterEach(() => {
    PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length, ...STAGE_SEED.map((r) => ({ ...r, stages: [...r.stages] })))
  })
  const base = (over: Partial<ProjBaseInput> = {}): ProjBaseInput => ({
    name: '平铺新建弹窗测试项目', customer: 'C101', pm: '沈枭雄', started: '2026-12-16', deadline: '',
    accuracy: '', insiders: 0, members: [], tags: [], stages: ['标注'], ...over,
  })

  it('新建带一行一环节格: 组合行默认模板名 + 项目 stages 落并集 + 留痕「创建并配置计价」', async () => {
    const before = PROJECTS.length
    stubStages()
    const row = await createProject(base({
      customerStages: ['P-NEW'], stages: ['新建环节'],
      pricingRows: [{
        customerStageId: 'P-NEW', type: '语音转写', unit: '条', queue: '加急', ar: 1000, est: 50, people: 3,
        stages: [{ stage: '新建环节', ap: 2, doneManual: 10 }],
      }],
    }))
    expect(row.customerStageIds).toEqual(['P-NEW'])
    expect(row.customerStageNames).toEqual(['新客户环节'])
    expect(row.stages).toEqual(['新建环节'])
    expect(row.ar).toBe(1000)
    expect(row.lines?.[0]).toMatchObject({ stage: '新建环节', templateId: '1', templateName: '数据类型×单位' })
    expect(row.lines?.[0]?.combos[0]).toMatchObject({
      vals: { data_type: '语音转写', unit: '条' }, est: 0, ap: 2, doneManual: 10, done: 10, queue: '加急', ar: null, people: 0,
    })
    expect(row.pricingRows?.[0]?.stages[0]?.details?.[0]).toMatchObject({ ap: 2, doneManual: 10, done: 10 })
    expect(row.pricingRows?.[0]?.stages[0]).toMatchObject({ stage: '新建环节', ap: 2, doneManual: 10, done: 10 })
    expect(row.logs[0]).toMatchObject({ act: '创建项目', detail: '创建并配置计价' })
    PROJECTS.splice(before)
  })

  it('无客户环节无行 (pricingRows: []) 不凭空捏行, 留痕「创建」', async () => {
    const before = PROJECTS.length
    stubStages()
    const row = await createProject(base({ customerStages: [], pricingRows: [] }))
    expect(row.lines).toEqual([])
    expect(row.pricingRows).toEqual([])
    expect(row.logs[0]).toMatchObject({ act: '创建项目', detail: '创建' })
    PROJECTS.splice(before)
  })
})
