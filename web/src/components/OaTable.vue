<script lang="ts">
export type { OaCol, OaRowAct } from '@/components/oaTableTypes'
</script>

<script setup lang="ts" generic="T">
import { computed, shallowRef, watch } from 'vue'
import { X } from 'lucide-vue-next'
import ActionMenu from '@/components/ActionMenu.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OaActiveFilterBar from '@/components/OaActiveFilterBar.vue'
import OaBatchAssign from '@/components/OaBatchAssign.vue'
import TablePager from '@/components/TablePager.vue'
import OaEditableCell from '@/components/OaEditableCell.vue'
import OaHeaderFilterTrigger from '@/components/OaHeaderFilterTrigger.vue'
import OaHeaderFilterPopover from '@/components/OaHeaderFilterPopover.vue'
import {
  cleanColumnFilterMap,
  computeClientFacets,
  detectClientConflicts,
  filterTableRows,
  isColumnFilterActive,
  sortTableRows,
  type ColumnFilter,
  type ColumnFilterMap,
  type FacetLoader,
  type TableSortState,
} from '@/biz/tableFilter'
import {
  buildBatchBulkPlan,
  buildPasteBulkPlan,
  displayCellText,
  rawCellValue,
  saveBulkCells,
  type BulkPlan,
} from '@/components/oaTableBulk'
import type { OaCol, OaRowAct } from '@/components/oaTableTypes'
import { ACT_ICONS } from '@/components/oaActIcons'
import type { PasteReject } from '@/components/oaTablePaste'
import type { OaCellHistoryItem, OaCellOption } from '@/components/OaEditableCell.vue'

const props = withDefaults(defineProps<{
  cols: OaCol<T>[]
  /** 前端切片模式传全量; 服务端模式传当页 (配 total) */
  rows: T[]
  /** 行键; 缺省用下标 (行会增删的表务必传) */
  rowKey?: (row: T) => string | number
  /** 服务端分页总数; 缺省 = 前端切片 */
  total?: number
  /** 空态文案: 只作事实陈述 (红线 E5) */
  emptyText?: string
  /** 开行勾选列 (表头全选 + 行勾选); 须配 rowKey 与 v-model:selected, 全选/勾选态按 rows 全量算 */
  selectable?: boolean
  /** 内建选中条开关 (缺省 true); false = 页面自绘选中条时隐藏内建条, 勾选列仍由 selectable 控制 */
  selectionBar?: boolean
  /** 表格最小宽 (宽表横向滚保列宽, 如 'min-w-[1180px]') */
  minWidth?: string
  /** 整行附加类 (如停用行降透明) */
  rowClass?: (row: T) => string
  /** 批次斑马纹键: 页内可见序连续同键一段, 相邻段 A/B 两档底色交替 (键一般传批次号, 空回退自身 id 由页面定) */
  stripeKey?: (row: T) => string
  /** 当前排序键 ('' = 未排序); 配 col.sortable 驱动箭头, 排序计算归页面 */
  sortKey?: string
  /** 当前方向 ('' = 未激活; 三态模型页用它表第三态) */
  sortDir?: 'asc' | 'desc' | ''
  /** 行点击 (整行进详情等); actions 钮与勾选框已 .stop 不冒泡 */
  rowClick?: (row: T) => void
  /** 行拖拽调序开关 (HTML5 DnD, 照 FlowCanvasList 原生先例): 开即行可拖,
   *  页内换位 emit rowDrop (from/to = 页内可见序索引, 全量序换算归页面) */
  rowDrag?: boolean
  /** 内滚高度帽 (列表优化刀): 缺省 true = 滚动区限高 ~10 行 (main.css .oa-scroll);
   *  挂 .page-bounded / .page-split-bounded 的页面自动豁免; 抽屉/弹窗内表点名 false 维持面板级滚动 */
  cap?: boolean
  /** 表头开关 (页面模板统一刀 2026-11-17): false = 整个 thead 不渲染 (嵌入小表用, #th 槽随之不渲染) */
  showHeader?: boolean
  /** 分页条开关 (页面模板统一刀): false = 不渲染 TablePager (嵌入小表由容器承载分页) */
  pager?: boolean
  /** 编辑态总闸 (编辑形态刀): false = 所有 editable 格锁灰; 缺省 true 保持既有行为 */
  editing?: boolean
  /** 选中条出现「批量赋值」入口 (须配 selectable + 可赋值列) */
  batchAssign?: boolean
  /** 批量赋值作用行 (跨页选中由页面缓存后传入); 缺省 = rows 中命中 selected 的行 */
  batchRows?: T[]
  /** 开则编辑态 number/text 格允许粘贴 TSV 块 */
  pasteFill?: boolean
  /** 开启表头合并排序筛选模式 (ADR 0018; 缺省 false 保持未迁移页零变化) */
  headerFilter?: boolean
  /** 服务端/外部交叉分面加载器 (缺省时前端全量模式由 OaTable 内建引擎计算) */
  facetLoader?: FacetLoader
  /** 冲突列集合 (用于表头高亮琥珀色) */
  conflictCols?: Set<string> | string[]
  /** 顶栏上游条件变化令牌 (变化时自动回首页并清空已勾选) */
  filterEpoch?: number
  /** 顶栏搜索/快捷开关激活标志 (驱动空态「清空全部筛选」按钮显隐) */
  hasActiveFilter?: boolean
  /** 裸挂 headerFilter 时内建展示合并筛选胶囊条（ListPane 等外部已有顶栏时传 false） */
  showInlineFilterBar?: boolean
  /** 前端内置过滤排序模式下的默认排序比较器 */
  defaultCompare?: (a: T, b: T) => number
}>(), {
  rowKey: undefined, total: undefined, emptyText: '暂无数据', selectable: false, selectionBar: true,
  minWidth: undefined, rowClass: undefined, stripeKey: undefined, sortKey: '', sortDir: '',
  rowClick: undefined, rowDrag: false, cap: true, showHeader: true, pager: true, editing: true,
  batchAssign: false, batchRows: undefined, pasteFill: false,
  headerFilter: false, facetLoader: undefined, conflictCols: undefined,
  filterEpoch: 0, hasActiveFilter: false, showInlineFilterBar: true, defaultCompare: undefined,
})

