<script setup lang="ts">
// 员工薪资面板 (刀2 V151): 薪资档案 (基准值表格 + 版本详情抽屉) / 离职结算 两子页。
// 基准值表格化 (2026-11-27 基准表格刀): 行=所选组在册成员、列=组模板内固定值+基准值启用项目;
// 可编辑格失焦即存 (单格落「所选月 1 号生效」一版, 落版口径归后端); 组/月筛选回第一页,
// 导出吃接口回传的全量 csvText (不受分页); 行内「调薪记录」开现有版本详情抽屉。
// 定薪/调薪走 PayrollArchiveModal (落版本只增不改); 两类打印单据 (核定单/调整确认单)
// 走 PayrollPrintDrawer, 打印恒可用 (设置精简刀B: 打印开关随企业设置退役)。
// 离职结算子页抽出为 PayrollSettlementPanel (零 props, SAL_SETTLEMENTS 台账自读自写)。
// 人员筛选 (2026-11-29): 工具行手写搜索姓名 + 部门本级下拉, 服务端过滤 (表格分页, 前端筛当前页会错总数), 导出跟随筛选。
// 钦定样板 (仓根模板映射表引用): 可编辑表格形态 —— 编辑/查看总闸 + 跨页勾选缓存 + 批量赋值 +
// Excel 粘贴 + 结果收口 (编辑形态刀 2026-11-29; 表格能力见 OaTable 四开关, 解析见 oaTablePaste.ts)。
import { computed, onMounted, ref, shallowRef, watch } from 'vue'
import { Download, Pencil, Printer, Trash2 } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import PayrollArchiveModal from '@/components/PayrollArchiveModal.vue'
import PayrollSettlementPanel from '@/components/PayrollSettlementPanel.vue'
import type { PayrollSettlementHandle } from '@/components/PayrollSettlementPanel.vue'
import PayrollPrintDrawer, { type PayrollPrintColumn } from '@/components/PayrollPrintDrawer.vue'
import Tabs from '@/components/Tabs.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { deptParentOptions } from '@/data/org'
import { loadPayrollEmployees, loadPayrollGroupOptions, SAL_GROUP_OPTIONS } from '@/data/payroll'
import {
  ARCHIVE_SOURCES,
  deletePayrollArchiveVersion, fetchPayrollArchiveDetail,
  type PayrollArchiveDetail, type PayrollArchiveVersionRow,
} from '@/data/payrollArchive'
import {
  SAL_ARCHIVE_GRID, exportPayrollArchiveGrid, loadPayrollArchiveGrid,
  queryPayrollArchiveGridFacets, savePayrollArchiveCell,
  syncPickedRows, type GridRow,
} from '@/data/payrollArchiveGrid'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast, toast } from '@/stores/toast'
import { money, monthText } from '@/utils/format'
import { currentPayrollZone } from '@/utils/payrollApi'
import { reqSeq } from '@/utils/reqSeq'

const VIEWS = [
  { key: 'archives', label: '薪资档案' },
  { key: 'settlements', label: '离职结算' },
] as const
type ViewKey = typeof VIEWS[number]['key']

/**
 * 外部指定视图 (薪酬菜单重组 刀3 切片1): 页壳把「薪资档案」「离职结算」拆成两个二级签后,
 * 由父层点名要哪一块 —— 传了就藏掉内部两签行、只挂那一块 (二级签行归页壳); 不传 = 原两签自管形态。
 */
const props = defineProps<{ view?: ViewKey }>()

/** 内部自管视图 (仅 view 缺省时生效; 有 view 时恒读 prop) */
const internalView = ref<ViewKey>('archives')
const currentView = computed<ViewKey>(() => props.view ?? internalView.value)
/** 两块是否全挂载: 无 view prop 时照旧全挂 (v-show 保筛选/页码/弹窗状态), 有 view 时只挂对得上的一块 */
const mountAll = computed(() => props.view === undefined)

/** 两子页切换走分段签 (Tabs.vue 视觉单源; 药丸组已废) */
const VIEW_TABS = VIEWS.map((v) => v.label)
const viewIdx = computed({
  get: () => Math.max(0, VIEWS.findIndex((v) => v.key === currentView.value)),
  set: (i: number) => {
    const hit = VIEWS[i]
    if (hit) internalView.value = hit.key
  },
})

const auth = useAuthStore()

