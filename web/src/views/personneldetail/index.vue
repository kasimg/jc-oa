<script setup lang="ts">
// 员工详情整页 — /personnel/detail/:id (非菜单路由, 花名册行「详情」进入; 企微 PDF p08 整页形态)
// 数据吃 GET /api/personnel/employee/full-detail 全量聚合: 主档 + 组织名 + 四类明细 + 附件 + 合同摘要
// + 最近离职 + 在途异动。四类子行就地增删改 (PersonnelSubRowDrawer), 附件两步上传 (file/upload
// biz=personnel → attachment/add), 主档编辑复用 PersonnelEmployeeModal 编辑态;
// 状态推进 (入职/转正/离职/异动发起) 仍从花名册行内动作发起, 本页只留「确认调岗生效」再确认入口。
// 划界: 明细子表为空时后端按 V142 约定用 ov_* 合成兜底行 —— 照单渲染, 不去重不过滤 (交接档 §6.6)。
import { computed, ref, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import {
  Activity,
  Briefcase,
  FileText,
  Paperclip,
  Pencil,
  Upload,
  UserMinus,
  UserRound,
} from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import KvGrid, { type KvRow } from '@/components/KvGrid.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useDetailHeader, useDetailRail } from '@/components/detailRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import PersonnelAccountBindDrawer from '@/components/PersonnelAccountBindDrawer.vue'
import PersonnelDetailSubTables from '@/components/PersonnelDetailSubTables.vue'
import PersonnelEmployeeModal from '@/components/PersonnelEmployeeModal.vue'
import PersonnelSubRowDrawer from '@/components/PersonnelSubRowDrawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { downloadLink, previewLink } from '@/biz/preview'
import { uploadAttach } from '@/data/attach'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { confirmTransferForEmployee, personnelActions } from '@/data/personnel'
import {
  ATTACHMENT_BIZ_OPTIONS, SUB_ROW_LABELS, addAttachment, deleteAttachment, deleteEducation,
  deleteEmergency, deleteFamily, deleteWorkExp, fetchEmployeeFullDetail, unbindAccount,
  type AttachmentRow, type ContactRow, type EducationRow, type EmployeeFullDetail,
  type SubRowKind, type WorkExpRow,
} from '@/data/personnelDetail'
import { statusBadgeClass } from '@/data/personnelRoster'
import { sizeText } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const route = useRoute()
const id = String(route.params.id ?? '')

const detail = ref<EmployeeFullDetail | null>(null)
const loading = ref(false)
const loadErr = ref('')

async function load(): Promise<void> {
  if (loading.value) return
  loading.value = true
  loadErr.value = ''
  try {
    detail.value = await fetchEmployeeFullDetail(id)
  } catch (e) {
    loadErr.value = e instanceof Error && e.message ? e.message : '读取员工详情失败，请重试'
    detail.value = null
  } finally {
    loading.value = false
  }
}
// KeepAlive 全缓存 (MainLayout): 首启与每次露面都走 onActivated, 不另挂 onMounted 双触发
useKeepAliveRefresh(() => void load())

const employee = computed(() => detail.value?.employee ?? null)
const acts = computed(() => (employee.value ? personnelActions(employee.value) : null))
const statusBadge = computed(() => statusBadgeClass(employee.value?.workStatus ?? null))
const subLine = computed(() => {
  const d = detail.value
  const e = d?.employee
  if (!d || !e) return ''
  return [
    e.departmentName || '未分配部门',
    d.jobPositionName || e.positionName || '未分配岗位',
    e.empNo ? `工号 ${e.empNo}` : '',
  ].filter(Boolean).join(' · ')
})

// ──── KV 区块 ────

const baseRows = computed<KvRow[]>(() => {
  const d = detail.value
  const e = d?.employee
  if (!d || !e) return []
  return [
    { k: '姓名', v: e.empName },
    { k: '性别', v: e.sexText || '—' },
    { k: '手机号', v: e.mobile || '—' },
    { k: '邮箱', v: e.email || '—' },
    { k: '出生日期', v: e.birthday || '—' },
    { k: '用工性质', v: e.workTypeText || '—' },
    { k: '入职日期', v: e.hireDate || '—' },
    { k: '工龄', v: d.ages.serviceAge || '—' },
    { k: '司龄', v: d.ages.workAge || '—' },
    { k: '转正日期', v: e.formalDate || '—' },
    { k: '试用期', v: e.probationMonths === null ? '—' : `${e.probationMonths} 个月` },
    { k: '入职来源', v: d.entrySourceText || '—' },
    { k: '备注', v: e.remark || '—', wide: true },
  ]
})

const jobRows = computed<KvRow[]>(() => {
  const d = detail.value
  const e = d?.employee
  if (!d || !e) return []
  return [
    { k: '工号', v: e.empNo || '—' },
    { k: '帐号', v: d.account || '—' },
    { k: '登录账号', v: d.boundUsername || '未绑定' },
    { k: '座位号', v: d.seatNo || '—' },
    { k: '在职状态', v: e.workStatusText },
    { k: '部门', v: e.departmentName || '—' },
    { k: '岗位', v: d.jobPositionName || e.positionName || '—' },
    { k: '职级', v: d.jobLevelName || '—' },
    { k: '岗位类别', v: d.jobCategoryName || '—' },
    { k: '工作地点', v: d.workPlaceName || '—' },
    { k: '直属上级', v: d.leaderName || '—' },
    { k: '合同公司', v: d.contractCompanyName || '—' },
  ]
})

const leaveRows = computed<KvRow[]>(() => {
  const l = detail.value?.latestLeave
  if (!l) return []
  return [
    { k: '离职类型', v: l.leaveTypeText || '—' },
    { k: '确认状态', v: l.confirmStatusText || '—' },
    { k: '离职原因', v: l.leaveReasonText || l.leaveReasonDesc || '—' },
    { k: '申请日期', v: l.applyDate || '—' },
    { k: '最后工作日', v: l.leaveDate || '—' },
    { k: '原因说明', v: l.leaveReasonDesc || '—', wide: true },
    { k: '备注', v: l.remark || '—', wide: true },
  ]
})

// ──── 主档编辑 (PersonnelEmployeeModal 编辑态; 已离职档案定格不给编辑) ────

const editOpen = ref(false)

// ──── 登录账号绑定 (2026-11-01 F8: 绑定走抽屉组件, 解绑一键) ────

const acctOpen = shallowRef(false)

async function confirmAccountUnbind(): Promise<void> {
  if (await submitWithToast(() => unbindAccount(id), '登录账号已解除绑定')) await load()
}

// ──── 四类子行增删改 ────

const subOpen = ref(false)
const subKind = ref<SubRowKind>('education')
const subRow = ref<EducationRow | WorkExpRow | ContactRow | null>(null)

function openSubAdd(kind: SubRowKind): void {
  subKind.value = kind
  subRow.value = null
  subOpen.value = true
}

function openSubEdit(kind: SubRowKind, row: EducationRow | WorkExpRow | ContactRow): void {
  subKind.value = kind
  subRow.value = row
  subOpen.value = true
}

const delTarget = ref<{ kind: SubRowKind; id: string; label: string } | null>(null)
const delBusy = ref(false)

function rowLabel(row: EducationRow | WorkExpRow | ContactRow): string {
  if ('school' in row) return row.school
  if ('companyName' in row) return row.companyName
  return row.name
}

function askDelete(kind: SubRowKind, row: EducationRow | WorkExpRow | ContactRow): void {
  delTarget.value = { kind, id: row.id, label: rowLabel(row) || '该行' }
}

async function confirmDelete(): Promise<void> {
  const t = delTarget.value
  if (!t || delBusy.value) return
  delBusy.value = true
  // act 必须是懒 thunk —— 直接写三元会在送进门面之前就发起请求 (脱管 promise, 失败无 toast)
  if (await submitWithToast(() => (
    t.kind === 'education' ? deleteEducation(t.id)
      : t.kind === 'work' ? deleteWorkExp(t.id)
        : t.kind === 'emergency' ? deleteEmergency(t.id)
          : deleteFamily(t.id)
  ), `${SUB_ROW_LABELS[t.kind]}已删除`)) delTarget.value = null
  delBusy.value = false
}

// ──── 材料附件 (两步: upload 落盘 → attachment/add 登记; 本页真轨专属, 无 mock 轨) ────

const attBizType = ref<number>(0)
const attBusy = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)
// 材料类型下拉换装 OaSelect (2026-11-05 统一刀): 数字 code 桥 String (bizType 落库仍 number),
// 固定枚举关打字框
const attBizTypeOpts = ATTACHMENT_BIZ_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
function onAttBizType(v: string): void {
  attBizType.value = Number(v)
}

