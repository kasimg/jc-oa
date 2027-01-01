<script setup lang="ts">
// 规章制度 (原公司资料, 2026-12-22 改名 + 权限改造) — 列表 + 写链/行操作/聚焦态
// 扁平列表+类目, 搜索 title/note, 类目下拉吃 kbfileCat 字典; 新增上传人/上传人部门筛选 (前端 AND);
// 服务端裁行后全量行出 + 前端分页, 排序恒新在前 (后端 id desc, mock 轨同序)。
// 2026-12-22: 多选列+批量分配 (仅可分配者见), 分配抽屉换 assignIds 支持批量覆盖; 上传人部门列。
// ?focus=<id> 聚焦态: 找到=高亮滚到位+抹参, 找不到 (含不可见) = toast。
import { computed, nextTick, onMounted, ref, shallowRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Download, FileText, FolderOpen, Plus, Users } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import ConfirmBox from '@/components/ConfirmBox.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import KbFileFormDrawer from './KbFileFormDrawer.vue'
import KbFileAssignDrawer from './KbFileAssignDrawer.vue'
import {
  KBFILES, KBFILES_API_ON, ensureKbfilesBoot, focusIdOf, focusPageOf,
  refreshKbfiles, removeKbFile, type KbFileRow,
} from '@/data/kbfiles'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { ensureOrgBoot } from '@/data/org'
import { ensurePersonBoot } from '@/data/personSource'
import { SYS_ACCOUNTS } from '@/data/sysadmin'
import { fileUrl, fileZipUrl } from '@/utils/file'
import { previewLink } from '@/biz/preview'
import { copyText } from '@/utils/clipboard'
import { isOfficeFile } from '@/utils/format'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

// —— 按钮纯映射 (前端不做权限推理, 判定只走 stores/auth 的 hasPoint) ——
// act:kbfile.upload → 上传+编辑+分配 (一把锁); act:kbfile.deleteAny → 删除;
// 复制链接 = 登录即可 (菜单可见即登录), 不挂点。
const auth = useAuthStore()
const canEdit = computed(() => auth.hasPoint(PT['kbfile.upload']))
const canDeleteAny = computed(() => auth.hasPoint(PT['kbfile.deleteAny']))

// —— 换水: 数据层模块自挂一次, 这里兜首屏未登录那一路 (customers/suppliers 同款) ——
// 组织树/人员候选同屏加载: 筛选部门树按登录人部门裁剪, 人员候选给登录人反查部门
const ready = ref(false)
onMounted(async () => {
  await Promise.all([ensureKbfilesBoot(), ensureOrgBoot().catch(() => {}), ensurePersonBoot().catch(() => {})])
  ready.value = true
})

// —— 全局搜索 + 表头合并排序筛选与交叉分面 ——
const q = ref('')
const page = shallowRef(1)
const pageSize = shallowRef(20)

const baseRows = computed(() => {
  const k = q.value.trim()
  if (!k) return KBFILES
  return KBFILES.filter((r) =>
    r.title.includes(k) || r.note.includes(k) || r.cat.includes(k)
    || uploaderLabelOf(r).includes(k) || r.createdByDeptName.includes(k))
})

// —— 多选与批量分配 (仅可分配者见复选框列; 全选 = 当前筛选结果) ——
const selectedIds = ref<(string | number)[]>([])
const assignIds = ref<string[]>([])
const assignBatchMode = shallowRef(false)

