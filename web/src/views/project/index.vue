<script setup lang="ts">
// 项目详情 (/project/:id) — 对照 docs/shots/ref-project-detail.png 与 docs/dom/projects.md
// unit②: 头部+状态机推进/终止(带确认+留痕)+概览+维护基础信息抽屉
// unit③: 计价配置 / 供应商与量 页签(维护/新增供应商/计价明细/催办)
// unit④: 日报 / 结算申请 / 项目成员 / 变更留痕 页签(填写日报/发起结算/添加成员), 7 页签全部实装
import { computed, reactive, ref, shallowRef } from 'vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { usePaneJump } from '@/composables/usePaneJump'
import { ArrowLeft, ChevronRight, List, Pencil, Plus, RotateCcw, Trash2, X } from 'lucide-vue-next'
import { RouterLink, useRoute } from 'vue-router'
import { moneyMax as money, monthText, todayText } from '@/utils/format'
import { useDetailHeader, useDetailRail, type DetailHeaderBadge } from '@/components/detailRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { buildProjectDetailSubTabs, type ProjectDetailTabKey } from '@/views/project/projectDetailTabs'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTable from '@/components/OaTable.vue'
import Banner from '@/components/Banner.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import MasterDeleteModal from '@/components/MasterDeleteModal.vue'
import ProjPricingTab from '@/components/ProjPricingTab.vue'
import type { ProjPricingHandle } from '@/components/ProjPricingTab.vue'
import ProjPartiesTab from '@/components/ProjPartiesTab.vue'
import type { ProjPartiesHandle } from '@/components/ProjPartiesTab.vue'
import ProjDailyTab from '@/components/ProjDailyTab.vue'
import type { ProjDailyHandle } from '@/components/ProjDailyTab.vue'
import SettleRecordPanel from '@/components/SettleRecordPanel.vue'
import ProjMembersTab from '@/components/ProjMembersTab.vue'
import type { ProjMembersHandle } from '@/components/ProjMembersTab.vue'
import ProjLogsTab from '@/components/ProjLogsTab.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import BaseInternalSettlePanel, { type BaseInternalSettleHandle } from '@/components/BaseInternalSettlePanel.vue'
import BaseTasksTab from '@/views/project/BaseTasksTab.vue'
import type { BaseTasksHandle } from '@/views/project/BaseTasksTab.vue'
import ProjActionModals from '@/views/project/ProjActionModals.vue'
import ProjOverviewTab from '@/views/project/ProjOverviewTab.vue'
import ProjRecycleDrawer from '@/views/project/ProjRecycleDrawer.vue'
import { toast } from '@/stores/toast'
import { SETTLE_APPLIES, draftDelete, projPaidCash, projPaidRows, supName, type ProjPaidRow, type SettleApply } from '@/data/settles'
import { buildProjectBaseKv, PROJECT_PAID_COLS } from '@/views/project/projBaseKv'
import { CUSTOMER_DANGLING, NO_PRICING_NOTICE, PROJECTS, TERMINATED, advanceProject, ensureProjectsBoot, fetchProjectRow, nextState, terminateProject, type ProjState, type Project } from '@/data/projects'
import { PROJECT_BADGE, canAdvanceEdge, canRecycleEdge, recycleTimesThisMonth } from '@/biz/proj'
import { projSettleLocked, SETTLE_DRAFT, settleLockReason } from '@/biz/settle'
import { terminalProjConfirmText } from '@/biz/settleBatch'
import { DAILY_ALL_NAME, dailyRows, isDailyAll } from '@/biz/daily'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { applyMasterDelete } from '@/data/masterDelete'
const route = useRoute()
const auth = useAuthStore() // P2 按钮闸: 写按钮按后端写端点挂的权限点判可见, 配错了不再照显 (点了才 403)
const tick = ref(0) // 状态推进/维护保存后重算派生数据
const tab = shallowRef<ProjectDetailTabKey>('overview')