function pickAttachment(): void {
  fileInput.value?.click()
}

async function onAttachmentPicked(ev: Event): Promise<void> {
  const input = ev.target as HTMLInputElement
  const f = input.files?.[0]
  input.value = ''
  if (!f || attBusy.value) return
  attBusy.value = true
  const ok = await submitWithToast(async () => {
    const meta = await uploadAttach(true, 'personnel', f)
    await addAttachment({
      employeeId: id,
      bizType: attBizType.value,
      fileName: meta.name || f.name,
      storedPath: meta.path,
      contentType: meta.type,
      fileSize: meta.size,
    })
  }, '附件已登记')
  attBusy.value = false
  if (ok) void load()
}

const attDelTarget = ref<AttachmentRow | null>(null)
const attDelBusy = ref(false)

async function confirmAttachmentDelete(): Promise<void> {
  const t = attDelTarget.value
  if (!t || attDelBusy.value) return
  attDelBusy.value = true
  if (await submitWithToast(() => deleteAttachment(t.id), '附件已删除')) attDelTarget.value = null
  attDelBusy.value = false
}

// ──── 材料附件 / 合同摘要列表 (OaTable 统一壳, 列表控件统一刀2批2: 前端切片带统一分页;
// 附件下载/删除走 actions 行钮 (刀5 收编), 合同状态+临期双徽标走 cell 槽; 详情整页多卡堆叠不挂视口帽,
// OaTable 自然高度退化) ────

