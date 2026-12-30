<script setup lang="ts">
// 系统管理·系统账号页签 (2026-11-01 自 views/sysadmin/index.vue 抽出, 巨页续拆批次2):
// KPI 卡带 + ListPane (搜索/来源/角色三档筛选 + 账号表) + 页签尾注;
// 零 props 自包含 (自读 SYS_ACCOUNTS/SYS_ROLES, SysDictTab 同款), 行操作四动作 emit 回父页开浮层
// (四抽屉/弹窗与状态全住父页); 页头「新建内部账号」钮仍钉父页 (sysadmin-act-point 页头四钮)。
// 父页以 v-show 挂载: 搜索词/筛选/页码住本组件, 切签不销毁重建 (拆分纪律 5, 与原「状态住父页」行为对齐)。
// 2026-11-18 刀7: ListPane 化 —— 手写工具条进筛选卡 (值袋桥接, 过滤逻辑零改动), 手写「共 N 条」计数删
// (归分页条单源); 卡头标题「系统账号」删 (页签 label 单源)。
import { computed, markRaw, ref, shallowRef } from 'vue'
import { AlertTriangle, Check, Contact, Users } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { roleName, SYS_ACCOUNTS, SYS_ROLES, type SysAccount } from '@/data/sysadmin'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const emit = defineEmits<{
  edit: [acc: SysAccount],
  scope: [acc: SysAccount],
  baseScope: [acc: SysAccount],
  toggle: [acc: SysAccount],
  reset: [acc: SysAccount],
}>()

// P2 按钮闸 (刀5-F2): 行操作组整组闸 user.manage (user-create/update/toggle/reset-password 四端点一族),
// 数据域钮闸 sysadmin.datascope (orgscope 刀); 与父页同一 auth store
const auth = useAuthStore()
const keyword = ref('')

const accounts = computed(() => {
  const q = keyword.value.trim()
  if (!q) return SYS_ACCOUNTS
  return SYS_ACCOUNTS.filter((a) =>
    a.user.includes(q) || a.name.includes(q) || roleName(a.role).includes(q))
})

// 表底分页 (F120): 统一 [10,20,50] 默认 20
const page = shallowRef(1)
const pageSize = shallowRef(20)

// 账号表 (表头合并排序筛选 + 交叉分面)
const accActs = (a: SysAccount): OaRowAct[] =>
  auth.hasPoint(PT['user.manage'])
    ? [
        { k: 'edit', t: '编辑', icon: 'pencil' },
        { k: 'reset', t: '重置密码', icon: 'key' },
        { k: 'toggle', t: a.enabled ? '停用' : '启用', icon: a.enabled ? 'lock' : 'play', danger: a.enabled },
        ...(auth.hasPoint(PT['sysadmin.datascope']) ? ([
          { k: 'scope', t: '数据域', icon: 'key' },
          { k: 'baseScope', t: '基地范围', icon: 'branch' },
        ] as OaRowAct[]) : []),
      ]
    : []
const accCols: OaCol<SysAccount>[] = [
  { key: 'user', title: '登录账号', strong: true, filterType: 'text' },
  { key: 'name', title: '姓名', filterType: 'text' },
  { key: 'role', title: '角色', filterType: 'enum', text: (a) => roleName(a.role) },
  { key: 'src', title: '来源', filterType: 'enum', filterValue: (a) => (a.type === 'internal' ? '内部账号' : '供应商 · 自动生成') },
  { key: 'supplier', title: '所属供应商', filterType: 'enum', filterValue: (a) => (a.type === 'supplier' ? (a.supplierName || a.supplierId || '') : '') },
  { key: 'phone', title: '手机号', filterType: 'text', filterValue: (a) => a.phone || '', text: (a) => a.phone || '—' },
  { key: 'email', title: '邮箱', filterType: 'text', filterValue: (a) => a.email || '', text: (a) => a.email || '—' },
  { key: 'lastLogin', title: '最后登录', filterType: 'date', filterValue: (a) => a.lastLogin || '', tdClass: 'tabular-nums' },
  {
    key: 'status', title: '状态', type: 'badge',
    filterType: 'enum',
    text: (a) => (!a.enabled ? '停用' : a.locked ? '已锁定' : '启用'),
    tone: (a) => (!a.enabled ? 'mute' : a.locked ? 'warn plain' : 'up'),
  },
  { key: 'acts', title: '操作', type: 'actions', acts: accActs },
]
function onAccAct(acc: SysAccount, key: string): void {
  if (key === 'edit') emit('edit', acc)
  else if (key === 'scope') emit('scope', acc)
  else if (key === 'baseScope') emit('baseScope', acc)
  else if (key === 'reset') emit('reset', acc)
  else if (key === 'toggle') emit('toggle', acc)
}

const kpis = computed(() => {
  const enabled = SYS_ACCOUNTS.filter((a) => a.enabled).length
  const locked = SYS_ACCOUNTS.filter((a) => a.locked).length
  const liveRoles = SYS_ROLES.filter((r) => r.enabled).length // 角色数只计启用 (SRC liveRoles :196)
  return [
    { label: '账号总数', value: String(SYS_ACCOUNTS.length), icon: markRaw(Users), tone: 'accent' },
    { label: '��用中', value: String(enabled), icon: markRaw(Check), tone: 'accent' },
    { label: '已锁定', value: String(locked), icon: markRaw(AlertTriangle), tone: 'warn' },
    { label: '角色数', value: String(liveRoles), icon: markRaw(Contact), tone: 'accent' },
  ]
})
</script>

<template>
  <div>
    <div class="mt-4 grid grid-cols-4 gap-4">
      <div
        v-for="kpi in kpis"
        :key="kpi.label"
        class="card px-[18px] py-4"
      >
        <span
          class="grid h-8 w-8 place-items-center rounded-[10px]"
          :class="kpi.tone === 'warn' ? 'bg-warn-soft text-warn' : 'bg-accent-soft text-accent'"
        >
          <component
            :is="kpi.icon"
            class="h-[15px] w-[15px]"
          />
        </span>
        <div class="mt-3 text-[12.5px] text-ink-3">
          {{ kpi.label }}
        </div>
        <div class="num mt-1 text-left text-[22px] font-bold leading-[1.15] tracking-[-.02em]">
          {{ kpi.value }}
        </div>
      </div>
    </div>

    <!-- 一卡两段 (表头合并排序筛选 + 极简顶栏) -->
    <div class="mt-4 flex min-h-0 flex-col">
      <ListPane
        v-model:search="keyword"
        v-model:page="page"
        v-model:page-size="pageSize"
        header-filter
        search-enabled
        search-placeholder="搜账号 / 姓名 / 角色…"
        :cols="accCols"
        :rows="accounts"
        :row-key="(a: SysAccount) => a.id"
        @reset="keyword = ''"
        @act="onAccAct"
      >
        <template #cell-src="{ row }">
          <span
            v-if="row.type === 'internal'"
            class="font-semibold text-ink"
          >内部账号</span>
          <span
            v-else
            class="text-[12.5px] text-ink-3"
          >供应商 · 自动生成</span>
        </template>
        <template #cell-supplier="{ row }">
          <span v-if="row.type === 'supplier' && (row.supplierName || row.supplierId)">
            {{ row.supplierName || row.supplierId }}
          </span>
          <span
            v-else
            class="text-ink-3"
          >—</span>
        </template>
      </ListPane>
    </div>
  </div>
</template>
