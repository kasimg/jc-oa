<script setup lang="ts">
// 考勤管理「排班」页签 (V148 刀4; V149 月视图) — 上半: 排班表 (人员×当月一天一列贯通整行,
// table-fixed 列宽均分不出横向滚动, 格窄 → 班次名牌内文字折行、格子随内容加高,
// ‹月› 切换 + 今日高亮 + 周末浅底, 点格弹设班/清班);
// 下半: 周期计划 (按组台账 + 新建/编辑 + 铺排二次确认(可调周数) + 删除)。
// 组闸: 只有排班班制组 (attendanceType=2) 可排; 铺排会覆盖同组未来 N 周已设班的日子 (二次确认明示)。
import { computed, onMounted, ref, shallowRef, watch } from 'vue'
import { ChevronLeft, ChevronRight, X } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import AttendanceScheduleCellModal from '@/components/AttendanceScheduleCellModal.vue'
import AttendanceSchedulePlanModal from '@/components/AttendanceSchedulePlanModal.vue'
import AttendanceScheduleImportModal from '@/components/AttendanceScheduleImportModal.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import OaSelect from '@/components/OaSelect.vue'
import {
  ATTENDANCE_GROUP_TYPES, findShift, isWeekend, loadShiftOptions,
  cycleDaysOf, cycleMonthOfDate, cycleRangeText, planSeqText, shiftMonth, weekdayCharOf,
} from '@/data/attendanceconfig'
import {
  ATT_SCHEDULE_LEAVES, ATT_SCHEDULE_PLANS, ATT_SCHEDULES,
  deleteAttendancePlan, loadAttendanceScheduleLeaves, loadAttendanceSchedulePlans,
  loadAttendanceSchedules, runAttendancePlan, shiftChipBadge,
  type AttendancePlanRow, type AttendanceSchedLeaveRow, type AttendanceSchedRow,
} from '@/data/attendanceSchedule'
import { ATT_GROUP_OPTIONS, fetchAttendanceGroupDetail, loadAttendanceGroupOptions, type AttendanceMemberRow } from '@/data/attendance'
import { ATT_LEAVE_TYPES, loadLeaveTypes, toggleBadge } from '@/data/leave'
import { attendanceRunWeeksOpts as runWeeksOpts } from '@/data/filters/attendance'
import { todayText } from '@/utils/format'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'

const today = todayText()

// ──── 月切换 + 组筛选 ────
const anchorMonth = ref(cycleMonthOfDate(today))
const monthDays = computed(() => cycleDaysOf(anchorMonth.value))
const rangeText = computed(() => cycleRangeText(anchorMonth.value))
const cycleToday = computed(() => cycleMonthOfDate(today))

const groupFilter = ref('')
const scheduledGroups = computed(() =>
  ATT_GROUP_OPTIONS.filter((g) => g.attendanceType === ATTENDANCE_GROUP_TYPES.scheduled))
// 组筛选挂 OaSelect (2026-11-05 统一刀): 原「请选择」disabled 空值 option 改走 placeholder
// (动态词面照抄, groupFilter 判据仍 !groupFilter; watch(groupFilter) 联动不动)
const groupFilterOpts = computed(() => scheduledGroups.value.map((g) => ({ v: g.id, t: `${g.name}（${g.memberCount} 人）` })))
const groupFilterPlaceholder = computed(() => scheduledGroups.value.length ? '请选择排班班制考勤组…' : '（暂无排班班制考勤组）')
const members = ref<AttendanceMemberRow[]>([])
const busy = ref(false)

// ──── 排班表 (人员×当月一天一列贯通整行, 列宽均分挤满容器不出横向滚动;
//       格子三级: 请假显假种名 > 排班显班次名 > 空显「休」; 文字折行, 格子随内容加高) ────
interface GridCell {
  date: string
  row: AttendanceSchedRow | null
  chip: string
  leave: AttendanceSchedLeaveRow | null
  leaveChip: string
}
interface GridRow { employeeId: string; employeeName: string; cells: GridCell[] }

/** 该员工该日的已批假单 (起止闭区间; 首条) */
function leaveAt(employeeId: string, date: string): AttendanceSchedLeaveRow | null {
  return ATT_SCHEDULE_LEAVES.find((r) => r.employeeId === employeeId
    && r.startDate <= date && r.endDate >= date) ?? null
}

/** 假种码 → 色档 (字典色自由词收设计令牌, 同班次 chip 口径) */
function leaveChipOf(code: number): string {
  return shiftChipBadge(ATT_LEAVE_TYPES.find((t) => t.code === code)?.color ?? '')
}

