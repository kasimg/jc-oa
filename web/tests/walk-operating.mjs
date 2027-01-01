/**
 * 经营看板真实浏览器端到端验收 (operating-accounts ticket 09):
 *   BASE=http://localhost:5184 W_USER=zhoumin W_PASS=DevSmoke123 \
 *   PM_USER=zhaoyifan PM_PASS=DevSmoke123 node tests/walk-operating.mjs
 *
 * 覆盖: 早期开工项目在目标月有交易 → 筛选月份 → 切换客户/负责人 → 卡片/趋势/排名/明细/导出一致;
 *       金额下钻到项目×月明细与原始单据 → 返回保持期间/筛选/页签/滚动位置;
 *       保存个人视图 → 改条件 → 重开视图恢复条件; 重命名/删除;
 *       跨权限账号 (PM) 隐藏客户侧价格/项目利润且无导出入口.
 *
 * 前置: 已用 scripts/dev.sh 起非槽 1 环境; dev 库已重置 seed 且目标月有交易 (可用 E2E_MONTH 指定,
 *       缺省从当月往前探测有数据月份). 本脚本只读 + 对个人视图做新增/重命名/删除, 不改业务单据.
 */
import { openBrowser, Walk } from './helpers/cdp.mjs'

const BASE = (process.env.BASE || 'http://localhost:5184').replace(/\/+$/, '')
const PASS = process.env.W_PASS || 'DevSmoke123'
const USER = process.env.W_USER || 'zhoumin'
const PM_USER = process.env.PM_USER || 'zhaoyifan'
const PM_PASS = process.env.PM_PASS || PASS

const wait = (ms) => new Promise((r) => setTimeout(r, ms))
let fail = 0
let targetMonth = ''
const ok = (name, cond, extra = '') => {
  if (cond) console.log(`  ✓ ${name}`)
  else { fail++; console.log(`  ✗ ${name}${extra ? ' — ' + extra : ''}`) }
}

function monthStr(d) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

async function login(walk, user, pass) {
  await walk.goto(`${BASE}/login`)
  for (let i = 0; i < 100; i++) {
    if (await walk.evalJs('!!document.querySelector("#login-user")').catch(() => false)) break
    await wait(200)
  }
  await walk.evalJs(
    `(()=>{const set=(el,v)=>{const s=Object.getOwnPropertyDescriptor(el.constructor.prototype,'value').set;s.call(el,v);el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}))};` +
    `set(document.querySelector('#login-user'), ${JSON.stringify(user)});` +
    `set(document.querySelector('#login-password'), ${JSON.stringify(pass)});return 1})()`,
  )
  await walk.evalJs('document.querySelector("button[type=submit]").click()')
  for (let i = 0; i < 150; i++) {
    const p = await walk.evalJs('location.pathname').catch(() => '/login')
    if (p && p !== '/login') return
    await wait(200)
  }
  throw new Error(`登录超时: ${user}`)
}

async function api(walk, path) {
  const raw = await walk.evalJs(
    `fetch(${JSON.stringify('/api/' + path)}, { credentials: 'include', cache: 'no-store' }).then(r => r.text())`)
  return JSON.parse(raw)
}

async function waitIdle(walk, stableMs = 500, timeout = 30000) {
  const deadline = Date.now() + timeout
  let idleSince = 0
  while (Date.now() < deadline) {
    if (walk.inflight.size === 0) {
      if (!idleSince) idleSince = Date.now()
      if (Date.now() - idleSince >= stableMs) return
    } else {
      idleSince = 0
    }
    await wait(100)
  }
}

async function waitFor(walk, expr, timeout = 20000) {
  const deadline = Date.now() + timeout
  while (Date.now() < deadline) {
    const hit = await walk.evalJs(`Boolean(${expr})`).catch(() => false)
    if (hit) return true
    await wait(150)
  }
  return false
}

