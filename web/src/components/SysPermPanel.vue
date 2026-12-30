<script setup lang="ts">
// 权限配置面板 (右侧 drawer) — 对照 docs/shots/sync/sync-ref-sysadmin-role-perm.png 与 docs/sync/diff-R16 §8 (F122)
// 4 级复选树 (分组/菜单/页面/操作); 勾选向下联动、勾子回填祖先 (菜单没勾其下勾选不生效)
// 继承点置灰只读: 有效权限是并集, 从子角色里剔掉父角色的某一点在语义上做不到
// base=admin 的角色是超级用户, 勾选不参与判定 → 批量钮/复选框/保存一并锁定 (SRC SysAdmin.vue:894-899)
// 自定义角色的保存走 data/sysadmin 的 saveRolePoints (两轨共用, 契约 docs/api-contracts/auth.md §3)
import { computed, ref, watch } from 'vue'
import { AlertTriangle, ChevronDown, ChevronRight, Info, Save, Search, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import Tabs from '@/components/Tabs.vue'
import OaSelect from '@/components/OaSelect.vue'
import OrgDeptTreeChecks from '@/components/OrgDeptTreeChecks.vue'
import SysFieldAclPanel from '@/components/SysFieldAclPanel.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { collapsedNodes, collapseAllNodes, expandAllNodes, filterPermTree, PERM_TREE, permIndex, toggleNode, TYPE_LABEL, visibleRows } from '@/data/perm-tree'
import { ensureOrgBoot, expandDeptIds, findDept, ORG_DEPT_TREE, type OrgDeptNode } from '@/data/org'
import { SYS_ROLES, roleName, saveRolePoints, type SysRole } from '@/data/sysadmin'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean; role: SysRole | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()

// 抽屉内页签 (2026-11-04 独立页签「角色权限配置」裁撤后字段权限唯一入口在此): 0 = 功能点树, 1 = 签字段权限
const active = ref(0)
const REPORT_DEPT_POINT = 'act:report.dept'

// 拍平渲染: 每行带深度; k → 后代 k / k → 祖先 k 两张索引用于联动
// 目录内容会被 API 轨 hydrate 原地换掉, 故派生表是 computed 而不是模块级一次成型 (契约 §3)
const FLAT = computed(() => permIndex())
const ROWS = computed(() => FLAT.value.rows)

// PF3 功能点筛选 (单源 filterPermTree): 只裁「渲染行」并按 expand 父链覆盖折叠判定, 绝不写 collapsedNodes
// —— 清空过滤即恢复原折叠态; 全选/反选/保存仍吃 ROWS 全树源, 不随筛选可见行缩水
const query = ref('')
const grp = ref('')
const filtering = computed(() => query.value.trim() !== '' || grp.value !== '')
const filterResult = computed(() => (filtering.value ? filterPermTree(query.value, grp.value) : null))
const VIEW_ROWS = computed(() => {
  const fr = filterResult.value
  return fr ? visibleRows(ROWS.value, fr) : ROWS.value
})
// 过滤激活时 expand 里的 k 强制视为展开, 其余行照 collapsedNodes 原判定
const isCollapsed = (k: string): boolean => !(filtering.value && filterResult.value?.expand.has(k)) && collapsedNodes.has(k)
// 分组下拉选项 = 顶层 grp 节点运行时现取 (不硬编码清单); 值取 t, filterPermTree 按分组名 t 匹配
const GRP_OPTS = computed(() => PERM_TREE.filter((n) => n.group === true))

// 分组筛选换装 OaSelect (2026-11-05 全仓统一刀): 「全部」不作选项, 空态词面走 placeholder「全部分组」,
// 值仍是分组名 t
const grpSelectOpts = computed(() => [
  ...GRP_OPTS.value.map((g) => ({ v: g.t, t: g.t })),
])

const own = ref(new Set<string>())
const ownDeptIds = ref<string[]>([])
const saving = ref(false)
const { isDirty } = useFormDirty(
  () => ({ points: [...own.value].sort(), reportDeptIds: topDeptIds([...ownDeptIds.value]).sort() }),
  () => props.open && !!props.role,
)

const inherited = computed(() => {
  const code = props.role?.parent
  const parent = code ? SYS_ROLES.find((x) => x.code === code) : null
  return new Set(parent?.points ?? [])
})
const parentName = computed(() => (props.role?.parent ? roleName(props.role.parent) : ''))
const subTitle = computed(() =>
  props.role?.parent
    ? `继承自「${parentName.value}」· 勾选功能点，保存即生效`
    : '勾选功能点，保存即生效',
)
const locked = computed(() => props.role?.base === 'admin')

const typeOf = (k: string): keyof typeof TYPE_LABEL => k.split(':')[0] as keyof typeof TYPE_LABEL
const isOn = (k: string): boolean => inherited.value.has(k) || own.value.has(k)
const isInherited = (k: string): boolean => inherited.value.has(k)

/** 工作汇报部门范围配置 (持点/继承点才展示; 父角色节点只读叠加, 自选可追加) */
const reportDeptOn = computed(() => isOn(REPORT_DEPT_POINT))
watch(reportDeptOn, (on) => {
  if (on) void ensureOrgBoot()
})
const inheritedDeptIds = computed(() => {
  if (!inherited.value.has(REPORT_DEPT_POINT)) return []
  const code = props.role?.parent
  const parent = code ? SYS_ROLES.find((x) => x.code === code) : null
  return parent?.reportDeptIds ?? []
})
function deptNameOf(id: string): string {
  return findDept(id)?.name ?? id
}
/** 角色部门范围树: 仅展示启用部门 (停用节点及其子节点不可选; 保存后端仍校验启用态) */
function activeDepts(nodes: readonly OrgDeptNode[]): OrgDeptNode[] {
  return nodes.filter((n) => n.status === 2)
    .map((n) => ({ ...n, children: activeDepts(n.children) }))
}
const selectableDeptTree = computed(() => activeDepts(ORG_DEPT_TREE))
const orgTreeReady = computed(() => ORG_DEPT_TREE.length > 0)

/** 部门范围拍平: 加载已存根节点时按启用子树展开 (树勾选与后端含下级语义一致) */
function loadOwnDepts(): void {
  const raw = [...(props.role?.reportDeptIds ?? [])]
  ownDeptIds.value = raw.length && orgTreeReady.value
    ? [...expandDeptIds(raw, selectableDeptTree.value)]
    : raw
}
/** 保存/判脏只留最上层根节点 (子节点由服务端按子树展开, 避免父继承列表堆满后代) */
function topDeptIds(ids: string[]): string[] {
  const chosen = new Set(ids)
  return ids.filter((id) => {
    let parent = findDept(id)?.parentId ?? ''
    while (parent) {
      if (chosen.has(parent)) return false
      parent = findDept(parent)?.parentId ?? ''
    }
    return true
  })
}
function sameIds(a: string[], b: string[]): boolean {
  return a.length === b.length && a.every((v) => b.includes(v))
}
watch(orgTreeReady, (ready) => {
  if (!ready || !props.open || !props.role) return
  const raw = [...(props.role.reportDeptIds ?? [])]
  if (raw.length && sameIds(ownDeptIds.value, raw)) loadOwnDepts()
})
watch(() => [props.open, props.role] as const, () => {
  if (!props.open || !props.role) return
  active.value = 0
  own.value = new Set(props.role.points)
  loadOwnDepts()
  if (props.role.points.includes(REPORT_DEPT_POINT) || (props.role.parent != null)) {
    void ensureOrgBoot()
  }
}, { immediate: true })

// 「已勾选」只数自选点; 继承点另列一段, 两者不混计 (SRC SysAdmin.vue:875-877)
const ownCount = computed(() => own.value.size)
const inhCount = computed(() => inherited.value.size)

function toggle(k: string, on: boolean): void {
  if (locked.value || isInherited(k)) return
  const next = new Set(own.value)
  if (on) {
    next.add(k)
    for (const d of FLAT.value.desc.get(k) ?? []) if (!inherited.value.has(d)) next.add(d)
    // 勾子要把父带上, 否则菜单没勾时这些子点勾了也不生效
    for (const a of FLAT.value.anc.get(k) ?? []) if (!inherited.value.has(a)) next.add(a)
  } else {
    next.delete(k)
    for (const d of FLAT.value.desc.get(k) ?? []) next.delete(d)
  }
  own.value = next
}

function checkAll(): void {
  if (locked.value) return
  const next = new Set<string>()
  for (const { node } of ROWS.value) if (!inherited.value.has(node.k)) next.add(node.k)
  own.value = next
}
function invert(): void {
  if (locked.value) return
  const next = new Set<string>()
  for (const { node } of ROWS.value) {
    if (inherited.value.has(node.k)) continue
    if (!own.value.has(node.k)) next.add(node.k)
  }
  own.value = next
}
function clearAll(): void {
  if (locked.value) return
  own.value = new Set()
}

async function save(): Promise<void> {
  if (!props.role || saving.value || locked.value) return
  saving.value = true
  try {
    // 树序保持与原站 points 一致; 只提交自选点 (父角色点由后端 resolved 并进去, 不落 points)
    const points = ROWS.value.map((r) => r.node.k).filter((k) => own.value.has(k))
    // 持点/继承点才提交部门范围; 只留最上层根节点 (模拟勾选自动带下级, 存储由后端展开子树)
    const deptIds = reportDeptOn.value ? topDeptIds([...ownDeptIds.value]) : undefined
    await saveRolePoints(props.role.code, points, deptIds)
    // 服务端每个请求都现算角色, 写库那一面即时生效; 别人已打开的页面手里还是登录时那份角色
    toast('权限已保存 —— 你自己立即生效，其他已登录的人刷新页面后生效')
    emit('saved')
  } catch (e) {
    // 后端 envelope.message 与 mock 轨同文案; 点集不动
    toast(e instanceof Error ? e.message : String(e), 'err')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <!-- 壳收编通用 Drawer (Z2e): 宽 830 / z-50 缺省 / 树区上方固定块 (工具行+警示横幅) 与树区同装 h-full flex 列, 树区 flex-1 内滚 header·footer 定住 / 中段 border-t 随壳 px-8 内缩 32px (Z2a 吸收口径) -->
  <Drawer
    v-if="open && role"
    :open="true"
    :title="`权限配置：${role.name}`"
    size="md"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ subTitle }}
    </template>

    <div class="flex h-full flex-col">
      <Tabs
        v-model="active"
        :tabs="['功能点', '字段权限']"
        class="shrink-0 pt-3"
      />

      <template v-if="active === 0">
        <div class="flex shrink-0 items-center justify-between gap-3 py-3">
          <div class="text-[13px] text-ink-2">
            <!-- 「，另继承」紧贴开标签 (SRC SysAdmin.vue:875 同款排版): 换行缩进会被 Vue 折叠成一个空格, 变成「个 ，另继承」 -->
            已勾选 <span class="num font-bold text-ink">{{ ownCount }}</span> 个<!-- eslint-disable vue/singleline-html-element-content-newline --><template v-if="inhCount">，另继承 <span class="num font-bold text-ink">{{ inhCount }}</span> 个</template><!-- eslint-enable vue/singleline-html-element-content-newline -->
          </div>
          <div class="flex shrink-0 items-center gap-2">
            <button
              class="btn sm"
              @click="expandAllNodes"
            >
              全部展开
            </button>
            <button
              class="btn sm"
              @click="collapseAllNodes"
            >
              全部收起
            </button>
            <button
              class="btn sm"
              :disabled="locked"
              @click="checkAll"
            >
              全选
            </button>
            <button
              class="btn sm"
              :disabled="locked"
              @click="invert"
            >
              反选
            </button>
            <button
              class="btn sm"
              :disabled="locked"
              @click="clearAll"
            >
              清空
            </button>
          </div>
        </div>

        <div
          v-if="inhCount"
          class="mb-1 flex shrink-0 items-start gap-2.5 rounded-[9px] bg-info-soft px-4 py-3 text-[12.5px] leading-[1.7] text-info"
        >
          <Info class="mt-0.5 h-[15px] w-[15px] shrink-0" />
          <span>该角色继承自「<b>{{ parentName }}</b>」。<b>继承来的 {{ inhCount }} 个功能点已置灰</b>。</span>
        </div>
        <div
          v-if="locked"
          class="mb-1 flex shrink-0 items-start gap-2.5 rounded-[9px] border border-warn/30 bg-warn-soft px-4 py-3 text-[12.5px] leading-[1.7] text-warn"
        >
          <AlertTriangle class="mt-0.5 h-[15px] w-[15px] shrink-0" />
          <span><b>管理员是超级用户</b>：菜单恒为全部、权限恒为全集，功能点勾选对它不生效。</span>
        </div>


        <!-- PF3 筛选工具行: 标题行已被「已勾选 N 个」+ 5 钮占满, 照 PF2 独立成行 (壳 px-8 内缩, 不再加 px) -->
        <div class="flex shrink-0 items-center gap-2 pb-2">
          <div class="relative">
            <Search class="absolute left-[9px] top-1/2 h-[15px] w-[15px] -translate-y-1/2 text-ink-3" />
            <input
              v-model="query"
              class="inp h-9 iw-m rounded-[9px] pl-9 text-[13px]"
              placeholder="搜功能点名称/编码"
            >
          </div>
          <OaSelect
            v-model="grp"
            class="iw-m"
            size="md"
            placeholder="全部分组"
            :options="grpSelectOpts"
          />
        </div>

        <div class="min-h-0 flex-1 overflow-y-auto border-t border-line py-4">
          <div
            v-if="filtering && VIEW_ROWS.length === 0"
            class="py-10 text-center text-[13px] text-ink-3"
          >
            没有匹配的功能点
          </div>
          <label
            v-for="row in VIEW_ROWS"
            :key="row.node.k"
            class="flex items-center gap-2.5 py-[5px]"
            :class="locked || isInherited(row.node.k) ? 'cursor-not-allowed' : 'cursor-pointer'"
            :style="{ paddingLeft: `${row.depth * 26}px` }"
          >
            <!-- 折叠箭头: 只操作 data 层折叠集, 不触发勾选 (@click.stop 防冒泡进 label 默认行为) -->
            <button
              v-if="row.node.children?.length"
              class="shrink-0 cursor-pointer text-ink-3 hover:text-ink"
              :aria-label="isCollapsed(row.node.k) ? '展开' : '收起'"
              @click.stop.prevent="toggleNode(row.node.k)"
            >
              <component
                :is="isCollapsed(row.node.k) ? ChevronRight : ChevronDown"
                class="h-[13px] w-[13px]"
              />
            </button>
            <span
              v-else
              class="w-[13px] shrink-0"
            />
            <input
              type="checkbox"
              class="h-4 w-4 shrink-0 accent-accent"
              :checked="isOn(row.node.k)"
              :disabled="locked || isInherited(row.node.k)"
              @change="toggle(row.node.k, ($event.target as HTMLInputElement).checked)"
            >
            <span
              class="text-[13px]"
              :class="row.depth === 0 ? 'font-bold text-ink' : 'text-ink-2'"
            >{{ row.node.t }}</span>
            <span class="text-[11.5px] text-ink-3">{{ TYPE_LABEL[typeOf(row.node.k)] }}</span>
          </label>
        </div>

        <div
          v-if="reportDeptOn"
          class="shrink-0 border-t border-line pt-3"
        >
          <div class="mb-1.5 flex items-center justify-between">
            <div class="text-[13px] font-bold text-ink">
              工作汇报部门范围
            </div>
            <span class="text-[11.5px] text-ink-3">已选 {{ ownDeptIds.length }} 个节点（含下级）</span>
          </div>
          <p class="mb-2 text-[11.5px] leading-[1.7] text-ink-3">
            勾选部门节点即包含该部门及全部下级部门；仅持有「查看部门工作汇报」权限点时生效，取消权限点后配置保留但不生效。
          </p>
          <div
            v-if="inheritedDeptIds.length"
            class="mb-2 flex flex-wrap items-center gap-x-3 gap-y-1.5 rounded-[9px] bg-info-soft px-3 py-2 text-[12px] text-info"
          >
            <span class="shrink-0 font-semibold">继承自「{{ parentName }}」（只读叠加）：</span>
            <label
              v-for="id in inheritedDeptIds"
              :key="id"
              class="inline-flex items-center gap-1"
            >
              <input
                type="checkbox"
                class="h-4 w-4 accent-accent"
                :checked="true"
                disabled
              >
              <span>{{ deptNameOf(id) }}</span>
            </label>
          </div>
          <p
            v-if="locked"
            class="rounded-md bg-panel px-3 py-2 text-[12px] text-ink-3"
          >
            管理员视为全部部门，无需配置。
          </p>
          <OrgDeptTreeChecks
            v-else-if="orgTreeReady"
            v-model="ownDeptIds"
            :nodes="selectableDeptTree"
            cascade
          />
          <p
            v-else
            class="rounded-md bg-panel px-3 py-2 text-[12px] text-ink-3"
          >
            部门树加载中，稍后重开本面板即可配置
          </p>
        </div>
      </template>

      <!-- 签字段权限 (FA5): 全宽内滚, 面板自带保存钮 (同闸 role) -->
      <div
        v-else
        class="min-h-0 flex-1 overflow-y-auto pt-3"
      >
        <SysFieldAclPanel :role="role" />
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-end">
        <div class="flex shrink-0 items-center gap-2">
          <button
            class="btn"
            @click="emit('close')"
          >
            <X class="h-3.5 w-3.5" /> 关闭
          </button>
          <button
            v-if="active === 0"
            class="btn primary"
            :disabled="saving || locked"
            @click="save"
          >
            <Save class="h-3.5 w-3.5" /> 保存
          </button>
        </div>
      </div>
    </template>
  </Drawer>
</template>
