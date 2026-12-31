<script setup lang="ts">
// 组织架构图页 /org/chart — 自上而下的画布式常规架构图 (HTML 节点 + SVG 正交连线)。
// 数据一次拉全图: GET /api/org/chart/detail 的部门节点内嵌启用岗位 (同部门 parentId 串链),
// 只读展示; 页头「新建管理机构 / 设置公司负责人」与机构节点删除是仅有的写口。
// 交互只改变视图 (缩放/平移/折叠), 不改数据, 视图状态不持久化。
import { computed, nextTick, reactive, ref } from 'vue'
import { ChevronDown, ChevronRight, Plus, Save, UserRound, X } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import ChartCard from '@/components/ChartCard.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import PaneRow from '@/components/PaneRow.vue'
import Drawer from '@/components/Drawer.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import {
  ORG_CHART, createOrgAgency, loadOrgChart, removeOrgAgency, setOrgCompanyLeader,
  type OrgChartNode, type OrgChartPosition,
} from '@/data/org'
import { fetchEmployeeOptions, type EmployeeOption } from '@/data/personnel'
import { submitWithToast } from '@/stores/toast'

const loading = ref(false)
const loadError = ref('')

async function load(): Promise<void> {
  loading.value = true
  loadError.value = ''
  try {
    await loadOrgChart()
    await nextTick()
    fit()
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : '读取架构图失败'
  }
  loading.value = false
}
// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): loadOrgChart 每次露面现拉全图
// (原 onMounted 挪 activated, KeepAlive 下首挂双触发不双请求)
useKeepAliveRefresh(() => void load())

// ──── 画布布局: 定宽方框 + 子树居中 + 正交折线 ────

const ROOT_W = 200
const ROOT_H = 64
const ORG_W = 184
const ORG_H = 82
const POS_W = 132
const POS_H = 36
const HGAP = 22
const VGAP = 44

interface LayoutNode {
  key: string
  kind: 'org' | 'position'
  name: string
  badge: string
  org: OrgChartNode | null
  width: number
  height: number
  expandable: boolean
  children: LayoutNode[]
  x: number
  y: number
  subW: number
  depth: number
}

interface LayoutEdge { key: string; d: string }
interface ChartLayout { nodes: LayoutNode[]; edges: LayoutEdge[]; width: number; height: number }

/** 折叠登记: 键存在 = 该节点收起 (部门节点与岗位链都算) */
const collapsed = reactive<Record<string, true>>({})

function typeText(node: OrgChartNode): string {
  if (node.type === 1) return '公司'
  if (node.type === 4) return '管理机构'
  return '部门'
}

function positionForest(dept: OrgChartNode): LayoutNode[] {
  const positions = dept.positions
  const byId = new Map(positions.map((p) => [p.id, p]))
  const childrenOf = new Map<string, OrgChartPosition[]>()
  const roots: OrgChartPosition[] = []
  for (const position of positions) {
    if (position.parentId && position.parentId !== position.id && byId.has(position.parentId)) {
      const list = childrenOf.get(position.parentId) ?? []
      list.push(position)
      childrenOf.set(position.parentId, list)
    } else {
      roots.push(position)
    }
  }
  const visited = new Set<string>()
  const build = (position: OrgChartPosition): LayoutNode => {
    visited.add(position.id)
    const key = `p${position.id}`
    const candidates = childrenOf.get(position.id) ?? []
    const kids = collapsed[key]
      ? []
      : candidates.filter((c) => !visited.has(c.id)).map(build)
    return {
      key, kind: 'position', name: position.name, badge: '', org: null,
      width: POS_W, height: POS_H, expandable: candidates.length > 0,
      children: kids, x: 0, y: 0, subW: 0, depth: 0,
    }
  }
  const out = roots.map(build)
  // 脏数据兜底: 环形引用走不到根的岗位也上画布, 避免整链消失
  for (const position of positions) {
    if (!visited.has(position.id)) out.push(build(position))
  }
  return out
}

