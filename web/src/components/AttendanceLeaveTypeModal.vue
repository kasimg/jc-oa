<script setup lang="ts">
// 假种字典新增/编辑弹窗 — 照 coding-write-modal 钦定壳 (抄 AttendanceBalanceModal 骨架)
// 码位 V146 换轨 1~14 (5 年假 / 6 调休假是额度种), code 即 upsert 主键: 编辑锁码 (改码 = 另建一种)。
// 码位值域/名称必填由 data 层薄预检, 后端在用闸等拒因信封原句上屏; 色点 (color) 本期不出编辑 (划界:
// 原站色点未复刻), 编辑时原值透传。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  LEAVE_CODE_MAX, LEAVE_MIN_MINUTES_MAX, MINUTE_BASED_LEAVE_CODES, buildLeaveRuleExt,
  emptyLeaveRuleFields, parseLeaveRuleExt, saveLeaveType,
  type LeaveRuleFields, type LeaveTypeForm, type LeaveTypeRow,
} from '@/data/leave'
import { attendanceLeaveUnitOpts as unitSelectOpts } from '@/data/filters/attendance'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 编辑目标行 (null = 新增); 打开时预填表单 */
  editRow?: LeaveTypeRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const form = reactive<LeaveTypeForm>({
  code: 0,
  name: '',
  hasSalary: true,
  hasBalance: false,
  unit: 1,
  color: '',
  sortOrder: 0,
  isDefault: false,
  enabled: true,
  minMinutes: 30,
  ruleExt: '',
})
/** 规则参数 (V208 ext; 编辑可调项, entitlement 资格标记由种子管理不在此改) */
const ruleFields = reactive<LeaveRuleFields>(emptyLeaveRuleFields())
const { isDirty } = useFormDirty(() => ({ ...form, ruleFields }), open)
/** 分钟口径只对按小时请的假种有意义 (事假/调休假, data 层单源); 其余按天假种走半天档,
 * 界面不再显示误导的分钟数 (V200 文件头), minMinutes 原值透传不动 */
const minuteBased = computed(() => MINUTE_BASED_LEAVE_CODES.includes(form.code))
/** 最小申请单位人类话 (分钟折小时: 60→「1 小时」/90→「1 小时 30 分」; 0 = 不限) —— 配置文案不裸显分钟 (2026-11-05 小时制刀) */
const minMinutesText = computed(() => {
  const m = Number(form.minMinutes) || 0
  if (m <= 0) return '不限（时长任意）'
  const h = Math.floor(m / 60)
  const rest = m % 60
  return h && rest ? `折合 ${h} 小时 ${rest} 分` : h ? `折合 ${h} 小时` : `折合 ${rest} 分钟`
})

// 计量单位下拉换装 OaSelect (2026-11-05 全仓统一刀): 数字 code String 入 / Number 出桥接
// (照 PayrollItemModal), 选项在 data/filters
function onUnit(v: string): void { form.unit = Number(v) }

