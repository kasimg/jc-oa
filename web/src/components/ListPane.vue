<script setup lang="ts">
/**
 * 列表签 (唯一列表壳): 一卡两段 —— 单行极简顶栏 + 表格同卡, 中间无 16px 空隙。
 * 顶栏收敛为单行融合极简条 (全局搜索 + 范围/快捷开关插槽 + 同列合并胶囊 + 清空全部),
 * 表格列头默认启用 Excel 式合并排序筛选与交叉分面 (抽屉/弹窗内小型明细表可显式传 :header-filter="false")。
 */
import { computed, ref, shallowRef, useAttrs, useSlots, watch } from 'vue'
import type { Component } from 'vue'
import OaActiveFilterBar from '@/components/OaActiveFilterBar.vue'
import OaSearch from '@/components/OaSearch.vue'
import OaTable from '@/components/OaTable.vue'
import { useTableModuleTheme, type TableModuleColorProp } from '@/components/tableModuleTheme'
import type { OaCol } from '@/components/oaTableTypes'
import { detectClientConflicts, isColumnFilterActive, type ColumnFilterMap, type FacetLoader, type TableSortState } from '@/biz/tableFilter'

const props = withDefaults(defineProps<{
  headerFilter?: boolean
  searchEnabled?: boolean
  searchPlaceholder?: string
  conflictCols?: Set<string> | string[]
  facetLoader?: FacetLoader
  filterEpoch?: number
  hasExtraActive?: boolean
  hideTopBar?: boolean
  moduleColor?: TableModuleColorProp
}>(), {
  headerFilter: true,
  searchEnabled: false,
  searchPlaceholder: '搜索…',
  conflictCols: undefined,
  facetLoader: undefined,
  filterEpoch: 0,
  hasExtraActive: false,
  hideTopBar: false,
  moduleColor: undefined,
})

const { moduleKey, themeAttrs } = useTableModuleTheme(() => props.moduleColor)

const Table = OaTable as Component
defineOptions({ inheritAttrs: false })

const search = defineModel<string>('search', { default: '' })
const colFilters = defineModel<ColumnFilterMap>('colFilters', { default: () => ({}) })
const sort = defineModel<TableSortState>('sort', { default: () => ({ key: '', dir: '' }) })

const emit = defineEmits<{ reset: [] }>()

const attrs = useAttrs()
const slots = useSlots()
const tableRef = ref<{ openColFilter?: (key: string, el?: HTMLElement) => void } | null>(null)
const internalEpoch = shallowRef(0)

const attrCols = computed<OaCol<unknown>[]>(() => (Array.isArray(attrs.cols) ? (attrs.cols as OaCol<unknown>[]) : []))

const effectiveConflictCols = computed<Set<string> | string[]>(() => {
  if (props.conflictCols !== undefined) return props.conflictCols
  if (!props.headerFilter || attrs.total !== undefined || props.facetLoader || !attrCols.value.length) return []
  const rawRows = Array.isArray(attrs.rows) ? (attrs.rows as unknown[]) : []
  return detectClientConflicts(rawRows, attrCols.value, colFilters.value)
})

watch(search, () => {
  if (props.headerFilter) internalEpoch.value += 1
})

/** 非 top- 前缀的槽名全量转交 OaTable */
const tableSlots = computed<string[]>(() =>
  Object.keys(slots).filter((n) => !n.startsWith('top-')))

const hasActiveCol = computed(() => Object.values(colFilters.value).some((f) => isColumnFilterActive(f)))
const hasSearch = computed(() => search.value.trim() !== '')
const hasAnyActive = computed(() => (props.headerFilter && hasActiveCol.value) || hasSearch.value || props.hasExtraActive)
const showMinimalTopBar = computed(() =>
  !props.hideTopBar && (props.searchEnabled || Boolean(slots['top-left']) || Boolean(slots['top-right']) || hasAnyActive.value))

function onRemoveColFilter(key: string): void {
  const next = { ...colFilters.value }
  delete next[key]
  colFilters.value = next
}

function onOpenColFilter(key: string, el: HTMLElement): void {
  tableRef.value?.openColFilter?.(key, el)
}

function clearAll(): void {
  colFilters.value = {}
  search.value = ''
  emit('reset')
}
</script>

<template>
  <div
    data-test="list-pane"
    class="list-pane-themed card flex min-h-0 flex-1 flex-col overflow-clip"
    v-bind="themeAttrs"
  >
    <!-- 单行融合极简顶栏 -->
    <div
      v-if="showMinimalTopBar"
      class="flex flex-wrap items-center gap-2 border-b border-line px-list-pad py-[8px]"
    >
      <OaSearch
        v-if="searchEnabled"
        v-model="search"
        :size="36"
        width="l"
        clearable
        :placeholder="searchPlaceholder"
      />
      <slot name="top-left" />
      <div class="min-w-0 flex-1">
        <OaActiveFilterBar
          :cols="attrCols"
          :col-filters="colFilters"
          :conflict-cols="effectiveConflictCols"
          :has-extra-active="hasSearch || hasExtraActive"
          @open="onOpenColFilter"
          @remove="onRemoveColFilter"
          @clear-all="clearAll"
        />
      </div>
      <slot name="top-right" />
    </div>

    <Table
      ref="tableRef"
      v-bind="$attrs"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      :header-filter="headerFilter"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch + internalEpoch"
      :has-active-filter="hasAnyActive"
      :show-inline-filter-bar="false"
      :module-color="moduleKey ?? 'none'"
      @clear-all="clearAll"
    >
      <template
        v-for="name in tableSlots"
        #[name]="scope"
      >
        <slot
          :name="name"
          v-bind="scope ?? {}"
        />
      </template>
    </Table>
  </div>
</template>

<style scoped>
/* 单层列表卡片模块色微晕阴影 (工单 04): 混入 18% 当前模块色柔影 */
.list-pane-themed[data-module-color] {
  border-color: color-mix(in srgb, var(--tbl-mod) 18%, var(--color-line));
  box-shadow:
    0 1px 2px rgba(15, 35, 34, 0.04),
    0 6px 20px -4px color-mix(in srgb, var(--tbl-mod) 18%, transparent);
}
</style>
