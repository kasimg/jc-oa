// @vitest-environment jsdom
// 渲染冒烟: 已实现页面 mount 后应出内容; 抛错则整个渲染链有问题
// /contracts 于 OPT-09 加入: 台账/要盯的两页签都吃 @/biz/contracts 规则层, mount 一次即验接线没断
// /cost 于 F92 加入: 视图本体 FinCostPanel, 单源断言见文件末
// /finboard 于 F93 加入: 视图本体 FinBoardPanel, 单源断言见文件末
import { describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, h } from 'vue'
import { flushPromises } from './helpers/flushPromises'
import App from '@/App.vue'
import FinBoardPanel from '@/components/FinBoardPanel.vue'
import FinCostPanel from '@/components/FinCostPanel.vue'
import InvoiceSummaryPanel from '@/components/InvoiceSummaryPanel.vue'
import CustMapPanel from '@/components/CustMapPanel.vue'
import { router } from '@/router'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, 渲染冒烟固定走显式 'mock' 轨 (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

const SESSION = JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' })

async function renderNode(node: Parameters<typeof createApp>[0]): Promise<string> {
  const app = createApp(node)
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  const html = el.innerHTML
  app.unmount()
  el.remove()
  return html
}

/** 最近一次 renderAt 落定的路由 path (卸载后 router.currentRoute 会漂, 断言在卸载前记的门面) */
let lastPath = ''

async function renderAt(path: string): Promise<string> {
  localStorage.setItem('oa-copy.session', SESSION)
  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  const el = document.createElement('div')
  document.body.appendChild(el)
  await router.push(path)
  await router.isReady()
  app.mount(el)
  await flushPromises()
  lastPath = router.currentRoute.value.path
  const html = el.innerHTML
  app.unmount()
  el.remove()
  return html
}

/** 独立挂载无路由上下文时 OaTable 默认 business 模块色；对照财务路由页正文时将表色替换为目标模块色 */
function withTableModuleColor(html: string, mod: 'finance'): string {
  return html
    .replaceAll('data-module-color="business"', `data-module-color="${mod}"`)
    .replaceAll('--tbl-mod: var(--color-mod-business);', `--tbl-mod: var(--color-mod-${mod});`)
}

/** 挂载某页后按文案依次点按钮（切页签 / 开抽屉），返回最终 HTML —— 共用组件在「非默认页签」里的单源断言用 */
async function renderAtClicks(path: string, clickTexts: string[]): Promise<string> {
  localStorage.setItem('oa-copy.session', SESSION)
  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  const el = document.createElement('div')
  document.body.appendChild(el)
  await router.push(path)
  await router.isReady()
  app.mount(el)
  await flushPromises()
  try {
    for (const t of clickTexts) {
      let btn = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes(t))
      if (!btn) {
        // 二级功能页签已随 useSubTabs 迁入 DualRailNav；直达非主业务分组时若分组默认折叠，先展开当前分组再点子页签
        const groupName = String(router.currentRoute.value.meta.group ?? '')
        if (groupName) {
          const groupBtn = [...el.querySelectorAll<HTMLButtonElement>('[data-test="rail-group-toggle"]')]
            .find((b) => b.getAttribute('aria-label') === groupName && b.getAttribute('aria-expanded') === 'false')
          if (groupBtn) {
            groupBtn.click()
            await flushPromises()
            btn = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes(t))
          }
        }
      }
      if (!btn) {
        const more = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith('更多') || b.getAttribute('aria-label') === '更多操作')
        if (more) {
          more.click()
          await flushPromises()
          btn = [...document.body.querySelectorAll('button')].find((b) => b.textContent?.includes(t))
        }
      }
      expect(btn, `未找到文案为「${t}」的按钮`).toBeTruthy()
      btn?.click()
      await flushPromises()
    }
    return el.innerHTML
  } finally {
    app.unmount()
    el.remove()
  }
}

// '/dashboard' 保留在清单里: 2026-11-15 工作台退役后它是 redirect 到 /mine 的旧地址,
// push 会真跟一次重定向 —— 断言有内容即证「旧地址仍可达」, 不是删项了事。
describe.each(['/dashboard', '/messages', '/mine', '/sysadmin', '/contracts', '/cost', '/finboard', '/invoices', '/exptree', '/coacct', '/acctsubject'])('页面渲染 %s', (path) => {
  // 15s 单测超时 (默认 5s): 重型页 (如 /sysadmin) mount 在 fast 并行泳道 CPU 争抢下易超 5s 假红 (2026-12-17 固资数据权限刀实测隔离 536ms / 满载 >5s), 内容断言不变只给足余量
  it('mount 后有内容', async () => {
    const html = await renderAt(path)
    expect(html.length).toBeGreaterThan(500)
    if (path === '/dashboard') expect(lastPath).toBe('/mine') // 旧工作台地址折到员工中心
  }, 15000)
})