onMounted(() => {
  // 员工候选 = 别页可写的字典型台账, 露面即拉静默兜底 (数据链路刷新定律②)
  void loadPayrollEmployees().catch(() => {})
  if (currentView.value === 'archives') void initArchiveGrid()
})

function readFail(e: unknown, fallback: string): void {
  toast(e instanceof Error && e.message ? e.message : fallback, 'err')
}

// ──── 子页 1: 薪资档案 (基准值表格) ────

/** 组 × 生效月份 (YYYY-MM) 筛选; 组默认选第一个启用组 (候选端点打开即拉, 定律②) */
const groupId = shallowRef('')
const month = shallowRef(monthText())
const gridKeyword = shallowRef('')
const gridDeptId = shallowRef('')
const gridBusy = shallowRef(false)
const gridReady = shallowRef(false)
const canEdit = computed(() => auth.hasPoint(
  currentPayrollZone() === 'confidential' ? PT['payrollConf.archive.edit'] : PT['payroll.archive.edit']))
const editing = shallowRef(false)
const pickedRows = shallowRef<Map<string, ArchiveFlatRow>>(new Map())

function toggleEditing(): void {
  editing.value = !editing.value
  if (!editing.value) selected.value = []
}

const groupOptions = computed(() => SAL_GROUP_OPTIONS.map((g) => ({ v: g.id, t: g.name })))
const deptFilterOptions = computed(() => deptParentOptions().map((o) => ({ v: o.id, t: o.label })))

function periodOf(): { year: number, month: number } | null {
  const parts = month.value.split('-')
  const year = Number(parts[0])
  const mon = Number(parts[1])
  if (!Number.isFinite(year) || !Number.isFinite(mon)) return null
  return { year, month: mon }
}
const periodReady = computed(() => groupId.value !== '' && periodOf() !== null)

async function initArchiveGrid(): Promise<void> {
  try {
    await loadPayrollGroupOptions()
  } catch (e) {
    readFail(e, '读取薪资组失败')
  }
  if (!groupId.value) groupId.value = SAL_GROUP_OPTIONS.find((g) => g.enabled)?.id ?? ''
  await reload()
}

function onGroupChange(v: string): void {
  groupId.value = v
  gridReady.value = false
  selected.value = []
}
function onMonthChange(v: string): void {
  month.value = v
  gridReady.value = false
  selected.value = []
}
function onDeptChange(v: string): void {
  if (v === gridDeptId.value) return
  gridDeptId.value = v
  gridReady.value = false
  selected.value = []
}

/** 导出当前组×月全量 CSV (读壳 csvText, 不受分页影响; 无行时也允许落文件) */
function exportGrid(): void {
  if (!periodReady.value || !gridReady.value) return
  try {
    exportPayrollArchiveGrid(month.value)
    toast('薪资档案基准值已导出', 'ok')
  } catch (e) {
    readFail(e, '导出薪资基准值失败')
  }
}

// ──── 基准值表格: 行=员工 (frozen 首列), 列=接口动态基准值列 (editable num) + 行操作「调薪记录」 ────

/** 平铺行: 动态列键 = 项目 id 摊进行 (值 = 档案数/统一金额; 空 = '' 算薪按 0) */
type ArchiveFlatRow = GridRow & Record<string, unknown>

const gridRows = computed<ArchiveFlatRow[]>(() => SAL_ARCHIVE_GRID.rows.map((r) => {
  const flat: ArchiveFlatRow = { ...r }
  for (const c of r.cells) flat[c.itemId] = c.amount ?? ''
  return flat
}))

const gridCols = computed<OaCol<ArchiveFlatRow>[]>(() => {
  const base: OaCol<ArchiveFlatRow>[] = [
    { key: 'employeeName', title: '员工', strong: true, frozen: true, width: 'w-28', filterType: 'text' },
  ]
  const itemCols: OaCol<ArchiveFlatRow>[] = SAL_ARCHIVE_GRID.columns.map((c) => ({
    key: c.itemId,
    title: c.itemName,
    type: 'editable',
    num: true,
    filterType: 'num',
    width: 'w-28',
    locked: () => !canEdit.value,
    onSave: (row, _col, v) => saveCell(row, _col, v),
  }))
  const opCol: OaCol<ArchiveFlatRow> = {
    key: 'op', title: '操作', type: 'actions', width: 'w-24',
    acts: () => [{ k: 'detail', t: '调薪记录', icon: 'eye' }],
  }
  return [...base, ...itemCols, opCol]
})

