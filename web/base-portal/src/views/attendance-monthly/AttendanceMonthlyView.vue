<script setup lang="ts">
// 基地门户「出勤时间月报」（06 号工单 / ADR 0031）：
// - 「执行人 × 当月天数」公共网格 + 通用月份选择器
// - 独立于审批状态的 6 色出勤底色（正常/迟到早退/缺卡/请假调休/旷工/放休，单元格无状态胶囊）
// - 点击单元格弹「修改出勤情况」Preset 1 居中弹窗（必填改判原因留痕，绝不反写任务工时与产量/绩效）
// - 顶栏提供月度封账/反封账操作（按权限显隐）
import { computed, onMounted, ref, watch } from 'vue'
import { CalendarDays, ChevronLeft, ChevronRight, Lock, Unlock } from 'lucide-vue-next'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import type { GridColumn } from '../../components/gridModel'
import {
  activeBaseId,
  loadPortalRoster,
  portalContext,
  portalRoster,
} from '../../context'
import { currentMonthKey, shiftMonthKey } from '../scheduling/schedulingModel'
import {
  fetchPortalAttendanceMonthly,
  saveAttendanceMonthlyOverride,
  sealAttendanceMonthly,
  unsealAttendanceMonthly,
} from './attendanceMonthlyApi'
import {
  ATTENDANCE_STATUS_OPTIONS,
  applyMonthlyOverride,
  buildMonthlyAttendanceColumns,
  buildMonthlyAttendanceRows,
  canEditAttendanceMonthly,
  canSealAttendanceMonthly,
  validateOverridePayload,
  validateUnsealReason,
  type MonthlyAttStatus,
  type MonthlyAttendanceCell,
  type MonthlyAttendanceGridRow,
  type MonthlyAttendanceMember,
} from './attendanceMonthlyModel'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { toast } from '@/stores/toast'

const monthKey = ref(currentMonthKey())
const searchKw = ref('')
const deptFilter = ref('')
const onlyAbnormal = ref(false)
const cells = ref<MonthlyAttendanceCell[]>([])
const sealed = ref(false)
const loading = ref(false)
const loadError = ref('')

const editModalOpen = ref(false)
const editTarget = ref<{
  userId: string
  empName: string
  date: string
  attStatus: MonthlyAttStatus
  approvedHours: number
  overrideReason: string
} | null>(null)
const editBusy = ref(false)
const editError = ref('')

const unsealModalOpen = ref(false)
const unsealReason = ref('')
const sealBusy = ref(false)
const unsealError = ref('')

const editDirty = useFormDirty(() => editTarget.value, editModalOpen)
const unsealDirty = useFormDirty(unsealReason, unsealModalOpen)
useResetOnOpen(editModalOpen, () => {
  editError.value = ''
})
useResetOnOpen(unsealModalOpen, () => {
  unsealReason.value = ''
  unsealError.value = ''
})

const portalRole = computed(() => portalContext.value?.portalRole ?? 'employee')
const canEdit = computed(() => canEditAttendanceMonthly(portalRole.value))
const canSeal = computed(() => canSealAttendanceMonthly(portalRole.value))

const members = computed<MonthlyAttendanceMember[]>(() =>
  portalRoster.map((r) => ({
    userId: r.empId,
    empName: r.empName,
    empNo: r.empNo,
    deptName: r.deptName || '未分配部门',
  })),
)

const deptOptions = computed(() => {
  const set = new Set<string>()
  for (const m of members.value) {
    if (m.deptName) set.add(m.deptName)
  }
  return Array.from(set)
})

const allRows = computed<MonthlyAttendanceGridRow[]>(() =>
  buildMonthlyAttendanceRows(members.value, monthKey.value, cells.value),
)

