<script setup lang="ts">
// 开票汇总表（客户 × 开票月份热力透视 + 导出 CSV）—— /invoices「开票汇总表」页签本体，/ar 销项发票「开票汇总表」子页签复用同一份（F95，不产生第二套口径）
// 数据源 = invoices.ts invSummary() 单源（销项台账按客户汇总简称 × 月份聚合，红冲负数自然抵扣、空格填 0）
// 刀3批4 迁 OaTable: 14 列 = 名称 + 12 月份动态列 + 合计; 热力底色走 cellStyle 逃生舱 (td 级背景,
// cell 槽内 span 铺不满 padding 区); 合计行迁 foot 插槽 (tbody 合计语义归位, 恒显照原); 原无分页迁后带统一分页
import { computed, shallowRef } from 'vue'
import { Download } from 'lucide-vue-next'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { centsSum } from '@/biz/money'
import { invSummary, invSummaryCsv } from '@/data/invoices'
import type { InvSummaryRow } from '@/data/invoices'
import { toast } from '@/stores/toast'
import { downloadCsv } from '@/utils/csv'
import { money } from '@/utils/format'

const summary = computed(() => invSummary(2026))

const sumPage = shallowRef(1)
const sumPageSize = shallowRef(20)

/** 月份格派生 (动态槽内取格值, 脚本函数规避模板索引窄化) */
function monthText(row: InvSummaryRow, m: number): string {
  const c = row.cells[m - 1]
  return c ? money(c) : '0'
}
function monthCls(row: InvSummaryRow, m: number): string {
  return row.cells[m - 1] ? 'font-semibold text-ink' : 'text-ink-3'
}

/** 14 列 (ADR 0018 表头合并排序筛选): 月份格热力底色走 cellStyle, 金额排序/区间走原始数值 */
const summaryCols = computed<OaCol<InvSummaryRow>[]>(() => [
  { key: 'name', title: '名称', width: 'w-[60px]', filterType: 'enum', tdClass: 'font-bold leading-[1.5] text-ink' },
  ...Array.from({ length: 12 }, (_, i): OaCol<InvSummaryRow> => ({
    key: `m${i + 1}`,
    title: `${i + 1}月份`,
    width: 'w-[66px]',
    num: true,
    filterType: 'num',
    tdClass: 'px-[5px]',
    filterValue: (row) => row.cells[i] ?? 0,
    sortValue: (row) => row.cells[i] ?? 0,
    cellStyle: (row) => heat(row.cells[i] ?? 0),
  })),
  { key: 'total', title: '合计', width: 'w-[84px]', num: true, filterType: 'num', tdClass: 'px-[5px] font-bold text-ink', text: (r) => money(r.total), filterValue: (r) => r.total, sortValue: (r) => r.total },
])

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
} = useTableHeaderFilter(() => summary.value.rows, () => summaryCols.value)

const filteredTotalCells = computed(() =>
  Array.from({ length: 12 }, (_, i) => centsSum(filteredRows.value.map((r) => r.cells[i] ?? 0))),
)
const filteredGrand = computed(() => centsSum(filteredRows.value.map((r) => r.total)))

// 热力：金额越大底色越深，上限压 0.28（再深文字读不出）；0 不铺底
function heat(v: number): Record<string, string> | undefined {
  return v ? { background: `rgba(11,111,168,${Math.min(0.28, 0.04 + v / 600000 * 0.24)})` } : undefined
}

function exportSummary(): void {
  const viewSummary = { ...summary.value, rows: filteredRows.value, totalCells: filteredTotalCells.value, grand: filteredGrand.value }
  downloadCsv('2026全年开票营收统计表.csv', invSummaryCsv(viewSummary))
  toast('已导出 2026全年开票营收统计表.csv')
}

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'invoice-summary-export', label: '导出', icon: Download, onClick: exportSummary },
]))
</script>

<template>
  <div class="card flex min-h-0 flex-1 flex-col">
    <div class="min-w-0 px-[18px] pt-4">
      <div class="text-[13.5px] font-bold text-ink">
        镇江嘉创网络科技有限公司{{ summary.year }}全年开票营收（含税） 数据统计表
      </div>
    </div>
    <!-- 纯动作行就地换 div 壳 (刀6: 双宿主无页头可迁, 照刀4 ReportPanel 换壳先例), 钮原样 -->
    <div
      v-if="!hasTopbarActions"
      class="flex flex-wrap items-center justify-end gap-2 px-[18px] pb-3"
    >
      <button
        class="btn shrink-0"
        @click="exportSummary"
      >
        <Download class="h-[14px] w-[14px]" /> 导出
      </button>
    </div>
    <!-- 14 列透视 (刀3批4 迁 OaTable, 原 .tbl-wide 定宽合计 936): minWidth 保月份列不塌 -->
    <OaTable
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="sumPage"
      v-model:page-size="sumPageSize"
      header-filter
      class="min-h-0 flex-1 px-[18px] pb-4"
      :cols="summaryCols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: InvSummaryRow) => r.name"
      min-width="min-w-[936px]"
      empty-text="暂无开票数据"
    >
      <template
        v-for="m in 12"
        :key="m"
        #[`cell-m${m}`]="{ row }"
      >
        <span :class="monthCls(row, m)">{{ monthText(row, m) }}</span>
      </template>
      <template #foot>
        <tr>
          <td class="font-bold leading-[1.5] text-ink">
            合计
          </td>
          <td
            v-for="(c, i) in filteredTotalCells"
            :key="i"
            class="num px-[5px] font-bold text-ink"
            :style="heat(c)"
          >
            {{ c ? money(c) : '0' }}
          </td>
          <td class="num px-[5px] font-bold text-accent">
            {{ money(filteredGrand) }}
          </td>
        </tr>
      </template>
    </OaTable>
  </div>
</template>
