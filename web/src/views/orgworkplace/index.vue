<script setup lang="ts">
// 工作地点页 /org/workplace — 组织侧两层台账: 工作区域树 (≤3 级) + 工作地点列表。
// 契约照 server com.jc.oa.hros.org: GET /api/org/work-areas | /work-area/history |
//   /work-places | /work-districts; 写 POST /work-area/{create,update,bulk-delete} 与
//   /work-place/{create,update,delete}。区划字典是沙箱自建 GB/T 2260 子集 (原站 id 不可观测)。
import { computed, reactive, ref } from 'vue'
import { ChevronDown, ChevronRight, Plus, Save, X } from 'lucide-vue-next'
import KvGrid from '@/components/KvGrid.vue'
import type { KvSectionData } from '@/components/KvGrid.vue'
import Drawer from '@/components/Drawer.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OaSelect from '@/components/OaSelect.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import WorkplaceListPane from './WorkplaceListPane.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import {
  ORG_WORK_AREAS, ORG_WORK_AREA_HISTORY, ORG_WORK_DISTRICTS, ORG_WORK_PLACES,
  createWorkArea, createWorkPlace, loadWorkAreaHistory, loadWorkAreaTree, loadWorkDistricts,
  loadWorkPlaces, removeWorkAreas, removeWorkPlace, renameWorkArea, updateWorkPlace,
  type OrgWorkAreaNode, type OrgWorkPlaceForm, type OrgWorkPlaceRow,
} from '@/data/org'
import { submitWithToast } from '@/stores/toast'
import { timeText } from '@/utils/format'

const loading = ref(false)
const loadError = ref('')

async function loadAll(): Promise<void> {
  loading.value = true
  loadError.value = ''
  try {
    await Promise.all([loadWorkAreaTree(), loadWorkPlaces(), loadWorkDistricts()])
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : '读取工作地点数据失败'
  }
  loading.value = false
}
// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): 区域树/地点/区划三键每次露面现拉
// (原 onMounted 挪 activated, KeepAlive 下首挂双触发不双请求)
useKeepAliveRefresh(() => void loadAll())

// ──── 工作区域树 (扁平表渲染 + 折叠) ────

const collapsed = reactive<Record<string, true>>({})
interface AreaRow { node: OrgWorkAreaNode; depth: number }
const areaRows = computed<AreaRow[]>(() => {
  const out: AreaRow[] = []
  const walk = (nodes: OrgWorkAreaNode[], depth: number): void => {
    for (const node of nodes) {
      out.push({ node, depth })
      if (!collapsed[node.id]) walk(node.children, depth + 1)
    }
  }
  walk(ORG_WORK_AREAS, 0)
  return out
})

/** 虚拟根 unknown_group: 未建区域时的占位, 不可改名/删除/加下级 */
function isVirtual(node: OrgWorkAreaNode): boolean {
  return node.id === 'unknown_group'
}

function toggleArea(node: OrgWorkAreaNode): void {
  if (!node.children.length) return
  if (collapsed[node.id]) delete collapsed[node.id]
  else collapsed[node.id] = true
}

const areaModalOpen = ref(false)
const areaEdit = ref<OrgWorkAreaNode | null>(null)
const areaParentId = ref('')
const areaName = ref('')
const areaBusy = ref(false)
const { isDirty: areaDirty } = useFormDirty(() => ({ name: areaName.value }), areaModalOpen)

function openAreaCreate(parentId = ''): void {
  areaEdit.value = null
  areaParentId.value = parentId
  areaName.value = ''
  areaModalOpen.value = true
}

function openAreaRename(node: OrgWorkAreaNode): void {
  areaEdit.value = node
  areaParentId.value = ''
  areaName.value = node.name
  areaModalOpen.value = true
}

async function saveArea(): Promise<void> {
  if (areaBusy.value) return
  areaBusy.value = true
  const editing = areaEdit.value
  const ok = editing
    ? await submitWithToast(() => renameWorkArea(editing.id, areaName.value), '区域已改名')
    : await submitWithToast(() => createWorkArea(areaName.value, areaParentId.value), '区域已新建')
  if (ok) areaModalOpen.value = false
  areaBusy.value = false
}