const page = defineModel<number>('page', { required: true })
const pageSize = defineModel<number>('pageSize', { required: true })
/** 选中行键集合 (勾选模式下页面持有; 组件只经此双向同步, 不自持状态) */
const selected = defineModel<(string | number)[]>('selected')
/** 展开行键集合 (受控, 缺省全收起; 触发与单开/多开语义归页面, 组件只按集渲染展开行) */
const expandedKeys = defineModel<(string | number)[]>('expandedKeys')
/** 表头列筛选条件映射 (headerFilter 模式) */
const colFilters = defineModel<ColumnFilterMap>('colFilters', { default: () => ({}) })
/** 表头单列三态排序 (headerFilter 模式) */
const sortModel = defineModel<TableSortState>('sort', { default: () => ({ key: '', dir: '' }) })

const emit = defineEmits<{
  act: [row: T, key: string]
  sort: [key: string]
  clearAll: []
  cellAdvance: [row: T, col: OaCol<T>, dir: 1 | -1]
  /** 行拖拽页内换位 (rowDrag 开时; from/to = 页内可见序索引) */
  rowDrop: [from: number, to: number]
  /** 批量/粘贴逐格保存结果 (文案由页面收口) */
  bulkResult: [result: { kind: 'batch' | 'paste'; ok: number; fail: number; error: string; failed: { row: T; col: OaCol<T> }[] }]
  /** 粘贴块超范围/无对得上列 (整块未落库) */
  pasteReject: [reject: PasteReject]
}>()

/** 行点击可用态 (模板真值测函数触发 TS2777, 收进显式比较) */
const hasRowClick = computed(() => props.rowClick !== undefined)

// ──── 行拖拽调序 (HTML5 DnD; 拖拽态 = 本组件局部状态, 拖完即清) ────
const dragRow = shallowRef(-1)
const overRow = shallowRef(-1)

function dropRowAt(to: number): void {
  if (dragRow.value >= 0 && dragRow.value !== to) {
    emit('rowDrop', dragRow.value, to)
  }
  dragRow.value = -1
  overRow.value = -1
}

function resetRowDrag(): void {
  dragRow.value = -1
  overRow.value = -1
}

