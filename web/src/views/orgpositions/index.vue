<script setup lang="ts">
// 职位 /org/positions — org 域管理页 (契约照 server com.jc.oa.hros.org 实装)
// 页签四栏: 「职位类别」吃 GET /api/org/job-categories 树 (节点带直属岗位数),
// 「职位」= 岗位页签 (OrgPositionPanel: 全字段增改/停启用/合并/汇报关系/职级范围/变更记录),
// 「职务」= 扁平职务字典 (OrgJobPositionPanel: 新增/合并/批量删除/排序),
// 「职级」吃 GET /api/org/job-levels 全量。数据换水与 /org 页共用 ensureOrgBoot (data/org.ts 单源状态)。
// 写动作全走 coding-write-modal 钦定壳 + submitWithToast; 删除守卫 (类别有子/有岗位 ORG-1012/1013、
// 职级被岗位引用 ORG-1067、组合重复 ORG-1042 等) 的拒因由 data 层折成 Error(后端原句) toast 上屏,
// 被拒时 ConfirmBox 原地留住。按钮不做前端权限显隐 (红线 G 划界, 照 org/personnel 页口径)。
import { computed, reactive, ref, shallowRef } from 'vue'
import { ChevronDown, ChevronRight, Download, Plus, Upload } from 'lucide-vue-next'
import ActionMenu from '@/components/ActionMenu.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import type { RailSubTab } from '@/layouts/railLayout'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import OrgJobCategoryModal from '@/components/OrgJobCategoryModal.vue'
import OrgPositionPanel from '@/components/OrgPositionPanel.vue'
import OrgJobPositionPanel from '@/components/OrgJobPositionPanel.vue'
import OrgJobLevelModal from '@/components/OrgJobLevelModal.vue'
import OrgJobChannelModal from '@/components/OrgJobChannelModal.vue'
import OrgJobGroupModal from '@/components/OrgJobGroupModal.vue'
import OrgJobLevelBulkModal from '@/components/OrgJobLevelBulkModal.vue'
import OrgExcelImportModal from '@/components/OrgExcelImportModal.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTreeCollapse } from '@/composables/useTreeCollapse'
import {
  ORG_JOB_CHANNELS, ORG_JOB_GROUPS, ORG_JOB_LEVELS, ORG_JOB_LEVEL_TREE,
  applyJobLevelTemplate, categoryVisibleRows, ensureOrgBoot, exportOrgPositions,
  refreshOrg, removeJobCategory, removeJobChannel, removeJobGroup, removeJobLevel,
  type OrgJobCategoryNode, type OrgJobChannelTreeRow,
  type OrgJobGroupRow, type OrgJobLevelLeaf, type OrgJobLevelRow,
} from '@/data/org'
import { submitWithToast, toast } from '@/stores/toast'

