<script setup lang="ts">
// 流程编辑器 (控件化刀2 自旧 ApprovalFlowDesigner 拆出; 审批解耦刀重塑; 刀2 发起范围重构):
// 企微同款自动竖向画布 + 流程设置面板 (定义名/去重/无人兜底), 按 tab 二相显示 —— 一个实例
// 挂两段 (v-show), draft 跨页签共活不丢编辑。一型一流程 (变体清单与流程级发起范围双退役:
// 发起权限改由树内发起人条件承载, 在 FlowNodeDrawer 条件行配), 启用恒真 (停用入口退役)。
// 节点点击开 FlowNodeDrawer 抽屉; 条件维度随表单设计推导, 抽屉维度下拉直接可选。
// 整树保存 = saveApprovalFlowDef; 编辑态 draft 树就地改 (抽屉快照取消还原)。
import { computed, reactive, ref, watch } from 'vue'
import { Save } from 'lucide-vue-next'
import FlowCanvasList from '@/components/FlowCanvasList.vue'
import FlowNodeDrawer from '@/components/FlowNodeDrawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import {
  APPROVAL_FLOW_DEFS, APPROVAL_TEMPLATES, CUSTOM_TYPE_BASE, DEDUP_MODE_OPTIONS,
  EMPTY_NODE_MODE_OPTIONS, FLOW_TREE_BRANCH_MAX,
  NODE_KINDS,
  dimsPresetFor, formTypeLabel,
  insertBranchWithTail, newBlankNode, newBranchRow, parseFlowTree,
  removeBranchAndMaybeDissolve, renumberBranches, saveApprovalFlowDef,
  serializeFlowTree,
  type ApprovalFlowDefRow,
  type ApprovalRouteNodeInput,
  type FlowNodeInput,
} from '@/data/approval'
import { numOrNull } from '@/utils/format'
import { loadEmployeeLabels } from '@/data/org'
import { submitWithToast } from '@/stores/toast'
import { ensurePersonBoot } from '@/data/personSource'

const props = defineProps<{
  formType: number
  /** 当前显示相 (设计器宿主三签之一): flow = 画布 / settings = 流程设置; 两段同实例 v-show */
  tab: 'flow' | 'settings'
}>()
const emit = defineEmits<{ saved: [] }>()
const busy = ref(false)

const template = computed(() => APPROVAL_TEMPLATES[String(props.formType)])
const typeLabel = computed(() => formTypeLabel(props.formType))

/** 当前型默认流程行 (缓存直读; undefined = 还没拉到, null = 未建) */
const currentDef = computed<ApprovalFlowDefRow | null>(() =>
  APPROVAL_FLOW_DEFS[String(props.formType)] ?? null)

/** 模板预设维度 (按类型/控件/组件推导; 条件抽屉显隐单源, 部门恒有) */
const presetDims = computed(() => dimsPresetFor(props.formType))

/** 编辑态 (整树; 切型重装)。一型一流程, 启用恒真 (停用入口退役) */
const draft = reactive({
  name: '',
  dedupMode: 1 as number | null,
  emptyNodeMode: 1 as number | null,
  nodes: [] as FlowNodeInput[],
})

/** 从默认流程行装 draft (未建 = 空白画布 + 默认审批节点) */
function loadDraft(): void {
  const flow = currentDef.value
  if (flow) {
    Object.assign(draft, {
      name: flow.name,
      dedupMode: flow.dedupMode,
      emptyNodeMode: flow.emptyNodeMode,
    })
    draft.nodes = parseFlowTree(flow.tree)
    if (!draft.nodes.length) draft.nodes = [newBlankNode(NODE_KINDS.approver)]
  } else {
    const customRow = props.formType >= CUSTOM_TYPE_BASE && !template.value?.preset
    Object.assign(draft, {
      name: customRow ? typeLabel.value : `${typeLabel.value}审批`,
      dedupMode: 1,
      emptyNodeMode: 1,
    })
    draft.nodes = [newBlankNode(NODE_KINDS.approver)]
  }
}

watch(() => props.formType, () => loadDraft())

// 成员摘要人名台账 (D4② 消费点即拉: 卡片摘要反查 PERSON_ACCOUNTS, 单飞幂等, 失败静默留旧)
void ensurePersonBoot().catch(() => {})
// 员工标签名台账 (刀① 条件摘要「员工标签」维按 id 取名; 失败静默 = 摘要折个数)
void loadEmployeeLabels().catch(() => {})

