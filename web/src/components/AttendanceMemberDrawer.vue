<script setup lang="ts">
// 考勤组成员抽屉 — 挂/摘细粒度维护 (成员真值单源后端 member 表)。
// 挂组两入口 (Q1 定案): ① 按部门圈选 (含子部门递归, 跨部门去重, 勾选即并入下方选人列表);
// ② 逐个打字选人。提交走 skipBound=true 部门批量口径: 已在他组的人跳过不拒, 回执未挂名单
// (Q2 定案「能挂的挂、挂不了的告诉你」; 默认整批拒 ATT-1011 语义保留给组保存差集)。
// 写动作全走 coding-write-modal 收口: submitWithToast 成功即重拉本抽屉成员列表;
// 组列表的成员数由 data 层写后自动重拉刷新, 视图零接线。
import { computed, ref, shallowRef, watch } from 'vue'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  ATT_EMPLOYEES, fetchAttendanceGroupDetail, bindAttendanceMembers, loadAttendanceEmployees,
  onDuty, unbindAttendanceMember,
  type AttendanceGroupRow, type AttendanceMemberRow,
} from '@/data/attendance'
import { AttendanceDetachUnsettledError } from '@/data/attendanceDetach'
import { ORG_DEPT_TREE, ensureOrgBoot, type OrgDeptNode } from '@/data/org'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 目标组 (列表「管理成员」传入); null = 未选中 */
  group?: AttendanceGroupRow | null
}>()
const open = defineModel<boolean>('open', { default: false })

const members = ref<AttendanceMemberRow[]>([])
const picked = ref<string[]>([])
const deptPicked = ref<string[]>([])
const bindBusy = ref(false)
const loading = ref(false)
const { isDirty } = useFormDirty(
  () => ({ picked: [...picked.value], deptPicked: [...deptPicked.value] }),
  open,
)

const membersSeq = reqSeq()

