<script setup lang="ts">
// 发起结算单 (门户自服务版, ADR 0019): 按「付款月份 × 打款公司」分组独立选择收款账户
// (默认预填默认账户; 下拉展示银行/账号/开户名/备注/默认标记; 无账户拦发起, 服务端 STL-0039 同口径)。
import { computed, ref, watch } from 'vue'
import { X } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import { defaultAcct, pendingGeneration } from '@/biz/settle'
import type { BillGenGroup } from '@/biz/settle'
import { SETTLE_APPLIES, SETTLE_BILLS, generateBillsFor, supOf } from '@/data/settles'
import { isAgreementComplete } from '@/data/supFields'
import { refreshSuppliers } from '@/data/suppliers'
import { money } from '@/utils/format'
import { moneySum } from '@/biz/money'

const props = defineProps<{ open: boolean, sid: string, who: string }>()
const emit = defineEmits<{ close: [], saved: [string[]] }>()

const groups = ref<BillGenGroup[]>([])
const busy = ref(false)
const err = ref('')
const total = computed(() => moneySum(groups.value.map((g) => g.amount)))
const profile = computed(() => supOf(props.sid))
const agreements = computed(() => (profile.value?.agreements ?? []).filter((a) => a.id && isAgreementComplete(a)))
const agreementOptions = computed(() => agreements.value.map((a) => ({
  v: a.id!,
  t: [a.agreementNo, a.signedOn, a.remark, a.def ? '[默认]' : ''].filter(Boolean).join(' · '),
})))
const groupAgreementMap = ref<Record<string, string>>({})

function fillDefaultAgreements(): void {
  const def = agreements.value.find((a) => a.def) ?? agreements.value[0]
  for (const group of groups.value) {
    const key = groupKey(group)
    if (!agreements.value.some((a) => a.id === groupAgreementMap.value[key])) {
      groupAgreementMap.value[key] = def?.id ?? ''
    }
  }
}

/** 本供应商全部收款账户（默认账户优先预填） */
const accounts = computed(() => profile.value?.accounts ?? [])
const groupAcctMap = ref<Record<string, string>>({})

function groupKey(g: BillGenGroup): string {
  return `${g.payMonth}|${g.payer}`
}

const acctOptions = computed(() => accounts.value.map((x) => {
  const label = [
    x.bank,
    x.acct,
    x.holder,
    x.remark ? `（${x.remark}）` : '',
  ].filter(Boolean).join(' · ')
  return { v: x.acct, t: `${label}${x.def ? ' [默认]' : ''}` }
}))

function fillDefaultAccounts(): void {
  const def = defaultAcct(accounts.value)?.acct ?? ''
  if (!def) return
  const next = { ...groupAcctMap.value }
  for (const g of groups.value) {
    const k = groupKey(g)
    if (!next[k] || !accounts.value.some((x) => x.acct === next[k])) {
      next[k] = def
    }
  }
  groupAcctMap.value = next
}

const allGroupsPicked = computed(() =>
  groups.value.length > 0 && groups.value.every((g) => !!groupAcctMap.value[groupKey(g)]),
)
const ready = computed(() => agreements.value.length > 0 && groups.value.every((g) => !!groupAgreementMap.value[groupKey(g)]) && accounts.value.length > 0 && allGroupsPicked.value)

watch(() => props.open, (v) => {
  if (!v || !props.sid) return
  err.value = ''
  groups.value = pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, props.sid)
  void refreshSuppliers().catch(() => {})
  groupAgreementMap.value = {}
  fillDefaultAgreements()
  groupAcctMap.value = {}
  fillDefaultAccounts()
}, { immediate: true })

// 供应商台账晚于弹窗就绪时，账户到位后自动为未选择分组回填默认账户
watch(agreements, fillDefaultAgreements)
watch(() => profile.value?.accounts, () => {
  if (!props.open) return
  fillDefaultAccounts()
}, { immediate: true })

