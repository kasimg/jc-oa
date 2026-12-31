<script setup lang="ts">
// 假期余额分配额度弹窗 — 照 coding-write-modal 钦定壳 (抄 AttendancePunchModal 骨架)
// 分配/编辑合一: editRow 空 = 空白分配, 带值无 id = 名册骨架行预填分配, 带 id = 编辑;
// 员工×假种×年度 未删行内唯一, 重复分配被拒 ATT-1042 原句上屏; 假种字典化 (V146 换轨):
// 只出额度假种 (hasBalance, 字典读不到落 5 年假 / 6 调休假兜底);
// 年 ATT-1035 / 授予 0~366 可小数 0.5 半天粒度 ATT-1039 一律后端严闸。
// 员工候选只列在职 (2026-11-05 刀; 编辑历史账本遇已离职员工保留当前值可回显)。
// 已用/剩余不落表 (读端点按流水派生), 弹窗只维护「授予额度」;
// 2026-12-25: 顶部「分配额度」入口 (editRow 空) 员工选择改多选, 走批量分配端点; 行级预填/编辑仍单选。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  ATT_EMPLOYEES, loadAttendanceEmployees, onDuty, saveAttendanceBalance,
  type AttendanceBalanceForm, type AttendanceBalanceRow,
} from '@/data/attendance'
import { saveAttendanceBalances } from '@/data/attendanceBalanceBatch'
import {
  ATT_LEAVE_TYPES, LEAVE_CODES, balanceLeaveTypeOptions, loadLeaveTypes,
} from '@/data/leave'
import { attendancePersonOption, personDetail } from '@/biz/people'
import { submitWithToast } from '@/stores/toast'
import { numOrNull, todayText } from '@/utils/format'

const props = defineProps<{
  /** 编辑/预填目标行 (null = 空白分配; 无 id = 骨架行预填); 打开时预填表单 */
  editRow?: AttendanceBalanceRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const form = reactive<AttendanceBalanceForm>({
  id: '',
  employeeId: '',
  leaveType: LEAVE_CODES.annual,
  year: todayText().slice(0, 4),
  grantedDays: 0,
  remark: '',
})
/** 顶部「分配额度」入口 (无 editRow) 多选员工批量分配; 行级预填/编辑保持单选 */
const isMulti = computed(() => !props.editRow)
const employeeIds = ref<string[]>([])
const { isDirty } = useFormDirty(() => ({ ...form, employeeIds: employeeIds.value }), open)

// 员工候选只列在职 (onDuty 与后端值域单源); 编辑历史账本时员工可能已离职 (不在候选),
// 保留当前值插到最前, 回显不丢
const employeeOptions = computed(() => {
  const list = ATT_EMPLOYEES.filter((e) => onDuty(e.workStatus)).map(attendancePersonOption)
  if (form.employeeId && !list.some((o) => o.v === form.employeeId)) {
    const cur = ATT_EMPLOYEES.find((e) => e.id === form.employeeId)
    const name = cur ? cur.name : form.employeeId
    list.unshift({ v: form.employeeId, t: name, name, detail: personDetail(name, [cur?.departmentName]) })
  }
  return list
})
/** 假种下拉只出额度假种 (字典 enabled 行; 读不到落兜底码表) */
const typeOptions = computed(() => balanceLeaveTypeOptions())
// 假种下拉换装 OaSelect (2026-11-05 全仓统一刀): 数字 code String 入 / numOrNull 出桥接
// (❌ 清空落 null, 不冒充码值 0; null 由 data 层薄预检拦), 无空值槽 (缺省即年假)
const leaveTypeSelectOpts = computed(() => typeOptions.value.map((t) => ({ v: String(t.code), t: t.label })))
function onLeaveType(v: string): void { form.leaveType = numOrNull(v) }

watch(() => [open.value, props.editRow?.id, props.editRow?.employeeId] as const,
  ([isOpen]) => {
    if (!isOpen) return
    // 字典缺位时补拉一次 (静默: 失败落 5 年假 / 6 调休假兜底码表, 不打断分配动作);
    // 员工台账打开即重拉 (别处办完入职切来分配, 候选即时见新; 失败静默, 旧名单仍在)
    if (!ATT_LEAVE_TYPES.length) void loadLeaveTypes().catch(() => {})
    void loadAttendanceEmployees().catch(() => {})
    employeeIds.value = []
    const row = props.editRow
    if (row?.id) {
      Object.assign(form, {
        id: row.id,
        employeeId: row.employeeId,
        leaveType: row.leaveType,
        year: String(row.statYear),
        grantedDays: row.grantedDays,
        remark: row.remark,
      })
    } else if (row) {
      // 名册骨架行预填分配 (无账本 id): 员工/假种/年度取行值, 新建口径
      Object.assign(form, {
        id: '',
        employeeId: row.employeeId,
        leaveType: row.leaveType,
        year: String(row.statYear),
        grantedDays: 0,
        remark: '',
      })
    } else {
      Object.assign(form, {
        id: '',
        employeeId: '',
        leaveType: LEAVE_CODES.annual,
        year: todayText().slice(0, 4),
        grantedDays: 0,
        remark: '',
      })
    }
  }, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const multi = isMulti.value
  const okMsg = multi
    ? `已为 ${employeeIds.value.length} 名员工分配假期额度`
    : (form.id ? '假期余额已保存' : '假期额度已分配')
  const act = multi
    ? () => saveAttendanceBalances({
        employeeIds: [...employeeIds.value],
        leaveType: form.leaveType,
        year: form.year,
        grantedDays: form.grantedDays,
        remark: form.remark,
      })
    : () => saveAttendanceBalance({ ...form })
  if (await submitWithToast(act, okMsg)) {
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
    :title="form.id ? '编辑假期额度' : '分配假期额度'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="员工"
          required
        >
          <MultiSelect
            v-if="isMulti"
            v-model="employeeIds"
            class="w-full"
            placeholder="搜索员工，可多选"
            empty-text="在册员工台账还没拉到"
            :options="employeeOptions"
          />
          <OaSelect
            v-else
            v-model="form.employeeId"
            class="w-full"
            size="md"
            :options="employeeOptions"
            placeholder="搜索并选择一名员工"
          />
        </OaFormField>
        <OaFormField
          label="假期类型"
          required
        >
          <OaSelect
            class="w-full"
            size="md"
            :options="leaveTypeSelectOpts"
            :model-value="String(form.leaveType ?? '')"
            @update:model-value="onLeaveType"
          />
        </OaFormField>
        <div class="grid grid-cols-2 gap-3">
          <OaFormField
            label="年度"
            required
          >
            <input
              v-model="form.year"
              class="inp h-9 w-full text-[13px]"
              type="number"
              placeholder="如 2026"
            >
          </OaFormField>
          <OaFormField
            label="授予天数"
            required
          >
            <input
              v-model.number="form.grantedDays"
              class="inp h-9 w-full text-[13px]"
              type="number"
              min="0"
              max="366"
              step="0.5"
            >
          </OaFormField>
        </div>
        <OaFormField label="备注">
          <OaTextarea
            v-model="form.remark"
            maxlength="200"
            placeholder="选填，最多 200 字"
          />
        </OaFormField>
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