type AttachRow2 = AttachmentRow
type ContractRow2 = EmployeeFullDetail['contracts'][number]

function attIdOf(r: AttachRow2): string {
  return r.id
}

function conIdOf(r: ContractRow2): string {
  return r.id
}

// 附件双钮收编 actions 行钮 (2026-12-22 预览单源): 可预览「预览」(排前) + 「下载」, 不可预览仅「下载」,
// 无实体件 (storedPath 空) 两钮都不出; 删除照旧
const attachCols: OaCol<AttachRow2>[] = [
  { key: 'bizTypeText', title: '类型', text: (r) => r.bizTypeText || '—' },
  { key: 'fileName', title: '文件' },
  { key: 'fileSize', title: '大小', text: (r) => (r.fileSize === null ? '—' : sizeText(r.fileSize)) },
  { key: 'op', title: '操作', type: 'actions', acts: (r): OaRowAct[] => {
    const f = { name: r.fileName, path: r.storedPath }
    const acts: OaRowAct[] = []
    if (previewLink(f)) acts.push({ k: 'pv', t: '预览', icon: 'eye' })
    if (downloadLink(f)) acts.push({ k: 'dl', t: '下载', icon: 'download' })
    acts.push({ k: 'del', t: '删除', icon: 'trash', danger: true })
    return acts
  } },
]

function onAttachAct(row: AttachRow2, key: string): void {
  const f = { name: row.fileName, path: row.storedPath }
  // 预览/下载保持新窗直链语义 (判据走 biz/preview 单源)
  if (key === 'pv') window.open(previewLink(f), '_blank')
  else if (key === 'dl') window.open(downloadLink(f), '_blank')
  else if (key === 'del') attDelTarget.value = row
}

const contractCols: OaCol<ContractRow2>[] = [
  { key: 'contractNo', title: '合同编号', strong: true, text: (r) => r.contractNo || '—' },
  { key: 'contractTypeTitle', title: '类型', text: (r) => r.contractTypeTitle || '—' },
  { key: 'contractCompanyName', title: '签约公司', text: (r) => r.contractCompanyName || '—' },
  { key: 'startDate', title: '开始', text: (r) => r.startDate || '—' },
  { key: 'endDate', title: '结束', text: (r) => r.endDate || '—' },
  { key: 'status', title: '状态' },
]

