<script setup lang="ts">
// 固定「基地支出申请表」(2140) 发起 / 复制原单重提抽屉：
// 接入现有可配置审批链（ApprovalChainPreview + ApprovalChainPickFields），
// 提交固化全部审批字段快照，终审通过幂等入账并整单冻结。
import { computed, reactive, ref, watch } from 'vue'
import { Send, X } from 'lucide-vue-next'
import type { AttachFile } from '@/biz/attach'
import { parseDec } from '@/biz/decimal'
import ApprovalChainPickFields from '@/components/ApprovalChainPickFields.vue'
import ApprovalChainPreview from '@/components/ApprovalChainPreview.vue'
import AttachPicker from '@/components/AttachPicker.vue'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { appParam } from '@/data/appParams'
import {
  APPROVAL_API_ON,
  APPROVAL_FLOW_DEFS,
  APPROVAL_USERS,
  CC_MAX,
  applyApproval,
  chainHintText,
  loadApprovalFlowDefs,
  loadApprovalUsers,
  loadCustomTypes,
  parseFlowTree,
  previewCondContext,
  resolveFlowPreview,
  type ApprovalFlowPreview,
} from '@/data/approval'
import { intersectAllowed } from '@/data/approvalFlowScope'
import { OPERATING_BASES } from '@/data/baseOperating'
import {
  BASE_EXPENSE_APPROVAL_FORM_TYPE,
  EXPENSE_CATEGORIES,
  buildBaseExpenseApprovalExt,
  loadExpenseCategories,
  type BaseExpenseApprovalDraft,
} from '@/data/baseOperatingExpense'
import { loadPersonCandidates } from '@/data/personSource'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  defaultBaseId: string
  copyDraft?: BaseExpenseApprovalDraft | null
}>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ submitted: [] }>()

const busy = ref(false)
const monthEdited = ref(false)
const chain = ref<string[]>([])
const ccList = ref<string[]>([])
const singlePicks = reactive<Record<number, string>>({})
const attachments = ref<AttachFile[]>([])

const form = reactive({
  baseId: '',
  categoryName: '',
  amount: '',
  occurredOn: '',
  attributionMonth: '',
  reason: '',
  payerEntity: '',
  payeeName: '',
  payeeBank: '',
  payeeAccount: '',
  expectedPayDate: '',
})

const { isDirty } = useFormDirty(
  () => ({ form, attachments: attachments.value, chain: chain.value, ccList: ccList.value, singlePicks }),
  open,
)

const isCopy = computed(() => props.copyDraft != null)
const baseOptions = computed(() =>
  OPERATING_BASES.map((b) => ({ v: b.id, t: `${b.baseName}（${b.code}）` })),
)
const categoryOptions = computed(() =>
  EXPENSE_CATEGORIES.filter((c) => c.enabled).map((c) => ({ v: c.name, t: c.name })),
)

const nameOf = (id: string): string =>
  APPROVAL_USERS.find((u) => u.id === id)?.name ?? `用户 #${id}`

const flowDefRow = computed(() =>
  APPROVAL_FLOW_DEFS[String(BASE_EXPENSE_APPROVAL_FORM_TYPE)] ?? null)

const flowPreview = computed<ApprovalFlowPreview | null>(() => {
  const def = flowDefRow.value
  if (!def || !def.enabled) return null
  return resolveFlowPreview(parseFlowTree(def.tree), previewCondContext({
    formType: BASE_EXPENSE_APPROVAL_FORM_TYPE,
    leaveType: null,
    amount: String(form.amount),
    startDate: form.occurredOn,
    endDate: form.occurredOn,
    ctrlValues: {},
  }), nameOf)
})

const manualChain = computed(() => !flowPreview.value || flowPreview.value.needsChoice
  || flowPreview.value.maybeChoice || !!flowPreview.value.needsAppend || !!flowPreview.value.maybeAppend)
const showCcPicker = computed(() => !!flowPreview.value?.needsCcChoice || !!flowPreview.value?.maybeCcChoice
  || !!flowPreview.value?.needsAppend || !!flowPreview.value?.maybeAppend || ccList.value.length > 0)