const rows = computed<MonthlyAttendanceGridRow[]>(() => {
  const kw = searchKw.value.trim().toLowerCase()
  return allRows.value.filter((row) => {
    if (deptFilter.value && row.deptName !== deptFilter.value) return false
    if (onlyAbnormal.value && row.abnormalDays === 0) return false
    if (!kw) return true
    return (
      row.empName.toLowerCase().includes(kw)
      || row.empNo.toLowerCase().includes(kw)
      || row.deptName.toLowerCase().includes(kw)
    )
  })
})

const columns = computed<GridColumn<MonthlyAttendanceGridRow>[]>(() =>
  buildMonthlyAttendanceColumns(monthKey.value),
)

const activeFilterCount = computed(() => {
  let c = 0
  if (searchKw.value.trim()) c += 1
  if (deptFilter.value) c += 1
  if (onlyAbnormal.value) c += 1
  return c
})

function clearFilters(): void {
  searchKw.value = ''
  deptFilter.value = ''
  onlyAbnormal.value = false
}

const summary = computed(() => {
  let normalDays = 0
  let abnormalDays = 0
  let approvedHours = 0
  for (const row of rows.value) {
    normalDays += row.normalDays
    abnormalDays += row.abnormalDays
    approvedHours += row.approvedHours
  }
  return {
    memberCount: rows.value.length,
    normalDays,
    abnormalDays,
    approvedHours,
  }
})

async function loadData(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) {
    cells.value = []
    sealed.value = false
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    if (portalRoster.length === 0) {
      await loadPortalRoster(baseId)
    }
    const data = await fetchPortalAttendanceMonthly(baseId, monthKey.value)
    cells.value = data.cells
    sealed.value = data.sealed
  } catch (err) {
    loadError.value = err instanceof Error ? err.message : '加载出勤时间月报失败'
  } finally {
    loading.value = false
  }
}

watch([activeBaseId, monthKey], () => {
  void loadData()
})

onMounted(() => {
  void loadData()
})

function stepMonth(delta: number): void {
  monthKey.value = shiftMonthKey(monthKey.value, delta)
}

function onCellClick(payload: {
  row: MonthlyAttendanceGridRow
  column: GridColumn<MonthlyAttendanceGridRow>
}): void {
  if (!payload.column.key.startsWith('d-')) return
  const date = payload.column.key.slice(2)
  if (!canEdit.value) {
    toast('仅基地负责人或人事可改判出勤月报', 'warn')
    return
  }
  if (sealed.value) {
    toast('该月份已封账锁定，如需改判请先反封账', 'warn')
    return
  }
  const existing = payload.row.cells[date]
  editError.value = ''
  editTarget.value = {
    userId: payload.row.userId,
    empName: payload.row.empName,
    date,
    attStatus: existing?.attStatus ?? 'normal',
    approvedHours: existing?.approvedHours ?? 8,
    overrideReason: existing?.overrideReason ?? '',
  }
  editModalOpen.value = true
}

async function submitOverride(): Promise<void> {
  if (!editTarget.value || !canEdit.value || editBusy.value) return
  const err = validateOverridePayload(editTarget.value)
  if (err) {
    editError.value = err
    return
  }
  const baseId = activeBaseId.value
  if (!baseId) return
  const target = editTarget.value
  editBusy.value = true
  editError.value = ''
  try {
    await saveAttendanceMonthlyOverride({
      baseId,
      ym: monthKey.value,
      userId: target.userId,
      date: target.date,
      attStatus: target.attStatus,
      approvedHours: Number(target.approvedHours),
      overrideReason: target.overrideReason.trim(),
    })
    cells.value = applyMonthlyOverride(cells.value, {
      userId: target.userId,
      date: target.date,
      attStatus: target.attStatus,
      approvedHours: Number(target.approvedHours),
      overrideReason: target.overrideReason.trim(),
      operatorName: '当前管理员',
      sealed: sealed.value,
    })
    editModalOpen.value = false
    toast(`已保存 ${target.empName}（${target.date}）出勤改判并写入留痕`)
  } catch (saveErr) {
    toast(saveErr instanceof Error ? saveErr.message : '保存出勤改判失败', 'err')
  } finally {
    editBusy.value = false
  }
}

