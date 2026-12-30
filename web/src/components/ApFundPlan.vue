<script setup lang="ts">
// 每月资金计划 (2026-10-14 自 views/ap/index.vue 抽出, A4 巨页拆分): 只统计不做付款动作, 口径与付款待办一致。
// 行集由父层传入 (同一份 payTodoRows), 分类/按月/按主体三张表现算。
// 刀3批4 迁 OaTable ×3: 三表原无分页迁后带统一分页; 表1 tfoot 合计迁 foot 插槽 (tbody 只渲染三类照原)。
import { computed, markRaw, shallowRef } from 'vue'
import { CircleCheck, Clock, Wallet } from 'lucide-vue-next'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { centsSum } from '@/biz/money'
import { fundByMonth, fundByPayer, fundByType, type FundMonthRow, type FundPayerRow, type FundTypeRow } from '@/data/settles'
import type { PayTodoRow } from '@/data/settles'
import { money, moneyMax as money0 } from '@/utils/format'

const props = defineProps<{ rows: PayTodoRow[] }>()

const fundTypes = computed(() => fundByType(props.rows))
// tbody 只渲染三类, 合计照 SRC 走 <tfoot>(Ap.vue:464-467) → OaTable foot 插槽
const fundBodyTypes = computed(() => fundTypes.value.filter((r) => r.type !== '合计'))
const fundMonths = computed(() => fundByMonth(props.rows))
const fundPayers = computed(() => fundByPayer())
const fundCards = computed(() => {
  const t = fundTypes.value[fundTypes.value.length - 1]
  return { total: t?.total ?? 0, count: t?.count ?? 0, paid: t?.paid ?? 0, due: t?.due ?? 0 }
})
const fundStrip = computed<KpiStripItem[]>(() => [
  { label: '付款总额', value: money0(fundCards.value.total), unit: '元', subs: [`${fundCards.value.count} 笔`], icon: markRaw(Wallet) },
  { label: '已付', value: money0(fundCards.value.paid), unit: '元', icon: markRaw(CircleCheck), iconSoft: 'bg-accent-soft-2', iconText: 'text-accent-2' },
  { label: '待付', value: money0(fundCards.value.due), unit: '元', icon: markRaw(Clock), iconSoft: 'bg-warn-soft', iconText: 'text-warn' },
])

// 三表列配置: 已付/待付两格的 up/warn 词色随 tdClass 静态透传 (格色恒定非行级动态)
const typeCols: OaCol<FundTypeRow>[] = [
  { key: 'type', title: '业务类型', filterType: 'enum' },
  { key: 'count', title: '笔数', num: true, filterType: 'num', filterValue: (r) => r.count, sortValue: (r) => r.count },
  { key: 'total', title: '合计（元）', num: true, filterType: 'num', text: (r) => money(r.total), filterValue: (r) => r.total, sortValue: (r) => r.total },
  { key: 'paid', title: '已付', num: true, filterType: 'num', tdClass: 'text-up', text: (r) => money(r.paid), filterValue: (r) => r.paid, sortValue: (r) => r.paid },
  { key: 'due', title: '待付', num: true, filterType: 'num', tdClass: 'text-warn', text: (r) => money(r.due), filterValue: (r) => r.due, sortValue: (r) => r.due },
]
const monthCols: OaCol<FundMonthRow>[] = [
  { key: 'month', title: '月份', strong: true, filterType: 'month', text: (r) => r.month || '—', filterValue: (r) => r.month || '' },
  { key: 'settle', title: '结算付款', num: true, filterType: 'num', text: (r) => money(r.settle), filterValue: (r) => r.settle, sortValue: (r) => r.settle },
  { key: 'reim', title: '报销付款', num: true, filterType: 'num', text: (r) => money(r.reim), filterValue: (r) => r.reim, sortValue: (r) => r.reim },
  { key: 'payroll', title: '工资付款', num: true, filterType: 'num', text: (r) => money(r.payroll), filterValue: (r) => r.payroll, sortValue: (r) => r.payroll },
  { key: 'total', title: '合计（元）', num: true, strong: true, filterType: 'num', text: (r) => money(r.total), filterValue: (r) => r.total, sortValue: (r) => r.total },
  { key: 'paid', title: '已付', num: true, filterType: 'num', tdClass: 'text-up', text: (r) => money(r.paid), filterValue: (r) => r.paid, sortValue: (r) => r.paid },
  { key: 'due', title: '待付', num: true, filterType: 'num', tdClass: 'text-warn', text: (r) => money(r.due), filterValue: (r) => r.due, sortValue: (r) => r.due },
]
const payerCols: OaCol<FundPayerRow>[] = [
  { key: 'payer', title: '付款主体', filterType: 'enum' },
  { key: 'billCount', title: '结算单数', num: true, filterType: 'num', filterValue: (r) => r.billCount, sortValue: (r) => r.billCount },
  { key: 'total', title: '应付合计（元）', num: true, strong: true, filterType: 'num', text: (r) => money(r.total), filterValue: (r) => r.total, sortValue: (r) => r.total },
  { key: 'mid', title: '月中批', num: true, filterType: 'num', text: (r) => money(r.mid), filterValue: (r) => r.mid, sortValue: (r) => r.mid },
  { key: 'end', title: '月末批', num: true, filterType: 'num', text: (r) => money(r.end), filterValue: (r) => r.end, sortValue: (r) => r.end },
  { key: 'paid', title: '已付', num: true, filterType: 'num', tdClass: 'text-up', text: (r) => money(r.paid), filterValue: (r) => r.paid, sortValue: (r) => r.paid },
  { key: 'due', title: '待付', num: true, filterType: 'num', tdClass: 'text-warn', text: (r) => money(r.due), filterValue: (r) => r.due, sortValue: (r) => r.due },
]

