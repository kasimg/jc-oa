// T2 计价行三键必填 (PRJ-0029 前端半边, 2026-10-18 定案 1/2/3): 判定单源 projPricingMissing
// (照 projBaseMissing 先例收数据层, 文案与后端 PRJ-0029 / ProjectConstants.LABEL_LINE_* 逐字同源)
// + 提交链 filter 静默丢弃清零 + 两组件接线 (聚合报全 / toast / 聚焦首缺) + 三键 label 加 *。
// 2026-12-15 V297 补刀: 新建弹窗也换三层 (提交 lines, 判定走 projLinesMissing) —— 旧平铺行判定
// projPricingMissing / PROJ_LINE_KEYS 与草稿 blankPricingDraft 零消费者已删。本文件留下更替钉子:
// 删净不许回潮 + 数据层全量行提交/pricingSig 保留 + 新建弹窗三层接线同口径。
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import * as projects from '@/data/projects'

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码, readFileSync ENOENT)
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

describe('T2 · 旧平铺行判定随新建弹窗三层化退役 (死代码禁留, 不许回潮)', () => {
  it('projPricingMissing / PROJ_LINE_KEYS 从数据层删除, 新建弹窗不再引用', () => {
    expect('projPricingMissing' in projects).toBe(false)
    expect('PROJ_LINE_KEYS' in projects).toBe(false)
    const data = read('src/data/projects.ts')
    expect(data).not.toContain('projPricingMissing')
    expect(data).not.toContain('PROJ_LINE_KEYS')
    const modal = read('src/components/ProjNewModal.vue')
    expect(modal).not.toContain('projPricingMissing')
    expect(modal).not.toContain('PROJ_LINE_KEYS')
  })

  it('biz/pricing.ts 的旧平铺行草稿 PricingDraft / blankPricingDraft 同批删除', () => {
    const src = read('src/biz/pricing.ts')
    expect(src).not.toContain('blankPricingDraft')
    expect(src).not.toContain('interface PricingDraft')
    expect(read('src/components/ProjNewModal.vue')).not.toContain('blankPricingDraft')
  })
})

describe('T2 · 提交链 filter 静默丢弃清零 (定案 2, 不留静默通道)', () => {
  it('两组件提交链 filter((r) => r.type) 零命中, 不许回潮', () => {
    for (const f of ['src/components/ProjNewModal.vue', 'src/components/ProjEditDrawer.vue']) {
      expect(read(f)).not.toContain('filter((r) => r.type)')
    }
  })

  it('数据层 create/update 全量行提交 (filter 删除后直接落 d.pricing, 拒绝路径在组件判定 + 后端 PRJ-0029); V297 起缺键不再发该组', () => {
    const data = read('src/data/projects.ts')
    expect(data).toContain('const pricing = d.pricing ?? [] // 全量行提交')
    expect(data).toContain('const pricing = d.pricing ?? [] // 同 create: 全量行提交')
  })

  it('pricingSig 的 filter 保留 —— 它是「计价调整」留痕签名判据 (SRC 沿用, projects-people 有钉), 非提交链, 别顺手清错', () => {
    expect(read('src/data/projects.ts')).toContain('.filter((r) => r.type)')
  })
})

describe('T2 · 组件接线 (聚合报全 + toast + 聚焦首缺)', () => {
  // 2026-12-16 回旧版平铺: 判定单源换成 flatPricingMissing (biz/pricing) + stageOverlap, 缺客户环节先拦
  it('新建弹窗在 projBaseMissing 之后接客户环节必选 + flatPricingMissing: join「；」聚合 + toast err', () => {
    const src = read('src/components/ProjNewModal.vue')
    expect(src).toContain("err.value = '请先选择客户环节'")
    expect(src).toContain('nextTick(() => stagePick.value?.focus())')
    expect(src).toContain('const rowMissing = flatPricingMissing(rows, nameOf)')
    expect(src).toContain("err.value = rowMissing.join('；')")
    expect(src).toContain("toast(err.value, 'err')")
  })

  it('维护抽屉同款接线 (同文案/同判定单源), 两处平铺判定不许分叉', () => {
    const src = read('src/components/ProjEditDrawer.vue')
    expect(src).toContain("err.value = '请先选择客户环节'")
    expect(src).toContain('const rowMissing = flatPricingMissing(rows, nameOf)')
    expect(src).toContain('stageOverlap(form.customerStages, PRICING_CONFIG.customerStages)')
  })
})

describe('T2 · 三层必填 label 加红 * (照基础信息区 text-down 惯例, 定案 1)', () => {
  it('新建弹窗 客户环节 挂 *', () => {
    expect(read('src/components/ProjNewModal.vue')).toContain('客户环节 <span class="text-down">*</span></label>')
  })
})