// 资料表: 标题/类目/说明/附件四混合格走 cell 槽; 行「复制链接/编辑/分配/删除/下载」收编 actions;
// 2026-12-22: 上传人后增「上传人部门」列 (服务端下发上传人当前部门)
const kbActs = (r: KbFileRow): OaRowAct[] => [
  // 双钮 (2026-12-22 预览单源): 每个可预览且有实体的附件一枚 eye「预览」, 排在下载前; zip/txt/空 path 不出。
  // 预览/下载打头常驻 (同 kbfiletree), 避免管理员的编辑/分配/删除把预览挤进「更多」
  ...r.files.flatMap((f, i): OaRowAct[] => previewLink(f)
    ? [{
      k: `pv:${i}`,
      t: r.files.length > 1 ? `预览 ${f.name}` : '预览',
      icon: 'eye',
      title: `预览 ${f.name}`,
    }]
    : []),
  // 附件下载收编 actions 行钮 (刀7 先例; 2026-12-16 用户测后拍板二改: 多附件一枚「打包下载」
  // 服务端 zip 一包, 单附件直下); 空 path 历史档无钮。超 3 钮随超集进「更多」
  // 分配闸 (2026-12-15): canDownload=false 置灰 + title 露原因 (后端权威闸兜底, 直链也 403)
  ...(r.files.some((f) => f.path) ? ([{
    k: 'dlAll',
    t: r.files.filter((f) => f.path).length > 1 ? `打包下载(${r.files.filter((f) => f.path).length})` : '下载附件',
    icon: 'download', disabled: !r.canDownload,
    title: r.canDownload ? '下载全部附件（多件 zip 打包）' : '未分配给你，不能下载',
  }] as OaRowAct[]) : []),
  { k: 'copy', t: '复制链接', icon: 'copy', title: '复制链接' },
  ...(canEdit.value ? ([{ k: 'edit', t: '编辑', icon: 'pencil', title: '编辑' }] as OaRowAct[])  : []),
  // 下载分配 (任务计划 2026-12-15): 复用 upload 一把锁 (能编辑即能分配); 超 3 钮随超集进「更多」
  ...(canEdit.value ? ([{ k: 'assign', t: '分配', icon: 'users', title: '下载分配' }] as OaRowAct[])  : []),
  ...(canDeleteAny.value ? ([{ k: 'del', t: '删除', icon: 'trash', danger: true, title: '删除' }] as OaRowAct[])  : []),
]
const kbCols: OaCol<KbFileRow>[] = [
  { key: 'title', title: '标题', filterType: 'text', filterValue: (r) => r.title, tdClass: 'max-w-[280px]' },
  { key: 'cat', title: '类目', width: 'w-[110px]', filterType: 'enum', filterValue: (r) => r.cat || '' },
  { key: 'note', title: '说明', filterType: 'text', filterValue: (r) => r.note || '', tdClass: 'max-w-[300px] text-ink-2' },
  { key: 'files', title: '附件', width: 'w-[200px]', filterType: 'text', filterValue: (r) => r.files.map((f) => f.name).join('、') },
  { key: 'uploader', title: '上传人', width: 'w-[100px]', filterType: 'enum', filterValue: uploaderLabelOf, text: (r) => uploaderLabelOf(r), tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'uploaderDept', title: '上传人部门', width: 'w-[130px]', filterType: 'enum', filterValue: (r) => r.createdByDeptName || '', text: (r) => r.createdByDeptName || '—', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'createdAt', title: '上传时间', width: 'w-[150px]', filterType: 'date', filterValue: (r) => r.createdAt || '', text: (r) => r.createdAt || '—', tdClass: 'whitespace-nowrap text-[12.5px] text-ink-2' },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[90px]', acts: kbActs },
]

const {
  colFilters,
  sort,
  filteredRows: filtered,
  conflictCols,
  facetLoader,
  hasActiveColFilters,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseRows.value, () => kbCols, {
  defaultCompare: (a, b) => (Number(b.id) || 0) - (Number(a.id) || 0),
  topFilterKey: () => q.value,
})

const filterDirty = computed(() => !!q.value.trim() || hasActiveColFilters.value)
function clearFilters(): void {
  q.value = ''
  clearColFilters()
}
function onKbAct(r: KbFileRow, key: string): void {
  if (key.startsWith('pv:')) {
    const f = r.files[Number(key.slice(3))]
    if (f) window.open(previewLink(f), '_blank')
  } else if (key === 'dlAll') downloadAll(r)
  else if (key === 'copy') void copyLink(r.id)
  else if (key === 'edit') openEdit(r)
  else if (key === 'assign') openAssign(r)
  else if (key === 'del') delFor.value = r
}

/** 下载全部附件: 多附件 = 服务端 zip 一包直下, 单附件直下原件; 同源锚点点击落盘, 闸与单件同源 */
function downloadAll(r: KbFileRow): void {
  const withPath = r.files.filter((f) => f.path)
  if (!withPath.length) return
  const multi = withPath.length > 1
  const href = multi ? fileZipUrl('kbfile', r.id) : fileUrl(withPath[0]?.path)
  if (!href) return
  const a = document.createElement('a')
  a.href = href
  a.download = multi ? `${r.title}.zip` : (withPath[0]?.name ?? '')
  document.body.appendChild(a)
  a.click()
  a.remove()
}

