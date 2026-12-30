<script setup lang="ts">
// 审批中心 2140 基地支出终审单付款进度加载壳（申请人或有权限人员可见）
import { ref, watch } from 'vue'
import BaseExpensePaymentProgressBlock from '@/components/BaseExpensePaymentProgressBlock.vue'
import { APPROVAL_STATES } from '@/data/approvalLists'
import {
  BASE_EXPENSE_APPROVAL_FORM_TYPE,
  BASE_OPERATING_API_ON,
  fetchOperatingExpenseDetailByApprovalFormId,
  type BaseExpenseDetail,
} from '@/data/baseOperatingExpense'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  formId: string
  formType: number
  status: number
}>()

const expenseDetail = ref<BaseExpenseDetail | null>(null)
const loading = ref(false)
const loadError = ref('')
const seq = reqSeq()

watch(() => [props.formId, props.formType, props.status] as const, async ([formId, formType, status]) => {
  if (!BASE_OPERATING_API_ON
    || !formId
    || formType !== BASE_EXPENSE_APPROVAL_FORM_TYPE
    || status !== APPROVAL_STATES.approved) {
    expenseDetail.value = null
    loadError.value = ''
    loading.value = false
    return
  }
  const my = seq.next()
  loading.value = true
  loadError.value = ''
  try {
    const exp = await fetchOperatingExpenseDetailByApprovalFormId(formId)
    if (!seq.isLatest(my)) return
    expenseDetail.value = exp
  } catch (e) {
    if (!seq.isLatest(my)) return
    expenseDetail.value = null
    loadError.value = e instanceof Error ? e.message : '读取付款进度失败'
  } finally {
    if (seq.isLatest(my)) {
      loading.value = false
    }
  }
}, { immediate: true })
</script>

<template>
  <BaseExpensePaymentProgressBlock
    v-if="expenseDetail"
    :detail="expenseDetail"
    show-status-badge
  />
  <div
    v-else-if="BASE_OPERATING_API_ON && formType === BASE_EXPENSE_APPROVAL_FORM_TYPE && status === APPROVAL_STATES.approved && (loading || loadError)"
    class="rounded-[10px] border border-line px-4 py-3 text-[12px] text-ink-3"
  >
    {{ loading ? '正在加载基地付款进度…' : loadError }}
  </div>
</template>