const serverMode = computed(() => props.total !== undefined)
const clientAutoFilter = computed(() => props.headerFilter && !serverMode.value && props.facetLoader === undefined)
const effectiveSortKey = computed(() => (props.headerFilter ? (sortModel.value.key || props.sortKey) : props.sortKey))
const effectiveSortDir = computed<'asc' | 'desc' | ''>(() => (props.headerFilter ? (sortModel.value.key ? sortModel.value.dir : props.sortDir) : props.sortDir))
const effectiveRows = computed(() => {
  if (!clientAutoFilter.value) return props.rows
  const filtered = filterTableRows(props.rows, props.cols, colFilters.value)
  return sortTableRows(filtered, props.cols, { key: effectiveSortKey.value, dir: effectiveSortDir.value }, props.defaultCompare)
})
const effectiveFacetLoader = computed<FacetLoader | undefined>(() => {
  if (props.facetLoader) return props.facetLoader
  if (!clientAutoFilter.value) return undefined
  return (colKey, kw, activeFilters) => Promise.resolve(computeClientFacets(props.rows, props.cols, colKey, kw, activeFilters))
})
const effectiveConflictCols = computed(() => props.conflictCols ?? (clientAutoFilter.value ? detectClientConflicts(props.rows, props.cols, colFilters.value) : []))
const hasAnyActiveFilter = computed(() => props.hasActiveFilter || Object.values(colFilters.value).some((f) => isColumnFilterActive(f)))

// 筛选变更时回第一页并清空勾选，防止不可见行误进批量操作；仅改排序回第一页但保留勾选
const filterSig = computed(() => JSON.stringify(cleanColumnFilterMap(colFilters.value)))
watch([filterSig, () => props.filterEpoch], () => {
  if (!props.headerFilter) return
  page.value = 1
  if (selected.value && selected.value.length > 0) selected.value = []
})
watch([effectiveSortKey, effectiveSortDir], () => {
  if (!props.headerFilter) return
  page.value = 1
})

const pagerTotal = computed(() => (serverMode.value ? (props.total ?? 0) : effectiveRows.value.length))
const viewRows = computed(() => (serverMode.value
  ? effectiveRows.value
  : effectiveRows.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value)))

const thMap = new Map<string, HTMLElement>()
const openColKey = shallowRef<string | null>(null)
const anchorEl = shallowRef<HTMLElement | null>(null)
const conflictSet = computed(() => (effectiveConflictCols.value instanceof Set
  ? effectiveConflictCols.value
  : new Set(effectiveConflictCols.value)))
const openCol = computed(() => (openColKey.value ? (props.cols.find((c) => c.key === openColKey.value) ?? null) : null))
const activeSortState = computed<TableSortState>(() => ({ key: effectiveSortKey.value, dir: effectiveSortDir.value }))

function setThRef(key: string, el: unknown): void {
  if (el instanceof HTMLElement) thMap.set(key, el)
  else thMap.delete(key)
}
function canFilterCol(col: OaCol<T>): boolean {
  return props.headerFilter && col.type !== 'actions' && col.filterable !== false
}
function canSortCol(col: OaCol<T>): boolean {
  return props.headerFilter && col.type !== 'actions' && col.sortable !== false
}
function hasHeaderAction(col: OaCol<T>): boolean {
  return canFilterCol(col) || canSortCol(col)
}
function headText(col: OaCol<T>): string {
  return col.type === 'actions' && !col.title ? '操作' : col.title
}
function sortArrow(key: string): string {
  return effectiveSortKey.value === key && effectiveSortDir.value
    ? (effectiveSortDir.value === 'asc' ? '↑' : '↓')
    : '↕'
}
function onThClick(col: OaCol<T>): void {
  if (!props.headerFilter) {
    if (col.sortable) emit('sort', col.key)
    return
  }
  if (!hasHeaderAction(col)) return
  if (openColKey.value === col.key) {
    closePopover()
    return
  }
  openColKey.value = col.key
  anchorEl.value = thMap.get(col.key) ?? null
}
function closePopover(): void {
  openColKey.value = null
  anchorEl.value = null
}
function onApplyFilter(colKey: string, next: ColumnFilter | undefined): void {
  const copy = { ...colFilters.value }
  if (next) copy[colKey] = next
  else delete copy[colKey]
  colFilters.value = copy
}
function onApplySort(next: TableSortState): void {
  sortModel.value = next
}
function onResetCol(colKey: string): void {
  onApplyFilter(colKey, undefined)
  if (effectiveSortKey.value === colKey) sortModel.value = { key: '', dir: '' }
}
function clearAllFilters(): void {
  colFilters.value = {}
  emit('clearAll')
}
function openColFilter(colKey: string, fallbackEl?: HTMLElement): void {
  const col = props.cols.find((c) => c.key === colKey)
  if (!col || !hasHeaderAction(col)) return
  const th = thMap.get(colKey)
  if (th && typeof th.scrollIntoView === 'function') th.scrollIntoView({ block: 'nearest', inline: 'nearest' })
  openColKey.value = colKey
  anchorEl.value = th ?? fallbackEl ?? null
}
defineExpose({ openColFilter })

