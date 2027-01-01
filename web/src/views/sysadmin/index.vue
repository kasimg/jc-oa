<script setup lang="ts">
// 系统管理 — 对照 docs/shots/sync/sync-ref-sysadmin*.png 与 docs/sync/diff-R09-system.md §二
// 有意偏离: 「企业微信」页签不做 (随人事域裁剪, 见 AGENTS.md); 原站 TABS 5 项去此一项落 4 项
// M1 菜单合并: /system 页退役,其 字典/渠道/标签/消息模板/数据管理 五页签整块搬入 (页签组件化,
// 容器变更行为零变化); 三个注水页签(权限矩阵装饰/固定流程总览/动态字段)随页退役不入
// F120 账号页签: 表底分页 12/页 (SRC DataTable :432) + 状态 badge 停用优先且灰牌 (:449-452) +
// KPI 角色数只计启用 (:196) + 停/启用 ConfirmBox 后果文案 (:818-823) + users 页签尾注 (:462-466)
// 双轨 (契约 docs/api-contracts/auth.md §3): 数组源是 data/sysadmin 的 reactive 单例,
// 视图不再持有本地副本; API 轨预取完成后原地回灌 → computed 自然重算, 读仍是同步的。
import { computed, onMounted, ref, shallowRef } from 'vue'
import {
  AlertTriangle, AppWindow, BookOpen, Calculator, Clock, KeyRound, Mail, MapPin, Menu, Plus, Radio, ShieldCheck, Users, X,
} from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useSubTabs } from '@/components/subTabsBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import SysAccountTab from '@/components/SysAccountTab.vue'
import SysAccountDrawer from '@/components/SysAccountDrawer.vue'
import BaseUserScopeDrawer from '@/components/BaseUserScopeDrawer.vue'
import SysUserDataScopeDrawer from '@/components/SysUserDataScopeDrawer.vue'
import SysRoleModal from '@/components/SysRoleModal.vue'
import SysMenuTab from '@/components/SysMenuTab.vue'
import SysPermPanel from '@/components/SysPermPanel.vue'
import SysDictTab from '@/components/SysDictTab.vue'
import SysChannelTab from '@/components/SysChannelTab.vue'
import SysMsgTplTab from '@/components/SysMsgTplTab.vue'
import SysAppsTab from '@/components/SysAppsTab.vue'
import SysCheckinSimTab from '@/components/SysCheckinSimTab.vue'
import SysJobTab from '@/components/SysJobTab.vue'
import SysPricingConfigTab from '@/components/SysPricingConfigTab.vue'
import { syncSystemFromApi } from '@/data/system'
import { useFormDirty } from '@/composables/useFormDirty'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  baseLabel,
  deleteRole,
  ensureSysadmin,
  resetAccountPassword,
  SYS_BASES,
  SYS_ROLES,
  toggleAccount,
  toggleRole,
  type SysAccount,
  type SysBase,
  type SysRole,
} from '@/data/sysadmin'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

