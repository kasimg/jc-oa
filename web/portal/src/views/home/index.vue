<script setup lang="ts">
// 门户首页 — 待办, 不是欢迎页 (F139 对齐 SRC pages/portal/PortalHome.vue + biz/portal.js portalTodos):
// 等你确认三类(结算申请待确认 / 可发起结算单 / 结算单待上传)按类跳 —— 原第四类「供应商合同待签署」随主站
// 供应商合同假台账页签 2026-11-07 下线一并摘除 (它的「去处理」就是跳「我的资料」里那张页签确认) +
// 材料到期三类(信用报告/营业执照/法人证件; 合同行 2026-11-07 随合同假台账撤)带分档 badge 点一项**就地**开「提交信息变更申请」抽屉(不再跳资料页) +
// 在合作的项目列全部项目(不限执行中)带链接与状态 badge。
// 等你确认 = settles.ts 前端现算, API 轨换水由数据层双轨承接; 材料到期 = biz/supplier.ts materialRows 与详情「材料有效期」同源。
import { computed, onMounted, ref } from 'vue'
import { AlertTriangle, Bell, Package } from 'lucide-vue-next'
import { TODAY } from '@/data/portal'
import { ensureProjectsBoot, PROJECTS } from '@/data/projects'
import {
  applyTotal,
  pendingGeneration,
} from '@/biz/settle';
import { applyPortalStatus, billPortalStatus } from '@/biz/settlePortal'
import { money } from '@/utils/format'
import { SETTLE_APPLIES, SETTLE_BILLS, ensureSettlesBoot } from '@/data/settles'
import { ensureSuppliersBoot, SUPPLIERS } from '@/data/suppliers'
import { materialRows } from '@/biz/supplier'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import SupplierChangeDrawer from '@/components/SupplierChangeDrawer.vue'
import { loadSession } from '../../session'

const session = loadSession()
const rec = computed(() => SUPPLIERS.find((s) => s.id === session?.sid))

// 首屏兜一次换水 (API 轨): 登录前模块自发的 bootstrap 多半 401, 这里带会话重试
onMounted(() => {
  void ensureProjectsBoot()
  void ensureSettlesBoot()
  void ensureSuppliersBoot()
})

// L22: 首页项目卡与「我的项目」页同源 —— 读换水后 PROJECTS 按 parties 归属过滤 (真轨下
// bootstrap 的 projects 键已被后端 supplier self 白名单收窄成同一集合, 双保险口径一致),
// 假数据表 PORTAL_PROJECTS 删除
const myProjects = computed(() => PROJECTS.filter((p) => p.parties.some((q) => q.sup === session?.sid)))
const running = computed(() => myProjects.value.filter((p) => p.state === '执行中'))

/** 停留天数: 一条待办卡了多久 —— 只给数量看不出"卡了多久", 等了 11 天的那张才是该先点的 (SRC biz/portal.js daysSince) */
function daysSince(at: string): number | null {
  const a = String(at || '').slice(0, 10)
  if (!a) return null
  const n = Math.floor((new Date(TODAY).getTime() - new Date(a).getTime()) / 86400000)
  return n >= 0 ? n : null
}

/** 等你确认三类 (SRC portalTodos approve 段): 单据停在你这一步 + 可发起结算单, 按类跳 */
interface WaitRow { key: string, kind: string, text: string, to: string, at: string, amount: number | null }
const waitMe = computed<WaitRow[]>(() => {
  const sid = session?.sid
  if (!sid) return []
  const rows: WaitRow[] = []
  SETTLE_APPLIES.filter((a) => a.sup === sid && applyPortalStatus(a) === '待确认')
    .forEach((a) => rows.push({ key: a.id, kind: '结算申请', text: `${a.month} 结算申请待你核对确认`, to: '/portal/settle', at: a.at || '', amount: applyTotal(a) }))
  // 已结算、还没进结算单的申请 —— 下一步在供应商手上 (发起结算单)。
  // 不列出来的话首页一直是 0, 不点进结算页永远不知道有活
  pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, sid).forEach((g) => rows.push({
    key: `gen-${g.payer}-${g.payMonth}`,
    kind: '结算单',
    text: `可发起结算单：${g.payer} · 付款月份 ${g.payMonth}（${g.applies.length} 张申请已结算）`,
    // 直达: 落结算单页签并自动开发起弹窗 (发起权单源供应商后这里是门户唯一发起入口)
    to: '/portal/settle?tab=bill&gen=1',
    at: g.applies.map((a) => a.at || '').sort()[0] || '',
    amount: g.amount,
  }))
  SETTLE_BILLS.filter((b) => b.sup === sid && billPortalStatus(b.state) === '待上传材料')
    .forEach((b) => rows.push({ key: b.id, kind: '结算单', text: `结算单 ${b.id} 待你上传盖章件与发票`, to: '/portal/settle', at: b.genAt || '', amount: b.amount }))
  return rows
})
const waitOldest = computed(() => waitMe.value
  .map((x) => daysSince(x.at))
  .filter((n): n is number => n != null)
  .sort((a, b) => b - a)[0] ?? null)

