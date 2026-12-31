<script setup lang="ts">
// 项目成员页签 — 对照 docs/shots/sync/sync-ref-project-tab-members.png (0924-01 后形态, F71 重拍)
// 成员 chip = projShownMembers (负责人 ∪ members, 每位负责人都带「· PM」), 非 PM 成员 chip 带 × 移出库
// 统计两行口径 (SRC ProjectDetail.vue:1208-1209): 供应商人数 = Σpricing[].people 现算、总人力 = projPeople
//   = insiders + Σpeople —— 旧「insiders 本值不叠加」的复核注记作废 (F08 那版按当时基准判的, 现已跟源码收敛)
// 「内部成员数」一行原站已不显示 (insiders 只作为总人力的一项参与计算), 故本卡只剩两格
// 本轮不做角色闸 (第二轮规约): SRC 的 canParty 门槛不判, 添加/移出钮常驻
// 2026-11-18 刀2c: 卡头退役 —— 「添加成员」chip 钮经 defineExpose 把手进父页页头 (开抽屉逻辑留本面板,
// 不经 emit); 两卡自拼 p-[18px] 内距归 card-pad 单档。成员是 chip 墙非表格, 不引入 ListPane。
import { computed, nextTick, reactive, ref } from 'vue'
import { Plus, TriangleAlert, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import KvGrid from '@/components/KvGrid.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  addMember,
  projPms,
  projShownMembers,
  removeMember,
  type Project,
} from '@/data/projects'
import { loadPersonCandidates, PERSON_ARCHIVE } from '@/data/personSource'
import { projPeople, projSupplierPeople } from '@/biz/pricing'
import { useAuthStore } from '@/stores/auth'
import { toast } from '@/stores/toast'
import { PT } from '@/permPoints'

const props = defineProps<{ project: Project }>()
const emit = defineEmits<{ saved: [] }>()
const auth = useAuthStore() // P2 按钮闸: member-add/remove = project.party

const addOpen = reactive({ open: false, sel: '' })
const { isDirty } = useFormDirty(() => ({ sel: addOpen.sel }), () => addOpen.open)
const drop = reactive({ open: false, name: '' })
const err = ref('')
const saving = ref(false)
// 选人框 ref 只喂校验失败聚焦 (addSel.value?.focus()), OaSelect defineExpose 恰曝 focus, 类型照换
const addSel = ref<InstanceType<typeof OaSelect> | null>(null)

const pms = computed(() => projPms(props.project))
const chips = computed(() => projShownMembers(props.project))
/** 可添加的人: personSource 档案域在册员工 (数据源单源刀) 里还没在成员卡上出现的人
 *  (负责人已在卡上, 再加一次是空动作); 名单打开加成员抽屉时现拉 (D4②) */
const candidates = computed(() => {
  const pool = [...new Set(PERSON_ARCHIVE.map((r) => r.empName).filter(Boolean))]
  return pool.filter((m) => !chips.value.includes(m))
})
/** 添加成员下拉 (2026-11-05 全仓统一刀换装 OaSelect): 头部空值槽词面随单源改「从在册员工选择…」,
 *  判据 addOpen.sel 空串同源; 候选收 computed, 模板不再现调 candidates() */
const memberOpts = computed(() => [
  { v: '', t: '从在册员工选择…' },
  ...candidates.value.map((m) => ({ v: m, t: m })),
])

function openAdd(): void {
  err.value = ''
  addOpen.open = true
  addOpen.sel = ''
  // 人员候选换水 (数据源单源刀): 抽屉打开即拉, 静默兜底 (D4②)
  void loadPersonCandidates().catch(() => undefined)
}

/** 面板动作把手 (卡头退役, 刀2c): 「添加成员」钮住父页页头, 打开抽屉的逻辑本就住本面板, 直接调不经 emit */
export interface ProjMembersHandle { addMember(): void }
defineExpose<ProjMembersHandle>({ addMember: openAdd })
async function add(): Promise<void> {
  // 父组件 :project 实传 Project | undefined (路由 id 对不上时), prop 类型没写真 —— 这里按运行时真值收
  const p = props.project as Project | undefined
  if (!p || saving.value) return
  err.value = ''
  if (!addOpen.sel) {
    // 必填落字段下方与底栏红字，聚焦回到选人框
    err.value = '请选择要添加的成员'
    nextTick(() => addSel.value?.focus())
    return
  }
  saving.value = true
  try {
    await addMember(p.id, addOpen.sel)
    toast(`已添加成员 ${addOpen.sel}`)
    addOpen.open = false
    emit('saved')
  } catch (e) {
    // 行内红字保留 (toast 是补充不是替代), 后端错误经全局 toast 再说一遍
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
  } finally {
    saving.value = false
  }
}

