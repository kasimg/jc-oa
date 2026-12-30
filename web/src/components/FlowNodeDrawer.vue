<script setup lang="ts">
// 流程节点编辑抽屉 (刀A; 刀3 单分支聚焦): 审批/抄送节点 = 方式 + 7 来源 + 按来源显隐载荷
// (成员/级数/标签/部门∩标签); 条件分支节点 = 点哪条列头编辑哪条 (名 + 优先级 + AND 条件行,
// 其他分支零渲染; 增删分支走画布, 上限 10 臂)。集合维值控件
// 统一 MultiSelect (条件维刀: 部门原生 select multiple / 假种写死兜底 chips 均退役, 假种
// 选项接假种字典; 刀2 发起人维 = 类型下拉 + 随型别复用同三份候选)。分支的节点序列不在抽屉里
// —— 回画布列内「＋」编辑。编辑走本地副本 (props 只读, vue/no-mutating-props): 打开即深拷贝,
// 确定整份 emit save 由父组件 assign 回树内引用, 取消直接弃副本。
import { computed, ref, watch } from 'vue'
import { Check, Plus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OrgDeptTreeChecks from '@/components/OrgDeptTreeChecks.vue'
import OaSelect from '@/components/OaSelect.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import {
  APPROVAL_USERS, APPROVAL_USERS_ERROR, CONDITION_DIMS, CONDITION_DIM_OPTIONS, DURATION_OP_BETWEEN,
  DURATION_OP_OPTIONS, INITIATOR_KINDS, INITIATOR_KIND_OPTIONS,
  NODE_APPROACHES, NODE_APPROACH_OPTIONS, NODE_CHAIN_LEVEL_OPTIONS, NODE_KINDS, NODE_MODES,
  NODE_MODE_OPTIONS, NODE_SOURCES, SINGLE_SOURCE_KEYS, conditionDimText, conditionText,
  dimsForFormType, dimIsSetValued, isSingleMode, loadApprovalUsers, sourceOptionsForMode,
  type ApprovalRouteNodeInput, type FlowConditionInput, type FlowNodeInput,
} from '@/data/approval'
import { ROLE_LABELS } from '@/biz/flowView'
import { ORG_EMPLOYEE_LABELS, loadEmployeeLabels, searchDepartments, type DeptSelectRow } from '@/data/org'
import { leaveTypeOptions, loadLeaveTypes } from '@/data/leave'

const props = defineProps<{
  /** 编辑目标 (draft 树内节点引用, 只读); null = 关闭态 */
  node: ApprovalRouteNodeInput | null
  /** 聚焦分支索引 (刀3: 点分支列头开单分支抽屉, 只渲染该分支条件行; null = 普通节点抽屉) */
  branchIndex?: number | null
  /** 当前审批类型 (条件维度按型显隐) */
  formType: number
  /** 预设维度集 (条件维刀: 设计器按类型/控件/组件推导单源下发; 缺省 = 内置按型推导) */
  presetDims?: string[]
}>()
const emit = defineEmits<{ save: [node: ApprovalRouteNodeInput] }>()
const open = defineModel<boolean>('open', { default: false })

/** 条件维度可选集 (预设集单源; 未传 = 内置型按型推导兜底) */
const dims = computed(() => props.presetDims ?? dimsForFormType(props.formType))

/** 条件维下拉只出可选集内的维 (模板内过滤收 computed) */
const dimOptions = computed(() => CONDITION_DIM_OPTIONS.filter((d) => dims.value.includes(d.key)))

// 方式/来源/级数/维度/算子五处下拉 (OaSelect 换装 2026-11-05 统一刀): 码表固定值, 关搜索当纯点选;
// 级数/算子数字桥 String 入 / Number 出, 维度经 handler 落新值 (原 @change 副作用收进同一处)
const modeOpts = NODE_MODE_OPTIONS.map((m) => ({ v: m.key, t: m.label }))
const approachOpts = NODE_APPROACH_OPTIONS.map((a) => ({ v: a.key, t: a.label }))
/** 最近一次多人方式 (单人态切回多人用; 单人只改 mode 一个键, 不丢用户选过的依次/或签/会签) */
const multiMode = ref<string>(NODE_MODES.sequence)
/** 当前审批方式 (存量三值 = 多人) */
const approach = computed<string>(() =>
  local.value && local.value.kind === NODE_KINDS.approver && isSingleMode(local.value.mode)
    ? NODE_APPROACHES.single : NODE_APPROACHES.multi)