const {
  colFilters: typeFilters,
  sort: typeSort,
  filteredRows: filteredTypes,
  conflictCols: typeConflicts,
  facetLoader: typeFacetLoader,
  filterEpoch: typeEpoch,
} = useTableHeaderFilter(() => fundBodyTypes.value, () => typeCols)

const filteredTypeTotal = computed(() => ({
  count: filteredTypes.value.reduce((s, r) => s + r.count, 0),
  total: centsSum(filteredTypes.value.map((r) => r.total)),
  paid: centsSum(filteredTypes.value.map((r) => r.paid)),
  due: centsSum(filteredTypes.value.map((r) => r.due)),
}))
// 三表各自一对分页状态 (原始值 shallowRef, H1)
const typePage = shallowRef(1)
const typeSize = shallowRef(20)
const monthPage = shallowRef(1)
const monthSize = shallowRef(20)
const payerPage = shallowRef(1)
const payerSize = shallowRef(20)
</script>

<template>
  <KpiStrip
    class="flex-none"
    :items="fundStrip"
  />
  <div class="card p-[18px]">
    <div class="text-[13.5px] font-bold text-ink">
      按业务类型
    </div>
    <OaTable
      v-model:col-filters="typeFilters"
      v-model:sort="typeSort"
      v-model:page="typePage"
      v-model:page-size="typeSize"
      header-filter
      class="mt-3"
      :cols="typeCols"
      :rows="filteredTypes"
      :facet-loader="typeFacetLoader"
      :conflict-cols="typeConflicts"
      :filter-epoch="typeEpoch"
      :row-key="(r: FundTypeRow) => r.type"
      empty-text="还没有付款记录"
    >
      <template #foot>
        <tr class="border-t-2 border-line font-bold text-ink">
          <td>合计</td>
          <td class="num">
            {{ filteredTypeTotal.count }}
          </td>
          <td class="num">
            {{ money(filteredTypeTotal.total) }}
          </td>
          <td class="num">
            {{ money(filteredTypeTotal.paid) }}
          </td>
          <td class="num">
            {{ money(filteredTypeTotal.due) }}
          </td>
        </tr>
      </template>
    </OaTable>
  </div>
  <div class="card p-[18px]">
    <div class="text-[13.5px] font-bold text-ink">
      每月资金计划 · 按月 × 类型
    </div>
    <OaTable
      v-model:page="monthPage"
      v-model:page-size="monthSize"
      header-filter
      class="mt-3"
      :cols="monthCols"
      :rows="fundMonths"
      :row-key="(r: FundMonthRow) => r.month"
      empty-text="还没有付款记录"
    />
  </div>
  <div class="card p-[18px]">
    <div class="text-[13.5px] font-bold text-ink">
      结算付款 · 按付款主体
    </div>
    <OaTable
      v-model:page="payerPage"
      v-model:page-size="payerSize"
      header-filter
      class="mt-3"
      :cols="payerCols"
      :rows="fundPayers"
      :row-key="(r: FundPayerRow) => r.payer"
      empty-text="还没有付款记录"
    />
  </div>
</template>
