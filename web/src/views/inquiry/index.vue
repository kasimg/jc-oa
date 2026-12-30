<script setup lang="ts">
// 询报价记录列表页 /inquiry (ticket 03):
// 立项前即可登记询价/报价/结构化计价条件/原始备注/凭证附件; 支持标记未成交 (可选原因, 长期保留),
// 成交立项后按项目编号关联; 列表可筛状态/关键字/项目编号, 项目编号可跳项目详情实现双向追溯.
// 权限点/数据范围/字段脱敏全由服务端裁好 (无权限角色服务端整键不发); 写按钮按权限点显隐.
import { computed, ref, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Plus, RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import {
  inquiryCanLink, inquiryCanLost, inquiryConditionsText,
  inquiryProjectText, inquiryStatusTone,
} from '@/biz/inquiry'
import {
  INQUIRIES, INQUIRY_HIDDEN, loadInquiries, type InquiryRow,
} from '@/data/inquiries'
import InquiryFormDrawer from './InquiryFormDrawer.vue'
import InquiryActionDrawer from './InquiryActionDrawer.vue'

const auth = useAuthStore()
const router = useRouter()
const canEdit = computed(() => auth.hasPoint(PT['inquiry.edit']))
const keyword = ref('')
const page = shallowRef(1)
const pageSize = shallowRef(20)
const formOpen = ref(false)
const formReadonly = ref(false)
const editRow = shallowRef<InquiryRow | null>(null)
const actionOpen = ref(false)
const actionMode = shallowRef<'lost' | 'link'>('lost')
const actionRow = shallowRef<InquiryRow | null>(null)

const hidden = computed(() => new Set(INQUIRY_HIDDEN.list))

const baseCols: OaCol<InquiryRow>[] = [
  { key: 'code', title: '单号', width: 'w-[120px]', strong: true, filterType: 'text' },
  {
    key: 'customerName', title: '客户 / 潜在客户', width: 'w-[190px]', tdClass: 'max-w-[190px] truncate',
    filterType: 'enum', filterValue: (r) => r.customerName || '',
    text: (r) => r.customerName || '—', tip: (r) => r.customerName,
  },
  { key: 'bizDate', title: '业务时间', width: 'w-[106px]', filterType: 'date', filterValue: (r) => r.bizDate || '' },
  { key: 'stage', title: '环节', width: 'w-[96px]', filterType: 'enum', filterValue: (r) => r.stage || '', text: (r) => r.stage || '—' },
  { key: 'dataType', title: '数据类型', width: 'w-[120px]', filterType: 'enum', filterValue: (r) => r.dataType || '', text: (r) => r.dataType || '—' },
  { key: 'unit', title: '计价单位', width: 'w-[86px]', filterType: 'enum', filterValue: (r) => r.unit || '', text: (r) => r.unit || '—' },
  { key: 'queue', title: '队列', width: 'w-[86px]', filterType: 'enum', filterValue: (r) => r.queue || '', text: (r) => r.queue || '—' },
  {
    key: 'quotePrice', title: '报价单价', width: 'w-[110px]', num: true,
    filterType: 'num', filterValue: (r) => r.quotePrice || '', sortValue: (r) => r.quotePrice || '',
    text: (r) => r.quotePrice || '—',
  },
  {
    key: 'quoteAmount', title: '报价金额', width: 'w-[120px]', num: true, strong: true,
    filterType: 'num', filterValue: (r) => r.quoteAmount || '', sortValue: (r) => r.quoteAmount || '',
    text: (r) => r.quoteAmount || '—',
  },
  {
    key: 'conditions', title: '计价条件', width: 'w-[220px]', tdClass: 'max-w-[220px] truncate',
    filterType: 'text', filterValue: (r) => inquiryConditionsText(r) || '',
    text: (r) => inquiryConditionsText(r) || '—', tip: (r) => inquiryConditionsText(r),
  },
  {
    key: 'projectCode', title: '关联项目', width: 'w-[180px]', tdClass: 'max-w-[180px] truncate',
    filterType: 'enum', filterValue: (r) => (r.projectCode ? inquiryProjectText(r) : ''),
    text: (r) => inquiryProjectText(r), tip: (r) => inquiryProjectText(r),
  },
  {
    key: 'status', title: '状态', width: 'w-[88px]', type: 'badge',
    filterType: 'enum', filterValue: (r) => r.statusText || '',
    text: (r) => r.statusText, tone: (r) => inquiryStatusTone(r.status),
  },
  {
    key: 'op', title: '操作', width: 'w-[118px]', type: 'actions',
    acts: (r) => actsOf(r),
  },
]

const columns = computed(() => baseCols.filter((c) => !hidden.value.has(c.key)))

const baseList = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  if (!q) return [...INQUIRIES]
  const hid = hidden.value
  return INQUIRIES.filter((r) => {
    const fields = [
      r.code, r.stage, r.dataType, r.unit, r.queue, r.projectCode, r.projectName, r.rawNote, r.statusText,
      ...(hid.has('customerName') ? [] : [r.customerName]),
      ...(hid.has('conditions') ? [] : [inquiryConditionsText(r)]),
    ]
    return fields.some((v) => v.toLowerCase().includes(q))
  })
})

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseList.value, () => columns.value, {
  topFilterKey: () => keyword.value,
})