function orgNode(node: OrgChartNode): LayoutNode {
  const key = `d${node.id}`
  const kids: LayoutNode[] = []
  if (!collapsed[key]) {
    kids.push(...positionForest(node))
    kids.push(...node.list.map(orgNode))
  }
  const root = node.type === 1
  return {
    key, kind: 'org', name: node.name, badge: typeText(node), org: node,
    width: root ? ROOT_W : ORG_W, height: root ? ROOT_H : ORG_H,
    expandable: node.positions.length > 0 || node.list.length > 0,
    children: kids, x: 0, y: 0, subW: 0, depth: 0,
  }
}

const layout = computed<ChartLayout>(() => {
  const root = ORG_CHART.root
  if (!root) return { nodes: [], edges: [], width: 0, height: 0 }

  const rootNode = orgNode(root)
  const rowHeights: number[] = []
  const nodes: LayoutNode[] = []

  const measure = (node: LayoutNode): void => {
    if (!node.children.length) {
      node.subW = node.width
      return
    }
    let total = 0
    for (const child of node.children) {
      measure(child)
      total += child.subW
    }
    node.subW = Math.max(node.width, total + HGAP * (node.children.length - 1))
  }

  const place = (node: LayoutNode, left: number, depth: number): void => {
    node.x = left + node.subW / 2
    node.depth = depth
    nodes.push(node)
    rowHeights[depth] = Math.max(rowHeights[depth] ?? 0, node.height)
    if (!node.children.length) return
    const total = node.children.reduce((sum, child) => sum + child.subW, 0)
      + HGAP * (node.children.length - 1)
    let cursor = left + (node.subW - total) / 2
    for (const child of node.children) {
      place(child, cursor, depth + 1)
      cursor += child.subW + HGAP
    }
  }

  measure(rootNode)
  place(rootNode, 0, 0)

  const rowY: number[] = []
  let cursorY = 0
  for (let depth = 0; depth < rowHeights.length; depth++) {
    rowY[depth] = cursorY
    cursorY += (rowHeights[depth] ?? 0) + VGAP
  }
  for (const node of nodes) node.y = rowY[node.depth] ?? 0

  const edges: LayoutEdge[] = []
  for (const node of nodes) {
    for (const child of node.children) {
      const startY = node.y + node.height
      const midY = (startY + child.y) / 2
      edges.push({
        key: `${node.key}-${child.key}`,
        d: `M ${node.x} ${startY} V ${midY} H ${child.x} V ${child.y}`,
      })
    }
  }

  let height = 0
  for (const node of nodes) height = Math.max(height, node.y + node.height)

  return { nodes, edges, width: rootNode.subW, height }
})

function toggleNode(key: string): void {
  if (collapsed[key]) delete collapsed[key]
  else collapsed[key] = true
}

// ──── 缩放 / 平移 / 适应画布 ────

const viewport = ref<HTMLElement | null>(null)
const scale = ref(1)
const tx = ref(0)
const ty = ref(0)
const dragging = ref(false)
const MIN_SCALE = 0.35
const MAX_SCALE = 2

function clampScale(value: number): number {
  return Math.min(MAX_SCALE, Math.max(MIN_SCALE, value))
}

function zoomAt(factor: number, cx: number, cy: number): void {
  const next = clampScale(scale.value * factor)
  const k = next / scale.value
  tx.value = cx - k * (cx - tx.value)
  ty.value = cy - k * (cy - ty.value)
  scale.value = next
}

function zoomBy(factor: number): void {
  const el = viewport.value
  if (!el) return
  zoomAt(factor, el.clientWidth / 2, el.clientHeight / 2)
}

function onWheel(e: WheelEvent): void {
  const el = viewport.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  zoomAt(e.deltaY < 0 ? 1.12 : 1 / 1.12, e.clientX - rect.left, e.clientY - rect.top)
}