// 首屏双轨 (读模型 K2): 内存有该行 → computed 立即渲染 (0 等待不变), 同时后台发详情单行端点
// 重取 → applyProjectRow 定点重注 (照写后重注同路径), 失败静默 —— 刷新是锦上添花, 旧数据照显示;
// boot 兜底保留: 直开详情 (F5/外链) 内存无行时先走全量换水, 警示条重试同路 (L23)
function reloadProject(): void {
  const id = String(route.params.id)
  if (PROJECTS.some((x) => x.id === id)) {
    void fetchProjectRow(id).then(() => { tick.value += 1 }).catch(() => {})
  }
  void ensureProjectsBoot().then(() => { tick.value += 1 })
}

// KeepAlive 刀1: 重拉挪 activated(每次露面重算 tick+滚动随签存/恢复), 首启不双请求;
// 本页签 key=fullPath, 换记录即新实例, 不存在复用实例换 id 的问题
useKeepAliveRefresh(reloadProject)

const p = computed(() => {
  void tick.value
  const v = PROJECTS.find((x) => x.id === String(route.params.id))
  // 返回浅拷贝: 变异原始对象后 tick++ 时, 下游 computed(next 等)才会判定值已变而重算
  return v ? ({ ...v } as Project) : undefined
})

function raw(): Project | undefined {
  return PROJECTS.find((x) => x.id === String(route.params.id))
}
/** 删除审批在途 (V327): 主档+子表全锁, 页头标「删除审核中」 */
const delPending = computed(() => Boolean(p.value?.deletePending))
const deleteOpen = shallowRef(false)
/** 删除申请已提交: 重拉项目行拿到 deletePending 锁态 */
function onDeleteSubmitted(): void {
  tick.value += 1
  reloadProject()
}
function submitDelete(id: string, reason: string): Promise<void> {
  return applyMasterDelete('project', id, reason)
}
const dailyDays = computed(() => (p.value ? dailyRows(p.value).length : 0))
const settleCount = computed(() => (p.value ? SETTLE_APPLIES.filter((a) => a.proj === p.value!.id).length : 0))

// 未配价提示条两态 (J3→环节闸定案 6, 2026-10-18): 两态互斥 (无环节必然无计价行, 后端闸已保证),
// stages 空优先判无环节态; 两态按钮都直接打开维护抽屉 (J3 的跳页签机制已退役) ——
// 环节与计价同在一张抽屉里配, 勾环节不连带生成计价行, 配好保存后自动消失
const noStages = computed(() => p.value !== undefined && p.value.stages.length === 0)
const noPricing = computed(() => p.value?.pricing.length === 0)

// —— 头部口径 (B3 断奶: 吃行内 customerName, 缺格回落简称 —— pm 档 customerName 被 HIDE 时
// 显示可读简称, 即用户裁决「PM 只能看简称」的详情闭环; 原「全称（代号）」join 拼装退役) ——
const custFull = computed(() => {
  const v = p.value
  if (!v || !v.customer || CUSTOMER_DANGLING.has(v.id)) return ''
  return v.customerName || v.customerShort || ''
})

// 基础信息 kv (B6 展示统一: KvGrid 样板位, 刀⑤按附录清单铺全站) —— 键序照 SRC ProjectDetail.vue:419-432
// baseKv: 无内部成员行, 三组多人走 projPms/projBizOwners/projAssistants; fallback 文案与计算逻辑原样保留
// 消费方 = 概览签 (ProjOverviewTab 的 KvSection), 故本页不再 import KvGrid
const baseKv = computed(() => (p.value ? buildProjectBaseKv(p.value, custFull.value) : []))
const next = computed(() => (p.value ? nextState(p.value.state) : ''))

/** 状态徽标色档 (PROJECT_BADGE 单源, 试标中无档 = 灰牌) */
function stateClass(s: string): string {
  return PROJECT_BADGE[s as ProjState] || 'plain'
}
/** 点位 = 后端端点挂点 (ProjectController): 前端按当前态对应边点纯映射只管 UX; 终止恰 status.exec */
const canAdvance = computed(() => (p.value ? canAdvanceEdge(p.value.state, auth.hasPoint) : false))
const canTerminate = computed(() => auth.hasPoint(PT['status.exec']))
/** 逆流转钮显隐: 已收款 且 持 status.recycle (与后端 @RequiresPoint 同点) */
const canRecycle = computed(() => (p.value ? canRecycleEdge(p.value.state, auth.hasPoint) : false))
const recycleTimes = computed(() => (p.value ? recycleTimesThisMonth(p.value.logs, monthText()) : 0))

