<script setup lang="ts">
// 考勤组新增/编辑弹窗 — 照 coding-write-modal 钦定壳 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// V144 刀1 新形: 时刻真源在班次库, 组只挂 shiftId (必填, 下拉吃配置台账班次全量); 组类型四项,
// 弹性/不打卡两项引擎按固定班降级 (灰字标注); 本周工作日多选 + 双周模式开关带出下周工作日。
// 编辑回传行上 scope 快照 (departmentIds/employeeIds) → 后端按目标差集物化成员不洗现挂的人;
// 成员的日常挂/摘另有「成员」抽屉, 本弹窗只管班制字段。班次存在性 ATT-1049 / 组名唯一 ATT-1002 /
// 工作日值域 ATT-1006 以后端原句为准, 前端只做必填薄预检 (data 层)。
// 薪资设置的编辑入口已搬到 薪资配置 → 薪资设置 (本弹窗不再含薪资字段)。
// 同步摘人被 ATT-1106 待确认闸拒时弹 ConfirmBox, 确认后带 confirmDetach=true 整次重提。
import { computed, reactive, ref, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import {
  ATTENDANCE_GROUP_TYPES, loadShiftOptions, SHIFT_OPTIONS,
} from '@/data/attendanceconfig'
import {
  WORKDAY_OPTIONS, saveAttendanceGroup,
  type AttendanceGroupForm, type AttendanceGroupRow,
} from '@/data/attendance'
import { AttendanceDetachUnsettledError } from '@/data/attendanceDetach'
import { attendanceGroupTypeOpts as attendanceTypeOpts } from '@/data/filters/attendance'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useFormDirty } from '@/composables/useFormDirty'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 (列表行回传); null = 新增 */
  editRow?: AttendanceGroupRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const EMPTY: AttendanceGroupForm = {
  id: '', name: '', shiftId: '', attendanceType: ATTENDANCE_GROUP_TYPES.fixed,
  workdays: [1, 2, 3, 4, 5], workdays2: [], biweekly: false, enabled: true,
  patchCardMonthlyLimit: '', patchCardDays: '',
  departmentIds: [], employeeIds: [], cardPointIds: [], selfShiftIds: [],
}
const form = reactive<AttendanceGroupForm>({ ...EMPTY, workdays: [...EMPTY.workdays], workdays2: [] })
const { isDirty } = useFormDirty(form, open)

/** 打开即重置 (useResetOnOpen): 主表单回初值, 编辑态回填组行 */
useResetOnOpen(open, () => {
  Object.assign(form, { ...EMPTY, workdays: [...EMPTY.workdays], workdays2: [] })
  const row = props.editRow
  if (row) {
    Object.assign(form, {
      id: row.id,
      name: row.name,
      shiftId: row.shiftId,
      attendanceType: row.attendanceType,
      workdays: [...row.workdays],
      workdays2: [...(row.workdays2 ?? [])],
      biweekly: row.biweekly,
      enabled: row.enabled,
      patchCardMonthlyLimit: row.patchCardMonthlyLimit === null ? '' : row.patchCardMonthlyLimit,
      patchCardDays: row.patchCardDays === null ? '' : row.patchCardDays,
      departmentIds: [...row.scopeDepartmentIds],
      employeeIds: [...row.scopeEmployeeIds],
      cardPointIds: [...row.cardPointIds],
      selfShiftIds: [...row.selfShiftIds],
    })
  }
})

/** 班次候选换水 (数据源单源刀): 弹窗打开即拉候选端点, 静默兜底 (D4②) */
void loadShiftOptions().catch(() => undefined)
/** 班次下拉: 候选单源 (SHIFT_OPTIONS); 缺行给 id 兜底防回填丢选中 */
const shiftOptions = computed(() => SHIFT_OPTIONS.map((s) => ({ id: s.id, name: s.name, span: s.span })))
const workShiftOptions = computed(() => SHIFT_OPTIONS.filter((s) => s.shiftType === 1))

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 班次头部留原空值槽「（请选择班次）」; 组类型数字 code
// String 入 / Number 出桥接 (照 PayrollItemModal), 词面照原 option; 组类型选项在 data/filters
const shiftSelectOpts = computed(() => [
  { v: '', t: '（请选择班次）' },
  ...shiftOptions.value.map((s) => ({ v: s.id, t: `${s.name}（${s.span || '时刻见班次'}）` })),
])
function onAttendanceType(v: string): void { form.attendanceType = Number(v) }

function toggleWorkday(list: number[], code: number): void {
  const i = list.indexOf(code)
  if (i >= 0) list.splice(i, 1)
  else list.push(code)
}

function toggleSelfShift(id: string): void {
  const i = form.selfShiftIds.indexOf(id)
  if (i >= 0) form.selfShiftIds.splice(i, 1)
  else form.selfShiftIds.push(id)
}

