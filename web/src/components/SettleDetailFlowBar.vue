<script setup lang="ts">
// 结算申请详情·横向五节点审批条 (2026-12-30 详情重构):
// 紧凑横向胶囊条 + 悬浮暗色 Popover (候选人/逐家确认/意见/驳回方) + 主站可展开完整 ApprovalFlow 轨迹。
import { computed, shallowRef } from 'vue'
import { AlertTriangle, ArrowRight, CheckCircle2, ChevronDown, ChevronUp, Circle, CircleDot, XCircle } from 'lucide-vue-next'
import ApprovalFlow from '@/components/ApprovalFlow.vue'
import SettleModalCard from '@/components/SettleModalCard.vue'
import type { ApprovalFlowNode, SupConfirmMark, SupRejectMark } from '@/biz/flowView'
import { approverText } from '@/utils/format'

const props = withDefaults(defineProps<{
  flow: ApprovalFlowNode[]
  portal?: boolean
}>(), { portal: false })

const expanded = shallowRef(false)
const ACT: Record<string, string> = { done: '通过', cur: '审批中', wait: '待审批', no: '已驳回' }

function isMissingOwner(nd: ApprovalFlowNode): boolean {
  return nd.st !== 'done' && !(nd.cands ?? []).length && !!nd.candsNote
}

function shortSub(nd: ApprovalFlowNode): string {
  if (nd.skip) return nd.who || '系统'
  if (nd.sups?.length) {
    const ok = nd.sups.filter((s) => s.ok).length
    if (nd.st === 'cur') return `${ok}/${nd.sups.length}家`
    if (nd.st === 'done') return `${nd.sups.length}家`
    return `${nd.sups.length}家`
  }
  if (nd.who) return nd.who
  if (isMissingOwner(nd)) return '未指定'
  const cands = nd.cands ?? []
  if (cands.length === 1) return cands[0]!.name
  if (cands.length > 1) return `${cands.length}人`
  if (nd.st === 'read') return nd.note || '只读'
  return ''
}

function stepClass(nd: ApprovalFlowNode): string {
  if (isMissingOwner(nd)) return 'border-warn/40 bg-warn-soft text-warn'
  if (nd.st === 'done') return 'border-up/30 bg-up-soft text-up'
  if (nd.st === 'cur') return 'border-accent bg-accent text-on-accent shadow-[0_4px_12px_rgba(11,111,168,0.24)]'
  if (nd.st === 'no') return 'border-down/35 bg-down-soft text-down'
  return 'border-line-2 bg-bg text-ink-2'
}

function actText(nd: ApprovalFlowNode): string {
  if (nd.skip) return '跳过'
  if (nd.st === 'read') return nd.note || '只读'
  return nd.act || ACT[nd.st] || '待审批'
}

function fmtPerson(p: { name: string, acct?: string }): string {
  return p.acct && p.acct !== p.name ? `${p.name}（${p.acct}）` : p.name
}

function candText(nd: ApprovalFlowNode): string {
  const list = nd.cands ?? []
  if (!list.length) return nd.candsNote || ''
  const shown = list.slice(0, 6).map(fmtPerson).join('、')
  return list.length > 6 ? `${shown} 等 ${list.length} 人` : shown
}

function supLabel(s: SupConfirmMark): string {
  const who = s.who ? ` · ${approverText(s.who, s.acct ?? '')}` : ''
  return `${s.name}${who}${s.ok ? ' ✓' : ''}`
}

function supRejectText(r: SupRejectMark): string {
  const actor = approverText(r.who, r.acct)
  const part = [r.supplier, actor].filter(Boolean).join(' · ') || '未知操作人'
  return `驳回：${part}${r.at ? ` · ${r.at}` : ''}`
}

const showToggle = computed(() => !props.portal && props.flow.length > 0)
</script>

