<script setup lang="ts">
// 公司资料树 /kbfiletree (任务计划 2026-12-16 S4) —— 独立资料区: 左目录树 + 右当前目录文件列表,
// 与扁平 kbfiles 域 (/kbfiles) 互不相干 (kb_dir/kb_dir_file 新表, 2026-12-16 用户拍板独立资料区)。
// 左侧操作树自绘 (orgworkplace/exptree 既成口径: 操作树行内「加子目录/改名/删除」自绘渲染,
// 不收编 DeptTree —— DeptTree 是纯选择钦定件, 只吃 ORG_DEPT_TREE 不适用 CRUD 操作树)。
// 契约 (S1/S2 已落): GET /api/kbfiletree 读整树 + POST /api/kbfile 五写链 (写后回整树原地覆写, D4 自闭环)。
// 权限: 目录增删改名/上传复用 kbfile.upload 一把锁 (按钮纯映射 hasPoint);
// 删文件双语义 = 删自己无需点 / 删他人要 kbfile.deleteAny (后端方法内动态判, 前端只映射显钮);
// 根目录密码 (2026-12-17 追加): 仅根目录可设/改/清 (创建人或管理员 canManageDirPwd), 锁定态
// 文件列表锁空态 + 输入密码解锁 (KbDirPwdDrawer); 树行展示创建人姓名 (服务端 createdByName);
// 下载统一 attachment: fileUrl(path) 同源锚点点击落盘 (kbfiles downloadAll 同款三件套, 免 window.open)。
import { computed, reactive, shallowRef } from 'vue'
import { ChevronDown, ChevronRight, FolderOpen, Lock, Plus, Upload } from 'lucide-vue-next'
import ActionMenu from '@/components/ActionMenu.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import KbDirFormDrawer from './KbDirFormDrawer.vue'
import KbDirPwdDrawer from './KbDirPwdDrawer.vue'
import {
  KBFILETREE, KBFILETREE_API_ON, buildTree, canManageDirPwd, dirClearPwd, dirRemove,
  ensureKbfiletreeBoot, refreshKbfiletree, subtreeFileCount, treeFileAdd, treeFileRemove,
  type KbDirFileRow, type KbDirNode, type KbDirRow,
} from '@/data/kbfiletree'
import { uploadAttach } from '@/data/attach'
import type { UploadMeta } from '@/biz/attach'
import { MAX_FILE_MB, fileUrl, previewUrl } from '@/utils/file'
import { isPreviewable } from '@/biz/preview'
import { sizeText, shortTimeText } from '@/utils/format'
import { SYS_ACCOUNTS } from '@/data/sysadmin'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { toast, submitWithToast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

// 按钮纯映射 (Q2 定案: 前端不做权限推理, 判定只走 stores/auth hasPoint):
// kbfile.upload → 新增目录/加子目录/改名/删除目录/上传文件 (一把锁, 与分配刀宽口径一致);
// kbfile.deleteAny → 删他人文件 (删自己的无需点, 后端动态判兜底)。
const auth = useAuthStore()
const canEdit = computed(() => auth.hasPoint(PT['kbfile.upload']))
const canDeleteAny = computed(() => auth.hasPoint(PT['kbfile.deleteAny']))

// 换水: 模块 import 时自挂一次; 露面真重拉 (进页即拉治理刀, 含首挂) 让树见最新
useKeepAliveRefresh(() => void refreshKbfiletree())

// ──── 左侧目录树 (扁平行 → buildTree 嵌套 → walk 渲染, orgworkplace areaRows 同款) ────

const tree = computed<KbDirNode[]>(() => buildTree(KBFILETREE))
// 折叠登记 (命名照 exptree 先例: tree-sign 扫描锚的字面词是选择树须 DeptTree 口径,
// 本页是操作树 (行内加子目录/改名/删除), orgworkplace/exptree 既成口径自绘不收编 DeptTree)
const folded = reactive<Record<string, true>>({})
interface DirRow { node: KbDirNode; depth: number }
const dirRows = computed<DirRow[]>(() => {
  const out: DirRow[] = []
  const walk = (nodes: KbDirNode[], depth: number): void => {
    for (const node of nodes) {
      out.push({ node, depth })
      if (!folded[node.id]) walk(node.children, depth + 1)
    }
  }
  walk(tree.value, 0)
  return out
})

function toggleDir(node: KbDirNode): void {
  if (!node.children.length) return
  if (folded[node.id]) delete folded[node.id]
  else folded[node.id] = true
}

/** 选中目录按 id 记: 树重算 (写后整树覆写) 后按 id 现查 KBFILETREE, 选中态跟新行走不持旧节点 */
const selectedId = shallowRef('')
const selected = computed<KbDirRow | null>(() => KBFILETREE.find((d) => d.id === selectedId.value) ?? null)
const isSelected = (node: KbDirNode): boolean => selectedId.value === node.id

// ──── 目录表单抽屉 (新增根/加子目录/改名共用) ────

const formOpen = shallowRef(false)
const formTarget = shallowRef<{ id: string, parentId: string }>({ id: '', parentId: '' })
function openRootCreate(): void {
  formTarget.value = { id: '', parentId: '' }
  formOpen.value = true
}
function openChildCreate(parentId: string): void {
  formTarget.value = { id: '', parentId }
  formOpen.value = true
}
function openRename(node: KbDirNode): void {
  formTarget.value = { id: node.id, parentId: '' }
  formOpen.value = true
}

// ──── 删除目录 (ConfirmBox + 删除预检计数提示; 有文件时后端 KBF-0010 拒, 原句 toast 走门面) ────

const delDir = shallowRef<KbDirNode | null>(null)
const delDirBusy = shallowRef(false)
const delDirFiles = computed(() => (delDir.value ? subtreeFileCount(tree.value, delDir.value.id) : 0))
async function confirmDeleteDir(): Promise<void> {
  const node = delDir.value
  if (!node || delDirBusy.value) return
  delDirBusy.value = true
  if (await submitWithToast(() => dirRemove({ id: node.id }), `已删除目录「${node.name}」`)) {
    delDir.value = null
    if (selectedId.value === node.id) selectedId.value = ''
  }
  delDirBusy.value = false
}

// ──── 右侧文件列表 (当前选中目录 files, OaTable) ────

/** 上传人显示名: 服务端下发 createdByName (全员可读, 2026-12-17 追加; 修非 admin 显数字 id 遗留);
 *  坏值回落 createdBy 或「—」 */
function uploaderName(r: KbDirFileRow): string {
  return r.createdByName || r.createdBy || '—'
}

/** 当前目录文件行 (未选目录 = 空数组); 行序 = 服务端 id asc (老文件在前) */
const fileSearch = shallowRef('')
const fileRows = computed<KbDirFileRow[]>(() => {
  const files = selected.value?.files ?? []
  const q = fileSearch.value.trim()
  if (!q) return files
  return files.filter((r) => r.name.includes(q) || uploaderName(r).includes(q))
})

const page = shallowRef(1)
const pageSize = shallowRef(20)

/** 删除钮双语义映射: 删自己无需点 (createdBy = 当前账号 id) / 删他人要 deleteAny; 后端动态判兜底。
 *  当前账号 id 优先吃会话 account.id (后端 /sysadmin/me 的 user.id, 盲审补: 不依赖仅 system:user:list
 *  可读的 SYS_ACCOUNTS —— 普通/仅授 upload 点账号该表为空, 会看不到删自己文件的钮);
 *  老会话快照缺 id 时退 SYS_ACCOUNTS 反查兜底 (mock 轨无 id 亦落到兜底, 恒空 → 只 deleteAny 显钮) */
const me = computed(() => {
  if (auth.account?.id) return String(auth.account.id)
  const user = auth.account?.user ?? ''
  if (!user) return ''
  return String(SYS_ACCOUNTS.find((a) => a.user === user)?.id ?? '')
})

// ──── 根目录密码 (2026-12-17 追加: 解锁抽屉 + 设/改密码抽屉 + 清除确认) ────

/** 管理员会话判定 (auth store 出口, 视图不直摸会话权限表): 与目录创建人共同构成密码管理权限 */
const isAdminUser = computed(() => auth.isAdminSession())
function canManagePwd(node: Pick<KbDirRow, 'createdBy'>): boolean {
  return canManageDirPwd(node, me.value, isAdminUser.value)
}

const pwdOpen = shallowRef(false)
const pwdMode = shallowRef<'unlock' | 'manage'>('unlock')
const pwdTarget = shallowRef({ id: '', name: '', createdByName: '', hasPassword: false })
/** 锁定态右侧空态「输入密码」→ unlock 抽屉 (解锁成功回整树覆写, 本会话内有效) */
function openUnlock(): void {
  const s = selected.value
  if (!s) return
  pwdTarget.value = { id: s.id, name: s.name, createdByName: s.createdByName, hasPassword: s.hasPassword }
  pwdMode.value = 'unlock'
  pwdOpen.value = true
}
/** 根目录行「设密码/改密码」→ manage 抽屉 (仅创建人/管理员显钮, 权威闸在后端) */
function openPwdManage(node: KbDirNode): void {
  pwdTarget.value = { id: node.id, name: node.name, createdByName: node.createdByName, hasPassword: node.hasPassword }
  pwdMode.value = 'manage'
  pwdOpen.value = true
}
function onPwdDone(): void {
  page.value = 1
}

/** 树行操作菜单 (对齐 org 页树行 ⋯ ActionMenu 口径: 动作收进菜单, 名称不再被行内钮挤没):
 *  按权限裁剪菜单项 (加子目录/改名/删除走 upload 点; 根行密码项走创建人/管理员), 无项不出菜单钮 */
interface DirMenuItem { key: string, label: string, danger?: boolean }
function rowMenuItems(node: KbDirNode): DirMenuItem[] {
  const items: DirMenuItem[] = []
  if (canEdit.value) {
    items.push({ key: 'child', label: '加子目录' }, { key: 'rename', label: '改名' })
  }
  if (!node.parentId && canManagePwd(node)) {
    items.push({ key: 'pwd', label: node.hasPassword ? '改密码' : '设密码' })
  }
  if (canEdit.value) {
    items.push({ key: 'del', label: '删除', danger: true })
  }
  return items
}
function onRowMenuSelect(node: KbDirNode, key: string): void {
  if (key === 'child') openChildCreate(node.id)
  else if (key === 'rename') openRename(node)
  else if (key === 'pwd') openPwdManage(node)
  else if (key === 'del') delDir.value = node
}

/** 清除密码: 抽屉发 clear → 关抽屉起 ConfirmBox (consequence 说明回无密码全员可见) */
const clearPwdTarget = shallowRef<{ id: string, name: string } | null>(null)
const clearPwdBusy = shallowRef(false)
function onPwdClear(): void {
  pwdOpen.value = false
  clearPwdTarget.value = { id: pwdTarget.value.id, name: pwdTarget.value.name }
}
async function confirmClearPwd(): Promise<void> {
  const t = clearPwdTarget.value
  if (!t || clearPwdBusy.value) return
  clearPwdBusy.value = true
  if (await submitWithToast(() => dirClearPwd({ id: t.id }), `已清除目录「${t.name}」的密码`)) {
    clearPwdTarget.value = null
  }
  clearPwdBusy.value = false
}
const fileActs = (r: KbDirFileRow): OaRowAct[] => [
  ...((r.path && isPreviewable(r.name)) ? ([{ k: 'pv', t: '预览', icon: 'eye', title: '预览文件' }] as OaRowAct[]) : []),
  { k: 'dl', t: '下载', icon: 'download', title: '下载文件', disabled: !r.path },
  ...((canDeleteAny.value || r.createdBy === me.value) ? ([{ k: 'del', t: '删除', icon: 'trash', danger: true, title: '删除文件' }] as OaRowAct[]) : []),
]
const fileCols: OaCol<KbDirFileRow>[] = [
  { key: 'name', title: '文件名', strong: true, filterType: 'text', tdClass: 'max-w-[280px]' },
  { key: 'size', title: '大小', width: 'w-[90px]', num: true, filterType: 'num', filterValue: (r) => r.size, sortValue: (r) => r.size, text: (r) => sizeText(r.size) },
  { key: 'createdBy', title: '上传人', width: 'w-[110px]', filterType: 'enum', filterValue: uploaderName, text: (r) => uploaderName(r), tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'createdAt', title: '上传时间', width: 'w-[150px]', filterType: 'date', filterValue: (r) => shortTimeText(r.createdAt), sortValue: (r) => r.createdAt || '', text: (r) => shortTimeText(r.createdAt), tdClass: 'whitespace-nowrap text-[12.5px] text-ink-2' },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[136px]', acts: fileActs },
]
function onFileAct(r: KbDirFileRow, key: string): void {
  if (key === 'pv') window.open(previewUrl(r.path), '_blank')
  else if (key === 'dl') downloadFile(r)
  else if (key === 'del') delFile.value = r
}

/** 文件行 path 由读面 KbDirFileView.path 直带 (七键含 path; 照 kbfiles KbFileItemView 先例),
 *  落盘直链 fileUrl(path) 消费; path 空的坏值行下载钮置灰兜底, 鉴权权威在 FileController */
function downloadFile(r: KbDirFileRow): void {
  if (!r.path) return
  const a = document.createElement('a')
  a.href = fileUrl(r.path)
  a.download = r.name
  document.body.appendChild(a)
  a.click()
  a.remove()
}

// ──── 删除文件 (双语义, ConfirmBox) ────

const delFile = shallowRef<KbDirFileRow | null>(null)
const delFileBusy = shallowRef(false)
async function confirmDeleteFile(): Promise<void> {
  const r = delFile.value
  if (!r || delFileBusy.value) return
  delFileBusy.value = true
  if (await submitWithToast(() => treeFileRemove({ id: r.id }), `已删除文件「${r.name}」`)) {
    delFile.value = null
  }
  delFileBusy.value = false
}

// ──── 上传 (右侧页头「上传文件」钮 → hidden input multiple; 白名单+30MB 前置拦拒单不中断) ────

const fileInput = shallowRef<HTMLInputElement | null>(null)
const upBusy = shallowRef(false)

function pickFiles(): void {
  if (!selected.value) {
    toast('未选择目录，不能上传文件', 'err')
    return
  }
  if (selected.value.locked) {
    toast('该目录已设密码，解锁后才能上传', 'err')
    return
  }
  if (upBusy.value) return
  fileInput.value?.click()
}

/** 白名单 (KbFileFormDrawer.onFiles 同源): accept 双写给选择器过滤 */
const ACCEPT_EXTS = ['pdf', 'jpg', 'jpeg', 'png', 'webp', 'gif', 'doc', 'docx', 'xls', 'xlsx']
const ACCEPT_ATTR = ACCEPT_EXTS.map((e) => `.${e}`).join(',')

function extOf(name: string): string {
  const i = name.lastIndexOf('.')
  return i >= 0 ? name.slice(i + 1).toLowerCase() : ''
}

/** 单件上传不炸整批 (KbFileFormDrawer.onFiles 同口径): 失败 toast 拒单继续, .catch 形态免手写 try/catch */
function uploadOne(f: File): Promise<UploadMeta | undefined> {
  return uploadAttach(KBFILETREE_API_ON, 'kbfile', f).catch((e: unknown): undefined => {
    toast(`文件上传失败：${e instanceof Error ? e.message : String(e)}`, 'err')
    return undefined
  })
}

/** 选文件即传 (拍板口径): 白名单/大小前置拦 toast 拒单不中断 → uploadAttach 顺序传 → 收元数据
 *  → 一次 treeFileAdd 批量登记 (写后回整树覆写, D4 自闭环) */
async function onFiles(e: Event): Promise<void> {
  const inp = e.target as HTMLInputElement
  const picked = [...(inp.files ?? [])]
  inp.value = ''
  if (!picked.length || upBusy.value) return
  const dirId = selectedId.value
  if (!dirId) return
  upBusy.value = true
  const metas: { path: string, name: string, size: number, type: string }[] = []
  for (const f of picked) {
    if (!ACCEPT_EXTS.includes(extOf(f.name))) {
      toast(`「${f.name}」不是支持的格式（${ACCEPT_EXTS.join(' / ')}）`, 'err')
      continue // 拒单个不中断后面已排队的
    }
    if (f.size > MAX_FILE_MB * 1024 * 1024) {
      toast(`「${f.name}」超过单文件上限 ${MAX_FILE_MB}MB`, 'err')
      continue
    }
    const meta = await uploadOne(f)
    if (meta) metas.push({ path: meta.path, name: meta.name, size: meta.size, type: meta.type })
  }
  upBusy.value = false
  if (!metas.length) return
  const ok = await submitWithToast(() => treeFileAdd({ dirId, files: metas }), `已上传 ${metas.length} 个文件`)
  if (!ok) return
  // 登记成功: 写后整树覆写 (path 由回树直带, 无需另存映射)
  // 新文件在目录尾 (id asc): 翻到尾页让上传结果可见
  const dirRow = KBFILETREE.find((d) => d.id === dirId)
  const total = dirRow?.files.length ?? 0
  page.value = Math.max(1, Math.ceil(total / pageSize.value))
}

const {
  colFilters: fileColFilters,
  sort: fileSort,
  filteredRows: filteredFileRows,
  conflictCols: fileConflictCols,
  facetLoader: fileFacetLoader,
  filterEpoch: fileFilterEpoch,
  clearColFilters: clearFileColFilters,
} = useTableHeaderFilter(() => fileRows.value, () => fileCols, {
  topFilterKey: () => `${selectedId.value}:${fileSearch.value}`,
})

function clearFileFilters(): void {
  fileSearch.value = ''
  clearFileColFilters()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => (
  selected.value && !selected.value.locked
    ? {
        searchEnabled: true,
        search: fileSearch.value,
        searchPlaceholder: '搜文件名 / 上传人…',
        onUpdateSearch: (v) => { fileSearch.value = v },
        cols: fileCols,
        colFilters: fileColFilters.value,
        conflictCols: fileConflictCols.value,
        facetLoader: fileFacetLoader,
        priorityCols: ['createdBy', 'createdAt', 'name', 'size'],
        onUpdateColFilters: (next) => { fileColFilters.value = next },
        onClearAll: clearFileFilters,
      }
    : null
)))

