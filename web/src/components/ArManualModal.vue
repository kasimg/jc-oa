<script setup lang="ts">
// AR 手动整理与录入 (2026-10-14 自 views/ar/index.vue 抽出, A4 巨页拆分): 商务整理结算单并录入, 区别于 AP 的系统自动汇总
import { computed, ref, watch } from 'vue'
import { Plus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { CUSTOMERS } from '@/data/customers'
import { PROJECTS } from '@/data/projects'
import { custOptionText } from '@/biz/customers'
import { projOptionText } from '@/biz/proj'
import { arManualEntry } from '@/data/receivables'
import { toast } from '@/stores/toast'
import { useDialogForm } from '@/composables/useDialogForm'

const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ done: [] }>()

const mCustomer = ref('')
const mProj = ref('')
const mAmount = ref('')
const mInvoice = ref('')
const mDue = ref('')
const mRemark = ref('')
const fErr = ref<Record<string, string>>({})
const { isDirty } = useFormDirty(() => ({
  mCustomer: mCustomer.value,
  mProj: mProj.value,
  mAmount: mAmount.value,
  mInvoice: mInvoice.value,
  mDue: mDue.value,
  mRemark: mRemark.value,
}), open)
const {
  err: mErr, saving: mSaving, run: doManual, reset: mReset,
} = useDialogForm({
  validate: () => {
    fErr.value = {}
    if (!mCustomer.value) { fErr.value.customer = '请选择客户'; return '请选择客户' }
    if (!mProj.value) { fErr.value.proj = '请选择关联项目'; return '请选择关联项目' }
    if (!(Number(mAmount.value) > 0)) { fErr.value.amount = '请填写金额'; return '请填写金额' }
    if (!mDue.value) {
      fErr.value.due = '约定回款日必填 —— 没有它, 超期判定与催收都跑不起来'
      return fErr.value.due
    }
    return ''
  },
  act: async () => {
    try {
      await arManualEntry({ customer: mCustomer.value, proj: mProj.value, amount: Number(mAmount.value), invoice: mInvoice.value.trim(), due: mDue.value, remark: mRemark.value.trim() })
    } catch (e) {
      toast(e instanceof Error ? e.message : String(e), 'err')
      throw e
    }
  },
  after: () => {
    toast('已录入')
    open.value = false
    emit('done')
  },
})
/** 客户选项 (通用单选下拉 OaSelect): 空值槽 = （请选择）, 标签照原 select 词面 客户名（客户id） */
const customerOptions = computed(() => [
  { v: '', t: '（请选择）' },
  ...CUSTOMERS.map((c) => ({ v: c.id, t: custOptionText(c) })),
])
/** 关联项目选项: 按所选客户过滤 (H6 computed), 空值词面随是否已选客户切换 */
const projOptions = computed(() => [
  { v: '', t: mCustomer.value ? '（请选择）' : '（请先选客户）' },
  ...PROJECTS.filter((p) => p.customer === mCustomer.value).map((p) => ({ v: p.id, t: projOptionText(p) })),
])
/** 切客户即清空关联项目 (原 select @change 联动口径, OaSelect 走 update 事件) */
function onMCustomer(v: string): void {
  mCustomer.value = v
  mProj.value = ''
}
// 对应合同节点: 原生 disabled select 仅一项恒显, 换装用固定 model-value 照搬词面 (合同联动未接)
const noContractOpts = [{ v: '（不挂合同）', t: '（不挂合同）' }]
watch(open, (o) => {
  if (!o) return
  mCustomer.value = ''
  mProj.value = ''
  mAmount.value = ''
  mInvoice.value = ''
  mDue.value = ''
  mRemark.value = ''
  fErr.value = {}
  mReset()
})
</script>

<template>
  <Drawer
    :open="open"
    title="AR 手动整理与录入"
    module="finance"
    :dirty="isDirty"
    :busy="mSaving"
    @close="open = false"
  >
    <OaModalCard>
      <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
        <OaFormField
          label="客户"
          required
          :error="fErr.customer"
        >
          <OaSelect
            :model-value="mCustomer"
            class="w-full"
            size="md"
            :options="customerOptions"
            placeholder="（请选择）"
            @update:model-value="onMCustomer"
          />
        </OaFormField>
        <OaFormField
          label="关联项目"
          required
          :error="fErr.proj"
        >
          <OaSelect
            v-model="mProj"
            class="w-full"
            size="md"
            :options="projOptions"
            :placeholder="mCustomer ? '（请选择）' : '（请选择客户）'"
          />
        </OaFormField>
        <OaFormField
          label="金额（元）"
          required
          :error="fErr.amount"
        >
          <input
            v-model="mAmount"
            type="number"
            min="0.01"
            step="0.01"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField label="关联发票号">
          <input
            v-model="mInvoice"
            class="inp h-9 w-full text-[13px]"
            placeholder="如 25********06"
          >
        </OaFormField>
        <OaFormField
          label="约定回款日"
          required
          :error="fErr.due"
        >
          <OaDateField
            v-model="mDue"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField
          label="对应合同节点"
          span="full"
        >
          <!-- 原生 disabled select 仅一项恒显「（不挂合同）」, 换装以固定 model-value 照搬 -->
          <OaSelect
            class="w-full"
            size="md"
            disabled
            :options="noContractOpts"
            model-value="（不挂合同）"
          />
        </OaFormField>
        <OaFormField
          label="备注"
          span="full"
        >
          <OaTextarea
            v-model="mRemark"
            placeholder="可不填"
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
          :disabled="mSaving"
          @click="doManual"
        >
          <Plus class="h-3.5 w-3.5" /> 录入
        </button>
      </div>
    </template>
    <template
      v-if="mErr"
      #footer-hint
    >
      <span class="text-down">{{ mErr }}</span>
    </template>
  </Drawer>
</template>