async function handleSeal(): Promise<void> {
  if (!canSeal.value || sealBusy.value || sealed.value) return
  const baseId = activeBaseId.value
  if (!baseId) return
  sealBusy.value = true
  try {
    await sealAttendanceMonthly({ baseId, ym: monthKey.value })
    sealed.value = true
    toast(`已完成 ${monthKey.value} 考勤月度封账`)
  } catch (err) {
    toast(err instanceof Error ? err.message : '月度封账失败', 'err')
  } finally {
    sealBusy.value = false
  }
}

function openUnsealModal(): void {
  if (!canSeal.value || !sealed.value) return
  unsealModalOpen.value = true
}

async function submitUnseal(): Promise<void> {
  if (!canSeal.value || sealBusy.value) return
  const err = validateUnsealReason(unsealReason.value)
  if (err) {
    unsealError.value = err
    return
  }
  const baseId = activeBaseId.value
  if (!baseId) return
  sealBusy.value = true
  unsealError.value = ''
  try {
    await unsealAttendanceMonthly({
      baseId,
      ym: monthKey.value,
      reason: unsealReason.value.trim(),
    })
    sealed.value = false
    unsealModalOpen.value = false
    toast(`已反封账 ${monthKey.value}，可继续改判`)
  } catch (saveErr) {
    toast(saveErr instanceof Error ? saveErr.message : '反封账失败', 'err')
  } finally {
    sealBusy.value = false
  }
}
</script>

