<script setup lang="ts">
// 离职结算登记弹窗 (刀2; 抄 coding-write-modal 模板): 员工唯一, 结算日 ≥ 入职日闸在后端
// (SAL-1064/1065 原句上屏); 离职日期登记手填 (离职单联动回写在刀10 人事侧); 应结总额人工核定。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { SAL_EMPLOYEES } from '@/data/payroll'
import { savePayrollSettlement, type PayrollSettlementForm, type PayrollSettlementRow } from '@/data/payrollArchive'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ editRow?: PayrollSettlementRow | null }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive<PayrollSettlementForm>({
  id: '', employeeId: '', settlementDate: '', leaveDate: '', totalAmount: 0, remark: '',
})
const { isDirty } = useFormDirty(form, open)

// 员工下拉换装 OaSelect: 空值槽词面照原「选择员工」; 编辑态锁死员工 (:disabled 照搬, 行为零变化)
const employeeOpts = computed(() => [
  { v: '', t: '选择员工' },
  ...SAL_EMPLOYEES.map((e) => ({ v: e.id, t: e.name })),
])

watch([open, () => props.editRow], ([o]) => {
  if (!o) return
  const row = props.editRow
  Object.assign(form, {
    id: row?.id ?? '',
    employeeId: row?.employeeId ?? '',
    settlementDate: row?.settlementDate ?? '',
    leaveDate: row?.leaveDate ?? '',
    totalAmount: row?.totalAmount ?? 0,
    remark: row?.remark ?? '',
  })
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '结算单已保存' : '结算单已登记'
  if (await submitWithToast(() => savePayrollSettlement({ ...form }), okMsg)) {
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
    module="finance"
    :title="form.id ? '编辑离职结算' : '登记离职结算'"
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
          <OaSelect
            v-model="form.employeeId"
            class="w-full"
            size="md"
            :options="employeeOpts"
            :disabled="!!form.id"
          />
        </OaFormField>
        <div class="grid grid-cols-2 gap-3">
          <OaFormField
            label="薪资结算日"
            required
          >
            <OaDateField
              v-model="form.settlementDate"
              class="h-9 w-full text-[13px]"
            />
          </OaFormField>
          <OaFormField label="离职日期">
            <OaDateField
              v-model="form.leaveDate"
              class="h-9 w-full text-[13px]"
            />
          </OaFormField>
        </div>
        <OaFormField label="应结总额（元）">
          <input
            v-model.number="form.totalAmount"
            type="number"
            min="0"
            step="100"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField label="备注">
          <input
            v-model="form.remark"
            maxlength="200"
            class="inp h-9 w-full text-[13px]"
          >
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
