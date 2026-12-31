<script setup lang="ts">
// 假期方案新增/编辑弹窗 — 照 coding-write-modal 钦定壳 (抄 AttendanceBalanceModal 骨架)
// 年假 (code=5): 年资档行编辑器 (满 X 年 → Y 天) + 到期自动发放 + 有效期模式自然年/入职日顺延
//   + 适用范围三维 (部门含下级/角色/员工, 全空 = 全员适用, 同规章制度分配; 编辑回填并展开父部门);
// 非年假: 隐藏年资档/自动发放/适用范围, 有效期模式固定起止日期 (3), 增加假期起止日期、按年度天数
//   与员工多选; 保存时同步写入员工假期余额流水。字段级错误行内红字, 后端 ATT-1121~1128 严闸兜底。
import { computed, reactive, ref, watch } from 'vue'
import { Plus, Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import KbFileAssignFields from '@/components/KbFileAssignFields.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import {
  LEAVE_CODES, leaveTypeOptions, loadLeaveTypes, saveLeaveSchema,
  type LeaveSchemaForm, type LeaveSchemaRow,
} from '@/data/leave'
import {
  EXPIRY_MODES, isAnnualLeaveCode, schemaAssignError, schemaDateError,
  schemaEmployeesError, schemaYearDaysError, schemaYearsOf, tiersError,
} from '@/data/leaveSchema'
import { ATT_EMPLOYEES, loadAttendanceEmployees, onDuty } from '@/data/attendance'
import { attendanceExpiryModeOpts as expiryModeOpts } from '@/data/filters/attendance'
import { KBFILE_ASSIGN_ROLES, loadKbfileAssignOptions } from '@/data/kbfiles'
import { ORG_DEPT_TREE, deptTreeIds, ensureOrgBoot, expandDeptIds } from '@/data/org'
import { ensurePersonBoot } from '@/data/personSource'
import { attendancePersonOption } from '@/biz/people'
import { numOrNull } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 编辑目标行 (null = 新增); 打开时预填表单 */
  editRow?: LeaveSchemaRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const attempted = ref(false)
const EMPTY_FORM: LeaveSchemaForm = {
  id: '',
  leaveType: 0,
  name: '',
  expiryMode: 1,
  autoGrant: false,
  tiers: [{ minYears: 0, days: 5 }],
  employeeIds: [],
  startDate: '',
  endDate: '',
  yearDays: [],
  priority: 100,
  enabled: true,
  deptIds: [],
  userIds: [],
  roleIds: [],
}
const form = reactive<LeaveSchemaForm>({
  ...EMPTY_FORM,
  tiers: [{ minYears: 0, days: 5 }],
  employeeIds: [],
  startDate: '',
  endDate: '',
  yearDays: [],
  deptIds: [],
  userIds: [],
  roleIds: [],
})
const { isDirty, refill } = useFormDirty(form, open)

const typeOptions = computed(() => leaveTypeOptions())
const isAnnual = computed(() => form.leaveType === LEAVE_CODES.annual)
const isNonAnnual = computed(() => !!form.leaveType && !isAnnual.value)
const tierErrorText = computed(() => tiersError(form.tiers))
const assignErrorText = computed(() => (isNonAnnual.value ? schemaAssignError(form) : ''))
const dateErrorText = computed(() => {
  if (!isNonAnnual.value || !(attempted.value || form.startDate || form.endDate)) return ''
  return schemaDateError(form.startDate ?? '', form.endDate ?? '')
})
const yearDaysErrorText = computed(() => {
  if (!isNonAnnual.value || !(attempted.value || (form.yearDays ?? []).some((y) => y.days > 0))) return ''
  return schemaYearDaysError(form.startDate ?? '', form.endDate ?? '', form.yearDays ?? [])
})
const employeeErrorText = computed(() => (
  isNonAnnual.value && attempted.value ? schemaEmployeesError(form.employeeIds ?? []) : ''
))
const annualErrorCount = computed(() => (isAnnual.value && attempted.value && tierErrorText.value ? 1 : 0))
const nonAnnualErrorCount = computed(() => (
  isNonAnnual.value && attempted.value
    ? [employeeErrorText.value, dateErrorText.value, yearDaysErrorText.value].filter(Boolean).length
    : 0
))
const totalErrorCount = computed(() => annualErrorCount.value + nonAnnualErrorCount.value)

