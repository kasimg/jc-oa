<script setup lang="ts">
// AP 基地支出付款详情与收付流水抽屉（权限 baseoperating.payment：追加正负流水、停止/恢复跟进、无流水财务软作废）
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Lock, Paperclip, PauseCircle, PlayCircle, PlusCircle, Trash2, X } from 'lucide-vue-next'
import type { AttachFile } from '@/biz/attach'
import { parseDec } from '@/biz/decimal'
import { downloadLink, previewLink } from '@/biz/preview'
import AttachPicker from '@/components/AttachPicker.vue'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import {
  addBaseExpensePayment,
  baseExpensePaymentTone,
  fetchOperatingExpenseDetail,
  setBaseExpenseFollowUp,
  voidPayableExpense,
  type BaseExpenseDetail,
} from '@/data/baseOperatingExpense'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast } from '@/stores/toast'
import { domainOn } from '@/utils/apiDomains'
import { moneyText, todayText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  expenseId: string
}>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ changed: [] }>()

const apiOn = domainOn('baseOperating')
const auth = useAuthStore()
const canPay = computed(() => auth.hasPoint(PT['baseoperating.payment']))

const detail = ref<BaseExpenseDetail | null>(null)
const loadError = ref('')
const busy = ref(false)
const voidOpen = shallowRef(false)
const voidReason = shallowRef('')
const followOpen = shallowRef(false)
const followNote = shallowRef('')

const payForm = reactive({
  paidOn: todayText(),
  amount: '',
  payAccount: '',
  serialNo: '',
  remark: '',
})
const payAttachments = ref<AttachFile[]>([])

const { isDirty } = useFormDirty(
  () => ({
    payForm,
    payAttachments: payAttachments.value,
    voidOpen: voidOpen.value,
    voidReason: voidReason.value,
    followOpen: followOpen.value,
    followNote: followNote.value,
  }),
  open,
)

const detailSeq = reqSeq()

function resetSubForms(): void {
  Object.assign(payForm, {
    paidOn: todayText(),
    amount: '',
    payAccount: '',
    serialNo: '',
    remark: '',
  })
  payAttachments.value = []
  voidOpen.value = false
  voidReason.value = ''
  followOpen.value = false
  followNote.value = ''
}

useResetOnOpen(open, resetSubForms)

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
    loadError.value = e instanceof Error ? e.message : '读取基地支出详情失败'
  }
}

watch(() => [open.value, props.expenseId], ([isOpen]) => {
  if (isOpen) {
    void reload()
  }
}, { immediate: true })

async function submitPayment(): Promise<void> {
  if (!detail.value || busy.value) return
  busy.value = true
  const ok = await submitWithToast(async () => {
    if (!payForm.paidOn) throw new Error('请选择实际发生日')
    const dec = parseDec(payForm.amount)
    if (!dec || dec.int === 0n) throw new Error('收付金额不能为 0（正数为付款，负数为退款/冲减）')
    if (!payForm.payAccount.trim()) throw new Error('请填写付款账户')
    if (!payForm.serialNo.trim()) throw new Error('请填写银行或资金流水号')
    const next = await addBaseExpensePayment({
      expenseId: detail.value!.id,
      paidOn: payForm.paidOn,
      amount: payForm.amount,
      payAccount: payForm.payAccount,
      serialNo: payForm.serialNo,
      remark: payForm.remark,
      attachments: payAttachments.value,
    })
    detail.value = next
  }, '已登记收付流水')
  busy.value = false
  if (ok) {
    resetSubForms()
    emit('changed')
  }
}

async function confirmFollowUp(stopped: boolean): Promise<void> {
  if (!detail.value || busy.value) return
  busy.value = true
  const msg = stopped ? '已停止跟进' : '已恢复跟进'
  const ok = await submitWithToast(async () => {
    const next = await setBaseExpenseFollowUp(detail.value!.id, stopped, followNote.value)
    detail.value = next
  }, msg)
  busy.value = false
  if (ok) {
    followOpen.value = false
    followNote.value = ''
    emit('changed')
  }
}

async function confirmVoid(): Promise<void> {
  if (!detail.value || busy.value) return
  busy.value = true
  const ok = await submitWithToast(async () => {
    if (!voidReason.value.trim()) throw new Error('请填写作废原因')
    const next = await voidPayableExpense(detail.value!.id, voidReason.value)
    detail.value = next
  }, '基地支出已作废')
  busy.value = false
  if (ok) {
    voidOpen.value = false
    voidReason.value = ''
    emit('changed')
  }
}
</script>