async function doGen(): Promise<void> {
  if (busy.value || !groups.value.length || !ready.value) return
  busy.value = true
  err.value = ''
  try {
    const groupAccounts = groups.value.map((g) => {
      const pickedAcct = groupAcctMap.value[groupKey(g)] ?? ''
      const row = accounts.value.find((a) => a.acct === pickedAcct)
      return {
        payMonth: g.payMonth,
        payer: g.payer,
        agreementId: groupAgreementMap.value[groupKey(g)]!,
        ...(row?.id ? { accountId: row.id } : {}),
        acct: pickedAcct,
      }
    })
    const { created } = await generateBillsFor(props.sid, {
      who: props.who,
      acct: groupAccounts[0]?.acct ?? '',
      groupAccounts,
    })
    emit('saved', created.map((b) => b.id))
    emit('close')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div
    v-if="open"
    class="fixed inset-0 z-50 flex items-center justify-center p-2 sm:p-4"
    role="dialog"
    aria-modal="true"
    aria-label="发起结算单"
  >
    <div class="absolute inset-0 bg-ink/35" />
    <div class="relative flex max-h-[92vh] w-[600px] max-w-[calc(100vw-2rem)] flex-col overflow-hidden rounded-[10px] bg-bg shadow-[0_20px_52px_rgba(15,35,34,.22),0_0_0_1px_rgba(15,35,34,.08)]">
      <div class="flex h-[40px] shrink-0 items-center justify-between gap-2.5 border-b border-line bg-page/70 px-[14px]">
        <div class="flex min-w-0 items-center gap-2">
          <span class="h-[7px] w-[7px] shrink-0 rounded-full bg-accent" />
          <div class="truncate text-[13.5px] font-bold text-ink">
            发起结算单
          </div>
        </div>
        <button
          type="button"
          class="inline-flex h-[28px] w-[28px] shrink-0 items-center justify-center rounded-[7px] text-ink-3 transition-colors hover:bg-panel-2 hover:text-ink"
          aria-label="关闭"
          @click="emit('close')"
        >
          <X class="h-4 w-4" />
        </button>
      </div>

      <div class="min-h-0 flex-1 space-y-2.5 overflow-y-auto bg-bg px-[14px] py-[12px]">
        <div class="rounded-[10px] border border-accent/25 bg-gradient-to-r from-accent/[0.055] to-up/[0.03] px-3.5 py-2.5 text-[12.5px] leading-[1.65] text-ink-2">
          把同一付款月份、同一打款公司的已结算申请汇总到一起，出一张单，交我方受理。<br>
          发起后进入「已发起」；我方受理前可在列表撤回，受理后不能撤回。<br>
          全部可结算申请<b class="text-ink">一次性成单，不能挑</b>；每张待生成结算单可<b class="text-ink">独立选择框架协议和收款账户</b>。
        </div>

        <template v-if="groups.length">
          <div class="space-y-2.5">
            <div
              v-for="g in groups"
              :key="groupKey(g)"
              class="rounded-[10px] border border-line-2 bg-bg px-3.5 py-2.5"
            >
              <div class="flex flex-wrap items-baseline justify-between gap-2">
                <div class="text-[13.5px] font-semibold text-ink">
                  付款月份 {{ g.payMonth }} · {{ g.payer }}
                  <span
                    v-if="g.supplement"
                    class="badge plain ml-1"
                  >补结算</span>
                </div>
                <div class="num text-[13.5px] font-bold text-ink">
                  {{ money(g.amount) }}
                </div>
              </div>
              <div class="mt-1 text-[12px] text-ink-3">
                {{ g.applies.length }} 张申请（{{ g.applies.map((a) => a.id).join('、') }}）
                · 结算周期 {{ g.periods.join('、') }}
              </div>
              <div class="mt-2.5 space-y-2">
                <div>
                  <div class="mb-1 text-[12px] font-semibold text-ink-2">
                    本单收款账户 <span class="text-down">*</span>
                  </div>
                  <OaSelect
                    v-if="accounts.length"
                    v-model="groupAcctMap[groupKey(g)]"
                    class="w-full"
                    size="sm"
                    :options="acctOptions"
                  />
                </div>
                <div v-if="agreements.length">
                  <div class="mb-1 text-[12px] font-semibold text-ink-2">
                    本单框架协议 <span class="text-down">*</span>
                  </div>
                  <OaSelect
                    v-model="groupAgreementMap[groupKey(g)]"
                    class="w-full"
                    size="sm"
                    :options="agreementOptions"
                  />
                </div>
              </div>
            </div>
            <div class="flex justify-end px-1 text-[13px] font-semibold text-ink">
              合计 <span class="num ml-2">{{ money(total) }}</span>
            </div>
          </div>

          <div
            v-if="!accounts.length"
            class="text-[12.5px] font-semibold text-down"
          >
            未维护收款账户，请先在「我的资料」完善收款账户后再发起。
          </div>
          <div
            v-else
            class="text-[12px] leading-[1.7] text-ink-3"
          >
            发起后协议和账户会固化在结算单上，如需更换，请在我方受理前撤回重新发起。
          </div>

          <div
            v-if="!agreements.length"
            class="text-[12.5px] font-semibold text-down"
          >
            请先在「我的资料」登记框架协议号和签署日期，我方确认后即可选用。
          </div>

          <div
            v-if="err"
            class="text-[12.5px] font-semibold text-down"
          >
            {{ err }}
          </div>
        </template>
        <template v-else>
          <div class="grid justify-items-center rounded-[10px] border border-line-2 bg-bg py-8 text-center">
            <div class="text-[13.5px] font-semibold text-ink">
              现在没有可发起的结算申请
            </div>
            <div class="mt-1 max-w-[40ch] text-[12.5px] leading-[1.7] text-ink-3">
              已结算且还没挂进任何结算单的申请才会出现在这里；被退回的单里释放出来的申请会重新可发起。
            </div>
          </div>
        </template>
      </div>

      <div class="flex min-h-[44px] shrink-0 items-center justify-end gap-2 border-t border-line bg-page/70 px-[14px] py-1.5">
        <template v-if="groups.length">
          <button
            class="btn"
            @click="emit('close')"
          >
            取消
          </button>
          <button
            class="btn primary"
            :disabled="busy || !ready"
            @click="doGen"
          >
            {{ busy ? '发起中…' : `发起结算单（${groups.length} 组）` }}
          </button>
        </template>
        <button
          v-else
          class="btn"
          @click="emit('close')"
        >
          知道了
        </button>
      </div>
    </div>
  </div>
</template>