async function loadMembers(): Promise<void> {
  const id = props.group?.id
  if (!id) {
    members.value = []
    return
  }
  const my = membersSeq.next()
  loading.value = true
  try {
    const detail = await fetchAttendanceGroupDetail(id)
    if (!membersSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中组
    members.value = detail.members
  } finally {
    if (membersSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
  }
}

watch(() => [open.value, props.group?.id] as const, ([isOpen]) => {
  if (isOpen) {
    picked.value = []
    deptPicked.value = []
    void ensureOrgBoot()
    void loadMembers()
    // 打开即重拉员工台账 (别处办完入职切来挂组, 候选即时见新; 失败静默, 旧名单仍在)
    void loadAttendanceEmployees().catch(() => {})
  }
}, { immediate: true })

/** 候选 = 在职 (1~3, 与后端 ATT-1079 同口径; 离职/待入职不出) 且未在本组 (他组冲突由 skipBound 口径回执) */
const pickerOptions = computed(() => {
  const bound = new Set(members.value.map((m) => m.employeeId))
  return ATT_EMPLOYEES.filter((e) => onDuty(e.workStatus) && !bound.has(e.id))
    .map((e) => ({ v: e.id, t: e.name }))
})

// ──── 按部门圈选 (含子部门递归; 全角空格缩进表达层级) ────
const deptOptions = computed(() => {
  const out: { v: string, t: string }[] = []
  const walk = (nodes: readonly OrgDeptNode[], depth: number): void => {
    for (const n of nodes) {
      if (n.status === 2) out.push({ v: n.id, t: `${'　'.repeat(depth)}${n.name}` })
      walk(n.children, depth + 1)
    }
  }
  walk(ORG_DEPT_TREE, 0)
  return out
})

function findNode(nodes: readonly OrgDeptNode[], id: string): OrgDeptNode | null {
  for (const n of nodes) {
    if (n.id === id) return n
    const hit = findNode(n.children, id)
    if (hit) return hit
  }
  return null
}

function collectIds(node: OrgDeptNode, acc: Set<string>): void {
  acc.add(node.id)
  for (const c of node.children) collectIds(c, acc)
}

/** 圈选范围 = 勾选部门 ∪ 全部子部门 (树里查无的字面算, 防未加载) */
const deptScope = computed(() => {
  const acc = new Set<string>()
  for (const id of deptPicked.value) {
    const node = findNode(ORG_DEPT_TREE, id)
    if (node) collectIds(node, acc)
    else acc.add(id)
  }
  return acc
})

/** 圈选内可挂员工 (在职口径; 跨部门去重靠 Set, 本组已有剔除) */
const mergeable = computed(() => {
  const inGroup = new Set(members.value.map((m) => m.employeeId))
  return ATT_EMPLOYEES.filter((e) =>
    onDuty(e.workStatus) && deptScope.value.has(e.departmentId) && !inGroup.has(e.id))
})

/** 勾选部门 → 员工并入选人列表 (单向合并: 取消勾选不回撤, 已并的人可逐个 × 掉) */
watch(deptPicked, () => {
  picked.value = [...new Set([...picked.value, ...mergeable.value.map((e) => e.id)])]
})

async function bind(): Promise<void> {
  const group = props.group
  if (!group || bindBusy.value) return
  bindBusy.value = true
  // 动态回执 (几人挂入/几人他组未动) 照铺排先例: act 内弹 toast, 门面 okMsg 空串刻意静默
  if (await submitWithToast(async () => {
    const skipped = await bindAttendanceMembers(group.id, picked.value, true)
    const bound = picked.value.length - skipped.length
    if (skipped.length) {
      const names = skipped.slice(0, 3)
        .map((s) => `${s.employeeName}（${s.boundGroupName || '原组已删'}）`).join('、')
      toast(`已挂 ${bound} 人；${skipped.length} 人已在他组未动：${names}${skipped.length > 3 ? '等' : ''}`, 'ok')
    } else {
      toast(`已挂 ${bound} 人`, 'ok')
    }
  }, '')) {
    picked.value = []
    deptPicked.value = []
    await loadMembers()
  }
  bindBusy.value = false
}

const unbindBusy = ref('')

/** 摘人待确认闸 (ATT-1106): 该员工当月/上月工资单未封账或未生成时, 确认后才带 confirmUnsettled 重提 */
const detachTarget = shallowRef('')
let detachResolve: ((ok: boolean) => void) | null = null
function askDetachConfirm(message: string): Promise<boolean> {
  detachTarget.value = message
  return new Promise<boolean>((resolve) => {
    detachResolve = resolve
  })
}
function settleDetach(ok: boolean): void {
  detachResolve?.(ok)
  detachResolve = null
  detachTarget.value = ''
}

async function unbind(employeeId: string): Promise<void> {
  const group = props.group
  if (!group || unbindBusy.value) return
  unbindBusy.value = employeeId
  // 对象属性躲 TS 闭包置位后的 CFA 窄化 (type-aware no-unnecessary-condition)
  const gateHit = { hit: false }
  let gateMessage = ''
  // 先按未确认提交: 命中待确认闸即记下类型化错误, 门面弹后端原句后交确认框
  const firstOk = await submitWithToast(async () => {
    try {
      await unbindAttendanceMember(group.id, employeeId)
    } catch (e) {
      if (e instanceof AttendanceDetachUnsettledError) {
        gateHit.hit = true
        gateMessage = e.message
      }
      throw e
    }
  }, '成员已摘除')
  let ok = firstOk
  if (!firstOk && gateHit.hit && await askDetachConfirm(gateMessage)) {
    ok = await submitWithToast(() => unbindAttendanceMember(group.id, employeeId, true), '成员已摘除')
  }
  if (ok) await loadMembers()
  unbindBusy.value = ''
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    :title="`管理成员 · ${group?.name ?? ''}`"
    :dirty="isDirty"
    :busy="bindBusy"
    @close="open = false"
  >
    <div class="mt-4 space-y-4">
      <!-- 按部门圈选: 勾选即并入下方选人列表 (含子部门; 跨部门重复员工只计一次) -->
      <section class="rounded-[10px] border border-line p-3">
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">按部门圈选（含子部门）</label>
        <MultiSelect
          v-model="deptPicked"
          class="w-full"
          :options="deptOptions"
          placeholder="打字搜索部门，可多选"
          empty-text="组织树暂无启用部门"
        />
        <p
          v-if="deptPicked.length"
          class="mt-1.5 text-[11.5px] text-ink-3"
        >
          已圈选 {{ mergeable.length }} 人（不含本组已有），自动并入下方选人列表
        </p>
      </section>

      <!-- 挂组: 选人 + 提交 -->
      <section class="rounded-[10px] border border-line p-3">
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">挂入新成员</label>
        <MultiSelect
          v-model="picked"
          class="w-full"
          :options="pickerOptions"
          empty-text="没有可挂的员工（可能都已在本组）"
        />
        <div class="mt-2 flex justify-end">
          <button
            class="btn primary sm"
            :disabled="bindBusy || !picked.length"
            @click="bind"
          >
            {{ bindBusy ? '挂组中…' : '挂入本组' }}
          </button>
        </div>
      </section>

      <!-- 现有成员列表 -->
      <section>
        <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
          在册成员（{{ members.length }}）
        </div>
        <p
          v-if="loading"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          加载中…
        </p>
        <p
          v-else-if="!members.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          本组暂无成员；上面选人后「挂入本组」
        </p>
        <!-- 超长子列表局部内滚 (抽屉内滚刀): 成员几十人时不限高把上方挂组操作区推出一屏 -->
        <ul
          v-else
          class="max-h-[260px] divide-y divide-line overflow-y-auto"
        >
          <li
            v-for="m in members"
            :key="m.employeeId"
            class="flex items-center justify-between py-2 text-[13px]"
          >
            <span class="text-ink">{{ m.employeeName || m.employeeId }}</span>
            <button
              class="btn xs danger"
              :disabled="unbindBusy === m.employeeId"
              @click="unbind(m.employeeId)"
            >
              摘除
            </button>
          </li>
        </ul>
      </section>
    </div>
    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>

  <!-- 摘人待确认闸 (ATT-1106): 确认后带 confirmUnsettled=true 重提 -->
  <ConfirmBox
    v-if="detachTarget"
    title="确认摘出成员"
    :consequence="detachTarget"
    ok-text="确认摘出"
    @close="settleDetach(false)"
    @ok="settleDetach(true)"
  />
</template>