<template>
  <div class="flex h-full min-h-0 flex-1 overflow-hidden bg-panel">
    <BasePortalFilterRail
      title="月报筛选"
      :active-count="activeFilterCount"
      @clear="clearFilters"
    >
      <div class="space-y-4 p-3">
        <div>
          <label class="mb-1.5 block text-[11.5px] font-medium text-ink-2">搜索执行人</label>
          <input
            v-model="searchKw"
            type="text"
            placeholder="姓名 / 工号 / 部门"
            class="h-9 w-full rounded-md border border-line bg-bg px-2.5 text-[12.5px] text-ink outline-none focus:border-accent"
          >
        </div>

        <div>
          <label class="mb-1.5 block text-[11.5px] font-medium text-ink-2">所属部门</label>
          <OaSelect
            :model-value="deptFilter"
            size="md"
            :options="[{ v: '', t: '全部部门' }, ...(deptOptions).map(dept => ({ v: dept, t: dept }))]"
            placeholder="全部部门"
            @update:model-value="(v) => { deptFilter = v as never }"
          />
        </div>

        <label class="flex cursor-pointer items-center gap-2 text-[12px] text-ink-2">
          <input
            v-model="onlyAbnormal"
            type="checkbox"
            class="accent-accent"
          >
          仅看存在异常出勤人员
        </label>

        <div class="rounded-lg border border-line bg-panel-2/60 p-2.5">
          <div class="mb-1.5 text-[11px] font-semibold text-ink-2">
            6 色出勤底色（无胶囊）
          </div>
          <div class="grid grid-cols-1 gap-1.5 text-[11.5px]">
            <div
              v-for="item in ATTENDANCE_STATUS_OPTIONS"
              :key="item.code"
              class="flex items-center gap-1.5 text-ink-2"
            >
              <span
                class="inline-block h-3 w-3 rounded-sm border border-line"
                :class="{
                  'bg-up-soft': item.tone === 'ok',
                  'bg-warn-soft': item.tone === 'warn',
                  'bg-info-soft': item.tone === 'info',
                  'bg-down-soft': item.tone === 'danger',
                  'bg-panel-2': item.tone === 'muted',
                }"
              />
              <span>{{ item.label }}</span>
            </div>
          </div>
        </div>
      </div>
    </BasePortalFilterRail>

    <section class="flex min-w-0 flex-1 flex-col overflow-hidden">
      <header class="flex shrink-0 flex-wrap items-center justify-between gap-3 border-b border-line bg-bg px-4 py-3">
        <div class="min-w-0">
          <div class="flex items-center gap-2">
            <h1 class="text-[15px] font-semibold text-ink">
              出勤时间月报
            </h1>
            <span
              class="inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-medium"
              :class="sealed ? 'bg-warn-soft text-warn' : 'bg-up-soft text-up'"
            >
              <Lock
                v-if="sealed"
                class="h-3 w-3"
              />
              {{ sealed ? '已封账锁定' : '未封账' }}
            </span>
          </div>
          <p class="mt-0.5 text-[12px] text-ink-3">
            独立考勤出勤底色（与审批状态解耦）· 点击任意单元格可改判出勤情况并留痕（绝不反写任务工时与产量/绩效）
          </p>
        </div>

        <div class="flex items-center gap-2">
          <div class="inline-flex items-center rounded-md border border-line bg-bg">
            <button
              type="button"
              class="flex h-8 w-8 items-center justify-center text-ink-2 hover:bg-panel-2"
              title="上个月"
              @click="stepMonth(-1)"
            >
              <ChevronLeft class="h-4 w-4" />
            </button>
            <label class="inline-flex items-center gap-1.5 border-x border-line px-2.5 text-[12.5px] font-medium text-ink">
              <CalendarDays class="h-3.5 w-3.5 text-accent" />
              <OaDateField
                v-model="monthKey"
                kind="month"
                class="h-9 w-full"
                aria-label="选择月报月份"
              />
            </label>
            <button
              type="button"
              class="flex h-8 w-8 items-center justify-center text-ink-2 hover:bg-panel-2"
              title="下个月"
              @click="stepMonth(1)"
            >
              <ChevronRight class="h-4 w-4" />
            </button>
          </div>

          <button
            v-if="canSeal && !sealed"
            type="button"
            :disabled="sealBusy || loading"
            class="inline-flex h-8 items-center gap-1.5 rounded-md bg-accent px-3 text-[12.5px] font-medium text-white hover:opacity-90 disabled:opacity-50"
            @click="handleSeal"
          >
            <Lock class="h-3.5 w-3.5" />
            {{ sealBusy ? '封账中…' : '月度封账' }}
          </button>

          <button
            v-if="canSeal && sealed"
            type="button"
            :disabled="sealBusy || loading"
            class="inline-flex h-8 items-center gap-1.5 rounded-md border border-warn/40 bg-warn-soft px-3 text-[12.5px] font-medium text-warn hover:opacity-90 disabled:opacity-50"
            @click="openUnsealModal"
          >
            <Unlock class="h-3.5 w-3.5" />
            反封账
          </button>
        </div>
      </header>

      <div class="flex shrink-0 items-center justify-between border-b border-line bg-panel-2/40 px-4 py-1.5 text-[12px] text-ink-2">
        <div class="flex items-center gap-4">
          <span>在册人员：<strong class="font-mono text-ink">{{ summary.memberCount }}</strong> 人</span>
          <span>正常人天：<strong class="font-mono text-up">{{ summary.normalDays }}</strong></span>
          <span>异常人天：<strong class="font-mono text-down">{{ summary.abnormalDays }}</strong></span>
          <span>核定总工时：<strong class="font-mono text-accent">{{ summary.approvedHours }}</strong> h</span>
        </div>
      </div>

      <div class="min-h-0 flex-1 overflow-auto p-3">
        <div
          v-if="loadError"
          class="mb-3 rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
        >
          {{ loadError }}
        </div>

        <BasePortalGrid
          :columns="columns"
          :rows="rows"
          :row-key="(row) => row.userId"
          :show-footer="true"
          :loading="loading"
          empty-text="当前筛选条件下暂无月报出勤数据"
          @cell-click="onCellClick"
        />
      </div>
    </section>

    <!-- 修改出勤情况弹窗 -->
    <Drawer
      v-if="editModalOpen && editTarget"
      :open="editModalOpen"
      title="修改出勤情况"
      size="sm"
      :dirty="editDirty.isDirty"
      :busy="editBusy"
      @close="editModalOpen = false"
    >
      <template #subtitle>
        {{ editTarget.empName }}（{{ editTarget.date }}） · 改判后实时更新月报底色、核定工时与底部合计行
      </template>

      <OaModalCard tone="section">
        <div class="rounded-lg border border-accent/25 bg-accent-soft px-3 py-2 text-[12px] text-accent">
          仅修改出勤状态与月报核定工时（用于考勤扣款与出勤统计），<strong>绝不反写</strong>分任务出勤时长、产量审批记录或项目绩效金额。
        </div>

        <div class="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
          <OaFormField label="考勤出勤状态">
            <OaSelect
              :model-value="editTarget.attStatus"
              size="md"
              :options="ATTENDANCE_STATUS_OPTIONS.map(opt => ({ v: opt.code, t: opt.label }))"
              placeholder="请选择状态"
              @update:model-value="(v) => { if (editTarget) editTarget.attStatus = v as never }"
            />
          </OaFormField>
          <OaFormField label="核定出勤工时（小时）">
            <input
              v-model.number="editTarget.approvedHours"
              type="number"
              step="0.5"
              min="0"
              max="24"
              class="h-9 w-full rounded-md border border-line bg-bg px-2.5 font-mono text-[13px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>
        </div>

        <div class="mt-3">
          <OaFormField
            label="修改 / 改判原因"
            required
            :error="editError"
          >
            <input
              v-model="editTarget.overrideReason"
              type="text"
              placeholder="例如：核对门禁记录正常出勤，人工补录改判"
              class="h-9 w-full rounded-md border border-line bg-bg px-2.5 text-[13px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>
        </div>
      </OaModalCard>

      <template #footer-hint>
        <span class="text-[11.5px] text-ink-3">未封账月份可直接改判，封账后自动锁定</span>
      </template>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-md border border-line bg-bg px-3 text-[12.5px] text-ink-2 hover:bg-panel-2"
            :disabled="editBusy"
            @click="editModalOpen = false"
          >
            取消
          </button>
          <button
            type="button"
            :disabled="editBusy"
            class="h-8 rounded-md bg-accent px-3 text-[12.5px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
            @click="submitOverride"
          >
            {{ editBusy ? '保存中…' : '保存出勤修改' }}
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 反封账弹窗 -->
    <Drawer
      v-if="unsealModalOpen"
      :open="unsealModalOpen"
      title="月度考勤反封账"
      size="sm"
      :dirty="unsealDirty.isDirty"
      :busy="sealBusy"
      @close="unsealModalOpen = false"
    >
      <template #subtitle>
        反封账 · {{ monthKey }} · 解除封账后可继续修改排班与出勤月报，请填写原因留痕
      </template>

      <OaFormField
        label="反封账原因"
        required
        :error="unsealError"
        for-id="bp-unseal-reason"
      >
        <input
          id="bp-unseal-reason"
          v-model="unsealReason"
          type="text"
          placeholder="请填写反封账原因"
          class="h-9 w-full rounded-md border border-line bg-bg px-2.5 text-[13px] text-ink outline-none focus:border-accent"
        >
      </OaFormField>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-md border border-line bg-bg px-3 text-[12.5px] text-ink-2 hover:bg-panel-2"
            :disabled="sealBusy"
            @click="unsealModalOpen = false"
          >
            取消
          </button>
          <button
            type="button"
            :disabled="sealBusy"
            class="h-8 rounded-md bg-warn px-3 text-[12.5px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
            @click="submitUnseal"
          >
            {{ sealBusy ? '处理中…' : '确认反封账' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