const TABS = [
  { key: 'category', label: '职位类别' },
  { key: 'position', label: '职位' },
  { key: 'jobPosition', label: '职务' },
  { key: 'level', label: '职级' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = ref<TabKey>('position')

/** 页签内「新增」入口的对外把手 (页头按钮复用各页签自己的弹窗) */
interface PanelHandle { openCreate: () => void }
const positionPanel = ref<PanelHandle | null>(null)
const jobPositionPanel = ref<PanelHandle | null>(null)

/** 岗位 Excel 导入导出 (仅职位页签露出) */
const exportBusy = ref(false)
const importOpen = ref(false)

async function exportPositions(): Promise<void> {
  if (exportBusy.value) return
  exportBusy.value = true
  await submitWithToast(exportOrgPositions, '岗位列表已导出')
  exportBusy.value = false
}

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): refreshOrg 作废 boot 备忘真发 GET,
// 四页签全部吃 org 域六键 (单源状态), 露面见最新; 原首屏兜底挪进 activated (首启不双请求)
useKeepAliveRefresh(() => void refreshOrg())

// ──── 页签 1: 职位类别 (树扁平表, 缺省全展开) ────

/** 折叠登记: 键存在 = 该节点收起 (照 /org 部门树口径) */
const { collapsed, toggle: toggleCategoryId } = useTreeCollapse()
const categoryRows = computed(() => categoryVisibleRows(collapsed))

// 列表走 OaTable 统一壳 (列表控件统一刀2): 名称列走 cell-catName 槽保树缩进与折叠钮, 前端切片区内滚
interface CategoryFlatRow { node: OrgJobCategoryNode; depth: number }
function categoryKeyOf(r: CategoryFlatRow): string {
  return r.node.id
}

const categoryCols: OaCol<CategoryFlatRow>[] = [
  { key: 'catName', title: '类别名称', filterType: 'text', text: (r) => r.node.name },
  { key: 'code', title: '编码', filterType: 'text', text: (r) => r.node.code || '—' },
  { key: 'description', title: '描述', filterType: 'text', text: (r) => r.node.description || '—', tdClass: 'max-w-[280px] truncate' },
  { key: 'positionCount', title: '直属岗位数', num: true, filterType: 'num', filterValue: (r) => r.node.positionCount },
  { key: 'sort', title: '排序', num: true, filterType: 'num', filterValue: (r) => r.node.sort },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'addSub', t: '新增子类别', icon: 'plus' },
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]
const categoryPage = shallowRef(1)
const categoryHf = useTableHeaderFilter(() => categoryRows.value, () => categoryCols)
const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => {
  if (tab.value !== 'category') return null
  return {
    cols: categoryCols,
    colFilters: categoryHf.colFilters.value,
    conflictCols: categoryHf.conflictCols.value,
    facetLoader: categoryHf.facetLoader,
    priorityCols: ['catName', 'code', 'positionCount', 'sort'],
    onUpdateColFilters: (next) => { categoryHf.colFilters.value = next },
    onClearAll: categoryHf.clearColFilters,
  }
}))
const categorySize = shallowRef(20)

function onCategoryAct(r: CategoryFlatRow, key: string): void {
  if (key === 'addSub') openCategoryCreate(r.node.id)
  else if (key === 'edit') openCategoryEdit(r.node)
  else if (key === 'del') delCategory.value = r.node
}

const toggleCategory = (node: OrgJobCategoryNode): void => {
  if (!node.children.length) return
  toggleCategoryId(node.id)
}

const categoryModalOpen = ref(false)
const categoryEdit = ref<OrgJobCategoryNode | null>(null)
const categoryNewParent = ref('')
function openCategoryCreate(parentId: string): void {
  categoryEdit.value = null
  categoryNewParent.value = parentId
  categoryModalOpen.value = true
}
function openCategoryEdit(node: OrgJobCategoryNode): void {
  categoryEdit.value = node
  categoryModalOpen.value = true
}

const delCategory = ref<OrgJobCategoryNode | null>(null)
const delCategoryBusy = ref(false)
async function confirmDeleteCategory(): Promise<void> {
  const node = delCategory.value
  if (!node || delCategoryBusy.value) return
  delCategoryBusy.value = true
  // 有子类别 (ORG-1012) / 有岗位引用 (ORG-1013) 被拒: submitWithToast 回 false, 确认框原地留读拒因
  if (await submitWithToast(() => removeJobCategory(node.id), '岗位类别已删除')) {
    delCategory.value = null
  }
  delCategoryBusy.value = false
}

// ──── 页签 2/3: 岗位 / 职务 (各由子面板承载列表与全部写动作) ────

// ──── 页签 4: 职级三层 (通道 → 分组 → 职级) ────

const levelModalOpen = ref(false)
const levelEdit = ref<OrgJobLevelRow | null>(null)
const levelPresetChannel = ref('')
const levelPresetGroup = ref('')
function openLevelCreate(channelId = '', groupId = ''): void {
  levelEdit.value = null
  levelPresetChannel.value = channelId
  levelPresetGroup.value = groupId
  levelModalOpen.value = true
}
function openLevelEdit(leaf: OrgJobLevelLeaf, channelId: string): void {
  const full = ORG_JOB_LEVELS.find((r) => r.id === leaf.id)
  levelEdit.value = full ?? {
    id: leaf.id, name: leaf.name, code: '', series: '', seriesName: '',
    levelNo: leaf.grade, sort: leaf.sort, grade: leaf.grade,
    channelId, channelName: '', groupId: leaf.groupId, groupName: leaf.groupName,
  }
  levelModalOpen.value = true
}