useTopbarActions(computed<TopbarActionItem[]>(() => (
  canEdit.value
    ? [
        {
          id: 'upload-files',
          label: upBusy.value ? '上传中…' : '上传文件',
          icon: Upload,
          primary: true,
          disabled: !selected.value || upBusy.value || selected.value.locked,
          loading: upBusy.value,
          onClick: pickFiles,
        },
        {
          id: 'create-root',
          label: '新增根目录',
          icon: Plus,
          onClick: openRootCreate,
        },
      ]
    : []
)))
</script>

<template>
  <div class="page-split-bounded min-h-0">
    <PageHeader title="云盘" />

    <DataLoadBanner
      tag="kbfiletree"
      :retry="() => ensureKbfiletreeBoot()"
    />

    <div class="grid min-h-0 flex-1 gap-4 xl:grid-cols-[260px_1fr]">
      <!-- 左侧目录操作树 (自绘: 行内加子目录/改名/删除, 不收编 DeptTree —— orgworkplace/exptree 既成口径) -->
      <section class="card card-pad flex min-h-0 flex-col">
        <div class="mb-2 flex items-center justify-between">
          <h2 class="text-[13.5px] font-bold text-ink">
            目录
          </h2>
        </div>
        <p
          v-if="!dirRows.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
        >
          还没有目录
        </p>
        <ul
          v-else
          class="min-h-0 flex-1 overflow-y-auto"
        >
          <li
            v-for="row in dirRows"
            :key="row.node.id"
            class="group flex items-start gap-1.5 border-b border-line/60 py-2 last:border-0"
            :style="{ paddingLeft: `${row.depth * 16}px` }"
          >
            <button
              v-if="row.node.children.length"
              class="mt-0.5 grid h-5 w-5 shrink-0 place-items-center rounded-[6px] hover:bg-panel-2"
              type="button"
              :aria-label="folded[row.node.id] ? '展开' : '收起'"
              @click="toggleDir(row.node)"
            >
              <ChevronDown
                v-if="!folded[row.node.id]"
                class="h-3.5 w-3.5 text-ink-3"
              />
              <ChevronRight
                v-else
                class="h-3.5 w-3.5 text-ink-3"
              />
            </button>
            <span
              v-else
              class="mt-0.5 w-5 shrink-0"
              aria-hidden="true"
            />
            <div class="min-w-0 flex-1">
              <div class="flex items-center gap-1.5">
                <button
                  class="min-w-0 truncate text-left text-[12.5px] font-semibold"
                  :class="isSelected(row.node) ? 'text-accent' : 'text-ink'"
                  type="button"
                  @click="selectedId = row.node.id"
                >
                  {{ row.node.name }}
                </button>
                <Lock
                  v-if="row.node.hasPassword"
                  class="h-3.5 w-3.5 shrink-0 text-ink-3"
                  aria-label="已设密码"
                />
                <span
                  v-if="row.node.files.length"
                  class="tag-chip shrink-0"
                >{{ row.node.files.length }}</span>
                <div
                  class="ml-auto flex shrink-0 items-center gap-1 pl-1"
                  :class="isSelected(row.node) ? '' : 'opacity-0 group-hover:opacity-100 focus-within:opacity-100'"
                >
                  <ActionMenu
                    v-if="rowMenuItems(row.node).length"
                    :items="rowMenuItems(row.node)"
                    @select="onRowMenuSelect(row.node, $event)"
                  />
                </div>
              </div>
              <div class="mt-0.5 truncate text-[11px] text-ink-3">
                创建人：{{ row.node.createdByName || '—' }}
              </div>
            </div>
          </li>
        </ul>
      </section>

      <!-- 右侧: 当前选中目录的文件列表 (未选目录空态) -->
      <section class="flex min-h-0 min-w-0 flex-col">
        <h2 class="mb-2 text-[13.5px] font-bold text-ink">
          {{ selected ? `「${selected.name}」的文件` : '文件' }}
        </h2>
        <div class="flex min-h-0 flex-1 flex-col">
          <!-- 锁定态 (根目录设了密码且本会话未解锁): 服务端 files 已截断, 显锁空态 + 输入密码入口 -->
          <div
            v-if="selected && selected.locked"
            class="card card-pad flex min-h-0 flex-1 flex-col items-center justify-center"
          >
            <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
              <Lock class="h-5 w-5 text-accent" />
            </div>
            <div class="mt-2.5 text-[13px] font-semibold text-ink">
              该目录已设置密码
            </div>
            <p class="mt-1 text-[12px] text-ink-3">
              创建人：{{ selected.createdByName || '—' }}，可向其索取密码
            </p>
            <button
              class="btn primary mt-4"
              @click="openUnlock"
            >
              输入密码
            </button>
          </div>
          <!-- 表头合并排序筛选一卡 -->
          <ListPane
            v-else
            v-model:search="fileSearch"
            v-model:col-filters="fileColFilters"
            v-model:sort="fileSort"
            v-model:page="page"
            v-model:page-size="pageSize"
            header-filter
            :search-enabled="!hasFilterRail"
            :hide-top-bar="hasFilterRail"
            search-placeholder="搜文件名 / 上传人…"
            :cols="fileCols"
            :rows="filteredFileRows"
            :facet-loader="fileFacetLoader"
            :conflict-cols="fileConflictCols"
            :filter-epoch="fileFilterEpoch"
            :row-key="(r: KbDirFileRow) => r.id"
            @reset="clearFileFilters"
            @act="onFileAct"
          >
            <template #empty>
              <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
                <FolderOpen class="h-5 w-5 text-accent" />
              </div>
              <div class="mt-2.5 text-[13px] font-semibold text-ink">
                {{ selected ? '这个目录还没有文件' : '还没有选中目录' }}
              </div>
              <p class="mt-1 text-[12px] text-ink-3">
                {{ selected ? '这个目录还没有上传过文件' : '左侧目录名即文件清单的入口' }}
              </p>
            </template>
          </ListPane>
        </div>
      </section>
    </div>

    <!-- 隐藏上传通道 (multiple; 白名单+30MB 前置拦在 onFiles) -->
    <input
      ref="fileInput"
      type="file"
      multiple
      class="hidden"
      :accept="ACCEPT_ATTR"
      @change="onFiles"
    >

    <!-- 目录新增/重命名 (共用 sm Drawer) -->
    <KbDirFormDrawer
      v-model:open="formOpen"
      :target="formTarget"
    />

    <!-- 删除目录确认 (子树有文件时后端拒, 原句 toast 走门面; 预检计数仅提示) -->
    <ConfirmBox
      v-if="delDir"
      title="删除目录"
      :consequence="`将删除目录「${delDir.name}」及其全部空子目录。${delDirFiles ? `该目录子树内还有 ${delDirFiles} 份资料，不能连带删除。` : '此动作不可撤销。'}`"
      ok-text="确认删除"
      :busy="delDirBusy"
      @close="delDir = null"
      @ok="confirmDeleteDir"
    />

    <!-- 删除文件确认 (物理删行+落盘文件, 不可恢复) -->
    <ConfirmBox
      v-if="delFile"
      title="删除文件"
      :consequence="`将删除文件「${delFile.name}」（${sizeText(delFile.size)}），删除后不可恢复。`"
      ok-text="确认删除"
      :busy="delFileBusy"
      @close="delFile = null"
      @ok="confirmDeleteFile"
    />

    <!-- 目录密码抽屉 (unlock 输入密码解锁 / manage 设改清密码) -->
    <KbDirPwdDrawer
      v-model:open="pwdOpen"
      :mode="pwdMode"
      :target="pwdTarget"
      @done="onPwdDone"
      @clear="onPwdClear"
    />

    <!-- 清除密码确认 (回无密码全员可见) -->
    <ConfirmBox
      v-if="clearPwdTarget"
      title="清除目录密码"
      :consequence="`将清除目录「${clearPwdTarget.name}」的密码，所有登录用户可直接查看和下载该目录文件。`"
      ok-text="确认清除"
      :busy="clearPwdBusy"
      @close="clearPwdTarget = null"
      @ok="confirmClearPwd"
    />
  </div>
</template>