function emptyForm(): LeaveSchemaForm {
  return {
    ...EMPTY_FORM,
    tiers: [{ minYears: 0, days: 5 }],
    employeeIds: [],
    startDate: '',
    endDate: '',
    yearDays: [],
    deptIds: [],
    userIds: [],
    roleIds: [],
  }
}

/** 起止日期变化后重建年度天数输入 (保留同年已填值; 新年度默认 0) */
function syncYearDays(): void {
  const years = schemaYearsOf(form.startDate ?? '', form.endDate ?? '')
  const old = new Map((form.yearDays ?? []).map((y) => [y.year, y.days]))
  form.yearDays = years.map((year) => ({ year, days: old.get(year) ?? 0 }))
}

function clearAssign(): void {
  form.deptIds = []
  form.userIds = []
  form.roleIds = []
}

/** 候选台账打开即拉 (同规章制度分配): 组织树/人员/启用角色映射 */
function loadAssignRefs(): Promise<void> {
  return Promise.all([
    ensureOrgBoot().catch(() => {}),
    ensurePersonBoot().catch(() => {}),
    loadKbfileAssignOptions().catch(() => {}),
  ]).then(() => {})
}

let loadToken = 0
/** 打开即重置 + 回填 (每次打开重拉假种/员工候选; 年假适用范围异步展开回填) */
useResetOnOpen(open, () => {
  attempted.value = false
  const row = props.editRow
  const token = ++loadToken
  void loadLeaveTypes().catch(() => {})
  void loadAttendanceEmployees().catch(() => {})
  if (row) {
    Object.assign(form, {
      id: row.id,
      leaveType: row.leaveType,
      name: row.name,
      expiryMode: row.expiryMode,
      autoGrant: row.autoGrant,
      tiers: row.seniorityTiers.map((t) => ({ minYears: t.minYears, days: t.days })),
      employeeIds: [...(row.employeeIds ?? [])],
      startDate: row.startDate ?? '',
      endDate: row.endDate ?? '',
      yearDays: (row.yearDays ?? []).map((y) => ({ ...y })),
      priority: row.priority,
      enabled: row.enabled,
      deptIds: [...(row.assign?.deptIds ?? [])],
      userIds: [...(row.assign?.userIds ?? [])],
      roleIds: [...(row.assign?.roleIds ?? [])],
    })
    syncYearDays()
  } else {
    Object.assign(form, emptyForm())
  }
  void loadAssignRefs().then(() => {
    if (!open.value || token !== loadToken) return
    refill(() => {
      if (!row) {
        if (form.leaveType === LEAVE_CODES.annual && !form.deptIds?.length) {
          form.deptIds = deptTreeIds(ORG_DEPT_TREE)
        }
        return
      }
      if (row.leaveType !== LEAVE_CODES.annual) return
      const enabled = new Set(KBFILE_ASSIGN_ROLES.map((x) => x.id))
      const expanded = expandDeptIds(row.assign?.deptIds ?? [])
      form.deptIds = [...new Set([...(row.assign?.deptIds ?? []), ...expanded])]
      form.roleIds = (row.assign?.roleIds ?? []).filter((id) => enabled.has(id))
      form.userIds = [...(row.assign?.userIds ?? [])]
    })
  })
})

/** 只对年假生效: 切到非年假即隐藏并清空; 新增默认全选全部部门, 编辑回填原值不自动改选 */
watch(() => form.leaveType, (v) => {
  if (v !== LEAVE_CODES.annual) {
    clearAssign()
    return
  }
  if (!props.editRow?.id && !form.deptIds?.length) form.deptIds = deptTreeIds(ORG_DEPT_TREE)
})

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 假种数字 code String 入 / numOrNull 出桥接,
// 头部 v:'0' 即原「（选择假种）」空值槽; 非年假有效期模式只留「起止日期」一项
const leaveTypeSelectOpts = computed(() => [
  { v: '0', t: '（选择假种）' },
  ...typeOptions.value.map((t) => ({ v: String(t.code), t: t.label })),
])
const expiryModeOptions = computed(() => (isNonAnnual.value
  ? expiryModeOpts.filter((o) => o.v === String(EXPIRY_MODES.dateRange))
  : expiryModeOpts.filter((o) => o.v !== String(EXPIRY_MODES.dateRange))))

