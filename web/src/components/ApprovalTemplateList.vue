<script setup lang="ts">
// 「流程设计」列表态: 模板一行一条, 统一升级为表头单入口合并排序筛选 + 极简顶栏搜索。
// 存在搜索、列筛选或排序时停用行拖拽调序, 恢复全量默认序后允许拖拽 1..n 重排落库。
import { computed, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  APPROVAL_COMPONENT_GROUPS, APPROVAL_FLOW_DEFS,
  componentOfKey, sortCustomTypes,
  type ApprovalCustomTypeRow,
} from '@/data/approval'
import { designableTemplates } from '@/data/approvalCustom'
import { submitWithToast } from '@/stores/toast'

const emit = defineEmits<{ open: [formType: number] }>()

type TemplateScope = 'all' | 'enabled' | 'disabled'
const TEMPLATE_SCOPES = [
  { key: 'all', label: '全部模板', shortLabel: '全部' },
  { key: 'enabled', label: '启用中', shortLabel: '启用' },
  { key: 'disabled', label: '已停用', shortLabel: '停用' },
]

interface TemplateRowView {
  formType: number
  name: string
  remark: string
  enabled: boolean
  preset: boolean
  category: string
  componentLabel: string | null
  entryNote?: string
  flowReady: boolean
  sort: number | null
}

function groupNameOf(key: string): string {
  return APPROVAL_COMPONENT_GROUPS.find((g) => g.key === key)?.label ?? key
}

function toRowView(t: ApprovalCustomTypeRow): TemplateRowView {
  const comp = componentOfKey(t.component)
  const category = comp ? groupNameOf(comp.group) : (t.preset ? '业务内置' : '自定义模板')
  return {
    formType: t.formType,
    name: t.name,
    remark: t.remark,
    enabled: t.enabled,
    preset: !!t.preset,
    category,
    componentLabel: comp?.name ?? null,
    entryNote: comp?.entryNote,
    flowReady: !!APPROVAL_FLOW_DEFS[String(t.formType)],
    sort: t.sort ?? null,
  }
}

const rows = computed<TemplateRowView[]>(() => designableTemplates().map(toRowView))

const cols: OaCol<TemplateRowView>[] = [
  { key: 'name', title: '模板名', strong: true, filterType: 'text', text: (r) => (r.enabled ? r.name : `${r.name} (停用)`), filterValue: (r) => (r.enabled ? r.name : `${r.name} (停用)`) },
  { key: 'category', title: '分类', type: 'badge', filterType: 'enum', tone: (r) => (r.componentLabel ? 'info' : 'mute'), text: (r) => r.category, filterValue: (r) => r.category },
  { key: 'note', title: '说明', filterType: 'text', text: (r) => r.entryNote ?? r.remark ?? '—', filterValue: (r) => r.entryNote ?? r.remark ?? '', tdClass: 'max-w-[220px] truncate', tip: (r) => r.entryNote ?? r.remark ?? '' },
  { key: 'flowReady', title: '流程', type: 'badge', filterType: 'enum', tone: (r) => (r.flowReady ? 'up' : 'mute'), text: (r) => (r.flowReady ? '已配流程' : '未配流程'), filterValue: (r) => (r.flowReady ? '已配流程' : '未配流程') },
]

const rowKeyOf = (r: TemplateRowView): number => r.formType
const rowClassOf = (r: TemplateRowView): string => (r.enabled ? '' : 'opacity-60')
const rowClickOf = (r: TemplateRowView): void => emit('open', r.formType)

const page = shallowRef(1)
const pageSize = shallowRef(20)
const kw = shallowRef('')
const scope = shallowRef<TemplateScope>('all')

const baseRows = computed(() => {
  const word = kw.value.trim().toLowerCase()
  return rows.value.filter((r) => {
    if (scope.value === 'enabled' && !r.enabled) return false
    if (scope.value === 'disabled' && r.enabled) return false
    if (!word) return true
    return r.name.toLowerCase().includes(word) || r.remark.toLowerCase().includes(word)
  })
})

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  hasActiveColFilters,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseRows.value, () => cols, {
  topFilterKey: () => [scope.value, kw.value],
})

const filterActive = computed(() => scope.value !== 'all' || kw.value.trim() !== '' || hasActiveColFilters.value || !!sort.value.dir)
const emptyText = computed(() => (filterActive.value ? '没有命中筛选的模板' : '还没有自建模板'))

function resetFilters(): void {
  scope.value = 'all'
  kw.value = ''
  clearColFilters()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  scopes: TEMPLATE_SCOPES,
  activeScope: scope.value,
  onSelectScope: (key: string) => {
    if (key === 'all' || key === 'enabled' || key === 'disabled') scope.value = key
  },
  searchEnabled: true,
  search: kw.value,
  searchPlaceholder: '搜索名称 / 备注…',
  onUpdateSearch: (v: string) => { kw.value = v },
  cols,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetFilters,
})))

/** 行拖拽页内换位 → 全量新序 1..n 重排落库 (失败 err toast, 台账留旧序) */
async function onRowDrop(from: number, to: number): Promise<void> {
  const offset = (page.value - 1) * pageSize.value
  const next = [...rows.value]
  const [moved] = next.splice(offset + from, 1)
  if (!moved) return
  next.splice(offset + to, 0, moved)
  await submitWithToast(
    () => sortCustomTypes(next.map((r, i) => ({ formType: r.formType, sort: i + 1 }))),
    '已保存模板排序',
  )
}
</script>

<template>
  <ListPane
    v-model:search="kw"
    v-model:col-filters="colFilters"
    v-model:sort="sort"
    v-model:page="page"
    v-model:page-size="pageSize"
    :hide-top-bar="hasFilterRail"
    header-filter
    search-enabled
    search-placeholder="搜索名称 / 备注…"
    :has-extra-active="scope !== 'all'"
    :cols="cols"
    :rows="filteredRows"
    :facet-loader="facetLoader"
    :conflict-cols="conflictCols"
    :filter-epoch="filterEpoch"
    :row-key="rowKeyOf"
    :row-class="rowClassOf"
    :row-click="rowClickOf"
    :row-drag="!filterActive"
    :empty-text="emptyText"
    @reset="resetFilters"
    @row-drop="onRowDrop"
  />
</template>
