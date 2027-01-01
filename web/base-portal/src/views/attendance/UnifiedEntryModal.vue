<script setup lang="ts">
// 三合一统一录入弹窗（Preset 1 居中白卡，ADR 0031 / 03 号工单）：
// 供顶栏「批量录入」、日历单元格/堆叠柱条点击、下班打卡、打卡明细修改四个入口共用。
// - 批量录入：日期自由可选，默认全选全部已领取项目（支持项目多选）
// - 日历单元格 / 下班打卡 / 打卡明细：日期与项目筛选置灰锁定当前范围
// - 工时 0.5h 步长自动求和禁手填（单日 ≤24h），产量可选填
// - 审批通过锁定只读，驳回可修改重提；项目暂停/结束禁新增录入
import { computed, ref, watch } from 'vue'
import { AlertTriangle, CheckCircle2, Clock, Lock } from 'lucide-vue-next'
import {
  ENTRY_APPROVAL_LABELS,
  ENTRY_SOURCE_LABELS,
  MAX_DAILY_HOURS,
  formatPunchTimestamp,
  sumEntryHours,
  validateUnifiedEntry,
  type UnifiedEntryDraftLine,
  type UnifiedEntryModalState,
} from './attendanceBoardModel'
import { TASK_PROJECT_STATUS_LABELS } from '../tasks/tasksModel'
import OaDateField from '@/components/OaDateField.vue'
import Drawer from '@/components/Drawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'

const props = defineProps<{
  open: boolean
  state: UnifiedEntryModalState | null
  busy?: boolean
  submitError?: string
}>()

const emit = defineEmits<{
  close: []
  submit: [payload: { entryDate: string; lines: UnifiedEntryDraftLine[] }]
  dateChange: [nextDate: string]
}>()

const draftDate = ref('')
const selectedProjects = ref<string[]>([])
const draftLines = ref<UnifiedEntryDraftLine[]>([])

const dirty = useFormDirty(
  () => ({ date: draftDate.value, lines: draftLines.value }),
  () => props.open,
)

watch(
  () => [props.open, props.state] as const,
  ([isOpen, nextState]) => {
    if (!isOpen || !nextState) return
    draftDate.value = nextState.selectedDate
    selectedProjects.value = [...nextState.selectedProjectIds]
    draftLines.value = nextState.lines.map((line) => ({ ...line }))
  },
  { immediate: true },
)

const projectOptions = computed(() => {
  const map = new Map<string, string>()
  for (const line of draftLines.value) {
    if (!map.has(line.projectId)) {
      map.set(line.projectId, line.projectName || line.projectId)
    }
  }
  return Array.from(map.entries()).map(([id, name]) => ({ id, name }))
})

const visibleLines = computed(() => {
  if (selectedProjects.value.length === 0) return []
  const set = new Set(selectedProjects.value)
  return draftLines.value.filter((line) => set.has(line.projectId))
})

const validation = computed(() =>
  validateUnifiedEntry(draftLines.value, { isReadOnly: Boolean(props.state?.isReadOnly) }),
)

const totalHours = computed(() => sumEntryHours(draftLines.value))

const sourceLabel = computed(() =>
  props.state ? ENTRY_SOURCE_LABELS[props.state.source] : '统一录入',
)

const approvalLabel = computed(() =>
  props.state ? ENTRY_APPROVAL_LABELS[props.state.approvalStatus] : '未提交',
)

function toggleProject(projectId: string): void {
  if (!props.state || props.state.projectFilterLocked) return
  if (selectedProjects.value.includes(projectId)) {
    selectedProjects.value = selectedProjects.value.filter((id) => id !== projectId)
  } else {
    selectedProjects.value = [...selectedProjects.value, projectId]
  }
}

function selectAllProjects(): void {
  if (!props.state || props.state.projectFilterLocked) return
  selectedProjects.value = projectOptions.value.map((p) => p.id)
}

function onDatePick(val: string): void {
  draftDate.value = val
  emit('dateChange', val)
}

function onHoursInput(line: UnifiedEntryDraftLine, ev: Event): void {
  const raw = (ev.target as HTMLInputElement).value
  line.hours = raw === '' ? 0 : Number(raw)
}

function onYieldInput(line: UnifiedEntryDraftLine, ev: Event): void {
  const raw = (ev.target as HTMLInputElement).value
  line.yieldQty = raw === '' ? null : Number(raw)
}

function isLineDisabled(line: UnifiedEntryDraftLine): boolean {
  if (props.state?.isReadOnly) return true
  return line.projectStatus !== 'in_progress'
}

function handleSubmit(): void {
  if (!props.state || props.state.isReadOnly || !validation.value.valid || props.busy) return
  emit('submit', {
    entryDate: draftDate.value,
    lines: draftLines.value.map((l) => ({ ...l })),
  })
}
</script>