const {
  page: gridPage, pageSize: gridSize, selected, colFilters, sort, filterEpoch,
  visibleCols, conflictCols, facetLoader, hasActiveColFilters, reload, resetAll,
} = useServerTableFilter<ArchiveFlatRow>({
  cols: () => gridCols.value,
  total: () => SAL_ARCHIVE_GRID.total,
  topFilterKey: () => `${groupId.value}|${month.value}|${gridKeyword.value}|${gridDeptId.value}`,
  immediate: false,
  loadPage: async (q) => {
    const period = periodOf()
    if (!groupId.value || !period) return
    gridBusy.value = true
    try {
      await loadPayrollArchiveGrid(
        groupId.value, period.year, period.month, q.page, q.pageSize,
        gridKeyword.value, gridDeptId.value, q.colFilters, q.sort,
      )
      gridReady.value = true
    } finally {
      gridBusy.value = false
    }
  },
  loadFacets: (colKey, kw, active) => {
    const period = periodOf()
    if (!groupId.value || !period) return Promise.resolve({ items: [], totalDistinct: 0, truncated: false })
    return queryPayrollArchiveGridFacets(colKey, kw, active, {
      groupId: groupId.value,
      year: period.year,
      month: period.month,
      keyword: gridKeyword.value,
      departmentId: gridDeptId.value,
    })
  },
  onError: (e) => readFail(e, '读取薪资基准值失败'),
})

watch([gridKeyword, () => colFilters.value], () => {
  gridReady.value = false
})

const emptyText = computed(() => (
  gridKeyword.value.trim() !== '' || gridDeptId.value !== '' || hasActiveColFilters.value
    ? '没有符合条件的人'
    : '该组暂无在册员工'
))

function clearGridFilters(): void {
  gridKeyword.value = ''
  gridDeptId.value = ''
  resetAll()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => {
  if (currentView.value !== 'archives' || !periodReady.value) return null
  return {
    searchEnabled: true,
    search: gridKeyword.value,
    searchPlaceholder: '搜索姓名…',
    onUpdateSearch: (v) => { gridKeyword.value = v },
    cols: visibleCols.value,
    colFilters: colFilters.value,
    conflictCols: conflictCols.value,
    facetLoader,
    onUpdateColFilters: (next) => { colFilters.value = next },
    onClearAll: clearGridFilters,
  }
}))

function onGridAct(row: ArchiveFlatRow, key: string): void {
  if (key === 'detail') void openDetail(row)
}

/** 批量/粘贴结果收口 (通用件不弹业务文案): 成功回执 / 失败点名前三个; 结束后整表重拉 (D37) */
function onBulkResult(r: {
  kind: 'batch' | 'paste'; ok: number; fail: number; error: string
  failed: { row: ArchiveFlatRow; col: OaCol<ArchiveFlatRow> }[]
}): void {
  if (r.fail === 0) {
    toast(r.kind === 'batch' ? `已批量赋值 ${r.ok} 行` : `已粘贴保存 ${r.ok} 格`, 'ok')
  } else {
    const names = r.failed.slice(0, 3).map((f) => `${f.row.employeeName}·${f.col.title}`).join('、')
    toast(`${r.fail} 格保存失败（${names}${r.failed.length > 3 ? '等' : ''}）：${r.error}`, 'err')
  }
  void reload()
}

function employeeIdOf(r: ArchiveFlatRow): string {
  return r.employeeId
}

// 跨页选中缓存: 翻页只增删 selected, 缓存随 selected 增删 (不因行不在当前页而剔除; D25)
watch([selected, gridRows], () => {
  pickedRows.value = syncPickedRows(pickedRows.value, selected.value, gridRows.value, employeeIdOf)
})
const batchRows = computed<ArchiveFlatRow[]>(() => selected.value
  .map((k) => pickedRows.value.get(String(k)))
  .filter((r): r is ArchiveFlatRow => r !== undefined))

/** 单格保存: 空串 = 清空 (amount null); 成功后回灌该格并置 unified=false;
 *  失败 Promise reject 让 OaEditableCell 回滚标红 (不加 toast, 格红标即反馈);
 *  年月取行自带加载期间 (批量执行中改筛选也写回原月份; D41) */
