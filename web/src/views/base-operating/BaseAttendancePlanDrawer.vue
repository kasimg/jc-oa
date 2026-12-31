<script setup lang="ts">
// 基地排班 · 周期计划管理抽屉（单抽屉内切换列表 / 编辑表单 / 铺排视图，不叠多层 Drawer）:
// 含周期计划列表、新建/编辑、铺排（可调周数）、删除确认。
import { computed, reactive, ref, shallowRef } from 'vue'
import { ArrowLeft, Plus, Save, Trash2, Wrench, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { WORKDAY_OPTIONS } from '@/data/attendanceVocab'
import { addDays, mondayOf } from '@/data/attendanceconfig'
import { type AttendancePlanForm, type AttendancePlanRow } from '@/data/attendanceSchedule'
import {
  BASE_PLANS, BASE_SHIFTS,
  deleteBaseAttPlan, runBaseAttPlan, saveBaseAttPlan,
} from '@/data/baseOperatingAttendance'
import { attendanceRunWeeksOpts } from '@/data/filters/attendance'
import { todayText } from '@/utils/format'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  baseId: string
  groupId: string
  groupName: string
  groupOpts: { v: string; t: string }[]
  canWrite: boolean
  scheduleQuery: () => { from: string; to: string; groupId: string }
  shiftMetaMap: Map<string, { name: string; short: string; span: string; chipCls: string }>
}>()

const open = defineModel<boolean>('open', { default: false })
const today = todayText()

type DrawerMode = 'list' | 'form' | 'run'
const mode = shallowRef<DrawerMode>('list')
const busy = shallowRef(false)

function seqChipsOf(seq: (string | null)[]): { label: string; chipCls: string }[] {
  return [...seq, null, null, null, null, null, null, null].slice(0, 7).map((id) => {
    if (!id) return { label: '休', chipCls: 'bg-panel-2 text-ink-3' }
    const meta = props.shiftMetaMap.get(id)
    return {
      label: meta?.short ?? '—',
      chipCls: meta?.chipCls ?? 'bg-accent-soft text-accent',
    }
  })
}

// ──── 新建/编辑周期计划 ────
function emptyPlanForm(): AttendancePlanForm {
  return {
    id: '', groupId: props.groupId, name: '',
    shiftSeq: [null, null, null, null, null, null, null],
    startDate: addDays(mondayOf(today), 7), enabled: true,
  }
}
const planForm = reactive<AttendancePlanForm>(emptyPlanForm())
const runTarget = ref<AttendancePlanRow | null>(null)
const runWeeks = shallowRef(2)

const { isDirty, capture } = useFormDirty(
  () => ({ mode: mode.value, planForm: { ...planForm, shiftSeq: [...planForm.shiftSeq] }, runWeeks: runWeeks.value }),
  open,
)

useResetOnOpen(open, () => {
  mode.value = 'list'
  runTarget.value = null
  runWeeks.value = 2
  Object.assign(planForm, emptyPlanForm())
})

const drawerTitle = computed(() => {
  if (mode.value === 'form') return planForm.id ? '编辑周期计划' : '新建周期计划'
  if (mode.value === 'run') return '铺排周期计划'
  return `周期计划${props.groupName ? ` — ${props.groupName}` : ''}`
})

const shiftSeqOpts = computed(() => [{ v: '', t: '休' }, ...BASE_SHIFTS.map((s) => ({ v: s.id, t: s.name }))])

function backToList(): void {
  mode.value = 'list'
  runTarget.value = null
  Object.assign(planForm, emptyPlanForm())
  runWeeks.value = 2
  capture()
}

function openCreate(): void {
  Object.assign(planForm, emptyPlanForm())
  mode.value = 'form'
  capture()
}

function openEdit(row: AttendancePlanRow): void {
  Object.assign(planForm, {
    id: row.id, groupId: row.groupId, name: row.name,
    shiftSeq: [...row.shiftSeq, null, null, null, null, null, null, null].slice(0, 7),
    startDate: row.startDate, enabled: row.enabled,
  })
  mode.value = 'form'
  capture()
}

