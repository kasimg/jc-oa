<script setup lang="ts">
// 假期管理「假期余额」页签 — 余额列表 + 分配/编辑弹窗 + 手动调整入口 + 删除确认
// 读 GET /api/attendance/leave-balances (在职员工 × 年假/调休名册骨架全员出列, 无账本行全 0;
// 其余额度种只按实际分配账本/流水行出行, 未分配员工不铺零〔2026-12-25 收窄〕;
// 已用/剩余按流水派生; 年/部门筛选; 全量行后端不分页〔照后端自研定案〕,
// 前端 OaTable 按 [10,20,50] 档切片 + 区内滚动〔列表控件统一刀 2026-11-09 刀1〕);
// 写经 AttendanceBalanceModal (POST /leave-balance/save 分配/编辑)、
// AttendanceBalanceAdjustModal (POST /leave-balance/adjust 发放/扣减/清零) 与删除确认 (POST /leave-balance/delete)。
// 剩余负数 = 超休, 红色示警 (remainingBadge 单源); 删除为逻辑删, 派生已用不受影响。
// 天数列 moneyMax 渲染 (千分位最多两位小数, 半天 0.5 保真)。
import { computed, onMounted, reactive, ref, shallowRef, watch } from 'vue'
import { Plus, RefreshCw, SlidersHorizontal } from 'lucide-vue-next'
import AttendanceBalanceModal from '@/components/AttendanceBalanceModal.vue'
import AttendanceBalanceAdjustModal from '@/components/AttendanceBalanceAdjustModal.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import ListPane from '@/components/ListPane.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  ATT_BALANCES, ATT_EMPLOYEES, deleteAttendanceBalance, loadAttendanceBalances,
  loadAttendanceEmployees, remainingBadge, type AttendanceBalanceQuery,
  type AttendanceBalanceRow,
} from '@/data/attendance'
import { queryAttendanceBalanceFacets } from '@/data/attendanceHeaderFilter'
import { ATT_LEAVE_TYPES, leaveTypeTextOf, loadLeaveTypes } from '@/data/leave'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { submitWithToast, toast } from '@/stores/toast'
import { moneyMax, todayText, yearCandidates } from '@/utils/format'

const auth = useAuthStore()
const canBalance = computed(() => auth.hasPoint(PT['attendance.balance.edit']))
const canManage = computed(() => auth.hasPoint(PT['attendance.leave.manage']))

const query = reactive<AttendanceBalanceQuery>(
  { year: todayText().slice(0, 4), departmentId: '', employeeIds: [] })

// 年份筛选换装 OaSelect (2026-11-07): 候选 = 今年为中心近 15 年 (utils 单源)
const yearOpts = computed(() => yearCandidates(todayText().slice(0, 4)))

function onYearChange(v: string): void {
  query.year = v
}

function resetTopFilters(): void {
  query.year = todayText().slice(0, 4)
}

// 假种文案: 优先吃后端行 leaveTypeText, 缺失回落字典现值 → 兜底码表 (leave.ts 单源)
function leaveTypeText(row: AttendanceBalanceRow): string {
  return leaveTypeTextOf(row.leaveType, row.leaveTypeText)
}

// ──── 余额表列 (OaTable 列配置; 剩余列走 cell-remaining 槽: remainingBadge 色档 + 超休尾缀) ────
const balanceCols: OaCol<AttendanceBalanceRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, filterType: 'enum', filterValue: (r) => r.employeeId, text: (r) => r.employeeName || r.employeeId },
  { key: 'leaveType', title: '假期类型', filterType: 'enum', filterValue: (r) => String(r.leaveType), text: leaveTypeText },
  { key: 'statYear', title: '年度', num: true, filterType: 'num' },
  { key: 'grantedDays', title: '授予', num: true, filterType: 'num', text: (r) => `${moneyMax(r.grantedDays)} 天` },
  { key: 'usedDays', title: '已用', num: true, filterType: 'num', text: (r) => `${moneyMax(r.usedDays)} 天` },
  { key: 'remaining', title: '剩余', num: true, filterType: 'num', filterValue: (r) => r.remainingDays },
  { key: 'remark', title: '备注', filterType: 'text', tdClass: 'max-w-[220px] truncate text-ink-3', tip: (r) => r.remark, text: (r) => r.remark || '—' },
  { key: 'op', title: '操作', type: 'actions', acts: balanceActs },
]
const balancePage = shallowRef(1)
const balanceSize = shallowRef(20)