// —— 概览数字卡下钻 (样式统一刀3 概览=看板): 跳签单源 usePaneJump; 本页各签无筛选字段, 补丁恒空 ——
const overviewFilters = reactive<Record<string, string | string[]>>({})
const { jump } = usePaneJump({ pane: tab, filters: overviewFilters })

// —— 概览: 今日日报摘要 (概览签不再放日报内容, 摘要挂「日报」签顶部) ——
const todayStr = todayText()
const todayDaily = computed(() => p.value?.daily?.filter((d) => d.date === todayStr) ?? [])
/** 日报行的供应商展示名: DAILY_ALL 是「汇总填写」哨兵, 不是一家供应商 (SRC ProjectDetail 同口径) */
function supLabel(sid: string): string {
  return isDailyAll(sid) ? DAILY_ALL_NAME : supName(sid)
}

// 已付(现金): 结算链专用口径——「支付成功」结算单按下挂申请归属本项目; 毛利仍走应计口径
const paidCash = computed(() => (p.value ? projPaidCash(p.value.id) : 0))
const paidOpen = ref(false)
const paidRows = computed(() => {
  void tick.value
  return p.value ? projPaidRows(p.value.id) : []
})
// 已付明细表 OaTable (刀4): 抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后带统一分页 (批2 详情子表先例);
// 合计仍走抽屉 #footer (金额按全量算, 不随翻页变), 原表无空态行迁后得壳标准空态词面 (批3 客户列表先例)
const paidPage = shallowRef(1)
const paidPageSize = shallowRef(20)
const paidCols = PROJECT_PAID_COLS

// —— 状态推进 / 终止 ——
// 点位 = 后端端点挂点 (ProjectController): /advance 双层 —— 后端逐边细闸在先 (gateEdge, 刀1),
// 前端按当前态对应边点纯映射只管 UX (刀4, PROJ_EDGE_POINT 同构); /terminate 恰 status.exec、/update 恰 project.stages
// 2026-11-01 巨页续拆: canAdvance/canTerminate 与头部钮随 ProjDetailHeader 抽出, 确认弹窗与写逻辑留父
const canMaintain = computed(() => auth.hasPoint(PT['project.stages']))
const advanceOpen = ref(false)
const terminateOpen = ref(false)
const termReason = ref('')
const termErr = ref('')
const advBusy = ref(false)
const advErr = ref('')
const termBusy = ref(false)
const recycleOpen = ref(false)
const { isDirty: termDirty } = useFormDirty(() => ({ reason: termReason.value }), () => terminateOpen.value && !!p.value)

async function confirmAdvance(): Promise<void> {
  const v = raw()
  if (!v || advBusy.value) return
  advBusy.value = true
  advErr.value = ''
  try {
    await advanceProject(v.id, '项目负责人手动执行')
    advanceOpen.value = false
    tick.value += 1
    toast('已推进到下一节点')
  } catch (e) {
    advErr.value = e instanceof Error ? e.message : String(e)
    toast(advErr.value, 'err')
  } finally {
    advBusy.value = false
  }
}
async function confirmTerminate(): Promise<void> {
  const v = raw()
  if (!v || termBusy.value) return
  termErr.value = ''
  if (!termReason.value.trim()) {
    termErr.value = '终止原因为必填'
    toast(termErr.value, 'err')
    return
  }
  termBusy.value = true
  try {
    await terminateProject(v.id, termReason.value)
    terminateOpen.value = false
    termReason.value = ''
    termErr.value = ''
    tick.value += 1
    toast('项目已终止')
  } catch (e) {
    termErr.value = e instanceof Error ? e.message : String(e)
    toast(termErr.value, 'err')
  } finally {
    termBusy.value = false
  }
}

// —— 维护基础信息 / 计价配置弹窗 ——
const drawerOpen = ref(false)
const drawerFocus = ref<'basic' | 'pricing'>('basic')
function openMaintain(focus: 'basic' | 'pricing'): void {
  drawerFocus.value = focus
  drawerOpen.value = true
}
function onSaved(): void {
  drawerOpen.value = false
  tick.value += 1
}

