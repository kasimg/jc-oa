<script setup lang="ts">
// 单基地支出详情抽屉（展示审批冻结快照 / 仅备案留痕轨迹 / 软作废 / 复制原单重提）
import { ref, shallowRef, watch } from 'vue'
import { Copy, Edit3, Lock, Paperclip, Trash2, X } from 'lucide-vue-next'
import { downloadLink, previewLink } from '@/biz/preview'
import BaseExpensePaymentProgressBlock from '@/components/BaseExpensePaymentProgressBlock.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  baseExpensePaymentTone,
  fetchOperatingExpenseDetail,
  voidFilingExpense,
  type BaseExpenseDetail,
} from '@/data/baseOperatingExpense'
import { submitWithToast } from '@/stores/toast'
import { moneyText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  expenseId: string
  canMaintainExpense: boolean
}>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{
  editFiling: [detail: BaseExpenseDetail]
  copyExpense: [detail: BaseExpenseDetail]
  changed: []
}>()

const detail = ref<BaseExpenseDetail | null>(null)
const loadError = ref('')
const voidOpen = shallowRef(false)
const voidReason = shallowRef('')
const busy = ref(false)
const { isDirty } = useFormDirty(() => ({ voidOpen: voidOpen.value, voidReason: voidReason.value }), open)

const detailSeq = reqSeq()

async function reload(): Promise<void> {
  if (!props.expenseId) return
  const seq = detailSeq.next()
  loadError.value = ''
  try {
    const next = await fetchOperatingExpenseDetail(props.expenseId)
    if (!detailSeq.isLatest(seq)) return
    detail.value = next
  } catch (e) {
    if (!detailSeq.isLatest(seq)) return
    detail.value = null
    loadError.value = e instanceof Error ? e.message : '读取支出详情失败'
  }
}

watch(() => [open.value, props.expenseId], ([isOpen]) => {
  if (isOpen) {
    voidOpen.value = false
    voidReason.value = ''
    void reload()
  }
}, { immediate: true })

async function confirmVoid(): Promise<void> {
  if (!detail.value || busy.value) return
  busy.value = true
  const ok = await submitWithToast(async () => {
    if (!voidReason.value.trim()) throw new Error('请填写作废原因')
    await voidFilingExpense(detail.value!.id, voidReason.value)
  }, '仅备案支出已作废')
  busy.value = false
  if (ok) {
    voidOpen.value = false
    voidReason.value = ''
    emit('changed')
    await reload()
  }
}
</script>