/** 适应画布: 最多 1 倍, 内容居中; 内容空/未测量时回到原点 */
function fit(): void {
  const el = viewport.value
  if (!el || !layout.value.width || !layout.value.height) {
    scale.value = 1
    tx.value = 0
    ty.value = 0
    return
  }
  const pad = 32
  const next = Math.min(
    1,
    (el.clientWidth - pad * 2) / layout.value.width,
    (el.clientHeight - pad * 2) / layout.value.height,
  )
  scale.value = clampScale(next)
  tx.value = (el.clientWidth - layout.value.width * scale.value) / 2
  ty.value = (el.clientHeight - layout.value.height * scale.value) / 2
}

let drag: { px: number; py: number; tx: number; ty: number } | null = null

function onPointerDown(e: PointerEvent): void {
  if ((e.target as HTMLElement).closest('[data-node]')) return
  drag = { px: e.clientX, py: e.clientY, tx: tx.value, ty: ty.value }
  dragging.value = true
  ;(e.currentTarget as HTMLElement).setPointerCapture(e.pointerId)
}

function onPointerMove(e: PointerEvent): void {
  if (!drag) return
  tx.value = drag.tx + e.clientX - drag.px
  ty.value = drag.ty + e.clientY - drag.py
}

function onPointerUp(e: PointerEvent): void {
  if (!drag) return
  drag = null
  dragging.value = false
  const el = e.currentTarget as HTMLElement
  if (el.hasPointerCapture(e.pointerId)) el.releasePointerCapture(e.pointerId)
}

// ──── 公司负责人 ────

const leaderOpen = ref(false)
const leaderOptions = ref<EmployeeOption[]>([])
const leaderEmpId = ref('')
const leaderBusy = ref(false)
const { isDirty: leaderDirty } = useFormDirty(() => ({ empId: leaderEmpId.value }), leaderOpen)
/** 负责人单选挂 OaSelect: 空值槽照原占位词面, 其余 值=id/标签=姓名 (H6: 映射走 computed) */
const leaderSelectOptions = computed(() => [
  { v: '', t: '未设置（卸任）' },
  ...leaderOptions.value.map((opt) => ({ v: opt.id, t: opt.name })),
])

async function openLeader(): Promise<void> {
  leaderEmpId.value = ORG_CHART.root?.leaderId ?? ''
  leaderOpen.value = true
  try {
    leaderOptions.value = await fetchEmployeeOptions()
  } catch (e) {
    leaderOpen.value = false
    loadError.value = e instanceof Error ? e.message : '读取员工名单失败'
  }
}

async function saveLeader(): Promise<void> {
  if (leaderBusy.value) return
  leaderBusy.value = true
  const okMsg = leaderEmpId.value ? '公司负责人已更新' : '公司负责人已卸任'
  if (await submitWithToast(() => setOrgCompanyLeader(leaderEmpId.value), okMsg)) {
    leaderOpen.value = false
    await nextTick()
    fit()
  }
  leaderBusy.value = false
}

// ──── 管理机构 ────

const agencyOpen = ref(false)
const agencyName = ref('')
const agencyBusy = ref(false)
const { isDirty: agencyDirty } = useFormDirty(() => ({ name: agencyName.value }), agencyOpen)

function openAgencyCreate(): void {
  agencyName.value = ''
  agencyOpen.value = true
}

async function saveAgency(): Promise<void> {
  if (agencyBusy.value) return
  agencyBusy.value = true
  if (await submitWithToast(() => createOrgAgency(agencyName.value), '管理机构已新建')) {
    agencyOpen.value = false
    await nextTick()
    fit()
  }
  agencyBusy.value = false
}

const delAgency = ref<OrgChartNode | null>(null)
const delAgencyBusy = ref(false)

async function confirmDeleteAgency(): Promise<void> {
  const node = delAgency.value
  if (!node || delAgencyBusy.value) return
  delAgencyBusy.value = true
  if (await submitWithToast(() => removeOrgAgency(node.id), '管理机构已删除')) {
    delAgency.value = null
    await nextTick()
    fit()
  }
  delAgencyBusy.value = false
}