const chainNote = computed(() => chainHintText(flowPreview.value, !chain.value.length))
const singleNodes = computed(() => flowDefRow.value?.singleNodes ?? [])

useResetOnOpen(open, () => {
  chain.value = []
  ccList.value = []
  for (const key of Object.keys(singlePicks)) delete singlePicks[Number(key)]
  const draft = props.copyDraft
  if (draft) {
    Object.assign(form, {
      baseId: draft.baseId || props.defaultBaseId,
      categoryName: draft.categoryName,
      amount: draft.amount,
      occurredOn: draft.occurredOn,
      attributionMonth: draft.attributionMonth,
      reason: draft.reason,
      payerEntity: draft.payerEntity,
      payeeName: draft.payeeName,
      payeeBank: draft.payeeBank,
      payeeAccount: draft.payeeAccount,
      expectedPayDate: draft.expectedPayDate,
    })
    attachments.value = draft.attachments.map((a) => ({ ...a }))
    monthEdited.value = true
  } else {
    const today = todayText()
    Object.assign(form, {
      baseId: props.defaultBaseId,
      categoryName: '',
      amount: '',
      occurredOn: today,
      attributionMonth: today.slice(0, 7),
      reason: '',
      payerEntity: '',
      payeeName: '',
      payeeBank: '',
      payeeAccount: '',
      expectedPayDate: '',
    })
    attachments.value = []
    monthEdited.value = false
  }
})

watch(open, (v) => {
  if (!v) return
  void loadExpenseCategories(false).catch(() => {})
  void loadApprovalUsers().catch(() => {})
  void loadPersonCandidates().catch(() => {})
  void loadCustomTypes().then(() => loadApprovalFlowDefs()).catch(() => {})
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
    if (!form.baseId) throw new Error('请选择所属基地')
    if (!form.categoryName) throw new Error('请选择支出分类')
    const dec = parseDec(form.amount)
    if (!dec || dec.int <= 0n) throw new Error('费用金额须大于 0')
    if (!form.occurredOn) throw new Error('请选择发生日期')
    if (!form.reason.trim()) throw new Error('请填写事由')
    if (!form.payerEntity.trim()) throw new Error('请填写付款主体')
    if (!form.payeeName.trim()) throw new Error('请填写收款方')
    if (!form.payeeBank.trim()) throw new Error('请填写收款银行')
    if (!form.payeeAccount.trim()) throw new Error('请填写收款账号')
    if ((!flowPreview.value || flowPreview.value.needsChoice || flowPreview.value.maybeChoice)
      && !chain.value.length) {
      throw new Error('该审批流程要求申请人自选审批人，请先在下方选人入链')
    }
    if (flowPreview.value?.needsCcChoice && !ccList.value.length) {
      throw new Error('该审批流程要求申请人自选抄送人，请先添加抄送人')
    }
    if (singleNodes.value.some((_, i) => !singlePicks[i])) {
      throw new Error('该审批流程有「单人」审批节点，请先为每个单人节点选定一名审批人')
    }
    const baseName = OPERATING_BASES.find((b) => b.id === form.baseId)?.baseName ?? ''
    const ext = buildBaseExpenseApprovalExt({
      baseId: form.baseId,
      baseName,
      categoryName: form.categoryName,
      amount: String(form.amount),
      occurredOn: form.occurredOn,
      attributionMonth: form.attributionMonth,
      reason: form.reason,
      payerEntity: form.payerEntity,
      payeeName: form.payeeName,
      payeeBank: form.payeeBank,
      payeeAccount: form.payeeAccount,
      expectedPayDate: form.expectedPayDate,
      attachments: attachments.value,
    })
    await applyApproval({
      formType: BASE_EXPENSE_APPROVAL_FORM_TYPE,
      approverIds: [...chain.value],
      singleUserIds: singleNodes.value.map((_, i) => singlePicks[i] ?? '').filter(Boolean),
      reason: '',
      startDate: '',
      endDate: '',
      leaveType: null,
      startSlot: null,
      endSlot: null,
      ccUserIds: [...ccList.value],
      ext,
      amount: String(form.amount).trim(),
      attachments: [...attachments.value],
    })
  }, isCopy.value ? '已复制原单并重新提交审批' : '基地支出申请已提交审批')
  busy.value = false
  if (ok) {
    emit('submitted')
    open.value = false
  }
}
</script>