async function setValue(walk, selector, value) {
  await walk.evalJs(
    `(()=>{const el=document.querySelector(${JSON.stringify(selector)});if(!el)return false;` +
    `const proto=el instanceof HTMLInputElement?HTMLInputElement.prototype:HTMLSelectElement.prototype;` +
    `const s=Object.getOwnPropertyDescriptor(proto,'value').set;s.call(el,${JSON.stringify(value)});` +
    `el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));return true})()`)
}

async function fillSearch(walk, testKey, value) {
  await setValue(walk, `[data-test="${testKey}"] input, input[data-test="${testKey}"]`, value)
  await wait(450) // OaSearch 防抖 300ms
  await waitIdle(walk, 450)
}

async function filterValueOf(walk, selector) {
  return await walk.evalJs(`(()=>{const el=document.querySelector(${JSON.stringify(selector)});if(!el)return '';return el.value || (el.textContent||'').trim()})()`)
}

async function pickMonth(walk, selector, ym) {
  await walk.evalJs(`(()=>{const el=document.querySelector(${JSON.stringify(selector)});if(!el)return false;el.click();return true})()`)
  await wait(150)
  const year = ym.slice(0, 4)
  await walk.evalJs(`(()=>{const p=document.querySelector('[data-testid="oa-date-popover"]');if(!p)return false;const label=p.textContent||'';if(!label.includes(${year}年')){const btn=p.querySelector('button[aria-label="下一年"],button[aria-label="上一年"]');for(let i=0;i<20;i++){const t=document.querySelector('[data-testid="oa-date-popover"]')?.textContent||'';if(t.includes(${year}年'))break;const dir=Number(${year})>Number((t.match(/(\d{4})年/)||[])[1]||year)?'下一年':'上一年';document.querySelector('[data-testid="oa-date-popover"] button[aria-label="'+dir+'"]')?.click()} }return true})()`)
  await wait(100)
  const picked = await walk.evalJs(`(()=>{const b=document.querySelector('[data-testid="oa-date-popover"] [data-month="${ym}"]');if(!b)return false;b.click();return true})()`)
  await wait(300)
  return picked
}


async function viewHasOption(walk, name) {
  await walk.evalJs(`(()=>{const r=document.querySelector('[data-test="view-select"]');const inp=r?.querySelector('input');if(!inp)return false;inp.focus();inp.click();return true})()`)
  await wait(150)
  const hit = await walk.evalJs(`[...document.querySelectorAll('[role="option"]')].some(o=>(o.textContent||'').includes(${JSON.stringify(name)}))`)
  await walk.evalJs(`(()=>{const r=document.querySelector('[data-test="view-select"]');r?.querySelector('input')?.click();return true})()`)
  await wait(100)
  return hit
}
async function pickView(walk, name) {
  await walk.evalJs(`(()=>{const r=document.querySelector('[data-test="view-select"]');const inp=r?.querySelector('input');if(!inp)return false;inp.focus();inp.click();return true})()`)
  await wait(150)
  const hit = await walk.evalJs(`(()=>{const opts=[...document.querySelectorAll('[role="option"]')];const b=opts.find(o=>(o.textContent||'').includes(${JSON.stringify(name)}));if(!b)return false;b.dispatchEvent(new MouseEvent('mousedown',{bubbles:true}));b.click();return true})()`)
  await wait(300)
  return hit
}