// 页签 9→7 (2026-11-04): 「角色权限配置」独立页签裁撤 —— 角色行内「权限配置」抽屉 (SysPermPanel)
// 收编字段权限子页签成唯一入口; 「标签管理」裁撤 —— 项目标签在字典管理 tagVals 行内直弹维护抽屉
// 页签 7→8 (2026-11-05): 「应用管理」并入 —— /apps 独立入口退役, 应用目录 (SysAppsTab) 成第 8 签
// 页签 8→9 (2026-11-05): 「打卡模拟」并入 (V218 打卡模拟刀, 临时功能 —— 真实 App 打卡对接完成后
//   随后端 /api/attendance/simulate/* 一刀删除, 删除预案见 docs/归档/任务计划-打卡模拟-2026-11-05.md)
// 页签 9→8 (2026-11-07 假入口清账): 「数据管理」下线 —— 备份/恢复/清空/一键重置四动作纯前端演示,
//   点确认什么都不删也不备份 (无后端端点); 入口只是本页 TABS 常量, 不受菜单点/角色种子控制, 不动库
// 页签 8→9 (2026-11-14 定时任务刀): 「定时任务」进第 9 位 —— 任务开关/cron/参数/手动执行/执行历史
// 页签 9→10 (环节计价配置大改刀②): 「环节计价」进第 10 位 —— 客户环节字典/因子池/组合模板库三块维护;
//   权限点复用字典管理点 dict (后端配置面写端点同挂该点, 本页签模板层不判权限, 写入口按 hasPoint 显隐)
const TABS = [
  { key: 'accounts', label: '系统账号' },
  { key: 'roles', label: '角色维护' },
  { key: 'menus', label: '菜单管理' },
  { key: 'dicts', label: '字典管理' },
  { key: 'channels', label: '渠道管理' },
  { key: 'msgtpls', label: '消息模板' },
  { key: 'apps', label: '应用管理' },
  { key: 'checkinsim', label: '打卡模拟' },
  { key: 'jobs', label: '定时任务' },
  { key: 'pricing', label: '环节计价' },
] as const
type TabKey = typeof TABS[number]['key']
const active = shallowRef<TabKey>('accounts')
// P2 按钮闸 (刀5-F2): 逐族对 seed 树点 —— 账号=user.manage / 角色=role / 字典=dict / 渠道=channel。
// 标签维护随「标签管理」页签裁撤收进字典 tagVals 行, 闸口径从树点 tag 收敛到 dict (与 /system/tagSave
// 的 writeAcl 点一致); writeAcl 对照: 本区写端点挂 system:user:* / system:role:* / dict / channel,
// system:* 系若依轨专用点、树点与 /me 的 can 均无 (仅 admin 基线写闸恒真), 故前端取树点族名 ——
// 非 admin 持族点而写闸拒绝只错 UX 不出洞 (后端更严)。mock 轨 can 非数组恒放行不破。
const auth = useAuthStore()
const roleKw = ref('')

// 预取失败只 console.warn + 保留 mock (模块作用域已发第一枪, 这里 await 同一 Promise 以便落行内文案)
onMounted(() => {
  ensureSysadmin().catch((err: unknown) => {
    console.warn('[auth] /sysadmin 预取失败:', err)
  })
})

// 系统配置域 bootstrap 回灌 (字典/渠道/标签/打款/时机): 失败横幅回显, 各页签自挂同一单飞 Promise 换水
const syncErr = ref('')
onMounted(async () => {
  try {
    await syncSystemFromApi()
    syncErr.value = ''
  } catch (e) {
    syncErr.value = `接口数据未就绪：${e instanceof Error ? e.message : String(e)}`
  }
})

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走上面两个 onMounted 原路
// (裸 mount 测试 sysadmin-f120/f121 钉住该链), 这里跳过首挂; 再露面重跑两路 —— 角色树单飞重试
// + 系统配置域回灌 (错误横幅口径不变), 各页签面板自挂数据随换水见新
let sysSeen = false
useKeepAliveRefresh(() => {
  if (!sysSeen) {
    sysSeen = true
    return
  }
  ensureSysadmin().catch((err: unknown) => {
    console.warn('[auth] /sysadmin 预取失败:', err)
  })
  void (async () => {
    try {
      await syncSystemFromApi()
      syncErr.value = ''
    } catch (e) {
      syncErr.value = `接口数据未就绪：${e instanceof Error ? e.message : String(e)}`
    }
  })()
})

// 页头两钮落各自页签内 (弹窗状态住在页签组件里), 经 ref 打开
const dictTab = ref<InstanceType<typeof SysDictTab> | null>(null)
const channelTab = ref<InstanceType<typeof SysChannelTab> | null>(null)

// —— 系统账号页签 (2026-11-01 巨页续拆整拆 SysAccountTab): 工具栏筛选/分页/KPI 与行操作钮随迁,
// 行操作四动作经 emit 回父开浮层; 页头「新建内部账号」钮 (sysadmin-act-point 钉) 仍住本页 ——

const roles = computed(() =>
  SYS_ROLES.filter(
    (r) => !roleKw.value || r.name.includes(roleKw.value) || r.code.includes(roleKw.value),
  ),
)

// 角色表表底分页: 统一 [10,20,50] 默认 20
const rolePage = shallowRef(1)
const rolePageSize = shallowRef(20)

