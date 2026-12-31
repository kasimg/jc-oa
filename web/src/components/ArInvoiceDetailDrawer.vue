<script setup lang="ts">
// 销项发票详情 / 保存后重读 (ticket 04 T05): 对照原件、OCR 原值、人工确认值与提交前差异;
// 展示关联客户结算期 (关联金额快照) 与开票生成的应收/实际到账差异。
import { computed, ref } from 'vue'
import { Link2, Pencil, Unlink, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ArInvoiceDiffPanel from '@/components/ArInvoiceDiffPanel.vue'
import { PROJECTS } from '@/data/projects'
import {
  INV_LINK_STATES, unlinkInvoiceSettlements,
  type Invoice, type InvoiceAttachment, type InvoiceLink,
} from '@/data/invoices'
import { OCR_FIELD_NAMES } from '@/biz/arOcr'
import { PAY_STATES } from '@/biz/state-texts.gen'
import { submitWithToast } from '@/stores/toast'
import { money, moneyText } from '@/utils/format'
import { fileUrl } from '@/utils/file'

const props = defineProps<{ invoice: Invoice | null, canEdit?: boolean, canExplain?: boolean, canConfirm?: boolean }>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ correct: [inv: Invoice]; link: [inv: Invoice]; unlinked: [inv: Invoice] }>()

const inv = computed(() => props.invoice)
const unlinkOpen = ref(false)
const unlinkTarget = ref<InvoiceLink | null>(null)
const unlinkReason = ref('')
const unlinkErr = ref('')
const unlinkBusy = ref(false)
async function doUnlink(): Promise<void> {
  const row = inv.value
  const target = unlinkTarget.value
  if (unlinkBusy.value) return
  if (!row || !target) {
    unlinkErr.value = '发票不存在或已删除'
    return
  }
  if (!unlinkReason.value.trim()) {
    unlinkErr.value = '请填写解除原因'
    return
  }
  unlinkErr.value = ''
  unlinkBusy.value = true
  const result: { inv: Invoice | null } = { inv: null }
  const reason = unlinkReason.value.trim()
  const ok = await submitWithToast(async () => {
    result.inv = await unlinkInvoiceSettlements(row.id ?? row.no, [target.settleId], reason)
  }, `已解除发票 ${row.no} 与 ${target.attributionMonth || '该'} 月客户结算期的关联`)
  unlinkBusy.value = false
  if (ok && result.inv) {
    unlinkOpen.value = false
    unlinkTarget.value = null
    emit('unlinked', result.inv)
  }
}
function startUnlink(link: InvoiceLink): void {
  unlinkTarget.value = link
  unlinkReason.value = ''
  unlinkErr.value = ''
  unlinkOpen.value = true
}
function closeUnlink(): void {
  unlinkOpen.value = false
  unlinkTarget.value = null
}
const projName = computed(() => {
  const p = PROJECTS.find((x) => x.id === inv.value?.proj)
  return p ? p.name : (inv.value?.proj || '—')
})
const attachments = computed<InvoiceAttachment[]>(() => inv.value?.source?.attachments ?? [])
const links = computed(() => inv.value?.links ?? [])

interface OcrRow { key: string, name: string, raw: string, confirmed: string, diff: string }
const ocrRows = computed<OcrRow[]>(() => {
  const src = inv.value?.source
  if (!src) return []
  const raw = src.ocrRaw ?? {}
  const total = src.confirmed ?? {}
  const diff = src.diff ?? {}
  const keys = new Set([...Object.keys(raw), ...Object.keys(total), ...Object.keys(diff)])
  const ordered = Object.keys(OCR_FIELD_NAMES).filter((k) => keys.has(k))
  for (const k of keys) if (!ordered.includes(k)) ordered.push(k)
  return ordered.map((key) => {
    const d = diff[key]
    return {
      key,
      name: OCR_FIELD_NAMES[key] ?? key,
      raw: raw[key] ?? '—',
      confirmed: total[key] ?? '—',
      diff: d ? `${d.before ?? ''} → ${d.after ?? ''}` : '',
    }
  })
})
const hasReceipt = computed(() => Boolean(inv.value?.receivableId))
const receiptDiffShown = computed(() => {
  const d = inv.value?.receiptDiff ?? ''
  return d !== '' && Number(d) !== 0 ? moneyText(d) : ''
})
function payClass(pay: string): string {
  if (pay === PAY_STATES.paid) return 'bg-up-soft text-up'
  if (pay === PAY_STATES.reversed) return 'bg-down-soft text-down'
  return 'bg-warn-soft text-warn'
}
function linkClass(status?: string): string {
  return status === INV_LINK_STATES.linked ? 'bg-up-soft text-up' : 'bg-warn-soft text-warn'
}
function startCorrect(): void {
  if (inv.value) emit('correct', inv.value)
}
function startLink(): void {
  if (inv.value) emit('link', inv.value)
}
</script>

