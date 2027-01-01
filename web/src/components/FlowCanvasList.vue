<script setup lang="ts">
// 流程画布序列渲染 (刀A 画布, 刀B 条件分支重塑; 解耦刀修布局+拖拽; 画布线条刀重画):
// 一个序列 = 列首「＋」(下标 0 插入点, 空序列同款) + 节点卡片纵列 + 卡片间「＋」插入
// 菜单, 竖线贯穿 + 圆心成一条连续线; branch 节点不出组卡 —— 居中「添加条件」pill
// (组删除悬停显) + 并排条件列 (扇出/汇合横轨由每列顶/底拼段合成: 首列右半·末列左半·
// 中列整段, 端点恒压列中心不出界) + 汇合后单「＋」续主线。卡片恒宽 240 (条件头卡不随
// 列拉伸), 列宽随嵌套内容自适应, 嵌套多分支整体变宽由外层 overflow-x 横向滚动。
// 空白成员节点显「请选择审批人/抄送人」占位
// (新分支列种子, 种子/闸单源 data 层)。分支列头 / 节点卡可拖拽排序 (分支拖拽 = 调
// 优先级, 节点拖拽 = 列内调序; 跨列拖放不收 —— 拖拽态是实例局部状态, 天然忽略)。
// 树编辑不在此组件落地 —— 只发事件 (edit/remove/insert/addBranch/removeBranch/move/
// moveBranch), 载荷带数组引用与下标, 由 ApprovalFlowEditor 统一改 draft 树 (单向数据流)。
// 刀3 发起申请节点: 树首固定卡 (无删除钮/不可拖拽, 其上方不出「＋」); 树里没配过时根序列
// 顶部仍显一张无配置态「全部」卡 (点它开抽屉, 确定时才由编辑器写进树首)。
import { computed, ref } from 'vue'
import { Mail, Plus, Send, UserCheck, X } from 'lucide-vue-next'
import {
  FLOW_TREE_BRANCH_MAX, NODE_KINDS, NODE_KIND_TEXT, NODE_MODE_TEXT, conditionText,
  initiatorNodeText, newInitiatorNode, nodePlaceholderText, nodeSummaryWithSingle,
  type ApprovalRouteNodeInput, type FlowBranchInput, type FlowNodeInput,
} from '@/data/approval'

const props = withDefaults(defineProps<{
  /** 渲染的节点序列 (draft 树的一段引用; 根序列可能含树首 initiator 节点, 固定卡单独渲染后循环跳过) */
  nodes: ApprovalRouteNodeInput[]
  /** 当前类型 (分支条件按型显隐) */
  formType: number
  /** 嵌套深度 (纯展示: 递归 key 组成部分; 根序列 = 1, 发起申请固定卡只在根显) */
  depth?: number
}>(), { depth: 1 })

const emit = defineEmits<{
  edit: [node: ApprovalRouteNodeInput]
  /** 点分支列头开单分支抽屉 (刀3: 只渲染该分支条件行, 组级编辑退役) */
  editBranch: [node: ApprovalRouteNodeInput, branchIndex: number]
  remove: [list: ApprovalRouteNodeInput[], index: number]
  insert: [list: ApprovalRouteNodeInput[], index: number, kind: string]
  addBranch: [node: ApprovalRouteNodeInput]
  removeBranch: [list: ApprovalRouteNodeInput[], index: number, branchIndex: number]
  /** 节点列内拖拽排序 (from→to 同序列内换位) */
  move: [list: ApprovalRouteNodeInput[], from: number, to: number]
  /** 分支拖拽排序 (= 调优先级; forkIndex = 分叉组在序列中的位次, from/to = 分支位次) */
  moveBranch: [list: ApprovalRouteNodeInput[], forkIndex: number, from: number, to: number]
}>()

/** 开着的插入菜单 (序列下标; -1 = 无, -2 = 列首) —— 同一序列同时只开一个 */
const menuAt = ref(-1)

function toggleMenu(i: number): void {
  menuAt.value = menuAt.value === i ? -1 : i
}

function pick(list: ApprovalRouteNodeInput[], index: number, kind: string): void {
  menuAt.value = -1
  emit('insert', list, index, kind)
}