async function savePlan(): Promise<void> {
  if (busy.value) return
  if (!planForm.groupId) {
    toast('请选择排班制考勤组', 'warn')
    return
  }
  if (!planForm.name.trim()) {
    toast('请填写计划名称', 'warn')
    return
  }
  if (!planForm.startDate.trim()) {
    toast('请选择生效周起始日期', 'warn')
    return
  }
  busy.value = true
  if (await submitWithToast(
    () => saveBaseAttPlan(props.baseId, { ...planForm }),
    planForm.id ? '周期计划已保存' : '周期计划已新建',
  )) {
    backToList()
  }
  busy.value = false
}

// ──── 铺排周期计划 ────
function openRun(row: AttendancePlanRow): void {
  runTarget.value = row
  runWeeks.value = 2
  mode.value = 'run'
  capture()
}

async function confirmRun(): Promise<void> {
  const row = runTarget.value
  if (!row || busy.value) return
  busy.value = true
  if (await submitWithToast(
    () => runBaseAttPlan(props.baseId, row.id, runWeeks.value, props.scheduleQuery()),
    `周期计划「${row.name}」已铺排`,
  )) {
    backToList()
  }
  busy.value = false
}

// ──── 删除周期计划 ────
const delTarget = ref<AttendancePlanRow | null>(null)
const delBusy = shallowRef(false)
async function confirmDelete(): Promise<void> {
  const row = delTarget.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => deleteBaseAttPlan(props.baseId, row.id, props.groupId), '周期计划已删除')) {
    delTarget.value = null
  }
  delBusy.value = false
}
</script>