/** 上传人显示名: 优先服务端 createdByName; 缺省回退 sysadmin 账号表, 再回退 id; 空显「—」 */
function uploaderLabelOf(r: KbFileRow): string {
  if (r.createdByName) return r.createdByName
  if (!r.createdBy) return '—'
  const hit = SYS_ACCOUNTS.find((a) => String(a.id) === r.createdBy)
  return hit?.name || hit?.user || r.createdBy
}

/** 附件列溢出名单: 格内只显前 2 件, 其余进 +N 悬浮清单 */
function restNames(r: KbFileRow): string {
  return r.files.slice(2).map((f) => f.name).join('、')
}

// —— 复制链接 (F107 剪贴板惯例): 站内路由 + focus 聚焦态 ——
async function copyLink(id: string): Promise<void> {
  const url = `${window.location.origin}/kbfiles?focus=${encodeURIComponent(id)}`
  if (await copyText(url)) toast('链接已复制，发给同事后点开即达这条规章制度', 'ok')
  else toast('复制失败，请手动复制地址栏链接', 'err')
}

// —— focus 聚焦态 (?focus=<id>, reim ?doc= 先例): 换水落地后定位 ——
const route = useRoute()
const router = useRouter()
const focusId = ref('')
const focusReady = ref(false)

function applyFocus(): void {
  const id = focusIdOf(route.query)
  if (!id) return
  const idx = filtered.value.findIndex((r) => r.id === id)
  if (idx < 0) {
    if (focusReady.value && KBFILES_API_ON) toast('这条规章制度可能已被删除，或不在你当前可见/筛选范围内', 'err')
    void router.replace({ query: {} })
    return
  }
  focusId.value = id
  const p = focusPageOf(idx, pageSize.value)
  if (p) page.value = p
  void router.replace({ query: {} })
  void nextTick(() => {
    document.querySelector(`[data-kbfocus="${CSS.escape(id)}"]`)?.scrollIntoView({ block: 'center' })
  })
}

onMounted(() => {
  // 真轨先兜一次换水再定位 (reim reloadReims 同款: 行可能首屏未就绪); mock 轨直接落
  void ensureKbfilesBoot().then(() => {
    focusReady.value = true
    applyFocus()
  })
})

// KeepAlive 露面真重拉: 首挂数据拉取走上面两个 onMounted 原路, 这里跳过首挂; 再露面真发 GET
let kbSeen = false
useKeepAliveRefresh(() => {
  if (!kbSeen) {
    kbSeen = true
    return
  }
  void ensureOrgBoot().catch(() => {})
  void ensurePersonBoot().catch(() => {})
  void refreshKbfiles().then(() => {
    ready.value = true
  })
})

// —— 表单抽屉 (新增/编辑合一) ——
const formOpen = ref(false)
const editId = ref('')
function openCreate(): void {
  editId.value = ''
  formOpen.value = true
}
function openEdit(r: KbFileRow): void {
  editId.value = r.id
  formOpen.value = true
}

// —— 下载分配抽屉 (单行/批量共用: assignIds 一条/多条) ——
const assignOpen = ref(false)
function openAssign(r: KbFileRow): void {
  assignIds.value = [r.id]
  assignBatchMode.value = false
  assignOpen.value = true
}
function openBatchAssign(): void {
  const existing = new Set(KBFILES.map((r) => r.id))
  const ids = selectedIds.value.map(String).filter((id) => existing.has(id))
  if (!ids.length) return
  assignIds.value = ids
  assignBatchMode.value = true
  assignOpen.value = true
}
function onAssignDone(): void {
  selectedIds.value = []
}

// —— 删除二次确认 (K2 惯例: 标题+后果说明+取消/确认) ——
const delFor = ref<KbFileRow | null>(null)
async function confirmDelete(): Promise<void> {
  if (!delFor.value) return
  const { id, title } = delFor.value
  try {
    await removeKbFile(id)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err') // 服务端原句 (AUTH-403 / KBF-*)
    return
  }
  delFor.value = null
  toast(`已删除「${title}」`)
}
const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: q.value,
  searchPlaceholder: '搜索标题 / 说明 / 上传人…',
  onUpdateSearch: (v) => { q.value = v },
  cols: kbCols,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  priorityCols: ['cat', 'uploader', 'uploaderDept', 'createdAt', 'title'],
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: clearFilters,
})))