watch(hidden, (hid) => {
  if (sort.value.key && hid.has(sort.value.key)) sort.value = { key: '', dir: '' }
  const next = { ...colFilters.value }
  let changed = false
  for (const k of Object.keys(next)) {
    if (hid.has(k)) { delete next[k]; changed = true }
  }
  if (changed) colFilters.value = next
})

const hasFilterRail = useFilterRail(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜单号 / 客户 / 类型 / 单位 / 项目编号 / 备注…',
  onUpdateSearch: (val: string) => { keyword.value = val; page.value = 1 },
  cols: columns.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  priorityCols: ['status', 'customerName', 'stage', 'dataType'],
  onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
  onClearAll: () => {
    keyword.value = ''
    clearColFilters()
    page.value = 1
  },
}))

useTopbarActions(() => {
  const items: TopbarActionItem[] = [
    { id: 'inquiry-refresh', label: '刷新', icon: RefreshCw, onClick: () => void reload() },
  ]
  if (canEdit.value) {
    items.push({ id: 'inquiry-new', label: '新建询报价', icon: Plus, primary: true, onClick: openNew })
  }
  return items
})

function actsOf(r: InquiryRow): OaRowAct[] {
  const acts: OaRowAct[] = [{ k: 'view', t: '查看', icon: 'eye' }]
  if (!canEdit.value) return acts
  acts.push({ k: 'edit', t: '编辑', icon: 'pencil' })
  if (inquiryCanLost(r)) acts.push({ k: 'lost', t: '标记未成交', icon: 'x', danger: true })
  if (inquiryCanLink(r)) acts.push({ k: 'link', t: '关联项目', icon: 'link' })
  return acts
}

async function reload(): Promise<void> {
  await loadInquiries({})
}

useKeepAliveRefresh(() => void reload())

function openNew(): void {
  editRow.value = null
  formReadonly.value = false
  formOpen.value = true
}

function openDetail(row: InquiryRow, readonly: boolean): void {
  editRow.value = row
  formReadonly.value = readonly
  formOpen.value = true
}

function onAct(row: InquiryRow, key: string): void {
  if (key === 'view') {
    openDetail(row, true)
  } else if (key === 'edit') {
    openDetail(row, false)
  } else if (key === 'lost' || key === 'link') {
    actionRow.value = row
    actionMode.value = key
    actionOpen.value = true
  }
}

function onSaved(): void {
  formOpen.value = false
  editRow.value = null
}

function onActionDone(): void {
  actionOpen.value = false
  actionRow.value = null
}

// 已关联项目整行点击进项目详情追溯; 未关联且可编辑则编辑, 只读角色开详情
function onRowClick(row: InquiryRow): void {
  if (row.projectCode) {
    void router.push(`/project/${row.projectCode}`)
  } else {
    openDetail(row, !canEdit.value)
  }
}
</script>

<template>
  <div class="page-bounded">
    <div>
      <PageHeader
        v-if="!hasFilterRail"
        title="询报价记录"
      >
        <button
          class="btn ghost"
          type="button"
          @click="reload"
        >
          <RefreshCw class="mr-1 h-3.5 w-3.5" />刷新
        </button>
        <button
          v-if="canEdit"
          class="btn primary"
          type="button"
          @click="openNew"
        >
          <Plus class="h-[15px] w-[15px]" /> 新建询报价
        </button>
      </PageHeader>

      <DataLoadBanner
        tag="inquiry"
        :retry="() => void reload()"
      />
    </div>

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :hide-top-bar="hasFilterRail"
      search-enabled
      search-placeholder="搜单号 / 客户 / 类型 / 单位 / 项目编号 / 备注…"
      :cols="columns"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: InquiryRow) => r.id"
      :row-click="onRowClick"
      min-width="min-w-[1900px]"
      empty-text="暂无询报价记录"
      @act="onAct"
    >
      <template #cell-status="{ row }">
        <span
          class="inline-flex items-center gap-1.5 text-[12.5px] font-semibold text-ink"
        >
          {{ row.statusText || '—' }}
        </span>
        <span
          v-if="row.lostReason"
          class="ml-1.5 text-[11.5px] text-ink-3"
        >（{{ row.lostReason }}）</span>
      </template>
    </ListPane>

    <InquiryFormDrawer
      v-model:open="formOpen"
      :row="editRow"
      :read-only="formReadonly"
      @saved="onSaved"
    />

    <InquiryActionDrawer
      v-model:open="actionOpen"
      :mode="actionMode"
      :row="actionRow"
      @done="onActionDone"
    />
  </div>
</template>