const schedMap = computed(() => {
  const m = new Map<string, AttendanceSchedRow>()
  for (const r of ATT_SCHEDULES) m.set(`${r.employeeId}|${r.workDate}`, r)
  return m
})
const grid = computed<GridRow[]>(() => members.value.map((m) => ({
  employeeId: m.employeeId,
  employeeName: m.employeeName,
  cells: monthDays.value.map((d) => {
    const row = schedMap.value.get(`${m.employeeId}|${d}`) ?? null
    const leave = leaveAt(m.employeeId, d)
    return {
      date: d,
      row,
      chip: row ? shiftChipBadge(findShift(row.shiftId)?.color ?? '') : '',
      leave,
      leaveChip: leave ? leaveChipOf(leave.leaveType) : '',
    }
  }),
})))

async function reloadSchedules(): Promise<void> {
  await readWithToast(
    () => loadAttendanceSchedules({
      from: monthDays.value[0],
      to: monthDays.value[monthDays.value.length - 1],
      groupId: groupFilter.value,
    }),
    '读取排班表失败，请重试',
  )
}

async function reloadMembers(): Promise<void> {
  if (!groupFilter.value) {
    members.value = []
    return
  }
  const ok = await readWithToast(async () => {
    members.value = (await fetchAttendanceGroupDetail(groupFilter.value)).members
  }, '读取考勤组成员失败，请重试')
  if (!ok) members.value = []
}

async function reloadPlans(): Promise<void> {
  await readWithToast(() => loadAttendanceSchedulePlans(groupFilter.value), '读取周期计划失败，请重试')
}

async function reloadLeaves(): Promise<void> {
  await readWithToast(
    () => loadAttendanceScheduleLeaves({
      from: monthDays.value[0] ?? today,
      to: monthDays.value[monthDays.value.length - 1] ?? today,
    }),
    '读取请假覆盖失败，请重试',
  )
}

function reloadAll(): void {
  void reloadSchedules()
  void reloadLeaves()
  void reloadMembers()
  void reloadPlans()
}

watch(anchorMonth, () => {
  void reloadSchedules()
  void reloadLeaves()
})
watch(groupFilter, () => reloadAll())

onMounted(async () => {
  busy.value = true
  // 组/班次候选换水 (数据源单源刀): 候选端点打开即拉, 排班格取色吃 SHIFT_OPTIONS 同一份
  await readWithToast(
    () => Promise.all([
      loadAttendanceGroupOptions(),
      loadShiftOptions(),
      loadLeaveTypes(),
    ]),
    '读取考勤组/班次失败，请重试',
  )
  busy.value = false
  if (!groupFilter.value) groupFilter.value = scheduledGroups.value[0]?.id ?? ''
  reloadAll()
})

// ──── 设班/清班弹窗 ────
const cellOpen = ref(false)
const cellCtx = ref<{ employeeId: string; employeeName: string; workDate: string; shiftId: string } | null>(null)
function openCell(employeeId: string, employeeName: string, date: string, shiftId: string): void {
  cellCtx.value = { employeeId, employeeName, workDate: date, shiftId }
  cellOpen.value = true
}

// ──── 周期计划: 新建/编辑/铺排/删除 ────
const planOpen = ref(false)
const editPlan = ref<AttendancePlanRow | null>(null)
function openCreatePlan(): void {
  editPlan.value = null
  planOpen.value = true
}
function openEditPlan(row: AttendancePlanRow): void {
  editPlan.value = row
  planOpen.value = true
}
/** 新建计划可用性 (页头签级钮禁用判据 = 原钮 disabled 口径: 无排班班制组即禁) */
const canCreatePlan = computed(() => scheduledGroups.value.length > 0)
/** 面板动作把手 (卡内钮行退役): 排班/导入钮住考勤页页头 #tab-actions */
const importOpen = ref(false)
const importGroupName = computed(() => scheduledGroups.value.find((g) => g.id === groupFilter.value)?.name ?? '')
function openImport(): void {
  importOpen.value = true
}
function onImported(): void {
  void reloadSchedules()
}
defineExpose({ openCreatePlan, canCreatePlan, openImport, canImport: canCreatePlan })

const runTarget = ref<AttendancePlanRow | null>(null)
const runWeeks = ref(2)
const runBusy = ref(false)
const { isDirty: runDirty } = useFormDirty(() => ({ weeks: runWeeks.value }), () => !!runTarget.value)
// 周数下拉换装 OaSelect (数字模型桥 String, 值语义不变; 选项在 data/filters)
function onRunWeeks(v: string): void {
  runWeeks.value = Number(v)
}
function openRun(row: AttendancePlanRow): void {
  runWeeks.value = 2
  runTarget.value = row
}
async function confirmRun(): Promise<void> {
  const row = runTarget.value
  if (!row || runBusy.value) return
  runBusy.value = true
  // 动态回执 (铺了几格) 照门户打卡先例: act 内弹 toast, 门面 okMsg 传空串刻意静默
  if (await submitWithToast(async () => {
    const cells = await runAttendancePlan(row.id, runWeeks.value)
    toast(`已铺排「${row.name}」，共写入 ${cells} 格排班`, 'ok')
  }, '')) {
    runTarget.value = null
    void reloadSchedules()
  }
  runBusy.value = false
}

