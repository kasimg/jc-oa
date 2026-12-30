<script setup lang="ts">
// 假期管理 /attendanceleave — 四页签 (V146 刀3: 休假设置/假期方案/假期余额/余额流水)
// 「休假设置」假种字典 (码位 V146 换轨 1事假..14哺乳假, 5年假/6调休假是额度假种; 2026-12-23 起
// 仅 9/10/11/12/14 可删 (有引用拒删), 其余码位只编辑不删; 写按钮按权限点显隐);
// 「假期方案」年资档升序编辑 (满 X 年 Y 天, 乱序行内红字, 后端 ATT-1068 严闸兜底);
// 「假期余额」面板原样迁入 (授予额度 + 手动调整入口, 负剩余 = 超休示警);
// 「余额流水」发放/扣减/清零留痕 (变动带符号着色: 负红正绿)。
// 读面失败 readWithToast; 写动作全走 coding-write-modal 钦定壳 + submitWithToast, ATT-1xxx 原句上屏。
// 列表走 ListPane 统一壳 (样式漏网清剿刀A): 页根 page-bounded 视口帽 + PageTabs bounded,
// 各签表格区内滚、页签行与动作钮钉住; 全量读口前端按 [10,20,50] 档切片 (后端不分页定案不动)。
import { computed, onMounted, reactive, ref, shallowRef } from 'vue'
import { Plus, RefreshCw } from 'lucide-vue-next'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import ListPane from '@/components/ListPane.vue'
import OaSelect from '@/components/OaSelect.vue'
import PageHeader from '@/components/PageHeader.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import AttendanceBalancePanel from '@/components/AttendanceBalancePanel.vue'
import AttendanceLeaveTypeModal from '@/components/AttendanceLeaveTypeModal.vue'
import AttendanceLeaveSchemaModal from '@/components/AttendanceLeaveSchemaModal.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  ATT_LEAVE_LOGS, ATT_LEAVE_SCHEMAS, ATT_LEAVE_TYPES, autoGrantLeaveYear, deleteLeaveSchema,
  deleteLeaveType, isLeaveTypeDeletable,
  leaveTypeTextOf, leaveUnitText, loadLeaveBalanceLogs,
  loadLeaveSchemas, loadLeaveTypes, signBadge, signedDaysText, toggleBadge,
  type LeaveBalanceLogRow, type LeaveSchemaRow, type LeaveTypeRow,
} from '@/data/leave'
import {
  isAnnualLeaveCode, schemaDaysText, schemaEmployeesText, tiersText,
} from '@/data/leaveSchema'
import { ATT_EMPLOYEES, ensureAttendanceBoot, loadAttendanceEmployees } from '@/data/attendance'
import { downloadLink, previewLink } from '@/biz/preview'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { readWithToast, submitWithToast } from '@/stores/toast'
import { moneyMax, todayText, yearCandidates } from '@/utils/format'