<template>
  <Drawer
    v-model:open="open"
    :title="inv ? `发票详情 · ${inv.no}` : '发票详情'"
    size="md"
    module="finance"
  >
    <div
      v-if="inv"
      class="mt-2 space-y-5 text-[12.5px]"
    >
      <div class="flex flex-wrap items-center gap-2">
        <span
          class="rounded-full px-2.5 py-0.5 text-[12px] font-semibold"
          :class="payClass(inv.pay)"
        >{{ inv.pay }}</span>
        <span
          v-if="inv.dir === '销项'"
          class="rounded-full px-2.5 py-0.5 text-[12px] font-semibold"
          :class="linkClass(inv.linkStatus)"
        >{{ inv.linkStatus || '待关联结算' }}</span>
        <span
          v-if="inv.dir === '销项'"
          class="text-ink-3"
        >关联金额 {{ moneyText(inv.linkedAmount ?? '0.00') }}</span>
      </div>

      <section class="rounded-[10px] border border-line bg-panel p-4">
        <div class="mb-3 text-[13px] font-bold text-ink">
          票面确认值
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-2.5">
          <div><span class="text-ink-3">发票号码：</span>{{ inv.no }}</div>
          <div><span class="text-ink-3">开票日期：</span>{{ inv.date }}</div>
          <div><span class="text-ink-3">发票类型：</span>{{ inv.type }}</div>
          <div><span class="text-ink-3">税率：</span>{{ inv.tax }}</div>
          <div><span class="text-ink-3">抵扣方式：</span>{{ inv.deduct }}</div>
          <div><span class="text-ink-3">价税合计：</span>{{ money(inv.amount) }}</div>
          <div><span class="text-ink-3">不含税金额：</span>{{ inv.amountExcl ? moneyText(inv.amountExcl) : '—' }}</div>
          <div><span class="text-ink-3">税额：</span>{{ inv.taxAmount ? moneyText(inv.taxAmount) : '—' }}</div>
          <div><span class="text-ink-3">购方名称：</span>{{ inv.buyerName || '—' }}</div>
          <div><span class="text-ink-3">购方税号：</span>{{ inv.buyerTaxId || '—' }}</div>
          <div><span class="text-ink-3">销方名称（开票主体）：</span>{{ inv.sellerName || '—' }}</div>
          <div><span class="text-ink-3">销方税号：</span>{{ inv.sellerTaxId || '—' }}</div>
          <div><span class="text-ink-3">客户：</span>{{ inv.customerShort || inv.customer }}</div>
          <div><span class="text-ink-3">关联项目：</span>{{ projName }}</div>
        </div>
      </section>

      <section class="rounded-[10px] border border-line bg-panel p-4">
        <div class="mb-3 text-[13px] font-bold text-ink">
          原始凭证与识别对照
        </div>
        <div
          v-if="attachments.length"
          class="space-y-1.5"
        >
          <div
            v-for="(a, i) in attachments"
            :key="a.id || `${a.name}-${i}`"
            class="flex items-center justify-between gap-3 rounded-[8px] border border-line bg-canvas px-3 py-2"
          >
            <div class="min-w-0">
              <div class="truncate font-semibold text-ink">
                {{ a.name }}
              </div>
              <div class="text-[11.5px] text-ink-3">
                {{ a.path || '无实体件' }}
              </div>
            </div>
            <a
              v-if="a.path"
              :href="fileUrl(a.path)"
              target="_blank"
              rel="noopener"
              class="shrink-0 text-[12px] font-semibold text-accent hover:underline"
            >查看原件</a>
          </div>
        </div>
        <div
          v-else
          class="text-ink-3"
        >
          未上传发票原件
        </div>
        <div
          v-if="ocrRows.length"
          class="mt-3 overflow-x-auto"
        >
          <div class="min-w-[520px] text-[12px]">
            <div class="grid grid-cols-[110px_1fr_1fr_1.2fr] gap-x-2 border-b border-line py-1.5 font-semibold text-ink-3">
              <div>字段</div>
              <div>OCR 原值</div>
              <div>确认值</div>
              <div>提交前差异</div>
            </div>
            <div
              v-for="r in ocrRows"
              :key="r.key"
              class="grid grid-cols-[110px_1fr_1fr_1.2fr] gap-x-2 border-b border-line/60 py-1.5"
              :class="r.diff ? 'bg-warn-soft/40' : ''"
            >
              <div class="text-ink-2">
                {{ r.name }}
              </div>
              <div class="font-mono text-ink-2">
                {{ r.raw }}
              </div>
              <div class="font-semibold text-ink">
                {{ r.confirmed }}
              </div>
              <div
                class="font-mono"
                :class="r.diff ? 'text-warn' : 'text-ink-3'"
              >
                {{ r.diff || '—' }}
              </div>
            </div>
          </div>
        </div>
        <div
          v-else
          class="mt-3 text-ink-3"
        >
          暂无 OCR 识别记录（手工录入）
        </div>
      </section>

      <section
        v-if="inv.dir === '销项'"
        class="rounded-[10px] border border-line bg-panel p-4"
      >
        <div class="mb-3 text-[13px] font-bold text-ink">
          关联客户结算期
        </div>
        <div
          v-if="links.length"
          class="space-y-1.5"
        >
          <div
            v-for="l in links"
            :key="l.settleId"
            class="flex flex-wrap items-center justify-between gap-2 rounded-[8px] border border-line bg-canvas px-3 py-2"
          >
            <div>
              <span class="font-semibold text-ink">{{ l.attributionMonth || '—' }} 月</span>
              <span class="ml-2 text-ink-3">{{ l.startOn || '—' }} ~ {{ l.endOn || '—' }}</span>
            </div>
            <div class="flex items-center gap-2">
              <div class="text-ink-2">
                关联金额 <b class="text-ink">{{ moneyText(l.linkAmount) }}</b>
                <span class="ml-2 text-ink-3">当前结算 {{ moneyText(l.settleAmount) }}</span>
              </div>
              <button
                v-if="canEdit"
                class="btn sm"
                type="button"
                @click="startUnlink(l)"
              >
                <Unlink class="h-3.5 w-3.5" /> 解除关联
              </button>
            </div>
          </div>
        </div>
        <div
          v-else
          class="text-warn"
        >
          待关联结算：可先开票入账并生成应收单，待商务录入结算期后再补关联（不改开票月与回款月）。
        </div>
      </section>

      <ArInvoiceDiffPanel
        v-if="inv.dir === '销项'"
        :invoice="inv"
        :can-explain="canExplain"
        :can-confirm="canConfirm"
      />

      <section
        v-if="hasReceipt"
        class="rounded-[10px] border border-line bg-panel p-4"
      >
        <div class="mb-3 text-[13px] font-bold text-ink">
          应收回款
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-2.5">
          <div><span class="text-ink-3">应收单号：</span>{{ inv.receivableId }}</div>
          <div><span class="text-ink-3">应收状态：</span>{{ inv.receivableState || '—' }}</div>
          <div><span class="text-ink-3">实际到账日：</span>{{ inv.receivedOn || '—' }}</div>
          <div><span class="text-ink-3">到账金额：</span>{{ inv.receivableAmount ? moneyText(inv.receivableAmount) : '—' }}</div>
          <div
            v-if="receiptDiffShown"
            class="col-span-2 font-semibold text-down"
          >
            到账差异（到账金额 − 发票价税合计）：{{ receiptDiffShown }}
          </div>
        </div>
      </section>
    </div>

    <template
      v-if="inv && canEdit"
      #footer
    >
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
        <button
          class="btn"
          @click="startLink"
        >
          <Link2 class="h-3.5 w-3.5" /> 关联结算
        </button>
        <button
          class="btn primary"
          @click="startCorrect"
        >
          <Pencil class="h-3.5 w-3.5" /> 更正发票
        </button>
      </div>
    </template>
  </Drawer>

  <ConfirmBox
    v-if="unlinkOpen && unlinkTarget"
    title="解除客户结算期关联"
    :consequence="`将解除发票 ${inv?.no ?? ''} 与 ${unlinkTarget.attributionMonth || '该'} 月客户结算期的关联，并自动重新核对逐票结算开票差异；操作会写入统一业务时间线。`"
    ok-text="确认解除"
    :busy="unlinkBusy"
    @close="closeUnlink"
    @ok="doUnlink"
  >
    <div class="mt-2">
      <div class="text-[12.5px] font-semibold text-ink-2">
        解除原因<span class="text-down">*</span>
      </div>
      <input
        v-model="unlinkReason"
        aria-label="解除原因"
        placeholder="请填写解除原因（必填，写入业务时间线）"
        class="inp mt-1.5 h-9 w-full text-[13px]"
      >
    </div>
    <div
      v-if="unlinkErr"
      class="mt-2 text-[12.5px] font-semibold text-down"
    >
      {{ unlinkErr }}
    </div>
  </ConfirmBox>
</template>