/** 来源下拉选项集 (单人 = 成员/部门含下级/标签三型; 多人 = 存量全量) */
const sourceOpts = computed(() => sourceOptionsForMode(
  approach.value === NODE_APPROACHES.single ? NODE_MODES.single : NODE_MODES.sequence,
).map((s) => ({ v: s.key, t: s.label })))
const levelOpts = NODE_CHAIN_LEVEL_OPTIONS.map((l) => ({ v: String(l), t: `自部门起 ${l} 级负责人` }))
const dimSelectOpts = computed(() => dimOptions.value.map((d) => ({ v: d.key, t: d.label })))
const opOpts = DURATION_OP_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
/** 发起人三型下拉 (刀2: 部门含下级/标签/指定成员, 值控件随型别切换) */
const initiatorKindOpts = INITIATOR_KIND_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
/** 范围型下拉 (自选追加 / 申请人自选共用; 0 = 不限, 1/2/3 同发起准入码表, 值控件随型别复用同三份候选) */
const scopeKindOpts = [{ v: '0', t: '不限' }, ...initiatorKindOpts]

/** 本地编辑副本 (树节点是可序列化纯数据, JSON 深拷贝安全) */
const local = ref<FlowNodeInput | null>(null)

watch(open, (v) => {
  if (!v) return
  local.value = props.node ? JSON.parse(JSON.stringify(props.node)) as FlowNodeInput : null
  // 发起申请节点 (刀3): 两键补默认值 (存量/无配置态进来也能直接编辑)
  if (local.value?.kind === NODE_KINDS.initiator) {
    local.value.initiatorKind ??= INITIATOR_KINDS.dept
    local.value.values ??= []
  }
  if (local.value) local.value.roleKeys ??= []
  // 自选追加范围 (本刀): 纯 allowAppend 存量节点进来时补值集容器 (型缺省 = 不限)
  if (local.value?.allowAppend === true) local.value.appendScopeValues ??= []
  // 申请人自选范围 (切片 D): 自选节点进来时补值集容器 (型缺省 = 不限)
  const opened = local.value
  if (opened?.source === NODE_SOURCES.applicantChoice) opened.choiceScopeValues ??= []
  // 审批方式记忆 (刀①): 打开单人节点时「多人方式」回退依次; 存量节点回填自己的方式
  multiMode.value = local.value && !isSingleMode(local.value.mode)
    ? local.value.mode : NODE_MODES.sequence
  // 候选即拉 (D4②: 字典型台账消费点即拉, 静默失败旧值兜底)
  void loadApprovalUsers()
  void loadDepts()
  void loadEmployeeLabels().catch(() => {})
  void loadLeaveTypes().catch(() => {})
})

/** 取消勾选 allowAppend → 范围载荷随开关清除 (serialize 只在配置时写两键, 重新勾选从头配) */
watch(() => local.value?.allowAppend, (on, prev) => {
  const nd = local.value
  if (!nd || on === true || prev !== true) return
  delete nd.appendScopeKind
  delete nd.appendScopeValues
})

function save(): void {
  if (local.value) emit('save', local.value)
  open.value = false
}

function close(): void {
  open.value = false
}

/** 切审批方式 (刀① 单人/多人): 单人 = mode 单值 + 范围收窄三型 + 清自选追加;
 *  多人 = 回到最近一次的依次/或签/会签 (节点数据只有 mode 一个键, 不加新键) */
function onApproachPick(v: string): void {
  const nd = local.value
  if (!nd) return
  if (v === NODE_APPROACHES.single) {
    if (!isSingleMode(nd.mode)) multiMode.value = nd.mode
    nd.mode = NODE_MODES.single
    nd.allowAppend = false
    delete nd.appendScopeKind
    delete nd.appendScopeValues
    if (!SINGLE_SOURCE_KEYS.includes(nd.source)) onSourceChange(NODE_SOURCES.members)
    return
  }
  nd.mode = multiMode.value
}

/** 切来源 (OaSelect 换装后新值经 handler 传入, 时序同原 @change): 清无关载荷, 保编辑态干净;
 *  deptIds 供 dept_tag/dept_subtree 两来源共用 */