// —— unit③: 新增供应商 / 计价明细 / 催办 (F73 起催办改弹窗, BR-PRO-20) ——
const addSupOpen = ref(false)
const supplierPricingOpen = ref(false)
const supplierPricingFocusSup = ref('')
const urgeSup = ref('')
const urgeNote = ref('')
let urgeTimer: ReturnType<typeof setTimeout> | undefined

function openSupplierPricing(supId = ''): void {
  supplierPricingFocusSup.value = supId
  supplierPricingOpen.value = true
}
function closeSupplierPricing(): void {
  supplierPricingOpen.value = false
  supplierPricingFocusSup.value = ''
}
function onAddSaved(): void {
  addSupOpen.value = false
  tick.value += 1
}
function onPricingSaved(): void {
  supplierPricingOpen.value = false
  supplierPricingFocusSup.value = ''
  tick.value += 1
}
function onUrgeSaved(count: number): void {
  urgeSup.value = ''
  tick.value += 1
  urgeNote.value = `催办已发送给 ${count} 个账号，记录已留痕`
  clearTimeout(urgeTimer)
  urgeTimer = setTimeout(() => { urgeNote.value = '' }, 3000)
}

// —— unit④: 填写日报 / 发起结算 / 成员 ——
// 0924-01 起填写入口只在「日报」页签 (供应商行「填日报」已删); 「补填 / 修改」带日期打开
// 刀2c: 面板卡头退役, 「填写日报」钮上提本页页头 #tab-actions, 经面板把手 fill 转发回 openDaily
const dailyTabRef = shallowRef<ProjDailyHandle | null>(null)
// 刀2c 切片2: parties/pricing/members/basetasks 四签卡头动作同规上提页头 (把手只挪按钮宿主, 事件流零改动)
const partiesTabRef = shallowRef<ProjPartiesHandle | null>(null)
const pricingTabRef = shallowRef<ProjPricingHandle | null>(null)
const membersTabRef = shallowRef<ProjMembersHandle | null>(null)
const baseTasksRef = shallowRef<BaseTasksHandle | null>(null)
const baseInternalSettleRef = shallowRef<BaseInternalSettleHandle | null>(null)
const baseTaskMode = shallowRef<'operating' | 'legacy'>('operating')
const canCreateOperatingTask = computed(() =>
  auth.hasAnyPoint([
    PT['baseoperating.task'],
    PT['project.party'],
    PT['project.price'],
    PT['basetask.manage'],
  ]),
)
const canOpenInternalSettle = computed(() =>
  auth.hasAnyPoint([
    PT['baseoperating.task'],
    PT['project.price'],
    PT['project.party'],
    PT['settle.apply'],
    PT['settle.bizApprove'],
  ]),
)
const dailyOpen = ref(false)
const dailyDate = ref('')
const settleSup = ref<string | null>(null)
// 未配价三入口闸 (T5, 2026-10-20): 与后端 requireSelfRows (PRJ-0033) 同判据, pricing 空 = 点击只
// toast 引导不开流程 (按钮保持可点不禁用); 拦在父级接线处 —— project.pricing 只在本页作用域
function requirePricing(): boolean {
  if (!noPricing.value) return true
  toast(NO_PRICING_NOTICE, 'err')
  return false
}
function onAddSup(): void {
  if (requirePricing()) addSupOpen.value = true
}
const pendingSettleSup = ref<string | null>(null)
function openSettle(sup: string): void {
  if (!requirePricing()) return
  if (settleLocked.value) {
    pendingSettleSup.value = sup
    return
  }
  settleSup.value = sup
}
function confirmOpenSettle(): void {
  const sup = pendingSettleSup.value
  pendingSettleSup.value = null
  if (sup !== null) settleSup.value = sup
}
function openDaily(date?: string): void {
  if (!requirePricing()) return
  dailyDate.value = date || ''
  dailyOpen.value = true
}
function onDailySaved(): void {
  dailyOpen.value = false
  tick.value += 1
}
/** 结算申请列表 (SettleRecordPanel 共用, V236 刀③) 的编辑入口交回本页开表单: 单张已回退沿用原单条目形态 (exist);
 *  多家已回退走整批重提、草稿批「编辑」带整批草稿 (batch, 后者 drafts=true: 单张草稿也不走 exist) */
