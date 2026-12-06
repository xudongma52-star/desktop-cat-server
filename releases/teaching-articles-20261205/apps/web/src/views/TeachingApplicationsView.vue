<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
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
  if (/程序设计|计算机|操作系统|软件工程|编程|物联网|数据结构|算法设计|人工智能专业/.test(name)) return '计算机'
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
  return { ...r, title, type, projectYear, publisher: field(r.content,'发布单位'), subject: direction(title, tags) }
}))
const years = computed(() => [...new Set(catalog.value.map(r => r.projectYear).filter(Boolean))].sort().reverse())
const subjects = computed(() => [...new Set(catalog.value.map(r => r.subject))].sort((a,b) => a.localeCompare(b,'zh-CN')))
const filtered = computed(() => catalog.value.filter(r =>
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
watch([category,year,subject,query], () => { page.value = 1 })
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
onMounted(load)
</script>

<template>
  <main class="fund-page library">
    <header class="research-heading">
      <div><p class="eyebrow">全站共享 · 高校本科教改</p><h1>教学成果奖申报书</h1></div>
      <button class="add-button" :disabled="loading" @click="load">刷新资料</button>
    </header>
    <TeachingResearchTasks v-if="auth.authenticated && !auth.readOnly" @updated="load" @expanded="searching = $event" />
    <div v-if="!searching && error" class="error-box" role="alert">{{ error }}</div>
    <div v-if="!searching && loading" class="loading-state" role="status">正在读取资料目录…</div>
    <template v-else-if="!searching && !error">
      <nav class="type-nav" aria-label="材料类型"><button v-for="type in categories" :key="type" :aria-pressed="category === type" @click="category=type">{{ type }} <span>{{ type === '全部' ? catalog.length : catalog.filter(r => r.type===type).length }}</span></button></nav>
      <div class="filters">
        <label>搜索资料<input v-model="query" type="search" placeholder="项目名称、学校或主题"></label>
        <label>项目年度<select v-model="year"><option value="">全部年度</option><option v-for="option in years" :key="option">{{ option }}</option></select></label>
        <label>学科方向<select v-model="subject"><option value="">全部方向</option><option v-for="option in subjects" :key="option">{{ option }}</option></select></label>
        <button v-if="query || year || subject" class="plain" @click="clearFilters">清除筛选</button>
      </div>
      <div v-if="filtered.length" class="research-layout">
        <aside class="watch-panel"><div class="panel-caption"><strong>资料目录</strong><small>{{ filtered.length }} 条</small></div>
          <nav aria-label="资料列表"><button v-for="r in visible" :key="r.recordId" class="watch-item" :class="{selected:r.recordId===selected}" :aria-current="r.recordId===selected ? 'true' : undefined" @click="selected=r.recordId">
            <div><span class="fund-code">{{ r.projectYear || r.type }}</span><small>{{ r.subject }}</small></div><strong>{{ r.title }}</strong><p>{{ r.publisher }}</p>
          </button></nav>
          <div v-if="pages>1" class="pager"><button :disabled="page===1" @click="page--">上一页</button><span>{{ page }} / {{ pages }}</span><button :disabled="page===pages" @click="page++">下一页</button></div>
        </aside>
        <article v-if="active" class="report-panel reader" aria-live="polite"><header class="document-title">
          <p class="eyebrow">{{ active.type }} · {{ active.projectYear || '年度未注明' }} · {{ active.subject }}</p>
          <h2>{{ active.title }}</h2><p class="school">{{ active.publisher }}</p></header>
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
      <p v-else class="empty-library">{{ catalog.length ? '当前筛选条件下没有资料。' : '暂无共享资料。' }}<button v-if="query || year || subject" class="plain" @click="clearFilters">清除筛选</button></p>
    </template>
  </main>
</template>

<style scoped src="../styles/fund-research.css"></style>
<style scoped>
.library{width:100%;box-sizing:border-box}.library .research-heading{margin-bottom:24px}.research-heading .eyebrow{margin-bottom:4px}
.type-nav,.source-links,.filters,.pager{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
.type-nav{border-block:1px solid var(--line);padding:12px 0;gap:6px}
.type-nav button,.plain,.pager button{border:0;border-radius:8px;background:transparent;color:var(--fund-secondary);font:inherit;padding:7px 12px;cursor:pointer}
.type-nav button[aria-pressed=true]{background:#334d32;color:white}.type-nav span{font-size:.82em;font-variant-numeric:tabular-nums;margin-left:4px}
.filters{padding:16px 0 22px;align-items:end}.filters label{color:var(--muted);display:grid;gap:4px;font-size:12px}.filters label:first-child{flex:1 1 220px}
.filters input,.filters select{min-width:0;max-width:100%;width:100%;box-sizing:border-box;border:1px solid var(--line);background:#fffdf7;color:var(--fund-text);border-radius:7px;padding:8px 10px;font:inherit;font-size:14px}
.library .research-layout{grid-template-columns:minmax(235px,.85fr) minmax(0,2fr);gap:30px}
.library .watch-panel{position:static}.watch-panel nav{gap:3px}.library .watch-item{width:100%;padding:10px 14px}.watch-item strong{line-height:1.45}.watch-item p{margin-bottom:0}
.reader{min-width:0;border-top:1px solid var(--line);padding:19px 0 30px}.reader h2{line-height:1.45;font-size:clamp(21px,2.3vw,30px);margin:0}.reader .eyebrow,.school{margin:0 0 8px;color:var(--muted)}.school{margin-top:8px}
.source-links{margin:18px 0 24px}.source-links a{border-radius:7px;padding:8px 14px;text-decoration:none;color:var(--green);border:1px solid var(--line)}.source-links .primary{color:#fff;background:var(--green);border-color:var(--green)}
.abstract{background:#e8ecdf88;border-radius:12px;padding:18px 20px}.reader h3{font-size:15px;margin:0 0 7px}.reader section p{margin:0;line-height:1.85}
.reader dl{margin:16px 0}.reader dl div{padding:8px 0;display:grid;grid-template-columns:80px 1fr;gap:10px;border-bottom:1px solid var(--line)}dt{color:var(--muted)}dd{margin:0}.narrative{margin-top:18px}.pager{justify-content:space-between;font-size:12px;margin:12px 0}
@media(max-width:760px){.library .research-layout{display:flex;flex-direction:column;gap:12px}.watch-panel,.reader{width:100%}.watch-panel nav{max-height:240px;overflow:auto}.library .research-heading{gap:10px}.library .research-heading h1{font-size:25px}.filters label:first-child{flex-basis:100%}.filters{gap:8px}.filters label{flex:1}.type-nav{gap:2px}.type-nav button{padding:6px 8px}.library{padding:22px 0 45px}}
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