async function saveCell(row: ArchiveFlatRow, col: OaCol<ArchiveFlatRow>, v: string | number): Promise<void> {
  const period = row.loadedPeriod ?? periodOf()
  if (!period) throw new Error('缺少生效月份')
  const amount = v === '' ? null : Number(v)
  await savePayrollArchiveCell(row.employeeId, period.year, period.month, col.key, amount)
  const hit = row.cells.find((c) => c.itemId === col.key)
  if (hit) {
    hit.amount = amount
    hit.unified = false
  }
}

async function afterArchiveWrite(): Promise<void> {
  if (detail.value) await refreshDetail()
  await reload()
}

/** 粘贴块超范围/无对得上列: 整块未写入 (零请求), 只陈述事实 */
function onPasteReject(p: { reason: 'overflow' | 'no-column'; overRows: number; overCols: number }): void {
  if (p.reason === 'overflow') {
    const parts = [p.overRows ? `${p.overRows} 行` : '', p.overCols ? `${p.overCols} 列` : ''].filter(Boolean)
    toast(`粘贴块有 ${parts.join('/')} 超出当前页，未写入`, 'warn')
  } else {
    toast('粘贴块里没有能对上的列，未写入', 'warn')
  }
}

const archiveModalOpen = shallowRef(false)
const archiveModalSource = shallowRef<number>(ARCHIVE_SOURCES.fix)
const archiveModalEmployee = ref<PayrollArchiveDetail | null>(null)
function openFix(): void {
  archiveModalEmployee.value = null
  archiveModalSource.value = ARCHIVE_SOURCES.fix
  archiveModalOpen.value = true
}
/** 面板动作把手: 「办理定薪」钮住薪酬页 #tab-actions (config/archives 签), 开窗逻辑留本面板;
 *  离职结算子面板的「登记结算」把手同经本件转发 (薪酬页 settlements 签拿不到子面板 ref) */
export interface PayrollArchiveHandle { openFix(): void, openCreateSettlement(): void }
const settlementPanel = ref<PayrollSettlementHandle | null>(null)
defineExpose<PayrollArchiveHandle>({
  openFix,
  openCreateSettlement: () => settlementPanel.value?.openCreateSettlement(),
})

// ──── 档案详情抽屉 (版本历史 + 删版本 + 打印/调薪入口) ────

const detailOpen = shallowRef(false)
const detail = ref<PayrollArchiveDetail | null>(null)
const detailLoading = shallowRef(false)
const detailSeq = reqSeq()

async function openDetail(row: { employeeId: string }): Promise<void> {
  const my = detailSeq.next()
  detailOpen.value = true
  detailLoading.value = true
  try {
    const d = await fetchPayrollArchiveDetail(row.employeeId)
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中员工
    detail.value = d
  } catch (e) {
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到失败不关新请求的抽屉
    readFail(e, '读取档案详情失败')
    detailOpen.value = false
  } finally {
    if (detailSeq.isLatest(my)) detailLoading.value = false // 晚到不关新请求的 loading
  }
}
async function refreshDetail(): Promise<void> {
  if (!detail.value) return
  const my = detailSeq.next()
  try {
    const d = await fetchPayrollArchiveDetail(detail.value.employeeId)
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中员工
    detail.value = d
  } catch {
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到失败不清新请求的详情
    detail.value = null
  }
}

const deleteVersionId = shallowRef('')
async function removeVersion(): Promise<void> {
  if (!deleteVersionId.value) return
  if (await submitWithToast(() => deletePayrollArchiveVersion(deleteVersionId.value), '薪资版本已删除')) {
    deleteVersionId.value = ''
    await afterArchiveWrite()
  }
}

/** 调薪入口从详情抽屉发起 (预填当前员工) */
async function adjustFromDetail(): Promise<void> {
  if (!detail.value) return
  archiveModalEmployee.value = detail.value
  archiveModalSource.value = ARCHIVE_SOURCES.adjust
  archiveModalOpen.value = true
}

// ──── 打印单据 (核定单 / 调整确认单; 打印恒可用) ────

const printOpen = shallowRef(false)
const printTitle = shallowRef('')
const printMeta = ref<{ label: string; value: string }[]>([])
const printColumns = ref<PayrollPrintColumn[]>([])
const printRows = ref<Record<string, string>[]>([])
const printSummary = ref('')

/** 打最新一版核定单 (模板判空窄化; 无版本按钮不渲染, 这里兜卫) */
function printLatestOffering(): void {
  const latest = detail.value?.versions[0]
  if (!latest || !detail.value) return
  printOffering(detail.value, latest)
}

