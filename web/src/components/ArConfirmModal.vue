<script setup lang="ts">
// 确认收款到账 (2026-10-14 自 views/ar/index.vue 抽出, A4 巨页拆分): 纯确认不可撤回, 已开票外项目状态不动
// (K3: 自绘居中壳收编 ConfirmBox, 对外 API props.row/emits close·done 不动, 消费方 views/ar 零 churn)
// ticket 05: 必填实际到账日 (yyyy-MM-dd), 不再默认操作当天; 回款按实际到账月与应收单项目归集。
import { computed, ref, watch } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OaDateField from '@/components/OaDateField.vue'
import { PROJECTS } from '@/data/projects'
import { PROJECT_STATES } from '@/biz/state-texts.gen';
import { arConfirmPay, type Receivable } from '@/data/receivables'
import { toast } from '@/stores/toast'
import { useDialogForm } from '@/composables/useDialogForm'

const props = defineProps<{ row: Receivable }>()
const emit = defineEmits<{ close: [], done: [] }>()
const receivedOn = ref('')

const cfProjNote = computed(() => {
  const r = props.row
  if (!r.proj) return ''
  const p = PROJECTS.find((x) => x.id === r.proj)
  if (!p || p.state === PROJECT_STATES.invoiced) return ''
  return `项目「${p.name}」当前不在「已开票」，确认后状态不动。`
})
const {
  err, saving, run: doConfirm, reset,
} = useDialogForm({
  // 必填前置: 行内红字保留 + toast err; toast 出口落 useDialogForm 入参 (T4 口径, 照 ArSettleFileModal 先例)
  validate: () => {
    if (!receivedOn.value) { toast('实际到账日必填', 'err'); return '实际到账日必填' }
    return ''
  },
  act: async () => {
    const id = props.row.id // await 前先抓单号, 防止响应行重注后引用换指
    try {
      await arConfirmPay(id, receivedOn.value)
    } catch (e) {
      toast(e instanceof Error ? e.message : String(e), 'err')
      throw e
    }
  },
  after: () => {
    toast('已确认收款，记为「已回款」')
    emit('close')
    emit('done')
  },
})
watch(() => props.row, () => {
  receivedOn.value = ''
  reset() // 换行重开时清掉上一单的报错
})
</script>

<template>
  <ConfirmBox
    title="确认收款到账"
    ok-text="确认已收款"
    cancel-text="取消"
    ok-variant="primary"
    :busy="saving"
    @close="emit('close')"
    @ok="doConfirm"
  >
    <div class="mt-2 text-[12.5px] leading-[1.8] text-ink-2">
      确认后这笔 <b class="font-mono">{{ row.id }}</b> 记为「已回款」。 这一步<b class="text-down">不能撤回</b>。
    </div>
    <div class="mt-3">
      <div class="text-[12.5px] font-semibold text-ink-2">
        实际到账日<span class="text-down">*</span>
      </div>
      <OaDateField
        v-model="receivedOn"
        class="mt-1.5 h-9 w-full text-[13px]"
        aria-label="实际到账日"
      />
    </div>
    <div
      v-if="cfProjNote"
      class="mt-3 rounded-[9px] bg-warn-soft px-3.5 py-2.5 text-[11.5px] leading-[1.7] text-warn"
    >
      {{ cfProjNote }}
    </div>
    <div
      v-if="err"
      class="mt-3 text-[12.5px] font-semibold text-down"
    >
      {{ err }}
    </div>
  </ConfirmBox>
</template>
