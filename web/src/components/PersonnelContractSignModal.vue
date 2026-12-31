<script setup lang="ts">
// 签订合同弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 结束日口径按类型走 (无固定期限禁带 / 任务期限可空 / 其余必填), 前端只做展示联动;
// 类型适配用工性质、编号唯一、员工在职等拒因一律以后端 CTR-1xxx 原句为准。
import { computed, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { fetchEmployeeOptions, type EmployeeOption } from '@/data/personnel'
import {
  CONTRACT_COMPANIES, CONTRACT_TYPES, contractEndRequirement, ensureContractBoot, signContract,
  type ContractSignForm,
} from '@/data/personnelContract'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 从未签员工行进入时预选员工; 空串 = 不预选 */
  presetEmployeeId?: string
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const employees = ref<EmployeeOption[]>([])
const employeesLoading = ref(false)
/** 员工单选挂 OaSelect: 空值槽词面照原占位 (加载中…/请选择员工), 其余 值=id/标签=姓名 (H6: 映射走 computed) */
const employeeSelectOptions = computed(() => [
  { v: '', t: employeesLoading.value ? '加载中…' : '请选择员工' },
  ...employees.value.map((e) => ({ v: e.id, t: e.name })),
])
/** 合同类型/签约主体下拉换装 OaSelect (2026-11-05 全仓统一刀): 头部空值槽词面照原 option,
 *  候选走 computed —— 常量随 boot 异步灌入, 一次性求值会冻结成空候选 */
const typeSelectOptions = computed(() => [
  { v: '', t: '请选择类型' },
  ...CONTRACT_TYPES.map((t) => ({ v: t.id, t: t.title })),
])
const companySelectOptions = computed(() => [
  { v: '', t: '请选择主体' },
  ...CONTRACT_COMPANIES.map((c) => ({ v: c.id, t: c.name })),
])

function emptyForm(): ContractSignForm {
  return {
    employeeId: '',
    contractTypeId: '',
    contractCompanyId: '',
    contractNo: '',
    startDate: todayText(),
    endDate: '',
    termYear: null,
    signDate: todayText(),
    remark: '',
  }
}

const form = reactive<ContractSignForm>(emptyForm())
const { isDirty } = useFormDirty(form, open)

const selectedType = computed(() => CONTRACT_TYPES.find((t) => t.id === form.contractTypeId) ?? null)
const endRequirement = computed(() => contractEndRequirement(selectedType.value?.typeNumber ?? null))

async function loadEmployees(): Promise<void> {
  if (employees.value.length || employeesLoading.value) return
  employeesLoading.value = true
  try {
    employees.value = await fetchEmployeeOptions()
  } finally {
    employeesLoading.value = false
  }
}

watch(open, (v) => {
  if (!v) return
  Object.assign(form, emptyForm(), { employeeId: props.presetEmployeeId || '' })
  void ensureContractBoot()
  loadEmployees().catch(() => {
    // 员工下拉是读面, 失败不拦签订 (手输不了的场景极少); 重开弹窗再试
    employees.value = []
  })
}, { immediate: true })

watch(() => form.contractTypeId, () => {
  if (endRequirement.value === 'forbidden') form.endDate = ''
})

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  if (await submitWithToast(() => signContract({ ...form }), '合同已签订')) {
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
    title="签订合同"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="space-y-2.5">
      <OaModalCard title="签约信息">
        <div class="space-y-3.5">
          <OaFormField
            label="员工"
            required
          >
            <OaSelect
              v-model="form.employeeId"
              class="w-full"
              size="md"
              :options="employeeSelectOptions"
            />
          </OaFormField>
          <div class="grid grid-cols-2 gap-3">
            <OaFormField
              label="合同类型"
              required
            >
              <OaSelect
                v-model="form.contractTypeId"
                class="w-full"
                size="md"
                :options="typeSelectOptions"
              />
            </OaFormField>
            <OaFormField
              label="签约主体"
              required
            >
              <OaSelect
                v-model="form.contractCompanyId"
                class="w-full"
                size="md"
                :options="companySelectOptions"
              />
            </OaFormField>
          </div>
          <OaFormField
            label="合同编号"
            required
          >
            <input
              v-model="form.contractNo"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
              placeholder="如 HT-2026-001"
            >
          </OaFormField>
        </div>
      </OaModalCard>
      <OaModalCard title="期限与备注">
        <div class="space-y-3.5">
          <div class="grid grid-cols-2 gap-3">
            <OaFormField
              label="开始日期"
              required
            >
              <OaDateField
                v-model="form.startDate"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
            <OaFormField label="结束日期">
              <OaDateField
                v-model="form.endDate"
                class="h-9 w-full text-[13px]"
                :disabled="endRequirement === 'forbidden'"
              />
            </OaFormField>
          </div>
          <div class="grid grid-cols-2 gap-3">
            <OaFormField label="合同年限">
              <input
                v-model.number="form.termYear"
                class="inp h-9 w-full text-[13px]"
                type="number"
                min="0"
                placeholder="选填，单位年"
              >
            </OaFormField>
            <OaFormField label="签订日期">
              <OaDateField
                v-model="form.signDate"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
          </div>
          <OaFormField label="备注">
            <OaTextarea
              v-model="form.remark"
              maxlength="500"
            />
          </OaFormField>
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
          <Check class="h-3.5 w-3.5" /> {{ busy ? '签订中…' : '确认签订' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