/** 入职薪资核定单 (版本逐项月额 + 合计) */
function printOffering(employee: PayrollArchiveDetail, version: PayrollArchiveVersionRow): void {
  printTitle.value = '入职薪资核定单'
  printMeta.value = [
    { label: '员工', value: employee.employeeName },
    { label: '入职日期', value: employee.hireDate || '—' },
    { label: '转正日期', value: employee.formalDate || '—' },
    { label: '生效日期', value: version.enableDate },
    { label: '核定原因', value: version.reason || '入职定薪' },
  ]
  printColumns.value = [
    { label: '工资项目', key: 'name' },
    { label: '月金额（元）', key: 'amount' },
  ]
  printRows.value = version.items.map((i) => ({ name: i.itemName, amount: money(i.amount) }))
  printSummary.value = `月工资标准合计：${money(version.total)} 元`
  printOpen.value = true
}

/** 薪资调整确认单 (相邻版本 before → after 逐项对照) */
function printAdjustment(employee: PayrollArchiveDetail, version: PayrollArchiveVersionRow): void {
  const at = employee.versions.findIndex((v) => v.id === version.id)
  const before = at >= 0 ? employee.versions[at + 1] : undefined
  const names = new Map<string, string>()
  for (const v of [before, version]) {
    for (const i of v?.items ?? []) names.set(i.itemId, i.itemName)
  }
  const beforeMap = new Map(before?.items.map((i) => [i.itemId, i.amount]) ?? [])
  const afterMap = new Map(version.items.map((i) => [i.itemId, i.amount]))
  printTitle.value = '薪资调整确认单'
  printMeta.value = [
    { label: '员工', value: employee.employeeName },
    { label: '调整前月工资标准', value: before ? `${money(before.total)} 元（自 ${before.enableDate}）` : '无（首次定薪）' },
    { label: '调整后月工资标准', value: `${money(version.total)} 元（自 ${version.enableDate}）` },
    { label: '调整原因', value: version.reason || '—' },
  ]
  printColumns.value = [
    { label: '工资项目', key: 'name' },
    { label: '调整前（元）', key: 'before' },
    { label: '调整后（元）', key: 'after' },
    { label: '差额（元）', key: 'diff' },
  ]
  printRows.value = [...names.entries()].map(([itemId, name]) => {
    const b = beforeMap.get(itemId) ?? 0
    const a = afterMap.get(itemId) ?? 0
    return { name, before: money(b), after: money(a), diff: money(a - b) }
  })
  printSummary.value = `月工资标准变动：${money(before?.total ?? 0)} 元 → ${money(version.total)} 元`
  printOpen.value = true
}

// ──── 子页 2: 离职结算 — 抽出为 PayrollSettlementPanel (SAL_SETTLEMENTS 台账自读自写) ────
</script>