// 前端切片下行数缩水 (筛选/重拉) 时当前页越界会落空表 —— 夹回末页; 服务端模式页码归页面管
watch(pagerTotal, (n) => {
  if (serverMode.value) return
  const last = Math.max(1, Math.ceil(n / pageSize.value))
  if (page.value > last) page.value = last
})

// ──── 批次斑马纹 (stripeKey): 页内可见序连续同键一段, 段间 A/B 交替; 行对象→类名查表 (键为空也成段, 页面定回退) ────
const stripeOf = computed(() => {
  if (!props.stripeKey) return (): string => ''
  const cls = new Map<T, string>()
  let prev: string | undefined
  let band: 'a' | 'b' = 'b'
  for (const row of viewRows.value) {
    const k = props.stripeKey(row)
    if (k !== prev) {
      band = band === 'a' ? 'b' : 'a'
      prev = k
    }
    cls.set(row, `oa-stripe-${band}`)
  }
  return (row: T): string => cls.get(row) ?? ''
})

// ──── 勾选 (刀2): 键一律 rowKey 派生 (缺 rowKey 时下标键跨页语义不成立, 勾选模式务必传 rowKey) ────

const selKeys = computed(() => new Set(selected.value ?? []))

function selKeyOf(row: T): string | number {
  return props.rowKey ? props.rowKey(row) : ''
}

const allSelected = computed(() => effectiveRows.value.length > 0
  && effectiveRows.value.every((r) => selKeys.value.has(selKeyOf(r))))

function toggleAll(checked: boolean): void {
  // 传了 batchRows = 页面缓存跨页选中: 只增删当前页键、保留其它页 (D43); 未传维持整体替换
  if (props.batchRows === undefined) {
    selected.value = checked ? effectiveRows.value.map((r) => selKeyOf(r)) : []
    return
  }
  const pageKeys = viewRows.value.map((r) => selKeyOf(r))
  selected.value = checked
    ? [...new Set([...(selected.value ?? []), ...pageKeys])]
    : (selected.value ?? []).filter((k) => !pageKeys.includes(k))
}

function toggleOne(row: T, checked: boolean): void {
  const k = selKeyOf(row)
  selected.value = checked
    ? [...selKeys.value, k]
    : (selected.value ?? []).filter((x) => x !== k)
}

/** 选中条计数 (页面模板统一刀): 跨页累计口径 = selected 数组长度 (既非当页也非 rows 全量) */
const selCount = computed(() => selected.value?.length ?? 0)

function clearSelection(): void {
  selected.value = []
}

// ──── 展开行 (刀2批2): 键集受控, 行后追加通栏插槽行; colspan 与空态同口径 (含勾选列)。
// 键派生走 keyOf (rowKey 优先、缺省下标) 与行 :key 一致 —— 展开不强制 rowKey。

const expandedSet = computed(() => new Set(expandedKeys.value ?? []))

function isExpanded(row: T, i: number): boolean {
  return expandedSet.value.has(keyOf(row, i))
}

/** 行按钮同显上限: 超 3 个显前 3 个 + 「更多」菜单 (2026-11-16 三轮定案 13: 常驻 = 查看 + 主操作 + ⋯) */
const ACT_MAX = 3

function rowActs(col: OaCol<T>, row: T): OaRowAct[] { return col.acts?.(row) ?? [] }
function actMax(col: OaCol<T>): number { return col.actsMax ?? ACT_MAX }
function shownActs(col: OaCol<T>, row: T): OaRowAct[] {
  return rowActs(col, row).slice(0, actMax(col))
}
function moreItems(col: OaCol<T>, row: T): { key: string; label: string; danger: boolean; disabled: boolean }[] {
  const all = rowActs(col, row)
  if (all.length <= actMax(col)) return []
  return all.slice(actMax(col)).map((a) => ({ key: a.k, label: a.t, danger: a.danger === true, disabled: a.disabled === true }))
}

function actClass(a: OaRowAct): string {
  if (a.danger) return 'btn danger sm oa-act'
  return a.primary ? 'btn primary sm oa-act' : 'btn blue sm oa-act'
}

