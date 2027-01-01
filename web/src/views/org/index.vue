<script setup lang="ts">
// 组织架构 /org —— 部门树管理 (原站 B 档形态, 契约照 server com.jc.oa.hros.org 实装)
// 左树右详情: 树吃 GET /api/org/departments (嵌套行, sort 升序, 节点带类型/虚拟标记/子部门数);
// 详情面板展示树行能拿到的全字段 (编码/类型/状态/启用日期/简称/职能/描述/备注/虚拟/负责人/排序/父链),
// 树接口未回传的扩展列显「—」, 不编造。
// 写链全走各弹窗 + submitWithToast 钦定收口; 删除四连校验 (子部门/在职员工/负责人/岗位) 的拒因原句上屏。
// 按钮不做前端权限显隐 (红线 G 划界): 闸口在后端写闸, 越权照样拿到人话 403。
import { computed, ref, watch } from 'vue'
import { Archive, ChevronDown, ChevronRight, Network } from 'lucide-vue-next'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import OaSearch from '@/components/OaSearch.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import KvGrid from '@/components/KvGrid.vue'
import type { KvSectionData } from '@/components/KvGrid.vue'
import ActionMenu from '@/components/ActionMenu.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OrgDeptModal from '@/components/OrgDeptModal.vue'
import OrgDeptPositionPanel from '@/components/OrgDeptPositionPanel.vue'
import OrgDeptCloseModal from '@/components/OrgDeptCloseModal.vue'
import OrgClosedDrawer from '@/components/OrgClosedDrawer.vue'
import OrgDeptOpenModal from '@/components/OrgDeptOpenModal.vue'
import OrgDeptHistoryDrawer from '@/components/OrgDeptHistoryDrawer.vue'
import OrgDeptMergeModal from '@/components/OrgDeptMergeModal.vue'
import OrgDeptEmployeeDrawer from '@/components/OrgDeptEmployeeDrawer.vue'
import OrgPositionModal from '@/components/OrgPositionModal.vue'
import OrgExcelImportModal from '@/components/OrgExcelImportModal.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTreeCollapse } from '@/composables/useTreeCollapse'
import {
  ORG_DEPT_TREE, deptPathText, ensureOrgBoot, exportOrgDepartments, findDept, refreshOrg, removeDepartment, searchDepartments,
  type ClosedDeptRow, type DeptSelectRow, type OrgDeptNode,
} from '@/data/org'
import { submitWithToast } from '@/stores/toast'

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): refreshOrg 作废 boot 备忘真发 GET,
// 部门树/职级/岗位六键露面见最新; 原首屏兜底挪进 activated (首启不双请求), 失败静默走 BOOT_ERRORS
useKeepAliveRefresh(() => void refreshOrg())

// ──── 树展开/选中 ────

/** 折叠登记: 键存在 = 该节点收起 (缺省全展开, 深树点一下即收) */
const { collapsed, toggle: toggleDeptId, expand: expandDeptId } = useTreeCollapse()
const selectedId = ref('')

interface TreeRow { node: OrgDeptNode; depth: number }

/** 可见行扁平化 (深度缩进), 顺序与后端 sort 升序一致 */
const treeRows = computed<TreeRow[]>(() => {
  const out: TreeRow[] = []
  const walk = (nodes: OrgDeptNode[], depth: number): void => {
    for (const node of nodes) {
      out.push({ node, depth })
      if (!collapsed[node.id]) walk(node.children, depth + 1)
    }
  }
  walk(ORG_DEPT_TREE, 0)
  return out
})

const selected = computed(() => selectedId.value ? findDept(selectedId.value) : null)

/** 树换水/写后重拉后校准选中: 选中项没了 (被删/停用/换轨清空) 就回落到第一个根部门 */
watch(ORG_DEPT_TREE, () => {
  if (selectedId.value && findDept(selectedId.value)) return
  selectedId.value = ORG_DEPT_TREE[0]?.id ?? ''
})

const toggle = (node: OrgDeptNode): void => {
  if (!node.children.length) return
  toggleDeptId(node.id)
}

// ──── 平铺搜索 (GET /department/select-search; 点结果展开祖先并定位) ────