/** 材料到期三类 (与主站详情「材料有效期」同源 biz/supplier materialRows; 合同行已撤) */
const matItems = computed(() => {
  const s = rec.value
  if (!s) return []
  return materialRows(s, TODAY).filter((r) => r.state === 'expired' || r.state === 'soon')
})
const expiredN = computed(() => matItems.value.filter((m) => m.state === 'expired').length)

// 材料到期点一项 → 就地打开「提交信息变更申请」抽屉 (与「我的资料」同一个 SupplierChangeDrawer):
// 人是来续一份材料的, 跳走之后还得回来看下一份 —— 不再跳去资料页 (SRC PortalHome 2026-09-23 注释)
const editing = ref(false)

const KPIS = computed(() => [
  {
    icon: Bell,
    label: '等你确认',
    value: waitMe.value.length,
    tone: (waitOldest.value ?? 0) > 3 ? 'clay' : (waitMe.value.length ? 'info' : ''),
    sub: waitOldest.value != null ? `最久的一条已经等了 ${waitOldest.value} 天` : '没有等你确认的单据',
  },
  {
    icon: AlertTriangle,
    label: '材料到期',
    value: matItems.value.length,
    tone: expiredN.value ? 'clay' : (matItems.value.length ? 'warn' : ''),
    sub: expiredN.value ? `${expiredN.value} 份已过期，账号已受限` : (matItems.value.length ? '临近到期，请提前续期' : '三类材料都在有效期内'),
  },
])
// KPI 图标块随紧迫度换色: clay=红(有过期/卡太久) warn=橙 info=蓝 默认=accent 灰蓝
const TONE_ICON: Record<string, string> = {
  clay: 'bg-down-soft text-down',
  info: 'bg-info-soft text-info',
  warn: 'bg-warn-soft text-warn',
}
</script>