const delArea = ref<OrgWorkAreaNode | null>(null)
const delAreaBusy = ref(false)
async function confirmDeleteArea(): Promise<void> {
  const node = delArea.value
  if (!node || delAreaBusy.value) return
  delAreaBusy.value = true
  if (await submitWithToast(() => removeWorkAreas([node.id]), '区域已删除（含下级）')) {
    delArea.value = null
  }
  delAreaBusy.value = false
}

const historyOpen = ref(false)
const historyArea = ref<OrgWorkAreaNode | null>(null)
const historyBusy = ref(false)

async function openHistory(node: OrgWorkAreaNode): Promise<void> {
  historyArea.value = node
  historyOpen.value = true
  historyBusy.value = true
  try {
    await loadWorkAreaHistory(node.id)
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : '读取区域变更记录失败'
  }
  historyBusy.value = false
}

// ──── 工作地点列表 ────

// 地点列表 = 子件 WorkplaceListPane (ListPane 无筛选一卡, 与概览卡分家); 行动作回本页开弹窗
function onPlaceAct(row: OrgWorkPlaceRow, key: string): void {
  if (key === 'edit') openPlaceEdit(row)
  else if (key === 'del') delPlace.value = row
}

const provinces = computed(() => ORG_WORK_DISTRICTS.filter((d) => d.level === 1))
const placeModalOpen = ref(false)
const placeEdit = ref<OrgWorkPlaceRow | null>(null)
const placeBusy = ref(false)
const placeForm = reactive<OrgWorkPlaceForm>({
  id: '', name: '', address: '', provinceId: '', cityId: '', sort: 0,
})
const { isDirty: placeDirty } = useFormDirty(placeForm, placeModalOpen)
const cities = computed(() => ORG_WORK_DISTRICTS.filter(
  (d) => d.level === 2 && d.parentId === placeForm.provinceId,
))

function openPlaceCreate(): void {
  placeEdit.value = null
  Object.assign(placeForm, {
    id: '', name: '', address: '',
    provinceId: provinces.value[0]?.id ?? '', cityId: '', sort: 0,
  })
  placeModalOpen.value = true
}

function openPlaceEdit(row: OrgWorkPlaceRow): void {
  placeEdit.value = row
  Object.assign(placeForm, {
    id: row.id, name: row.name, address: row.address,
    provinceId: row.provinceId, cityId: row.cityId, sort: row.sort,
  })
  placeModalOpen.value = true
}

function onProvinceChange(): void {
  if (!cities.value.some((c) => c.id === placeForm.cityId)) placeForm.cityId = ''
}

// 省/市下拉换装 OaSelect (2026-11-05 统一刀): 市空值槽照原 option 词面「不限」(value 仍 ''),
// 联动清空 onProvinceChange 照旧走点选事件 (v-model 先落值再触发, 与原 @change 同序)
const provinceOpts = computed(() => provinces.value.map((p) => ({ v: p.id, t: p.name })))
const cityOpts = computed(() => [{ v: '', t: '不限' }, ...cities.value.map((c) => ({ v: c.id, t: c.name }))])

async function savePlace(): Promise<void> {
  if (placeBusy.value) return
  placeBusy.value = true
  const ok = placeEdit.value
    ? await submitWithToast(() => updateWorkPlace({ ...placeForm }), '工作地点已保存')
    : await submitWithToast(() => createWorkPlace({ ...placeForm }), '工作地点已新建')
  if (ok) placeModalOpen.value = false
  placeBusy.value = false
}

const delPlace = ref<OrgWorkPlaceRow | null>(null)
const delPlaceBusy = ref(false)
async function confirmDeletePlace(): Promise<void> {
  const row = delPlace.value
  if (!row || delPlaceBusy.value) return
  delPlaceBusy.value = true
  if (await submitWithToast(() => removeWorkPlace(row.id), '工作地点已删除')) {
    delPlace.value = null
  }
  delPlaceBusy.value = false
}

// ──── 右栏概览卡 ────

/**
 * 区域树只折叠不选中 (无选中态), 故 KvGrid 展示全量汇总而非选中节点信息。
 * 字段只吃手头台账 (区域树节点数/层级 + 地点行省市), 不新造 data 调用; 占位根不计入。
 */