<template>
  <Drawer
    v-model:open="open"
    size="md"
    title="基地支出详情"
    :dirty="isDirty"
    :busy="busy"
  >
    <p
      v-if="loadError"
      class="mt-3 rounded-[10px] border border-line bg-panel px-4 py-3 text-[12.5px] text-down"
    >
      {{ loadError }}
    </p>
    <div
      v-else-if="detail"
      class="mt-3 space-y-4"
    >
      <div class="flex flex-wrap items-center gap-2">
        <span class="font-mono text-[13px] font-semibold text-ink">{{ detail.code }}</span>
        <span
          class="badge"
          :class="detail.needPayment ? 'up' : 'mute'"
        >{{ detail.modeText }}</span>
        <span
          v-if="detail.voided"
          class="badge down"
        >已作废</span>
        <span
          v-if="detail.frozen && !detail.voided"
          class="badge warn inline-flex items-center gap-1"
        ><Lock class="h-3 w-3" />审批字段已冻结</span>
        <span
          v-if="detail.needPayment && !detail.voided && detail.paymentStatus"
          class="badge"
          :class="baseExpensePaymentTone(detail.paymentStatus)"
        >{{ detail.paymentStatus }}</span>
        <span
          v-if="detail.needPayment && !detail.voided && detail.followUpStopped"
          class="badge mute"
        >已停止跟进</span>
      </div>

      <div class="grid grid-cols-2 gap-x-4 gap-y-2.5 rounded-[10px] border border-line p-3.5 text-[12.5px]">
        <div>
          <div class="text-ink-3">
            所属基地
          </div>
          <div class="mt-0.5 font-semibold text-ink">
            {{ detail.baseName }}
          </div>
        </div>
        <div>
          <div class="text-ink-3">
            支出分类
          </div>
          <div class="mt-0.5 font-semibold text-ink">
            {{ detail.categoryName }}
          </div>
        </div>
        <div>
          <div class="text-ink-3">
            金额（元）
          </div>
          <div class="mt-0.5 font-semibold tabular-nums text-ink">
            {{ moneyText(detail.amount) }}
          </div>
        </div>
        <div>
          <div class="text-ink-3">
            发生日期 / 归属月
          </div>
          <div class="mt-0.5 tabular-nums text-ink-2">
            {{ detail.occurredOn }} · {{ detail.attributionMonth }}
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-ink-3">
            事由
          </div>
          <div class="mt-0.5 text-ink">
            {{ detail.reason || '—' }}
          </div>
        </div>

        <template v-if="detail.needPayment">
          <div>
            <div class="text-ink-3">
              付款主体
            </div>
            <div class="mt-0.5 text-ink-2">
              {{ detail.payerEntity || '—' }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              期望付款日
            </div>
            <div class="mt-0.5 tabular-nums text-ink-2">
              {{ detail.expectedPayDate || '—' }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              收款方
            </div>
            <div class="mt-0.5 text-ink-2">
              {{ detail.payeeName || '—' }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              收款银行 · 账号
            </div>
            <div class="mt-0.5 break-all text-ink-2">
              {{ detail.payeeBank || '—' }} · {{ detail.payeeAccount || '—' }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              申请人 / 终审时间
            </div>
            <div class="mt-0.5 text-ink-2">
              {{ detail.applicantName || '—' }} · {{ detail.approvedAt || '—' }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              关联审批单号
            </div>
            <div class="mt-0.5 font-mono text-ink-2">
              #{{ detail.approvalFormId }}
            </div>
          </div>
        </template>
        <template v-else>
          <div class="col-span-2">
            <div class="text-ink-3">
              登记经办人 / 登记时间
            </div>
            <div class="mt-0.5 text-ink-2">
              {{ detail.operatorName || '—' }} · {{ detail.recordedAt || '—' }}
            </div>
          </div>
        </template>

        <div
          v-if="detail.voided"
          class="col-span-2 rounded-[8px] bg-down-soft/50 px-3 py-2 text-[12px] text-down"
        >
          已作废：{{ detail.voidReason }}（{{ detail.voidedByName }} · {{ detail.voidedAt }}）
        </div>
      </div>

      <BaseExpensePaymentProgressBlock :detail="detail" />

      <div
        v-if="detail.attachments.length"
        class="rounded-[10px] border border-line px-4 py-3"
      >
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          凭证附件（{{ detail.attachments.length }}）
        </div>
        <ul class="space-y-1.5">
          <li
            v-for="a in detail.attachments"
            :key="a.id"
            class="flex items-center justify-between gap-2 text-[12.5px]"
          >
            <span class="min-w-0 truncate text-ink"><Paperclip class="mr-1 inline h-3 w-3 text-ink-3" />{{ a.name }}</span>
            <span class="flex shrink-0 items-center gap-1">
              <a
                v-if="previewLink(a)"
                class="btn sm"
                :href="previewLink(a)"
                target="_blank"
                rel="noopener"
              >预览</a>
              <a
                v-if="downloadLink(a)"
                class="btn sm"
                :href="downloadLink(a)"
                target="_blank"
                rel="noopener"
              >下载</a>
            </span>
          </li>
        </ul>
      </div>

      <div
        v-if="detail.logs.length"
        class="rounded-[10px] border border-line px-4 py-3"
      >
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          操作留痕
        </div>
        <ul class="space-y-2 text-[12px]">
          <li
            v-for="l in detail.logs"
            :key="l.id"
            class="border-b border-line/60 pb-2 last:border-0 last:pb-0"
          >
            <div class="flex items-center justify-between gap-2">
              <span class="font-semibold text-ink">{{ l.actionText }} · {{ l.operatorName }}</span>
              <span class="tabular-nums text-ink-3">{{ l.createdAt }}</span>
            </div>
            <div
              v-if="l.reason"
              class="mt-0.5 text-ink-2"
            >
              说明：{{ l.reason }}
            </div>
          </li>
        </ul>
      </div>

      <OaModalCard v-if="voidOpen">
        <div class="space-y-2.5">
          <OaFormField
            label="作废原因"
            required
          >
            <input
              v-model="voidReason"
              class="inp h-9 w-full text-[13px]"
              maxlength="255"
              placeholder="请输入作废原因"
            >
          </OaFormField>
          <div class="flex justify-end gap-2">
            <button
              class="btn sm"
              :disabled="busy"
              @click="voidOpen = false"
            >
              取消
            </button>
            <button
              class="btn danger sm"
              :disabled="busy"
              @click="confirmVoid"
            >
              确认作废
            </button>
          </div>
        </div>
      </OaModalCard>
    </div>

    <template #footer>
      <div class="flex w-full items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <button
            v-if="detail && detail.needPayment"
            class="btn sm"
            @click="emit('copyExpense', detail)"
          >
            <Copy class="mr-1 h-3.5 w-3.5" /> 复制原单重提
          </button>
          <template v-if="detail && !detail.needPayment && !detail.voided && canMaintainExpense">
            <button
              class="btn sm"
              @click="emit('editFiling', detail)"
            >
              <Edit3 class="mr-1 h-3.5 w-3.5" /> 修改备案
            </button>
            <button
              class="btn danger sm"
              @click="voidOpen = true"
            >
              <Trash2 class="mr-1 h-3.5 w-3.5" /> 软作废
            </button>
          </template>
        </div>
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