<template>
  <Drawer
    v-model:open="open"
    size="md"
    module="finance"
    title="基地支出付款详情"
    :dirty="isDirty"
    :busy="busy"
  >
    <p
      v-if="loadError"
      class="rounded-[10px] border border-line bg-panel px-4 py-3 text-[12.5px] text-down"
    >
      {{ loadError }}
    </p>
    <div
      v-else-if="detail"
      class="space-y-3"
    >
      <div class="flex flex-wrap items-center gap-2">
        <span class="font-mono text-[13px] font-semibold text-ink">{{ detail.code }}</span>
        <span class="badge up">{{ detail.baseName }}</span>
        <span
          v-if="detail.voided"
          class="badge down"
        >已作废</span>
        <span
          v-else-if="detail.paymentStatus"
          class="badge"
          :class="baseExpensePaymentTone(detail.paymentStatus)"
        >{{ detail.paymentStatus }}</span>
        <span
          v-if="detail.followUpStopped && !detail.voided"
          class="badge mute"
        >已停止跟进</span>
        <span
          v-if="detail.frozen && !detail.voided"
          class="badge warn inline-flex items-center gap-1"
        ><Lock class="h-3 w-3" />审批字段冻结</span>
      </div>

      <OaModalCard tone="accent">
        <div class="grid grid-cols-3 gap-3 text-[12.5px]">
          <div>
            <div class="text-ink-3">
              审批金额
            </div>
            <div class="mt-0.5 font-bold tabular-nums text-ink">
              {{ moneyText(detail.amount) }} 元
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              累计净实付
            </div>
            <div class="mt-0.5 font-bold tabular-nums text-ink">
              {{ moneyText(detail.netPaid) }} 元
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              差额（净实付 − 审批）
            </div>
            <div
              class="mt-0.5 font-bold tabular-nums"
              :class="detail.diffAmount === '0.00' ? 'text-up' : 'text-warn'"
            >
              {{ moneyText(detail.diffAmount) }} 元
            </div>
          </div>
        </div>
      </OaModalCard>

      <OaModalCard
        title="审批信息"
        :palette-index="0"
      >
        <div class="grid grid-cols-2 gap-x-4 gap-y-2 text-[12.5px]">
          <div>
            <span class="text-ink-3">分类 / 归属月：</span>
            <span class="font-semibold text-ink">{{ detail.categoryName }} · {{ detail.attributionMonth }}</span>
          </div>
          <div>
            <span class="text-ink-3">期望付款日：</span>
            <span class="tabular-nums text-ink-2">{{ detail.expectedPayDate || '—' }}</span>
          </div>
          <div>
            <span class="text-ink-3">付款主体：</span>
            <span class="text-ink-2">{{ detail.payerEntity || '—' }}</span>
          </div>
          <div>
            <span class="text-ink-3">收款方：</span>
            <span class="text-ink-2">{{ detail.payeeName || '—' }}</span>
          </div>
          <div class="col-span-2">
            <span class="text-ink-3">收款银行 · 账号：</span>
            <span class="break-all text-ink-2">{{ detail.payeeBank || '—' }} · {{ detail.payeeAccount || '—' }}</span>
          </div>
          <div class="col-span-2">
            <span class="text-ink-3">事由：</span>
            <span class="text-ink">{{ detail.reason || '—' }}</span>
          </div>
          <div
            v-if="detail.followUpStopped && detail.followUpNote"
            class="col-span-2 text-ink-3"
          >
            停止跟进说明：{{ detail.followUpNote }}（{{ detail.followUpAt }}）
          </div>
          <div
            v-if="detail.voided"
            class="col-span-2 rounded-[8px] bg-down-soft/50 px-3 py-2 text-down"
          >
            已作废：{{ detail.voidReason }}（{{ detail.voidedByName }} · {{ detail.voidedAt }}）
          </div>
        </div>
      </OaModalCard>

      <OaModalCard
        v-if="!detail.voided && canPay"
        title="追加收付流水（append-only）"
        :palette-index="1"
      >
        <template #header-extra>
          <div class="flex flex-wrap items-center gap-1.5">
            <button
              class="btn sm"
              :disabled="busy"
              @click="followOpen = !followOpen"
            >
              <PlayCircle
                v-if="detail.followUpStopped"
                class="mr-1 h-3.5 w-3.5"
              />
              <PauseCircle
                v-else
                class="mr-1 h-3.5 w-3.5"
              />
              {{ detail.followUpStopped ? '恢复跟进' : '停止跟进' }}
            </button>
            <button
              v-if="detail.paymentCount === 0"
              class="btn danger sm"
              :disabled="busy"
              @click="voidOpen = !voidOpen"
            >
              <Trash2 class="mr-1 h-3.5 w-3.5" /> 软作废原单
            </button>
          </div>
        </template>

        <div class="space-y-3">
          <div
            v-if="followOpen"
            class="space-y-2 rounded-[8px] border border-line bg-panel-2 p-3"
          >
            <div class="text-[12px] text-ink-2">
              {{ detail.followUpStopped ? '恢复跟进后，若仍有差额将重新进入待办。' : '停止跟进仅针对当前差额；后续追加流水后若仍有差额将自动恢复跟进。' }}
            </div>
            <input
              v-model="followNote"
              class="inp h-8 w-full text-[12.5px]"
              maxlength="255"
              placeholder="跟进说明（可选）"
            >
            <div class="flex justify-end gap-2">
              <button
                class="btn sm"
                :disabled="busy"
                @click="followOpen = false"
              >
                取消
              </button>
              <button
                class="btn primary sm"
                :disabled="busy"
                @click="confirmFollowUp(!detail.followUpStopped)"
              >
                确认{{ detail.followUpStopped ? '恢复跟进' : '停止跟进' }}
              </button>
            </div>
          </div>

          <div
            v-if="voidOpen && detail.paymentCount === 0"
            class="space-y-2 rounded-[8px] border border-down/30 bg-down-soft/30 p-3"
          >
            <label class="block text-[12.5px] font-semibold text-down">财务软作废原因（必填；有流水后彻底禁作废）</label>
            <input
              v-model="voidReason"
              class="inp h-8 w-full text-[12.5px]"
              maxlength="255"
              placeholder="例如：收款账号有误，退回经办人复制重提"
            >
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
                确认软作废
              </button>
            </div>
          </div>

          <div class="grid grid-cols-2 gap-3 text-[12.5px]">
            <OaFormField label="实际发生日">
              <OaDateField v-model="payForm.paidOn" />
            </OaFormField>
            <OaFormField label="收付金额（正付款 / 负退款冲减）">
              <input
                v-model="payForm.amount"
                class="inp h-9 w-full tabular-nums"
                placeholder="如 10000.00 或 -500.00"
              >
            </OaFormField>
            <OaFormField label="付款账户">
              <input
                v-model="payForm.payAccount"
                class="inp h-9 w-full"
                maxlength="120"
                placeholder="如 工行基本户 8801"
              >
            </OaFormField>
            <OaFormField label="银行/资金流水号（防重）">
              <input
                v-model="payForm.serialNo"
                class="inp h-9 w-full font-mono"
                maxlength="120"
                placeholder="唯一流水号"
              >
            </OaFormField>
            <OaFormField
              label="备注（可选）"
              :span="2"
            >
              <input
                v-model="payForm.remark"
                class="inp h-9 w-full"
                maxlength="500"
                placeholder="说明付款批次、退款或冲减原因"
              >
            </OaFormField>
            <div class="col-span-2">
              <AttachPicker
                v-model="payAttachments"
                :api-on="apiOn"
                biz="approval"
                :limit="10"
                label="回单 / 凭证附件（可空，至多 10 个）"
              />
            </div>
          </div>
          <div class="flex justify-end">
            <button
              class="btn primary sm"
              :disabled="busy"
              @click="submitPayment"
            >
              <PlusCircle class="mr-1 h-3.5 w-3.5" /> 登记收付流水
            </button>
          </div>
        </div>
      </OaModalCard>

      <OaModalCard
        :title="`收付流水台账（${detail.payments.length} 笔 · 禁改删）`"
        :palette-index="2"
      >
        <ul
          v-if="detail.payments.length"
          class="space-y-2 text-[12px]"
        >
          <li
            v-for="p in detail.payments"
            :key="p.id"
            class="rounded-[8px] border border-line/70 px-3 py-2"
          >
            <div class="flex items-center justify-between gap-2">
              <span class="font-mono text-ink-2">{{ p.serialNo }} · {{ p.paidOn }}</span>
              <span
                class="font-bold tabular-nums"
                :class="p.amount.startsWith('-') ? 'text-down' : 'text-up'"
              >{{ moneyText(p.amount) }} 元</span>
            </div>
            <div class="mt-1 flex flex-wrap items-center justify-between gap-2 text-ink-3">
              <span>账户：{{ p.payAccount }}</span>
              <span>{{ p.createdByName }} · {{ p.createdAt }}</span>
            </div>
            <div
              v-if="p.remark"
              class="mt-1 text-ink-2"
            >
              备注：{{ p.remark }}
            </div>
            <div
              v-if="p.attachments.length"
              class="mt-1.5 flex flex-wrap items-center gap-2"
            >
              <span
                v-for="a in p.attachments"
                :key="a.id"
                class="inline-flex items-center gap-1 rounded bg-panel-2 px-2 py-0.5 text-[11.5px] text-ink-2"
              >
                <Paperclip class="h-3 w-3" />{{ a.name }}
                <a
                  v-if="previewLink(a)"
                  class="text-accent underline"
                  :href="previewLink(a)"
                  target="_blank"
                  rel="noopener"
                >预览</a>
                <a
                  v-if="downloadLink(a)"
                  class="text-accent underline"
                  :href="downloadLink(a)"
                  target="_blank"
                  rel="noopener"
                >下载</a>
              </span>
            </div>
          </li>
        </ul>
        <div
          v-else
          class="text-[12px] text-ink-3"
        >
          尚无收付流水
        </div>
      </OaModalCard>

      <OaModalCard
        v-if="detail.logs.length"
        title="操作留痕"
        :palette-index="3"
      >
        <ul class="space-y-1.5 text-[12px]">
          <li
            v-for="l in detail.logs"
            :key="l.id"
            class="border-b border-line/60 pb-1.5 last:border-0 last:pb-0"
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
      </OaModalCard>
    </div>

    <template #footer>
      <div class="flex justify-end">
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