const searchText = ref('')
const searchRows = ref<DeptSelectRow[]>([])
const searching = ref(false)
const searchError = ref('')
let searchSeq = 0

async function runSearch(q: string): Promise<void> {
  const seq = ++searchSeq
  searching.value = true
  searchError.value = ''
  try {
    const rows = await searchDepartments(q)
    if (seq === searchSeq) searchRows.value = rows
  } catch (e) {
    if (seq === searchSeq) searchError.value = e instanceof Error ? e.message : '搜索部门失败'
  }
  if (seq === searchSeq) searching.value = false
}

// 防抖单源在 OaSearch (300ms 静默落值): 这里只认最终落值, 不再自挂计时器
watch(searchText, (q) => {
  const kw = q.trim()
  if (!kw) {
    searchSeq++
    searchRows.value = []
    searchError.value = ''
    searching.value = false
    return
  }
  void runSearch(kw)
})

function locate(row: DeptSelectRow): void {
  let pid = row.parentId
  let guard = 0
  while (pid && guard++ < 64) {
    expandDeptId(pid)
    pid = findDept(pid)?.parentId ?? ''
  }
  selectedId.value = row.id
  searchText.value = ''
}

// ──── 弹窗接线 ────

const modalOpen = ref(false)
/** 弹窗上下文: editId 空 = 新增, newParentId = 新增挂点 */
const editId = ref('')
const newParentId = ref('')

function openCreate(parentId: string): void {
  editId.value = ''
  newParentId.value = parentId
  modalOpen.value = true
}

function openEdit(id: string): void {
  editId.value = id
  newParentId.value = ''
  modalOpen.value = true
}

/** 新增子部门成功后把父支展开, 让新行立刻可见 (新节点 id 前端不知道, 选中态留在父节点) */
function onSaved(): void {
  const pid = editId.value ? '' : newParentId.value
  if (pid) expandDeptId(pid)
  historyTick.value++
}

// ──── 树行内新增岗位 ────

const positionOpen = ref(false)
const positionDepartmentId = ref('')

function openPositionCreate(departmentId: string): void {
  positionDepartmentId.value = departmentId
  positionOpen.value = true
}

// ──── 树行动作 (原右栏按钮整体下移) ────

const deptMenuItems = [
  { key: 'edit', label: '编辑' },
  { key: 'close', label: '停用' },
  { key: 'merge', label: '合并' },
  { key: 'employees', label: '部门员工' },
  { key: 'history', label: '变更记录' },
  { key: 'delete', label: '删除', danger: true },
]

/** 菜单动作统一作用于「该行部门」, 顺带把右栏切到同一部门 */
function onDeptAction(node: OrgDeptNode, key: string): void {
  selectedId.value = node.id
  if (key === 'edit') openEdit(node.id)
  else if (key === 'close') openClose(node)
  else if (key === 'merge') openMerge(node)
  else if (key === 'employees') openEmployee(node)
  else if (key === 'history') openHistory(node)
  else if (key === 'delete') delTarget.value = node
}

// ──── Excel 导入导出 / 部门员工 ────

const exportBusy = ref(false)
const importOpen = ref(false)
const employeeOpen = ref(false)
const employeeTarget = ref<OrgDeptNode | null>(null)

function openEmployee(node: OrgDeptNode): void {
  employeeTarget.value = node
  employeeOpen.value = true
}

async function exportDepts(): Promise<void> {
  if (exportBusy.value) return
  exportBusy.value = true
  await submitWithToast(exportOrgDepartments, '部门列表已导出')
  exportBusy.value = false
}

/** 直属岗位面板把手 (刀3 动作上提): 页头「新增岗位」经 defineExpose 回落面板弹窗 */
interface PanelHandle { openCreate: () => void }
const deptPositionPanel = ref<PanelHandle | null>(null)

/** 页头「更多」菜单: 导出/导入部门 (原树头两钮, 文案/disabled/处理链原样) */
const moreItems = computed(() => [
  { key: 'export', label: exportBusy.value ? '导出中…' : '导出部门', disabled: exportBusy.value },
  { key: 'import', label: '导入部门' },
])
function onMoreAction(key: string): void {
  if (key === 'export') void exportDepts()
  else if (key === 'import') importOpen.value = true
}

