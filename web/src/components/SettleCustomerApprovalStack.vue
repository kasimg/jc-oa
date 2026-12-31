<script setup lang="ts">
// 客户结算明细抽屉的审批叠层 (自 SettleCustomerDetailDrawer 拆出守文件行数上限):
// 审批详情 z-[70] + 通过确认 / 驳回 Drawer / 撤回确认 / 修改重提 z-[80], 文案与层级沿用原入口。
import { computed } from 'vue'
import { Ban, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import ProjSettleInitModal from '@/components/ProjSettleInitModal.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import { applyPassLabels, rejectModalTitle } from '@/biz/settle'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { SETTLE_CUSTOMER_APPROVAL_Z, SETTLE_CUSTOMER_CONFIRM_Z } from '@/biz/settleCustomer'
import { useFormDirty } from '@/composables/useFormDirty'
import type { Project } from '@/data/projects'
import type { SettleApply } from '@/data/settles'

const rejectNote = defineModel<string>('rejectNote', { required: true })

const props = defineProps<{
  approvalOpen: boolean
  applyRow: SettleApply | null
  applyRows: SettleApply[]
  passTarget: SettleApply | null
  passErr: string
  rejectTarget: SettleApply | null
  rejectMsg: string
  withdrawAsk: SettleApply[] | null
  initOpen: boolean
  initRow: SettleApply | null
  project: Project | null
  saving: boolean
}>()

const { isDirty: rejectDirty } = useFormDirty(() => rejectNote.value, () => !!props.rejectTarget)
const hasUpperOverlay = computed(() => (
  Boolean(props.passTarget) || Boolean(props.rejectTarget) || Boolean(props.withdrawAsk) || props.initOpen
))
const ignoreUpperEsc = (): void => {}

defineEmits<{
  closeApproval: []
  pass: [note: string]
  reject: [note: string]
  forceReturn: [note: string]
  withdraw: []
  edit: []
  closePass: []
  okPass: []
  closeReject: []
  confirmReject: []
  closeWithdraw: []
  confirmWithdraw: []
  closeInit: []
  resubmitSaved: []
}>()
</script>

<template>
  <!-- 审批详情 (z-[70]): 与结算记录面板同款 SettleDetailModal, 页脚动作事件全接 -->
  <SettleDetailModal
    v-if="approvalOpen && applyRow"
    :apply="applyRow"
    :rows="applyRows"
    :busy="saving"
    :before-close="hasUpperOverlay ? ignoreUpperEsc : null"
    :z-index="SETTLE_CUSTOMER_APPROVAL_Z"
    @close="$emit('closeApproval')"
    @pass="(note) => $emit('pass', note)"
    @reject="(note) => $emit('reject', note)"
    @force-return="(note) => $emit('forceReturn', note)"
    @withdraw="$emit('withdraw')"
    @edit="$emit('edit')"
  />

  <!-- 通过确认 (z-[80]): 标题/确认钮/后果段与结算记录面板同源 -->
  <ConfirmBox
    v-if="passTarget"
    :z-index="SETTLE_CUSTOMER_CONFIRM_Z"
    :title="applyPassLabels(passTarget.state).title"
    :ok-text="applyPassLabels(passTarget.state).ok"
    cancel-text="取消"
    ok-variant="primary"
    :busy="saving"
    @close="$emit('closePass')"
    @ok="$emit('okPass')"
  >
    <div class="mt-1 text-[12.5px] text-ink-3">
      {{ passTarget.id }} · {{ applyPassLabels(passTarget.state).title }}
    </div>
    <div
      v-if="passErr"
      class="mt-3 text-[12.5px] font-semibold text-down"
    >
      {{ passErr }}
    </div>
  </ConfirmBox>

  <!-- 已结算后驳回二次确认 (z-[80]): 已在内联框填好原因时直接确认, 与结算记录面板同形 -->
  <ConfirmBox
    v-if="rejectTarget && rejectTarget.state === APPLY_STATES.done && rejectNote.trim()"
    :z-index="SETTLE_CUSTOMER_CONFIRM_Z"
    :title="rejectModalTitle(rejectTarget.state)"
    :consequence="`将「${rejectTarget.id}」从已结算退回给发起人，改完须重走全链。原因：${rejectNote}`"
    ok-text="驳回"
    cancel-text="取消"
    ok-variant="danger"
    :busy="saving"
    @close="$emit('closeReject')"
    @ok="$emit('confirmReject')"
  >
    <div
      v-if="rejectMsg"
      class="mt-2 text-[12.5px] font-semibold text-down"
    >
      {{ rejectMsg }}
    </div>
  </ConfirmBox>

  <!-- 驳回 / 财务驳回 (意见必填, z-[80]): 无预填意见时的兜底侧抽屉 -->
  <Drawer
    v-else-if="rejectTarget"
    :open="true"
    size="sm"
    :title="rejectModalTitle(rejectTarget.state)"
    :z-index="SETTLE_CUSTOMER_CONFIRM_Z"
    :dirty="rejectDirty"
    :busy="saving"
    @close="$emit('closeReject')"
  >
    <template #subtitle>
      {{ rejectTarget.id }} · {{ rejectTarget.supplierName || rejectTarget.sup }}
    </template>

    <div class="space-y-3">
      <div class="rounded-[8px] border border-warn/30 bg-warn-soft px-3.5 py-2.5 text-[12.5px] leading-[1.7] text-ink-2">
        {{ rejectTarget.state === APPLY_STATES.done
          ? '这张申请会从「已结算」退回给发起人，改完要重新走一遍全部审批节点。'
          : '驳回一律回到发起人（PM），不退回上一节点。' }}
      </div>

      <OaModalCard>
        <OaFormField
          label="意见"
          required
          :error="rejectMsg"
        >
          <OaTextarea
            v-model="rejectNote"
            :placeholder="rejectTarget.state === APPLY_STATES.done ? '如：数量与客户口径不一致' : '如：付款方式改为月末全付'"
          />
        </OaFormField>
      </OaModalCard>
    </div>

    <template
      v-if="rejectMsg"
      #footer-hint
    >
      <span class="font-semibold text-down">{{ rejectMsg }}</span>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="$emit('closeReject')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn danger"
          :disabled="saving"
          @click="$emit('confirmReject')"
        >
          <Ban class="h-3.5 w-3.5" /> 驳回
        </button>
      </div>
    </template>
  </Drawer>

  <!-- 撤回确认 (z-[80]): 同款确认框后 withdrawApply -->
  <ConfirmBox
    v-if="withdrawAsk"
    :z-index="SETTLE_CUSTOMER_CONFIRM_Z"
    title="撤回结算申请"
    ok-text="撤回"
    cancel-text="取消"
    :busy="saving"
    @close="$emit('closeWithdraw')"
    @ok="$emit('confirmWithdraw')"
  >
    <div class="mt-1 text-[12.5px] text-ink-3">
      {{ withdrawAsk[0]?.id }} · {{ withdrawAsk[0]?.supplierName || withdrawAsk[0]?.sup }}
    </div>
  </ConfirmBox>

  <!-- 修改重提 (z-[80]): 同款 ProjSettleInitModal; 常挂载以便 open 由 false→true 触发内部初始化 -->
  <ProjSettleInitModal
    :open="initOpen"
    :project="project"
    :sup-id="initRow?.sup ?? ''"
    :exist="initRow"
    :z-index="SETTLE_CUSTOMER_CONFIRM_Z"
    @close="$emit('closeInit')"
    @saved="$emit('resubmitSaved')"
  />
</template>
