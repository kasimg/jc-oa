<script setup lang="ts">
// 基地门户「排班管理」（06 号工单 / ADR 0031）：
// - 收口原 4 页重排班流程为「执行人 × 当月天数」单一公共网格（BasePortalGrid）
// - 前端完全隐去考勤组配置入口，按「整基地 × 自然月」一键铺排与单格调班
// - 权责硬拦截：仅基地负责人 / 总部兼管可操作铺排与调班
import { computed, onMounted, ref, watch } from 'vue'
import { CalendarDays, ChevronLeft, ChevronRight, Lock, Sparkles } from 'lucide-vue-next'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import type { GridColumn } from '../../components/gridModel'
import {
  activeBaseId,
  loadPortalRoster,
  portalContext,
  portalRoster,
} from '../../context'
import {
  fetchPortalSchedules,
  saveBatchScheduleTemplate,
  saveScheduleCell,
} from './schedulingApi'
import {
  SHIFT_DEFS,
  SHIFT_OPTIONS,
  WEEK_TEMPLATES,
  applyScheduleCellChange,
  applyWeeklyTemplateForMonth,
  buildSchedulingColumns,
  buildSchedulingRows,
  canEditSchedule,
  computeScheduleMonthSummary,
  currentMonthKey,
  shiftMonthKey,
  type ScheduleEntry,
  type ScheduleGridRow,
  type ScheduleMember,
  type ShiftCode,
  type WeekTemplateKey,
} from './schedulingModel'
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
const entries = ref<ScheduleEntry[]>([])
const sealed = ref(false)
const loading = ref(false)
const loadError = ref('')

const batchModalOpen = ref(false)
const batchTemplate = ref<WeekTemplateKey>('std')
const batchBusy = ref(false)

const cellModalOpen = ref(false)
const cellTarget = ref<{ userId: string; empName: string; date: string; shiftCode: ShiftCode } | null>(null)
const cellBusy = ref(false)

const batchDirty = useFormDirty(() => batchTemplate.value, batchModalOpen)
const cellDirty = useFormDirty(() => cellTarget.value, cellModalOpen)
useResetOnOpen(batchModalOpen, () => {
  batchTemplate.value = 'std'
})

const portalRole = computed(() => portalContext.value?.portalRole ?? 'employee')
const canEdit = computed(() => canEditSchedule(portalRole.value) && !sealed.value)