useTopbarActions(computed<TopbarActionItem[]>(() => (
  canEdit.value
    ? [{
        id: 'create',
        label: '上传资料',
        icon: Plus,
        primary: true,
        onClick: openCreate,
      }]
    : []
)))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="规章制度" />
    <DataLoadBanner
      tag="kbfiles"
      :retry="() => ensureKbfilesBoot()"
    />

    <!-- 资料签: 极简顶栏 + 表头合并排序筛选与交叉分面 -->
    <ListPane
      v-model:search="q"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:selected="selectedIds"
      header-filter
      :search-enabled="!hasFilterRail"
      :hide-top-bar="hasFilterRail"
      search-placeholder="搜索标题 / 说明 / 上传人…"
      :cols="kbCols"
      :rows="filtered"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: KbFileRow) => r.id"
      :row-class="(r: KbFileRow) => (r.id === focusId ? 'bg-accent-soft/60' : '')"
      :selectable="canEdit"
      @reset="clearFilters"
      @act="onKbAct"
    >
      <template #batch-actions>
        <button
          type="button"
          class="btn xs primary"
          @click="openBatchAssign"
        >
          <Users class="h-[13px] w-[13px]" /> 批量分配
        </button>
      </template>
      <template #empty>
        <template v-if="ready">
          <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
            <FolderOpen class="h-5 w-5 text-accent" />
          </div>
          <div class="mt-2.5 text-[13px] font-semibold text-ink">
            {{ filterDirty ? '没有匹配的规章制度' : '还没有可查看的规章制度' }}
          </div>
          <p class="mt-1 text-[12px] text-ink-3">
            {{ filterDirty ? '没有匹配的规章制度' : '分配给你的规章制度会显示在这里' }}
          </p>
        </template>
      </template>
      <template #cell-title="{ row }">
        <div
          v-oa-tip="row.title"
          class="truncate font-semibold text-ink"
          :data-kbfocus="row.id"
        >
          {{ row.title }}
        </div>
      </template>
      <template #cell-cat="{ row }">
        <!-- 类目存字典名称 (CT4「单据认名称」口径), 直出; 老行/空行显「—」 -->
        <span
          v-if="row.cat"
          class="tag-chip"
        >{{ row.cat }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #cell-note="{ row }">
        <span
          v-if="row.note"
          v-oa-tip="row.note"
          class="line-clamp-2 whitespace-pre-wrap text-[12.5px]"
        >{{ row.note }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #cell-files="{ row }">
        <!-- 附件列静态展示: 格内只显前 2 件, 其余收 +N 悬浮清单; 空 path 历史行降级纯文本 -->
        <div
          v-if="row.files.length"
          class="flex items-center gap-1.5"
        >
          <template
            v-for="(f, i) in row.files.slice(0, 2)"
            :key="`${f.path}-${i}`"
          >
            <span
              v-if="f.path"
              class="flex items-center gap-1 text-[12.5px] text-ink-2"
              :title="f.name"
            >
              <Download
                v-if="isOfficeFile(f.name)"
                class="h-3.5 w-3.5 shrink-0"
              />
              <FileText
                v-else
                class="h-3.5 w-3.5 shrink-0"
              />
              <span class="max-w-[64px] truncate">{{ f.name }}</span>
            </span>
            <span
              v-else
              class="max-w-[64px] truncate text-[12.5px] text-ink-2"
              :title="f.name"
            >{{ f.name }}</span>
          </template>
          <span
            v-if="row.files.length > 2"
            v-oa-tip="restNames(row)"
            class="tag-chip shrink-0"
          >+{{ row.files.length - 2 }}</span>
        </div>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
    </ListPane>
  </div>

  <KbFileFormDrawer
    v-model:open="formOpen"
    :edit-id="editId"
  />

  <KbFileAssignDrawer
    v-model:open="assignOpen"
    :assign-ids="assignIds"
    :batch="assignBatchMode"
    @done="onAssignDone"
  />

  <!-- 删除确认 (K2: 标题+后果说明+取消/确认; 物理删行+落盘文件, 不可恢复) -->
  <ConfirmBox
    v-if="delFor"
    title="删除这份规章制度"
    ok-text="确认删除"
    cancel-text="取消"
    @close="delFor = null"
    @ok="confirmDelete"
  >
    <p class="mt-2 text-[12.5px] leading-[1.7] text-ink-2">
      要删除 <b>{{ delFor.title }}</b> 吗？这条规章制度和它的全部附件会一起删掉，删了就找不回来。
    </p>
  </ConfirmBox>
</template>