function keyOf(row: T, i: number): string | number {
  return props.rowKey ? props.rowKey(row) : i
}

function cellText(col: OaCol<T>, row: T): string { return displayCellText(col, row) }
function cellRaw(col: OaCol<T>, row: T): string | number { return rawCellValue(col, row) }

/** onSave 桥接; 未配置 = 配置缺陷, reject 让格标红 (契约: editable 列必配 onSave) */
function cellSaver(col: OaCol<T>, row: T): (v: string | number) => Promise<void> {
  const save = col.onSave
  if (!save) return (): Promise<void> => Promise.reject(new Error(`列 ${col.key} 缺 onSave 回调`))
  return (v) => save(row, col, v)
}

function cellLocked(col: OaCol<T>, row: T): boolean {
  return !props.editing || (col.locked?.(row, col) ?? false)
}

function cellHistLoader(col: OaCol<T>, row: T): (() => Promise<OaCellHistoryItem[]>) | undefined {
  const load = col.historyLoader?.(row, col)
  if (load == null) return undefined
  // 两形兼容 (刀 E 起): 返回 loader 函数 (条件制) 或直接返回 Promise (既有恒配置形) —— 均包成组件 loader
  return typeof load === 'function'
    ? (load as () => Promise<OaCellHistoryItem[]>)
    : (): Promise<OaCellHistoryItem[]> => load
}

/** 贴片徽标桥接 (刀C-2): marked(row,col) → 组件 marked prop */
function cellMarked(col: OaCol<T>, row: T): boolean {
  return col.marked?.(row, col) ?? false
}

/** select 选项桥接 (刀 E): col.options(row,col) → 组件 options prop; 配置即 select 编辑器 */
function cellOptions(col: OaCol<T>, row: T): OaCellOption[] | undefined {
  return col.options?.(row, col)
}

/** 编辑器类型折算: options 配置 = select, 否则随 num (number/text) */
function cellEditorType(col: OaCol<T>): 'select' | 'number' | 'text' {
  return col.options ? 'select' : (col.num ? 'number' : 'text')
}

/** 恢复回调桥接 (刀C-2): onRevert(row,col) → 组件 onRevert prop; 未配置 = 组件不出 ↺ 钮 */
function cellReverter(col: OaCol<T>, row: T): (() => Promise<void>) | undefined {
  const revert = col.onRevert
  return revert ? (): Promise<void> => revert(row, col) : undefined
}

// ──── 编辑形态 (2026-11-29): 批量赋值 + TSV 粘贴 —— 解析/控件已抽出, 这里只留接线、确认框与执行 ────

/** 可赋值列: 无 options 的 number/text 可编辑列 (下拉列值域固定, 不参与批量; D5) */
const assignCols = computed(() => props.cols.filter((c) => c.type === 'editable'
  && c.onSave !== undefined && c.options === undefined))

const assignOpen = shallowRef(false)
watch(() => props.editing, (v) => { if (!v) assignOpen.value = false }) // 切查看关闭批量面板
const bulkBusy = shallowRef(false)
/** 批量赋值作用行: 页面缓存优先 (跨页), 缺省吃当前 rows 的勾选 */
const targetRows = computed<T[]>(() => props.batchRows ?? props.rows.filter((r) => selKeys.value.has(selKeyOf(r))))

const bulkPlan = shallowRef<BulkPlan<T> | null>(null)

/** 批量赋值点「应用」: 目标行在此定死 (确认中改筛选不影响) */
function openBatch(col: OaCol<T>, value: string | number): void {
  const plan = buildBatchBulkPlan(props.cols, col, value, targetRows.value)
  if (plan) bulkPlan.value = plan
}

/** 多格粘贴: 落点行列由闭包带给 OaTable, 表格不记活动格 (D32) */
function onPasteBlock(text: string, row: T, col: OaCol<T>): void {
  const res = buildPasteBulkPlan(text, row, col, viewRows.value, props.cols)
  if (!res.ok) emit('pasteReject', res.reject)
  else if (res.plan) bulkPlan.value = res.plan
}

/** 粘贴入口桥接: 未开 pasteFill 返回 undefined, 格子不挂监听 */
function pasteBlocker(col: OaCol<T>, row: T): ((text: string) => void) | undefined {
  return props.pasteFill ? (text) => onPasteBlock(text, row, col) : undefined
}

function cancelBulk(): void {
  if (bulkBusy.value) return // 保存中忽略关闭事件 (D35)
  bulkPlan.value = null
}