const members = computed<ScheduleMember[]>(() =>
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

const filteredMembers = computed(() => {
  const kw = searchKw.value.trim().toLowerCase()
  return members.value.filter((m) => {
    if (deptFilter.value && m.deptName !== deptFilter.value) return false
    if (!kw) return true
    return (
      m.empName.toLowerCase().includes(kw)
      || m.empNo.toLowerCase().includes(kw)
      || m.deptName.toLowerCase().includes(kw)
    )
  })
})

const activeFilterCount = computed(() => {
  let c = 0
  if (searchKw.value.trim()) c += 1
  if (deptFilter.value) c += 1
  return c
})

function clearFilters(): void {
  searchKw.value = ''
  deptFilter.value = ''
}

const columns = computed<GridColumn<ScheduleGridRow>[]>(() => buildSchedulingColumns(monthKey.value))
const rows = computed<ScheduleGridRow[]>(() =>
  buildSchedulingRows(filteredMembers.value, monthKey.value, entries.value),
)
const summary = computed(() => computeScheduleMonthSummary(rows.value))

async function loadData(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) {
    entries.value = []
    sealed.value = false
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    if (portalRoster.length === 0) {
      await loadPortalRoster(baseId)
    }
    const data = await fetchPortalSchedules(baseId, monthKey.value)
    entries.value = data.entries
    sealed.value = data.sealed
  } catch (err) {
    loadError.value = err instanceof Error ? err.message : '加载排班数据失败'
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

function openBatchModal(): void {
  if (!canEdit.value) return
  batchModalOpen.value = true
}

async function submitBatchTemplate(): Promise<void> {
  if (!canEdit.value || batchBusy.value) return
  const baseId = activeBaseId.value
  if (!baseId) return
  batchBusy.value = true
  try {
    const targetIds = filteredMembers.value.map((m) => m.userId)
    await saveBatchScheduleTemplate({
      baseId,
      ym: monthKey.value,
      templateKey: batchTemplate.value,
      userIds: targetIds,
    })
    entries.value = applyWeeklyTemplateForMonth(
      filteredMembers.value,
      monthKey.value,
      batchTemplate.value,
    )
    batchModalOpen.value = false
    const tplLabel = WEEK_TEMPLATES.find((t) => t.key === batchTemplate.value)?.label ?? ''
    toast(`已按「${tplLabel}」一键铺排 ${monthKey.value} 排班`)
  } catch (err) {
    toast(err instanceof Error ? err.message : '一键铺排失败', 'err')
  } finally {
    batchBusy.value = false
  }
}

function onCellClick(payload: { row: ScheduleGridRow; column: GridColumn<ScheduleGridRow> }): void {
  if (!payload.column.key.startsWith('d-')) return
  const date = payload.column.key.slice(2)
  if (!canEditSchedule(portalRole.value)) {
    toast('仅基地负责人或人事可调整排班', 'warn')
    return
  }
  if (sealed.value) {
    toast('该月份已封账，请先反封账后再调班', 'warn')
    return
  }
  const shiftCode = payload.row.cells[date] ?? 'rest'
  cellTarget.value = {
    userId: payload.row.userId,
    empName: payload.row.empName,
    date,
    shiftCode,
  }
  cellModalOpen.value = true
}

async function submitCellChange(): Promise<void> {
  if (!cellTarget.value || !canEdit.value || cellBusy.value) return
  const baseId = activeBaseId.value
  if (!baseId) return
  const target = cellTarget.value
  cellBusy.value = true
  try {
    await saveScheduleCell({
      baseId,
      ym: monthKey.value,
      userId: target.userId,
      date: target.date,
      shiftCode: target.shiftCode,
    })
    entries.value = applyScheduleCellChange(entries.value, {
      userId: target.userId,
      date: target.date,
      shiftCode: target.shiftCode,
      sealed: sealed.value,
    })
    cellModalOpen.value = false
    toast(`已将 ${target.empName}（${target.date}）调整为「${SHIFT_DEFS[target.shiftCode].label}」`)
  } catch (err) {
    toast(err instanceof Error ? err.message : '保存单日调班失败', 'err')
  } finally {
    cellBusy.value = false
  }
}
</script>

<template>
  <div class="flex h-full min-h-0 flex-1 overflow-hidden bg-panel">
    <BasePortalFilterRail
      title="排班筛选"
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

        <div class="rounded-lg border border-line bg-panel-2/60 p-2.5">
          <div class="mb-1.5 text-[11px] font-semibold text-ink-2">
            班次底色说明
          </div>
          <div class="grid grid-cols-2 gap-1.5 text-[11.5px]">
            <div
              v-for="item in SHIFT_OPTIONS"
              :key="item.code"
              class="flex items-center gap-1.5 text-ink-2"
            >
              <span
                class="inline-block h-3 w-3 rounded-sm border border-line"
                :class="{
                  'bg-up-soft': item.tone === 'ok',
                  'bg-accent-soft': item.tone === 'accent',
                  'bg-info-soft': item.tone === 'info',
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
              排班管理
            </h1>
            <span
              v-if="sealed"
              class="inline-flex items-center gap-1 rounded-full bg-warn-soft px-2 py-0.5 text-[11px] font-medium text-warn"
            >
              <Lock class="h-3 w-3" />
              当月已封账（只读）
            </span>
          </div>
          <p class="mt-0.5 text-[12px] text-ink-3">
            按「整基地 × 自然月」统一排班：点击顶栏「一键铺排本月」按周模板铺排，点击任意单格直接调班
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
                aria-label="选择排班月份"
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
            v-if="canEditSchedule(portalRole)"
            type="button"
            :disabled="sealed || loading"
            class="inline-flex h-8 items-center gap-1.5 rounded-md bg-accent px-3 text-[12.5px] font-medium text-white transition-colors hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-50"
            @click="openBatchModal"
          >
            <Sparkles class="h-3.5 w-3.5" />
            一键铺排本月
          </button>
        </div>
      </header>

      <div class="flex shrink-0 items-center justify-between border-b border-line bg-panel-2/40 px-4 py-1.5 text-[12px] text-ink-2">
        <div class="flex items-center gap-4">
          <span>在册执行人：<strong class="font-mono text-ink">{{ summary.memberCount }}</strong> 人</span>
          <span>排班总人天：<strong class="font-mono text-ink">{{ summary.totalWorkDays }}</strong> 天</span>
          <span>排班总工时：<strong class="font-mono text-accent">{{ summary.totalPlannedHours }}</strong> h</span>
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
          empty-text="当前基地暂无可排班执行人"
          @cell-click="onCellClick"
        />
      </div>
    </section>

    <!-- 一键铺排当月排班弹窗 -->
    <Drawer
      v-if="batchModalOpen"
      :open="batchModalOpen"
      title="一键铺排当月排班"
      size="sm"
      :dirty="batchDirty.isDirty"
      :busy="batchBusy"
      @close="batchModalOpen = false"
    >
      <template #subtitle>
        选定周排班模板，一键覆盖 {{ monthKey }} 未封账日期
      </template>

      <OaModalCard tone="section">
        <div class="rounded-lg border border-accent/25 bg-accent-soft px-3 py-2 text-[12px] text-accent">
          基地门户默认面向本基地在职执行人按周模板快速铺排，铺排后仍可点击单格微调。
        </div>

        <div class="mt-3">
          <OaFormField label="选择周排班模板">
            <div class="space-y-2">
              <label
                v-for="tpl in WEEK_TEMPLATES"
                :key="tpl.key"
                class="flex cursor-pointer items-start gap-2.5 rounded-lg border px-3 py-2.5 transition-colors"
                :class="batchTemplate === tpl.key ? 'border-accent bg-accent-soft/60' : 'border-line bg-bg hover:bg-panel-2/60'"
              >
                <input
                  v-model="batchTemplate"
                  type="radio"
                  :value="tpl.key"
                  class="mt-0.5 accent-accent"
                >
                <div>
                  <div class="text-[13px] font-medium text-ink">
                    {{ tpl.label }}
                  </div>
                  <div class="text-[11.5px] text-ink-3">
                    {{ tpl.desc }}
                  </div>
                </div>
              </label>
            </div>
          </OaFormField>
        </div>
      </OaModalCard>

      <template #footer-hint>
        <span class="text-[11.5px] text-ink-3">仅铺排当前所选自然月</span>
      </template>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-md border border-line bg-bg px-3 text-[12.5px] text-ink-2 hover:bg-panel-2"
            :disabled="batchBusy"
            @click="batchModalOpen = false"
          >
            取消
          </button>
          <button
            type="button"
            :disabled="batchBusy"
            class="h-8 rounded-md bg-accent px-3 text-[12.5px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
            @click="submitBatchTemplate"
          >
            {{ batchBusy ? '铺排中…' : '一键铺排' }}
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 单日调班弹窗 -->
    <Drawer
      v-if="cellModalOpen && cellTarget"
      :open="cellModalOpen"
      title="单日调班"
      size="sm"
      :dirty="cellDirty.isDirty"
      :busy="cellBusy"
      @close="cellModalOpen = false"
    >
      <template #subtitle>
        {{ cellTarget.empName }} · {{ cellTarget.date }} · 选择当日班次或放休
      </template>

      <OaFormField label="选择班次">
        <OaSelect
          :model-value="cellTarget.shiftCode"
          size="md"
          :options="SHIFT_OPTIONS.map(opt => ({ v: opt.code, t: `${opt.label}（${opt.timeRange} · ${opt.hours}h）` }))"
          placeholder="选择班次"
          @update:model-value="(v) => { if (cellTarget) cellTarget.shiftCode = v as ShiftCode }"
        />
      </OaFormField>

      <template #footer-hint>
        <span class="text-[11.5px] text-ink-3">即改即生效，联动月报出勤判定</span>
      </template>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-md border border-line bg-bg px-3 text-[12.5px] text-ink-2 hover:bg-panel-2"
            :disabled="cellBusy"
            @click="cellModalOpen = false"
          >
            取消
          </button>
          <button
            type="button"
            :disabled="cellBusy"
            class="h-8 rounded-md bg-accent px-3 text-[12.5px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
            @click="submitCellChange"
          >
            {{ cellBusy ? '保存中…' : '确认调班' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
