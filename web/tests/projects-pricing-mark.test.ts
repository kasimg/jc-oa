// J3「未配价」可视化 → 环节闸定案 5/6 (2026-10-18): 列表行标记不动; 详情页提示条两态 (无环节 /
// 有环节无计价, 互斥、stages 空优先), 两态按钮都直接打开维护抽屉 (跳页签 gotoPricing 退役);
// 砍 syncPricingStages 连带 —— 勾环节只圈计价行 stage 下拉范围, 行手动新增, 无环节禁用新增按钮。
// 判据与后端闸同源: pricing = 自身行 (supplier_id IS NULL), 空 = 后端 PRJ-0033/STL-0020 闸会拦。
import { readFileSync } from 'node:fs'
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PROJECTS_SEED } from '@/data/projects.seed'

const read = (p: string): string => readFileSync(p, 'utf8')

describe('列表「未配价」标记 (projects/index.vue)', () => {
  const page = read('src/views/projects/index.vue')

  it('编号行旁挂 badge warn 小标记, 判据 = 自身行空 (cell-name 槽内 v-if !row.pricing.length, 刀3批1 随 OaTable 迁移改 row 槽参), 照状态徽章同款形态', () => {
    expect(page).toContain('v-if="!row.pricing.length"')
    expect(page).toContain('class="badge warn"')
    expect(page).toContain('未配价')
  })

  it('seed 两态都有演示行 (空 = 标记亮, 非空 = 不出标记), 标记不是死样式', () => {
    expect(PROJECTS_SEED.some((p) => p.pricing.length === 0)).toBe(true)
    expect(PROJECTS_SEED.some((p) => p.pricing.length > 0)).toBe(true)
  })
})

describe('详情未配价提示条两态 (project/index.vue)', () => {
  const page = read('src/views/project/index.vue')

  it('两态 computed 齐备且互斥: noStages 优先渲染 (v-if), noPricing 走 v-else-if', () => {
    expect(page).toContain('const noStages = computed(')
    expect(page).toContain('const noPricing = computed(() => p.value?.pricing.length === 0)')
    expect(page).toContain('v-if="noStages"')
    expect(page).toContain('v-else-if="noPricing"')
  })

  it('无环节态: 文案逐字 + 按钮「去勾选环节」直接打开维护抽屉 (照现有编辑入口同款 drawerOpen 接线)', () => {
    expect(page).toContain('项目尚未选择环节，暂不能配置计价')
    expect(page).toContain('去勾选环节')
  })

  it('有环节无计价态: 文案引 data 常量单源 (E3, T5) + 按钮「去补录」也开维护抽屉', () => {
    expect(read('src/data/projectDerived.ts')).toContain(
      "export const NO_PRICING_NOTICE = '项目尚未配置计价，添加供应商、填报日报、发起结算暂不可用'",
    )
    expect(page).toContain('{{ NO_PRICING_NOTICE }}')
    expect(page).toContain('去补录')
  })

  it('未配价三入口点击拦截 (T5): add/daily/settle 接线过 requirePricing, 未配价只 toast 常量文案不开流程', () => {
    expect(page).toContain('function requirePricing()')
    expect(page).toContain('toast(NO_PRICING_NOTICE, \'err\')')
    expect(page).toContain('@add="onAddSup"')
    expect(page).toContain('@fill="openDaily"')
    // settle 两入口: 供应商行 @settle + 结算页签头发起钮 @click (ProjSettleTab 退役后, V236 刀③ 列表共用 SettleRecordPanel)
    expect(page.match(/@settle="openSettle/g)?.length).toBe(1)
    expect(page).toContain('@click="openSettle(\'\')"')
  })

  it('两态按钮接线 = drawerOpen = true (跳页签 gotoPricing 已退役, 不许回潮)', () => {
    expect(page).not.toContain('gotoPricing')
    expect(page.match(/@click="drawerOpen = true"/g)?.length).toBeGreaterThanOrEqual(3)
  })

  it('提示条位置 = PageTabs 默认槽第一子 (banner-pos §14 归位 2026-11-16: 签行下、签内容之首, 不再漂在页签区上方)', () => {
    // 锚 <Banner 标签 (词面「未配价提示条两态」在 script 区 :93 的 computed 注释里也出现, indexOf 会被它抢先命中)
    const bannerAt = page.indexOf('<Banner')
    expect(bannerAt).toBeGreaterThan(-1)
    expect(bannerAt).toBeGreaterThan(page.indexOf('<PageTabs'))
    expect(bannerAt).toBeLessThan(page.indexOf('<ProjOverviewTab'))
  })
})

describe('勾环节不连带生成计价行 (环节闸定案 5)', () => {
  it('biz/pricing.ts 的 syncPricingStages 已删, 不许回潮', () => {
    expect(read('src/biz/pricing.ts')).not.toContain('syncPricingStages')
  })

  it('新建弹窗无环节联动 (不 import 不 watch), 计价行只能手动加', () => {
    const modal = read('src/components/ProjNewModal.vue')
    expect(modal).not.toContain('syncPricingStages')
    expect(modal).not.toContain('watch(() => form.stages')
  })

  it('新建弹窗打开即空平铺草稿 (回旧版 2026-12-16): 客户环节与块起空, blankPricingDraft 零残余', () => {
    const modal = read('src/components/ProjNewModal.vue')
    expect(modal).toContain('customerStages: [], blocks: [],')
    expect(modal).not.toContain('blankPricingDraft')
    expect(modal).not.toContain('form.pricing')
  })

  it('块内「增加计价行」可用且块内至少留一条 (删除钮仅在 >1 行): 新建弹窗与维护抽屉同判据', () => {
    for (const f of ['src/components/ProjNewModal.vue', 'src/components/ProjEditDrawer.vue']) {
      const src = read(f)
      expect(src, f).toContain('@click="addRow(b)"')
      expect(src, f).toContain('v-if="b.rows.length > 1')
    }
  })
})