<template>
  <SettleModalCard
    v-if="flow.length"
    tone="plain"
    body-class="px-3.5 py-2.5"
  >
    <div class="flex flex-wrap items-center gap-1.5">
      <template
        v-for="(nd, i) in flow"
        :key="i"
      >
        <ArrowRight
          v-if="i > 0"
          class="h-3.5 w-3.5 shrink-0 text-ink-3"
          aria-hidden="true"
        />
        <div
          class="group relative inline-flex cursor-pointer select-none items-center gap-1 rounded-full border px-2.5 py-1 text-[12px] font-semibold transition-colors"
          :class="stepClass(nd)"
          tabindex="0"
        >
          <AlertTriangle
            v-if="isMissingOwner(nd)"
            class="h-3.5 w-3.5 shrink-0"
          />
          <CheckCircle2
            v-else-if="nd.st === 'done'"
            class="h-3.5 w-3.5 shrink-0"
          />
          <CircleDot
            v-else-if="nd.st === 'cur'"
            class="h-3.5 w-3.5 shrink-0"
          />
          <XCircle
            v-else-if="nd.st === 'no'"
            class="h-3.5 w-3.5 shrink-0"
          />
          <Circle
            v-else
            class="h-3.5 w-3.5 shrink-0 opacity-60"
          />
          <span>{{ portal || nd.st === 'read' ? nd.n : `${i + 1}. ${nd.n}` }}<template v-if="shortSub(nd)">（{{ shortSub(nd) }}）</template></span>

          <!-- 暗色悬浮 Popover（完整承载候选人 / 逐家确认 / 审批意见 / 时间） -->
          <div class="sd-pop pointer-events-none invisible absolute bottom-[calc(100%+8px)] left-1/2 min-w-[230px] max-w-[320px] -translate-x-1/2 rounded-[9px] bg-ink px-3 py-2.5 text-left font-normal text-bg opacity-0 shadow-overlay transition-opacity group-hover:visible group-hover:opacity-100 group-focus:visible group-focus:opacity-100 print:hidden">
            <div class="text-[12px] font-bold text-on-accent">
              {{ portal || nd.st === 'read' ? nd.n : `${i + 1}. ${nd.n}` }} · {{ actText(nd) }}
            </div>
            <div
              v-if="nd.at"
              class="mt-0.5 text-[11px] text-bg/70"
            >
              时间：{{ nd.at }}
            </div>
            <div
              v-if="nd.sups?.length"
              class="mt-1.5 flex flex-wrap gap-1"
            >
              <span
                v-for="(s, j) in nd.sups"
                :key="j"
                class="rounded px-1.5 py-0.5 text-[11px]"
                :class="s.ok ? 'bg-up/45 text-on-accent' : 'bg-bg/15 text-bg/85'"
              >{{ supLabel(s) }}</span>
            </div>
            <template v-else>
              <div
                v-if="nd.who || nd.acct"
                class="mt-1 text-[11.5px] text-bg/85"
              >
                经办：{{ nd.skip ? (nd.who || '系统') : approverText(nd.who ?? '', nd.acct ?? '') }}
              </div>
              <div
                v-else-if="candText(nd)"
                class="mt-1 text-[11.5px]"
                :class="isMissingOwner(nd) ? 'text-warn-soft' : 'text-bg/85'"
              >
                {{ isMissingOwner(nd) ? nd.candsNote : `审批人：${candText(nd)}` }}
              </div>
            </template>
            <div
              v-if="nd.supReject"
              class="mt-1 text-[11.5px] text-down-soft"
            >
              {{ supRejectText(nd.supReject) }}
            </div>
            <div
              v-if="nd.note && nd.st !== 'read'"
              class="mt-1 rounded bg-bg/15 px-2 py-1 text-[11.5px] text-on-accent"
            >
              意见：{{ nd.note }}
            </div>
            <span class="absolute left-1/2 top-full -translate-x-1/2 border-[6px] border-transparent border-t-ink" />
          </div>
        </div>
      </template>

      <button
        v-if="showToggle"
        type="button"
        class="ml-auto inline-flex items-center gap-0.5 rounded-[7px] px-2 py-1 text-[12px] font-semibold text-accent hover:bg-accent-soft print:hidden"
        @click="expanded = !expanded"
      >
        {{ expanded ? '收起完整轨迹' : '展开完整轨迹' }}
        <ChevronDown
          v-if="expanded"
          class="h-3.5 w-3.5"
        />
        <ChevronUp
          v-else
          class="h-3.5 w-3.5"
        />
      </button>
    </div>

    <div
      v-if="expanded && !portal"
      class="mt-2.5 border-t border-dashed border-line-2 pt-3"
    >
      <ApprovalFlow :flow="flow" />
    </div>
  </SettleModalCard>
</template>

<style scoped>
.sd-pop {
  z-index: 20;
}
</style>