<template>
  <div>
    <h1 class="text-[22px] font-bold tracking-[-.02em] text-ink">
      你好，{{ rec?.name || session?.name }}
    </h1>
    <div class="mt-1 text-[13px] text-ink-3">
      今天是 {{ TODAY }} · 在合作的项目 <b class="text-ink">{{ running.length }}</b> 个(累计 {{ myProjects.length }} 个)
    </div>

    <!-- L24 换水失败显式化: 真轨 boot 失败不再吞错回落种子 —— 卡片区之前挂域级警示条,
         suppliers 域的挂在壳上 (PortalLayout, 常驻每页) 这里不重复 -->
    <DataLoadBanner
      tag="projects"
      :retry="() => void ensureProjectsBoot()"
    />
    <DataLoadBanner
      tag="settles"
      :retry="() => void ensureSettlesBoot()"
    />

    <div class="mt-5 grid gap-4 md:grid-cols-2">
      <div
        v-for="k in KPIS"
        :key="k.label"
        class="card px-[18px] py-4"
      >
        <div
          class="grid h-8 w-8 place-items-center rounded-[9px]"
          :class="TONE_ICON[k.tone] || 'bg-accent-soft text-accent'"
        >
          <component
            :is="k.icon"
            class="h-[16px] w-[16px]"
          />
        </div>
        <div class="mt-2.5 text-[12.5px] text-ink-3">
          {{ k.label }}
        </div>
        <div class="num mt-0.5 text-[30px] font-bold leading-[1.15] tracking-[-.02em]">
          {{ k.value }}
        </div>
        <div class="mt-1 text-[12px] text-ink-3">
          {{ k.sub }}
        </div>
      </div>
    </div>

    <div class="mt-4 grid gap-4 md:grid-cols-[1.7fr_1fr]">
      <div class="card px-[18px] py-4">
        <div class="text-[15px] font-bold">
          等你确认
        </div>
        <div class="mt-0.5 text-[12.5px] text-ink-3">
          结算申请 / 结算单（待生成、待上传盖章件与发票）—— 停在你这一步的单据
        </div>
        <template v-if="waitMe.length">
          <RouterLink
            v-for="d in waitMe"
            :key="d.key"
            :to="d.to"
            class="mt-3 flex items-center gap-3 rounded-[10px] border border-line px-4 py-3 text-[13px] transition-colors hover:border-accent"
          >
            <span class="badge plain">{{ d.kind }}</span>
            <span class="min-w-0 flex-1 truncate">{{ d.text }}</span>
            <span
              v-if="d.amount != null"
              class="num font-bold"
            >{{ money(d.amount ?? 0) }} 元</span>
            <span class="btn primary sm">去处理</span>
          </RouterLink>
        </template>
        <div
          v-else
          class="grid justify-items-center px-6 py-12 text-center"
        >
          <div class="grid h-11 w-11 place-items-center rounded-[12px] bg-accent-soft text-accent">
            <Package class="h-5 w-5" />
          </div>
          <div class="mt-3 text-[13.5px] font-semibold text-ink">
            没有等你确认的单据
          </div>
          <div class="mt-1 max-w-[36ch] text-[12.5px] leading-[1.7] text-ink-3">
            我方发起结算后会出现在这里，同时给你发站内消息
          </div>
        </div>
      </div>

      <div class="card px-[18px] py-4">
        <div class="text-[15px] font-bold">
          材料到期
        </div>
        <div class="mt-0.5 text-[12.5px] text-ink-3">
          点一项直接打开「编辑基础信息」，上传续期材料后走信息变更流程
        </div>
        <template v-if="matItems.length">
          <button
            v-for="m in matItems"
            :key="m.k"
            class="mt-3 flex w-full flex-col gap-1 rounded-[10px] border border-line px-4 py-3 text-left text-[13px] transition-colors hover:border-accent"
            @click="editing = true"
          >
            <span class="flex w-full items-center gap-2">
              <span
                class="badge"
                :class="m.state === 'expired' ? 'down' : 'warn'"
              >{{ m.state === 'expired' ? '已过期' : '即将到期' }}</span>
              <span class="min-w-0 flex-1 truncate">{{ m.label }}</span>
            </span>
            <span class="text-[12px] text-ink-3">到期 {{ m.exp }} · {{ (m.left ?? 0) < 0 ? `已过期 ${-(m.left ?? 0)} 天` : `还有 ${m.left} 天` }}</span>
          </button>
        </template>
        <div
          v-else
          class="grid justify-items-center px-6 py-12 text-center"
        >
          <div class="grid h-11 w-11 place-items-center rounded-[12px] bg-accent-soft text-accent">
            <Package class="h-5 w-5" />
          </div>
          <div class="mt-3 text-[13.5px] font-semibold text-ink">
            材料都在有效期内
          </div>
          <div class="mt-1 max-w-[30ch] text-[12.5px] leading-[1.7] text-ink-3">
            临近到期时这里会提前提醒
          </div>
        </div>
      </div>
    </div>

    <div class="card mt-4 px-[18px] py-4">
      <div class="text-[15px] font-bold">
        在合作的项目
      </div>
      <div class="mt-0.5 text-[12.5px] text-ink-3">
        由我方商务把你加进项目，之后自动出现在这里
      </div>
      <div
        v-if="!myProjects.length"
        class="mt-2 text-[13px] text-ink-3"
      >
        <div class="text-[13.5px] font-semibold text-ink">
          还没有参与任何项目
        </div>
        <div class="mt-1 leading-[1.7]">
          等我方把你加进项目的供应商名单后，这里会列出项目与你的计价明细
        </div>
      </div>
      <RouterLink
        v-for="p in myProjects"
        :key="p.id"
        :to="`/portal/projects/${p.id}`"
        class="mt-3 flex items-center gap-3 rounded-[10px] border border-line px-4 py-3 text-[13px] transition-colors hover:border-accent"
      >
        <span class="min-w-0 flex-1 truncate font-semibold">{{ p.name }}</span>
        <span class="num text-[12px] text-ink-3">{{ p.id }}</span>
        <span
          class="badge"
          :class="p.state === '执行中' ? 'up' : 'plain'"
        >{{ p.state }}</span>
      </RouterLink>
    </div>

    <!-- 材料到期就地续期: 保存成功后 SUPPLIERS reactive 原地更新, 首页 KPI 与列表自动重算 -->
    <SupplierChangeDrawer
      v-if="editing && rec"
      :s="rec"
      for-supplier
      @close="editing = false"
      @saved="editing = false"
    />
  </div>
</template>