async function runBulk(): Promise<void> {
  const plan = bulkPlan.value
  if (!plan || bulkBusy.value) return
  bulkBusy.value = true
  const items = plan.kind === 'batch'
    ? plan.rows.map((row) => ({ row, col: plan.col, value: plan.value, bad: false }))
    : plan.cells
  const result = await saveBulkCells(items)
  bulkBusy.value = false
  emit('bulkResult', { kind: plan.kind, ...result })
  bulkPlan.value = null
  if (plan.kind === 'batch') assignOpen.value = false
}
</script>

<template>
  <!-- flex-1 撑满外壳 (ListPane 表框): 容器给足高度时分页条沉卡底 (mt-auto), 空白留在表体上方;
       无高度的独立用法 flex-1 无富余空间, 版式零变化 -->
  <div class="flex min-h-0 flex-1 flex-col">
    <!-- 内置合并筛选胶囊条（供未套 ListPane 的裸挂 OaTable header-filter 使用） -->
    <div
      v-if="headerFilter && showInlineFilterBar && hasAnyActiveFilter"
      class="border-b border-line px-list-pad py-[6px]"
    >
      <OaActiveFilterBar
        :cols="(cols as OaCol<unknown>[])"
        :col-filters="colFilters"
        :conflict-cols="conflictSet"
        :has-extra-active="hasActiveFilter"
        @open="openColFilter"
        @remove="(k) => onApplyFilter(k, undefined)"
        @clear-all="clearAllFilters"
      />
    </div>
    <!-- 选中条 (页面模板统一刀): 勾选 >0 才出现, 在滚动区之上不随表体滚; 计数跨页累计 -->
    <div
      v-if="selectable && selectionBar && selCount > 0"
      class="flex flex-wrap items-center gap-3 border-b border-line bg-accent-soft px-list-pad py-2 text-[12.5px] font-semibold text-accent"
    >
      <span>已选 {{ selCount }} 项</span>
      <slot name="batch-actions" />
      <!-- 批量赋值 (编辑形态刀): 仅编辑态 + 开关 + 有可赋值列时出入口; 确认框与执行见文末 -->
      <OaBatchAssign
        v-if="batchAssign && editing && assignCols.length && assignOpen"
        :cols="assignCols"
        @apply="(p) => openBatch(p.col, p.value)"
        @cancel="assignOpen = false"
      />
      <button
        v-else-if="batchAssign && editing && assignCols.length"
        type="button"
        class="btn xs"
        @click="assignOpen = true"
      >
        批量赋值
      </button>
      <span class="flex-1" />
      <button
        type="button"
        class="inline-flex items-center gap-1 text-ink-3 transition-colors hover:text-ink"
        @click="clearSelection"
      >
        <X
          class="h-3 w-3"
          aria-hidden="true"
        />清除选择
      </button>
    </div>
    <div
      class="oa-scroll min-h-[160px] overflow-auto"
      :class="{ 'oa-nocap': !cap }"
    >
      <table
        class="tbl"
        :class="minWidth"
      >
        <thead v-if="showHeader">
          <tr>
            <th
              v-if="selectable"
              class="w-8"
            >
              <input
                type="checkbox"
                class="h-4 w-4 accent-accent"
                aria-label="全选"
                :checked="allSelected"
                @click.stop
                @change="toggleAll(($event.target as HTMLInputElement).checked)"
              >
            </th>
            <th
              v-for="col in cols"
              :key="col.key"
              :ref="(el) => setThRef(col.key, el)"
              v-oa-tip="col.thTip"
              :class="[
                col.num ? 'num' : '',
                col.width ?? '',
                (!headerFilter && col.sortable) || hasHeaderAction(col) ? 'cursor-pointer select-none' : '',
                col.frozen ? 'oa-frozen' : '',
              ]"
              @click="onThClick(col)"
            >
              <slot
                name="th"
                :col="col"
              >
                <OaHeaderFilterTrigger
                  v-if="hasHeaderAction(col)"
                  :col-key="col.key"
                  :label="headText(col)"
                  :align-right="col.num === true"
                  :sort-dir="effectiveSortKey === col.key ? effectiveSortDir : ''"
                  :filtered="isColumnFilterActive(colFilters[col.key])"
                  :conflict="conflictSet.has(col.key)"
                  :open="openColKey === col.key"
                />
                <template v-else>
                  {{ headText(col) }} <span
                    v-if="col.sortable"
                    class="text-ink-3"
                  >{{ sortArrow(col.key) }}</span>
                </template>
              </slot>
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-if="!viewRows.length">
            <td
              :colspan="selectable ? cols.length + 1 : cols.length"
              class="py-8 text-center text-[12.5px] text-ink-3"
            >
              <slot name="empty">
                <div>{{ emptyText }}</div>
              </slot>
              <button
                v-if="headerFilter && hasAnyActiveFilter"
                type="button"
                class="btn warn mt-2.5"
                @click="clearAllFilters"
              >
                清空全部筛选
              </button>
            </td>
          </tr>
          <template v-else>
            <template
              v-for="(row, i) in viewRows"
              :key="keyOf(row, i)"
            >
              <tr
                :class="[rowClass?.(row), stripeOf(row), hasRowClick ? 'cursor-pointer' : '',
                         rowDrag && overRow === i && dragRow >= 0 ? 'ring-2 ring-inset ring-accent/40' : '']"
                :draggable="rowDrag || undefined"
                @click="rowClick?.(row)"
                @dragstart="rowDrag && (dragRow = i)"
                @dragover.prevent="rowDrag && (overRow = i)"
                @drop.prevent="dropRowAt(i)"
                @dragend="resetRowDrag"
              >
                <td
                  v-if="selectable"
                  class="pr-2"
                >
                  <input
                    type="checkbox"
                    class="h-4 w-4 accent-accent"
                    :aria-label="`选择第 ${i + 1} 行`"
                    :checked="selKeys.has(selKeyOf(row))"
                    @click.stop
                    @change="toggleOne(row, ($event.target as HTMLInputElement).checked)"
                  >
                </td>
                <td
                  v-for="col in cols"
                  :key="col.key"
                  v-oa-tip="col.tip?.(row)"
                  :class="[
                    col.num ? 'num' : '',
                    col.strong ? 'font-semibold text-ink' : '',
                    col.type === 'actions' ? 'whitespace-nowrap' : '',
                    col.frozen ? 'oa-frozen' : '',
                    col.tdClass ?? '',
                  ]"
                  :style="col.cellStyle?.(row)"
                >
                  <slot
                    :name="`cell-${col.key}`"
                    :row="row"
                  >
                    <div
                      v-if="col.type === 'actions'"
                      class="flex items-center gap-1.5 whitespace-nowrap"
                    >
                      <button
                        v-for="a in shownActs(col, row)"
                        :key="a.k"
                        v-oa-tip="a.title ?? a.t"
                        type="button"
                        :class="actClass(a)"
                        :disabled="a.disabled"
                        :aria-label="a.t"
                        @click.stop="emit('act', row, a.k)"
                      >
                        <component
                          :is="ACT_ICONS[a.icon]"
                          class="h-[15px] w-[15px]"
                          aria-hidden="true"
                        />
                      </button>
                      <ActionMenu
                        v-if="moreItems(col, row).length"
                        :items="moreItems(col, row)"
                        @click.stop
                        @select="(k: string) => emit('act', row, k)"
                      />
                    </div>
                    <span
                      v-else-if="col.type === 'badge'"
                      class="badge"
                      :class="col.tone?.(row) ?? ''"
                    >{{ cellText(col, row) }}</span>
                    <OaEditableCell
                      v-else-if="col.type === 'editable'"
                      :value="cellRaw(col, row)"
                      :type="cellEditorType(col)"
                      :options="cellOptions(col, row)"
                      :locked="cellLocked(col, row)"
                      :history-loader="cellHistLoader(col, row)"
                      :on-save="cellSaver(col, row)"
                      :marked="cellMarked(col, row)"
                      :on-revert="cellReverter(col, row)"
                      :paste-block="pasteBlocker(col, row)"
                      @advance="(dir: 1 | -1) => emit('cellAdvance', row, col, dir)"
                    >
                      <!-- 格内定制槽 (刀 E): display 态进 OaEditableCell 默认槽 (班次徽标等), 动态列唯一通道 -->
                      <slot
                        name="cell-editable"
                        :row="row"
                        :col="col"
                      />
                    </OaEditableCell>
                    <template v-else>
                      {{ cellText(col, row) }}
                    </template>
                  </slot>
                </td>
              </tr>
              <tr
                v-if="isExpanded(row, i)"
                class="oa-expand-row"
              >
                <td :colspan="selectable ? cols.length + 1 : cols.length">
                  <slot
                    name="expand"
                    :row="row"
                  />
                </td>
              </tr>
            </template>
          </template>
        </tbody>
        <!-- 合计行 (刀2批4): 页面自绘 tr/td (含 num 右对齐与正负色), 组件只提供 tfoot 壳 -->
        <tfoot v-if="$slots.foot">
          <slot name="foot" />
        </tfoot>
      </table>
    </div>
    <!-- 合计条 (页面模板统一刀): 滚动区之后、分页条之前 —— 钉表底不随表体滚 -->
    <div
      v-if="$slots.summary"
      class="oa-sum-bar"
    >
      <slot name="summary" />
    </div>
    <TablePager
      v-if="pager"
      v-model:page="page"
      v-model:page-size="pageSize"
      class="mt-auto flex-none"
      :total="pagerTotal"
    />
    <OaHeaderFilterPopover
      v-if="headerFilter"
      :open="openColKey !== null"
      :col="(openCol as OaCol<unknown> | null)"
      :anchor-el="anchorEl"
      :current-filter="openColKey ? colFilters[openColKey] : undefined"
      :sort="activeSortState"
      :facet-loader="effectiveFacetLoader"
      :active-filters="colFilters"
      :can-sort="openCol ? canSortCol(openCol) : false"
      :can-filter="openCol ? canFilterCol(openCol) : false"
      @close="closePopover"
      @apply-filter="onApplyFilter"
      @apply-sort="onApplySort"
      @reset-col="onResetCol"
    />
    <!-- 批量/粘贴确认 (唯一壳): 点确认即定死目标, 保存中忽略关闭, 结果事件抛出才卸载 (D40) -->
    <ConfirmBox
      v-if="bulkPlan"
      v-bind="{ title: bulkPlan.kind === 'batch' ? '批量赋值' : '粘贴写入' }"
      :consequence="bulkPlan.consequence"
      :ok-text="bulkPlan.kind === 'batch' ? '确认赋值' : '确认粘贴'"
      ok-variant="primary"
      :busy="bulkBusy"
      @close="cancelBulk"
      @ok="runBulk"
    >
      <div
        v-for="(line, i) in bulkPlan.preview"
        :key="i"
        class="mt-1 text-[12.5px] text-ink-2"
      >
        {{ line }}
      </div>
    </ConfirmBox>
  </div>
