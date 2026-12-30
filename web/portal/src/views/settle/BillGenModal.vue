<script setup lang="ts">
// 发起结算单 (门户自服务版, 2026-10-20 拍板: 结算单发起只能由供应商在门户发起)
// 与已删的主站 SettleBillGenModal 分工: 那份按全部供应商聚合是「代发」形状, 这份只看自己
// sid 的可发起分组; 框架协议号/签署日期只读展示档案当前值 (2026-11-25 起维护口在资料页,
// 发起不再填号也不回写; generateBillsFor 同一数据层出口)。
// 全部可结算申请一次性成单, 不能挑 (0924-2 第 9 条): 分组清单是「看清楚哪些会进单」, 不是选择器。
// 2026-12-11 收款账户发起时必选绑定: 下拉选本供应商账户 (含备用), 本次成单全部共用,
// 我方受理前只读展示不再选账户; 无账户拦发起 (服务端 STL-0039 同口径)。
import { computed, ref, watch } from 'vue'
import { X } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import { defaultAcct, pendingGeneration } from '@/biz/settle'
import type { BillGenGroup } from '@/biz/settle'
import { SETTLE_APPLIES, SETTLE_BILLS, generateBillsFor, supOf } from '@/data/settles'
import { money } from '@/utils/format'
import { moneySum } from '@/biz/money'

const props = defineProps<{ open: boolean, sid: string, who: string }>()
const emit = defineEmits<{ close: [], saved: [string[]] }>()

const groups = ref<BillGenGroup[]>([])
const busy = ref(false)
const err = ref('')
const total = computed(() => moneySum(groups.value.map((g) => g.amount)))
/** 档案当前协议号/签署日期 (成单前置: 缺任一服务端 STL-0034 拦截, 这里同步禁提交) */
const profile = computed(() => supOf(props.sid))
const agreementReady = computed(() => {
  const p = profile.value
  return !!p && !!p.agreementNo.trim() && !!p.agreementSignedOn
})
/** 收款账户 (发起时必选, 本次成单全部共用): 选项 = 本供应商全部账户含备用, 默认主账户优先 */
const accounts = computed(() => profile.value?.accounts ?? [])
const selAcct = ref('')
const acctOptions = computed(() => accounts.value.map((x) => ({ v: x.acct, t: `${x.bank} · ${x.acct}${x.def ? '（主账户）' : ''}` })))
const ready = computed(() => agreementReady.value && !!selAcct.value)

watch(() => props.open, (v) => {
  // immediate: ?gen=1 直达时页面挂载前 genOpen 已置真, 不吃变更就永远空白
  if (!v || !props.sid) return
  err.value = ''
  groups.value = pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, props.sid)
  selAcct.value = defaultAcct(profile.value?.accounts)?.acct ?? ''
}, { immediate: true })
// 供应商台账晚于弹窗就绪时，账户到位后自动回填默认账户（已手选且在列则不动）
watch(() => profile.value?.accounts, (list) => {
  if (!props.open || !list?.length) return
  if (!selAcct.value || !list.some((x) => x.acct === selAcct.value)) {
    selAcct.value = defaultAcct(list)?.acct ?? ''
  }
}, { immediate: true })

async function doGen(): Promise<void> {
  if (busy.value || !groups.value.length || !ready.value) return
  busy.value = true
  err.value = ''
  try {
    const { created } = await generateBillsFor(props.sid, { who: props.who, acct: selAcct.value })
    const ids = created.map((b) => b.id)
    emit('saved', ids)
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
    class="fixed inset-0 z-50 flex items-center justify-center"
  >
    <div class="absolute inset-0 bg-ink/35" />
    <div class="relative max-h-[86vh] w-[560px] max-w-[92vw] overflow-y-auto rounded-lg bg-panel p-7 shadow-[0_18px_50px_rgba(0,0,0,.22)]">
      <div class="flex items-start justify-between">
        <div class="text-[18px] font-bold text-ink">
          发起结算单
        </div>
        <button
          class="icon-btn"
          @click="emit('close')"
        >
          <X class="h-[16px] w-[16px]" />
        </button>
      </div>
      <div class="mt-3 text-[13px] leading-[1.8] text-ink-2">
        把同一付款月份、同一打款公司的已结算申请汇总到一起，出一张单，交我方受理。<br>
        发起后进入「已发起」；我方受理前可在列表撤回，受理后不能撤回。<br>
        全部可结算申请<b class="text-ink">一次性成单，不能挑</b>；提交后明细就锁定了。
      </div>

      <template v-if="groups.length">
        <div class="mt-4 space-y-2.5">
          <div
            v-for="g in groups"
            :key="`${g.payMonth}|${g.payer}`"
            class="rounded-[10px] border border-line bg-panel-2 px-4 py-3"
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
          </div>
          <div class="flex justify-end px-1 text-[13px] font-semibold text-ink">
            合计 <span class="num ml-2">{{ money(total) }}</span>
          </div>
        </div>

        <!-- 收款账户（发起时必选，本次成单全部共用；我方受理前只读展示） -->
        <div class="mt-4">
          <div class="mb-1 text-[13px] font-semibold text-ink">
            收款账户 <span class="text-down">*</span>
          </div>
          <OaSelect
            v-if="accounts.length"
            v-model="selAcct"
            class="w-full"
            size="md"
            :options="acctOptions"
          />
          <div
            v-else
            class="text-[12.5px] font-semibold text-down"
          >
            未维护收款账户，请先在「我的资料」完善收款账户后再发起。
          </div>
          <div
            v-if="accounts.length"
            class="mt-1.5 text-[12px] leading-[1.7] text-ink-3"
          >
            本次发起的全部结算单共用该账户，我方受理前只读展示；发起后如需更换，请在我方受理前撤回重新发起。
          </div>
        </div>

        <div class="mt-4 grid grid-cols-2 gap-3 rounded-[10px] border border-line bg-panel-2 px-4 py-3 text-[12.5px] leading-[1.7]">
          <div>
            <div class="text-ink-3">
              框架协议号
            </div>
            <div class="font-semibold text-ink">
              {{ profile?.agreementNo || '未维护' }}
            </div>
          </div>
          <div>
            <div class="text-ink-3">
              签署日期
            </div>
            <div class="font-semibold text-ink">
              {{ profile?.agreementSignedOn || '未维护' }}
            </div>
          </div>
        </div>
        <div
          v-if="!agreementReady"
          class="mt-2 text-[12.5px] font-semibold text-down"
        >
          框架协议号或签署日期未维护，无法发起结算单。
        </div>

        <div
          v-if="err"
          class="mt-2 text-[12.5px] font-semibold text-down"
        >
          {{ err }}
        </div>
        <div class="mt-5 flex justify-end gap-2">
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
            {{ busy ? '发起中…' : `发起结算单（${groups.length} 张申请）` }}
          </button>
        </div>
      </template>
      <template v-else>
        <div class="mt-6 grid justify-items-center py-8 text-center">
          <div class="text-[13.5px] font-semibold text-ink">
            现在没有可发起的结算申请
          </div>
          <div class="mt-1 max-w-[40ch] text-[12.5px] leading-[1.7] text-ink-3">
            已结算且还没挂进任何结算单的申请才会出现在这里；被退回的单里释放出来的申请会重新可发起。
          </div>
          <button
            class="btn mt-4"
            @click="emit('close')"
          >
            知道了
          </button>
        </div>
      </template>
    </div>
  </div>
</template>