const channelOpen = ref(false)
const groupOpen = ref(false)
const groupPresetChannel = ref('')
function openGroupCreate(channelId = ''): void {
  groupPresetChannel.value = channelId
  groupOpen.value = true
}
const bulkOpen = ref(false)
const templateConfirm = ref(false)
const templateBusy = ref(false)

/** 职级签「更多」菜单 (标题右合计 >4 收 ⋯): 新增分组/批量建级 */
const levelMoreItems = computed(() => [
  { key: 'group', label: '新增分组', disabled: !ORG_JOB_CHANNELS.length },
  { key: 'bulk', label: '批量建级', disabled: !ORG_JOB_CHANNELS.length },
])
function onLevelMore(key: string): void {
  if (key === 'group') openGroupCreate()
  else if (key === 'bulk') bulkOpen.value = true
}

/** 通道行下的分组 (删分组按钮只出现在自己通道下) */
function groupsOf(channelId: string): OrgJobGroupRow[] {
  return ORG_JOB_GROUPS.filter((g) => g.supChannelId === channelId)
}

const delChannel = ref<OrgJobChannelTreeRow | null>(null)
const delChannelBusy = ref(false)
async function confirmDeleteChannel(): Promise<void> {
  const row = delChannel.value
  if (!row || delChannelBusy.value) return
  delChannelBusy.value = true
  // 通道下还有分组或职级被拒 ORG-1059: 原句上屏, 确认框原地留
  if (await submitWithToast(() => removeJobChannel(row.channelId), '职级通道已删除')) {
    delChannel.value = null
  }
  delChannelBusy.value = false
}

const delGroup = ref<OrgJobGroupRow | null>(null)
const delGroupBusy = ref(false)
async function confirmDeleteGroup(): Promise<void> {
  const row = delGroup.value
  if (!row || delGroupBusy.value) return
  delGroupBusy.value = true
  // 分组下还有职级被拒 ORG-1062: 原句上屏
  if (await submitWithToast(() => removeJobGroup(row.id), '职级分组已删除')) {
    delGroup.value = null
  }
  delGroupBusy.value = false
}

async function applyTemplate(): Promise<void> {
  if (templateBusy.value) return
  templateBusy.value = true
  let created = 0
  const ok = await submitWithToast(async () => {
    created = await applyJobLevelTemplate('default_solo_template')
  }, '')
  if (ok) {
    toast(created ? `模板已套用，新建 ${created} 个职级` : '模板职级已存在，未新建')
  }
  templateBusy.value = false
  templateConfirm.value = false
}

const delLevel = ref<OrgJobLevelLeaf | null>(null)
const delLevelBusy = ref(false)
async function confirmDeleteLevel(): Promise<void> {
  const row = delLevel.value
  if (!row || delLevelBusy.value) return
  delLevelBusy.value = true
  // 岗位引用 ORG-1067: 原句上屏, 确认框原地留
  if (await submitWithToast(() => removeJobLevel(row.id), '职级已删除')) {
    delLevel.value = null
  }
  delLevelBusy.value = false
}

// ──── 职级列表 (OaTable 统一壳, 列表控件统一刀2): 每通道一张小表, 分页状态按通道 id 各自一份 ────

function levelCodeOf(leaf: OrgJobLevelLeaf): string {
  return ORG_JOB_LEVELS.find((r) => r.id === leaf.id)?.code || '—'
}

function leafIdOf(leaf: OrgJobLevelLeaf): string {
  return leaf.id
}