</template>

<style scoped>
/* 表头吸顶: 滚动区内 sticky, 底色沿 .tbl thead th 的 panel-2 盖住滑行行
   (border-collapse 下表头底线可能随滚动隐去, 取舍见任务计划「已知坑」) */
.oa-scroll thead th {
  position: sticky;
  top: 0;
  z-index: 1;
}
/* 首列冻结 (刀C-1): 声明 frozen 的列 sticky 左冻, 默认不冻结 (既有消费页零影响)。
   底色必须实底 —— 透明会让横向滑行的相邻格透出来; 右缘 inset 阴影补 border-collapse 丢边;
   z-index 盖过静态相邻格; 表头同时吃吸顶 (top+left 双向 sticky) 与更高层压右侧滑来的 th。 */
.oa-frozen {
  position: sticky;
  left: 0;
  z-index: 1;
  background: var(--color-bg);
  box-shadow: inset -1px 0 0 var(--color-line);
}
.oa-scroll thead th.oa-frozen {
  background: var(--color-panel-2);
  z-index: 2;
}
/* 批次斑马纹 (stripeKey): 底色打 td 上 (border-collapse 下 tr 底观感差, 且盖 frozen 列同色成整行);
   A 档 = 白底 (显式声明与 B 对仗), B 档 = 主题蓝软色 (accent-soft-2, 醒目但不出格) */
.oa-stripe-a > td {
  background: var(--color-bg);
}
.oa-stripe-b > td {
  background: var(--color-accent-soft-2);
}
/* 行悬浮双档 (2026-11-18 与 rowClick 解耦): 所有 tbody 数据行 hover 均变色, 不再要求挂 rowClick。
   白行 → accent-soft; 斑马 B 行 → 与 accent-soft-2 同族深一档 (accent 13%, color-mix 走令牌不出字面量);
   选择器限定 tbody —— 表头 th 背景不得变化 */
tbody tr:hover > td {
  background: var(--color-accent-soft);
}
tbody tr.oa-stripe-b:hover > td {
  background: color-mix(in srgb, var(--color-accent) 13%, transparent);
}
</style>