function openDrop(name: string): void {
  err.value = ''
  drop.name = name
  drop.open = true
}
async function confirmDrop(): Promise<void> {
  const p = props.project
  if (!drop.name || saving.value) return
  err.value = ''
  saving.value = true
  try {
    await removeMember(p.id, drop.name)
    toast(`已移除成员 ${drop.name}`)
    drop.open = false
    emit('saved')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
    drop.open = false
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="space-y-4">
    <div class="card card-pad">
      <div class="text-[13.5px] font-bold text-ink">
        项目成员
      </div>
      <div class="mt-4 flex flex-wrap items-center gap-2">
        <span
          v-for="m in chips"
          :key="m"
          class="member-chip"
        >
          {{ m }}<template v-if="pms.includes(m)"> · PM</template>
          <button
            v-if="!pms.includes(m) && auth.hasPoint(PT['project.party'])"
            v-oa-tip="'移出项目成员'"
            class="drop"
            @click="openDrop(m)"
          >
            ×
          </button>
        </span>
        <span
          v-if="!chips.length"
          class="text-[12.5px] text-ink-3"
        >还没有成员</span>
      </div>

      <div class="mt-4 border-t border-line" />
      <KvGrid
        :sections="[{
          items: [
            { k: '供应商人数', v: `${projSupplierPeople(project)} 人` },
            { k: '总人力', v: `${projPeople(project)} 人` },
          ],
        }]"
      />
    </div>

    <div class="card card-pad">
      <div class="text-[13.5px] font-bold text-ink">
        项目交接
      </div>
      <div class="mt-3 text-[12.5px] text-ink-3">
        暂无交接记录。在途流程（结算申请）不受交接影响，继续流转。
      </div>
    </div>

    <!-- 添加成员弹窗 (K6: 自绘居中壳收编 Drawer, 单字段 select 走 sm) -->
    <Drawer
      v-if="addOpen.open"
      :open="true"
      title="添加成员"
      size="sm"
      :dirty="isDirty"
      :busy="saving"
      @close="addOpen.open = false"
    >
      <OaModalCard>
        <OaFormField
          label="选择成员"
          required
          :error="err && addOpen.open ? err : ''"
        >
          <OaSelect
            ref="addSel"
            v-model="addOpen.sel"
            class="w-full"
            size="md"
            :options="memberOpts"
          />
        </OaFormField>
      </OaModalCard>
      <template #footer-hint>
        <span
          v-if="err && addOpen.open"
          class="text-[12.5px] font-semibold text-down"
        >{{ err }}</span>
      </template>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="addOpen.open = false"
          >
            <X class="h-3.5 w-3.5" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="saving"
            @click="add"
          >
            <Plus class="h-3.5 w-3.5" /> 添加
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 移出成员确认 (文案照 SRC ProjectDetail.vue:1494-1502; K3: 自绘居中壳收编 ConfirmBox, 警示框走默认 slot) -->
    <ConfirmBox
      v-if="drop.open"
      :title="`移除成员 ${drop.name}？`"
      ok-text="移除"
      cancel-text="取消"
      :busy="saving"
      @close="drop.open = false"
      @ok="confirmDrop"
    >
      <div class="mt-4 flex items-start gap-2.5 rounded-sm border border-warn/30 bg-warn-soft px-4 py-3 text-[13px] leading-[1.8] text-warn">
        <TriangleAlert class="mt-[3px] h-4 w-4 shrink-0" />
        <span>移除后 <b>{{ drop.name }}</b> 将不再拥有本项目的数据权限， 其「本人项目」列表中不再出现此项目。</span>
      </div>
      <div
        v-if="err"
        class="mt-2 text-[12.5px] font-semibold text-down"
      >
        {{ err }}
      </div>
    </ConfirmBox>
  </div>
</template>

<style scoped>
/* 照 sync 基准: 成员灰底 chip (scoped 禁 @apply, 原生 CSS+令牌); 「添加成员」钮已上提父页页头 (刀2c) */
.member-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border-radius: 7px;
  background: var(--color-panel-2);
  padding: 5px 12px;
  font-size: 12.5px;
  color: var(--color-ink);
}
.drop {
  border-radius: 5px;
  padding: 0 4px;
  font-size: 15px;
  line-height: 1.2;
  color: var(--color-ink-3);
}
.drop:hover {
  background: var(--color-down-soft);
  color: var(--color-down);
}
</style>