function onLeaveType(v: string): void {
  form.leaveType = numOrNull(v)
  attempted.value = false
  if (isAnnualLeaveCode(form.leaveType)) {
    form.expiryMode = EXPIRY_MODES.naturalYear
    if (!form.tiers.length) form.tiers = [{ minYears: 0, days: 5 }]
    form.employeeIds = []
    form.startDate = ''
    form.endDate = ''
    form.yearDays = []
  } else if (form.leaveType) {
    form.expiryMode = EXPIRY_MODES.dateRange
    form.autoGrant = false
    syncYearDays()
  }
}
function onExpiryMode(v: string): void { form.expiryMode = numOrNull(v) }
function onStartDate(v: string): void { form.startDate = v; syncYearDays() }
function onEndDate(v: string): void { form.endDate = v; syncYearDays() }

/** 员工候选 = 在职员工; 编辑时保留已选但已离职的员工 (名称取行上 employeeNames) */
const employeeOptions = computed(() => {
  const list = ATT_EMPLOYEES.filter((e) => onDuty(e.workStatus)).map(attendancePersonOption)
  const seen = new Set(list.map((o) => o.v))
  const row = props.editRow
  if (row && !isAnnualLeaveCode(row.leaveType)) {
    ;(row.employeeIds ?? []).forEach((id, i) => {
      if (!seen.has(id)) {
        seen.add(id)
        const name = (row.employeeNames ?? [])[i] || id
        list.push({ v: id, t: name, name, detail: name })
      }
    })
  }
  for (const id of form.employeeIds ?? []) {
    if (!seen.has(id)) {
      seen.add(id)
      list.push({ v: id, t: id, name: id, detail: id })
    }
  }
  return list
})

/** 加一档: 年资默认接着上一档 +1 (首档 0 = 入职即有), 天数留 1 待填 */
function addTier(): void {
  const last = form.tiers[form.tiers.length - 1]
  form.tiers.push({ minYears: (last ? last.minYears : -1) + 1, days: 1 })
}

function removeTier(i: number): void {
  form.tiers.splice(i, 1)
}

