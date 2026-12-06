<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { apiRequest } from '../api/http'
import { useAuthStore } from '../stores/auth'
import { articleSource, field, readingSections } from '../teachingArticle'
import TeachingResearchTasks from '../components/TeachingResearchTasks.vue'

const auth = useAuthStore()

interface Entry { recordId: number; title: string; content: string; updatedAt: string }

const categories = ['全部', '教改文章', '改革案例', '申报书全文', '指南与模板', '立项公示', '结项材料']
const records = ref<Entry[]>([])
const details = ref<Record<number, Entry>>({})
const category = ref('全部')
const shelf = ref<'feed' | 'library'>('feed')
const mobileReading = ref(false)
const expandedFilters = ref(false)
const readerHeading = ref<HTMLElement>()
const listPanel = ref<HTMLElement>()
const year = ref('')
const subject = ref('')
const query = ref('')
const page = ref(1)
const selected = ref<number>()
const searching = ref(false)
const loading = ref(false)
const error = ref('')
const detailError = ref('')
let request = 0
function source(key: string) { return articleSource(detail.value?.content || '', key) }
const articleSections = computed(() => readingSections(detail.value?.content || ''))
function direction(name: string, tags: string) {
  if (/计算机交叉/.test(tags)) return '计算机交叉'
  if (/程序设计|计算机|操作系统|软件工程|编程|物联网|数据结构|算法设计|人工智能|数据科学|网络空间安全|信息安全|网络工程|大数据技术/.test(name + ' ' + tags)) return '计算机'
  if (/物理|化学|生物|数学/.test(name)) return '理学'
  if (/工商管理|学分制|经济管理/.test(name)) return '经管与管理'
  if (/医学生|医学/.test(name)) return '医学'
  if (/英语|语言|历史|中国画|艺术/.test(name)) return '人文与艺术'
  if (/体育|教师教育/.test(name)) return '教育与体育'
  return '综合及其他'
}
const catalog = computed(() => records.value.map(r => {
  const title = r.title?.replace(/^【[^】]+】/, '') || '未命名资料'
  const type = r.title?.match(/^【([^】]+)】/)?.[1] || '其他'
  const tags = field(r.content, '主题')
  const period = tags.match(/(20\d{2})[—–-](20\d{2})年度/)
  const dated = tags.match(/(20\d{2})年度/) || title.match(/(20\d{2})\s*年/) || field(r.content,'摘要').match(/^(20\d{2})年/)
  const projectYear = period ? period[1] + '—' + period[2] : dated?.[1] || ''
  const subject = direction(title, tags)
  const published = field(r.content,'发布日期')
  const revised = field(r.content,'修订日期')
  const date = (revised || published).match(/^(\d{4})[-年./](\d{1,2})[-月./](\d{1,2})(?:日|\b|$)/)
  const dateKey = date ? date[1] + '-' + date[2].padStart(2,'0') + '-' + date[3].padStart(2,'0') : ''
  const rawSource = articleSource(r.content, '原文')
  const academicSource = rawSource && /(?:^|\.)(?:edu|gov)\.cn$/i.test(new URL(rawSource).hostname)
  // Earlier imports predate the verified-feed marker. Keep identifiable campus notices discoverable.
  const notice = ['指南与模板','立项公示','结项材料'].includes(type)
  const generalCall = type === '指南与模板' && subject === '综合及其他'
    && /(?:本科|高等教育).*教(?:育教学|学)改革|高等教育教学改革/.test(title)
  const inFeed = field(r.content,'同步栏目') === '计算机教改官方动态'
    || Boolean(academicSource && notice && (subject.startsWith('计算机') || generalCall))
  return { ...r, title, type, projectYear, subject, published, revised, dateKey, inFeed,
    deadline: field(r.content,'申报截止'), publisher: field(r.content,'发布单位') }
}))
const years = computed(() => [...new Set(catalog.value.map(r => r.projectYear).filter(Boolean))].sort().reverse())
const subjects = computed(() => [...new Set(catalog.value.map(r => r.subject))].sort((a,b) => a.localeCompare(b,'zh-CN')))
const feed = computed(() => catalog.value.filter(r => r.inFeed).sort((a,b) =>
  b.dateKey.localeCompare(a.dateKey) || b.projectYear.localeCompare(a.projectYear) || b.updatedAt.localeCompare(a.updatedAt)))