/** 插入菜单项 (kind 键单源 NODE_KINDS; 全部菜单共用一份) */
const INSERT_KINDS: readonly { kind: string; label: string }[] = [
  { kind: NODE_KINDS.approver, label: '审批节点' },
  { kind: NODE_KINDS.cc, label: '抄送节点' },
  { kind: NODE_KINDS.branch, label: '条件分支' },
]

function isBranch(nd: ApprovalRouteNodeInput): boolean {
  return nd.kind === NODE_KINDS.branch
}

function branchList(nd: ApprovalRouteNodeInput): FlowBranchInput[] {
  return (nd as FlowNodeInput).branches ?? []
}

function defaultList(nd: ApprovalRouteNodeInput): ApprovalRouteNodeInput[] {
  return (nd as FlowNodeInput).defaultNodes ?? []
}

/** 列头条件摘要 (空值条件滤段防尾随「·」, 全空折「未设置条件」—— 与 branchSummary 兜底词面同口径) */
function branchCondText(b: FlowBranchInput): string {
  return b.conditions.map(conditionText).filter(Boolean).join('·') || '未设置条件'
}

function canAddBranch(nd: ApprovalRouteNodeInput): boolean {
  return branchList(nd).length < FLOW_TREE_BRANCH_MAX
}

function kindIcon(kind: string): typeof UserCheck {
  return kind === NODE_KINDS.cc ? Mail : UserCheck
}

/** 卡体文案: 空白成员节点显占位「请选择审批人/抄送人」, 已配置显摘要 */
function nodeBody(nd: ApprovalRouteNodeInput): string {
  return nodePlaceholderText(nd) ?? nodeSummaryWithSingle(nd)
}

/** 卡片形式词 (仅审批节点: 依次/或签/会签; 单人由摘要冠「单人 · 」, 本徽标不出;
 *  抄送节点无多人方式语义不显; 缺省折「依次」) */
function nodeModeWord(nd: ApprovalRouteNodeInput): string {
  if (nd.kind !== NODE_KINDS.approver) return ''
  if (nd.mode === 'single') return ''
  return NODE_MODE_TEXT[nd.mode] ?? '依次'
}

/** 根序列 (发起申请固定卡只在根显, 嵌套分支列不显) */
function isRoot(): boolean {
  return props.depth === 1
}

/** 树首发起申请节点 (树里没配过 = null, 不强制注入) */
const rootInitiator = computed<FlowNodeInput | null>(() => {
  if (!isRoot()) return null
  const first = props.nodes[0]
  return first && first.kind === NODE_KINDS.initiator ? first as FlowNodeInput : null
})

/** 画布顶部的发起申请卡数据 (未配过 = 合成无配置态种子, 摘要折「全部」; 点卡开抽屉配) */
const initiatorShown = computed<FlowNodeInput>(() => rootInitiator.value ?? newInitiatorNode())

/** 循环内跳过树首发起申请节点 (固定卡已单独渲染, 避免重复) */
function skipNode(nd: ApprovalRouteNodeInput, i: number): boolean {
  return i === 0 && isRoot() && nd.kind === NODE_KINDS.initiator
}

/** 固定卡下方插入点 (= 树首有发起申请节点时从 1 起, 其上方不出「＋」) */
function initiatorInsertIndex(): number {
  return rootInitiator.value ? 1 : 0
}

// ──── 拖拽排序 (HTML5 DnD; 拖拽态 = 本实例局部状态, 跨列/跨层拖放天然忽略, 只收同列) ────

const dragBranch = ref(-1)
const overBranch = ref(-1)
const dragNode = ref(-1)
const overNode = ref(-1)

function dropNodeAt(to: number): void {
  if (dragNode.value >= 0 && dragNode.value !== to) {
    emit('move', props.nodes, dragNode.value, to)
  }
  dragNode.value = -1
  overNode.value = -1
}

function dropBranchAt(forkIndex: number, to: number): void {
  if (dragBranch.value >= 0 && dragBranch.value !== to) {
    emit('moveBranch', props.nodes, forkIndex, dragBranch.value, to)
  }
  dragBranch.value = -1
  overBranch.value = -1
}

function resetDrag(): void {
  dragBranch.value = -1
  overBranch.value = -1
  dragNode.value = -1
  overNode.value = -1
}
</script>