// ──── 停用 / 回收站 / 还原 ────

const closeOpen = ref(false)
const closeTarget = ref<OrgDeptNode | null>(null)

function openClose(node: OrgDeptNode): void {
  closeTarget.value = node
  closeOpen.value = true
}

const closedOpen = ref(false)
/** 停用/还原后 +1: 回收站开着时据此重拉列表 */
const closedTick = ref(0)
const restoreOpen = ref(false)
const restoreTarget = ref<ClosedDeptRow | null>(null)

function openRestore(row: ClosedDeptRow): void {
  restoreTarget.value = row
  restoreOpen.value = true
}

function onClosed(): void {
  closedTick.value++
  historyTick.value++
}

function onRestored(): void {
  closedTick.value++
  historyTick.value++
}

// ──── 合并 ────

const mergeOpen = ref(false)
const mergeSource = ref<OrgDeptNode | null>(null)

function openMerge(node: OrgDeptNode): void {
  mergeSource.value = node
  mergeOpen.value = true
}

function onMerged(): void {
  historyTick.value++
}

// ──── 变更记录 ────

const historyOpen = ref(false)
const historyTarget = ref<OrgDeptNode | null>(null)
/** 写动作计数: 保存/删除/停用/还原/合并后 +1, 抽屉开着时据此重拉 */
const historyTick = ref(0)

function openHistory(node: OrgDeptNode): void {
  historyTarget.value = node
  historyOpen.value = true
}

// ──── 删除确认 ────

const delTarget = ref<OrgDeptNode | null>(null)
const delBusy = ref(false)

async function confirmDelete(): Promise<void> {
  const node = delTarget.value
  if (!node || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => removeDepartment(node.id), '部门已删除')) {
    delTarget.value = null
    historyTick.value++
  }
  delBusy.value = false
}

// ──── 展示派生 ────