const delTarget = ref<AttendancePlanRow | null>(null)
const delBusy = ref(false)
async function confirmDelete(): Promise<void> {
  const row = delTarget.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => deleteAttendancePlan(row.id), '周期计划已删除')) {
    delTarget.value = null
  }
  delBusy.value = false
}

// ──── 周期计划列表 (OaTable 统一壳, 列表控件统一刀2: 前端切片区内滚; 上半月历格表是人员×当月动态列
//      的日历矩阵非标准数据列表, 结构特殊换了必变行为, 留裸表 —— 计划档「留裸表点名」) ────

function planIdOf(r: AttendancePlanRow): string {
  return r.id
}

const planSearch = shallowRef('')
const planCols: OaCol<AttendancePlanRow>[] = [
  { key: 'name', title: '计划名', strong: true, filterType: 'text' },
  { key: 'groupName', title: '考勤组', filterType: 'enum' },
  { key: 'startDate', title: '生效周一', filterType: 'date' },
  { key: 'seq', title: '周序列（周一~周日）', filterType: 'text', filterValue: (r) => planSeqText(r.shiftSeq), text: (r) => planSeqText(r.shiftSeq) },
  { key: 'enabled', title: '状态', type: 'badge', filterType: 'enum', filterValue: (r) => (r.enabled ? '启用' : '停用'), text: (r) => (r.enabled ? '启用' : '停用'), tone: (r) => toggleBadge(r.enabled) },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'run', t: '铺排', icon: 'wrench' },
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]
const planPage = shallowRef(1)
const planSize = shallowRef(20)
const planBaseRows = computed(() => {
  const kw = planSearch.value.trim().toLowerCase()
  if (!kw) return ATT_SCHEDULE_PLANS
  return ATT_SCHEDULE_PLANS.filter((r) =>
    r.name.toLowerCase().includes(kw) || r.groupName.toLowerCase().includes(kw))
})
const planFilter = useTableHeaderFilter<AttendancePlanRow>(
  () => planBaseRows.value,
  () => planCols,
  { topFilterKey: () => [groupFilter.value, planSearch.value.trim()] },
)

const planEmptyText = computed(() => (groupFilter.value
  ? '该组还没有周期计划；点右上「新建计划」建一个，省去一格一格手点'
  : '选择考勤组后查看它的周期计划'))

function onPlanAct(row: AttendancePlanRow, key: string): void {
  if (key === 'run') openRun(row)
  else if (key === 'edit') openEditPlan(row)
  else if (key === 'del') delTarget.value = row
}
</script>

