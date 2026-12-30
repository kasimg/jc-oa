<script setup lang="ts">
// 成本视图（只读）—— /cost 独立页本体（F92，一套口径一个入口）
// 数据源 = 单据侧分类台账（结算 / 报销 / 工资）+ 无单据补认台账 + 存量流水，与收支看板同源
import { computed, ref, shallowRef } from 'vue'
import { Box, TrendingUp, Upload, Wallet } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import HBarList from '@/components/HBarList.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { centsSum } from '@/biz/money'
import {
  DONUT_CIRC, costCsv, costLeafRows, costPeriods, costTopRows, costTotal, costTrend,
  donutSegs, momPct, prevPeriod, wan, GRANS, type Gran, type CostTopRow, type CostLeafRow,
} from '@/data/costledger'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'
import { downloadCsv } from '@/utils/csv'

const gran = ref<Gran>(GRANS.month)
const period = ref(costPeriods(GRANS.month)[0] ?? '')
function pickGran(g: Gran): void {
  gran.value = g
  period.value = costPeriods(g)[0] ?? ''
}

const options = computed(() => costPeriods(gran.value))
const total = computed(() => costTotal(gran.value, period.value))
const topRows = computed(() => costTopRows(gran.value, period.value))
const leafRows = computed(() => costLeafRows(gran.value, period.value))
const trend = computed(() => costTrend(gran.value, period.value))

// 刀3批4 迁 OaTable: 汇总/明细两表均原无分页迁后带统一分页 (20 默认); 合计行迁 foot 插槽恒显照原
const topPage = shallowRef(1)
const topPageSize = shallowRef(20)
const leafPage = shallowRef(1)
const leafPageSize = shallowRef(20)
const topCols: OaCol<CostTopRow>[] = [
  { key: 'name', title: '第一层节点', filterType: 'enum', tdClass: 'font-bold' },
  { key: 'detail', title: '下挂细目', filterType: 'text', tdClass: 'text-ink-3' },
  { key: 'amount', title: '金额（元）', num: true, filterType: 'num', tdClass: 'font-bold', text: (r) => money(r.amount), filterValue: (r) => r.amount, sortValue: (r) => r.amount },
  { key: 'pct', title: '占比', num: true, filterType: 'num', text: (r) => `${r.pct}%`, filterValue: (r) => r.pct, sortValue: (r) => r.pct },
]
const leafCols: OaCol<CostLeafRow>[] = [
  { key: 'path', title: '节点路径', filterType: 'text' },
  { key: 'amount', title: '金额', num: true, filterType: 'num', tdClass: 'font-bold', text: (l) => money(l.amount), filterValue: (l) => l.amount, sortValue: (l) => l.amount },
]
const topHF = useTableHeaderFilter(() => topRows.value, () => topCols)
const filteredTopTotal = computed(() => centsSum(topHF.filteredRows.value.map((r) => r.amount)))
const filteredTopPct = computed(() => topHF.filteredRows.value.reduce((s, r) => s + Number(r.pct || 0), 0))
const prod = computed(() => topRows.value.filter((r) => ['E1', 'E2', 'E3'].includes(r.code)).reduce((s, r) => s + r.amount, 0))
const rest = computed(() => total.value - prod.value)
const prev = computed(() => prevPeriod(gran.value, period.value))
const mom = computed(() => (prev.value ? momPct(total.value, costTotal(gran.value, prev.value)) : '—'))
const trendWord = computed(() => (gran.value === GRANS.month ? '按月' : gran.value === GRANS.quarter ? '按季' : '按年'))
const donut = computed(() => donutSegs(topRows.value, total.value))

function exportCsv(): void {
  downloadCsv(`成本台账_${period.value}.csv`, costCsv(gran.value, period.value))
  toast(`已导出 成本台账_${period.value}.csv`)
}
/** 导出按钮随页骨架归页头默认槽 (无签页 = 标题右动作; 刀6 ToolRow 退役), 本件保留导出动作本体供页壳调用 */
defineExpose({ exportCsv })
</script>

