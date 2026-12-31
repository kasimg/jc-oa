<script setup lang="ts">
// 仅备案直录抽屉（权限 baseoperating.expense；金额单列，不进入 AP 与付款差额）
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import type { AttachFile } from '@/biz/attach'
import { parseDec } from '@/biz/decimal'
import AttachPicker from '@/components/AttachPicker.vue'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import {
  EXPENSE_CATEGORIES,
  createFilingExpense,
  loadExpenseCategories,
  updateFilingExpense,
  type BaseExpenseRow,
} from '@/data/baseOperatingExpense'
import { submitWithToast } from '@/stores/toast'
import { domainOn } from '@/utils/apiDomains'
import { todayText } from '@/utils/format'

const props = defineProps<{
  baseId: string
  baseName: string
  editRow?: BaseExpenseRow | null
}>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ saved: [] }>()

const apiOn = domainOn('baseOperating')
const busy = ref(false)
const monthEdited = ref(false)

const form = reactive({
  categoryId: '',
  amount: '',
  occurredOn: '',
  attributionMonth: '',
  reason: '',
  editReason: '',
})
const attachments = ref<AttachFile[]>([])
const { isDirty } = useFormDirty(() => ({ form, attachments: attachments.value }), open)

const isEdit = computed(() => props.editRow != null)

const categoryOptions = computed(() => {
  const curId = form.categoryId
  const list = EXPENSE_CATEGORIES.filter((c) => c.enabled || c.id === curId)
  return list.map((c) => ({
    v: c.id,
    t: c.enabled ? c.name : `${c.name}（已停用）`,
  }))
})

useResetOnOpen(open, () => {
  const row = props.editRow
  if (row) {
    Object.assign(form, {
      categoryId: row.categoryId,
      amount: row.amount,
      occurredOn: row.occurredOn,
      attributionMonth: row.attributionMonth,
      reason: row.reason,
      editReason: '',
    })
    attachments.value = row.attachments.map((a) => ({ ...a }))
    monthEdited.value = true
  } else {
    const today = todayText()
    Object.assign(form, {
      categoryId: '',
      amount: '',
      occurredOn: today,
      attributionMonth: today.slice(0, 7),
      reason: '',
      editReason: '',
    })
    attachments.value = []
    monthEdited.value = false
  }
})

watch(open, (v) => {
  if (!v) return
  void loadExpenseCategories(true).catch(() => {})
})

watch(() => form.occurredOn, (val) => {
  if (!monthEdited.value && val && val.length >= 7) {
    form.attributionMonth = val.slice(0, 7)
  }
})

function onMonthInput(ev: Event): void {
  monthEdited.value = true
  form.attributionMonth = (ev.target as HTMLInputElement).value
}

async function submit(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const ok = await submitWithToast(async () => {
    if (!props.baseId) throw new Error('请先选择基地')
    if (!form.categoryId) throw new Error('请选择支出分类')
    const dec = parseDec(form.amount)
    if (!dec || dec.int <= 0n) throw new Error('支出金额须大于 0')
    if (!form.occurredOn) throw new Error('请选择发生日期')
    if (!form.reason.trim()) throw new Error('请填写支出事由')
    if (isEdit.value && props.editRow) {
      await updateFilingExpense({
        id: props.editRow.id,
        categoryId: form.categoryId,
        amount: form.amount,
        occurredOn: form.occurredOn,
        attributionMonth: form.attributionMonth,
        reason: form.reason,
        editReason: form.editReason,
        attachments: attachments.value,
      })
    } else {
      await createFilingExpense({
        baseId: props.baseId,
        categoryId: form.categoryId,
        amount: form.amount,
        occurredOn: form.occurredOn,
        attributionMonth: form.attributionMonth,
        reason: form.reason,
        attachments: attachments.value,
      })
    }
  }, isEdit.value ? '仅备案支出已更新' : '仅备案支出已登记')
  busy.value = false
  if (ok) {
    emit('saved')
    open.value = false
  }
}
</script>

<template>
  <Drawer
    v-model:open="open"
    size="sm"
    :title="isEdit ? '修改仅备案支出' : '登记仅备案支出'"
    :dirty="isDirty"
    :busy="busy"
  >
    <template #subtitle>
      已付费用仅做备案直录，金额单列，不计入需付款审批额、累计净实付或财务 AP。
    </template>

    <OaModalCard>
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="所属基地"
          span="full"
        >
          <input
            class="inp h-9 w-full bg-panel-2/60 text-[13px] text-ink-2"
            :value="baseName"
            disabled
          >
        </OaFormField>

        <OaFormField
          label="支出分类"
          required
          span="full"
        >
          <OaSelect
            v-model="form.categoryId"
            class="w-full"
            size="md"
            placeholder="请选择支出分类"
            :options="categoryOptions"
          />
        </OaFormField>

        <OaFormField
          label="金额（元）"
          required
        >
          <input
            v-model="form.amount"
            class="inp h-9 w-full text-[13px]"
            type="number"
            step="0.01"
            min="0.01"
            placeholder="0.00"
          >
        </OaFormField>
        <OaFormField
          label="发生日期"
          required
        >
          <OaDateField
            v-model="form.occurredOn"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>

        <OaFormField
          label="费用归属月（yyyy-MM）"
          span="full"
        >
          <input
            :value="form.attributionMonth"
            class="inp h-9 w-full text-[13px]"
            maxlength="7"
            placeholder="留空默认取发生日期所在月份"
            @input="onMonthInput"
          >
        </OaFormField>

        <OaFormField
          label="事由"
          required
          span="full"
        >
          <OaTextarea
            v-model="form.reason"
            maxlength="500"
            placeholder="请填写已付费用事由"
          />
        </OaFormField>

        <OaFormField
          v-if="isEdit"
          label="修改原因（记入留痕）"
          span="full"
        >
          <input
            v-model="form.editReason"
            class="inp h-9 w-full text-[13px]"
            maxlength="255"
            placeholder="选填修改原因，留空沿用事由"
          >
        </OaFormField>

        <div class="col-span-full">
          <AttachPicker
            v-model="attachments"
            :api-on="apiOn"
            biz="approval"
            :limit="10"
            label="凭证附件（可空，至多 10 个）"
          />
        </div>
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
          @click="submit"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存备案' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