/** 看板签统计行: 原三张手写统计卡收编进 KpiStrip (数字同源 ORG_CHART.stat) */
const statStrip = computed<KpiStripItem[]>(() => [
  { label: '在职员工', value: ORG_CHART.stat.count },
  { label: '组织节点数', value: ORG_CHART.stat.deptCount },
  { label: '部门层级', value: ORG_CHART.stat.deptLevel },
])

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'orgchart-add-agency', label: '新建管理机构', icon: Plus, onClick: openAgencyCreate },
  { id: 'orgchart-leader', label: '设置公司负责人', icon: UserRound, primary: true, onClick: openLeader },
]))
</script>

<template>
  <div class="space-y-4">
    <!-- 中心子页自绘骨架 (刀3: TabCenter 对 org 退役): 标题 + 中心签 + 页级动作 -->
    <PageHeader
      v-if="!hasTopbarActions"
      title="组织架构"
    >
      <button
        class="btn"
        @click="openAgencyCreate"
      >
        <Plus class="h-4 w-4" />新建管理机构
      </button>
      <button
        class="btn primary"
        @click="openLeader"
      >
        <UserRound class="h-4 w-4" />设置公司负责人
      </button>
    </PageHeader>

    <div
      v-if="loadError"
      class="rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] text-down"
      role="alert"
    >
      加载失败：{{ loadError }}
      <button
        class="btn xs ml-2"
        @click="load"
      >
        重试
      </button>
    </div>

    <!-- 统计行 (看板签数字区): 三格 KpiStrip 独占一行 -->
    <KpiStrip :items="statStrip" />

    <!-- 画布区卡 (看板签·画布型): 画布本体零改动, 缩放控件是画布自带件留在卡内 -->
    <PaneRow template="full">
      <ChartCard
        title="组织架构图"
        note="拖拽平移 · 滚轮缩放"
        flush
      >
        <div
          ref="viewport"
          class="relative h-[680px] select-none overflow-hidden"
          :class="dragging ? 'cursor-grabbing' : 'cursor-grab'"
          @wheel.prevent="onWheel"
          @pointerdown="onPointerDown"
          @pointermove="onPointerMove"
          @pointerup="onPointerUp"
          @pointercancel="onPointerUp"
        >
          <div
            class="absolute left-0 top-0 origin-top-left"
            :style="{
              transform: `translate(${tx}px, ${ty}px) scale(${scale})`,
              width: `${layout.width}px`,
              height: `${layout.height}px`,
            }"
          >
            <svg
              class="pointer-events-none absolute inset-0"
              :width="layout.width"
              :height="layout.height"
              aria-hidden="true"
            >
              <path
                v-for="edge in layout.edges"
                :key="edge.key"
                :d="edge.d"
                fill="none"
                stroke="var(--color-line-2)"
                stroke-width="1.5"
                stroke-linecap="round"
                stroke-linejoin="round"
              />
            </svg>

            <div
              v-for="node in layout.nodes"
              :key="node.key"
              data-node
              class="absolute"
              :style="{
                left: `${node.x - node.width / 2}px`,
                top: `${node.y}px`,
                width: `${node.width}px`,
                height: `${node.height}px`,
              }"
            >
              <div
                class="relative flex h-full w-full flex-col items-center justify-center rounded-[10px] border px-3 text-center transition-shadow hover:border-accent hover:shadow-md"
                :class="node.kind === 'position'
                  ? 'border-line-2 bg-panel-2'
                  : 'border-up/40 bg-up-soft'"
              >
                <template v-if="node.kind === 'org'">
                  <div class="flex w-full items-center justify-center gap-1.5">
                    <span
                      class="min-w-0 truncate text-[13px] font-bold text-ink"
                      :title="node.name"
                    >{{ node.name }}</span>
                    <span class="badge up shrink-0">{{ node.badge }}</span>
                  </div>
                  <div
                    v-if="node.org?.leaderName"
                    class="mt-1 w-full truncate text-[11px] text-ink-3"
                  >
                    负责人 {{ node.org.leaderName }}<span v-if="node.org.leaderJobTitle"> · {{ node.org.leaderJobTitle }}</span>
                  </div>
                  <div
                    v-if="node.org?.type !== 4"
                    class="mt-0.5 text-[11px] text-ink-3"
                  >
                    在职 {{ node.org?.count ?? 0 }} 人<span v-if="(node.org?.fullCount ?? 0) > (node.org?.count ?? 0)">（含下级共 {{ node.org?.fullCount }} 人）</span>
                  </div>
                </template>
                <span
                  v-else
                  class="w-full truncate text-[12px] font-semibold text-ink"
                  :title="node.name"
                >{{ node.name }}</span>

                <button
                  v-if="node.expandable"
                  class="absolute -bottom-2.5 left-1/2 grid h-5 w-5 -translate-x-1/2 place-items-center rounded-full border border-line-2 bg-bg text-ink-3 hover:text-accent"
                  type="button"
                  :aria-label="collapsed[node.key] ? '展开' : '收起'"
                  @click.stop="toggleNode(node.key)"
                >
                  <ChevronDown
                    v-if="!collapsed[node.key]"
                    class="h-3 w-3"
                  />
                  <ChevronRight
                    v-else
                    class="h-3 w-3"
                  />
                </button>
                <button
                  v-if="node.org?.type === 4"
                  v-oa-tip="'删除管理机构'"
                  class="absolute -right-2 -top-2 grid h-5 w-5 place-items-center rounded-full border border-line-2 bg-bg text-[12px] leading-none text-ink-3 hover:text-down"
                  type="button"
                  @click.stop="delAgency = node.org"
                >
                  ×
                </button>
              </div>
            </div>
          </div>

          <!-- 缩放工具条 -->
          <div class="absolute right-3 top-3 flex items-center gap-1.5">
            <button
              class="btn xs"
              type="button"
              aria-label="缩小"
              @click="zoomBy(1 / 1.2)"
            >
              −
            </button>
            <span class="w-10 text-center text-[11.5px] text-ink-3">{{ Math.round(scale * 100) }}%</span>
            <button
              class="btn xs"
              type="button"
              aria-label="放大"
              @click="zoomBy(1.2)"
            >
              +
            </button>
            <button
              class="btn xs"
              type="button"
              @click="fit"
            >
              适应画布
            </button>
          </div>

          <p
            v-if="loading"
            class="absolute inset-0 grid place-items-center text-[12.5px] text-ink-3"
          >
            加载中…
          </p>
          <p
            v-else-if="!layout.nodes.length"
            class="absolute inset-0 grid place-items-center text-[12.5px] text-ink-3"
          >
            还没有组织节点
          </p>
        </div>
      </ChartCard>
    </PaneRow>

    <!-- 公司负责人 -->
    <Drawer
      v-model:open="leaderOpen"
      size="sm"
      module="hr"
      title="设置公司负责人"
      :dirty="leaderDirty"
      :busy="leaderBusy"
      @close="leaderOpen = false"
    >
      <OaModalCard>
        <OaFormField label="公司负责人">
          <OaSelect
            v-model="leaderEmpId"
            class="w-full"
            size="md"
            :options="leaderSelectOptions"
          />
        </OaFormField>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="leaderOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="leaderBusy"
            @click="saveLeader"
          >
            <Save class="mr-1 h-3.5 w-3.5" />{{ leaderBusy ? '保存中…' : '保存' }}
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 新建管理机构 -->
    <Drawer
      v-model:open="agencyOpen"
      size="sm"
      module="hr"
      title="新建管理机构"
      :dirty="agencyDirty"
      :busy="agencyBusy"
      @close="agencyOpen = false"
    >
      <OaModalCard>
        <OaFormField
          label="机构名称"
          required
        >
          <input
            v-model="agencyName"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="如 董事会"
          >
        </OaFormField>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="agencyOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="agencyBusy"
            @click="saveAgency"
          >
            <Save class="mr-1 h-3.5 w-3.5" />{{ agencyBusy ? '保存中…' : '保存' }}
          </button>
        </div>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="delAgency"
      title="删除管理机构"
      :consequence="`将删除管理机构「${delAgency.name}」。`"
      ok-text="确认删除"
      :busy="delAgencyBusy"
      @close="delAgency = null"
      @ok="confirmDeleteAgency"
    />
  </div>
</template>