const filtered = computed(() => shelf.value === 'feed' ? feed.value : catalog.value.filter(r =>
  (category.value === '全部' || r.type === category.value) && (!year.value || r.projectYear === year.value)
  && (!subject.value || r.subject === subject.value)
  && (r.title + r.content + r.subject).toLowerCase().includes(query.value.trim().toLowerCase())))
const pages = computed(() => Math.ceil(filtered.value.length / 8))
const visible = computed(() => filtered.value.slice((page.value - 1) * 8, page.value * 8))
const active = computed(() => visible.value.find(r => r.recordId === selected.value))
const detail = computed(() => selected.value ? details.value[selected.value] : undefined)
const info = computed(() => {
  const content = detail.value?.content || ''
  return ['负责人','项目级别','项目状态','发布日期','申报截止','主题'].map(label => ({label, value:field(content,label)})).filter(i => i.value)
})
watch([shelf,category,year,subject,query], () => { page.value = 1; mobileReading.value = false })
watch(visible, rows => { if (!rows.some(r => r.recordId === selected.value)) selected.value = rows[0]?.recordId })
watch(selected, id => { void readDetail(id) })
async function readDetail(id: number | undefined) {
  const token = ++request
  detailError.value = ''
  if (!id || details.value[id]) return
  try {
    const entry = await apiRequest<Entry>('/api/teaching-applications/' + id)
    if (token === request) details.value[id] = entry
  } catch { if (token === request) detailError.value = '资料详情加载失败。' }
}
async function load() {
  loading.value = true
  error.value = ''
  try {
    let batch: Entry[]
    let next = 1
    const all: Entry[] = []
    do {
      batch = await apiRequest<Entry[]>('/api/teaching-applications?page=' + next++)
      all.push(...batch)
    } while (batch.length === 100)
    details.value = {}
    records.value = all.sort((a,b) => b.updatedAt.localeCompare(a.updatedAt) || b.recordId-a.recordId)
    page.value = 1
    if (selected.value) void readDetail(selected.value)
  } catch { error.value = '资料目录加载失败，请重试。' }
  finally { loading.value = false }
}
function clearFilters() { query.value = ''; year.value = ''; subject.value = '' }
async function openEntry(id: number) {
  selected.value = id
  mobileReading.value = true
  if (window.matchMedia('(max-width: 760px)').matches) {
    await nextTick()
    readerHeading.value?.focus()
    readerHeading.value?.scrollIntoView({ block: 'start' })
  }
}
async function backToList() {
  mobileReading.value = false
  await nextTick()
  listPanel.value?.querySelector<HTMLElement>('[aria-current="true"]')?.focus()
}
onMounted(load)
</script>