void onLoad()

async function onLoad(): Promise<void> {
  loadDraft()
}

// ──── 树编辑 (FlowCanvasList 事件统一在这落; 数组引用进事件载荷, splice 即改 draft 树) ────

function insertNode(list: ApprovalRouteNodeInput[], index: number, kind: string): void {
  // 树首是发起申请节点时它恒占首位 (刀3): 0 号插入位顺延到 1, 否则会插到它之前
  const at = index === 0 && list[0]?.kind === NODE_KINDS.initiator ? 1 : index
  // 条件分支走吞尾巴: index 起的旧尾巴整段搬进新分叉组默认列 (包裹 = 尾巴是分叉组的特例)
  if (kind === NODE_KINDS.branch) {
    insertBranchWithTail(list, at)
    return
  }
  list.splice(at, 0, newBlankNode(kind))
}

function removeNode(list: ApprovalRouteNodeInput[], index: number): void {
  // 发起申请节点不可删 (画布也不出删除钮, 此处兜底)
  if (list[index]?.kind === NODE_KINDS.initiator) return
  list.splice(index, 1)
}

/** 画布「添加条件」: 默认列左侧并排加一条空臂 (自动名/位次; pill 已按 ≤10 禁用, 此处兜底) */
function addBranchTo(nd: ApprovalRouteNodeInput): void {
  const flow = nd as FlowNodeInput
  const list = flow.branches ?? (flow.branches = [])
  if (list.length >= FLOW_TREE_BRANCH_MAX) return
  list.push(newBranchRow(list.length + 1))
}

/** 画布臂删除 (连臂内节点; 删到只剩默认列 = 整组解散, 默认列拼回主线) */
function removeBranchAt(list: ApprovalRouteNodeInput[], index: number, branchIndex: number): void {
  removeBranchAndMaybeDissolve(list, index, branchIndex)
}

/** 节点拖拽排序 (列内调序; 画布 HTML5 DnD 落点在此改 draft 树) */
function moveNode(list: ApprovalRouteNodeInput[], from: number, to: number): void {
  if (from === to || from < 0 || to < 0 || from >= list.length || to >= list.length) return
  // 发起申请节点不可拖 (画布不出拖拽 handle, 此处兜底)
  if (list[from]?.kind === NODE_KINDS.initiator) return
  const [nd] = list.splice(from, 1)
  if (!nd) return
  list.splice(to, 0, nd)
}

/** 分支拖拽排序 = 调优先级 (优先级 = 位次, 拖完重排 1..n) */
function moveBranchAt(list: ApprovalRouteNodeInput[], forkIndex: number, from: number, to: number): void {
  const flow = list[forkIndex] as FlowNodeInput
  const branches = flow.branches
  if (!branches || from === to || from < 0 || to < 0
    || from >= branches.length || to >= branches.length) return
  const [b] = branches.splice(from, 1)
  if (!b) return
  branches.splice(to, 0, b)
  renumberBranches(flow)
}

const drawerOpen = ref(false)
const drawerNode = ref<ApprovalRouteNodeInput | null>(null)
/** 分支抽屉聚焦索引 (点哪条分支列头开哪条; null = 普通节点抽屉) */
const drawerBranchIndex = ref<number | null>(null)

function openDrawer(node: ApprovalRouteNodeInput, branchIndex?: number): void {
  drawerNode.value = node
  drawerBranchIndex.value = branchIndex ?? null
  drawerOpen.value = true
}

/** 抽屉确定: 编辑副本整份 assign 回树内目标引用 */
function applyNode(edited: ApprovalRouteNodeInput): void {
  if (!drawerNode.value) return
  if (edited.kind === NODE_KINDS.initiator) {
    // 发起申请节点 (刀3): 树首已有则就地改; 树里没配过时只把「有配置」的节点写进树首 ——
    //   空值集 = 全部人员可发起 = 默认态, 不落节点 (存量树保存后字节不变)
    const asFlow = edited as FlowNodeInput
    const first = draft.nodes[0]
    if (first?.kind === NODE_KINDS.initiator) {
      Object.assign(first, asFlow)
      return
    }
    if (!asFlow.values?.length) return
    draft.nodes.unshift({ ...asFlow })
    return
  }
  Object.assign(drawerNode.value, edited)
}

