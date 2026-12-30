<script setup lang="ts">
// 应付排期表 (2026-10-14 自 views/ap/index.vue 抽出, A4 巨页拆分): 按结算单汇总, 取数自 data 层 apScheduleRows 自包含。
import { computed, shallowRef } from 'vue'
import { Download } from 'lucide-vue-next'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { centsSum } from '@/biz/money'
import { apScheduleRows, type ApScheduleRow } from '@/data/settles'
import { apScheduleCsv } from '@/data/settleExport'
import { apStateTone } from '@/biz/settle'
import { downloadCsv } from '@/utils/csv'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'

const schedRows = computed(() => apScheduleRows())

// 刀3批4 迁 OaTable + ADR 0018 表头合并排序筛选: foot 合计与导出严格跟随筛选结果
const page = shallowRef(1)
const pageSize = shallowRef(20)
const schedCols: OaCol<ApScheduleRow>[] = [
  { key: 'id', title: '结算单号', width: 'w-[92px]', strong: true, filterType: 'text' },
  { key: 'payee', title: '需付款名称', width: 'w-[84px]', filterType: 'enum' },
  { key: 'acct', title: '供应商付款信息', width: 'w-[148px]', filterType: 'text', tdClass: 'leading-[1.6]', filterValue: (r) => `${r.holder} ${r.acct} ${r.bank} ${r.bankNo}` },
  { key: 'projs', title: '项目名称', width: 'w-[84px]', filterType: 'multi' },
  { key: 'amount', title: '应付款金额', width: 'w-[88px]', num: true, strong: true, filterType: 'num', text: (r) => money(r.amount), filterValue: (r) => r.amount, sortValue: (r) => r.amount },
  { key: 'mid', title: '月中', width: 'w-[74px]', num: true, filterType: 'num', text: (r) => money(r.mid), filterValue: (r) => r.mid, sortValue: (r) => r.mid },
  { key: 'end', title: '月末', width: 'w-[74px]', num: true, filterType: 'num', text: (r) => money(r.end), filterValue: (r) => r.end, sortValue: (r) => r.end },
  { key: 'payer', title: '付款主体', width: 'w-[76px]', filterType: 'enum' },
  { key: 'payWay', title: '付款方式', width: 'w-[56px]', filterType: 'enum' },
  { key: 'state', title: '状态', width: 'w-[150px]', type: 'badge', filterType: 'enum', tone: (r) => apStateTone(r.state) },
]

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
} = useTableHeaderFilter(() => schedRows.value, () => schedCols)

const schedSum = computed(() => ({
  amount: centsSum(filteredRows.value.map((r) => r.amount)),
  mid: centsSum(filteredRows.value.map((r) => r.mid)),
  end: centsSum(filteredRows.value.map((r) => r.end)),
}))

/** 导出当前筛选排期表，列与页面表格同源 (data/settleExport) */
function exportSchedule(): void {
  downloadCsv('应付排期表.csv', apScheduleCsv(filteredRows.value))
  toast('已导出 应付排期表.csv')
}
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col">
    <div class="card flex min-h-0 flex-1 flex-col p-[18px]">
      <div class="text-[13.5px] font-bold text-ink">
        应付排期表
      </div>
      <!-- 卡头导出钮 (刀6: ToolRow 退役换等形 div 壳, 按钮/逻辑原样) -->
      <div class="flex items-center justify-end">
        <button
          class="btn blue sm shrink-0"
          @click="exportSchedule"
        >
          <Download class="h-[13px] w-[13px]" /> 导出
        </button>
      </div>
      <!-- 10 列表 (刀3批4 迁 OaTable, 原 .tbl-wide 定宽合计 894): foot 合计按全量自算语义留页面 -->
      <OaTable
        v-model:col-filters="colFilters"
        v-model:sort="sort"
        v-model:page="page"
        v-model:page-size="pageSize"
        header-filter
        class="mt-3 min-h-0 flex-1"
        :cols="schedCols"
        :rows="filteredRows"
        :facet-loader="facetLoader"
        :conflict-cols="conflictCols"
        :filter-epoch="filterEpoch"
        :row-key="(r: ApScheduleRow) => r.id"
        empty-text="还没有应付排期"
      >
        <template #cell-id="{ row }">
          {{ row.id }}
          <div
            v-if="row.supplement"
            class="mt-0.5"
          >
            <span class="badge warn">补结算</span>
          </div>
        </template>
        <template #cell-acct="{ row }">
          <div class="flex flex-wrap items-center gap-1">
            <span class="font-medium">{{ row.holder || '—' }}</span>
            <span
              v-if="row.diffHolder"
              class="badge danger"
            >异名</span>
          </div>
          <div class="num">
            {{ row.acct || '—' }}
          </div>
          <div class="text-[12px] text-ink-3">
            {{ row.bank || '—' }}<template v-if="row.bankNo">
              · {{ row.bankNo }}
            </template>
          </div>
        </template>
        <template #foot>
          <tr class="border-t-2 border-line font-bold text-ink">
            <td colspan="4">
              合计：
            </td>
            <td class="num">
              {{ money(schedSum.amount) }}
            </td>
            <td class="num">
              {{ money(schedSum.mid) }}
            </td>
            <td class="num">
              {{ money(schedSum.end) }}
            </td>
            <td colspan="3" />
          </tr>
        </template>
      </OaTable>
    </div>
  </div>
</template>
