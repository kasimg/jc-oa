<script setup lang="ts">
// 周期计划新增/编辑弹窗 (V148 刀4) — 照 coding-write-modal 钦定壳 (Drawer + data 只抛异常 + submitWithToast 收口)
// 组下拉只出排班班制组 (与后端组闸 ATT-1077 同口径); 生效周起始日期建议取周一;
// 7 格班次选择行 = 周一~周日各一格 (班次或「休」, 缺省全休), data 层折 JSON 字符串落 shiftSeq (休位 "0")。
// 序列 7 位且班次存在闸 ATT-1076 / 组闸 ATT-1077 后端原句上屏。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { ATTENDANCE_GROUP_TYPES, addDays, loadShiftOptions, mondayOf, SHIFT_OPTIONS } from '@/data/attendanceconfig'
import { saveAttendancePlan, type AttendancePlanForm, type AttendancePlanRow } from '@/data/attendanceSchedule'
import { ATT_GROUP_OPTIONS, loadAttendanceGroupOptions, WORKDAY_OPTIONS } from '@/data/attendance'
import { todayText } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 编辑目标行 (null = 新增); 打开时回填表单 */
  editRow?: AttendancePlanRow | null
  /** 新建时缺省选中的组 (吃排班页签当前组筛选) */
  defaultGroupId?: string
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)

function emptyForm(): AttendancePlanForm {
  return {
    id: '', groupId: '', name: '',
    shiftSeq: [null, null, null, null, null, null, null],
    startDate: addDays(mondayOf(todayText()), 7),
    enabled: true,
  }
}
const form = reactive<AttendancePlanForm>(emptyForm())
const { isDirty } = useFormDirty(form, open)

// 组/班次候选换水 (数据源单源刀): 弹窗打开即拉, 静默兜底 (D4②)
void loadAttendanceGroupOptions().catch(() => undefined)
void loadShiftOptions().catch(() => undefined)
/** 排班班制组 (attendanceType=2) 才进下拉 */
const scheduledGroups = computed(() =>
  ATT_GROUP_OPTIONS.filter((g) => g.attendanceType === ATTENDANCE_GROUP_TYPES.scheduled))

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 组下拉原首项是 disabled 占位 → 改 placeholder 不加空值槽;
// 周序列班次「休」在数据契约里是 null (AttendancePlanForm.shiftSeq), OaSelect 值域 string → '' ↔ null
// 桥接在此一处 (空值槽词面「休」, data 层 save 仍折 s || '0', 两头语义都不动)
const groupSelectOpts = computed(() =>
  scheduledGroups.value.map((g) => ({ v: g.id, t: `${g.name}（${g.memberCount} 人）` })))
const shiftSeqOpts = computed(() => [
  { v: '', t: '休' },
  ...SHIFT_OPTIONS.map((s) => ({ v: s.id, t: s.name })),
])
function setShift(i: number, v: string): void {
  form.shiftSeq[i] = v === '' ? null : v
}

watch([open, () => props.editRow?.id] as const, ([isOpen]) => {
  if (!isOpen) return
  const row = props.editRow
  if (row) {
    Object.assign(form, {
      id: row.id,
      groupId: row.groupId,
      name: row.name,
      shiftSeq: [...row.shiftSeq, null, null, null, null, null, null, null].slice(0, 7),
      startDate: row.startDate,
      enabled: row.enabled,
    })
  } else {
    Object.assign(form, emptyForm(), { groupId: props.defaultGroupId ?? '' })
  }
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '周期计划已保存' : '周期计划已新建'
  if (await submitWithToast(() => saveAttendancePlan({ ...form }), okMsg)) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="form.id ? '编辑周期计划' : '新建周期计划'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="考勤组"
          required
          :error="!scheduledGroups.length ? '还没有排班班制考勤组' : ''"
        >
          <OaSelect
            v-model="form.groupId"
            class="w-full"
            size="md"
            :options="groupSelectOpts"
            placeholder="请选择排班班制考勤组…"
          />
        </OaFormField>
        <OaFormField
          label="计划名称"
          required
        >
          <input
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="100"
            placeholder="如 早晚班两周轮"
          >
        </OaFormField>
        <OaFormField
          label="生效周起始日期"
          required
        >
          <OaDateField
            v-model="form.startDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField label="周序列（周一 ~ 周日）">
          <div class="grid grid-cols-7 gap-1.5">
            <div
              v-for="wd in WORKDAY_OPTIONS"
              :key="wd.code"
            >
              <span class="mb-1 block text-center text-[11px] text-ink-3">{{ wd.label }}</span>
              <OaSelect
                :model-value="form.shiftSeq[wd.code - 1] ?? ''"
                class="w-full"
                size="sm"
                :options="shiftSeqOpts"
                :aria-label="`周${wd.label}班次`"
                @update:model-value="setShift(wd.code - 1, $event)"
              />
            </div>
          </div>
        </OaFormField>
        <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
          <input
            v-model="form.enabled"
            type="checkbox"
            class="h-4 w-4 accent-accent"
          >
          启用（停用的计划不出现在铺排候选里）
        </label>
      </div>
    </OaModalCard>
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
</template>