function onSourceChange(v: string): void {
  const nd = local.value
  if (!nd) return
  nd.source = v
  if (nd.source !== NODE_SOURCES.members) nd.userIds = []
  if (nd.source !== NODE_SOURCES.deptLeaderChain) nd.level = undefined
  if (nd.source !== NODE_SOURCES.tag && nd.source !== NODE_SOURCES.deptTag) nd.tagIds = []
  if (nd.source !== NODE_SOURCES.deptTag && nd.source !== NODE_SOURCES.deptSubtree) nd.deptIds = []
  if (nd.source === NODE_SOURCES.role) nd.roleKeys ??= []
  else nd.roleKeys = []
  // 申请人自选范围 (切片 D): 切走该来源即清两键 (回到该来源重新配)
  if (nd.source !== NODE_SOURCES.applicantChoice) {
    delete nd.choiceScopeKind
    delete nd.choiceScopeValues
  }
}

/** 连续级数 (OaSelect 数字桥接): String 入 / Number 出; 未选时 level=undefined, 空值显 placeholder (原 select 空白同义) */
function onLevel(v: string): void {
  const nd = local.value
  if (nd) nd.level = Number(v)
}

/** 换条件维度: 新值落 dim 后跑原 @change 清载荷 (OaSelect 无 @change, 落值与副作用收进同一 handler) */
function onDimPick(c: FlowConditionInput, v: string): void {
  c.dim = v
  onDimChange(c)
}

/** 换算子 (OaSelect 数字桥接): String 入 / Number 出 */
function onOpPick(c: FlowConditionInput, v: string): void {
  c.op = Number(v)
}

/** 换发起人类型 (刀2): 数字桥接 + 换型清值集 (部门/标签/成员值域不同; 刀3 发起申请节点同吃) */
function onInitiatorKindPick(c: { initiatorKind?: number | null, values?: string[] }, v: string): void {
  c.initiatorKind = Number(v)
  c.values = []
}

/** 换自选追加范围类型 (本刀): 0 = 不限 → kind=null; 换型清值集 (值域随型不同) */
function onAppendScopeKindPick(
  nd: { appendScopeKind?: number | null, appendScopeValues?: string[] },
  v: string,
): void {
  const code = Number(v)
  nd.appendScopeKind = code === 0 ? null : code
  nd.appendScopeValues = []
}

/** 换申请人自选范围类型 (切片 D): 0 = 不限 → kind=null; 换型清值集 (值域随型不同) */
function onChoiceScopeKindPick(
  nd: { choiceScopeKind?: number | null, choiceScopeValues?: string[] },
  v: string,
): void {
  const code = Number(v)
  nd.choiceScopeKind = code === 0 ? null : code
  nd.choiceScopeValues = []
}

// ──── 候选 (部门/标签照 ApprovalRouteModal 现法) ────

const deptRows = ref<DeptSelectRow[]>([])
const deptError = ref('')

async function loadDepts(): Promise<void> {
  if (deptRows.value.length) return
  deptError.value = ''
  try {
    deptRows.value = await searchDepartments('')
  } catch (e) {
    deptError.value = e instanceof Error ? e.message : '读取部门列表失败'
  }
}

/** 条件值 MultiSelect 选项 (条件维刀): 部门 = 启用部门全量「名（全路径）」;
 *  假种 = 字典 enabled 行 (兜底码表), 值 = 假种码字符串 (与后端条件 values 同域) */
const deptOpts = computed(() =>
  deptRows.value.map((d) => ({ v: String(d.id), t: `${d.name}（${d.fullName}）` })))
const leaveOpts = computed(() =>
  leaveTypeOptions().map((t) => ({ v: String(t.code), t: t.label })))
/** 员工标签条件值选项 (刀2 empTag 维): 标签台账 id 全量 (停用不过滤, 判定口径不看停用位) */
const empTagOpts = computed(() =>
  ORG_EMPLOYEE_LABELS.map((t) => ({ v: String(t.id), t: t.labelName })))