async function save(): Promise<void> {
  if (busy.value) return
  if (isAnnual.value) {
    if (tierErrorText.value) { attempted.value = true; return } // 行内红字已指出问题, 不弹 toast
  } else if (isNonAnnual.value) {
    if (assignErrorText.value) { attempted.value = true; return }
  }
  if (!isAnnual.value) clearAssign()
  busy.value = true
  if (await submitWithToast(() => saveLeaveSchema({ ...form }), '假期方案已保存')) {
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
    :title="editRow ? '编辑假期方案' : '新增假期方案'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="space-y-3">
      <OaModalCard title="基础信息">
        <div class="space-y-3.5">
          <div class="grid grid-cols-2 gap-3">
            <OaFormField
              label="假种"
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
            <OaFormField
              label="有效期模式"
              required
            >
              <OaSelect
                class="w-full"
                size="md"
                :options="expiryModeOptions"
                :model-value="String(form.expiryMode ?? '')"
                @update:model-value="onExpiryMode"
              />
            </OaFormField>
          </div>
          <OaFormField
            label="方案名称"
            required
          >
            <input
              v-model="form.name"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
              :placeholder="isNonAnnual ? '如：婚假方案' : '如：年假标准方案'"
            >
          </OaFormField>
          <div class="grid grid-cols-2 gap-3">
            <OaFormField label="优先级">
              <input
                v-model.number="form.priority"
                class="inp h-9 w-full text-[13px]"
                type="number"
                placeholder="如 100"
              >
            </OaFormField>
          </div>
          <div class="space-y-2 pt-0.5">
            <label
              v-if="isAnnual"
              class="flex cursor-pointer items-center gap-2 text-[13px] text-ink"
            >
              <input
                v-model="form.autoGrant"
                type="checkbox"
                class="h-4 w-4 accent-accent"
              >
              到期自动发放（勾上则有效期切换时系统自动按档重授）
            </label>
            <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
              <input
                v-model="form.enabled"
                type="checkbox"
                class="h-4 w-4 accent-accent"
              >
              启用该方案
            </label>
          </div>
        </div>
      </OaModalCard>

      <!-- 非年假: 员工多选 + 假期起止日期 + 按年度天数 (跨年分年填) -->
      <OaModalCard
        v-if="isNonAnnual"
        title="员工与假期天数"
        :error-count="nonAnnualErrorCount"
      >
        <div class="space-y-3.5">
          <OaFormField
            label="分配员工"
            required
            :error="employeeErrorText"
          >
            <MultiSelect
              v-model="form.employeeIds"
              class="w-full"
              :options="employeeOptions"
              :single-line="false"
              placeholder="搜索并选择员工，可多选"
              empty-text="没有可选的在职员工"
            />
          </OaFormField>
          <div>
            <div class="grid grid-cols-2 gap-3">
              <OaFormField
                label="假期开始时间"
                required
              >
                <OaDateField
                  :model-value="form.startDate ?? ''"
                  class="h-9 w-full text-[13px]"
                  @update:model-value="onStartDate"
                />
              </OaFormField>
              <OaFormField
                label="假期结束时间"
                required
              >
                <OaDateField
                  :model-value="form.endDate ?? ''"
                  class="h-9 w-full text-[13px]"
                  @update:model-value="onEndDate"
                />
              </OaFormField>
            </div>
            <p
              v-if="dateErrorText"
              class="mt-1.5 text-[11.5px] text-down"
            >
              {{ dateErrorText }}
            </p>
          </div>
          <OaFormField
            label="假期天数"
            required
            :error="yearDaysErrorText"
          >
            <p
              v-if="!(form.yearDays ?? []).length"
              class="text-[11.5px] text-ink-3"
            >
              尚未选择假期起止日期
            </p>
            <div
              v-else
              class="space-y-1.5"
            >
              <div
                v-for="yd in form.yearDays"
                :key="yd.year"
                class="flex items-center gap-2"
              >
                <span
                  v-if="(form.yearDays ?? []).length > 1"
                  class="shrink-0 text-[12px] text-ink-3"
                >{{ yd.year }} 年</span>
                <input
                  v-model.number="yd.days"
                  class="inp h-8 iw-s text-[13px]"
                  type="number"
                  min="0"
                  max="366"
                  step="0.5"
                  aria-label="假期天数"
                >
                <span class="shrink-0 text-[12px] text-ink-3">天</span>
              </div>
            </div>
          </OaFormField>
        </div>
      </OaModalCard>

      <!-- 年假: 年资档行编辑器 (满 X 年 → Y 天) -->
      <OaModalCard
        v-if="isAnnual"
        title="年资档与规则"
        :error-count="annualErrorCount"
      >
        <OaFormField
          label="年资档"
          required
          :error="tierErrorText"
        >
          <div class="space-y-1.5">
            <div
              v-for="(t, i) in form.tiers"
              :key="i"
              class="flex items-center gap-2"
            >
              <span class="shrink-0 text-[12px] text-ink-3">满</span>
              <input
                v-model.number="t.minYears"
                class="inp h-8 iw-s text-[13px]"
                type="number"
                min="0"
                aria-label="年资年限"
              >
              <span class="shrink-0 text-[12px] text-ink-3">年</span>
              <input
                v-model.number="t.days"
                class="inp h-8 iw-s text-[13px]"
                type="number"
                min="0.5"
                step="0.5"
                aria-label="授予天数"
              >
              <span class="shrink-0 text-[12px] text-ink-3">天</span>
              <button
                v-oa-tip="'删除该档'"
                class="icon-btn shrink-0"
                @click="removeTier(i)"
              >
                <X class="h-3.5 w-3.5" />
              </button>
            </div>
          </div>
          <button
            class="btn ghost sm mt-1.5"
            @click="addTier"
          >
            <Plus class="mr-1 h-3.5 w-3.5" />加一档
          </button>
        </OaFormField>
      </OaModalCard>

      <!-- 年假方案适用范围 (仅年假显示; 全空 = 全员适用; 同规章制度分配三维) -->
      <OaModalCard
        v-if="isAnnual"
        title="适用范围"
      >
        <p class="mb-2 text-[11.5px] leading-[1.6] text-ink-3">
          仅年假自动配给生效；已选部门（含下级）、角色、员工须同时满足；全部不选时全员适用
        </p>
        <KbFileAssignFields
          v-model:dept-ids="form.deptIds"
          v-model:role-ids="form.roleIds"
          v-model:user-ids="form.userIds"
          :nodes="ORG_DEPT_TREE"
          empty-text="组织架构为空，暂无可选部门"
        />
      </OaModalCard>
    </div>
    <template
      v-if="totalErrorCount > 0"
      #footer-hint
    >
      <span class="text-[12px] text-down">尚有 {{ totalErrorCount }} 处必填或格式校验未通过</span>
    </template>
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