const TABS = [
  { key: 'type', label: '休假设置' },
  { key: 'schema', label: '假期方案' },
  { key: 'balance', label: '假期余额' },
  { key: 'log', label: '余额流水' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = ref<TabKey>('type')
const auth = useAuthStore()
const canManage = computed(() => auth.hasPoint(PT['attendance.leave.manage']))

function switchTab(next: TabKey): void {
  tab.value = next
  if (next === 'type') void loadTypesTab()
  if (next === 'schema') void loadSchemasTab()
  if (next === 'log') void runLogQuery()
}

// 字典读口各页签共用一份 (方案弹窗假种下拉/余额弹窗额度种下拉都吃它), 缺了补拉
async function ensureTypes(): Promise<void> {
  if (ATT_LEAVE_TYPES.length) return
  await loadLeaveTypes()
}

// ──── 页签 1: 休假设置 (假种字典, code 即引用键; 编辑走 AttendanceLeaveTypeModal) ────

const typeBusy = ref(false)
async function loadTypesTab(): Promise<void> {
  if (typeBusy.value) return
  typeBusy.value = true
  await readWithToast(() => loadLeaveTypes(), '读取假种字典失败，请重试')
  typeBusy.value = false
}

const typeModalOpen = ref(false)
const typeEditRow = ref<LeaveTypeRow | null>(null)
function openTypeCreate(): void {
  typeEditRow.value = null
  typeModalOpen.value = true
}
function openTypeEdit(row: LeaveTypeRow): void {
  typeEditRow.value = row
  typeModalOpen.value = true
}

const delTypeTarget = ref<LeaveTypeRow | null>(null)
const delTypeBusy = ref(false)
async function confirmDeleteType(): Promise<void> {
  const row = delTypeTarget.value
  if (!row || delTypeBusy.value) return
  delTypeBusy.value = true
  if (await submitWithToast(() => deleteLeaveType(row.code), '假种已删除')) {
    delTypeTarget.value = null
  }
  delTypeBusy.value = false
}

// ──── 页签 2: 假期方案 (年资档升序; 编辑/删除) ────

const schemaBusy = ref(false)

/** 立即配当年 (余额为空刀 2026-11-05): 幂等补配, 已有流水的员工自动跳过; 结果看余额流水页签 */
const grantBusy = ref(false)
async function runAutoGrant(): Promise<void> {
  if (grantBusy.value) return
  grantBusy.value = true
  await submitWithToast(() => autoGrantLeaveYear(new Date().getFullYear()), '已触发年假自动配给')
  grantBusy.value = false
}

async function loadSchemasTab(): Promise<void> {
  if (schemaBusy.value) return
  schemaBusy.value = true
  await readWithToast(() => Promise.all([loadLeaveSchemas(), ensureTypes()]), '读取假期方案失败，请重试')
  schemaBusy.value = false
}

const schemaModalOpen = ref(false)
const schemaEditRow = ref<LeaveSchemaRow | null>(null)
function openSchemaCreate(): void {
  schemaEditRow.value = null
  schemaModalOpen.value = true
}
function openSchemaEdit(row: LeaveSchemaRow): void {
  schemaEditRow.value = row
  schemaModalOpen.value = true
}

const delSchemaTarget = ref<LeaveSchemaRow | null>(null)
const delSchemaBusy = ref(false)
async function confirmDeleteSchema(): Promise<void> {
  const row = delSchemaTarget.value
  if (!row || delSchemaBusy.value) return
  delSchemaBusy.value = true
  if (await submitWithToast(() => deleteLeaveSchema(row.id), '假期方案已删除')) {
    delSchemaTarget.value = null
  }
  delSchemaBusy.value = false
}

// ──── 页签 4: 余额流水 (顶部年度切换 + 表头多列筛选) ────

const logQuery = reactive({ year: todayText().slice(0, 4) })
const logBusy = ref(false)
// 流水页签是否露面过 (没展示过的页签不存在陈旧面, 余额写后只重拉露面过的)
let logsShown = false
async function runLogQuery(): Promise<void> {
  if (logBusy.value) return
  logBusy.value = true
  logsShown = true
  await readWithToast(() => Promise.all([
    loadLeaveBalanceLogs({ year: logQuery.year, employeeId: '', leaveType: '' }),
    ensureTypes(),
  ]), '读取余额流水失败，请重试')
  logBusy.value = false
}

/** 假期余额面板 (授予/调整) 写完上抛到这里: 流水露面过就联动重拉, 授予/调整也是留痕动作 */
function onBalanceSaved(): void {
  if (logsShown) void runLogQuery()
}

function onLogYearChange(v: string): void {
  logQuery.year = v
  logPage.value = 1
  void runLogQuery()
}

function resetLogTopFilters(): void {
  logQuery.year = todayText().slice(0, 4)
  logPage.value = 1
  void runLogQuery()
}

const logYearOpts = computed(() => yearCandidates(todayText().slice(0, 4)).map((y) => ({ v: y, t: y })))

// ──── 三签表格列 (OaTable 列配置; 两态色档 toggleBadge / 变动色档 signBadge 单源 data/leave) ────

const typeSearch = shallowRef('')
const typeCols: OaCol<LeaveTypeRow>[] = [
  { key: 'code', title: '码', strong: true, num: true, filterType: 'num' },
  { key: 'name', title: '名称', filterType: 'text' },
  { key: 'hasSalary', title: '带薪', filterType: 'enum', filterValue: (r) => (r.hasSalary ? '是' : '否'), text: (r) => (r.hasSalary ? '是' : '否') },
  { key: 'hasBalance', title: '额度种', type: 'badge', filterType: 'enum', filterValue: (r) => (r.hasBalance ? '额度种' : '—'), tone: (r) => toggleBadge(r.hasBalance), text: (r) => (r.hasBalance ? '额度种' : '—') },
  { key: 'unit', title: '单位', filterType: 'enum', filterValue: (r) => leaveUnitText(r.unit), text: (r) => leaveUnitText(r.unit) },
  { key: 'sortOrder', title: '排序', num: true, filterType: 'num' },
  { key: 'isDefault', title: '默认', filterType: 'enum', filterValue: (r) => (r.isDefault ? '是' : '—'), text: (r) => (r.isDefault ? '是' : '—') },
  { key: 'enabled', title: '启用', type: 'badge', filterType: 'enum', filterValue: (r) => (r.enabled ? '启用' : '停用'), tone: (r) => toggleBadge(r.enabled), text: (r) => (r.enabled ? '启用' : '停用') },
  { key: 'op', title: '操作', type: 'actions', acts: (r): OaRowAct[] => (!canManage.value ? [] : [
    { k: 'edit', t: '编辑', icon: 'pencil' },
    ...(isLeaveTypeDeletable(r.code)
      ? [{ k: 'del', t: '删除', icon: 'trash', danger: true } as OaRowAct]
      : []),
  ]) },
]
const typePage = shallowRef(1)
const typeSize = shallowRef(20)
const typeBaseRows = computed(() => {
  const kw = typeSearch.value.trim().toLowerCase()
  if (!kw) return ATT_LEAVE_TYPES
  return ATT_LEAVE_TYPES.filter((r) => r.name.toLowerCase().includes(kw) || String(r.code).includes(kw))
})
const typeFilter = useTableHeaderFilter<LeaveTypeRow>(
  () => typeBaseRows.value,
  () => typeCols,
  { topFilterKey: () => typeSearch.value.trim() },
)
function typeKeyOf(r: LeaveTypeRow): number {
  return r.code
}
/** 行钮回抛: 编辑/删除 (删除仅白名单 5 码位且按点显隐) */
function onTypeAct(row: LeaveTypeRow, k: string): void {
  if (k === 'edit') openTypeEdit(row)
  else if (k === 'del') delTypeTarget.value = row
}

const schemaSearch = shallowRef('')
const schemaCols: OaCol<LeaveSchemaRow>[] = [
  { key: 'leaveType', title: '假种', strong: true, filterType: 'enum', filterValue: (r) => leaveTypeTextOf(r.leaveType, r.leaveTypeText), text: (r) => leaveTypeTextOf(r.leaveType, r.leaveTypeText) },
  { key: 'name', title: '方案名', filterType: 'text' },
  { key: 'employees', title: '员工', filterType: 'text', filterValue: (r) => schemaEmployeesText(r), tdClass: 'max-w-[180px] truncate', tip: (r) => schemaEmployeesText(r), text: (r) => schemaEmployeesText(r) },
  { key: 'expiryModeText', title: '有效期模式', filterType: 'enum', filterValue: (r) => r.expiryModeText || '—', text: (r) => r.expiryModeText || '—' },
  { key: 'startDate', title: '假期开始', filterType: 'date', filterValue: (r) => (isAnnualLeaveCode(r.leaveType) ? '' : r.startDate || ''), text: (r) => (isAnnualLeaveCode(r.leaveType) ? '—' : r.startDate || '—') },
  { key: 'endDate', title: '假期结束', filterType: 'date', filterValue: (r) => (isAnnualLeaveCode(r.leaveType) ? '' : r.endDate || ''), text: (r) => (isAnnualLeaveCode(r.leaveType) ? '—' : r.endDate || '—') },
  { key: 'daysTotal', title: '假期天数', filterType: 'text', filterValue: (r) => schemaDaysText(r), text: (r) => schemaDaysText(r) },
  { key: 'autoGrant', title: '自动发放', filterType: 'enum', filterValue: (r) => (isAnnualLeaveCode(r.leaveType) ? (r.autoGrant ? '是' : '否') : '—'), text: (r) => (isAnnualLeaveCode(r.leaveType) ? (r.autoGrant ? '是' : '否') : '—') },
  { key: 'seniorityTiers', title: '年资档', filterType: 'text', filterValue: (r) => (isAnnualLeaveCode(r.leaveType) ? tiersText(r.seniorityTiers) : '—'), text: (r) => (isAnnualLeaveCode(r.leaveType) ? tiersText(r.seniorityTiers) : '—') },
  { key: 'priority', title: '优先级', num: true, filterType: 'num' },
  { key: 'enabled', title: '启用', type: 'badge', filterType: 'enum', filterValue: (r) => (r.enabled ? '启用' : '停用'), tone: (r) => toggleBadge(r.enabled), text: (r) => (r.enabled ? '启用' : '停用') },
  { key: 'op', title: '操作', type: 'actions', acts: (): OaRowAct[] => (canManage.value ? [
    { k: 'edit', t: '编辑', icon: 'pencil' }, { k: 'del', t: '删除', icon: 'trash', danger: true },
  ] : []) },
]
const schemaPage = shallowRef(1)
const schemaSize = shallowRef(20)
const schemaBaseRows = computed(() => {
  const kw = schemaSearch.value.trim().toLowerCase()
  if (!kw) return ATT_LEAVE_SCHEMAS
  return ATT_LEAVE_SCHEMAS.filter((r) =>
    r.name.toLowerCase().includes(kw) || leaveTypeTextOf(r.leaveType, r.leaveTypeText).toLowerCase().includes(kw))
})
const schemaFilter = useTableHeaderFilter<LeaveSchemaRow>(
  () => schemaBaseRows.value,
  () => schemaCols,
  { topFilterKey: () => schemaSearch.value.trim() },
)
function onSchemaAct(row: LeaveSchemaRow, k: string): void {
  if (k === 'edit') openSchemaEdit(row)
  else if (k === 'del') delSchemaTarget.value = row
}

const logCols: OaCol<LeaveBalanceLogRow>[] = [
  { key: 'createdAt', title: '时间', filterType: 'date', text: (r) => r.createdAt || '—' },
  { key: 'employeeName', title: '员工', strong: true, filterType: 'enum', filterValue: (r) => r.employeeName || r.employeeId, text: (r) => r.employeeName || r.employeeId },
  { key: 'leaveType', title: '假种', filterType: 'enum', filterValue: (r) => leaveTypeTextOf(r.leaveType, r.leaveTypeText), text: (r) => leaveTypeTextOf(r.leaveType, r.leaveTypeText) },
  { key: 'days', title: '变动', type: 'badge', num: true, filterType: 'num', tone: (r) => signBadge(r.days), text: (r) => `${signedDaysText(r.days)} 天` },
  { key: 'balanceAfter', title: '变动后余额', num: true, filterType: 'num', text: (r) => moneyMax(r.balanceAfter) },
  { key: 'changeTypeText', title: '类型', filterType: 'enum', filterValue: (r) => r.changeTypeText || '—', text: (r) => r.changeTypeText || '—' },
  { key: 'sourceFormId', title: '关联单号', filterType: 'text', tdClass: 'text-ink-3', text: (r) => r.sourceFormId || '—' },
  // 附件列文件名留文本展示, 预览/下载收编 actions 行钮 (2026-12-22 双钮单源: 可预览的每个附件先生成
  // pv:<id> (eye, 排下载前) 再跟既有 dl:<id> (download); 超 3 钮由 OaTable 自动收「更多」, 无附件/无实体件无钮)
  { key: 'attachments', title: '附件', filterType: 'text', filterValue: (r) => r.attachments?.map((a) => a.name).join('、') || '', text: (r) => r.attachments?.map((a) => a.name).join('、') || '—', tdClass: 'max-w-[180px] truncate', tip: (r) => r.attachments?.map((a) => a.name).join('、') || '' },
  { key: 'op', title: '操作', type: 'actions', acts: (r): OaRowAct[] => (r.attachments ?? []).flatMap((a): OaRowAct[] => [
    ...(previewLink(a) ? [{ k: `pv:${a.id}`, t: `预览 ${a.name}`, icon: 'eye' as const }] : []),
    ...(downloadLink(a) ? [{ k: `dl:${a.id}`, t: `下载 ${a.name}`, icon: 'download' as const }] : []),
  ]) },
  { key: 'remark', title: '备注', filterType: 'text', tdClass: 'max-w-[180px] truncate text-ink-3', tip: (r) => r.remark, text: (r) => r.remark || '—' },
]

/** 行钮回抛: 预览/下载走新窗直链 (key = pv|dl:<附件id> 回查行内引用; 判据走 biz/preview 单源) */
function onLogAct(r: LeaveBalanceLogRow, key: string): void {
  const i = key.indexOf(':')
  const kind = key.slice(0, i)
  if (i < 0 || (kind !== 'pv' && kind !== 'dl')) return
  const a = r.attachments?.find((x) => x.id === key.slice(i + 1))
  if (!a) return
  const href = kind === 'pv' ? previewLink(a) : downloadLink(a)
  if (href) window.open(href, '_blank')
}
const logPage = shallowRef(1)
const logSize = shallowRef(20)
const logFilter = useTableHeaderFilter<LeaveBalanceLogRow>(
  () => ATT_LEAVE_LOGS,
  () => logCols,
  { topFilterKey: () => logQuery.year },
)

function rowIdOf(r: { id: string }): string {
  return r.id
}

onMounted(() => {
  void ensureAttendanceBoot().catch(() => {}) // 员工下拉 (余额/调整弹窗选人 + 流水筛选) 借考勤域换水
  void loadTypesTab()
})

/** 余额面板重挂键: 露面刷新时翻一位, 面板随 :key 重挂 → onMounted 现拉 (考勤统计月报签同款) */
const balanceEpoch = ref(0)

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 员工台账 length 守卫保留 (别处办入职/离职
// 切回即时见新, 首启不双发); 原回调只重拉员工属假接线登记点名的残缺面 —— 补齐活动页签真重拉:
// 假种/方案按现态重拉, 余额签翻 epoch 重挂面板自拉, 流水按现筛选重查; 首挂数据拉取走 onMounted
// 原路 (boot + 假种首页), 这里跳过首挂防双发
let leaveSeen = false
useKeepAliveRefresh(() => {
  if (ATT_EMPLOYEES.length) void loadAttendanceEmployees().catch(() => {})
  if (!leaveSeen) {
    leaveSeen = true
    return
  }
  if (tab.value === 'type') void loadTypesTab()
  else if (tab.value === 'schema') void loadSchemasTab()
  else if (tab.value === 'balance') balanceEpoch.value++
  else void runLogQuery()
})

useTopbarActions(computed<TopbarActionItem[]>(() => {
  if (!canManage.value) return []
  if (tab.value === 'type') {
    return [{ id: 'create-type', label: '新增假种', icon: Plus, primary: true, onClick: openTypeCreate }]
  }
  if (tab.value === 'schema') {
    return [
      {
        id: 'auto-grant',
        label: grantBusy.value ? '配给中…' : '立即配当年',
        icon: RefreshCw,
        disabled: grantBusy.value,
        title: '按年资档幂等补配本年度年假（已配过的员工自动跳过）',
        onClick: () => { void runAutoGrant() },
      },
      { id: 'create-schema', label: '新增方案', icon: Plus, primary: true, onClick: openSchemaCreate },
    ]
  }
  return []
}))

useFilterRail(computed<FilterRailConfig>(() => {
  const base = {
    scopes: TABS.map((t) => ({ key: t.key, label: t.label })),
    activeScope: tab.value,
    onSelectScope: (key: string) => { switchTab(key as TabKey) },
  }
  if (tab.value === 'type') {
    return {
      ...base,
      searchEnabled: true,
      search: typeSearch.value,
      searchPlaceholder: '搜索假种名称…',
      onUpdateSearch: (v) => { typeSearch.value = v },
      cols: typeCols,
      priorityCols: ['name', 'hasSalary', 'hasBalance', 'unit', 'enabled'],
      colFilters: typeFilter.colFilters.value,
      conflictCols: typeFilter.conflictCols.value,
      facetLoader: typeFilter.facetLoader,
      onUpdateColFilters: (next) => { typeFilter.colFilters.value = next },
      onClearAll: () => { typeSearch.value = ''; typeFilter.resetAll() },
    }
  }
  if (tab.value === 'schema') {
    return {
      ...base,
      searchEnabled: true,
      search: schemaSearch.value,
      searchPlaceholder: '搜索方案名/假种…',
      onUpdateSearch: (v) => { schemaSearch.value = v },
      cols: schemaCols,
      priorityCols: ['leaveType', 'name', 'expiryModeText', 'autoGrant', 'enabled'],
      colFilters: schemaFilter.colFilters.value,
      conflictCols: schemaFilter.conflictCols.value,
      facetLoader: schemaFilter.facetLoader,
      onUpdateColFilters: (next) => { schemaFilter.colFilters.value = next },
      onClearAll: () => { schemaSearch.value = ''; schemaFilter.resetAll() },
    }
  }
  if (tab.value === 'log') {
    return {
      ...base,
      searchEnabled: false,
      cols: logCols,
      priorityCols: ['employeeName', 'leaveType', 'changeTypeText', 'createdAt'],
      colFilters: logFilter.colFilters.value,
      conflictCols: logFilter.conflictCols.value,
      facetLoader: logFilter.facetLoader,
      onUpdateColFilters: (next) => { logFilter.colFilters.value = next },
      onClearAll: () => { resetLogTopFilters(); logFilter.resetAll() },
    }
  }
  return { ...base, searchEnabled: false, cols: [] }
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="考勤" />

    <!-- ============ 页签 1: 休假设置 (假种字典) ============ -->
    <template v-if="tab === 'type'">
      <ListPane
        v-model:search="typeSearch"
        v-model:page="typePage"
        v-model:page-size="typeSize"
        v-model:col-filters="typeFilter.colFilters.value"
        v-model:sort="typeFilter.sort.value"
        header-filter
        hide-top-bar
        search-enabled
        search-placeholder="搜索假种名称…"
        :cols="typeCols"
        :rows="typeFilter.filteredRows.value"
        :row-key="typeKeyOf"
        :conflict-cols="typeFilter.conflictCols.value"
        :facet-loader="typeFilter.facetLoader"
        :filter-epoch="typeFilter.filterEpoch.value"
        empty-text="假种字典还是空的"
        @act="onTypeAct"
      />
    </template>

    <!-- ============ 页签 2: 假期方案 ============ -->
    <template v-else-if="tab === 'schema'">
      <ListPane
        v-model:search="schemaSearch"
        v-model:page="schemaPage"
        v-model:page-size="schemaSize"
        v-model:col-filters="schemaFilter.colFilters.value"
        v-model:sort="schemaFilter.sort.value"
        header-filter
        hide-top-bar
        search-enabled
        search-placeholder="搜索方案名/假种…"
        :cols="schemaCols"
        :rows="schemaFilter.filteredRows.value"
        :row-key="rowIdOf"
        :conflict-cols="schemaFilter.conflictCols.value"
        :facet-loader="schemaFilter.facetLoader"
        :filter-epoch="schemaFilter.filterEpoch.value"
        empty-text="还没有假期方案"
        @act="onSchemaAct"
      />
    </template>

    <!-- ============ 页签 3: 假期余额 (面板自含筛选/新增/调整入口, 挂载即换水; epoch 露面重挂拉最新) ============ -->
    <AttendanceBalancePanel
      v-else-if="tab === 'balance'"
      :key="balanceEpoch"
      @saved="onBalanceSaved"
    />

    <!-- ============ 页签 4: 余额流水 ============ -->
    <template v-else-if="tab === 'log'">
      <div class="flex items-center gap-2 rounded-[10px] border border-line bg-surface px-3 py-2">
        <span class="text-[12.5px] text-ink-3">年度</span>
        <OaSelect
          class="iw-s"
          size="md"
          :options="logYearOpts"
          :model-value="logQuery.year"
          @update:model-value="onLogYearChange"
        />
      </div>
      <ListPane
        v-model:page="logPage"
        v-model:page-size="logSize"
        v-model:col-filters="logFilter.colFilters.value"
        v-model:sort="logFilter.sort.value"
        header-filter
        hide-top-bar
        :cols="logCols"
        :rows="logFilter.filteredRows.value"
        :row-key="rowIdOf"
        :conflict-cols="logFilter.conflictCols.value"
        :facet-loader="logFilter.facetLoader"
        :filter-epoch="logFilter.filterEpoch.value"
        empty-text="该筛选下暂无余额流水"
        @reset="resetLogTopFilters"
        @act="onLogAct"
      />
    </template>

    <!-- 弹窗 -->
    <AttendanceLeaveTypeModal
      v-model:open="typeModalOpen"
      :edit-row="typeEditRow"
    />
    <AttendanceLeaveSchemaModal
      v-model:open="schemaModalOpen"
      :edit-row="schemaEditRow"
    />

    <ConfirmBox
      v-if="delTypeTarget"
      title="删除假种"
      :consequence="`将删除假期类型「${delTypeTarget.name}」（码 ${delTypeTarget.code}）。删除后请假下拉不再显示该假种，码位可再次新增。`"
      ok-text="确认删除"
      :busy="delTypeBusy"
      @close="delTypeTarget = null"
      @ok="confirmDeleteType"
    />
    <ConfirmBox
      v-if="delSchemaTarget"
      title="删除假期方案"
      :consequence="`将删除假种「${leaveTypeTextOf(delSchemaTarget.leaveType, delSchemaTarget.leaveTypeText)}」的方案「${delSchemaTarget.name}」。${isAnnualLeaveCode(delSchemaTarget.leaveType) ? '删除后该假种不再按此方案发放额度。' : '删除后将冲回该方案尚未使用的员工假期余额。'}`"
      ok-text="确认删除"
      :busy="delSchemaBusy"
      @close="delSchemaTarget = null"
      @ok="confirmDeleteSchema"
    />
  </div>
</template>