// 角色表 (表头合并排序筛选 + 交叉分面)
const roleActs = (r: SysRole): OaRowAct[] =>
  auth.hasPoint(PT['role'])
    ? [
        { k: 'edit', t: '编辑', icon: 'pencil' },
        { k: 'perm', t: '权限配置', icon: 'key' },
        { k: 'toggle', t: r.enabled ? '停用' : '启用', icon: r.enabled ? 'lock' : 'play', danger: r.enabled },
        ...(r.preset ? [] : ([{ k: 'del', t: '删除', icon: 'trash', danger: true }] as OaRowAct[])),
      ]
    : []
const roleCols: OaCol<SysRole>[] = [
  { key: 'name', title: '角色名称', width: 'w-[120px]', filterType: 'text', filterValue: (r) => `${r.name}（${r.code}）`, sortValue: (r) => r.name },
  { key: 'preset', title: '类型', width: 'w-[52px]', filterType: 'enum', text: (r) => (r.preset ? '预置' : '自定义'), tdClass: 'whitespace-nowrap' },
  { key: 'base', title: '数据范围 / 金额', width: 'w-[110px]', filterType: 'enum', filterValue: (r) => (baseOf(r) ? baseLabel(baseOf(r)!) : r.base) },
  { key: 'inherit', title: '继承', width: 'w-[100px]', filterType: 'enum', filterValue: (r) => (parentOf(r) ? `继承自 ${parentOf(r)!.name}` : childCount(r.code) ? `被 ${childCount(r.code)} 个角色继承` : '') },
  {
    key: 'points', title: '功能点（自选 + 继承）', num: true, width: 'w-[70px]',
    filterType: 'num',
    filterValue: (r) => r.points.length + (parentOf(r)?.points.length ?? 0),
    sortValue: (r) => r.points.length + (parentOf(r)?.points.length ?? 0),
    text: (r) => (r.parent ? `${r.points.length} +${parentOf(r)?.points.length ?? 0}` : String(r.points.length)),
  },
  { key: 'users', title: '关联账号', num: true, width: 'w-[56px]', filterType: 'num', filterValue: (r) => r.users, sortValue: (r) => r.users },
  { key: 'desc', title: '描述', width: 'w-[176px]', filterType: 'text', filterValue: (r) => r.desc || '', tdClass: 'max-w-[176px] truncate text-[12.5px] leading-[1.6] text-ink-2', tip: (r) => r.desc, text: (r) => r.desc || '—' },
  { key: 'status', title: '状态', width: 'w-[66px]', type: 'badge', filterType: 'enum', text: (r) => (r.enabled ? '启用' : '停用'), tone: (r) => (r.enabled ? 'up' : 'down') },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[190px]', acts: roleActs },
]
function onRoleAct(r: SysRole, key: string): void {
  if (key === 'edit') openRoleEdit(r)
  else if (key === 'perm') openPerm(r)
  else if (key === 'toggle') askRoleToggle(r)
  else if (key === 'del') askRoleDelete(r)
}

const drawerOpen = ref(false)
const editing = ref<SysAccount | null>(null)

function openCreate(): void {
  editing.value = null
  drawerOpen.value = true
}
function openEdit(acc: SysAccount): void {
  editing.value = acc
  drawerOpen.value = true
}
function onSaved(): void {
  drawerOpen.value = false
}

// 数据域配置 (orgscope 刀, governance §12 方案 D): 行操作钮闸树点 act:sysadmin.datascope 的 can 形;
// 保存后账号列表无字段变化 (档位不住 SysAccount 行), saved 无需刷新动作
const scopeOpen = ref(false)
const scopeTarget = ref<SysAccount | null>(null)
function openScope(acc: SysAccount): void {
  scopeTarget.value = acc
  scopeOpen.value = true
}

const baseScopeOpen = ref(false)
const baseScopeTarget = ref<SysAccount | null>(null)
function openBaseScope(acc: SysAccount): void {
  baseScopeTarget.value = acc
  baseScopeOpen.value = true
}