function fmtMoney(v) {
  if (v === null || v === undefined || v === '') return '—'
  const n = Number(v)
  if (!Number.isFinite(n)) return String(v)
  return n.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

async function discoverMonth(walk) {
  if (process.env.E2E_MONTH) return { month: process.env.E2E_MONTH, rows: null }
  const now = new Date()
  for (let k = 0; k < 8; k++) {
    const d = new Date(now.getFullYear(), now.getMonth() - k, 1)
    const month = monthStr(d)
    const ov = await api(walk, `operatingOverview?periodType=month&month=${month}`)
    const rows = ov?.data?.rows || []
    if (rows.length) return { month, rows }
  }
  return { month: monthStr(now), rows: [] }
}

async function checkConsistency(walk, label, filterState, metricKey) {
  // 页面当前筛选对应的服务端结果 (同会话同 query), 验证卡片/趋势/排名/明细与接口一致
  const params = new URLSearchParams({ periodType: 'month', month: filterState.month })
  if (filterState.customer) params.set('customer', filterState.customer)
  if (filterState.owner) params.set('owner', filterState.owner)
  const qs = params.toString()
  const sum = (await api(walk, `operatingSummary?${qs}`)).data.rows
  const ov = (await api(walk, `operatingOverview?${qs}`)).data.rows || []
  const trend = (await api(walk, `operatingAnalysis?${qs}&view=trend&dimension=project&sort=${metricKey}`)).data.rows || []
  const ana = (await api(walk, `operatingAnalysis?${qs}&view=projectPnl&dimension=project&sort=${metricKey}`)).data.rows || []

  const kpiText = await walk.evalJs('document.querySelector(\'[data-test="kpi-projectReceivable"]\')?.textContent?.trim() || ""')
  const expectedKpi = fmtMoney(sum.period.projectReceivable)
  ok(`${label}: KPI 项目应收与汇总接口一致 (${expectedKpi})`, kpiText === expectedKpi, `DOM=${kpiText} API=${expectedKpi}`)

  const trendMonth = trend.filter((r) => r.month === filterState.month)
  const trendSum = trendMonth.reduce((acc, r) => acc + Number(r.current?.[metricKey] || 0), 0)
  const trendText = await walk.evalJs(`document.querySelector('[data-test="trend-point-${filterState.month}"]')?.textContent?.trim() || ''`)
  ok(`${label}: 趋势图目标月与接口一致`,
    trendText.includes(fmtMoney(trendSum.toFixed(2))), `DOM=${trendText.replace(/\s+/g, ' ')} API=${fmtMoney(trendSum.toFixed(2))}`)

  const sortedAna = [...ana].sort((a, b) => Number(b.current?.[metricKey] || 0) - Number(a.current?.[metricKey] || 0))
  if (sortedAna.length) {
    const top = sortedAna[0]
    const expectedTop = fmtMoney(top.current?.[metricKey])
    const rankText = await walk.evalJs('document.querySelector(\'[data-test="ranking-chart"]\')?.textContent || ""')
    ok(`${label}: 排名图首位金额与接口一致 (${expectedTop})`, rankText.includes(expectedTop), rankText.slice(0, 160))
  }
  const projectCount = ov.length
  const rowCount = await walk.evalJs('document.querySelectorAll(\'[data-test^="expand-"]\').length')
  ok(`${label}: 明细表行数与总览接口一致 (${projectCount})`, rowCount === projectCount, `DOM=${rowCount} API=${projectCount}`)
  return { sum, ov, ana, trend }
}

async function runMain() {
  const browser = await openBrowser()
  const walk = await new Walk(browser).open()
  try {
    await login(walk, USER, PASS)
    await walk.goto(`${BASE}/operating`)
    await walk.ready({ minText: 50, label: 'operating' })
    await waitIdle(walk)

    const found = await discoverMonth(walk)
    const month = found.month
    targetMonth = month
    const overview = found.rows || (await api(walk, `operatingOverview?periodType=month&month=${month}`)).data.rows || []
    ok(`目标月 ${month} 存在有交易项目`, overview.length > 0, `rows=${overview.length}`)
    const row = overview[0] || {}
    const customer = process.env.E2E_CUSTOMER || row.customerShort || row.customerName || row.customer || ''
    const owner = process.env.E2E_OWNER || row.owner || ''
    const project = process.env.E2E_PROJECT || row.proj || ''
    const other = overview.find((r) => (r.customerShort || r.customer) !== (row.customerShort || row.customer)
      && r.owner && r.owner !== row.owner)
    const customer2 = other ? (other.customerShort || other.customerName || other.customer) : customer
    const owner2 = other ? other.owner : owner
    console.log(`  数据: month=${month} project=${project} customer=${customer}/${customer2} owner=${owner}/${owner2}`)

    // 1) 筛选月份 + 项目 (验证早期开工项目在目标月可见; 业务月份含更早月份则记录)
    await pickMonth(walk, '[data-test="filter-month"]', month)
    await wait(300)
    await waitIdle(walk, 500)
    ok('切换月份后期间摘要同步', await waitFor(walk,
      `document.querySelector('[data-test="summary-period"]')?.textContent?.includes(${JSON.stringify(month)})`))
    if (project) await fillSearch(walk, 'filter-project', project)
    await checkConsistency(walk, '月份+项目', { month, customer: '', owner: '' }, 'projectBalance')

    // 2) 切换客户与负责人, 验证卡片/趋势/排名/明细/导出一致
    if (customer) await fillSearch(walk, 'filter-customer', customer)
    if (owner) await fillSearch(walk, 'filter-owner', owner)
    await checkConsistency(walk, '客户+负责人', { month, customer, owner }, 'projectBalance')
    ok('URL 保留统计期间与筛选条件', await waitFor(walk,
      `location.search.includes(${JSON.stringify('month=' + month)}) && location.search.includes(${JSON.stringify('customer=')}) && location.search.includes(${JSON.stringify('owner=')})`))

    if (customer2 !== customer || owner2 !== owner) {
      if (customer2) await fillSearch(walk, 'filter-customer', customer2)
      if (owner2) await fillSearch(walk, 'filter-owner', owner2)
      await checkConsistency(walk, '切换客户/负责人', { month, customer: customer2, owner: owner2 }, 'projectBalance')
      if (customer) await fillSearch(walk, 'filter-customer', customer)
      if (owner) await fillSearch(walk, 'filter-owner', owner)
      await waitIdle(walk, 450)
    }

    // 3) 导出当前视图: 拦截 fetch 请求体与二进制头, 验证与当前筛选一致
    await walk.evalJs(`(()=>{window.__e2eExport={body:null,size:0,head:''};const of=window.fetch;` +
      `window.fetch=async function(input,init){const url=typeof input==='string'?input:(input&&input.url)||'';` +
      `if(url.includes('/api/operating/export')){window.__e2eExport.body=init&&init.body?String(init.body):'';` +
      `const res=await of.apply(this,arguments);const buf=new Uint8Array(await res.clone().arrayBuffer());` +
      `window.__e2eExport.size=buf.length;window.__e2eExport.head=String.fromCharCode(buf[0]||0,buf[1]||0);return res}` +
      `return of.apply(this,arguments)};return 1})()`)
    await walk.evalJs('document.querySelector(\'[data-test="operating-export"]\')?.click()')
    await waitFor(walk, 'window.__e2eExport && window.__e2eExport.size > 0', 15000)
    const exp = JSON.parse(await walk.evalJs('JSON.stringify(window.__e2eExport || {})'))
    const expBody = (() => { try { return JSON.parse(exp.body || '{}') } catch { return {} } })()
    ok('导出 xlsx 二进制 (PK 头)', exp.head === 'PK' && exp.size > 100, JSON.stringify(exp).slice(0, 160))
    ok('导出请求体携带当前期间与客户/负责人筛选',
      expBody.month === month && expBody.customer === customer && expBody.owner === owner && expBody.periodType === 'month',
      JSON.stringify(expBody))

    // 4) 下钻到原单并返回: 滚动位置/筛选/期间/当前页签保持
    await walk.evalJs('window.scrollTo(0, 240)')
    await wait(200)
    const scrollBefore = await walk.evalJs('window.scrollY')
    const clickedDrill = await walk.evalJs(`(()=>{const b=document.querySelector('[data-test="amount-projectReceivable"], [data-test="amount-supplierPayable"], [data-test="amount-projectBalance"]');if(!b)return false;b.click();return true})()`)
    ok('金额可点击进入下钻抽屉', clickedDrill === true)
    await waitFor(walk, '!!document.querySelector(\'[data-test="operating-drill-drawer"]\')')
    const drillPeriod = await walk.evalJs('document.querySelector(\'[data-test="drill-period"]\')?.textContent || ""')
    ok('下钻抽屉携带当前统计期间 (不重置为全周期)', drillPeriod.includes(month), drillPeriod)
    const openedSource = await walk.evalJs(`(()=>{const b=document.querySelector('[data-test="drill-source-open"], [data-test="drill-payable-source-open"]');if(!b)return false;b.click();return true})()`)
    ok('明细行可下钻到原始单据', openedSource === true)
    await waitFor(walk, '!!document.querySelector(\'[data-test="drill-back"]\')')
    const sourceText = await walk.evalJs('document.querySelector(\'[data-test="operating-drill-drawer"]\')?.textContent || ""')
    ok('原始单据抽屉展示来源分节', /客户结算|销项发票|应收单与回款|供应商结算|统一业务时间线|当前身份无权/.test(sourceText))
    await walk.evalJs('document.querySelector(\'[data-test="drill-back"]\')?.click()')
    await wait(200)
    await walk.evalJs(`(()=>{const d=document.querySelector('[data-test="operating-drill-drawer"]');if(!d)return 1;` +
      `const btn=d.closest('.fixed')?.querySelector('button.icon-btn');if(btn)btn.click();return 1})()`)
    await wait(300)
    ok('下钻返回后月份/客户/负责人筛选保持',
      (await filterValueOf(walk, '[data-test="filter-month"]')) === month
      && (await filterValueOf(walk, 'input[data-test="filter-customer"]')) === customer
      && (await filterValueOf(walk, 'input[data-test="filter-owner"]')) === owner)
    const scrollAfter = await walk.evalJs('window.scrollY')
    ok('下钻返回后列表滚动位置保持', Math.abs(scrollAfter - scrollBefore) <= 2, `before=${scrollBefore} after=${scrollAfter}`)

    // 路由跳原单页再返回 (KeepAlive 恢复期间/筛选/滚动)
    await walk.evalJs(`(()=>{const b=[...document.querySelectorAll('a')].find(a=>(a.getAttribute('href')||'').includes('/reconcile'));if(b){b.click();return true}return false})()`)
    const went = await waitFor(walk, 'location.pathname.startsWith("/reconcile")', 5000)
    if (went) {
      await wait(400)
      await walk.evalJs('history.back()')
      await waitFor(walk, 'location.pathname === "/operating"', 8000)
      await walk.ready({ minText: 50, label: 'operating-back' })
      await waitIdle(walk, 450)
      ok('从原单页返回后期间/筛选/页签保持',
        (await filterValueOf(walk, '[data-test="filter-month"]')) === month
        && (await filterValueOf(walk, 'input[data-test="filter-customer"]')) === customer
        && (await filterValueOf(walk, 'input[data-test="filter-owner"]')) === owner)
      const scrollRestored = await walk.evalJs('window.scrollY')
      ok('从原单页返回后滚动位置保持', Math.abs(scrollRestored - scrollBefore) <= 4, `before=${scrollBefore} restored=${scrollRestored}`)
    } else {
      console.log('  · 原单页直链未出现在当前视图, 跳过跨页返回 (下钻抽屉返回已验)')
    }

    // 5) 个人常用视图: 保存 → 改条件 → 重开恢复 → 重命名 → 删除
    const viewName = `E2E视图-${Date.now().toString(36)}`
    await setValue(walk, 'input[data-test="view-name"]', viewName)
    await walk.evalJs('document.querySelector(\'[data-test="view-save"]\')?.click()')
    ok('保存个人视图后出现在视图下拉', await waitFor(async () => await viewHasOption(walk, viewName), 10000))
    await pickMonth(walk, '[data-test="filter-month"]', '2020-01')
    await waitIdle(walk, 450)
    await pickView(walk, viewName)
    await waitIdle(walk, 450)
    ok('重开个人视图恢复统计期间/筛选',
      (await filterValueOf(walk, '[data-test="filter-month"]')) === month
      && (await filterValueOf(walk, 'input[data-test="filter-customer"]')) === customer
      && (await filterValueOf(walk, 'input[data-test="filter-owner"]')) === owner,
      `month=${await filterValueOf(walk, '[data-test="filter-month"]')}`)
    const renamed = `E2E改名-${Date.now().toString(36)}`
    await setValue(walk, 'input[data-test="view-name"]', renamed)
    await walk.evalJs('document.querySelector(\'[data-test="view-update"]\')?.click()')
    ok('重命名个人视图成功', await waitFor(async () => await viewHasOption(walk, renamed), 10000))
    await walk.evalJs('document.querySelector(\'[data-test="view-delete"]\')?.click()')
    ok('删除个人视图成功', await waitFor(async () => !(await viewHasOption(walk, renamed)), 10000))
    ok('页面全程无 JS 异常', walk.realErrors().length === 0, walk.realErrors().slice(0, 3).join(' | '))
  } finally {
    await browser.close()
  }
}

async function runPm() {
  const browser = await openBrowser()
  const walk = await new Walk(browser).open()
  try {
    await login(walk, PM_USER, PM_PASS)
    await walk.goto(`${BASE}/operating`)
    await walk.ready({ minText: 50, label: 'operating-pm' })
    await waitIdle(walk, 500)
    const hint = await walk.evalJs('!!document.querySelector(\'[data-test="restricted-hint"]\')')
    ok('跨权限 PM: 显示受限提示', hint)
    const kpi = await walk.evalJs('document.querySelector(\'[data-test="kpi-projectReceivable"]\')?.textContent?.trim() || ""')
    ok('跨权限 PM: 项目应收卡片为 — (被隐藏)', kpi === '—', kpi)
    const pmMonth = process.env.E2E_MONTH || targetMonth || monthStr(new Date())
    const pmSum = (await api(walk, 'operatingSummary?periodType=month&month=' + pmMonth))?.data?.rows || {}
    const payable = await walk.evalJs('document.querySelector(\'[data-test="kpi-supplierPayable"]\')?.textContent?.trim() || ""')
    if (pmSum.period?.supplierPayable) {
      ok('跨权限 PM: 执行侧供应商应付仍可见且与接口一致', payable === fmtMoney(pmSum.period.supplierPayable), payable)
    }
    const leak = await walk.evalJs('document.body.innerText.includes("客户侧金额") && !document.querySelector(\'[data-test="amount-projectReceivable"]\')')
    ok('跨权限 PM: 页面不渲染客户侧金额下钻按钮', leak)
    const exportBtn = await walk.evalJs('!!document.querySelector(\'[data-test="operating-export"]\')')
    ok('跨权限 PM: 无导出入口', !exportBtn)
    const apiResp = await api(walk, 'operatingOverview?periodType=month&month=' + pmMonth)
    const rows = apiResp?.data?.rows || []
    const hiddenOk = rows.every((r) => !('projectReceivable' in (r.period || {}))
      && !('projectBalance' in (r.period || {})) && !('revenueLatestAmount' in (r.forecast || {}))
      && !('customerName' in r))
    ok('跨权限 PM: 接口响应不含客户价格/项目利润/客户全称', hiddenOk, JSON.stringify(rows[0] || {}).slice(0, 200))
    ok('PM 页面全程无 JS 异常', walk.realErrors().length === 0, walk.realErrors().slice(0, 3).join(' | '))
  } finally {
    await browser.close()
  }
}

console.log(`\n— 经营看板浏览器 E2E: ${BASE} —`)
try {
  await runMain()
  await runPm()
} catch (e) {
  fail++
  console.log(`  ✗ E2E 执行异常: ${String(e && e.message || e).slice(0, 400)}`)
}
console.log(`\n结果：${fail ? '未通过' : '通过'} (${fail} 失败)`)
process.exit(fail ? 1 : 0)