<template>
  <main class="fund-page library">
    <header class="research-heading">
      <div><p class="eyebrow">高校本科教学改革</p><h1>计算机教改动态</h1></div>
      <button class="refresh" :disabled="loading" @click="load">刷新</button>
    </header>
    <div v-if="!searching && error" class="error-box" role="alert">{{ error }}</div>
    <div v-if="!searching && loading" class="loading-state" role="status">正在读取资料目录…</div>
    <template v-else-if="!searching && !error">
      <nav class="shelves" aria-label="浏览栏目">
        <button :aria-pressed="shelf === 'feed'" @click="shelf='feed'">官方动态</button>
        <button :aria-pressed="shelf === 'library'" @click="shelf='library'">参考资料</button>
      </nav>
      <div v-if="shelf === 'library'" class="filters">
        <label>搜索资料<input v-model="query" type="search" placeholder="项目名称、学校或主题"></label>
        <button class="plain filter-toggle" :aria-expanded="expandedFilters" @click="expandedFilters=!expandedFilters">筛选{{ category!=='全部' || year || subject ? ' · 已选' : '' }}</button>
        <div class="filter-options" :class="{expanded:expandedFilters}">
        <label>材料类型<select v-model="category"><option v-for="type in [...new Set([...categories,...catalog.map(r=>r.type)])]" :key="type">{{ type }}</option></select></label>
        <label>项目年度<select v-model="year"><option value="">全部年度</option><option v-for="option in years" :key="option">{{ option }}</option></select></label>
        <label>学科方向<select v-model="subject"><option value="">全部方向</option><option v-for="option in subjects" :key="option">{{ option }}</option></select></label>
        </div>
        <button v-if="query || year || subject || category!=='全部'" class="plain" @click="clearFilters(); category='全部'">清除筛选</button>
      </div>
      <div v-if="filtered.length" class="research-layout" :class="{'mobile-reading':mobileReading}">
        <aside ref="listPanel" class="watch-panel"><div class="panel-caption"><strong>{{ shelf==='feed' ? '公告与公示' : '资料目录' }}</strong><small>{{ filtered.length }} 条</small></div>
          <nav aria-label="资料列表"><button v-for="r in visible" :key="r.recordId" class="watch-item" :class="{selected:r.recordId===selected}" :aria-current="r.recordId===selected ? 'true' : undefined" @click="openEntry(r.recordId)">
            <div><span class="entry-kind">{{ r.type }}</span><small>{{ r.revised ? r.revised+' 修订' : r.published || (r.projectYear ? r.projectYear+' 年度' : '发布日期未注明') }}</small></div>
            <strong>{{ r.title }}</strong><p>{{ r.publisher }}</p>
            <span v-if="r.deadline" class="deadline">申报截止 · {{ r.deadline }}</span>
          </button></nav>
          <div v-if="pages>1" class="pager"><button :disabled="page===1" @click="page--">上一页</button><span>{{ page }} / {{ pages }}</span><button :disabled="page===pages" @click="page++">下一页</button></div>
        </aside>
        <article v-if="active" class="report-panel reader" aria-live="polite"><header class="document-title">
          <button class="back-button" @click="backToList">← 返回列表</button>
          <p class="eyebrow">{{ active.type }} · {{ active.subject }}</p>
          <h2 ref="readerHeading" tabindex="-1">{{ active.title }}</h2><p class="school">{{ active.publisher }}<span v-if="detail && field(detail.content,'发布日期')"> · {{ field(detail.content,'发布日期') }} 发布</span><span v-if="active.revised"> · {{ active.revised }} 修订</span></p>
          <p v-if="detail && field(detail.content,'申报截止')" class="deadline">申报截止 · {{ field(detail.content,'申报截止') }}</p>
          <a v-if="source('原文')" class="primary-source" :href="source('原文')" target="_blank" rel="noopener noreferrer">查看发布原文 ↗</a>
        </header>
          <div v-if="detailError" class="error-box" role="alert">{{ detailError }} <button @click="readDetail(selected)">重试</button></div>
          <p v-else-if="!detail" role="status">正在读取原文入口…</p>
          <template v-else>
            <div class="reading-body">
              <section v-if="articleSections.length" v-for="section in articleSections" :key="section.heading" class="reading-section">
                <h3>{{ section.heading }}</h3><p>{{ section.body }}</p>
                <a class="citation" :href="section.href" :aria-label="section.heading + '，' + section.citation" target="_blank" rel="noopener noreferrer">{{ section.citation }} ↗</a>
              </section>
              <template v-else>
                <section v-if="field(detail.content,'摘要')" class="reading-section"><h3>资料摘要</h3><p>{{ field(detail.content,'摘要') }}</p></section>
                <template v-for="label in ['研究方案','预期成果','实际成效']" :key="label"><section v-if="field(detail.content,label)" class="reading-section"><h3>{{ label }}</h3><p>{{ field(detail.content,label) }}</p></section></template>
              </template>
            </div>
            <details v-if="info.length" class="record-meta"><summary>项目资料</summary><dl><div v-for="item in info" :key="item.label"><dt>{{ item.label }}</dt><dd>{{ item.value }}</dd></div></dl></details>
            <footer class="source-links"><a v-if="source('原文')" class="primary" :href="source('原文')" target="_blank" rel="noopener noreferrer">阅读完整原文 ↗</a>
              <a v-if="source('附件') && source('附件')!==source('原文')" :href="source('附件')" target="_blank" rel="noopener noreferrer">打开附件 ↗</a></footer>
          </template>
        </article>
      </div>
      <p v-else class="empty-library">{{ shelf==='feed' ? '暂无已收录的官方动态。' : catalog.length ? '当前筛选条件下没有资料。' : '暂无共享资料。' }}
        <button v-if="shelf==='feed'" class="plain" @click="shelf='library'">浏览参考资料 →</button>
        <button v-else-if="query || year || subject || category!=='全部'" class="plain" @click="clearFilters(); category='全部'">清除筛选</button></p>
    </template>
    <TeachingResearchTasks v-if="auth.authenticated && !auth.readOnly" @updated="load" @expanded="searching = $event" />
  </main>
</template>