/** 当前节点各选人框已选中的成员 id (老配置可能含供应商, 这些值要留在候选里作禁用项回显) */
function pickedMemberIds(nd: FlowNodeInput | null): Set<string> {
  const ids = new Set<string>()
  if (!nd) return ids
  const add = (xs?: string[]): void => { for (const x of xs ?? []) ids.add(x) }
  if (nd.kind === NODE_KINDS.initiator && nd.initiatorKind === INITIATOR_KINDS.members) add(nd.values)
  if (nd.source === NODE_SOURCES.members) add(nd.userIds)
  if (nd.allowAppend === true && nd.appendScopeKind === INITIATOR_KINDS.members) add(nd.appendScopeValues)
  if (nd.source === NODE_SOURCES.applicantChoice
    && nd.choiceScopeKind === INITIATOR_KINDS.members) add(nd.choiceScopeValues)
  for (const b of nd.branches ?? []) {
    for (const c of b.conditions) {
      if (c.dim === CONDITION_DIMS.initiator
        && c.initiatorKind !== INITIATOR_KINDS.dept
        && c.initiatorKind !== INITIATOR_KINDS.tag) add(c.values)
    }
  }
  return ids
}
/** 指定成员候选 (MultiSelect 吃 {v,t}; 标签带工号, 与旧复选框行同形)。
 *  供应商账号不进流程选人 (2026-12-22): 候选只留内部员工; 老配置已选的供应商作禁用项保留,
 *  chip 仍显姓名且可点 × 移除, 但不能再新增 */
const memberOpts = computed(() => {
  const picked = pickedMemberIds(local.value)
  return APPROVAL_USERS
    .filter((u) => u.type !== 'supplier' || picked.has(u.id))
    .map((u) => ({
      v: u.id,
      t: `${u.name} #${u.id}`,
      ...(u.type === 'supplier' ? { disabled: true } : {}),
    }))
})
/** 指定角色候选 (V327): 角色显示名活源 ROLE_LABELS (会话 roleNames / 种子回填) */
const roleOpts = computed(() => Object.entries(ROLE_LABELS).map(([v, t]) => ({ v, t })))

// ──── 分支编辑 (branch 节点; 刀3 单分支聚焦: 点哪条列头编辑哪条, 增删分支走画布) ────

/** 聚焦分支 (按 props.branchIndex 取; 越界折 null 显空态) */
const focusedBranch = computed(() => {
  const list = local.value?.branches ?? []
  const idx = props.branchIndex ?? 0
  const branch = list[idx]
  return branch ? { branch, index: idx } : null
})

function newCondition(): FlowConditionInput {
  return {
    dim: dims.value[0] ?? CONDITION_DIMS.dept, op: 1, values: [], value: null, value2: null,
    initiatorKind: INITIATOR_KINDS.dept,
  }
}

function addCondition(branch: { conditions: FlowConditionInput[] }): void {
  branch.conditions.push(newCondition())
}

function onDimChange(c: FlowConditionInput): void {
  c.values = []
  c.op = dimIsSetValued(c.dim) ? null : 1
  c.value = null
  c.value2 = null
  if (c.dim === CONDITION_DIMS.initiator) c.initiatorKind = INITIATOR_KINDS.dept
}