<template>
  <div class="space-y-4">
    <!-- 两子页切换: 分段签 (Tabs.vue 视觉单源; 药丸组已废); 外部点名 view 时二级签行归页壳, 这里不渲染 -->
    <Tabs
      v-if="mountAll"
      v-model="viewIdx"
      :tabs="VIEW_TABS"
    />

    <!-- ──── 子页: 薪资档案 (基准值表格; v-show 保切签筛选/页码状态; 外部点名时只挂这一块) ──── -->
    <div
      v-if="mountAll || currentView === 'archives'"
      v-show="currentView === 'archives'"
      class="flex min-h-0 flex-col gap-3"
    >
      <!-- 锁定月提示 (D35): 只提示不拦截保存; 数据就绪才提示, 免得组/月切换后沿用上一组的锁定态 -->
      <Banner
        v-if="periodReady && gridReady && SAL_ARCHIVE_GRID.monthLocked"
        tone="warn"
      >
        所选月份的月度单已确认锁定，这里的修改需取消确认并重算后才生效
      </Banner>

      <p
        v-if="periodReady && gridBusy"
        class="text-[12.5px] text-ink-3"
      >
        正在读取基准值…
      </p>
      <p
        v-if="periodReady && !SAL_ARCHIVE_GRID.columns.length && !gridBusy"
        class="text-[12.5px] text-ink-3"
      >
        该组模板里没有基准值项目
      </p>
      <!-- 接入左侧筛选栏后：保留专用录入表的组/月/部门与编辑切换/导出（无重复搜索筛选条） -->
      <div
        v-if="hasFilterRail && periodReady"
        class="flex flex-wrap items-center gap-2"
      >
        <OaSelect
          :model-value="groupId"
          size="md"
          class="iw-m"
          placeholder="选择薪资组"
          :options="groupOptions"
          @update:model-value="onGroupChange"
        />
        <OaDateField
          :model-value="month"
          kind="month"
          class="h-9 iw-m text-[13px]"
          @update:model-value="onMonthChange"
        />
        <OaSelect
          :model-value="gridDeptId"
          size="md"
          class="iw-m"
          placeholder="全部部门"
          :options="deptFilterOptions"
          @update:model-value="onDeptChange"
        />
        <span class="flex-1" />
        <button
          v-if="canEdit"
          class="btn h-9"
          @click="toggleEditing"
        >
          {{ editing ? '查看' : '编辑' }}
        </button>
        <button
          class="btn h-9"
          :disabled="!periodReady || !gridReady"
          @click="exportGrid"
        >
          <Download class="h-3.5 w-3.5" /> 导出
        </button>
      </div>
      <!-- 单行极简顶栏 + 编辑形态四开关经 ListPane 透传 -->
      <ListPane
        v-if="periodReady"
        v-model:search="gridKeyword"
        v-model:col-filters="colFilters"
        v-model:sort="sort"
        v-model:page="gridPage"
        v-model:page-size="gridSize"
        v-model:selected="selected"
        :hide-top-bar="hasFilterRail"
        header-filter
        search-enabled
        search-placeholder="搜索姓名…"
        :has-extra-active="Boolean(gridDeptId)"
        :cols="visibleCols"
        :rows="gridRows"
        :total="SAL_ARCHIVE_GRID.total"
        :facet-loader="facetLoader"
        :conflict-cols="conflictCols"
        :filter-epoch="filterEpoch"
        :row-key="employeeIdOf"
        :selectable="editing && canEdit"
        :editing="editing"
        :batch-assign="editing && canEdit"
        :batch-rows="batchRows"
        :paste-fill="editing && canEdit"
        :empty-text="emptyText"
        @reset="clearGridFilters"
        @act="onGridAct"
        @bulk-result="onBulkResult"
        @paste-reject="onPasteReject"
      >
        <template #top-left>
          <OaSelect
            :model-value="groupId"
            size="md"
            class="iw-m"
            placeholder="选择薪资组"
            :options="groupOptions"
            @update:model-value="onGroupChange"
          />
          <OaDateField
            :model-value="month"
            kind="month"
            class="h-9 iw-m text-[13px]"
            @update:model-value="onMonthChange"
          />
          <OaSelect
            :model-value="gridDeptId"
            size="md"
            class="iw-m"
            placeholder="全部部门"
            :options="deptFilterOptions"
            @update:model-value="onDeptChange"
          />
        </template>
        <template #top-right>
          <button
            v-if="canEdit"
            class="btn h-9"
            @click="toggleEditing"
          >
            {{ editing ? '查看' : '编辑' }}
          </button>
          <button
            class="btn h-9"
            :disabled="!periodReady || !gridReady"
            @click="exportGrid"
          >
            <Download class="h-3.5 w-3.5" /> 导出
          </button>
        </template>
      </ListPane>

      <!-- 组/月未齐: 仍保留组/月切换卡 -->
      <section
        v-else
        class="card flex flex-wrap items-center gap-2 px-4 py-4 text-[12.5px] text-ink-3"
      >
        <OaSelect
          :model-value="groupId"
          size="md"
          class="iw-m"
          placeholder="选择薪资组"
          :options="groupOptions"
          @update:model-value="onGroupChange"
        />
        <OaDateField
          :model-value="month"
          kind="month"
          class="h-9 iw-m text-[13px]"
          @update:model-value="onMonthChange"
        />
        <span>请选择薪资组与生效月份</span>
      </section>
    </div>

    <!-- ──── 子页: 离职结算 (抽出为零 props 子件; 包一层 v-show 保切签状态) ──── -->
    <div
      v-if="mountAll || currentView === 'settlements'"
      v-show="currentView === 'settlements'"
    >
      <PayrollSettlementPanel ref="settlementPanel" />
    </div>

    <!-- ──── 档案详情抽屉 (版本历史) ──── -->
    <Drawer
      :open="detailOpen"
      size="lg"
      module="finance"
      :title="detail ? `薪资档案 · ${detail.employeeName}` : '薪资档案'"
      @close="detailOpen = false"
    >
      <div
        v-if="detailLoading"
        class="mt-4 text-[12.5px] text-ink-3"
      >
        正在读取版本历史…
      </div>
      <template v-else-if="detail">
        <div class="mt-4 flex flex-wrap items-center gap-x-6 gap-y-1 text-[12.5px] text-ink-2">
          <span>入职日期：{{ detail.hireDate || '—' }}</span>
          <span>转正日期：{{ detail.formalDate || '—' }}</span>
        </div>
        <div class="mt-3 flex gap-2">
          <button
            class="btn primary h-8"
            @click="adjustFromDetail"
          >
            <Pencil class="h-3.5 w-3.5" /> 办理调薪
          </button>
          <button
            v-if="detail.versions.length"
            class="btn ghost h-8"
            @click="printLatestOffering"
          >
            <Printer class="h-3.5 w-3.5" /> 打印薪资核定单
          </button>
        </div>
        <p
          v-if="!detail.versions.length"
          class="mt-4 rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
        >
          该员工还没有薪资版本
        </p>
        <!-- 版本逐项月额小表留裸表 (刀4 复核转留裸): 嵌在版本 v-for 块内每版本一张、仅 tbody 两列,
             迁 OaTable 每版本块底部多出分页条属视觉噪音、分页状态按版本持有不可行 (批1 BaseSettlesPanel
             / 批3 计税档距表判例), 换壳必变行为 —— 裸表闸计数内, 见任务计划刀4节 -->
        <div
          v-for="version in detail.versions"
          :key="version.id"
          class="mt-3 rounded-[10px] border border-line px-4 py-3"
        >
          <div class="flex flex-wrap items-center gap-2">
            <span
              class="badge"
              :class="version.source === ARCHIVE_SOURCES.adjust ? 'warn' : 'info'"
            >{{ version.sourceText }}</span>
            <span class="text-[13px] font-semibold text-ink">生效日 {{ version.enableDate }}</span>
            <span class="text-[12.5px] text-ink-2">月工资标准 {{ money(version.total) }} 元</span>
            <span
              v-if="version.reason"
              class="text-[12px] text-ink-3"
            >原因：{{ version.reason }}</span>
            <span class="flex-1" />
            <button
              class="btn ghost h-7 px-2 text-[12px]"
              @click="printOffering(detail, version)"
            >
              <Printer class="h-3.5 w-3.5" /> 核定单
            </button>
            <button
              class="btn ghost h-7 px-2 text-[12px]"
              @click="printAdjustment(detail, version)"
            >
              <Printer class="h-3.5 w-3.5" /> 调整确认单
            </button>
            <button
              class="btn ghost h-7 px-2 text-[12px] text-down"
              @click="deleteVersionId = version.id"
            >
              <Trash2 class="h-3.5 w-3.5" /> 删除
            </button>
          </div>
          <table class="mt-2 w-full text-[12px]">
            <tbody>
              <tr
                v-for="item in version.items"
                :key="item.itemId"
                class="border-b border-line/50 last:border-0"
              >
                <td class="py-1.5 pr-3 text-ink-2">
                  {{ item.itemName }}
                </td>
                <td class="py-1.5 text-right text-ink-2">
                  {{ money(item.amount) }} 元
                </td>
              </tr>
            </tbody>
          </table>
          <p
            v-if="version.remark"
            class="mt-1.5 text-[11.5px] text-ink-3"
          >
            备注：{{ version.remark }}
          </p>
        </div>
      </template>
    </Drawer>

    <!-- ──── 弹窗 / 确认 / 打印 ──── -->
    <PayrollArchiveModal
      v-model:open="archiveModalOpen"
      :source="archiveModalSource"
      :employee="archiveModalEmployee"
      @saved="afterArchiveWrite"
    />
    <PayrollPrintDrawer
      v-model:open="printOpen"
      :title="printTitle"
      :meta="printMeta"
      :columns="printColumns"
      :rows="printRows"
      :summary="printSummary"
    />
    <ConfirmBox
      v-if="deleteVersionId"
      title="删除这条薪资版本"
      :consequence="'删除后该版本从历史消失；误删只能按原值重录。'"
      ok-text="确认删除"
      @close="deleteVersionId = ''"
      @ok="removeVersion"
    />
  </div>
</template>