const settleEdit = ref<SettleApply | null>(null)
const settleEditBatch = ref<SettleApply[] | null>(null)
function openSettleEdit(rows: SettleApply[], drafts = false): void {
  settleEdit.value = !drafts && rows.length === 1 ? (rows[0] ?? null) : null
  settleEditBatch.value = drafts || rows.length > 1 ? rows : null
}
const settleFormOpen = computed(() => settleSup.value !== null || settleEdit.value !== null || settleEditBatch.value !== null)
function closeSettleForm(): void {
  settleSup.value = null
  settleEdit.value = null
  settleEditBatch.value = null
}
async function onSettleSaved(): Promise<void> {
  // 只有编辑草稿批才删旧批 (表单已 create-batch 立新批, 两步保存; 失败 toast, 旧批留着可手删); 已回退批走整批重提, 不删旧行
  const olds = settleEditBatch.value
  closeSettleForm()
  if (olds?.length && olds.every((r) => r.state === SETTLE_DRAFT)) {
    try {
      await draftDelete(olds)
    } catch (e) {
      toast(e instanceof Error ? e.message : String(e), 'err')
    }
  }
  tick.value += 1
}
/** 发起钮封锁 (BR-STL-11): 已终止/已完结不能新发起, 在途的照常走完 —— 横幅与钮 title 同一句 */
const settleLocked = computed(() => projSettleLocked(p.value))
const settleLockWhy = computed(() => settleLockReason(p.value))

useDetailHeader(computed(() => {
  const v = p.value
  if (!v) return null
  const badges: DetailHeaderBadge[] = [{ label: v.state, tone: stateClass(v.state) }]
  if (delPending.value) badges.push({ label: '删除审核中', tone: 'warn' })
  return { title: v.name, backTo: '/projects', badges }
}))

useDetailRail(computed(() => ({
  items: buildProjectDetailSubTabs(dailyDays.value, settleCount.value),
  activeKey: tab.value,
  onSelect: (k: string) => { tab.value = k as ProjectDetailTabKey },
})))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const v = p.value
  if (!v) return []
  const items: TopbarActionItem[] = []
  const t = tab.value
  // 栏目专属主动作（随栏目切换直显）
  if (t === 'daily' && auth.hasPoint(PT['project.daily'])) {
    items.push({ id: 'tab-fill-daily', label: '填写日报', icon: Plus, primary: true, disabled: delPending.value || !v.parties.length, onClick: () => dailyTabRef.value?.fill() })
  } else if (t === 'parties' && auth.hasPoint(PT['project.party'])) {
    items.push({ id: 'tab-add-supplier', label: '新增供应商', icon: Plus, primary: true, disabled: delPending.value, onClick: () => partiesTabRef.value?.addSupplier() })
  } else if (t === 'basetasks' && baseTaskMode.value === 'operating' && canCreateOperatingTask.value) {
    items.push({ id: 'tab-new-operating-task', label: '新建基地经营任务', icon: Plus, primary: true, disabled: delPending.value, onClick: () => baseTasksRef.value?.openOperatingCreate() })
  } else if (t === 'basetasks' && baseTaskMode.value === 'legacy' && auth.hasPoint(PT['basetask.manage'])) {
    items.push({ id: 'tab-handout-task', label: '下发任务给基地', icon: Plus, primary: true, disabled: delPending.value, onClick: () => baseTasksRef.value?.handOut() })
  } else if (t === 'baseInternalSettle' && canOpenInternalSettle.value) {
    items.push({ id: 'tab-internal-settle', label: '选择月份维护内部结算', icon: Plus, primary: true, disabled: delPending.value, onClick: () => { void baseInternalSettleRef.value?.openCustomPicker() } })
  } else if (t === 'members' && auth.hasPoint(PT['project.party'])) {
    items.push({ id: 'tab-add-member', label: '添加成员', icon: Plus, primary: true, disabled: delPending.value, onClick: () => membersTabRef.value?.addMember() })
  }
  // 项目详情三个高频入口在各栏目常驻顶栏（「更多」之外），各自沿用既有权限与状态校验
  if (auth.hasPoint(PT['settle.apply'])) {
    items.push({ id: 'proj-settle-apply', label: '发起结算申请', icon: Plus, pinned: true, primary: items.length === 0 || t === 'settle', disabled: delPending.value, onClick: () => openSettle('') })
  }
  if (auth.hasPoint(PT['project.price'])) {
    items.push({ id: 'proj-maintain-pricing', label: '维护计价配置', icon: Pencil, pinned: true, primary: t === 'pricing', disabled: delPending.value, onClick: () => openMaintain('pricing') })
    items.push({ id: 'proj-supplier-pricing', label: '供应商计价明细', icon: List, pinned: true, disabled: delPending.value, onClick: () => openSupplierPricing('') })
  }
  if (next.value && canAdvance.value) {
    items.push({ id: 'proj-advance', label: `推进至 ${next.value}`, icon: ChevronRight, primary: items.length === 0, disabled: delPending.value, onClick: () => { advanceOpen.value = true } })
  }
  if (canRecycle.value) {
    items.push({ id: 'proj-recycle', label: '回到执行中', icon: RotateCcw, primary: items.length === 0, disabled: delPending.value, onClick: () => { recycleOpen.value = true } })
  }
  if (canMaintain.value) {
    items.push({ id: 'proj-maintain', label: '维护基础信息', icon: Pencil, secondary: true, disabled: delPending.value, onClick: () => openMaintain('basic') })
  }
  if (next.value && canTerminate.value) {
    items.push({ id: 'proj-terminate', label: '终止项目', icon: X, secondary: true, disabled: delPending.value, onClick: () => { terminateOpen.value = true } })
  }
  if (auth.hasPoint(PT['project.delete']) && !delPending.value) {
    items.push({ id: 'proj-delete', label: '申请删除', icon: Trash2, secondary: true, disabled: v.state !== TERMINATED, onClick: () => { deleteOpen.value = true } })
  }
  return items
}))
</script>