<template>
  <Drawer
    v-if="open && state"
    :open="open && Boolean(state)"
    title="工时与产量统一录入"
    size="md"
    :dirty="dirty.isDirty"
    :busy="Boolean(busy)"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ sourceLabel }} · 按已领取任务填报当日出勤工时（0.5h 步长、系统自动求和禁手填、单日 ≤ {{ MAX_DAILY_HOURS }}h），可选填当日产量
    </template>

    <!-- 顶部打卡时间戳与审批/驳回记录 -->
    <div class="rounded-lg border border-line bg-panel-2/60 px-3 py-2.5">
      <div class="flex flex-wrap items-center justify-between gap-2 text-[12px]">
        <div class="flex flex-wrap items-center gap-4 text-ink-2">
          <span class="inline-flex items-center gap-1.5">
            <Clock class="h-3.5 w-3.5 text-accent" />
            上班打卡：<b class="font-mono text-ink">{{ formatPunchTimestamp(state.clockInAt) }}</b>
          </span>
          <span class="inline-flex items-center gap-1.5">
            <Clock class="h-3.5 w-3.5 text-up" />
            下班打卡：<b class="font-mono text-ink">{{ formatPunchTimestamp(state.clockOutAt) }}</b>
          </span>
        </div>
        <div class="flex items-center gap-1.5">
          <span class="text-ink-3">审批状态：</span>
          <span
            class="rounded px-1.5 py-0.5 text-[11px] font-semibold"
            :class="
              state.approvalStatus === 'approved'
                ? 'bg-up-soft text-up'
                : state.approvalStatus === 'rejected'
                  ? 'bg-down-soft text-down'
                  : state.approvalStatus === 'pending'
                    ? 'bg-info-soft text-info'
                    : 'bg-panel-2 text-ink-3'
            "
          >
            {{ approvalLabel }}
          </span>
        </div>
      </div>

      <div
        v-if="state.isReadOnly"
        class="mt-2 flex items-center gap-1.5 rounded-lg border border-up/30 bg-up-soft px-3 py-1.5 text-[12px] text-up"
      >
        <CheckCircle2 class="h-3.5 w-3.5 shrink-0" />
        <span>{{ state.readOnlyReason }}</span>
      </div>
      <div
        v-else-if="state.canResubmit"
        class="mt-2 flex items-center gap-1.5 rounded-lg border border-down/30 bg-down-soft px-3 py-1.5 text-[12px] text-down"
      >
        <AlertTriangle class="h-3.5 w-3.5 shrink-0" />
        <span>上次审批已驳回{{ state.rejectReason ? `：${state.rejectReason}` : '' }}；请修改后重新提交。</span>
      </div>
    </div>

    <!-- 日期与项目多选筛选条（批量录入开放，其余三入口置灰锁定） -->
    <div class="flex flex-wrap items-center gap-3 rounded-lg border border-line px-3 py-2.5 text-[12px]">
      <div class="flex items-center gap-1.5">
        <span class="inline-flex items-center gap-1 font-medium text-ink-2">
          <Lock
            v-if="state.dateLocked"
            class="h-3 w-3 text-ink-3"
          />
          日期
        </span>
        <OaDateField
          :model-value="draftDate"
          kind="date"
          :disabled="state.dateLocked"
          class="h-9 rounded-md"
          @update:model-value="onDatePick"
        />
      </div>

      <div class="h-4 w-px bg-line" />

      <div class="flex min-w-0 flex-1 flex-wrap items-center gap-1.5">
        <span class="inline-flex items-center gap-1 font-medium text-ink-2">
          <Lock
            v-if="state.projectFilterLocked"
            class="h-3 w-3 text-ink-3"
          />
          项目筛选
        </span>
        <button
          v-if="!state.projectFilterLocked && projectOptions.length > 1"
          type="button"
          class="rounded border border-line bg-bg px-2 py-0.5 text-[11px] text-accent hover:bg-accent-soft"
          @click="selectAllProjects"
        >
          全选
        </button>
        <button
          v-for="proj in projectOptions"
          :key="proj.id"
          type="button"
          :disabled="state.projectFilterLocked"
          class="rounded-md border px-2 py-0.5 text-[11.5px] transition-colors"
          :class="[
            selectedProjects.includes(proj.id)
              ? state.projectFilterLocked
                ? 'cursor-not-allowed border-line-2 bg-panel-2 text-ink-3'
                : 'border-accent bg-accent-soft font-medium text-accent'
              : state.projectFilterLocked
                ? 'cursor-not-allowed border-line bg-panel-2/60 text-ink-3/60'
                : 'border-line bg-bg text-ink-2 hover:bg-panel-2',
          ]"
          @click="toggleProject(proj.id)"
        >
          {{ proj.name }}
        </button>
      </div>
    </div>

    <!-- 主体：分任务工时与产量填报白卡表 -->
    <div>
      <div
        v-if="visibleLines.length === 0"
        class="rounded-lg border border-dashed border-line-2 py-10 text-center text-[12.5px] text-ink-3"
      >
        当前筛选项目下暂无已领取任务
      </div>

      <div
        v-else
        class="overflow-x-auto rounded-lg border border-line"
      >
        <table class="w-full border-collapse text-[12.5px]">
          <thead>
            <tr class="border-b border-line-2 bg-panel-2 text-left text-[11.5px] font-semibold text-ink-2">
              <th class="px-3 py-2">
                任务 / 所属项目
              </th>
              <th class="w-[82px] px-2 py-2 text-center">
                状态
              </th>
              <th class="w-[116px] px-2 py-2 text-right">
                出勤工时 (h)
              </th>
              <th class="w-[128px] px-2 py-2 text-right">
                当日产量（选填）
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="line in visibleLines"
              :key="line.taskId"
              class="border-b border-line last:border-b-0"
              :class="line.projectStatus !== 'in_progress' ? 'bg-panel-2/50 text-ink-3' : 'bg-bg'"
            >
              <td class="px-3 py-2">
                <div class="font-medium text-ink">
                  {{ line.taskTitle }}
                </div>
                <div class="text-[11px] text-ink-3">
                  {{ line.projectName }}
                </div>
                <div
                  v-if="validation.lineErrors[line.taskId]"
                  class="mt-0.5 text-[11px] text-down"
                >
                  {{ validation.lineErrors[line.taskId] }}
                </div>
              </td>
              <td
                class="px-2 py-2 text-center text-[11.5px] font-medium"
                :class="
                  line.projectStatus === 'in_progress'
                    ? 'bg-up-soft text-up'
                    : line.projectStatus === 'paused'
                      ? 'bg-warn-soft text-warn'
                      : 'bg-panel-2 text-ink-3'
                "
              >
                {{ TASK_PROJECT_STATUS_LABELS[line.projectStatus] }}
              </td>
              <td class="px-2 py-2 text-right">
                <input
                  type="number"
                  step="0.5"
                  min="0"
                  max="24"
                  :value="line.hours"
                  :disabled="isLineDisabled(line)"
                  class="h-9 w-[92px] rounded-md border border-line-2 px-2 text-right font-mono text-[12px] outline-none"
                  :class="
                    isLineDisabled(line)
                      ? 'cursor-not-allowed bg-panel-2 text-ink-3'
                      : 'bg-bg text-ink focus:border-accent'
                  "
                  @input="onHoursInput(line, $event)"
                >
              </td>
              <td class="px-2 py-2 text-right">
                <div class="inline-flex items-center gap-1">
                  <input
                    type="number"
                    step="1"
                    min="0"
                    placeholder="选填"
                    :value="line.yieldQty ?? ''"
                    :disabled="isLineDisabled(line)"
                    class="h-9 w-[84px] rounded-md border border-line-2 px-2 text-right font-mono text-[12px] outline-none"
                    :class="
                      isLineDisabled(line)
                        ? 'cursor-not-allowed bg-panel-2 text-ink-3'
                        : 'bg-bg text-ink focus:border-accent'
                    "
                    @input="onYieldInput(line, $event)"
                  >
                  <span class="w-6 text-left text-[11px] text-ink-3">{{ line.unit }}</span>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div
        v-if="submitError"
        class="mt-3 rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12px] text-down"
      >
        {{ submitError }}
      </div>
      <div
        v-else-if="!validation.valid && !state.isReadOnly && validation.errors.length > 0"
        class="mt-3 rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12px] text-down"
      >
        {{ validation.errors[0] }}
      </div>
    </div>

    <!-- 弹窗尾：系统自动求和禁手填 + 操作按钮 -->
    <template #footer>
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="flex items-center gap-2 text-[12.5px]">
          <span class="text-ink-2">当日自动汇总工时（禁手填）：</span>
          <span
            class="rounded-md px-2 py-0.5 font-mono text-[14px] font-bold"
            :class="totalHours > MAX_DAILY_HOURS ? 'bg-down-soft text-down' : 'bg-accent-soft text-accent'"
          >
            {{ totalHours }} h
          </span>
          <span class="text-[11px] text-ink-3">/ 上限 {{ MAX_DAILY_HOURS }}h</span>
        </div>

        <div class="flex items-center gap-2">
          <button
            type="button"
            class="h-8 rounded-lg border border-line-2 bg-bg px-3.5 text-[12.5px] text-ink hover:bg-panel-2"
            :disabled="busy"
            @click="emit('close')"
          >
            {{ state.isReadOnly ? '关闭' : '取消' }}
          </button>
          <button
            v-if="!state.isReadOnly"
            type="button"
            :disabled="!validation.valid || busy"
            class="h-8 rounded-lg bg-accent px-4 text-[12.5px] font-semibold text-on-accent hover:bg-accent/90 disabled:cursor-not-allowed disabled:opacity-50"
            @click="handleSubmit"
          >
            {{ busy ? '保存中…' : state.canResubmit ? '修改并重新提交' : '确认提交' }}
          </button>
        </div>
      </div>
    </template>
  </Drawer>
</template>