<template>
  <div class="flex min-h-0 flex-col gap-4">
    <!-- 上半: 排班表 -->
    <section class="card flex flex-wrap items-center gap-2 p-3">
      <button
        class="btn sm"
        aria-label="上一月"
        @click="anchorMonth = shiftMonth(anchorMonth, -1)"
      >
        <ChevronLeft class="h-3.5 w-3.5" />
      </button>
      <button
        class="btn sm"
        @click="anchorMonth = cycleToday"
      >
        本月
      </button>
      <button
        class="btn sm"
        aria-label="下一月"
        @click="anchorMonth = shiftMonth(anchorMonth, 1)"
      >
        <ChevronRight class="h-3.5 w-3.5" />
      </button>
      <span class="text-[13px] font-bold text-ink">{{ anchorMonth }}</span>
      <span class="text-[12px] text-ink-3">{{ rangeText }}</span>
      <OaSelect
        v-model="groupFilter"
        class="ml-2 iw-l"
        size="md"
        :placeholder="groupFilterPlaceholder"
        :options="groupFilterOpts"
        aria-label="按考勤组筛选"
      />
    </section>

    <section class="card p-4">
      <p
        v-if="!scheduledGroups.length"
        class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
      >
        还没有排班班制考勤组
      </p>
      <p
        v-else-if="!groupFilter"
        class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
      >
        尚未选择排班班制考勤组
      </p>
      <p
        v-else-if="!members.length"
        class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
      >
        该组还没有成员
      </p>
      <div v-else>
        <table class="w-full table-fixed text-[11px]">
          <thead>
            <tr class="border-b border-line text-center text-ink-3">
              <th class="w-[76px] py-1.5 pr-1 text-left font-semibold">
                员工
              </th>
              <th
                v-for="d in monthDays"
                :key="d"
                class="min-w-0 px-px py-1.5 font-semibold"
                :class="[
                  d === today ? 'bg-ink/[0.06] text-ink' : '',
                  d !== today && isWeekend(d) ? 'bg-ink/[0.03]' : '',
                ]"
              >
                <div class="text-[11.5px]">
                  {{ Number(d.slice(8)) }}
                </div>
                <div class="text-[10.5px] font-normal text-ink-3">
                  {{ weekdayCharOf(d) }}
                </div>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="g in grid"
              :key="g.employeeId"
              class="border-b border-line/60 last:border-0"
            >
              <td class="py-1.5 pr-1 text-left align-top text-[12px] font-semibold text-ink">
                {{ g.employeeName }}
              </td>
              <td
                v-for="c in g.cells"
                :key="c.date"
                class="min-w-0 px-px py-1 align-top"
                :class="[
                  c.date === today ? 'bg-ink/[0.06]' : '',
                  c.date !== today && isWeekend(c.date) ? 'bg-ink/[0.03]' : '',
                ]"
              >
                <button
                  class="w-full rounded-[6px] border border-line/70 px-px py-1 text-center transition-colors hover:border-ink/40"
                  :class="c.date === today ? 'border-ink/40' : ''"
                  :title="c.leave
                    ? `${c.leave.leaveTypeText}（已批请假）`
                    : c.row ? `${c.row.shiftName} ${c.row.shiftSpan}` : `未排班 · 点击设班`"
                  @click="openCell(g.employeeId, g.employeeName, c.date, c.row?.shiftId ?? '')"
                >
                  <span
                    v-if="c.leave"
                    class="badge block max-w-full whitespace-normal! break-words px-px py-px text-[10.5px] leading-tight"
                    :class="c.leaveChip"
                  >{{ c.leave.leaveTypeText }}</span>
                  <span
                    v-else-if="c.row"
                    class="badge block max-w-full whitespace-normal! break-words px-px py-px text-[10.5px] leading-tight"
                    :class="c.chip"
                  >{{ c.row.shiftName }}</span>
                  <span
                    v-else
                    class="text-ink-3"
                  >—</span>
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <!-- 下半: 周期计划 (标题留卡上方; 新建钮上提页头 #tab-actions) -->
    <h2 class="text-[13.5px] font-semibold text-ink">
      周期计划
    </h2>
    <ListPane
      v-model:search="planSearch"
      v-model:page="planPage"
      v-model:page-size="planSize"
      v-model:col-filters="planFilter.colFilters.value"
      v-model:sort="planFilter.sort.value"
      header-filter
      :cols="planCols"
      :rows="planFilter.filteredRows.value"
      :row-key="planIdOf"
      :conflict-cols="planFilter.conflictCols.value"
      :facet-loader="planFilter.facetLoader"
      :filter-epoch="planFilter.filterEpoch.value"
      :empty-text="planEmptyText"
      @act="onPlanAct"
    />

    <AttendanceScheduleCellModal
      v-model:open="cellOpen"
      :employee-id="cellCtx?.employeeId ?? ''"
      :employee-name="cellCtx?.employeeName ?? ''"
      :work-date="cellCtx?.workDate ?? ''"
      :shift-id="cellCtx?.shiftId ?? ''"
    />
    <AttendanceSchedulePlanModal
      v-model:open="planOpen"
      :edit-row="editPlan"
      :default-group-id="groupFilter"
    />
    <AttendanceScheduleImportModal
      v-model:open="importOpen"
      :group-id="groupFilter"
      :group-name="importGroupName"
      :month="anchorMonth"
      :range-text="rangeText"
      @saved="onImported"
    />

    <Drawer
      v-if="runTarget"
      :open="true"
      size="sm"
      module="hr"
      title="铺排周期计划"
      :dirty="runDirty"
      :busy="runBusy"
      @close="runTarget = null"
    >
      <OaModalCard>
        <div class="space-y-3.5">
          <p class="text-[13px] leading-[1.8] text-ink-2">
            将按计划「{{ runTarget.name }}」的周序列，从 {{ runTarget.startDate }} 起覆盖写入「{{ runTarget.groupName }}」未来 {{ runWeeks }} 周的排班；已设班的日子会被覆盖。
          </p>
          <OaFormField
            label="铺排周数"
            for-id="run-weeks"
          >
            <OaSelect
              id="run-weeks"
              class="w-full"
              size="md"
              :options="runWeeksOpts"
              :model-value="String(runWeeks)"
              @update:model-value="onRunWeeks"
            />
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="runTarget = null"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="runBusy"
            @click="confirmRun"
          >
            开始铺排
          </button>
        </div>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="delTarget"
      title="删除周期计划"
      :consequence="`将删除计划「${delTarget.name}」。删除不可撤销。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDelete"
    />
  </div>
</template>