<template>
  <DataLoadBanner
    tag="projects"
    :retry="reloadProject"
  />
  <div v-if="p">
    <div class="flex flex-col gap-3">
      <Banner
        v-if="delPending"
        tone="warn"
      >
        删除审核中：该项目及计价/日报/成员等子表已锁定，暂不可修改
      </Banner>
      <!-- 未配价提示条两态 (J3→环节闸定案 6; banner-pos §14 归位 2026-11-16): PageTabs 默认槽第一子
           (签行下、一切工具行之上), 形态走 Banner 展示件; 无环节态优先 (互斥), 两态按钮都开维护抽屉 -->
      <Banner
        v-if="noStages"
        tone="warn"
      >
        项目尚未选择环节，暂不能配置计价
        <template #actions>
          <button
            class="btn xs"
            type="button"
            @click="openMaintain('pricing')"
          >
            去勾选环节
          </button>
        </template>
      </Banner>
      <Banner
        v-else-if="noPricing"
        tone="warn"
      >
        {{ NO_PRICING_NOTICE }}
        <template #actions>
          <button
            class="btn xs"
            type="button"
            @click="openMaintain('pricing')"
          >
            去补录
          </button>
        </template>
      </Banner>

      <!-- 概览 (样式统一刀3 概览=看板): 数字行 + [图表卡 ↦ 信息卡]; 今日日报归「日报」签 -->
      <ProjOverviewTab
        v-if="tab === 'overview'"
        :project="p"
        :base-kv="baseKv"
        :paid-count="paidRows.length"
        :paid-cash="paidCash"
        @pick="jump"
        @paid="paidOpen = true"
      />

      <!-- 日报 (unit④): 今日日报摘要挂签首 (原概览签第三张卡并入, 日报单源不破) -->
      <div
        v-else-if="tab === 'daily'"
        class="flex flex-col gap-4"
      >
        <div class="card card-pad">
          <div class="flex items-baseline justify-between gap-4">
            <span class="block text-[13.5px] font-bold text-ink">今日日报</span>
            <span class="text-[12.5px] text-ink-3">{{ todayStr }}（当天）· 日产量 / 合格率 / 投产人力</span>
          </div>
          <template v-if="todayDaily.length">
            <div
              v-for="(d, i) in todayDaily"
              :key="i"
              class="mt-3 text-[13px] text-ink-2"
            >
              {{ supLabel(d.sup) }} · {{ d.items.map((x) => `${x.type} ${x.qty}${x.unit}`).join(' · ') }}
            </div>
          </template>
          <div
            v-else
            class="mt-3 text-[13px] font-semibold text-ink-2"
          >
            今天还没有日报
          </div>
        </div>
        <ProjDailyTab
          ref="dailyTabRef"
          :project="p"
          @fill="openDaily"
        />
      </div>

      <!-- 计价配置 (unit③) -->
      <ProjPricingTab
        v-else-if="tab === 'pricing'"
        ref="pricingTabRef"
        :project="p"
        @maintain="openMaintain('pricing')"
        @saved="tick++"
      />

      <!-- 供应商与量 (unit③) -->
      <div v-else-if="tab === 'parties'">
        <ProjPartiesTab
          ref="partiesTabRef"
          :project="p"
          @add="onAddSup"
          @urge="urgeSup = $event"
          @pricing="openSupplierPricing($event)"
          @settle="openSettle"
          @saved="tick++"
        />
        <div
          v-if="urgeNote"
          class="mt-2 text-[12.5px] font-semibold text-up"
        >
          {{ urgeNote }}
        </div>
      </div>

      <!-- 基地任务 (V219 基地开支统计): 下发/执行独立子域, 项目侧只管下发与结束 -->
      <BaseTasksTab
        v-else-if="tab === 'basetasks'"
        ref="baseTasksRef"
        v-model:mode="baseTaskMode"
        :project-code="String(route.params.id ?? '')"
        hide-inline-actions
      />

      <!-- 基地内部结算 (V459 ticket 05): 项目侧维护本项目关联基地内部结算月单 -->
      <BaseInternalSettlePanel
        v-else-if="tab === 'baseInternalSettle'"
        ref="baseInternalSettleRef"
        :project-code="String(route.params.id ?? '')"
        hide-inline-action
      />

      <!-- 结算申请 (unit④): V236 刀③ 起与结算管理共用 SettleRecordPanel (project prop 内置项目筛选),
         裸列表 ProjSettleTab 退役; 页头留项目详情独有的发起钮与封锁横幅 (BR-STL-11) -->
      <div
        v-else-if="tab === 'settle'"
        class="flex flex-col gap-4"
      >
        <!-- 发起结算申请钮已上提页头签级槽 (刀2b); 封锁条 (BR-STL-11) 仍是签内容内的 Banner -->
        <Banner
          v-if="settleLocked"
          tone="warn"
        >
          {{ settleLockWhy }}
        </Banner>
        <SettleRecordPanel
          :project="p"
          @edit="openSettleEdit"
          @edit-batch="openSettleEdit($event, true)"
        />
      </div>

      <!-- 项目成员 (unit④) -->
      <ProjMembersTab
        v-else-if="tab === 'members'"
        ref="membersTabRef"
        :project="p"
        @saved="tick++"
      />

      <!-- 变更留痕 (unit④) -->
      <ProjLogsTab
        v-else-if="tab === 'logs'"
        :project="p"
      />
    </div>

    <!-- 推进确认 (K2: 自绘居中壳收编 ConfirmBox, 三段后果走默认 slot) -->
    <ConfirmBox
      v-if="advanceOpen && p && next"
      :title="`推进状态：${p.state} → ${next}`"
      ok-text="确认推进"
      cancel-text="取消"
      :busy="advBusy"
      @close="advanceOpen = false"
      @ok="confirmAdvance"
    >
      <div class="mt-3 space-y-2 text-[13px] leading-[1.7] text-ink-2">
        <p>推进后本项目进入「{{ next }}」。</p>
      </div>
      <span
        v-if="advErr"
        class="mt-2 block text-[12.5px] font-semibold text-down"
      >{{ advErr }}</span>
    </ConfirmBox>

    <!-- 逆流转 (已收款 → 执行中): 原因必填有输入 → sm 抽屉 (页面私有件) -->
    <ProjRecycleDrawer
      v-model:open="recycleOpen"
      :project="p"
      :times="recycleTimes"
      @saved="tick += 1"
    />

    <!-- 终止确认 (2026-11-16 表单弹窗 Drawer 化: 终止原因必填有输入 → sm; 标题·后果·按钮与校验语义 1:1 K4) -->
    <Drawer
      v-if="terminateOpen && p"
      :open="true"
      size="sm"
      :title="`推进状态：${p.state} → 已终止`"
      :dirty="termDirty"
      :busy="termBusy"
      @close="terminateOpen = false"
    >
      <OaModalCard>
        <div class="space-y-2 text-[13px] leading-[1.7] text-ink-2">
          <p>项目将被标记为「已终止」，不可再推进。</p>
        </div>
        <OaFormField
          class="mt-4"
          label="终止原因"
          required
          :error="termErr"
        >
          <OaTextarea
            v-model="termReason"
            placeholder="后续对账、结算都要靠它解释这个项目为什么停在这儿"
          />
        </OaFormField>
      </OaModalCard>
      <template #footer-hint>
        <span
          v-if="termErr"
          class="text-[12.5px] font-semibold text-down"
        >{{ termErr }}</span>
      </template>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="terminateOpen = false"
          >
            <X class="h-[14px] w-[14px]" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="termBusy"
            @click="confirmTerminate"
          >
            <X class="h-[14px] w-[14px]" /> 确认终止
          </button>
        </div>
      </template>
    </Drawer>

    <ProjActionModals
      :project="p"
      :drawer-open="drawerOpen"
      :drawer-focus="drawerFocus"
      :add-sup-open="addSupOpen"
      :supplier-pricing-open="supplierPricingOpen"
      :supplier-pricing-focus-sup="supplierPricingFocusSup"
      :daily-open="dailyOpen"
      :daily-date="dailyDate"
      :urge-sup="urgeSup"
      :settle-form-open="settleFormOpen"
      :settle-sup="settleSup"
      :settle-edit="settleEdit"
      :settle-edit-batch="settleEditBatch"
      @close-drawer="drawerOpen = false"
      @saved-drawer="onSaved"
      @close-add-sup="addSupOpen = false"
      @saved-add-sup="onAddSaved"
      @close-pricing="closeSupplierPricing"
      @saved-pricing="onPricingSaved"
      @close-daily="dailyOpen = false"
      @saved-daily="onDailySaved"
      @close-urge="urgeSup = ''"
      @saved-urge="onUrgeSaved"
      @close-settle="closeSettleForm"
      @saved-settle="onSettleSaved"
    />

    <!-- 已付(现金)明细: 「支付成功」结算单按下挂申请归属 (K8: 自绘居中壳收编 Drawer lg, 合计+关闭进 #footer) -->
    <Drawer
      :open="paidOpen"
      title="已付（现金）明细"
      size="lg"
      @close="paidOpen = false"
    >
      <OaTable
        v-model:page="paidPage"
        v-model:page-size="paidPageSize"
        :cap="false"
        class="mt-4"
        :cols="paidCols"
        :rows="paidRows"
        :row-key="(r: ProjPaidRow) => r.billId"
        empty-text="本项目还没有支付成功的结算单"
      />
      <template #footer>
        <div class="flex items-center justify-between">
          <span class="text-[13px] text-ink-3">合计 <b class="num text-ink">{{ money(paidCash) }}</b> 元</span>
          <button
            class="btn"
            @click="paidOpen = false"
          >
            <X class="h-[14px] w-[14px]" /> 关闭
          </button>
        </div>
      </template>
    </Drawer>

    <MasterDeleteModal
      v-model:open="deleteOpen"
      kind-label="项目"
      :target-id="p.id"
      :target-name="p.name"
      :submit-fn="submitDelete"
      @submitted="onDeleteSubmitted"
    />
    <ConfirmBox
      v-if="pendingSettleSup !== null"
      title="项目状态确认"
      :consequence="terminalProjConfirmText(p.name, p.state)"
      ok-text="确认继续"
      cancel-text="取消"
      @close="pendingSettleSup = null"
      @ok="confirmOpenSettle"
    />
  </div>
  <div
    v-else
    class="card card-pad text-center"
  >
    <div class="text-[13.5px] font-semibold text-ink">
      找不到项目 {{ route.params.id }}
    </div>
    <RouterLink
      to="/projects"
      class="btn mt-4 inline-flex"
    >
      <ArrowLeft class="h-[14px] w-[14px]" /> 返回项目列表
    </RouterLink>
  </div>
</template>