// 设置面板两下拉 (OaSelect 换装 2026-11-05 统一刀): 码表固定值 String 入 / Number 出, 关搜索当纯点选
const dedupModeOpts = DEDUP_MODE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
const emptyNodeModeOpts = EMPTY_NODE_MODE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
function onDedupMode(v: string): void { draft.dedupMode = numOrNull(v) }
function onEmptyNodeMode(v: string): void { draft.emptyNodeMode = numOrNull(v) }

// ──── 保存 (设置相/画布相共用一个保存动作: 整张流程定义一并落库) ────

/** 落库载荷 (手动保存单点) */
function payloadOf(): Record<string, unknown> {
  return {
    formType: props.formType,
    name: draft.name,
    tree: serializeFlowTree(draft.nodes),
    dedupMode: draft.dedupMode,
    emptyNodeMode: draft.emptyNodeMode,
    enabled: true, // 启用恒真 (停用入口退役)
  }
}

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  // serializeFlowTree 的薄预检抛人话也在门面 catch 内 (err toast 上屏), 不在闭包外裸调
  const ok = await submitWithToast(() => saveApprovalFlowDef(payloadOf() as never), '流程已保存')
  busy.value = false
  if (!ok) return
  loadDraft()
  emit('saved')
}
</script>

<template>
  <div>
    <!-- 流程设置相 (三配置; 保存 = 整张流程定义一并落库; 发起权限在画布条件分支配发起人条件) -->
    <section
      v-show="tab === 'settings'"
      class="card p-4"
    >
      <div class="grid grid-cols-2 gap-3 md:grid-cols-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">流程名<span class="text-down">*</span></label>
          <input
            v-model="draft.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="100"
            placeholder="如：请假审批"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">审批人去重</label>
          <OaSelect
            :model-value="String(draft.dedupMode ?? '')"
            class="w-full"
            size="md"
            :options="dedupModeOpts"
            @update:model-value="onDedupMode"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">节点无人时</label>
          <OaSelect
            :model-value="String(draft.emptyNodeMode ?? '')"
            class="w-full"
            size="md"
            :options="emptyNodeModeOpts"
            @update:model-value="onEmptyNodeMode"
          />
        </div>
      </div>

      <div class="mt-3 flex items-center justify-end border-t border-line pt-3">
        <button
          class="btn primary sm"
          :disabled="busy"
          @click="save"
        >
          <Save class="mr-1 h-3.5 w-3.5" />{{ busy ? '保存中…' : '保存流程设置' }}
        </button>
      </div>
    </section>

    <!-- 画布相 (嵌套分支列宽自适应, 超宽横向滚动不重叠) -->
    <section
      v-show="tab === 'flow'"
      class="card p-4"
    >
      <div class="overflow-x-auto">
        <!-- 内层 w-max + min-w-full (刀① 画布左侧裁切): 内容窄于视口时 100% 宽由 items-center 居中;
             内容超宽时宽度随内容增长, 不再两侧溢出 (左侧原来滚不回来) -->
        <div class="flex w-max min-w-full flex-col items-center px-2">
          <FlowCanvasList
            :nodes="draft.nodes"
            :form-type="props.formType"
            :depth="1"
            @edit="openDrawer"
            @edit-branch="openDrawer"
            @remove="removeNode"
            @insert="insertNode"
            @add-branch="addBranchTo"
            @remove-branch="removeBranchAt"
            @move="moveNode"
            @move-branch="moveBranchAt"
          />
          <div class="mt-1 rounded-[10px] border border-line bg-panel-2 px-4 py-1.5 text-[12.5px] text-ink-2">
            流程结束
          </div>
        </div>
      </div>
      <div class="mt-3 flex items-center justify-end border-t border-line pt-3">
        <button
          class="btn primary sm"
          :disabled="busy"
          @click="save"
        >
          <Save class="mr-1 h-3.5 w-3.5" />{{ busy ? '保存中…' : '保存流程' }}
        </button>
      </div>
    </section>

    <FlowNodeDrawer
      v-model:open="drawerOpen"
      :node="drawerNode"
      :branch-index="drawerBranchIndex"
      :form-type="props.formType"
      :preset-dims="presetDims"
      @save="applyNode"
    />
  </div>
</template>
