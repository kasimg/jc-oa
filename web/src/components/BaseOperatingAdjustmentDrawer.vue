<script setup lang="ts">
// 基地经营微调追加抽屉（权限 baseoperating.expense；append-only 正负微调 + 必填原因，绝不改财务原单）
import { computed, reactive, ref, watch } from 'vue'
import { Plus, X } from 'lucide-vue-next'
import { parseDec } from '@/biz/decimal'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { OPERATING_BASES } from '@/data/baseOperating'
import { EXPENSE_CATEGORIES, loadExpenseCategories } from '@/data/baseOperatingExpense'
import { createOperatingAdjustment } from '@/data/baseOperatingLedger'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  defaultBaseId: string
}>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ saved: [] }>()

const busy = ref(false)
const form = reactive({
  baseId: '',
  attributionMonth: '',
  categoryId: '',
  amount: '',
  reason: '',
})
const { isDirty } = useFormDirty(form, open)

const baseOptions = computed(() =>
  OPERATING_BASES.map((b) => ({ v: b.id, t: `${b.baseName}（${b.code}）` })),
)
const categoryOptions = computed(() =>
  EXPENSE_CATEGORIES.filter((c) => c.enabled).map((c) => ({ v: c.id, t: c.name })),
)

useResetOnOpen(open, () => {
  Object.assign(form, {
    baseId: props.defaultBaseId || OPERATING_BASES[0]?.id || '',
    attributionMonth: todayText().slice(0, 7),
    categoryId: '',
    amount: '',
    reason: '',
  })
})

watch(open, (v) => {
  if (!v) return
  void loadExpenseCategories(false).catch(() => {})
})

async function submit(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const ok = await submitWithToast(async () => {
    if (!form.baseId) throw new Error('请选择基地')
    if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(form.attributionMonth.trim())) {
      throw new Error('归属月格式须为 yyyy-MM')
    }
    if (!form.categoryId) throw new Error('请选择支出分类')
    const dec = parseDec(form.amount)
    if (!dec || dec.int === 0n) throw new Error('微调金额须为非零正负数值')
    if (!form.reason.trim()) throw new Error('请填写经营微调原因')
    await createOperatingAdjustment({
      baseId: form.baseId,
      attributionMonth: form.attributionMonth,
      categoryId: form.categoryId,
      amount: form.amount,
      reason: form.reason,
    })
  }, '已追加经营微调')
  busy.value = false
  if (ok) {
    open.value = false
    emit('saved')
  }
}
</script>

<template>
  <Drawer
    v-model:open="open"
    size="sm"
    title="追加经营微调"
    :dirty="isDirty"
    :busy="busy"
  >
    <template #subtitle>
      按「基地 × 归属月 × 支出分类」账外正负冲调（如剔除挂靠人员社保），只追加不覆盖原单与流水
    </template>

    <OaModalCard
      tone="accent"
      body-class="px-3.5 py-2.5 text-[12px] text-ink-2"
    >
      经营微调记录一旦追加即固化留痕，不可修改或删除；绝不会改写任何基地支出审批原单金额或财务实付流水。
    </OaModalCard>

    <OaModalCard>
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="所属基地"
          required
        >
          <OaSelect
            v-model="form.baseId"
            placeholder="选择基地"
            :options="baseOptions"
          />
        </OaFormField>
        <OaFormField
          label="归属月"
          required
        >
          <input
            v-model="form.attributionMonth"
            class="input w-full tabular-nums"
            placeholder="yyyy-MM"
            maxlength="7"
          >
        </OaFormField>
        <OaFormField
          label="支出分类"
          required
        >
          <OaSelect
            v-model="form.categoryId"
            placeholder="选择分类"
            :options="categoryOptions"
          />
        </OaFormField>
        <OaFormField
          label="微调金额（元，支持正负）"
          required
        >
          <input
            v-model="form.amount"
            class="input w-full tabular-nums"
            placeholder="如 -1500.00 或 300.00"
          >
        </OaFormField>
        <OaFormField
          label="微调原因"
          required
          span="full"
        >
          <OaTextarea
            v-model="form.reason"
            :rows="3"
            placeholder="必填：说明微调依据（如剔除挂靠人员社保、补计跨期费用分摊）"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          :disabled="busy"
          @click="open = false"
        >
          <X class="mr-1 h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="submit"
        >
          <Plus class="mr-1 h-3.5 w-3.5" /> 追加微调
        </button>
      </div>
    </template>
  </Drawer>
</template>