// 停/启用走确认弹窗 (F120, 照 SRC ConfirmBox :818-823): 后果一句话说清点下去会发生什么
const toggleTarget = ref<SysAccount | null>(null)
const toggleErr = ref('')
const toggleBusy = ref(false)
const toggleConsequence = computed(() => {
  const t = toggleTarget.value
  if (!t) return ''
  return t.enabled
    ? `停用后 ${t.name} 立即无法登录，已有会话在下次请求时失效。`
    : `启用后 ${t.name} 可以重新登录，锁定状态会一并清除。`
})
function askToggle(acc: SysAccount): void {
  toggleErr.value = ''
  toggleTarget.value = acc
}
async function doToggle(): Promise<void> {
  const t = toggleTarget.value
  if (!t || toggleBusy.value) return
  toggleBusy.value = true
  toggleErr.value = ''
  const wasEnabled = t.enabled // toast 文案用翻转前的状态 (mock 轨原地改, await 后读已是新值)
  try {
    await toggleAccount(t.id)
    toggleTarget.value = null
    toast(wasEnabled ? `已停用「${t.name}」` : `已启用「${t.name}」`)
  } catch (err) {
    toggleErr.value = err instanceof Error ? err.message : String(err)
    toast(toggleErr.value, 'err')
  } finally {
    toggleBusy.value = false
  }
}

const resetTarget = ref<SysAccount | null>(null)
const resetPw = ref('')
const resetErr = ref('')
const resetBusy = ref(false)
const { isDirty: resetDirty } = useFormDirty(
  () => ({ password: resetPw.value }),
  () => !!resetTarget.value,
)
function openReset(acc: SysAccount): void {
  resetTarget.value = acc
  resetPw.value = ''
  resetErr.value = ''
}
async function doReset(): Promise<void> {
  if (!resetTarget.value || resetBusy.value) return
  resetBusy.value = true
  const target = resetTarget.value
  resetErr.value = ''
  try {
    await resetAccountPassword(target.id, resetPw.value)
    resetTarget.value = null
    toast(`「${target.name}」的密码已重置`)
  } catch (err) {
    resetErr.value = err instanceof Error ? err.message : String(err)
    toast(resetErr.value, 'err')
  } finally {
    resetBusy.value = false
  }
}

// —— 角色维护 ——
const roleModalOpen = ref(false)
const editingRole = ref<SysRole | null>(null)

function openRoleCreate(): void {
  editingRole.value = null
  roleModalOpen.value = true
}
function openRoleEdit(r: SysRole): void {
  editingRole.value = r
  roleModalOpen.value = true
}
function onRoleSaved(): void {
  roleModalOpen.value = false
}

// 停用/删除角色先过确认弹窗 (SRC SysAdmin.vue:858-867 两 ConfirmBox, F121): 文案带后果与账号数
const roleConfirm = ref<{ kind: 'toggle' | 'del'; role: SysRole } | null>(null)
const roleConfirmErr = ref('')
const roleConfirmBusy = ref(false)
const roleConfirmTitle = computed(() => {
  if (!roleConfirm.value) return ''
  const { kind, role } = roleConfirm.value
  return kind === 'toggle'
    ? `${role.enabled ? '停用' : '启用'}角色「${role.name}」？`
    : `删除角色「${role.name}」？`
})
const roleConfirmOkText = computed(() => {
  if (!roleConfirm.value) return '确认'
  const { kind, role } = roleConfirm.value
  return kind === 'toggle' ? (role.enabled ? '停用' : '启用') : '删除'
})
const roleConfirmText = computed(() => {
  if (!roleConfirm.value) return ''
  const { kind, role } = roleConfirm.value
  if (kind === 'toggle') {
    return role.enabled
      ? `停用会影响 ${role.users} 个已关联账号 —— 他们将无法登录，直到改挂其他角色或角色重新启用。`
      : '启用后该角色可以重新挂载给账号，其成员立即恢复对应权限。'
  }
  return '删除后不可恢复。'
})
function askRoleToggle(r: SysRole): void {
  roleConfirmErr.value = ''
  roleConfirm.value = { kind: 'toggle', role: r }
}
function askRoleDelete(r: SysRole): void {
  roleConfirmErr.value = ''
  roleConfirm.value = { kind: 'del', role: r }
}
// 确认框内执行: 失败红条留在框内不关窗 (SRC onOk 返回 false 同语义); 成功关框, 表格 reactive 自刷
async function runRoleConfirm(): Promise<void> {
  if (!roleConfirm.value || roleConfirmBusy.value) return
  const { kind, role } = roleConfirm.value
  roleConfirmBusy.value = true
  roleConfirmErr.value = ''
  const wasEnabled = role.enabled // 同 doToggle: 原地改后 await 后读已是新值
  try {
    await (kind === 'toggle' ? toggleRole(role.code) : deleteRole(role.code))
    roleConfirm.value = null
    toast(kind === 'toggle' ? `${wasEnabled ? '已停用' : '已启用'}角色「${role.name}」` : `已删除角色「${role.name}」`)
  } catch (err) {
    roleConfirmErr.value = err instanceof Error ? err.message : String(err)
    toast(roleConfirmErr.value, 'err')
  } finally {
    roleConfirmBusy.value = false
  }
}
const baseOf = (r: SysRole): SysBase | undefined => SYS_BASES.find((b) => b.code === r.base)
const parentOf = (r: SysRole): SysRole | null | undefined => (r.parent ? SYS_ROLES.find((x) => x.code === r.parent) : null)
// 被继承计数: 有多少自定义角色把该角色当作父角色 (单级继承, 与 parentOf 互斥)
const childCount = (code: string): number => SYS_ROLES.filter((x) => x.parent === code).length