describe('票据管理 /invoices (F94)', () => {
  it('明细表是销项+进项(含结算单合成行)合并的一张表', async () => {
    const html = await renderAt('/invoices')
    expect(html).toContain('票据管理')
    expect(html).toContain('来自结算单') // 进项合成行副行 —— 单源走 settles.inputInvoiceRows
    // 待认证 KPI foot「进项抵扣方式」与表下「不在这里上传」info 块已随 2026-11-02 提示文案精简退役
  })
  it('invoiceStats 语义: 红冲=金额为负且不剔合计、待认证=进项抵扣方式', async () => {
    const { invoiceStats } = await import('@/data/invoices')
    const s = invoiceStats([
      { dir: '销项', amount: 100, deduct: '全额抵扣' },
      { dir: '销项', amount: -30, deduct: '全额抵扣' },
      { dir: '进项', amount: 50, deduct: '待认证' },
      { dir: '进项', amount: 0, deduct: '待认证' },
    ])
    expect(s).toEqual({ out: 2, outAmount: 70, in: 2, inAmount: 50, red: 1, pending: 2 })
  })
})

describe('支出分类 /exptree (F96)', () => {
  it('挂点卡 + 树一级节点 + 备注映射表 + 自检块都出数', async () => {
    const html = await renderAt('/exptree')
    // 三段边界声明块与自检卡「不会被「服务费」抢走」分句已随 2026-11-02 提示文案精简退役
    expect(html).toContain('单据分类挂点')
    expect(html).toContain('生产成本-项目成本 / 外协采购') // 结算挂点默认 E2-4 全路径
    expect(html).toContain('生产成本-管理成本') // 树一级节点
    expect(html).toContain('这一档下还没有细目') // E9 其他无子项
    expect(html).toContain('备注映射（10）') // 种子 M1–M10
    expect(html).toContain('备注映射自检') // 自检卡
  })
  it('报销列表「用途」列仍出全路径文本 (单源切换后 expNodeName 派生回归)', async () => {
    const html = await renderAtClicks('/reim', ['全部'])
    expect(html).toContain('生产成本-管理成本 / 差旅费') // E3-5 派生自 EXP_TREE, 与旧扁平列表逐字同
    expect(html).toContain('生产成本-项目成本 / 技术服务费') // E2-2
  })
})

describe('公司账户 /coacct (F97)', () => {
  it('账户列表默认签: 六列表 + 两枚还款账户都出数', async () => {
    const html = await renderAt('/coacct')
    expect(html).toContain('公司账户')
    expect(html).toContain('1101 2340 0900 2231') // 账号原样带空格 (mono 列)
    expect(html).toContain('还款账户')
    expect(html).not.toContain('还没有录入公司账户') // 种子 9 户 → 不走空态
    // 副题/KPI foot/「不是一张表」info 块已随 2026-11-02 提示文案精简退役
  })
  it('概览签: 3 KPI 出数 (统计移入概览签, 不再压列表签上方)', async () => {
    const html = await renderAtClicks('/coacct', ['概览'])
    expect(html).toContain('账户总数')
    expect(html).toContain('普通账户')
    expect(html).toContain('还款账户')
  })
})

describe('会计科目 /acctsubject (F98)', () => {
  it('只读双页签：默认科目表 63 行 + 编码树推导的分组行底色', async () => {
    const html = await renderAt('/acctsubject')
    expect(html).toContain('导出科目表')
    // 刀3批4 迁 OaTable: 原无分页迁后带统一分页 (20/页) → 1 表头 + 20 当页
    expect((html.match(/<tr/g) || []).length).toBe(21)
    expect(html).toContain('　银行存款') // 推导为明细 → 名称前置全角空格
    // 副题与「明细科目由编码树推导…」info/warn 条已随 2026-11-02 提示文案精简退役
    expect(html).toContain('bg-panel-2') // 1221 这类汇总行的 grp 底色
    expect(html).not.toContain('这份映射是建议稿') // 映射页签未切过去 → 不预先渲染
  })
})

describe('成本视图单源 (F92)', () => {
  it('/cost 独立页渲染的就是 FinCostPanel 这一份视图', async () => {
    const panel = await renderNode(FinCostPanel)
    expect(panel).toContain('成本分类汇总')
    // 正文逐字相同（仅 OaTable 在路由页内自动附加财务模块色）—— 有人另抄一份成本视图，这里先红
    // (/finanalysis 双页签壳已随 2026-10-02 菜单收口退出, 规范入口就是 /cost)
    const costHtml = await renderAt('/cost')
    expect(costHtml).toContain('data-module-color="finance"')
    expect(costHtml).toContain(withTableModuleColor(panel, 'finance'))
  })
})

