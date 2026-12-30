<script setup lang="ts">
// 销项发票·子页签①「发票明细」 — 自 views/ar/index.vue 抽出 (巨页续拆 2026-11-01):
// 搜索 + 三列排序 + 分页自包含; 父页包一层 v-show 挂载, 切签不销毁 (保搜索词/页码/排序状态)。
// tick 经 prop 传水: 父页 bump() 自增时本件行集随之重算 (KeepAlive 换水联动), 不另造 ref。
// 刀3批4 迁 OaTable: 手写分页条退役换内建 TablePager (档位 [10,12,20,50]→统一 [10,20,50], 默认 10 照留);
// 票面列恒「—」(title 提示) 走 cell 槽保词面。
// 2026-11-18 刀6: ListPane 化 —— 手拼搜索条进筛选签 (值袋桥接, 过滤 computed 零改动), 手写「共 N 条」
// 计数删 (归分页条单源)。
import { computed, ref, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { PROJECTS } from '@/data/projects'
import {
  outputInvoices,
  type Invoice,
} from '@/data/invoices';
import { PAY_STATES } from '@/biz/state-texts.gen';
import { custShortText, money } from '@/utils/format'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'

const props = defineProps<{ tick: number }>()
const emit = defineEmits<{ detail: [inv: Invoice] }>()

function projLabel(id: string): string {
  return PROJECTS.find((p) => p.id === id)?.name ?? id
}

// —— 子页签①: 发票明细 (ADR 0018 极简顶栏搜索 + 表头合并排序筛选) ——
const invKw = ref('')
const PAY_ORDER = [PAY_STATES.unpaid, PAY_STATES.paid, PAY_STATES.reversed]
const baseInvRows = computed(() => {
  void props.tick
  const rows = [...outputInvoices()]
  const q = invKw.value.trim()
  if (!q) return rows
  return rows.filter((v) => v.no.includes(q.toUpperCase()) || v.customer.includes(q.toUpperCase()) || projLabel(v.proj).includes(q) || v.type.includes(q))
})

const invPage = shallowRef(1)
const invPageSize = shallowRef(20)

/** 9 列表: 负数红字走 cell-amount 槽 span, 收款状态色点格走 cell-pay 槽 */
const invCols: OaCol<Invoice>[] = [
  { key: 'no', title: '发票号码 / 文件', filterType: 'text', tdClass: 'font-mono font-bold text-ink' },
  { key: 'date', title: '开票日期', filterType: 'date', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'type', title: '类型', filterType: 'enum', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'customer', title: '购方', filterType: 'enum', tdClass: 'whitespace-nowrap text-ink-2', text: (v) => custShortText(v.customerShort, v.customer) },
  { key: 'amount', title: '价税合计（含税）', num: true, filterType: 'num', filterValue: (v) => v.amount, sortValue: (v) => v.amount },
  { key: 'tax', title: '税率', filterType: 'enum', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'deduct', title: '抵扣方式', filterType: 'enum' },
  { key: 'pay', title: '收款状态', filterType: 'enum', sortValue: (v) => PAY_ORDER.indexOf(v.pay) },
  { key: 'file', title: '票面', filterable: false, sortable: false, tdClass: 'text-ink-3' },
  { key: 'op', title: '操作', width: 'w-[76px]', type: 'actions', acts: () => [{ k: 'detail', t: '详情', icon: 'eye' }] },
]

const {
  colFilters,
  sort,
  filteredRows: invRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseInvRows.value, () => invCols, {
  defaultCompare: (a, b) => b.date.localeCompare(a.date),
  topFilterKey: () => [invKw.value, props.tick],
})

function clearInvFilter(): void {
  invKw.value = ''
  clearColFilters()
}

function onInvAct(v: Invoice, k: string): void {
  if (k === 'detail') emit('detail', v)
}
</script>

<template>
  <!-- 一卡两段 (ListPane, 刀6): 搜索筛选签 + 表格同卡; 外层 mt-4 保留原卡与上方 Tabs 的间距 -->
  <div class="mt-4 flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:search="invKw"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="invPage"
      v-model:page-size="invPageSize"
      header-filter
      search-enabled
      search-placeholder="搜索发票号码 / 购方 / 项目 / 类型…"
      :cols="invCols"
      :rows="invRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(v: Invoice) => v.no"
      empty-text="没有匹配的发票"
      @reset="clearInvFilter"
      @act="onInvAct"
    >
      <template #cell-amount="{ row }">
        <span
          class="font-semibold"
          :class="row.amount < 0 ? 'text-down' : 'text-ink'"
        >{{ money(row.amount) }}</span>
      </template>
      <template #cell-deduct="{ row }">
        <span class="inline-flex items-center gap-1.5 text-[12.5px] text-ink-2"><span class="h-[7px] w-[7px] rounded-full bg-ink-3" />{{ row.deduct }}</span>
      </template>
      <template #cell-pay="{ row }">
        <span
          class="inline-flex items-center gap-1.5 text-[12.5px] font-semibold"
          :class="row.pay === PAY_STATES.paid ? 'text-up' : row.pay === PAY_STATES.reversed ? 'text-down' : 'text-warn'"
        ><span
          class="h-[7px] w-[7px] rounded-full"
          :class="row.pay === PAY_STATES.paid ? 'bg-up' : row.pay === PAY_STATES.reversed ? 'bg-down' : 'bg-warn'"
        />{{ row.pay }}</span>
      </template>
      <template #cell-file>
        —
      </template>
    </ListPane>
  </div>
</template>
