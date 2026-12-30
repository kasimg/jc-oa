<script setup lang="ts">
// 发起页选人区块 (刀① 自 ApprovalApplyModal 抽出控文件长): 单人节点选人 + 自选抄送 + 手选审批链
// 三块同屏相邻、同吃 flowdef 读口允许集, 收成一个组合件; 选定态全由父级持有 (提交硬拦与
// 请求体在弹窗), 本件只渲染与回抛。
import { APPROVAL_USERS, NODE_SOURCE_OPTIONS, type SingleChoiceNodeRow } from '@/data/approval'
import ApprovalUserPickList from '@/components/ApprovalUserPickList.vue'
import OaSelect from '@/components/OaSelect.vue'

const props = defineProps<{
  /** 单人节点候选 (flowdef 读口 singleNodes; 服务端已按物化同源展开) */
  singleNodes: SingleChoiceNodeRow[]
  /** 抄送选择器开 (模板含自选抄送/自选追加节点) */
  showCc: boolean
  /** 手选审批链开 (无定义/含申请人自选节点) */
  manualChain: boolean
  /** 手选区提示词 (data 层单源) */
  chainNote: string
  ccMax: number
  chainMax: number
  /** 自选抄送允许集 (null = 不限) */
  ccAllowed: string[] | null
  /** 手选审批链允许集 (null = 不限) */
  approverAllowed: string[] | null
}>()

const chain = defineModel<string[]>('chain', { required: true })
const cc = defineModel<string[]>('cc', { required: true })
const picks = defineModel<Record<number, string>>('picks', { required: true })

/** id → 显示名 (链路预览同口径: 全启用账号池反查, 缺行折编号) */
function nameOf(id: string): string {
  return APPROVAL_USERS.find((u) => u.id === id)?.name ?? `用户 #${id}`
}
/** 某节点候选 (人名反查同上口径) */
function singleOptsFor(i: number): { v: string, t: string }[] {
  return (props.singleNodes[i]?.userIds ?? []).map((id) => ({ v: id, t: nameOf(id) }))
}
/** 某节点来源词 (选项文案单源 NODE_SOURCE_OPTIONS) */
function singleSourceLabel(i: number): string {
  return NODE_SOURCE_OPTIONS.find((o) => o.key === props.singleNodes[i]?.source)?.label ?? '单人节点'
}
function pickSingle(i: number, v: string): void {
  picks.value = { ...picks.value, [i]: v }
}
</script>

<template>
  <!-- 单人节点选人 (刀①: 范围解析多人时发起人每节点定一人; 必选) -->
  <div v-if="singleNodes.length">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">单人审批节点选人</label>
    <div class="space-y-2">
      <div
        v-for="(sn, si) in singleNodes"
        :key="si"
      >
        <p class="mb-1 text-[11.5px] text-ink-3">
          单人节点 {{ si + 1 }} · {{ singleSourceLabel(si) }}（候选 {{ sn.userIds.length }} 人）
        </p>
        <OaSelect
          :model-value="picks[si] ?? ''"
          class="w-full"
          size="md"
          :options="singleOptsFor(si)"
          placeholder="从范围内选一名审批人"
          @update:model-value="(v: string) => pickSingle(si, v)"
        />
      </div>
    </div>
  </div>

  <!-- 自选抄送 (严格跟随模板刀: 仅模板含申请人自选抄送节点才出; 选中即入列) -->
  <div v-if="showCc">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">抄送人（可空，至多 {{ ccMax }} 人）</label>
    <ApprovalUserPickList
      v-model="cc"
      :max="ccMax"
      :allowed-user-ids="ccAllowed"
      placeholder="（选择抄送人）"
      remove-title="移出抄送"
    />
  </div>

  <!-- 审批链手选 (解耦刀收窄: 仅无定义/停用/含申请人自选节点时出; 选中即入链) -->
  <div v-if="manualChain">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">审批链（第 {{ chain.length + 1 }} 级，至多 {{ chainMax }} 级）</label>
    <ApprovalUserPickList
      v-model="chain"
      :max="chainMax"
      :allowed-user-ids="approverAllowed"
      placeholder="（选择审批人）"
      numbered
      remove-title="移出审批链"
    />
    <p
      v-if="chainNote"
      class="mt-2 text-[11.5px] text-ink-3"
    >
      {{ chainNote }}
    </p>
  </div>
</template>