<template>
  <div>
    <Drawer
      :open="open"
      size="sm"
      :title="drawerTitle"
      :dirty="() => mode !== 'list' && isDirty()"
      :busy="busy"
      @close="open = false"
    >
      <!-- 视图 1：计划列表 -->
      <div
        v-if="mode === 'list'"
        class="space-y-3"
      >
        <div
          v-if="canWrite && groupOpts.length"
          class="flex justify-end"
        >
          <button
            type="button"
            class="btn primary"
            @click="openCreate"
          >
            <Plus class="h-4 w-4" />新建周期计划
          </button>
        </div>

        <p
          v-if="!BASE_PLANS.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-10 text-center text-[12.5px] text-ink-3"
        >
          暂无周期排班计划
        </p>

        <div
          v-for="plan in BASE_PLANS"
          :key="plan.id"
          class="space-y-2.5 rounded-[10px] border border-line-2 bg-bg p-3.5"
        >
          <div class="flex items-start justify-between gap-2">
            <div>
              <div class="text-[13.5px] font-semibold text-ink">
                {{ plan.name }}
              </div>
              <div class="mt-0.5 text-[12px] text-ink-3">
                {{ plan.groupName }} · 生效周一：<span class="font-mono">{{ plan.startDate }}</span>
              </div>
            </div>
            <span
              class="badge"
              :class="plan.enabled ? 'up' : 'mute'"
            >{{ plan.enabled ? '启用' : '停用' }}</span>
          </div>

          <div class="grid grid-cols-7 gap-1">
            <div
              v-for="(chip, idx) in seqChipsOf(plan.shiftSeq)"
              :key="idx"
              class="flex flex-col items-center gap-0.5"
            >
              <span class="text-[10.5px] text-ink-3">{{ WORKDAY_OPTIONS[idx]?.label.slice(1) }}</span>
              <span
                class="flex h-6 w-full items-center justify-center rounded-[5px] text-[10.5px] font-semibold"
                :class="chip.chipCls"
              >{{ chip.label }}</span>
            </div>
          </div>

          <div
            v-if="canWrite"
            class="flex items-center justify-end gap-1.5 border-t border-line pt-2"
          >
            <button
              type="button"
              class="btn primary sm"
              @click="openRun(plan)"
            >
              <Wrench class="h-3 w-3" />铺排
            </button>
            <button
              type="button"
              class="btn sm"
              @click="openEdit(plan)"
            >
              编辑
            </button>
            <button
              type="button"
              class="btn danger sm"
              @click="delTarget = plan"
            >
              <Trash2 class="h-3 w-3" />删除
            </button>
          </div>
        </div>
      </div>

      <!-- 视图 2：新建/编辑周期计划 -->
      <div
        v-else-if="mode === 'form'"
        class="space-y-2.5"
      >
        <button
          type="button"
          class="inline-flex items-center gap-1 text-[12.5px] font-semibold text-ink-2 hover:text-ink"
          @click="backToList"
        >
          <ArrowLeft class="h-3.5 w-3.5" />返回计划列表
        </button>

        <OaModalCard>
          <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
            <OaFormField
              label="考勤组"
              required
              span="full"
            >
              <OaSelect
                v-model="planForm.groupId"
                class="w-full"
                size="md"
                :options="groupOpts"
                placeholder="请选择排班制考勤组…"
              />
            </OaFormField>
            <OaFormField
              label="计划名称"
              required
            >
              <input
                v-model="planForm.name"
                class="inp h-9 w-full text-[13px]"
                maxlength="100"
              >
            </OaFormField>
            <OaFormField
              label="生效周起始日期"
              required
            >
              <OaDateField
                v-model="planForm.startDate"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
            <OaFormField
              label="周序列（周一 ~ 周日）"
              span="full"
            >
              <div class="grid grid-cols-7 gap-1.5">
                <div
                  v-for="wd in WORKDAY_OPTIONS"
                  :key="wd.code"
                >
                  <span class="mb-1 block text-center text-[11px] text-ink-3">{{ wd.label }}</span>
                  <OaSelect
                    :model-value="planForm.shiftSeq[wd.code - 1] ?? ''"
                    class="w-full"
                    size="sm"
                    :options="shiftSeqOpts"
                    @update:model-value="(v: string) => { planForm.shiftSeq[wd.code - 1] = v === '' ? null : v }"
                  />
                </div>
              </div>
            </OaFormField>
          </div>
        </OaModalCard>
      </div>

      <!-- 视图 3：铺排周期计划 -->
      <div
        v-else
        class="space-y-2.5"
      >
        <button
          type="button"
          class="inline-flex items-center gap-1 text-[12.5px] font-semibold text-ink-2 hover:text-ink"
          @click="backToList"
        >
          <ArrowLeft class="h-3.5 w-3.5" />返回计划列表
        </button>

        <OaModalCard tone="accent">
          <p class="text-[13px] leading-[1.7] text-ink-2">
            将按「{{ runTarget?.name ?? '' }}」自 {{ runTarget?.startDate ?? '' }} 起铺排未来 {{ runWeeks }} 周排班。
          </p>
        </OaModalCard>
        <OaModalCard>
          <OaFormField label="铺排周数">
            <OaSelect
              class="iw-s"
              size="sm"
              :options="attendanceRunWeeksOpts"
              :model-value="String(runWeeks)"
              @update:model-value="(v: string) => { runWeeks = Number(v) }"
            />
          </OaFormField>
        </OaModalCard>
      </div>

      <template
        v-if="mode !== 'list'"
        #footer
      >
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="btn"
            :disabled="busy"
            @click="backToList"
          >
            <X class="h-3.5 w-3.5" />取消
          </button>
          <button
            v-if="mode === 'form'"
            type="button"
            class="btn primary"
            :disabled="busy"
            @click="savePlan"
          >
            <Save class="h-3.5 w-3.5" />保存
          </button>
          <button
            v-else
            type="button"
            class="btn primary"
            :disabled="busy"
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
      :consequence="`将删除计划「${delTarget.name}」。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDelete"
    />
  </div>
</template>
