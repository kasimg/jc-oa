<script setup lang="ts">
// 结算申请删除确认弹窗: 逐行详情 + 关联结算单 + 分场景风险提示 (确认钮走缺省 danger 档)
import { computed } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import { applyDeleteModal } from '@/biz/settleDelete'
import { SETTLE_BILLS, projName, supName } from '@/data/settles'
import type { SettleApply } from '@/data/settles'
import { money } from '@/utils/format'

const props = withDefaults(defineProps<{
  rows: SettleApply[] | null
  busy?: boolean
}>(), { busy: false })
const emit = defineEmits<{ close: []; ok: [] }>()
const model = computed(() => (props.rows?.length ? applyDeleteModal(props.rows, SETTLE_BILLS) : null))
/** 危险拦截态 = 不可直接删除：只给关闭钮，不提供可点击的删除确认 */
const danger = computed(() => model.value?.level === 'danger')
function onOk(): void {
  if (danger.value) emit('close')
  else emit('ok')
}
</script>

<template>
  <ConfirmBox
    v-if="rows && model"
    :title="model.title"
    :ok-text="danger ? '关闭' : '删除'"
    :cancel-text="danger ? '' : '取消'"
    :ok-variant="danger ? 'plain' : 'danger'"
    :busy="busy"
    @close="emit('close')"
    @ok="onOk"
  >
    <div
      class="mt-4 space-y-3 rounded-[10px] px-4 py-3 text-[13px] leading-[1.7] text-ink-2"
      :class="model.level === 'danger' ? 'bg-down-soft' : model.level === 'warn' ? 'bg-warn-soft' : 'bg-info-soft'"
    >
      <div
        v-for="r in model.rows"
        :key="r.id"
        class="border-b border-line pb-2 last:border-b-0 last:pb-0"
      >
        <div>
          <b class="text-ink">{{ r.id }}</b> · {{ projName(r.proj) || r.proj }} · {{ r.supplierName || supName(r.sup) || r.sup }} · {{ money(r.amount) }} 元 · {{ r.state }}
        </div>
        <div
          v-if="r.bill"
          class="mt-0.5 text-[12.5px] text-ink-2"
        >
          关联结算单 <b class="text-ink">{{ r.bill.id }}</b>（{{ r.bill.state }}，金额 {{ money(r.bill.amount) }} 元，已付 {{ money(r.bill.paidAmount) }} 元）
        </div>
      </div>
      <ul class="list-disc space-y-1 pl-5">
        <li
          v-for="(risk, i) in model.risks"
          :key="i"
        >
          {{ risk }}
        </li>
      </ul>
    </div>
  </ConfirmBox>
</template>