const levelCols: OaCol<OrgJobLevelLeaf>[] = [
  { key: 'name', title: '职级名称', strong: true, filterType: 'text' },
  { key: 'grade', title: '职等', num: true, filterType: 'num', text: (r) => (r.grade ? String(r.grade) : '—'), filterValue: (r) => (r.grade || null) },
  { key: 'groupName', title: '分组', filterType: 'enum', text: (r) => r.groupName || '未分组' },
  { key: 'code', title: '编码', filterType: 'text', text: levelCodeOf },
  { key: 'sort', title: '排序', num: true, filterType: 'num' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const levelPageStore = reactive<Record<string, { page: number; size: number }>>({})
function levelStateOf(channelId: string): { page: number; size: number } {
  const hit = levelPageStore[channelId]
  if (hit) return hit
  const fresh = { page: 1, size: 20 }
  levelPageStore[channelId] = fresh
  return fresh
}
function levelPageOf(channelId: string): number {
  return levelStateOf(channelId).page
}
function setLevelPage(channelId: string, v: number): void {
  levelStateOf(channelId).page = v
}
function levelSizeOf(channelId: string): number {
  return levelStateOf(channelId).size
}
function setLevelSize(channelId: string, v: number): void {
  levelStateOf(channelId).size = v
}

function onLevelAct(channelId: string, leaf: OrgJobLevelLeaf, key: string): void {
  if (key === 'edit') openLevelEdit(leaf, channelId)
  else if (key === 'del') delLevel.value = leaf
}

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  if (tab.value === 'category') {
    return [{ id: 'orgpos-add-cat', label: '新增根类别', icon: Plus, primary: true, onClick: () => openCategoryCreate('') }]
  }
  if (tab.value === 'position') {
    return [
      { id: 'orgpos-export', label: exportBusy.value ? '导出中…' : '导出岗位', icon: Download, disabled: exportBusy.value, onClick: () => { void exportPositions() } },
      { id: 'orgpos-import', label: '导入岗位', icon: Upload, onClick: () => { importOpen.value = true } },
      { id: 'orgpos-add-pos', label: '新增岗位', icon: Plus, primary: true, onClick: () => positionPanel.value?.openCreate() },
    ]
  }
  if (tab.value === 'jobPosition') {
    return [{ id: 'orgpos-add-job', label: '新增职务', icon: Plus, primary: true, onClick: () => jobPositionPanel.value?.openCreate() }]
  }
  return [
    { id: 'orgpos-add-ch', label: '新增通道', icon: Plus, onClick: () => { channelOpen.value = true } },
    { id: 'orgpos-tpl', label: '套用管理模板', disabled: templateBusy.value, onClick: () => { templateConfirm.value = true } },
    { id: 'orgpos-add-lvl', label: '新增职级', icon: Plus, primary: true, onClick: () => openLevelCreate() },
    { id: 'orgpos-add-grp', label: '新增分组', disabled: !ORG_JOB_CHANNELS.length, secondary: true, onClick: () => openGroupCreate() },
    { id: 'orgpos-bulk-lvl', label: '批量建级', disabled: !ORG_JOB_CHANNELS.length, secondary: true, onClick: () => { bulkOpen.value = true } },
  ]
}))
const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => TABS.map((t) => ({
  name: `orgpositions:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (刀3: TabCenter 对 org 退役): 标题 + 中心签 + 三签动作 (按签显隐;
         职级签 5 钮收「更多」; 位置签导出/导入/新增岗位由面板上提) -->
    <PageHeader
      v-if="!hasTopbarActions"
      title="组织架构"
    >
      <template #tab-actions>
        <button
          v-if="tab === 'category'"
          class="btn primary"
          @click="openCategoryCreate('')"
        >
          <Plus class="h-4 w-4" />新增根类别
        </button>
        <template v-else-if="tab === 'position'">
          <button
            class="btn"
            :disabled="exportBusy"
            @click="exportPositions"
          >
            <Download class="h-4 w-4" />{{ exportBusy ? '导出中…' : '导出岗位' }}
          </button>
          <button
            class="btn"
            @click="importOpen = true"
          >
            <Upload class="h-4 w-4" />导入岗位
          </button>
          <button
            class="btn primary"
            @click="positionPanel?.openCreate()"
          >
            <Plus class="h-4 w-4" />新增岗位
          </button>
        </template>
        <button
          v-else-if="tab === 'jobPosition'"
          class="btn primary"
          @click="jobPositionPanel?.openCreate()"
        >
          <Plus class="h-4 w-4" />新增职务
        </button>
        <template v-else-if="tab === 'level'">
          <button
            class="btn"
            @click="channelOpen = true"
          >
            <Plus class="h-4 w-4" />新增通道
          </button>
          <button
            class="btn"
            :disabled="templateBusy"
            @click="templateConfirm = true"
          >
            套用管理模板
          </button>
          <button
            class="btn primary"
            @click="openLevelCreate()"
          >
            <Plus class="h-4 w-4" />新增职级
          </button>
          <ActionMenu
            :items="levelMoreItems"
            @select="onLevelMore"
          >
            <template #trigger="{ toggle }">
              <button
                type="button"
                class="btn"
                @click="toggle"
              >
                更多
              </button>
            </template>
          </ActionMenu>
        </template>
      </template>
    </PageHeader>

    <DataLoadBanner
      tag="org"
      :retry="ensureOrgBoot"
    />

    <!-- 页签 + 面板槽 (分段签视觉单源 Tabs.vue); bounded 让视口帽收缩链穿透到各列表 -->
    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <!-- ============ 页签 1: 职位类别 ============ -->
      <template v-if="tab === 'category'">
        <!-- 列表签 (ListPane 无筛选一卡, 不硬造筛选): 树缩进/折叠走 cell 槽; 操作树收编另立项 -->
        <ListPane
          v-model:page="categoryPage"
          v-model:page-size="categorySize"
          v-model:col-filters="categoryHf.colFilters.value"
          v-model:sort="categoryHf.sort.value"
          header-filter
          :hide-top-bar="hasFilterRail"
          :cols="categoryCols"
          :rows="categoryHf.filteredRows.value"
          :facet-loader="categoryHf.facetLoader"
          :conflict-cols="categoryHf.conflictCols.value"
          :filter-epoch="categoryHf.filterEpoch.value"
          :row-key="categoryKeyOf"
          empty-text="还没有岗位类别"
          @reset="categoryHf.clearColFilters"
          @act="onCategoryAct"
        >
          <template #cell-catName="{ row }">
            <div
              class="flex items-center gap-1 font-semibold text-ink"
              :style="{ paddingLeft: `${row.depth * 16}px` }"
            >
              <button
                v-if="row.node.children.length"
                class="grid h-5 w-5 shrink-0 place-items-center rounded-[6px] hover:bg-panel-2"
                type="button"
                :aria-label="collapsed[row.node.id] ? '展开' : '收起'"
                @click="toggleCategory(row.node)"
              >
                <ChevronDown
                  v-if="!collapsed[row.node.id]"
                  class="h-3.5 w-3.5 text-ink-3"
                />
                <ChevronRight
                  v-else
                  class="h-3.5 w-3.5 text-ink-3"
                />
              </button>
              <span
                v-else
                class="w-5 shrink-0"
                aria-hidden="true"
              />
              <span class="min-w-0 truncate">{{ row.node.name }}</span>
            </div>
          </template>
        </ListPane>
      </template>

      <!-- ============ 页签 2: 职位 ============ -->
      <template v-else-if="tab === 'position'">
        <OrgPositionPanel
          ref="positionPanel"
        />
      </template>

      <!-- ============ 页签 3: 职务 ============ -->
      <template v-else-if="tab === 'jobPosition'">
        <OrgJobPositionPanel
          ref="jobPositionPanel"
          :hide-create="hasTopbarActions"
        />
      </template>

      <!-- ============ 页签 4: 职级 (通道 → 分组 → 职级) ============ -->
      <template v-else-if="tab === 'level'">
        <section
          v-if="!ORG_JOB_LEVEL_TREE.length"
          class="card card-pad"
        >
          <p class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3">
            还没有职级体系：先「新增通道」，再在通道下「新增分组 / 批量建级」；也可以直接「套用管理模板」生成一套 6 级样板。
          </p>
        </section>
        <section
          v-for="ch in ORG_JOB_LEVEL_TREE"
          :key="ch.channelId"
          class="card card-pad flex min-h-0 flex-col"
        >
          <div class="flex flex-wrap items-start justify-between gap-2">
            <div>
              <div class="text-[13.5px] font-bold text-ink">
                {{ ch.channelName }}
              </div>
              <div class="mt-0.5 text-[11.5px] text-ink-3">
                通道 · {{ ch.levels.length }} 个职级 · {{ ch.isGroup ? '已开分组' : '未开分组' }}
              </div>
            </div>
            <div class="flex flex-wrap gap-1.5">
              <button
                class="btn xs"
                @click="openGroupCreate(ch.channelId)"
              >
                新增分组
              </button>
              <button
                class="btn xs"
                @click="openLevelCreate(ch.channelId)"
              >
                新增职级
              </button>
              <button
                class="btn xs danger"
                @click="delChannel = ch"
              >
                删除通道
              </button>
            </div>
          </div>
          <div
            v-if="groupsOf(ch.channelId).length"
            class="mt-2.5 flex flex-wrap items-center gap-1.5"
          >
            <span class="text-[11.5px] text-ink-3">分组：</span>
            <span
              v-for="g in groupsOf(ch.channelId)"
              :key="g.id"
              class="badge inline-flex items-center gap-1"
            >
              {{ g.name }}
              <button
                class="text-ink-3 hover:text-down"
                type="button"
                :aria-label="`删除分组 ${g.name}`"
                @click="delGroup = g"
              >
                ×
              </button>
            </span>
          </div>
          <OaTable
            v-if="ch.levels.length"
            class="mt-2"
            header-filter
            :page="levelPageOf(ch.channelId)"
            :page-size="levelSizeOf(ch.channelId)"
            :cols="levelCols"
            :rows="ch.levels"
            :row-key="leafIdOf"
            empty-text="该通道下还没有职级"
            @update:page="setLevelPage(ch.channelId, $event)"
            @update:page-size="setLevelSize(ch.channelId, $event)"
            @act="(leaf: OrgJobLevelLeaf, key: string) => onLevelAct(ch.channelId, leaf, key)"
          />
          <p
            v-else
            class="mt-2 rounded-[10px] border border-dashed border-line px-4 py-5 text-center text-[12px] text-ink-3"
          >
            该通道下还没有职级
          </p>
        </section>
      </template>
    </OptionalPageTabs>

    <!-- 弹窗 / 确认 -->
    <OrgJobCategoryModal
      v-model:open="categoryModalOpen"
      :edit-row="categoryEdit"
      :parent-id="categoryNewParent"
    />
    <OrgJobLevelModal
      v-model:open="levelModalOpen"
      :edit-row="levelEdit"
      :preset-channel-id="levelPresetChannel"
      :preset-group-id="levelPresetGroup"
    />
    <OrgJobChannelModal v-model:open="channelOpen" />
    <OrgJobGroupModal
      v-model:open="groupOpen"
      :preset-channel-id="groupPresetChannel"
    />
    <OrgJobLevelBulkModal v-model:open="bulkOpen" />
    <OrgExcelImportModal
      v-model:open="importOpen"
      kind="position"
      @imported="ensureOrgBoot"
    />

    <ConfirmBox
      v-if="delCategory"
      title="删除岗位类别"
      :consequence="`将删除类别「${delCategory.name}」（编码 ${delCategory.code || '—'}）。`"
      ok-text="确认删除"
      :busy="delCategoryBusy"
      @close="delCategory = null"
      @ok="confirmDeleteCategory"
    />
    <ConfirmBox
      v-if="delLevel"
      title="删除职级"
      :consequence="`将删除职级「${delLevel.name}」（职等 ${delLevel.grade || '—'}）。`"
      ok-text="确认删除"
      :busy="delLevelBusy"
      @close="delLevel = null"
      @ok="confirmDeleteLevel"
    />
    <ConfirmBox
      v-if="delChannel"
      title="删除职级通道"
      :consequence="`将删除通道「${delChannel.channelName}」。`"
      ok-text="确认删除"
      :busy="delChannelBusy"
      @close="delChannel = null"
      @ok="confirmDeleteChannel"
    />
    <ConfirmBox
      v-if="delGroup"
      title="删除职级分组"
      :consequence="`将删除分组「${delGroup.name}」（所属通道 ${delGroup.supChannelName}）。`"
      ok-text="确认删除"
      :busy="delGroupBusy"
      @close="delGroup = null"
      @ok="confirmDeleteGroup"
    />
    <ConfirmBox
      v-if="templateConfirm"
      title="套用职级模板"
      consequence="将创建或复用「管理通道」，并按职等补齐「助理/专员/主管/经理/总监/总经理」6 个职级。"
      ok-text="套用模板"
      :busy="templateBusy"
      @close="templateConfirm = false"
      @ok="applyTemplate"
    />
  </div>
</template>