<style scoped src="../styles/fund-research.css"></style>
<style scoped>
.library { width:100%; box-sizing:border-box; }
.library .research-heading { margin-bottom:18px; }
.research-heading .eyebrow { margin-bottom:4px; }
.refresh,.plain,.pager button,.back-button { border:0; background:transparent; color:var(--green); font:inherit; padding:8px 10px; cursor:pointer; }
.refresh { border:1px solid var(--line); border-radius:6px; }
.shelves { display:flex; gap:26px; border-bottom:1px solid var(--line); margin-bottom:16px; }
.shelves button { font:inherit; font-size:16px; background:none; border:0; border-bottom:3px solid transparent; padding:9px 0; color:var(--muted); cursor:pointer; }
.shelves button[aria-pressed=true] { color:var(--green); border-color:var(--green); font-weight:700; }
.filters,.filter-options,.source-links,.pager { display:flex; gap:12px; flex-wrap:wrap; align-items:end; }
.filters { margin-bottom:18px; }
.filters label { color:var(--muted); display:grid; gap:4px; font-size:12px; }
.filters > label { flex:1 1 200px; }
.filters input,.filters select { min-width:0; width:100%; box-sizing:border-box; border:1px solid var(--line); border-radius:6px; padding:8px; background:#fffdf7; color:var(--fund-text); font:inherit; font-size:14px; }
.filter-toggle,.back-button { display:none; }
.library .research-layout { display:grid; grid-template-columns:minmax(260px, .88fr) minmax(0,1.5fr); gap:clamp(24px,4vw,56px); }
.library .watch-panel { position:static; border:0; }
.panel-caption { padding:0 4px 12px; }
.watch-panel nav { gap:0; }
.library .watch-item { width:100%; padding:14px 12px; border:0; border-bottom:1px solid var(--line); border-radius:0; }
.watch-item strong { font-size:16px; margin:5px 0; line-height:1.5; }
.watch-item p,.school,.reader .eyebrow { margin:0; color:var(--muted); }
.entry-kind { color:var(--green); font-size:12px; }
.deadline { display:inline-block; color:#813e27; font-size:13px; margin:5px 0 0; }
.reader { min-width:0; padding-bottom:28px; }
.document-title { padding:17px 0 19px; border-top:3px solid var(--green); border-bottom:1px solid var(--line); }
.reader h2 { margin:8px 0; font-size:clamp(22px,2.3vw,32px); line-height:1.45; }
.primary-source { display:block; width:fit-content; margin-top:12px; color:var(--green); text-underline-offset:3px; }
.reader h3 { margin:0 0 7px; }
.reader section p { margin:0; }
.reader dl { margin:16px 0; }
.reader dl div { padding:8px 0; display:grid; grid-template-columns:80px minmax(0,1fr); gap:10px; border-bottom:1px solid var(--line); }
dt { color:var(--muted); } dd { margin:0; }
.source-links a { padding:8px 12px; color:var(--green); border:1px solid var(--line); border-radius:6px; text-decoration:none; }
.pager { justify-content:space-between; align-items:center; margin:12px 0; }
@media(max-width:760px) {
  .library { padding:20px 0 45px; }
  .library .research-heading { margin-bottom:8px; }
  .library .research-heading h1 { font-size:26px; }
  .library .research-layout { display:block; }
  .library .watch-panel nav { display:flex; flex-direction:column; overflow:visible; gap:0; }
  .library .watch-item { flex:auto; }
  .library .watch-item.selected { background:none; box-shadow:none; }
  .reader,.mobile-reading .watch-panel,.filter-options { display:none; }
  .mobile-reading .reader,.back-button,.filter-toggle { display:block; }
  .back-button { padding:0 0 14px; }
  .filter-options.expanded { display:flex; flex:1 1 100%; }
  .document-title { padding-top:12px; }
}
</style>
<style scoped>
.reading-body { max-width: 48em; }
.reading-section { margin: 22px 0; }
.reader .reading-section h3 { font-size: 17px; margin-bottom: 5px; }
.reader .reading-section p { font-size: 15px; line-height: 1.85; }
.citation { display: inline-block; margin-top: 4px; font-size: 13px; color: var(--green); text-underline-offset: 3px; }
.record-meta { border-top: 1px solid var(--line); padding: 12px 0; }
.record-meta summary { cursor: pointer; color: var(--fund-secondary); }
.reader footer { border-top: 1px solid var(--line); padding-top: 16px; margin-top: 0; }
</style>