// 权限配置面板的目标角色
const permRole = ref<SysRole | null>(null)
function openPerm(r: SysRole): void {
  permRole.value = r
}
function onPermSaved(): void {
  permRole.value = null
}

const {
  colFilters: roleColFilters,
  sort: roleSort,
  filteredRows: filteredRoles,
  conflictCols: roleConflictCols,
  facetLoader: roleFacetLoader,
  filterEpoch: roleFilterEpoch,
  clearColFilters: clearRoleColFilters,
} = useTableHeaderFilter(() => roles.value, () => roleCols, {
  topFilterKey: () => roleKw.value,
})

function clearRoleFilters(): void {
  roleKw.value = ''
  clearRoleColFilters()
}

const visibleTabs = computed(() =>
  TABS.filter((t) => t.key !== 'jobs' || auth.hasPoint(PT['sysadmin.job'])),
)

const TAB_RAIL_META: Record<TabKey, { shortLabel: string; icon: typeof Users }> = {
  accounts: { shortLabel: '账号', icon: Users },
  roles: { shortLabel: '角色', icon: ShieldCheck },
  menus: { shortLabel: '菜单', icon: Menu },
  dicts: { shortLabel: '字典', icon: BookOpen },
  channels: { shortLabel: '渠道', icon: Radio },
  msgtpls: { shortLabel: '消息', icon: Mail },
  apps: { shortLabel: '应用', icon: AppWindow },
  checkinsim: { shortLabel: '打卡', icon: MapPin },
  jobs: { shortLabel: '任务', icon: Clock },
  pricing: { shortLabel: '计价', icon: Calculator },
}