watch(() => [open.value, props.editRow?.code] as const, ([isOpen, editCode]) => {
  if (!isOpen) return
  const row = props.editRow
  if (editCode && row) {
    Object.assign(form, {
      code: row.code,
      name: row.name,
      hasSalary: row.hasSalary,
      hasBalance: row.hasBalance,
      unit: row.unit,
      color: row.color,
      sortOrder: row.sortOrder,
      isDefault: row.isDefault,
      enabled: row.enabled,
      minMinutes: row.minMinutes,
    })
    Object.assign(ruleFields, parseLeaveRuleExt(row.ruleExt))
  } else {
    Object.assign(form, {
      code: 0,
      name: '',
      hasSalary: true,
      hasBalance: false,
      unit: 1,
      color: '',
      sortOrder: 0,
      isDefault: false,
      enabled: true,
      minMinutes: 30,
      ruleExt: '',
    })
    Object.assign(ruleFields, emptyLeaveRuleFields())
  }
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  if (await submitWithToast(() => saveLeaveType({ ...form, ruleExt: buildLeaveRuleExt(ruleFields) }), '假种已保存')) {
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
    :title="editRow ? '编辑假种' : '新增假种'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="space-y-3">
      <OaModalCard title="基础配置">
        <div class="space-y-3.5">
          <div class="grid grid-cols-2 gap-3">
            <OaFormField
              label="假种代码"
              required
            >
              <input
                v-model.number="form.code"
                class="inp h-9 w-full text-[13px]"
                type="number"
                min="1"
                :max="LEAVE_CODE_MAX"
                :disabled="!!editRow"
                :title="editRow ? '代码是引用键，编辑不可改' : ''"
                placeholder="1~14"
              >
            </OaFormField>
            <OaFormField label="排序值">
              <input
                v-model.number="form.sortOrder"
                class="inp h-9 w-full text-[13px]"
                type="number"
                placeholder="越小越靠前，如 10"
              >
            </OaFormField>
          </div>
          <OaFormField
            label="假种名称"
            required
          >
            <input
              v-model="form.name"
              class="inp h-9 w-full text-[13px]"
              maxlength="20"
              placeholder="如：年假"
            >
          </OaFormField>
          <div class="grid grid-cols-2 gap-3">
            <OaFormField label="计量单位">
              <OaSelect
                class="w-full"
                size="md"
                :options="unitSelectOpts"
                :model-value="String(form.unit)"
                @update:model-value="onUnit"
              />
            </OaFormField>
            <OaFormField
              :label="minuteBased ? '最小申请单位（分钟）' : '最小申请单位'"
              :hint="minuteBased ? `${minMinutesText}；发起时按它的整数倍校验` : ''"
            >
              <input
                v-if="minuteBased"
                v-model.number="form.minMinutes"
                class="inp h-9 w-full text-[13px]"
                type="number"
                min="0"
                :max="LEAVE_MIN_MINUTES_MAX"
                step="5"
                title="下限兼步长：按小时请假时时长须为它的整数倍；0 = 不限"
                placeholder="如 60（1 小时）"
              >
              <!-- 按天假种走上午/下午半天档 (V200 文件头), 分钟口径不适用 —— 只读展示, 库值不动 -->
              <div
                v-else
                v-oa-tip="'按天/半天档申请（0.5 天粒度），不按分钟限制'"
                class="inp flex h-9 w-full items-center text-[13px] text-ink-2"
              >
                按半天（0.5 天）
              </div>
            </OaFormField>
          </div>
          <div class="space-y-2 pt-0.5">
            <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
              <input
                v-model="form.hasSalary"
                type="checkbox"
                class="h-4 w-4 accent-accent"
              >
              带薪（不计薪的假种如事假可不勾）
            </label>
            <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
              <input
                v-model="form.hasBalance"
                type="checkbox"
                class="h-4 w-4 accent-accent"
              >
              额度假种（按年度授予额度、先 grant 后请，如年假/调休假）
            </label>
            <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
              <input
                v-model="form.isDefault"
                type="checkbox"
                class="h-4 w-4 accent-accent"
              >
              默认假种（发起请假未选假种时归因到它）
            </label>
            <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
              <input
                v-model="form.enabled"
                type="checkbox"
                class="h-4 w-4 accent-accent"
              >
              启用（停用后发起请假的下拉不再出现）
            </label>
          </div>
        </div>
      </OaModalCard>

      <OaModalCard title="附件与上限规则">
        <div class="space-y-3.5">
          <div class="grid grid-cols-2 gap-3">
            <OaFormField label="必填附件名">
              <input
                v-model="ruleFields.attachLabel"
                class="inp h-9 w-full text-[13px]"
                maxlength="30"
                placeholder="留空不强制，如：医院证明"
              >
            </OaFormField>
            <OaFormField label="附件触发阈值（天）">
              <input
                v-model.number="ruleFields.attachMinDays"
                class="inp h-9 w-full text-[13px]"
                type="number"
                min="0.5"
                step="0.5"
                title="本单折天达到阈值才必填附件；留空 = 有附件名即恒必填"
                placeholder="如病假 1"
              >
            </OaFormField>
          </div>
          <div class="grid grid-cols-2 gap-3">
            <OaFormField label="每月上限（天）">
              <input
                v-model.number="ruleFields.monthlyCapDays"
                class="inp h-9 w-full text-[13px]"
                type="number"
                min="0.5"
                step="0.5"
                title="自然月内已批+本单不得超过；留空不启用"
                placeholder="如产检假 1"
              >
            </OaFormField>
            <OaFormField label="单笔上限（天）">
              <input
                v-model.number="ruleFields.maxDays"
                class="inp h-9 w-full text-[13px]"
                type="number"
                min="0.5"
                step="0.5"
                title="单笔请假天数上限；留空不启用"
                placeholder="如丧假 6"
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
</template>
