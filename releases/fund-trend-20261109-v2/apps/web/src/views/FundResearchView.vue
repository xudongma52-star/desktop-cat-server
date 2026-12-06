<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { addFund, listFunds, readFund, removeFund, toggleFund } from '../api/funds'
import type { FundContext, FundWatch } from '../api/funds'
import { describeApiError } from '../api/http'
import FundNavChart from '../components/funds/FundNavChart.vue'
import FundEventLibrary from '../components/funds/FundEventLibrary.vue'
import FundEventDetail from '../components/funds/FundEventDetail.vue'
import FundHoldings from '../components/funds/FundHoldings.vue'

const route = useRoute(), router = useRouter()
const funds = ref<FundWatch[]>([]), selected = ref(''), detail = ref<FundContext | null>(null)
const loading = ref(true), reading = ref(false), busy = ref(false), error = ref(''), formError = ref('')
const adding = ref(false), code = ref(''), name = ref(''), date = ref('')
const dialog = ref<HTMLElement | null>(null)
watch(adding, async (open) => { if (open) { await nextTick(); dialog.value?.querySelector('input')?.focus() } })
function trapFocus(event: KeyboardEvent) {
  const items = dialog.value?.querySelectorAll<HTMLElement>('button:not(:disabled), input, select')
  if (!items?.length) return
  const first = items[0], last = items[items.length - 1]
  if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus() }
  else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus() }
}
let generation = 0
const report = computed(() => detail.value?.report?.data)
const watched = computed(() => funds.value.find(f => f.fundCode === selected.value))
const sections = [{ key: 'overview', name: '走势总览' }, { key: 'news', name: '公司新闻' }, { key: 'earnings', name: '财报业绩' }, { key: 'holdings', name: '基金持仓' }, { key: 'sources', name: '资料来源' }]
const view = computed(() => sections.some(s => s.key === route.query.view) ? String(route.query.view) : 'overview')
const company = computed(() => typeof route.query.company === 'string' ? route.query.company : '')
const activeEvent = computed(() => report.value?.events.find(e => e.id === route.query.article))
const recentEvents = computed(() => [...(report.value?.events ?? [])].sort((a, b) => b.publishedOn.localeCompare(a.publishedOn)).slice(0, 3))
const afterNavCount = computed(() => report.value?.events.filter(e => e.publishedOn > (report.value?.navHistory.at(-1)?.date ?? '')).length ?? 0)
const published = computed(() => detail.value?.report ? new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false }).format(new Date(detail.value.report.updatedAt)) : '')
const sourceMap = computed(() => new Map(report.value?.sources.map(s => [s.id, s]) ?? []))
function label(kind: string) { return ({ NEWS: '公司新闻', EARNINGS: '财报业绩', ANNOUNCEMENT: '重要公告' } as Record<string, string>)[kind] ?? kind }
function navigate(key: string, companyCode?: string) { void router.push({ query: { fund: selected.value, view: key, ...(date.value ? { date: date.value } : {}), ...(companyCode ? { company: companyCode } : {}) } }) }
function openEvent(id: string) { void router.push({ query: { ...route.query, article: id } }) }
function closeEvent() { const query = { ...route.query }; delete query.article; void router.replace({ query }) }
function fail(caught: unknown) { return describeApiError(caught, caught instanceof Error ? caught.message : '请求未完成，请重试。') }
async function selectFund(value: string, reportDate?: string, preserveArticle = false) {
  const current = ++generation
  selected.value = value; reading.value = true; error.value = ''; detail.value = null
  void router.replace({ query: { fund: value, view: view.value, ...(reportDate ? { date: reportDate } : {}), ...(preserveArticle && route.query.article ? { article: route.query.article } : {}) } })
  try {
    const result = await readFund(value, reportDate)
    if (current === generation) { detail.value = result; date.value = result.report?.reportDate ?? '' }
  } catch (caught) { if (current === generation) error.value = fail(caught) }
  finally { if (current === generation) reading.value = false }
}
async function load() {
  loading.value = true; error.value = ''
  try {
    funds.value = await listFunds()
    const preferred = typeof route.query.fund === 'string' ? route.query.fund : selected.value
    const chosen = funds.value.find(f => f.fundCode === preferred) ?? funds.value[0]
    if (chosen) await selectFund(chosen.fundCode, typeof route.query.date === 'string' ? route.query.date : undefined, true)
  } catch (caught) { error.value = fail(caught) }
  finally { loading.value = false }
}
async function save() {
  formError.value = ''
  if (!/^\d{6}$/.test(code.value.trim())) { formError.value = '请输入6位基金代码，保留前导零。'; return }
  busy.value = true
  try {
    funds.value = await addFund(code.value.trim(), name.value.trim())
    const added = code.value.trim(); adding.value = false; code.value = ''; name.value = ''
    await selectFund(added)
  } catch (caught) { formError.value = fail(caught) }
  finally { busy.value = false }
}
async function toggle() {
  if (!watched.value || busy.value) return
  busy.value = true; error.value = ''
  try { await toggleFund(selected.value, !watched.value.enabled); funds.value = await listFunds() }
  catch (caught) { error.value = fail(caught) }
  finally { busy.value = false }
}
async function remove() {
  if (busy.value) return
  busy.value = true; error.value = ''
  try {
    await removeFund(selected.value); funds.value = await listFunds(); generation++; detail.value = null; selected.value = ''
    const next = funds.value[0]
    if (next) await selectFund(next.fundCode)
    else void router.replace({ query: {} })
  } catch (caught) { error.value = fail(caught) }
  finally { busy.value = false }
}
onMounted(load)
</script>

