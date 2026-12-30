<script setup lang="ts">
// 项目详情 · 概览「询报价记录」区 (ticket 03): 按项目编号回溯立项前最初询价与报价条件/原始备注/凭证附件.
// 读 GET /api/inquiries?project=<code> (读键 inquiries); 执行侧无权限角色服务端整键不发 → 空态.
import { computed, ref, shallowRef, watch } from 'vue'
import { RouterLink } from 'vue-router'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { inquiryConditionsText, inquiryStatusTone } from '@/biz/inquiry'
import { INQUIRIES, INQUIRY_HIDDEN, loadInquiries, type InquiryRow } from '@/data/inquiries'

const props = defineProps<{ projectCode: string }>()
const page = ref(1)
const pageSize = shallowRef(20)

const hidden = computed(() => new Set(INQUIRY_HIDDEN.list))
const baseCols: OaCol<InquiryRow>[] = [
  { key: 'code', title: '询价单号', width: 'w-[120px]', strong: true, filterType: 'text' },
  { key: 'bizDate', title: '业务时间', width: 'w-[106px]', filterType: 'date', filterValue: (r) => r.bizDate || '' },
  { key: 'stage', title: '环节', width: 'w-[100px]', filterType: 'enum', filterValue: (r) => r.stage || '', text: (r) => r.stage || '—' },
  { key: 'dataType', title: '数据类型', width: 'w-[120px]', filterType: 'enum', filterValue: (r) => r.dataType || '', text: (r) => r.dataType || '—' },
  { key: 'unit', title: '计价单位', width: 'w-[86px]', filterType: 'enum', filterValue: (r) => r.unit || '', text: (r) => r.unit || '—' },
  { key: 'queue', title: '队列', width: 'w-[86px]', filterType: 'enum', filterValue: (r) => r.queue || '', text: (r) => r.queue || '—' },
  { key: 'quotePrice', title: '报价单价', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (r) => r.quotePrice || '', sortValue: (r) => r.quotePrice || '', text: (r) => r.quotePrice || '—' },
  { key: 'quoteAmount', title: '报价金额', width: 'w-[120px]', num: true, strong: true, filterType: 'num', filterValue: (r) => r.quoteAmount || '', sortValue: (r) => r.quoteAmount || '', text: (r) => r.quoteAmount || '—' },
  {
    key: 'conditions', title: '计价条件', width: 'w-[220px]', tdClass: 'max-w-[220px] truncate',
    filterType: 'text', filterValue: (r) => inquiryConditionsText(r) || '',
    text: (r) => inquiryConditionsText(r) || '—', tip: (r) => inquiryConditionsText(r),
  },
  {
    key: 'rawNote', title: '原始计价备注', width: 'w-[200px]', tdClass: 'max-w-[200px] truncate',
    filterType: 'text', filterValue: (r) => r.rawNote || '',
    text: (r) => r.rawNote || '—', tip: (r) => r.rawNote,
  },
  {
    key: 'customerName', title: '客户', width: 'w-[160px]', tdClass: 'max-w-[160px] truncate',
    filterType: 'enum', filterValue: (r) => r.customerName || '',
    text: (r) => r.customerName || '—', tip: (r) => r.customerName,
  },
  {
    key: 'status', title: '状态', width: 'w-[88px]', type: 'badge',
    filterType: 'enum', filterValue: (r) => r.statusText || '',
    text: (r) => r.statusText, tone: (r) => inquiryStatusTone(r.status),
  },
]
const columns = computed(() => baseCols.filter((c) => !hidden.value.has(c.key)))
const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
} = useTableHeaderFilter(() => INQUIRIES, () => columns.value)

watch(hidden, (hid) => {
  if (sort.value.key && hid.has(sort.value.key)) sort.value = { key: '', dir: '' }
  const next = { ...colFilters.value }
  let changed = false
  for (const k of Object.keys(next)) {
    if (hid.has(k)) { delete next[k]; changed = true }
  }
  if (changed) colFilters.value = next
})

async function reload(): Promise<void> {
  await loadInquiries({ project: props.projectCode })
}

useKeepAliveRefresh(() => void reload())
watch(() => props.projectCode, () => void reload(), { immediate: true })
</script>

<template>
  <div class="flex flex-col gap-3">
    <DataLoadBanner
      tag="inquiry"
      :retry="() => void reload()"
    />
    <div class="flex items-center justify-between text-[12.5px] text-ink-3">
      <span>本项目立项前的询报价记录（最初报价与计价条件可追溯）</span>
      <RouterLink
        to="/inquiry"
        class="text-accent hover:underline"
      >
        查看全部询报价记录
      </RouterLink>
    </div>
    <ListPane
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :cols="columns"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: InquiryRow) => r.id"
      min-width="min-w-[1420px]"
      empty-text="暂无关联的询报价记录"
    />
  </div>
</template>