/** 右栏概览卡 = KvGrid V2 分节: 只吃树行已回传字段, 树接口未传的扩展列 (编制/在职等) 不编造 */
const deptSections = computed<KvSectionData[]>(() => {
  const node = selected.value
  if (!node) return []
  const parent = node.parentId ? findDept(node.parentId) : null
  return [
    {
      title: '基本信息',
      items: [
        { k: '部门编码', v: node.serialNo || '—' },
        { k: '组织类型', v: node.categoryName || '未设类型' },
        { k: '部门状态', v: node.statusText || '—' },
        { k: '成立日期', v: node.openDate || '—' },
        { k: '简称', v: node.shortName || '—' },
        { k: '排序', v: String(node.sort) },
      ],
    },
    {
      title: '归属与职责',
      items: [
        { k: '上级部门', v: parent?.name ?? '—' },
        { k: '负责人', v: node.leaderName || '—' },
        { k: '分管领导', v: node.branchLeaderName || '—' },
        { k: '直属子部门', v: String(node.childCount) },
      ],
    },
  ]
})

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    { id: 'org-add-root', label: '新增一级部门', primary: !selected.value, onClick: () => openCreate('') },
  ]
  if (selected.value) {
    items.push({ id: 'org-add-pos', label: '新增岗位', primary: true, onClick: () => deptPositionPanel.value?.openCreate() })
  }
  items.push(
    { id: 'org-closed', label: '回收站', icon: Archive, secondary: true, onClick: () => { closedOpen.value = true } },
    { id: 'org-export', label: exportBusy.value ? '导出中…' : '导出部门', disabled: exportBusy.value, secondary: true, onClick: () => { void exportDepts() } },
    { id: 'org-import', label: '导入部门', secondary: true, onClick: () => { importOpen.value = true } },
  )
  return items
}))
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (刀3: TabCenter 对 org 退役): 标题 + 中心签 + 页级动作
         (标题右合计 >4 收「更多」: 导出/导入收菜单, 新增类与回收站常显) -->
    <PageHeader
      v-if="!hasTopbarActions"
      title="组织架构"
    >
      <button
        class="btn"
        type="button"
        @click="openCreate('')"
      >
        新增一级部门
      </button>
      <button
        v-if="selected"
        class="btn primary"
        type="button"
        @click="deptPositionPanel?.openCreate()"
      >
        新增岗位
      </button>
      <button
        class="btn"
        type="button"
        @click="closedOpen = true"
      >
        <Archive class="h-4 w-4" />回收站
      </button>
      <ActionMenu
        :items="moreItems"
        @select="onMoreAction"
      >
        <template #trigger="{ toggle: toggleMore }">
          <button
            type="button"
            class="btn"
            @click="toggleMore"
          >
            更多
          </button>
        </template>
      </ActionMenu>
    </PageHeader>

    <DataLoadBanner
      tag="org"
      :retry="ensureOrgBoot"
    />

    <div class="grid grid-cols-1 gap-4 lg:grid-cols-[minmax(380px,480px)_1fr]">
      <!-- 左: 部门树 (操作树: 行内搜索/增删/合并/回收站, 不收编 DeptTree——本片只归位版式) -->
      <section class="card card-pad">
        <div class="mb-2 flex flex-wrap items-center gap-1.5 px-1 text-[13px] font-bold text-ink">
          <Network class="h-4 w-4 text-accent" />部门树
        </div>
        <OaSearch
          v-model="searchText"
          class="mb-2 px-1"
          :size="36"
          placeholder="搜索部门全路径，点结果定位"
        />
        <template v-if="searchText.trim()">
          <p
            v-if="searchError"
            class="rounded-[10px] border border-down/30 bg-down-soft px-3 py-2 text-[12px] text-down"
            role="alert"
          >
            搜索失败：{{ searchError }}
          </p>
          <p
            v-else-if="searching && !searchRows.length"
            class="px-2 py-6 text-center text-[12.5px] text-ink-3"
          >
            搜索中…
          </p>
          <p
            v-else-if="!searchRows.length"
            class="px-2 py-6 text-center text-[12.5px] text-ink-3"
          >
            没有匹配的启用部门
          </p>
          <ul
            v-else
            class="space-y-0.5"
          >
            <li
              v-for="row in searchRows"
              :key="row.id"
            >
              <button
                class="w-full rounded-[8px] px-2 py-1.5 text-left hover:bg-accent-soft"
                type="button"
                @click="locate(row)"
              >
                <div class="truncate text-[12.5px] font-semibold text-ink">
                  {{ row.name }}
                </div>
                <div class="truncate text-[11.5px] text-ink-3">
                  {{ row.fullName }} · {{ row.categoryName || '未设类型' }}
                </div>
              </button>
            </li>
          </ul>
        </template>
        <template v-else>
          <p
            v-if="!ORG_DEPT_TREE.length"
            class="px-2 py-6 text-center text-[12.5px] text-ink-3"
          >
            还没有任何部门
          </p>
          <ul class="space-y-0.5">
            <li
              v-for="row in treeRows"
              :key="row.node.id"
            >
              <div
                class="group cursor-pointer rounded-[8px] px-1.5 py-1.5 hover:bg-accent-soft"
                :class="row.node.id === selectedId && 'bg-accent-soft'"
                :style="{ paddingLeft: `${6 + row.depth * 16}px` }"
                @click="selectedId = row.node.id"
              >
                <div class="flex items-center gap-1 text-[13px]">
                  <button
                    class="grid h-5 w-5 shrink-0 place-items-center rounded-[6px] hover:bg-panel-2"
                    type="button"
                    :aria-label="collapsed[row.node.id] ? '展开' : '收起'"
                    @click.stop="toggle(row.node)"
                  >
                    <ChevronDown
                      v-if="row.node.children.length && !collapsed[row.node.id]"
                      class="h-3.5 w-3.5 text-ink-3"
                    />
                    <ChevronRight
                      v-else-if="row.node.children.length"
                      class="h-3.5 w-3.5 text-ink-3"
                    />
                  </button>
                  <span
                    class="min-w-0 truncate"
                    :class="row.node.id === selectedId && 'font-semibold text-accent-2'"
                  >{{ row.node.name }}</span>
                  <span
                    v-if="row.node.isVirtual"
                    class="badge warn shrink-0"
                  >虚拟</span>
                  <div
                    class="ml-auto flex shrink-0 items-center gap-2 pl-1"
                    :class="row.node.id === selectedId ? '' : 'opacity-0 group-hover:opacity-100 focus-within:opacity-100'"
                  >
                    <button
                      class="text-[11.5px] text-accent hover:underline"
                      type="button"
                      @click.stop="openCreate(row.node.id)"
                    >
                      新增部门
                    </button>
                    <button
                      class="text-[11.5px] text-accent hover:underline"
                      type="button"
                      @click.stop="openPositionCreate(row.node.id)"
                    >
                      新增岗位
                    </button>
                    <ActionMenu
                      :items="deptMenuItems"
                      @select="onDeptAction(row.node, $event)"
                    />
                  </div>
                </div>
                <div
                  class="mt-0.5 flex flex-wrap items-center gap-x-2 gap-y-0.5 pl-[22px] text-[11.5px] text-ink-3"
                >
                  <span>{{ row.node.categoryName || '未设类型' }}</span>
                  <span>子部门 {{ row.node.childCount }}</span>
                </div>
              </div>
            </li>
          </ul>
        </template>
      </section>

      <!-- 右: 树签右栏 = 概览卡(KvGrid) + 直属岗位列表卡; 选中树节点 = 切换本栏内容 -->
      <div class="flex min-h-0 min-w-0 flex-col gap-4">
        <section
          v-if="!selected"
          class="card card-pad"
        >
          <p class="py-10 text-center text-[13px] text-ink-3">
            尚未选择部门
          </p>
        </section>
        <template v-else>
          <section class="card card-pad">
            <div class="flex flex-wrap items-center gap-2">
              <span class="text-[17px] font-semibold text-ink">{{ selected.name }}</span>
              <span
                v-if="selected.isVirtual"
                class="badge warn"
              >虚拟组织</span>
              <span class="badge info">{{ selected.categoryName || '未设类型' }}</span>
            </div>
            <div class="mt-1 text-[12px] text-ink-3">
              {{ deptPathText(selected.id) }}
            </div>
            <div class="mt-3">
              <KvGrid :sections="deptSections" />
            </div>
          </section>
          <!-- 直属岗位列表 (面板自绘 ListPane 卡: 标题行 + 筛选/表格同卡, 原外包卡退役) -->
          <OrgDeptPositionPanel
            ref="deptPositionPanel"
            :department-id="selected.id"
          />
        </template>
      </div>
    </div>

    <OrgDeptModal
      v-model:open="modalOpen"
      :edit-id="editId"
      :parent-id="newParentId"
      @saved="onSaved"
    />

    <OrgPositionModal
      v-model:open="positionOpen"
      :preset-department-id="positionDepartmentId"
    />

    <OrgDeptCloseModal
      v-model:open="closeOpen"
      :department="closeTarget"
      @closed="onClosed"
    />

    <OrgDeptHistoryDrawer
      v-model:open="historyOpen"
      :department-id="historyTarget?.id"
      :department-name="historyTarget?.name"
      :refresh-tick="historyTick"
    />

    <OrgDeptMergeModal
      v-model:open="mergeOpen"
      :source="mergeSource"
      @merged="onMerged"
    />

    <OrgClosedDrawer
      v-model:open="closedOpen"
      :refresh-tick="closedTick"
      @restore="openRestore"
    />

    <OrgDeptOpenModal
      v-model:open="restoreOpen"
      :row="restoreTarget"
      @restored="onRestored"
    />

    <OrgDeptEmployeeDrawer
      v-model:open="employeeOpen"
      :department="employeeTarget"
    />

    <OrgExcelImportModal
      v-model:open="importOpen"
      kind="department"
      @imported="ensureOrgBoot"
    />

    <ConfirmBox
      v-if="delTarget"
      title="删除部门"
      :consequence="`将删除「${delTarget.name}」（编码 ${delTarget.serialNo || '—'}）。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDelete"
    />
  </div>
</template>