/** 条件行摘要 (行尾灰字回显拼出的语义) */
function condHint(c: FlowConditionInput): string {
  if (dimIsSetValued(c.dim) && c.values.length) return conditionText(c)
  if (!dimIsSetValued(c.dim) && c.value !== null) return conditionText(c)
  return ''
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    close-on-backdrop
    :title="!local ? '' : local.kind === NODE_KINDS.branch ? '编辑条件分支' : local.kind === NODE_KINDS.cc ? '编辑抄送节点' : local.kind === NODE_KINDS.initiator ? '编辑发起申请节点' : '编辑审批节点'"
    @close="close"
  >
    <div
      v-if="local"
      class="mt-4 space-y-3.5"
    >
      <!-- 发起申请节点 (刀3): 类型 + 随型别 MultiSelect; 不渲染审批方式/选人来源两栏 -->
      <template v-if="local.kind === NODE_KINDS.initiator">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">发起人类型</label>
          <OaSelect
            :model-value="String(local.initiatorKind ?? INITIATOR_KINDS.dept)"
            class="w-full"
            size="md"
            :options="initiatorKindOpts"
            @update:model-value="onInitiatorKindPick(local, $event)"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">可发起范围</label>
          <p
            v-if="deptError && local.initiatorKind === INITIATOR_KINDS.dept"
            class="rounded-[8px] border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
            role="alert"
          >
            部门列表加载失败：{{ deptError }}
          </p>
          <MultiSelect
            v-else-if="local.initiatorKind === INITIATOR_KINDS.dept"
            v-model="local.values"
            class="w-full"
            :options="deptOpts"
            placeholder="打字搜索部门（含下级）"
          />
          <MultiSelect
            v-else-if="local.initiatorKind === INITIATOR_KINDS.tag"
            v-model="local.values"
            class="w-full"
            :options="empTagOpts"
            placeholder="打字搜索员工标签"
          />
          <MultiSelect
            v-else
            v-model="local.values"
            class="w-full"
            :options="memberOpts"
            placeholder="打字搜索成员"
          />
          <p class="mt-1 text-[11.5px] text-ink-3">
            留空 = 全部人员可发起
          </p>
        </div>
      </template>

      <!-- 审批/抄送: 审批方式 + 多人方式 (仅多人) + 来源 + 载荷 -->
      <template v-else-if="local.kind !== NODE_KINDS.branch">
        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ local.kind === NODE_KINDS.cc ? '多人方式' : '审批方式' }}</label>
            <!-- 抄送节点无单人语义: 保持存量只读「多人方式」 -->
            <OaSelect
              v-if="local.kind === NODE_KINDS.cc"
              v-model="local.mode"
              class="w-full"
              size="md"
              :options="modeOpts"
              disabled
            />
            <OaSelect
              v-else
              :model-value="approach"
              class="w-full"
              size="md"
              :options="approachOpts"
              @update:model-value="onApproachPick"
            />
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">选人来源</label>
            <OaSelect
              :model-value="local.source"
              class="w-full"
              size="md"
              :options="sourceOpts"
              @update:model-value="onSourceChange"
            />
          </div>
        </div>
        <!-- 多人方式 (刀①: 单人 = 恒一人, 方式行退出; 抄送在上面占位) -->
        <div v-if="local.kind === NODE_KINDS.approver && approach === NODE_APPROACHES.multi">
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">多人方式</label>
          <OaSelect
            v-model="local.mode"
            class="w-full"
            size="md"
            :options="modeOpts"
          />
        </div>

        <!-- 指定成员 (2026-11-12: 候选复选框列表换 MultiSelect —— 选完 chip 里一眼看全是谁,
             圆点框只显示「已选 N 人」看不出人名) -->
        <div v-if="local.source === NODE_SOURCES.members">
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">成员<span class="text-down">*</span></label>
          <p
            v-if="APPROVAL_USERS_ERROR.text"
            class="rounded-[8px] border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
            role="alert"
          >
            成员候选读取失败：{{ APPROVAL_USERS_ERROR.text }}
          </p>
          <MultiSelect
            v-else
            v-model="local.userIds"
            class="w-full"
            :options="memberOpts"
            placeholder="打字搜索成员，可多选"
            empty-text="没有可选成员"
          />
        </div>

        <!-- 连续多级负责人 -->
        <div v-else-if="local.source === NODE_SOURCES.deptLeaderChain">
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">连续级数</label>
          <OaSelect
            :model-value="local.level == null ? '' : String(local.level)"
            class="iw-l"
            size="md"
            :options="levelOpts"
            placeholder="请选择"
            @update:model-value="onLevel"
          />
        </div>

        <!-- 指定角色 (V327 主数据删除: role_key 列表, 提交时按角色启用账号展开) -->
        <div v-else-if="local.source === NODE_SOURCES.role">
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">角色<span class="text-down">*</span></label>
          <MultiSelect
            v-model="local.roleKeys"
            class="w-full"
            :options="roleOpts"
            placeholder="打字搜索角色，可多选"
            empty-text="角色字典为空"
          />
        </div>

        <!-- 指定标签 (2026-11-16: 复选框胶囊组换 MultiSelect, 同「指定成员」现形态) -->
        <div v-else-if="local.source === NODE_SOURCES.tag">
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">标签<span class="text-down">*</span></label>
          <MultiSelect
            v-model="local.tagIds"
            class="w-full"
            :options="empTagOpts"
            placeholder="打字搜索标签，可多选"
            empty-text="标签字典为空"
          />
        </div>

        <!-- 指定部门中带指定标签 (交集、仅直属 —— 部门含下级用第 8 种 dept_subtree) -->
        <div v-else-if="local.source === NODE_SOURCES.deptTag">
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">部门 + 标签（交集，两者都必选）</label>
          <p
            v-if="deptError"
            class="rounded-[8px] border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
            role="alert"
          >
            部门列表加载失败：{{ deptError }}
          </p>
          <div
            v-else
            class="max-h-32 overflow-y-auto rounded-[8px] border border-line"
          >
            <label
              v-for="opt in deptRows"
              :key="opt.id"
              class="flex cursor-pointer items-center gap-2.5 border-b border-line/60 px-3 py-1.5 text-[12.5px] last:border-0 hover:bg-accent-soft"
            >
              <input
                v-model="local.deptIds"
                class="h-4 w-4 accent-accent"
                type="checkbox"
                :value="opt.id"
              >
              <span class="min-w-0 truncate">
                <span class="font-semibold text-ink">{{ opt.name }}</span>
                <span class="ml-1.5 text-[11.5px] text-ink-3">{{ opt.fullName }}</span>
              </span>
            </label>
          </div>
          <div class="mt-2">
            <MultiSelect
              v-model="local.tagIds"
              class="w-full"
              :options="empTagOpts"
              placeholder="打字搜索标签，可多选"
              empty-text="标签字典为空"
            />
          </div>
        </div>

        <!-- 指定部门（含下级）: 勾选部门 = 该部门及其所有下级部门的全部员工 -->
        <div v-else-if="local.source === NODE_SOURCES.deptSubtree">
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">部门<span class="text-down">*</span>（勾选即含下级全部员工，已选 {{ (local.deptIds ?? []).length }} 个部门）</label>
          <p
            v-if="deptError"
            class="rounded-[8px] border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
            role="alert"
          >
            部门列表加载失败：{{ deptError }}
          </p>
          <OrgDeptTreeChecks
            v-else
            :model-value="local.deptIds ?? []"
            @update:model-value="local.deptIds = $event"
          />
        </div>

        <!-- 允许发起人自选追加 (2026-11-16): 审批/抄送同构复用, 独立于来源 —— 配置成员在前,
             自选成员按序其后 (依次=链尾顺延 / 或签·会签=并入同级集合); 切来源不清本开关;
             刀①: 单人节点不显示 (勾上就不再是单人) -->
        <div
          v-if="!isSingleMode(local.mode)"
          class="rounded-[8px] border border-line/70 px-3 py-2"
        >
          <label class="flex cursor-pointer items-center gap-2 text-[12.5px] font-semibold text-ink">
            <input
              v-model="local.allowAppend"
              class="h-4 w-4 accent-accent"
              type="checkbox"
            >
            允许发起人在此节点自选追加
          </label>
          <p class="mt-1 text-[11.5px] text-ink-3">
            允许发起人在此节点自选追加（依次=链尾顺延，或签/会签=并入同级集合）
          </p>
          <!-- 自选追加范围 (本刀): 勾选 allowAppend 后原地展开, 型下拉 + 值控件照发起申请节点准入三型;
               型=不限 不写范围键, 有型必配值 (serializeFlowTree 型值成对闸) -->
          <div
            v-if="local.allowAppend"
            class="mt-2 space-y-2 border-t border-line/70 pt-2"
          >
            <div>
              <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">追加范围</label>
              <OaSelect
                :model-value="String(local.appendScopeKind ?? 0)"
                class="w-full"
                size="md"
                :options="scopeKindOpts"
                @update:model-value="onAppendScopeKindPick(local, $event)"
              />
            </div>
            <p
              v-if="local.appendScopeKind === INITIATOR_KINDS.dept && deptError"
              class="rounded-[8px] border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
              role="alert"
            >
              部门列表加载失败：{{ deptError }}
            </p>
            <MultiSelect
              v-else-if="local.appendScopeKind === INITIATOR_KINDS.dept"
              v-model="local.appendScopeValues"
              class="w-full"
              :options="deptOpts"
              placeholder="打字搜索部门（含下级）"
            />
            <MultiSelect
              v-else-if="local.appendScopeKind === INITIATOR_KINDS.tag"
              v-model="local.appendScopeValues"
              class="w-full"
              :options="empTagOpts"
              placeholder="打字搜索员工标签"
            />
            <MultiSelect
              v-else-if="local.appendScopeKind === INITIATOR_KINDS.members"
              v-model="local.appendScopeValues"
              class="w-full"
              :options="memberOpts"
              placeholder="打字搜索成员"
            />
            <p
              v-if="local.appendScopeKind == null"
              class="text-[11.5px] text-ink-3"
            >
              不限 = 发起人可从全员中自选
            </p>
          </div>
        </div>

        <!-- 申请人自选范围 (切片 D): 仅 source=申请人自选展开; 型下拉 + 值控件随型复用同三份候选;
             0 = 不限 不写范围键, 1/2/3 有型必配值 (serializeFlowTree 型值成对闸) -->
        <div
          v-if="local.source === NODE_SOURCES.applicantChoice"
          class="rounded-[8px] border border-line/70 px-3 py-2"
        >
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">自选范围</label>
            <OaSelect
              :model-value="String(local.choiceScopeKind ?? 0)"
              class="w-full"
              size="md"
              :options="scopeKindOpts"
              @update:model-value="onChoiceScopeKindPick(local, $event)"
            />
          </div>
          <p
            v-if="local.choiceScopeKind === INITIATOR_KINDS.dept && deptError"
            class="mt-2 rounded-[8px] border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
            role="alert"
          >
            部门列表加载失败：{{ deptError }}
          </p>
          <MultiSelect
            v-else-if="local.choiceScopeKind === INITIATOR_KINDS.dept"
            v-model="local.choiceScopeValues"
            class="mt-2 w-full"
            :options="deptOpts"
            placeholder="打字搜索部门（含下级）"
          />
          <MultiSelect
            v-else-if="local.choiceScopeKind === INITIATOR_KINDS.tag"
            v-model="local.choiceScopeValues"
            class="mt-2 w-full"
            :options="empTagOpts"
            placeholder="打字搜索员工标签"
          />
          <MultiSelect
            v-else-if="local.choiceScopeKind === INITIATOR_KINDS.members"
            v-model="local.choiceScopeValues"
            class="mt-2 w-full"
            :options="memberOpts"
            placeholder="打字搜索成员"
          />
          <p
            v-if="local.choiceScopeKind == null"
            class="mt-2 text-[11.5px] text-ink-3"
          >
            不限 = 发起人可从全员中自选
          </p>
        </div>
      </template>

      <!-- 条件分支: 单分支聚焦编辑 (点哪条列头编辑哪条; 增删分支走画布) -->
      <template v-else>
        <div
          v-if="focusedBranch"
          class="rounded-[10px] border border-line p-3"
        >
          <div class="flex items-center gap-2">
            <input
              v-model="focusedBranch.branch.name"
              class="inp h-8 iw-m text-[12.5px]"
              maxlength="50"
              placeholder="分支名"
            >
            <span class="ml-auto text-[11.5px] text-ink-3">优先级 {{ focusedBranch.index + 1 }}（= 位置，自动编号）</span>
          </div>
          <div class="mt-2 space-y-2">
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
                <!-- 集合维: 部门 / 假种多选 (MultiSelect 统一件; 假种选项接字典) -->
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
                <!-- 员工标签维 (刀2): 多选标签 id (与后端判定同一份 hros_emp_label_rel 绑定,
                     停用标签行不过滤 —— 绑了停用标签的在途单仍应命中) -->
                <MultiSelect
                  v-else-if="c.dim === CONDITION_DIMS.empTag"
                  v-model="c.values"
                  class="w-auto min-w-0 flex-1"
                  :options="empTagOpts"
                  placeholder="打字搜索员工标签"
                />
                <!-- 发起人维 (刀2 发起范围重构): 类型下拉 + 随型别值控件 —— 第一层分支配此维
                     即构成发起准入 (树外发起人被拒); 部门含下级与 dept 维同祖先链口径,
                     标签同 empTag, 成员 = sys_user id 多值 OR -->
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
                <!-- 数值维: 算子 + 值 (+介于上界) -->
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
                <!-- 集合维多值 = OR 语义 (值集内任一命中即满足), 行内灰字点明 -->
                <span
                  v-if="dimIsSetValued(c.dim) && c.values.length > 1"
                  class="text-[11px] text-ink-3"
                >满足任一</span>
                <button
                  v-oa-tip="'删除条件'"
                  class="icon-btn ml-auto"
                  @click="focusedBranch.branch.conditions.splice(ci, 1)"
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
        </div>
        <p
          v-else
          class="text-[12.5px] text-ink-3"
        >
          该分支已在画布上被删除
        </p>
      </template>
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="close"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
  </Drawer>
</template>