describe('看板视图单源 (F93)', () => {
  it('/finboard 独立页渲染的就是 FinBoardPanel 这一份视图', async () => {
    const panel = await renderNode(FinBoardPanel)
    expect(panel).toContain('已开票信息')
    // /finboard 直挂组件（路由页内 OaTable 自动附加财务模块色）
    const boardHtml = await renderAt('/finboard')
    expect(boardHtml).toContain('data-module-color="finance"')
    expect(boardHtml).toContain(withTableModuleColor(panel, 'finance'))
  })
})

describe('开票汇总表单源 (F95)', () => {
  it('/invoices「开票汇总表」页签与 /ar 销项发票同名子页签渲染的是同一份视图', async () => {
    const panel = await renderNode(InvoiceSummaryPanel)
    expect(panel).toContain('全年开票营收')
    // 两处正文渲染同一份汇总表视图（主框架内导出动作收敛至顶栏，表头与主体保持一致）
    const invHtml = await renderAtClicks('/invoices', ['开票汇总表'])
    const arHtml = await renderAtClicks('/ar', ['销项发票', '开票汇总表'])
    const marker = '全年开票营收（含税） 数据统计表'
    expect(invHtml).toContain(marker)
    expect(arHtml).toContain(marker)
    expect(invHtml).toContain('data-test="topbar-action-btn"')
    expect(arHtml).toContain('data-test="topbar-action-btn"')
  })
})

describe('客户名称映射单源 (F95)', () => {
  it('/invoices 映射抽屉与 /ar 销项发票「客户名称映射」子页签渲染的是同一份视图', async () => {
    const panel = await renderNode(CustMapPanel)
    expect(panel).toContain('PDF 全称')
    // /invoices 页头「客户名称映射」开抽屉；/ar 先切销项发票再切映射子页签 —— 表格与弹窗同源（路由页内 OaTable 自动附加财务模块色）
    const expected = withTableModuleColor(panel, 'finance')
    expect(await renderAtClicks('/invoices', ['客户名称映射'])).toContain(expected)
    expect(await renderAtClicks('/ar', ['销项发票', '客户名称映射'])).toContain(expected)
  })
})

describe('DataLoadBanner 域级警示条 (L23 换水失败显式化)', () => {
  it('无错误不渲染; BOOT_ERRORS 有错才出「数据加载失败」+ 重试钮, 点重试回调页面传入的动作', async () => {
    const { BOOT_ERRORS } = await import('@/data/helpers')
    const { default: Banner } = await import('@/components/DataLoadBanner.vue')
    let retried = 0
    const app = createApp({ render: () => h(Banner, { tag: 'asset', retry: () => { retried += 1 } }) })
    app.use(createPinia())
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await flushPromises()
    expect(el.innerHTML).not.toContain('数据加载失败') // 无错不渲染 (v-if 注释节点)

    BOOT_ERRORS['asset'] = '连不上服务器，请检查网络或稍后再试'
    await flushPromises()
    expect(el.innerHTML).toContain('数据加载失败')
    expect(el.innerHTML).toContain('连不上服务器')
    const btn = el.querySelector('button')
    btn?.click()
    await flushPromises()
    expect(retried).toBe(1) // 重试回调打到页面传入的 ensureX

    delete BOOT_ERRORS['asset'] // 落位清错误 → 警示条消失
    await flushPromises()
    expect(el.innerHTML).not.toContain('数据加载失败') // 错误清除 → 警示条消失
    app.unmount()
    el.remove()
  })
})

// 结算四面板 mount 冒烟 (2026-10-14 A4 第七刀, 自 views/settle 抽出): /settle walk 只走默认页签,
// ③④⑤ 页签互斥挂载走不到 —— 这里逐只 mount 一次, 防拆分接线断在别的页签上
import SettleRecordPanel from '@/components/SettleRecordPanel.vue'
import SettleUrgePanel from '@/components/SettleUrgePanel.vue'

describe('结算面板组件 mount (A4 第七刀拆分冒烟)', () => {
  it('RecordPanel 出列表与待办区 (含 RouterLink, 挂 router; 审批链底部卡随样式统一刀4 删除)', async () => {
    localStorage.setItem('oa-copy.session', SESSION)
    const app = createApp(SettleRecordPanel)
    app.use(createPinia())
    app.use(router)
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await flushPromises()
    const html = el.innerHTML
    app.unmount()
    el.remove()
    expect(html).toContain('待你处理')
  })
  it('UrgePanel 出催促看板与催促记录', async () => {
    const html = await renderNode(h(SettleUrgePanel))
    expect(html).toContain('未完成情况（按项目经理）')
    expect(html).toContain('催促记录')
  })
})