const hasSubTabsRail = useSubTabs(computed(() => visibleTabs.value.map((t) => ({
  name: `sysadmin:${t.key}`,
  title: t.label,
  shortLabel: TAB_RAIL_META[t.key].shortLabel,
  icon: TAB_RAIL_META[t.key].icon,
  active: active.value === t.key,
  onSelect: () => { active.value = t.key },
}))))

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => (
  active.value === 'roles'
    ? {
        searchEnabled: true,
        search: roleKw.value,
        searchPlaceholder: '搜角色名称 / 标识…',
        onUpdateSearch: (v) => { roleKw.value = v },
        cols: roleCols,
        colFilters: roleColFilters.value,
        conflictCols: roleConflictCols.value,
        facetLoader: roleFacetLoader,
        priorityCols: ['status', 'preset', 'base', 'name'],
        onUpdateColFilters: (next) => { roleColFilters.value = next },
        onClearAll: clearRoleFilters,
      }
    : null
)))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  if (active.value === 'accounts' && auth.hasPoint(PT['user.manage'])) {
    return [{
      id: 'create-account',
      label: '新建内部账号',
      icon: Plus,
      primary: true,
      onClick: openCreate,
    }]
  }
  if (active.value === 'roles' && auth.hasPoint(PT['role'])) {
    return [{
      id: 'create-role',
      label: '新建角色',
      icon: Plus,
      primary: true,
      onClick: openRoleCreate,
    }]
  }
  if (active.value === 'dicts' && auth.hasPoint(PT['dict'])) {
    return [{
      id: 'create-dict',
      label: '新建字典类型',
      icon: Plus,
      primary: true,
      onClick: () => dictTab.value?.openTypeModal(),
    }]
  }
  if (active.value === 'channels' && auth.hasPoint(PT['channel'])) {
    return [{
      id: 'create-channel',
      label: '新增渠道',
      icon: Plus,
      primary: true,
      onClick: () => channelTab.value?.openCreate(),
    }]
  }
  return []
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="系统管理" />

    <OptionalPageTabs
      :enabled="!hasSubTabsRail"
      wrapper-class="flex min-h-0 flex-1 flex-col gap-4"
      :tabs="visibleTabs"
      :active="active"
      @select="active = $event"
    >
      <div
        v-if="syncErr"
        class="rounded-sm bg-warn-soft px-4 py-2.5 text-[12.5px] font-semibold text-warn"
      >
        {{ syncErr }}
      </div>

      <SysAccountTab
        v-show="active === 'accounts'"
        @edit="openEdit"
        @scope="openScope"
        @base-scope="openBaseScope"
        @toggle="askToggle"
        @reset="openReset"
      />

      <div
        v-if="active === 'roles'"
        class="flex min-h-0 flex-col"
      >
        <!-- 角色签: 筛选归位左侧筛选栏 + 表头合并排序筛选 -->
        <ListPane
          v-model:search="roleKw"
          v-model:col-filters="roleColFilters"
          v-model:sort="roleSort"
          v-model:page="rolePage"
          v-model:page-size="rolePageSize"
          header-filter
          :search-enabled="!hasFilterRail"
          :hide-top-bar="hasFilterRail"
          search-placeholder="搜角色名称 / 标识…"
          :cols="roleCols"
          :rows="filteredRoles"
          :facet-loader="roleFacetLoader"
          :conflict-cols="roleConflictCols"
          :filter-epoch="roleFilterEpoch"
          :row-key="(r: SysRole) => r.code"
          min-width="min-w-[940px]"
          @reset="clearRoleFilters"
          @act="onRoleAct"
        >
          <template #cell-name="{ row }">
            <div class="flex items-center gap-1.5">
              <span class="font-semibold text-ink">{{ row.name }}</span>
            </div>
            <div class="text-[12px] text-ink-3">
              {{ row.code }}
            </div>
          </template>
          <template #cell-base="{ row }">
            <div>{{ baseOf(row) ? baseLabel(baseOf(row)!) : row.base }}</div>
            <div class="text-[12px] leading-[1.5] text-ink-3">
              继承自「{{ baseOf(row)?.name || row.base }}」
            </div>
          </template>
          <template #cell-inherit="{ row }">
            <span
              v-if="parentOf(row)"
              class="font-semibold text-ink"
            >继承自 {{ parentOf(row)!.name }}</span>
            <span
              v-else-if="childCount(row.code)"
              class="text-ink-3"
            >被 {{ childCount(row.code) }} 个角色继承</span>
            <span
              v-else
              class="text-ink-3"
            >—</span>
          </template>
        </ListPane>
      </div>

      <SysMenuTab v-else-if="active === 'menus'" />

      <SysDictTab
        v-else-if="active === 'dicts'"
        ref="dictTab"
      />

      <SysChannelTab
        v-else-if="active === 'channels'"
        ref="channelTab"
      />

      <SysMsgTplTab v-else-if="active === 'msgtpls'" />

      <SysAppsTab v-else-if="active === 'apps'" />

      <SysCheckinSimTab v-else-if="active === 'checkinsim'" />

      <SysJobTab v-else-if="active === 'jobs' && auth.hasPoint(PT['sysadmin.job'])" />

      <SysPricingConfigTab v-else-if="active === 'pricing'" />
    </OptionalPageTabs>

    <SysAccountDrawer
      :open="drawerOpen"
      :account="editing"
      @close="drawerOpen = false"
      @saved="onSaved"
    />

    <SysUserDataScopeDrawer
      v-model:open="scopeOpen"
      :account="scopeTarget"
    />

    <BaseUserScopeDrawer
      v-model:open="baseScopeOpen"
      :account="baseScopeTarget"
    />

    <SysRoleModal
      :open="roleModalOpen"
      :role="editingRole"
      @close="roleModalOpen = false"
      @saved="onRoleSaved"
    />

    <SysPermPanel
      :open="!!permRole"
      :role="permRole"
      @close="permRole = null"
      @saved="onPermSaved"
    />

    <!-- 停用/启用确认 (F120, 照 SRC ConfirmBox :818-823): 危险动作多一句后果说明, 取消文案「再想想」 -->
    <ConfirmBox
      v-if="toggleTarget"
      :title="`${toggleTarget.enabled ? '停用' : '启用'}账号 ${toggleTarget.user}？`"
      :ok-text="toggleTarget.enabled ? '停用' : '启用'"
      :consequence="toggleConsequence"
      :busy="toggleBusy"
      @close="toggleTarget = null"
      @ok="doToggle"
    >
      <div
        v-if="toggleErr"
        class="mt-3 rounded-[9px] bg-down-soft px-4 py-2.5 text-[12.5px] font-semibold text-down"
      >
        {{ toggleErr }}
      </div>
    </ConfirmBox>

    <!-- 重置密码 (K5: 自绘居中壳收编 Drawer, 单字段小表单走 sm; 对照 ref-sysadmin-reset-pw.png) -->
    <Drawer
      v-if="resetTarget"
      :open="true"
      module="system"
      :title="`重置密码：${resetTarget.user}`"
      size="sm"
      :dirty="resetDirty"
      :busy="resetBusy"
      @close="resetTarget = null"
    >
      <template #subtitle>
        {{ resetTarget.name || '—' }}
      </template>

      <OaModalCard>
        <OaFormField
          label="新密码"
          required
          span="full"
          :error="resetErr"
        >
          <input
            v-model="resetPw"
            type="password"
            class="inp h-9 w-full rounded-[9px] px-3 text-[13px]"
            placeholder="至少 6 位"
          >
        </OaFormField>
      </OaModalCard>

      <OaModalCard
        tone="accent"
        body-class="flex gap-2.5 text-[12.5px] leading-[1.7] text-warn"
      >
        <AlertTriangle class="mt-0.5 h-[15px] w-[15px] shrink-0" />
        <span>重置后该账号的旧密码立即失效，登录失败计数与锁定状态一并清零。 请通过可靠渠道把新密码交给本人。</span>
      </OaModalCard>

      <template
        v-if="resetErr"
        #footer-hint
      >
        <span class="text-[12px] font-semibold text-down">{{ resetErr }}</span>
      </template>

      <template #footer>
        <div class="flex items-center justify-end gap-2">
          <button
            class="btn"
            @click="resetTarget = null"
          >
            <X class="h-[15px] w-[15px]" /> 取消
          </button>
          <button
            class="btn primary"
            @click="doReset"
          >
            <KeyRound class="h-[15px] w-[15px]" /> 重置
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 停用/删除角色确认 (SRC SysAdmin.vue:858-867 两 ConfirmBox, F121): 复用 F120 公共 ConfirmBox, 错误红条走 slot -->
    <ConfirmBox
      v-if="roleConfirm"
      :title="roleConfirmTitle"
      :ok-text="roleConfirmOkText"
      :consequence="roleConfirmText"
      :busy="roleConfirmBusy"
      @close="roleConfirm = null"
      @ok="runRoleConfirm"
    >
      <div
        v-if="roleConfirmErr"
        class="mt-3 rounded-[9px] bg-down-soft px-4 py-2.5 text-[12.5px] font-semibold text-down"
      >
        {{ roleConfirmErr }}
      </div>
    </ConfirmBox>
  </div>
</template>