<template>
  <div class="fund-page">
    <header class="research-heading">
      <div><p class="eyebrow">FOLLOW THE COMPANIES BEHIND YOUR FUNDS</p><h1>基金观察室<span>把持仓与重要信息，连在一起。</span></h1></div>
      <button class="add-button" @click="adding = true">＋ 添加关注</button>
    </header>
    <div v-if="error" class="error-box" role="alert">{{ error }} <button @click="load">重试</button></div>
    <div v-if="loading" class="loading-state" role="status">正在整理你的关注列表…</div>
    <div v-else-if="!funds.length && !error" class="empty-library">
      <div class="empty-orbit">◎</div><h2>从一只基金开始</h2><p>添加基金代码，持续关注它持仓公司的新闻、财报与重要变化。</p>
      <button class="add-button" @click="adding = true">添加第一只基金</button>
    </div>
    <div v-else-if="funds.length" class="research-layout">
      <aside class="watch-panel">
        <div class="panel-caption"><span>我的关注</span><small>{{ funds.length }} 只基金</small></div>
        <nav aria-label="关注基金列表">
          <button v-for="fund in funds" :key="fund.fundCode" :class="['watch-item', { selected: selected === fund.fundCode }]" :aria-current="selected === fund.fundCode ? 'page' : undefined" @click="selectFund(fund.fundCode)">
            <div><span class="fund-code">{{ fund.fundCode }}</span><small v-if="!fund.enabled">已暂停</small><small v-else-if="!fund.reportDate">待分析</small><span v-else class="watch-dot" aria-label="已有分析"></span></div>
            <strong>{{ fund.name === fund.fundCode ? '待核对基金名称' : fund.name }}</strong>
            <p>{{ fund.fundType || '新增关注' }}</p><span class="watch-date">{{ fund.reportDate ? `${fund.reportDate} · 最新报告` : '等待首次分析' }}</span>
          </button>
        </nav>
        <div class="watch-foot">看见公司变化<br>理解基金背后的投资。</div>
      </aside>
      <main class="report-panel">
        <div v-if="reading" class="loading-state" role="status">正在读取基金研究…</div>
        <template v-else-if="detail">
          <div class="fund-detail-heading">
            <div><p class="eyebrow">{{ selected }} <span>{{ watched?.fundType || '关注基金' }}</span></p><h2>{{ watched?.name }}</h2></div>
            <div class="watch-actions"><button :disabled="busy" @click="toggle">{{ watched?.enabled ? '暂停分析' : '恢复分析' }}</button><button :disabled="busy" @click="remove">移除关注</button></div>
          </div>
          <div v-if="watched?.lastError" role="alert" class="error-box">最近一次更新未完成：{{ watched.lastError }}</div>
          <div v-if="!watched?.enabled" class="paused-note">每日分析已暂停，已有研究仍可查看。</div>
          <div v-if="!report" class="empty-report"><span>01 / 等待研究</span><h3>关注已添加</h3><p>首次分析会核对基金身份与最新披露持仓，并关联公司新闻和财报。</p></div>
          <template v-else>
            <div class="report-navigation"><nav aria-label="基金研究分区"><button v-for="section in sections" :key="section.key" :aria-current="view === section.key ? 'page' : undefined" @click="navigate(section.key)">{{ section.name }}</button></nav><label>研究日期<select v-model="date" aria-label="报告日期" @change="selectFund(selected, date)"><option v-for="day in detail.dates" :key="day">{{ day }}</option></select></label></div>
            <template v-if="view === 'overview'">
              <FundNavChart :points="report.navHistory" :events="report.events" :currency="report.navCurrency" :source="sourceMap.get(report.navSourceId ?? '')" @open="openEvent" />
              <div v-if="afterNavCount" class="nav-news-note">有 {{ afterNavCount }} 条信息发布于最新净值日期之后，已保留在公司信息中，等待后续净值再观察。</div>
              <section class="daily-brief"><div class="brief-meta"><span class="brief-tag">今日研究速读</span><span v-if="report.status === 'PARTIAL'" class="partial-tag">部分资料待补</span><time>更新于 {{ published }}</time></div><p class="brief-summary">{{ report.summary }}</p></section>
              <div class="section-heading"><h3>近期公司信息<span>点开单条查看分析与原始来源</span></h3><button class="clear-filter" @click="navigate('news')">全部新闻 ↗</button></div>
              <div class="recent-information"><button v-for="event in recentEvents" :key="event.id" @click="openEvent(event.id)"><span>{{ label(event.kind) }} · {{ event.publishedOn }}</span><strong>{{ event.title }}</strong><small>查看详情 ↗</small></button></div>
              <section class="next-observations" v-if="report.observations.length"><p class="eyebrow">接下来，继续看</p><ol><li v-for="(observation, i) in report.observations" :key="i"><span>{{ String(i + 1).padStart(2, '0') }}</span>{{ observation }}</li></ol></section>
            </template>
            <FundEventLibrary v-else-if="view === 'news' || view === 'earnings'" :key="selected + date + view" :events="report.events" :holdings="report.holdings" :financial="view === 'earnings'" :company="company" @open="openEvent" />
            <template v-else-if="view === 'holdings'"><div class="section-heading"><h3>基金持仓<span>披露日期、投资路径与公司信息</span></h3></div><FundHoldings :report="report" :fund-code="selected" @company="navigate('news', $event)" /></template>
            <section v-else-if="view === 'sources'" class="research-sources"><h3>资料来源与分析范围</h3><ul class="limitations"><li v-for="(limit, i) in report.limitations" :key="i">{{ limit }}</li></ul><ol><li v-for="source in report.sources" :key="source.id"><a :href="source.url" target="_blank" rel="noopener noreferrer">{{ source.title }} ↗</a><small>{{ source.publisher }} · {{ source.publishedOn ? `发布于 ${source.publishedOn}` : '未注明发布日期' }}<template v-if="source.dataAsOf"> · 数据截至 {{ source.dataAsOf }}</template></small></li></ol></section>
            <FundEventDetail v-if="activeEvent" :key="activeEvent.id" :event="activeEvent" :holdings="report.holdings" :sources="report.sources" @close="closeEvent" />
          </template>
        </template>
      </main>
    </div>
    <div v-if="adding" class="dialog-backdrop" @click.self="!busy && (adding = false)">
      <section ref="dialog" class="add-dialog" role="dialog" aria-modal="true" aria-labelledby="add-fund-title" @keydown.tab="trapFocus" @keydown.esc="!busy && (adding = false)">
        <button class="close-dialog" aria-label="关闭添加关注" :disabled="busy" @click="adding = false">×</button><p class="eyebrow">建立你的观察列表</p><h2 id="add-fund-title">添加关注基金</h2>
        <form @submit.prevent="save"><label>基金代码<input v-model="code" autofocus inputmode="numeric" maxlength="6" placeholder="例如 110022" required /></label><label>基金名称 <small>选填，首次分析时核对</small><input v-model="name" maxlength="120" placeholder="便于识别的基金名称" /></label><p v-if="formError" role="alert" class="form-error">{{ formError }}</p><button class="add-button" :disabled="busy">{{ busy ? '正在添加…' : '添加关注' }}</button></form>
      </section>
    </div>
  </div>
</template>

<style scoped src="../styles/fund-research.css"></style>