/** 同步摘人待确认闸 (ATT-1106): 确认框目标 = 后端点名原句 */
const detachTarget = shallowRef('')
let detachResolve: ((ok: boolean) => void) | null = null
function askDetachConfirm(message: string): Promise<boolean> {
  detachTarget.value = message
  return new Promise<boolean>((resolve) => {
    detachResolve = resolve
  })
}
function settleDetach(ok: boolean): void {
  detachResolve?.(ok)
  detachResolve = null
  detachTarget.value = ''
}

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '考勤组已保存' : '考勤组已新建'
  // 组保存 (含同步摘人): ATT-1106 命中先记下, 门面弹原句后交确认框; 确认后整次带 confirmDetach 重提
  const runGroup = (confirmDetach: boolean): Promise<AttendanceGroupRow> =>
    saveAttendanceGroup({
      ...form,
      workdays: [...form.workdays],
      workdays2: [...form.workdays2],
      confirmDetach: confirmDetach || undefined,
    })
  // 对象属性躲 TS 闭包置位后的 CFA 窄化 (type-aware no-unnecessary-condition)
  const detachGate = { hit: false }
  let detachMessage = ''
  const firstOk = await submitWithToast(async () => {
    try {
      await runGroup(false)
    } catch (e) {
      if (e instanceof AttendanceDetachUnsettledError) {
        detachGate.hit = true
        detachMessage = e.message
      }
      throw e
    }
  }, okMsg)
  let savedOk = firstOk
  if (!firstOk && detachGate.hit && await askDetachConfirm(detachMessage)) {
    savedOk = await submitWithToast(async () => { await runGroup(true) }, okMsg)
  }
  if (!savedOk) {
    busy.value = false
    return
  }
  emit('saved')
  open.value = false
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="form.id ? '编辑考勤组' : '新建考勤组'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="space-y-3">
      <OaModalCard title="基础信息">
        <div class="space-y-3.5">
          <OaFormField
            label="考勤组名称"
            required
          >
            <input
              v-model="form.name"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
              placeholder="如 总部行政班"
            >
          </OaFormField>
          <OaFormField
            label="班次"
            required
          >
            <OaSelect
              v-model="form.shiftId"
              class="w-full"
              size="md"
              :options="shiftSelectOpts"
            />
          </OaFormField>
          <OaFormField label="组类型">
            <OaSelect
              class="w-full"
              size="md"
              :options="attendanceTypeOpts"
              :model-value="String(form.attendanceType)"
              @update:model-value="onAttendanceType"
            />
          </OaFormField>
          <OaFormField
            v-if="form.attendanceType === ATTENDANCE_GROUP_TYPES.scheduled"
            label="可自选班次"
            hint="留空 = 全部工作班可选；仅限制 App 空排班日自助选班，休息班不可选"
          >
            <div class="flex flex-wrap gap-2">
              <button
                v-for="s in workShiftOptions"
                :key="s.id"
                class="btn sm"
                :class="form.selfShiftIds.includes(s.id) ? 'primary' : 'ghost'"
                @click="toggleSelfShift(s.id)"
              >
                {{ s.name }}
              </button>
            </div>
          </OaFormField>
          <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
            <input
              v-model="form.enabled"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >
            启用该考勤组
          </label>
        </div>
      </OaModalCard>

      <OaModalCard title="工作日与补卡规则">
        <div class="space-y-3.5">
          <OaFormField
            label="本周工作日"
            required
          >
            <div class="flex flex-wrap gap-2">
              <button
                v-for="d in WORKDAY_OPTIONS"
                :key="d.code"
                class="btn sm"
                :class="form.workdays.includes(d.code) ? 'primary' : 'ghost'"
                @click="toggleWorkday(form.workdays, d.code)"
              >
                {{ d.label }}
              </button>
            </div>
          </OaFormField>
          <div>
            <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
              <input
                v-model="form.biweekly"
                type="checkbox"
                class="h-4 w-4 accent-accent"
              >
              双周模式（隔周轮换工作日）
            </label>
            <OaFormField
              v-if="form.biweekly"
              class="mt-2.5"
              label="下周工作日"
              required
            >
              <div class="flex flex-wrap gap-2">
                <button
                  v-for="d in WORKDAY_OPTIONS"
                  :key="d.code"
                  class="btn sm"
                  :class="form.workdays2.includes(d.code) ? 'primary' : 'ghost'"
                  @click="toggleWorkday(form.workdays2, d.code)"
                >
                  {{ d.label }}
                </button>
              </div>
            </OaFormField>
          </div>
          <div class="grid grid-cols-2 gap-3">
            <OaFormField
              label="每月补卡次数"
              hint="留空 = 跟全局；0 = 不限"
            >
              <input
                v-model="form.patchCardMonthlyLimit"
                class="inp h-9 w-full text-[13px]"
                type="number"
                min="0"
                step="1"
                placeholder="留空跟全局"
              >
            </OaFormField>
            <OaFormField
              label="可补最近几天"
              hint="留空 = 跟全局（打卡参数卡「补卡时限」）；0 = 仅当天"
            >
              <input
                v-model="form.patchCardDays"
                class="inp h-9 w-full text-[13px]"
                type="number"
                min="0"
                step="1"
                placeholder="留空跟全局"
              >
            </OaFormField>
          </div>
        </div>
      </OaModalCard>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>

  <!-- 同步摘人待确认闸 (ATT-1106): 确认后带 confirmDetach=true 整次重提 -->
  <ConfirmBox
    v-if="detachTarget"
    title="确认同步摘出成员"
    :consequence="`${detachTarget}。确认后保存会继续并摘出这些成员。`"
    ok-text="确认摘出"
    @close="settleDetach(false)"
    @ok="settleDetach(true)"
  />
</template>