// ──── 确认调岗生效 (在途异动; 成功后详情重拉, 标记应回落) ────

const attPage = shallowRef(1)
const attSize = shallowRef(20)
const conPage = shallowRef(1)
const conSize = shallowRef(20)

const transferBusy = ref(false)

async function confirmTransfer(): Promise<void> {
  if (transferBusy.value) return
  transferBusy.value = true
  if (await submitWithToast(() => confirmTransferForEmployee(id), '调岗已生效')) await load()
  transferBusy.value = false
}

// ──── 详情页第二竖栏 & 单行顶栏桥接 ────
type DetailTabKey = 'overview' | 'records' | 'attachments' | 'contracts' | 'leave' | 'transfer'
const activeTab = shallowRef<DetailTabKey>('overview')

const DETAIL_TABS: { key: DetailTabKey; title: string; shortLabel: string; icon: typeof UserRound }[] = [
  { key: 'overview', title: '基础档案', shortLabel: '档案', icon: UserRound },
  { key: 'records', title: '履历信息', shortLabel: '履历', icon: Briefcase },
  { key: 'attachments', title: '材料附件', shortLabel: '附件', icon: Paperclip },
  { key: 'contracts', title: '合同摘要', shortLabel: '合同', icon: FileText },
  { key: 'leave', title: '离职记录', shortLabel: '离职', icon: UserMinus },
  { key: 'transfer', title: '异动轨迹', shortLabel: '异动', icon: Activity },
]

useDetailHeader(computed(() => {
  const emp = employee.value
  if (!emp) return null
  return {
    title: emp.empName,
    backTo: '/personnel',
    badges: [
      { label: emp.workStatusText, tone: statusBadge.value },
      { label: emp.workTypeText || '用工性质未设置', tone: 'mute' },
    ],
  }
}))

useDetailRail(computed(() => ({
  items: DETAIL_TABS.map((t) => ({
    name: t.key,
    title: t.title,
    shortLabel: t.shortLabel,
    icon: t.icon,
    active: activeTab.value === t.key,
    onSelect: () => { activeTab.value = t.key },
  })),
  activeKey: activeTab.value,
  onSelect: (key: string) => { activeTab.value = key as DetailTabKey },
})))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const d = detail.value
  if (!d || !employee.value) return []
  const items: TopbarActionItem[] = []
  if (d.transferPending && d.pendingTransferId) {
    items.push({
      id: 'emp-confirm-transfer',
      label: transferBusy.value ? '处理中…' : '确认调岗生效',
      disabled: transferBusy.value,
      loading: transferBusy.value,
      primary: true,
      onClick: () => { void confirmTransfer() },
    })
  }
  if (acts.value?.edit) {
    items.push({
      id: 'emp-edit',
      label: '编辑主档',
      icon: Pencil,
      primary: !(d.transferPending && d.pendingTransferId),
      onClick: () => { editOpen.value = true },
    })
    items.push({
      id: 'emp-bind-acct',
      label: d.boundUserId ? '解除绑定' : '绑定登录账号',
      secondary: true,
      onClick: () => {
        if (d.boundUserId) void confirmAccountUnbind()
        else acctOpen.value = true
      },
    })
  }
  return items
}))
</script>

