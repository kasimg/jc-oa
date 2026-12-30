<script setup lang="ts">
// 进项发票主 tab — 自 views/ap/index.vue 抽出 (巨页续拆): 行集由父层传入 (父页 invRows computed,
// tick 换水联动源头留父), 派生统计/筛选/排序在子内现算; 零 emits (票面钮指路自含 toast)。
// 刀3批4 迁 OaTable: 三列排序受控键仍走 useSort 单源; 原无分页迁后带统一分页 (原全量直出无分页)。
// 刀6 ListPane 化: 手写搜索 + 「共 N 条」进筛选卡 (值袋桥接, 过滤逻辑零改动), 计数归分页条单源。
import { computed, markRaw, ref, shallowRef } from 'vue'
import { AlertTriangle, Clock, Download, Eye } from 'lucide-vue-next'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { centsSum } from '@/biz/money'
import {
  invoiceFileWhere,
} from '@/data/invoices';
import { INV_DEDUCTS, PAY_STATES } from '@/biz/state-texts.gen';
import type { InInvRow } from '@/data/settles'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'

const props = defineProps<{ rows: InInvRow[] }>()

const invKw = ref('')
const page = shallowRef(1)
const pageSize = shallowRef(20)
const baseRows = computed(() => {
  const q = invKw.value.trim()
  if (!q) return props.rows
  return props.rows.filter((r) => r.no.includes(q) || r.seller.includes(q) || r.from.includes(q))
})

/** 票面预览/下载: 本页只有文件名, 实体件挂在结算单发票附件上 —— 如实指路结算管理取件 (与 /invoices 同句) */
function fileTodo(action: string): void {
  toast(invoiceFileWhere(action))
}
// 9 列表 (ADR 0018 表头合并排序筛选): 票面列混合形态 (有票两钮/无票 —) 走 cell 槽并显式关闭筛选/排序
const invCols: OaCol<InInvRow>[] = [
  { key: 'no', title: '发票号码 / 文件', width: 'w-[150px]', strong: true, filterType: 'text' },
  { key: 'date', title: '开票日期', width: 'w-[70px]', filterType: 'date', tdClass: 'whitespace-nowrap' },
  { key: 'type', title: '类型', width: 'w-[64px]', filterType: 'enum' },
  { key: 'seller', title: '销方', width: 'w-[160px]', filterType: 'enum' },
  { key: 'amount', title: '价税合计（含税）', width: 'w-[90px]', num: true, strong: true, filterType: 'num', text: (r) => money(r.amount), filterValue: (r) => r.amount, sortValue: (r) => r.amount },
  { key: 'tax', title: '税率', width: 'w-[48px]', filterType: 'enum' },
  { key: 'deduct', title: '抵扣方式', width: 'w-[70px]', type: 'badge', filterType: 'enum', tone: (r) => (r.deduct === INV_DEDUCTS.pending ? 'warn' : 'plain') },
  { key: 'pay', title: '收款状态', width: 'w-[70px]', type: 'badge', filterType: 'enum', tone: (r) => (r.pay === PAY_STATES.paid ? 'up' : r.pay === PAY_STATES.reversed ? 'down' : 'plain') },
  { key: 'file', title: '票面', width: 'w-[118px]', filterable: false, sortable: false },
]

const {
  colFilters,
  sort,
  filteredRows: invFiltered,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseRows.value, () => invCols, {
  topFilterKey: () => [invKw.value, props.rows.length],
})

const invSum = computed(() => centsSum(invFiltered.value.map((r) => r.amount)))
const invRed = computed(() => invFiltered.value.filter((r) => r.amount < 0 || r.pay === PAY_STATES.reversed).length)
const invPending = computed(() => invFiltered.value.filter((r) => r.deduct === INV_DEDUCTS.pending).length)

const invStrip = computed<KpiStripItem[]>(() => [
  { label: '进项发票', value: invFiltered.value.length, unit: '张', subs: [`${money(invSum.value)} 元`], icon: markRaw(Download) },
  { label: '红冲', value: invRed.value, unit: '张', icon: markRaw(AlertTriangle), iconSoft: 'bg-warn-soft', iconText: 'text-warn' },
  { label: '待认证', value: invPending.value, unit: '张', icon: markRaw(Clock), iconSoft: 'bg-accent-soft-2', iconText: 'text-accent-2' },
])

function clearInvFilters(): void {
  invKw.value = ''
  clearColFilters()
}
</script>

<template>
  <KpiStrip
    class="flex-none"
    :items="invStrip"
  />
  <ListPane
    v-model:search="invKw"
    v-model:col-filters="colFilters"
    v-model:sort="sort"
    v-model:page="page"
    v-model:page-size="pageSize"
    header-filter
    search-enabled
    search-placeholder="搜票号 / 销方 / 来源结算单"
    :cols="invCols"
    :rows="invFiltered"
    :facet-loader="facetLoader"
    :conflict-cols="conflictCols"
    :filter-epoch="filterEpoch"
    :row-key="(r: InInvRow) => r.key"
    empty-text="还没有进项发票"
    @reset="clearInvFilters"
  >
    <template #cell-no="{ row }">
      <div class="font-semibold leading-[1.5] text-ink">
        {{ row.no }}
      </div>
      <div
        v-if="row.from"
        class="text-[12px] font-normal text-ink-3"
      >
        {{ row.from }}
      </div>
    </template>
    <template #cell-file="{ row }">
      <div
        v-if="row.file"
        class="flex flex-wrap items-center justify-end gap-1.5"
      >
        <button
          class="btn blue sm"
          @click="fileTodo('预览')"
        >
          <Eye class="h-[13px] w-[13px]" /> 预览
        </button>
        <button
          class="btn blue sm"
          @click="fileTodo('下载')"
        >
          <Download class="h-[13px] w-[13px]" /> 下载
        </button>
      </div>
      <span
        v-else
        class="text-ink-3"
      >—</span>
    </template>
  </ListPane>
</template>