<template>
  <Drawer
    v-model:open="open"
    size="md"
    :title="isCopy ? '复制原单发起支出审批' : '发起基地支出审批（基地支出申请表）'"
    :dirty="isDirty"
    :busy="busy"
  >
    <template #subtitle>
      提交固化全部审批字段快照，终审通过幂等入账且整单审批字段冻结不可改；驳回或撤销不入账。
    </template>

    <ApprovalChainPreview
      v-if="flowPreview"
      :preview="flowPreview"
    />

    <OaModalCard title="申请信息">
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="所属基地"
          required
        >
          <OaSelect
            v-model="form.baseId"
            class="w-full"
            size="md"
            placeholder="请选择基地"
            :options="baseOptions"
          />
        </OaFormField>
        <OaFormField
          label="支出分类"
          required
        >
          <OaSelect
            v-model="form.categoryName"
            class="w-full"
            size="md"
            placeholder="请选择启用分类"
            :options="categoryOptions"
          />
        </OaFormField>
      </div>

      <div class="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-3">
        <OaFormField
          label="费用金额（元）"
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
        <OaFormField label="费用归属月（yyyy-MM）">
          <input
            :value="form.attributionMonth"
            class="inp h-9 w-full text-[13px]"
            maxlength="7"
            placeholder="默认取发生月"
            @input="onMonthInput"
          >
        </OaFormField>
      </div>

      <div class="mt-3">
        <OaFormField
          label="事由"
          required
        >
          <OaTextarea
            v-model="form.reason"
            maxlength="500"
            placeholder="请填写支出事由"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard title="付款与收款账户">
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="付款主体"
          required
        >
          <input
            v-model="form.payerEntity"
            class="inp h-9 w-full text-[13px]"
            maxlength="120"
            placeholder="例如：镇江嘉创"
          >
        </OaFormField>
        <OaFormField label="期望付款日">
          <OaDateField
            v-model="form.expectedPayDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField
          label="收款方"
          required
        >
          <input
            v-model="form.payeeName"
            class="inp h-9 w-full text-[13px]"
            maxlength="120"
            placeholder="收款单位或个人名称"
          >
        </OaFormField>
        <OaFormField
          label="收款银行"
          required
        >
          <input
            v-model="form.payeeBank"
            class="inp h-9 w-full text-[13px]"
            maxlength="120"
            placeholder="开户行"
          >
        </OaFormField>
        <OaFormField
          label="收款账号"
          required
          span="full"
        >
          <input
            v-model="form.payeeAccount"
            class="inp h-9 w-full text-[13px]"
            maxlength="120"
            placeholder="收款银行账号"
          >
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard title="凭证与审批链">
      <div class="space-y-3">
        <AttachPicker
          v-model="attachments"
          :api-on="APPROVAL_API_ON"
          biz="approval"
          :limit="appParam('approval.attachMaxFiles')"
          label="附件（可空）"
        />

        <ApprovalChainPickFields
          v-model:chain="chain"
          v-model:cc="ccList"
          v-model:picks="singlePicks"
          :single-nodes="singleNodes"
          :show-cc="showCcPicker"
          :manual-chain="manualChain"
          :chain-note="chainNote"
          :cc-max="CC_MAX"
          :chain-max="appParam('approval.chainMaxSize')"
          :cc-allowed="flowDefRow?.ccUserIds ?? null"
          :approver-allowed="intersectAllowed(flowDefRow?.approverUserIds ?? null, flowDefRow?.choiceUserIds ?? null)"
        />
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
          <Send class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '提交审批单' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