<template>
  <div>
    <div
      v-if="loading"
      class="card px-6 py-16 text-center text-[13px] text-ink-3"
    >
      加载中…
    </div>
    <div
      v-else-if="loadErr"
      class="card px-6 py-10 text-center"
    >
      <p class="text-[13px] text-ink-3">
        {{ loadErr }}
      </p>
      <div class="mt-3 flex justify-center gap-2">
        <button
          class="btn sm"
          @click="load"
        >
          重试
        </button>
        <RouterLink
          class="btn ghost sm"
          to="/personnel"
        >
          返回花名册
        </RouterLink>
      </div>
    </div>

    <div
      v-else-if="detail && employee"
      class="flex flex-col gap-4"
    >
      <!-- 头卡 (PageHeader 收编 2026-11-05): 返回/姓名/状态徽标/编辑, 视觉与全站页头归一 -->
      <PageHeader
        :title="employee.empName"
        back="/personnel"
        :subtitle="subLine"
      >
        <template #title-side>
          <span
            class="badge"
            :class="statusBadge"
          >{{ employee.workStatusText }}</span>
          <span class="badge mute">{{ employee.workTypeText || '用工性质未设置' }}</span>
        </template>
      </PageHeader>

      <!-- 页面动作行 (刀5: ToolRow 退役换 div 壳, 全域唯一权限 v-if 原样) -->
      <div class="mb-4 flex flex-wrap items-center gap-2">
        <div class="ml-auto flex flex-wrap items-center gap-2">
          <button
            v-if="acts?.edit"
            class="btn primary sm shrink-0"
            @click="editOpen = true"
          >
            编辑主档
          </button>
        </div>
      </div>

      <!-- 快览条 (企微 PDF: 岗位路径/联系/工卡一行速览) -->
      <div
        v-show="activeTab === 'overview'"
        class="card flex flex-wrap items-center gap-x-6 gap-y-1.5 px-5 py-3 text-[12.5px]"
      >
        <span><span class="text-ink-3">部门 </span><span class="font-semibold text-ink">{{ employee.departmentName || '—' }}</span></span>
        <span><span class="text-ink-3">岗位 </span><span class="font-semibold text-ink">{{ detail.jobPositionName || employee.positionName || '—' }}</span></span>
        <span><span class="text-ink-3">手机 </span><span class="font-semibold text-ink">{{ employee.mobile || '—' }}</span></span>
        <span><span class="text-ink-3">工号 </span><span class="font-semibold text-ink">{{ employee.empNo || '—' }}</span></span>
        <span><span class="text-ink-3">帐号 </span><span class="font-semibold text-ink">{{ detail.account || '—' }}</span></span>
        <span><span class="text-ink-3">座位号 </span><span class="font-semibold text-ink">{{ detail.seatNo || '—' }}</span></span>
      </div>

      <!-- 基本信息 -->
      <section
        v-show="activeTab === 'overview'"
        class="card p-4"
      >
        <h3 class="mb-2 text-[13px] font-bold text-ink">
          基本信息
        </h3>
        <KvGrid :rows="baseRows" />
      </section>

      <!-- 任职信息 -->
      <section
        v-show="activeTab === 'overview'"
        class="card p-4"
      >
        <div class="mb-2 flex items-center justify-between">
          <h3 class="text-[13px] font-bold text-ink">
            任职信息
          </h3>
          <button
            v-if="acts?.edit"
            class="btn ghost sm"
            @click="detail?.boundUserId ? confirmAccountUnbind() : (acctOpen = true)"
          >
            {{ detail?.boundUserId ? '解除绑定' : '绑定登录账号' }}
          </button>
        </div>
        <KvGrid :rows="jobRows" />
      </section>

      <!-- 四类同构子表 (教育/工作/紧急联系人/家庭成员) — 抽出为子组件, 事件上抛 -->
      <div v-show="activeTab === 'records'">
        <PersonnelDetailSubTables
          :detail="detail"
          @add="openSubAdd"
          @edit="openSubEdit"
          @del="askDelete"
        />
      </div>

      <!-- 材料附件 (ListPane 一卡无筛选; 材料类型 + 上传钮住列表上方紧凑纯钮行) -->
      <section
        v-show="activeTab === 'attachments'"
        class="space-y-2"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h3 class="text-[13px] font-bold text-ink">
            材料附件
          </h3>
          <div class="flex items-center gap-2">
            <OaSelect
              class="iw-s"
              size="sm"
              :options="attBizTypeOpts"
              :model-value="String(attBizType)"
              @update:model-value="onAttBizType"
            />
            <button
              class="btn xs"
              :disabled="attBusy"
              @click="pickAttachment"
            >
              <Upload class="mr-0.5 h-3 w-3" />{{ attBusy ? '上传中…' : '上传材料' }}
            </button>
          </div>
        </div>
        <p class="text-[11.5px] text-ink-3">
          支持图片 / pdf / office 文档，单个不超过 10MB
        </p>
        <input
          ref="fileInput"
          type="file"
          class="hidden"
          @change="onAttachmentPicked"
        >
        <ListPane
          v-model:page="attPage"
          v-model:page-size="attSize"
          :header-filter="false"
          :cols="attachCols"
          :rows="detail.attachments"
          :row-key="attIdOf"
          empty-text="暂无材料附件"
          @act="onAttachAct"
        />
      </section>

      <!-- 合同摘要 (只读; ListPane 一卡无筛选, 合同维护在合同管理页) -->
      <section
        v-show="activeTab === 'contracts'"
        class="space-y-2"
      >
        <h3 class="text-[13px] font-bold text-ink">
          合同摘要
        </h3>
        <ListPane
          v-model:page="conPage"
          v-model:page-size="conSize"
          :header-filter="false"
          :cols="contractCols"
          :rows="detail.contracts"
          :row-key="conIdOf"
          empty-text="该员工名下没有合同记录"
        >
          <template #cell-status="{ row }">
            <span class="badge mute">{{ row.statusText || '—' }}</span>
            <span
              v-if="row.expiring"
              class="badge warn ml-1"
            >即将到期</span>
          </template>
        </ListPane>
      </section>

      <!-- 离职记录 -->
      <section
        v-show="activeTab === 'leave'"
        class="card p-4"
      >
        <h3 class="mb-2 text-[13px] font-bold text-ink">
          离职记录
        </h3>
        <KvGrid
          v-if="detail.latestLeave"
          :rows="leaveRows"
        />
        <p
          v-else
          class="rounded-[10px] border border-dashed border-line px-4 py-4 text-center text-[12.5px] text-ink-3"
        >
          该员工从未办过离职，没有离职单
        </p>
      </section>

      <!-- 在途异动 -->
      <section
        v-show="activeTab === 'transfer'"
        class="card p-4"
      >
        <h3 class="mb-2 text-[13px] font-bold text-ink">
          异动轨迹
        </h3>
        <div
          v-if="detail.transferPending && detail.pendingTransferId"
          class="rounded-[10px] border border-line bg-panel-2 p-3"
        >
          <div class="flex flex-wrap items-center gap-2 text-[12.5px]">
            <span class="badge warn">待生效</span>
            <span class="text-ink">存在一张待生效的异动单（单号 {{ detail.pendingTransferId }}）</span>
          </div>
          <button
            class="btn primary sm mt-2"
            :disabled="transferBusy"
            @click="confirmTransfer"
          >
            {{ transferBusy ? '处理中…' : '确认调岗生效' }}
          </button>
        </div>
        <p
          v-else
          class="rounded-[10px] border border-dashed border-line px-4 py-4 text-center text-[12.5px] text-ink-3"
        >
          没有在途异动单
        </p>
      </section>
    </div>

    <!-- 主档编辑 (复用新增/编辑双形态弹窗的编辑态) -->
    <PersonnelEmployeeModal
      v-model:open="editOpen"
      :edit-row="employee"
      :edit-account="detail?.account ?? ''"
      :edit-seat-no="detail?.seatNo ?? ''"
      :edit-ages="detail?.ages ?? null"
      @saved="load"
    />

    <!-- 四类子行新增/编辑 -->
    <PersonnelSubRowDrawer
      v-model:open="subOpen"
      :kind="subKind"
      :employee-id="id"
      :row="subRow"
      @saved="load"
    />

    <!-- 登录账号绑定 (F8) -->
    <PersonnelAccountBindDrawer
      v-model:open="acctOpen"
      :employee-id="id"
      @saved="load"
    />

    <ConfirmBox
      v-if="delTarget"
      :title="`删除${SUB_ROW_LABELS[delTarget.kind]}`"
      :consequence="`将删除「${delTarget.label}」这一行。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDelete"
    />

    <ConfirmBox
      v-if="attDelTarget"
      title="删除附件"
      :consequence="`将删除「${attDelTarget.fileName}」的登记。`"
      ok-text="确认删除"
      :busy="attDelBusy"
      @close="attDelTarget = null"
      @ok="confirmAttachmentDelete"
    />
  </div>
</template>
