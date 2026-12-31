<script setup lang="ts">
// 条件分支规则编辑卡片 (从 FlowNodeDrawer 拆分，保持单文件行数在红线内)
import { Plus, X } from 'lucide-vue-next'
import MultiSelect from '@/components/MultiSelect.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import {
  CONDITION_DIMS, DURATION_OP_BETWEEN, INITIATOR_KINDS,
  conditionDimText, conditionText, dimIsSetValued,
  type FlowConditionInput, type FlowNodeInput,
} from '@/data/approval'

interface Opt { v: string; t: string; disabled?: boolean }
type FlowBranch = NonNullable<FlowNodeInput['branches']>[number]

defineProps<{
  focusedBranch: { branch: FlowBranch; index: number } | null
  dimSelectOpts: Opt[]
  deptOpts: Opt[]
  leaveOpts: Opt[]
  empTagOpts: Opt[]
  memberOpts: Opt[]
  initiatorKindOpts: Opt[]
  opOpts: Opt[]
  onDimPick: (c: FlowConditionInput, v: string) => void
  onInitiatorKindPick: (target: { initiatorKind?: number | null; values?: string[] }, v: string) => void
  onOpPick: (c: FlowConditionInput, v: string) => void
  addCondition: (branch: { conditions: FlowConditionInput[] }) => void
}>()

const emit = defineEmits<{
  updateBranchName: [name: string]
  removeCondition: [index: number]
}>()

function condHint(c: FlowConditionInput): string {
  if (dimIsSetValued(c.dim) && c.values.length) return conditionText(c)
  if (!dimIsSetValued(c.dim) && c.value !== null) return conditionText(c)
  return ''
}
</script>

<template>
  <OaModalCard
    v-if="focusedBranch"
    title="条件分支规则"
  >
    <div class="flex items-center gap-2">
      <input
        :value="focusedBranch.branch.name"
        class="inp h-8 iw-m text-[12.5px]"
        maxlength="50"
        placeholder="分支名"
        @input="emit('updateBranchName', ($event.target as HTMLInputElement).value)"
      >
      <span class="ml-auto text-[11.5px] text-ink-3">优先级 {{ focusedBranch.index + 1 }}（= 位置，自动编号）</span>
    </div>
    <div class="mt-2.5 space-y-2">
      <div
        v-for="(c, ci) in focusedBranch.branch.conditions"
        :key="ci"
        class="rounded-[8px] border border-line/70 px-2.5 py-2"
      >
        <div class="flex flex-wrap items-center gap-2">
          <OaSelect
            :model-value="c.dim"
            class="iw-s"
            size="sm"
            :options="dimSelectOpts"
            @update:model-value="onDimPick(c, $event)"
          />
          <MultiSelect
            v-if="c.dim === CONDITION_DIMS.dept"
            v-model="c.values"
            class="w-auto min-w-0 flex-1"
            :options="deptOpts"
            placeholder="打字搜索部门"
          />
          <MultiSelect
            v-else-if="c.dim === CONDITION_DIMS.leaveType"
            v-model="c.values"
            class="w-auto min-w-0 flex-1"
            :options="leaveOpts"
            placeholder="打字搜索假期类型"
          />
          <MultiSelect
            v-else-if="c.dim === CONDITION_DIMS.empTag"
            v-model="c.values"
            class="w-auto min-w-0 flex-1"
            :options="empTagOpts"
            placeholder="打字搜索员工标签"
          />
          <template v-else-if="c.dim === CONDITION_DIMS.initiator">
            <OaSelect
              :model-value="String(c.initiatorKind ?? INITIATOR_KINDS.dept)"
              class="iw-s"
              size="sm"
              :options="initiatorKindOpts"
              @update:model-value="onInitiatorKindPick(c, $event)"
            />
            <MultiSelect
              v-if="c.initiatorKind === INITIATOR_KINDS.dept"
              v-model="c.values"
              class="w-auto min-w-0 flex-1"
              :options="deptOpts"
              placeholder="打字搜索部门（含下级）"
            />
            <MultiSelect
              v-else-if="c.initiatorKind === INITIATOR_KINDS.tag"
              v-model="c.values"
              class="w-auto min-w-0 flex-1"
              :options="empTagOpts"
              placeholder="打字搜索员工标签"
            />
            <MultiSelect
              v-else
              v-model="c.values"
              class="w-auto min-w-0 flex-1"
              :options="memberOpts"
              placeholder="打字搜索成员"
            />
          </template>
          <template v-else>
            <OaSelect
              :model-value="String(c.op)"
              class="iw-s"
              size="sm"
              :options="opOpts"
              @update:model-value="onOpPick(c, $event)"
            />
            <input
              v-model.number="c.value"
              class="inp h-8 iw-s text-[12.5px]"
              type="number"
              :step="c.dim === CONDITION_DIMS.amount ? '0.01' : '0.5'"
              min="0"
              :placeholder="c.dim === CONDITION_DIMS.amount ? '金额' : '小时'"
            >
            <input
              v-if="c.op === DURATION_OP_BETWEEN"
              v-model.number="c.value2"
              class="inp h-8 iw-s text-[12.5px]"
              type="number"
              :step="c.dim === CONDITION_DIMS.amount ? '0.01' : '0.5'"
              min="0"
              placeholder="上界"
            >
          </template>
          <span
            v-if="dimIsSetValued(c.dim) && c.values.length > 1"
            class="text-[11px] text-ink-3"
          >满足任一</span>
          <button
            v-oa-tip="'删除条件'"
            class="icon-btn ml-auto"
            @click="emit('removeCondition', ci)"
          >
            <X class="h-3.5 w-3.5" />
          </button>
        </div>
        <p
          v-if="condHint(c)"
          class="mt-1 text-[11px] text-ink-3"
        >
          命中口径：{{ condHint(c) }}{{ dimIsSetValued(c.dim) ? '' : conditionDimText(c.dim) === '金额' ? '（元）' : '' }}
        </p>
      </div>
    </div>
    <button
      class="btn xs mt-2"
      @click="addCondition(focusedBranch.branch)"
    >
      <Plus class="mr-1 h-3 w-3" />加条件
    </button>
  </OaModalCard>
  <p
    v-else
    class="text-[12.5px] text-ink-3"
  >
    该分支已在画布上被删除
  </p>
</template>
