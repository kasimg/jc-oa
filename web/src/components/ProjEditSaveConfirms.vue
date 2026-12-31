<script setup lang="ts">
// 项目维护弹窗保存前二次确认框组 (换客户解绑 / 改单位清空挂载方参考价)
import ConfirmBox from '@/components/ConfirmBox.vue'
import { unitResetConsequence, unitResetTitle } from '@/biz/projPricingDraft'

defineProps<{
  pendingCustomerUnlink: boolean
  customerUnlinkText: string
  pendingResetTargets: { suppliers: string[]; bases: string[] } | null
}>()

const emit = defineEmits<{
  closeUnlink: []
  confirmUnlink: []
  cancelUnitReset: []
  confirmUnitReset: []
}>()
</script>

<template>
  <ConfirmBox
    v-if="pendingCustomerUnlink"
    title="更换所属客户将解除原有单据关联"
    :consequence="customerUnlinkText"
    ok-text="确认更换并保存"
    cancel-text="取消"
    ok-variant="primary"
    @close="emit('closeUnlink')"
    @ok="emit('confirmUnlink')"
  />
  <ConfirmBox
    v-if="pendingResetTargets !== null"
    :title="unitResetTitle(pendingResetTargets)"
    :consequence="unitResetConsequence(pendingResetTargets)"
    ok-text="确认清空并保存"
    cancel-text="再想想"
    @close="emit('cancelUnitReset')"
    @ok="emit('confirmUnitReset')"
  />
</template>