const balanceFilter = useServerTableFilter<AttendanceBalanceRow>({
  cols: () => balanceCols,
  total: () => ATT_BALANCES.length,
  topFilterKey: () => [query.year],
  immediate: false,
  loadPage: async (q) => {
    await loadAttendanceBalances({
      year: query.year,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    balanceFilter.seedLabels(
      'employeeName',
      ATT_BALANCES
        .filter((r) => r.employeeId)
        .map((r) => [r.employeeId, r.employeeName || r.employeeId] as const),
    )
    balanceFilter.seedLabels(
      'leaveType',
      ATT_BALANCES.map((r) => [String(r.leaveType), leaveTypeText(r)] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryAttendanceBalanceFacets({ year: query.year }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取假期余额失败，请重试', 'err')
  },
})

watch(() => balanceFilter.sort.value, () => {
  balancePage.value = 1
})

async function reload(): Promise<void> {
  await balanceFilter.reload()
}

/** 名册骨架行 (无账本 id) = 「分配」预填建账; 有账本行 = 编辑/删除照旧; 无余额维护点不出钮 */
function balanceActs(row: AttendanceBalanceRow): OaRowAct[] {
  if (!canBalance.value) return []
  return row.id
    ? [{ k: 'edit', t: '编辑', icon: 'pencil' }, { k: 'del', t: '删除', icon: 'trash', danger: true }]
    : [{ k: 'edit', t: '分配', icon: 'pencil' }]
}

function onBalanceAct(row: AttendanceBalanceRow, k: string): void {
  if (k === 'edit') openEdit(row)
  else if (k === 'del') delTarget.value = row
}

function balanceKeyOf(r: AttendanceBalanceRow): string {
  return r.id || `${r.employeeId}-${r.leaveType}-${r.statYear}`
}

// ──── 分配/编辑弹窗 ────
const modalOpen = ref(false)
const editRow = ref<AttendanceBalanceRow | null>(null)
function openCreate(): void {
  editRow.value = null
  modalOpen.value = true
}
function openEdit(row: AttendanceBalanceRow): void {
  editRow.value = row
  modalOpen.value = true
}

// ──── 手动调整 (发放/扣减/清零, 每笔进流水; 成功后按当前筛选重拉余额) ────
const adjustOpen = ref(false)

// 写完上抛给宿主页: 授予/调整都是留痕动作, 假期页按「流水页签露面过」联动重拉流水
// (余额表自身刷新不走这里 —— save/delete 由数据层写后自带重拉, adjust 由下方 onAdjusted 收口)。
const emit = defineEmits<{ saved: [] }>()
function onGranted(): void {
  emit('saved')
}
function onAdjusted(): void {
  void reload()
  emit('saved')
}

// ──── 删除确认 ────
const delTarget = ref<AttendanceBalanceRow | null>(null)
const delBusy = ref(false)
async function confirmDelete(): Promise<void> {
  const row = delTarget.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => deleteAttendanceBalance(row.id), '假期额度已删除')) {
    delTarget.value = null
  }
  delBusy.value = false
}

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    { id: 'att-bal-reload', label: '重新拉取', icon: RefreshCw, disabled: balanceFilter.loading.value, onClick: () => { void reload() } },
  ]
  if (canManage.value) {
    items.push({ id: 'att-bal-adjust', label: '手动调整', icon: SlidersHorizontal, onClick: () => { adjustOpen.value = true } })
  }
  if (canBalance.value) {
    items.push({ id: 'att-bal-create', label: '分配额度', icon: Plus, primary: true, onClick: openCreate })
  }
  return items
}))

onMounted(() => {
  if (!ATT_EMPLOYEES.length) void loadAttendanceEmployees().catch(() => {})
  if (!ATT_LEAVE_TYPES.length) void loadLeaveTypes().catch(() => {})
  void reload()
})
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:page="balancePage"
      v-model:page-size="balanceSize"
      v-model:col-filters="balanceFilter.colFilters.value"
      v-model:sort="balanceFilter.sort.value"
      header-filter
      :cols="balanceFilter.visibleCols.value"
      :rows="ATT_BALANCES"
      :row-key="balanceKeyOf"
      :conflict-cols="balanceFilter.conflictCols.value"
      :facet-loader="balanceFilter.facetLoader"
      :filter-epoch="balanceFilter.filterEpoch.value"
      empty-text="该筛选下暂无假期额度"
      @reset="resetTopFilters"
      @act="onBalanceAct"
    >
      <template #top-left>
        <OaSelect
          class="iw-s"
          size="md"
          :options="yearOpts"
          :model-value="query.year"
          @update:model-value="onYearChange"
        />
      </template>

      <template
        v-if="!hasTopbarActions"
        #top-right
      >
        <div class="flex flex-wrap items-center gap-2">
          <button
            class="btn sm"
            :disabled="balanceFilter.loading.value"
            @click="reload"
          >
            <RefreshCw class="mr-1 h-3.5 w-3.5" />重新拉取
          </button>
          <button
            v-if="canManage"
            class="btn sm blue"
            @click="adjustOpen = true"
          >
            <SlidersHorizontal class="mr-1 h-3.5 w-3.5" />手动调整
          </button>
          <button
            v-if="canBalance"
            class="btn primary sm"
            @click="openCreate"
          >
            <Plus class="mr-1 h-3.5 w-3.5" />分配额度
          </button>
        </div>
      </template>

      <template #cell-remaining="{ row }">
        <span
          class="badge"
          :class="remainingBadge(row.remainingDays)"
        >{{ moneyMax(row.remainingDays) }} 天</span>
        <span
          v-if="row.remainingDays < 0"
          class="ml-1.5 text-[11.5px] text-down"
        >超休</span>
      </template>
    </ListPane>

    <AttendanceBalanceModal
      v-model:open="modalOpen"
      :edit-row="editRow"
      @saved="onGranted"
    />

    <AttendanceBalanceAdjustModal
      v-model:open="adjustOpen"
      @saved="onAdjusted"
    />

    <ConfirmBox
      v-if="delTarget"
      title="删除假期额度"
      :consequence="`将删除「${delTarget.employeeName || delTarget.employeeId}」${delTarget.statYear} 年 ${leaveTypeText(delTarget)} 的授予额度，已用与剩余不受影响。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDelete"
    />
  </div>
</template>