<template>
  <div>
    <!-- 根序列树首固定「发起申请」卡 (刀3): 无删除钮、不可拖拽, 其上方不出「＋」——
         树里没配过时显无配置态 (摘要「全部」), 点卡开抽屉, 确定时才由编辑器写进树首 -->
    <div
      v-if="isRoot()"
      class="flex w-full flex-col items-center"
    >
      <div
        v-oa-tip="'发起申请节点固定在流程最前，不可删除'"
        data-test="initiator-card"
        class="relative w-[240px] cursor-pointer rounded-[10px] border border-line bg-panel px-3 py-2 text-left shadow-card transition hover:border-accent"
        @click="emit('edit', initiatorShown)"
      >
        <div class="flex items-center gap-2">
          <span class="flex h-6 w-6 items-center justify-center rounded-[7px] bg-accent-soft text-accent">
            <Send class="h-3.5 w-3.5" />
          </span>
          <span class="text-[12.5px] font-semibold text-ink">{{ NODE_KIND_TEXT.initiator }}</span>
        </div>
        <p class="mt-1 truncate text-[11.5px] text-ink-3">
          {{ initiatorNodeText(initiatorShown) }}
        </p>
      </div>
    </div>
    <!-- 列首恒有 + (下标 0 插入点; 空序列也从这里补节点, 否则清空的默认列永远配不上) —— 竖线贯穿圆心;
         根序列的这枚「＋」落在发起申请卡下方 (initiatorInsertIndex: 树首已有该节点则从 1 起) -->
    <div class="relative flex flex-col items-center">
      <div class="absolute inset-y-0 w-px bg-line" />
      <button
        v-oa-tip="'在此插入节点'"
        class="relative my-3 flex h-6 w-6 items-center justify-center rounded-full border border-accent/50 bg-panel text-accent shadow-card transition hover:bg-accent-soft"
        @click.stop="toggleMenu(-2)"
      >
        <Plus class="h-3.5 w-3.5" />
      </button>
      <div
        v-if="menuAt === -2"
        class="relative z-[var(--z-popover)] mt-1 w-40 overflow-hidden rounded-[10px] border border-line bg-panel shadow-lg"
      >
        <button
          v-for="k in INSERT_KINDS"
          :key="k.kind"
          class="block w-full px-3 py-2 text-left text-[12.5px] text-ink hover:bg-accent-soft"
          @click="pick(nodes, initiatorInsertIndex(), k.kind)"
        >
          {{ k.label }}
        </button>
      </div>
    </div>
    <template
      v-for="(nd, i) in nodes"
      :key="`${depth ?? 0}-${i}`"
    >
      <div
        v-if="!skipNode(nd, i)"
        class="flex w-full flex-col items-center"
      >
        <div class="h-4 w-px bg-line" />

        <!-- 条件分支: 居中「添加条件」pill (组删除悬停显) + 并排条件列 (顶/底拼段横轨) + 汇合后单「＋」, 不出组卡 -->
        <template v-if="isBranch(nd)">
          <div class="flex w-fit flex-col items-center">
            <div class="group relative">
              <button
                class="flex items-center gap-1 rounded-full border border-accent/50 bg-panel px-3 py-1.5 text-[12px] text-accent shadow-card transition hover:bg-accent-soft disabled:cursor-not-allowed disabled:opacity-40"
                :disabled="!canAddBranch(nd)"
                :title="canAddBranch(nd) ? '在默认条件左侧添加一条分支' : `每个分支点最多 ${FLOW_TREE_BRANCH_MAX} 条分支`"
                @click="emit('addBranch', nd)"
              >
                <Plus class="h-3 w-3" />添加条件
              </button>
              <button
                v-oa-tip="'删除整个条件分支（含所有分支）'"
                class="absolute left-full top-1/2 ml-1.5 flex h-5 w-5 -translate-y-1/2 items-center justify-center rounded-full border border-line bg-panel text-ink-3 opacity-0 transition hover:text-down focus-visible:opacity-100 group-hover:opacity-100"
                @click.stop="emit('remove', nodes, i)"
              >
                <X class="h-3 w-3" />
              </button>
            </div>
            <div class="h-3 w-px bg-line" />
            <!-- 并排条件列: 扇出横轨由每列顶/底拼段合成 (首列右半·中列整段·末列左半, 端点=列中心,
                 gap-3 两侧各伸 6px 无缝续线); items-stretch 拉齐列高, 列尾 flex-1 竖线贯通到列底汇合段
                 (矮列不断线), 列头可拖拽调优先级 -->
            <div class="flex items-stretch justify-center gap-3">
              <div
                v-for="(b, bi) in branchList(nd)"
                :key="bi"
                class="flex w-max min-w-[240px] shrink-0 flex-col items-center"
              >
                <div
                  v-if="bi === 0"
                  class="h-px w-[calc(50%+6px)] -mr-[6px] self-end bg-line"
                />
                <div
                  v-else
                  class="h-px -mx-[6px] self-stretch bg-line"
                />
                <div class="h-2.5 w-px bg-line" />
                <div class="h-0 w-0 border-x-[5px] border-t-[5px] border-x-transparent border-t-line" />
                <div
                  class="group relative mt-1 w-[240px]"
                  :class="overBranch === bi && dragBranch >= 0 ? 'rounded-[8px] ring-2 ring-accent/40' : ''"
                  draggable="true"
                  @dragstart="dragBranch = bi"
                  @dragover.prevent="overBranch = bi"
                  @drop.prevent="dropBranchAt(i, bi)"
                  @dragend="resetDrag"
                >
                  <button
                    class="w-full cursor-grab rounded-[8px] border border-line bg-panel px-2.5 py-1.5 text-left transition hover:border-accent active:cursor-grabbing"
                    :title="`拖拽调优先级；点按编辑分支「${b.name}」的条件`"
                    @click="emit('editBranch', nd, bi)"
                  >
                    <span class="text-[12px] font-semibold text-ink">{{ b.name }}</span>
                    <span class="ml-1.5 text-[10.5px] text-ink-3">优先级 {{ b.priority }}</span>
                    <p class="mt-0.5 truncate text-[11px] text-ink-3">
                      {{ branchCondText(b) }}
                    </p>
                  </button>
                  <button
                    v-oa-tip="'删除该分支（只剩默认列时整组解散、默认列拼回主线）'"
                    class="absolute -right-1.5 -top-1.5 flex h-5 w-5 items-center justify-center rounded-full border border-line bg-panel text-ink-3 opacity-0 transition hover:text-down focus-visible:opacity-100 group-hover:opacity-100"
                    @click.stop="emit('removeBranch', nodes, i, bi)"
                  >
                    <X class="h-3 w-3" />
                  </button>
                </div>
                <FlowCanvasList
                  class="w-full"
                  :nodes="b.nodes"
                  :form-type="formType"
                  :depth="(depth ?? 0) + 1"
                  @edit="emit('edit', $event)"
                  @edit-branch="(nd2, bi2) => emit('editBranch', nd2, bi2)"
                  @remove="(list, idx) => emit('remove', list, idx)"
                  @insert="(list, idx, kind) => emit('insert', list, idx, kind)"
                  @add-branch="emit('addBranch', $event)"
                  @remove-branch="(list, idx, bi2) => emit('removeBranch', list, idx, bi2)"
                  @move="(list, from, to) => emit('move', list, from, to)"
                  @move-branch="(list, fi, from, to) => emit('moveBranch', list, fi, from, to)"
                />
                <div class="min-h-4 w-px flex-1 bg-line" />
                <div
                  v-if="bi === 0"
                  class="h-px w-[calc(50%+6px)] -mr-[6px] self-end bg-line"
                />
                <div
                  v-else
                  class="h-px -mx-[6px] self-stretch bg-line"
                />
              </div>
              <!-- 默认条件列 (固定名, 不可删, 不参与拖拽; 恒末列 → 顶/底拼段画左半) -->
              <div class="flex w-max min-w-[240px] shrink-0 flex-col items-center">
                <div class="h-px w-[calc(50%+6px)] -ml-[6px] self-start bg-line" />
                <div class="h-2.5 w-px bg-line" />
                <div class="h-0 w-0 border-x-[5px] border-t-[5px] border-x-transparent border-t-line" />
                <div class="mt-1 w-[240px] rounded-[8px] border border-line/70 bg-panel px-2.5 py-1.5">
                  <span class="text-[12px] font-semibold text-ink-2">默认条件</span>
                  <span class="ml-1.5 text-[10.5px] text-ink-3">优先级 {{ branchList(nd).length + 1 }}</span>
                  <p class="mt-0.5 text-[11px] leading-4 text-ink-3">
                    未满足其他条件分支的情况，将使用默认流程
                  </p>
                </div>
                <FlowCanvasList
                  class="w-full"
                  :nodes="defaultList(nd)"
                  :form-type="formType"
                  :depth="(depth ?? 0) + 1"
                  @edit="emit('edit', $event)"
                  @edit-branch="(nd2, bi2) => emit('editBranch', nd2, bi2)"
                  @remove="(list, idx) => emit('remove', list, idx)"
                  @insert="(list, idx, kind) => emit('insert', list, idx, kind)"
                  @add-branch="emit('addBranch', $event)"
                  @remove-branch="(list, idx, bi2) => emit('removeBranch', list, idx, bi2)"
                  @move="(list, from, to) => emit('move', list, from, to)"
                  @move-branch="(list, fi, from, to) => emit('moveBranch', list, fi, from, to)"
                />
                <div class="min-h-4 w-px flex-1 bg-line" />
                <div class="h-px w-[calc(50%+6px)] -ml-[6px] self-start bg-line" />
              </div>
            </div>
          </div>
        </template>

        <!-- 普通节点卡片 (审批/抄送; 可拖拽列内调序) -->
        <div
          v-else
          class="group relative w-[240px] cursor-pointer rounded-[10px] border border-line bg-panel px-3 py-2 text-left shadow-card transition hover:border-accent"
          :class="overNode === i && dragNode >= 0 ? 'ring-2 ring-accent/40' : ''"
          draggable="true"
          @dragstart="dragNode = i"
          @dragover.prevent="overNode = i"
          @drop.prevent="dropNodeAt(i)"
          @dragend="resetDrag"
          @click="emit('edit', nd)"
        >
          <button
            v-oa-tip="'删除节点'"
            class="absolute -right-2 -top-2 flex h-5 w-5 items-center justify-center rounded-full border border-line bg-panel text-ink-3 opacity-0 transition hover:text-down focus-visible:opacity-100 group-hover:opacity-100"
            @click.stop="emit('remove', nodes, i)"
          >
            <X class="h-3 w-3" />
          </button>
          <div class="flex items-center gap-2">
            <span
              class="flex h-6 w-6 items-center justify-center rounded-[7px]"
              :class="nd.kind === NODE_KINDS.cc ? 'bg-up-soft text-up' : 'bg-accent-soft text-accent'"
            >
              <component
                :is="kindIcon(nd.kind)"
                class="h-3.5 w-3.5"
              />
            </span>
            <span class="text-[12.5px] font-semibold text-ink">
              {{ nd.kind === NODE_KINDS.cc ? '抄送' : '审批' }}
            </span>
            <span
              v-if="nodeModeWord(nd)"
              class="rounded-[6px] bg-panel-2 px-1.5 py-0.5 text-[11px] text-ink-3"
            >{{ nodeModeWord(nd) }}</span>
            <span
              v-if="!nodePlaceholderText(nd)"
              class="ml-auto rounded-[6px] bg-panel-2 px-1.5 py-0.5 text-[11px] text-ink-3"
            >{{ nodeSummaryWithSingle(nd) }}</span>
          </div>
          <p
            class="mt-1 truncate text-[11.5px]"
            :class="nodePlaceholderText(nd) ? 'text-ink-2' : 'text-ink-3'"
            :title="nodeBody(nd)"
          >
            {{ nodeBody(nd) }}
          </p>
        </div>
        <!-- 卡片间插入菜单 (at i+1) —— 竖线贯穿圆心 -->
        <div class="relative flex flex-col items-center">
          <div class="absolute inset-y-0 w-px bg-line" />
          <button
            v-oa-tip="'在此插入节点'"
            class="relative my-3 flex h-6 w-6 items-center justify-center rounded-full border border-accent/50 bg-panel text-accent shadow-card transition hover:bg-accent-soft"
            @click.stop="toggleMenu(i)"
          >
            <Plus class="h-3.5 w-3.5" />
          </button>
          <div
            v-if="menuAt === i"
            class="absolute top-9 z-[var(--z-popover)] w-40 overflow-hidden rounded-[10px] border border-line bg-panel shadow-lg"
          >
            <button
              v-for="k in INSERT_KINDS"
              :key="k.kind"
              class="block w-full px-3 py-2 text-left text-[12.5px] text-ink hover:bg-accent-soft"
              @click="pick(nodes, i + 1, k.kind)"
            >
              {{ k.label }}
            </button>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>