<template>
  <div>
    <!-- 筛选条 (页头/导出钮已在页壳归位: 无签页 = PageHeader 标题右动作;
         本件只留粒度/期间筛选) -->
    <section class="card mb-4 card-pad">
      <div class="flex flex-wrap items-center gap-2">
        <div class="flex items-center gap-1 rounded-[8px] bg-panel-2 p-[3px]">
          <button
            v-for="g in (['月', '季', '年'] as const)"
            :key="g"
            class="rounded-[6px] px-3 py-1 text-[12.5px] transition-colors"
            :class="gran === g ? 'bg-bg font-semibold text-ink shadow-sm' : 'text-ink-3 hover:text-ink'"
            @click="pickGran(g)"
          >
            {{ g }}
          </button>
        </div>
        <OaSelect
          v-model="period"
          size="md"
          :options="options"
        />
      </div>
    </section>

    <!-- KPI -->
    <div class="grid grid-cols-4 gap-3">
      <div class="rounded-[10px] border border-line px-4 py-3.5">
        <span class="grid h-8 w-8 place-items-center rounded-[10px] bg-accent-soft text-accent"><TrendingUp class="h-4 w-4" /></span>
        <div class="mt-2.5 text-[12.5px] text-ink-3">
          本期成本合计
        </div>
        <div class="num mt-1 text-left text-[22px] font-bold leading-none tracking-[-.02em]">
          {{ money(total).replace(/\.00$/, '') }}
        </div>
        <div class="mt-2 text-[12px] text-ink-3">
          {{ period }} · {{ gran }}口径
        </div>
      </div>
      <div class="rounded-[10px] border border-line px-4 py-3.5">
        <span class="grid h-8 w-8 place-items-center rounded-[10px] bg-info-soft text-info"><Box class="h-4 w-4" /></span>
        <div class="mt-2.5 text-[12.5px] text-ink-3">
          生产成本
        </div>
        <div class="num mt-1 text-left text-[22px] font-bold leading-none tracking-[-.02em]">
          {{ money(prod).replace(/\.00$/, '') }}
        </div>
      </div>
      <div class="rounded-[10px] border border-line px-4 py-3.5">
        <span class="grid h-8 w-8 place-items-center rounded-[10px] bg-warn-soft text-warn"><Wallet class="h-4 w-4" /></span>
        <div class="mt-2.5 text-[12.5px] text-ink-3">
          财务 + 税费 + 其他
        </div>
        <div class="num mt-1 text-left text-[22px] font-bold leading-none tracking-[-.02em]">
          {{ money(rest).replace(/\.00$/, '') }}
        </div>
      </div>
      <div class="rounded-[10px] border border-line px-4 py-3.5">
        <span class="grid h-8 w-8 place-items-center rounded-[10px] bg-accent-soft text-accent"><Upload class="h-4 w-4" /></span>
        <div class="mt-2.5 text-[12.5px] text-ink-3">
          环比
        </div>
        <div class="num mt-1 text-left text-[22px] font-bold leading-none tracking-[-.02em]">
          {{ mom }}
        </div>
        <div class="mt-2 text-[12px] text-ink-3">
          {{ prev ? `对比 ${prev}` : '无上期数据' }}
        </div>
      </div>
    </div>

    <!-- 汇总 + 结构/明细 两栏 -->
    <div class="mt-4 grid grid-cols-[minmax(0,2fr)_minmax(0,1fr)] items-start gap-4">
      <section class="card overflow-hidden px-0 py-0">
        <div class="px-[18px] pb-3 pt-4">
          <div class="text-[15px] font-bold">
            成本分类汇总（{{ period }}）
          </div>
        </div>
        <!-- 汇总表 (ADR 0018 表头合并排序筛选): 合计行随筛选行集现算 -->
        <OaTable
          v-model:col-filters="topHF.colFilters.value"
          v-model:sort="topHF.sort.value"
          v-model:page="topPage"
          v-model:page-size="topPageSize"
          header-filter
          :cols="topCols"
          :rows="topHF.filteredRows.value"
          :facet-loader="topHF.facetLoader"
          :conflict-cols="topHF.conflictCols.value"
          :filter-epoch="topHF.filterEpoch.value"
          :row-key="(r: CostTopRow) => r.code"
          empty-text="本期还没有成本记录"
        >
          <template #foot>
            <tr>
              <td
                colspan="2"
                class="font-bold"
              >
                合计
              </td>
              <td class="num">
                {{ money(filteredTopTotal) }}
              </td>
              <td class="num">
                {{ filteredTopPct }}%
              </td>
            </tr>
          </template>
        </OaTable>
      </section>

      <div class="flex flex-col gap-4">
        <section class="card px-[18px] py-4">
          <div class="text-[15px] font-bold">
            成本结构（{{ period }}）
          </div>
          <div class="mt-3 flex items-center gap-5">
            <div class="relative shrink-0">
              <svg
                width="132"
                height="132"
                viewBox="0 0 132 132"
              >
                <circle
                  cx="66"
                  cy="66"
                  r="52"
                  fill="none"
                  stroke="var(--color-panel-2)"
                  stroke-width="15"
                />
                <circle
                  v-for="seg in donut"
                  :key="seg.code"
                  cx="66"
                  cy="66"
                  r="52"
                  fill="none"
                  :stroke="seg.color"
                  stroke-width="15"
                  :stroke-dasharray="`${seg.len} ${DONUT_CIRC - seg.len}`"
                  :stroke-dashoffset="seg.offset"
                />
              </svg>
              <div class="absolute inset-0 grid place-items-center text-center leading-tight">
                <div>
                  <div class="text-[15px] font-bold">
                    {{ wan(total) }}
                  </div>
                  <div class="mt-0.5 text-[11px] text-ink-3">
                    {{ period }}
                  </div>
                </div>
              </div>
            </div>
            <div class="min-w-0 flex-1">
              <div
                v-for="seg in donut"
                :key="seg.code"
                class="flex items-center gap-2 py-[3px] text-[12.5px]"
              >
                <i
                  class="h-[9px] w-[9px] shrink-0 rounded-full"
                  :style="{ background: seg.color }"
                />
                <span class="min-w-0 flex-1 text-ink-2">{{ seg.name }}</span>
                <span class="num shrink-0 font-bold">{{ money(seg.amount).replace(/\.00$/, '') }}</span>
              </div>
            </div>
          </div>
        </section>

        <section class="card overflow-hidden px-0 py-0">
          <div class="px-[18px] pb-2 pt-4 text-[15px] font-bold">
            细目节点明细（{{ period }}）
          </div>
          <!-- 明细表 (ADR 0018 表头合并排序筛选) -->
          <OaTable
            v-model:page="leafPage"
            v-model:page-size="leafPageSize"
            header-filter
            :cols="leafCols"
            :rows="leafRows"
            :row-key="(l: CostLeafRow) => l.path"
            empty-text="本期还没有细目成本"
          />
        </section>
      </div>
    </div>

    <!-- 成本趋势 -->
    <section class="card mt-4 px-[18px] py-4">
      <div class="text-[15px] font-bold">
        成本趋势（{{ trendWord }}）
      </div>
      <div class="mt-3">
        <HBarList
          :rows="trend"
          :fmt="(n) => wan(n)"
        />
      </div>
    </section>
  </div>
</template>