const overviewSections = computed<KvSectionData[]>(() => {
  let areaCount = 0
  let maxLevel = 0
  const walk = (nodes: OrgWorkAreaNode[]): void => {
    for (const node of nodes) {
      if (!isVirtual(node)) {
        areaCount++
        maxLevel = Math.max(maxLevel, node.level)
      }
      walk(node.children)
    }
  }
  walk(ORG_WORK_AREAS)
  const provinces = new Set(ORG_WORK_PLACES.map((p) => p.provinceName).filter(Boolean))
  const cities = new Set(ORG_WORK_PLACES.map((p) => p.cityName).filter(Boolean))
  return [
    {
      items: [
        { k: '工作区域', v: `${areaCount} 个` },
        { k: '区域层级', v: maxLevel ? `${maxLevel} 级` : '—' },
        { k: '工作地点', v: `${ORG_WORK_PLACES.length} 个` },
        { k: '覆盖省 / 市', v: `${provinces.size} / ${cities.size}` },
      ],
    },
  ]
})

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'org-add-area', label: '新增根区域', icon: Plus, onClick: () => openAreaCreate() },
  { id: 'org-add-place', label: '新增工作地点', icon: Plus, primary: true, onClick: openPlaceCreate },
]))
</script>

<template>
  <div class="page-split-bounded min-h-0">
    <!-- 中心子页自绘骨架 (刀3: TabCenter 对 org 退役): 标题 + 中心签 + 页级动作 -->
    <PageHeader
      v-if="!hasTopbarActions"
      title="组织架构"
    >
      <button
        class="btn"
        @click="openAreaCreate()"
      >
        <Plus class="h-4 w-4" />新增根区域
      </button>
      <button
        class="btn primary"
        @click="openPlaceCreate"
      >
        <Plus class="h-4 w-4" />新增工作地点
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
        @click="loadAll"
      >
        重试
      </button>
    </div>

    <div class="grid min-h-0 flex-1 gap-4 xl:grid-cols-[380px_1fr]">
      <!-- 工作区域树 (操作树: 行内加下级/改名/记录/删除, 不收编 DeptTree——本片只归位版式) -->
      <section class="card card-pad flex min-h-0 flex-col">
        <div class="mb-2 flex items-center justify-between">
          <h2 class="text-[13.5px] font-bold text-ink">
            工作区域
          </h2>
        </div>
        <p
          v-if="loading"
          class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
        >
          加载中…
        </p>
        <p
          v-else-if="!areaRows.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
        >
          还没有工作区域
        </p>
        <ul
          v-else
          class="min-h-0 flex-1 overflow-y-auto"
        >
          <li
            v-for="row in areaRows"
            :key="row.node.id"
            class="flex items-center gap-1.5 border-b border-line/60 py-2 last:border-0"
            :style="{ paddingLeft: `${row.depth * 16}px` }"
          >
            <button
              v-if="row.node.children.length"
              class="grid h-5 w-5 shrink-0 place-items-center rounded-[6px] hover:bg-panel-2"
              type="button"
              :aria-label="collapsed[row.node.id] ? '展开' : '收起'"
              @click="toggleArea(row.node)"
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
            <span class="min-w-0 flex-1 truncate text-[12.5px] font-semibold text-ink">{{ row.node.name }}</span>
            <span
              v-if="isVirtual(row.node)"
              class="badge"
            >占位</span>
            <template v-else>
              <button
                v-if="row.node.level < 3"
                class="btn xs"
                @click="openAreaCreate(row.node.id)"
              >
                加下级
              </button>
              <button
                class="btn xs"
                @click="openAreaRename(row.node)"
              >
                改名
              </button>
              <button
                type="button"
                class="oa-row-act"
                :aria-label="`查看 ${row.node.name} 的记录`"
                @click="openHistory(row.node)"
              >
                记录
              </button>
              <button
                class="btn xs danger"
                @click="delArea = row.node"
              >
                删除
              </button>
            </template>
          </li>
        </ul>
      </section>

      <!-- 工作地点: 概览卡(KvGrid 全量汇总) + 列表签 -->
      <div class="flex min-h-0 min-w-0 flex-col gap-4">
        <section class="card card-pad">
          <KvGrid :sections="overviewSections" />
        </section>
        <h2 class="text-[13.5px] font-bold text-ink">
          工作地点
        </h2>
        <!-- 列表签 (子件 WorkplaceListPane: ListPane 无筛选一卡, 表格从卡顶开始) -->
        <WorkplaceListPane @act="onPlaceAct" />
      </div>
    </div>

    <!-- 区域新增/改名 -->
    <Drawer
      v-model:open="areaModalOpen"
      size="sm"
      :title="areaEdit ? '工作区域改名' : '新增工作区域'"
      :dirty="areaDirty"
      :busy="areaBusy"
      @close="areaModalOpen = false"
    >
      <div class="mt-4 space-y-3.5">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">区域名称<span class="text-down">*</span></label>
          <input
            v-model="areaName"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="如 华东区"
          >
        </div>
      </div>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="areaModalOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="areaBusy"
            @click="saveArea"
          >
            <Save class="mr-1 h-3.5 w-3.5" />{{ areaBusy ? '保存中…' : '保存' }}
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 工作地点新增/编辑 -->
    <Drawer
      v-model:open="placeModalOpen"
      size="sm"
      :title="placeEdit ? '编辑工作地点' : '新增工作地点'"
      :dirty="placeDirty"
      :busy="placeBusy"
      @close="placeModalOpen = false"
    >
      <div class="mt-4 space-y-3.5">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">地点名称<span class="text-down">*</span></label>
          <input
            v-model="placeForm.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="100"
            placeholder="如 北京总部"
          >
        </div>
        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">省份<span class="text-down">*</span></label>
            <OaSelect
              v-model="placeForm.provinceId"
              class="w-full"
              size="md"
              :options="provinceOpts"
              @update:model-value="onProvinceChange"
            />
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">城市</label>
            <OaSelect
              v-model="placeForm.cityId"
              class="w-full"
              size="md"
              :options="cityOpts"
            />
          </div>
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">详细地址<span class="text-down">*</span></label>
          <input
            v-model="placeForm.address"
            class="inp h-9 w-full text-[13px]"
            maxlength="200"
            placeholder="如 朝阳区望京街 10 号"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">排序值</label>
          <input
            v-model.number="placeForm.sort"
            class="inp h-9 w-full text-[13px]"
            type="number"
          >
        </div>
      </div>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="placeModalOpen = false"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="placeBusy"
            @click="savePlace"
          >
            <Save class="mr-1 h-3.5 w-3.5" />{{ placeBusy ? '保存中…' : '保存' }}
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 区域变更记录 -->
    <Drawer
      v-model:open="historyOpen"
      size="sm"
      :title="`${historyArea?.name ?? ''} · 变更记录`"
      @close="historyOpen = false"
    >
      <p
        v-if="historyBusy"
        class="mt-4 text-center text-[12.5px] text-ink-3"
      >
        加载中…
      </p>
      <p
        v-else-if="!ORG_WORK_AREA_HISTORY.length"
        class="mt-4 rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
      >
        暂无变更记录
      </p>
      <ul
        v-else
        class="mt-4 space-y-2.5"
      >
        <li
          v-for="row in ORG_WORK_AREA_HISTORY"
          :key="`${row.id}-${row.actionDt}`"
          class="rounded-[10px] border border-line px-3.5 py-2.5 text-[12.5px]"
        >
          <div class="text-ink">
            {{ row.content }}
          </div>
          <div class="mt-0.5 text-[11.5px] text-ink-3">
            {{ row.actionName }} · {{ timeText(row.actionDt) }}
          </div>
        </li>
      </ul>
    </Drawer>

    <ConfirmBox
      v-if="delArea"
      title="删除工作区域"
      :consequence="`将删除区域「${delArea.name}」及其全部下级（连带删除，不写删除记录）。此动作不可撤销。`"
      ok-text="确认删除"
      :busy="delAreaBusy"
      @close="delArea = null"
      @ok="confirmDeleteArea"
    />
    <ConfirmBox
      v-if="delPlace"
      title="删除工作地点"
      :consequence="`将删除工作地点「${delPlace.name}」（${delPlace.provinceName}${delPlace.cityName ? ` / ${delPlace.cityName}` : ''}）。`"
      ok-text="确认删除"
      :busy="delPlaceBusy"
      @close="delPlace = null"
      @ok="confirmDeletePlace"
    />
  </div>
</template>
