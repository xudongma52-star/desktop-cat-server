<script setup lang="ts">
import { useAuthStore } from '../../stores/auth'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import MarkdownContent from '../MarkdownContent.vue'
import { formatRecordType } from '../../api/records'
import WikiEditor from '../wiki/WikiEditor.vue'
import { ApiError, describeApiError } from '../../api/http'
import { deleteWikiPage, getWikiPage, listWikiPages, searchWiki, wikiKindLabels, wikiKinds } from '../../api/wiki'
import type { WikiDetail, WikiDirectoryPage, WikiKind } from '../../api/wiki'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const pages = ref<WikiDirectoryPage[]>([])
const project = ref('')
const detail = ref<WikiDetail | null>(null)
const loading = ref(true)
const loadingPage = ref(false)
const error = ref('')
const privateNotice = ref('')
const restrictedId = ref<number | null>(null)
const message = ref('')
const editing = ref(false)
const creating = ref(false)
const deleting = ref(false)
const confirmDelete = ref(false)
const filter = ref<WikiKind | 'ALL'>('ALL')
const query = ref('')
const matches = ref<Pick<WikiDirectoryPage, 'recordId' | 'title' | 'content'>[] | null>(null)
const searching = ref(false)
const filtersOpen = ref(false)
const contentMode = ref<'compiled' | 'original'>('compiled')
const recordType = ref('')
let pageGeneration = 0
let searchGeneration = 0

const projects = computed(() => [...new Set(pages.value.map(page => page.project))])
const recordTypes = computed(() => [...new Set(pages.value.map(page => page.recordType))])
const projectPages = computed(() => pages.value.filter(page => page.project === project.value && page.compiled === (contentMode.value === 'compiled') && (!recordType.value || page.recordType === recordType.value)))
const filteredPages = computed(() => projectPages.value.filter(page => (filter.value === 'ALL' || page.kind === filter.value) && (!query.value.trim() || (page.title + ' ' + (page.content ?? '')).toLocaleLowerCase().includes(query.value.trim().toLocaleLowerCase()))))
const isEditing = computed(() => editing.value || creating.value)

function date(value: string) { return new Date(value).toLocaleDateString('zh-CN', { month: 'long', day: 'numeric', timeZone: 'Asia/Shanghai' }) }
function directoryDate(page: WikiDirectoryPage) {
  const value = page.compiled ? page.updatedAt : page.recordDate
  return value ? date(value) : ''
}
function status(page: WikiDirectoryPage) { return page.blocked ? '来源已停用' : page.stale ? '待整理' : page.shared ? '已开启知识检索' : '未开启知识检索' }

onMounted(load)
watch([contentMode, recordType], () => {
  // Initial loading selects the URL's document; its mode change must not select the first original instead.
  if (loading.value || isEditing.value || (detail.value && projectPages.value.some(page => page.recordId === detail.value?.page.recordId))) return
  const first = projectPages.value[0]
  if (first) void selectPage(first.recordId)
  else { detail.value = null; restrictedId.value = null; privateNotice.value = '' }
})
watch(() => route.query.doc, async value => {
  const id = Number(value)
  if (Number.isSafeInteger(id) && id > 0 && detail.value?.page.recordId !== id && restrictedId.value !== id) await selectPage(id, false)
})

async function load() {
  loading.value = true
  error.value = ''
  try {
    pages.value = await listWikiPages()
    const selected = pages.value.find(page => page.recordId === Number(route.query.doc))
    if (selected) contentMode.value = selected.compiled ? 'compiled' : 'original'
    project.value = selected?.project ?? projects.value[0] ?? ''
    if (auth.readOnly && !selected && !projectPages.value.length) contentMode.value = 'original'
    const initial = selected ?? projectPages.value[0]
    if (initial) await selectPage(initial.recordId, false)
  } catch (caught) { error.value = describeApiError(caught, '文章加载失败。') }
  finally { loading.value = false }
}

async function selectPage(id: number, updateLocation = true) {
  if (isEditing.value) return
  restrictedId.value = null
  privateNotice.value = ''
  const generation = ++pageGeneration
  loadingPage.value = true
  error.value = ''
  confirmDelete.value = false
  matches.value = null
  try {
    const result = await getWikiPage(id)
    if (generation !== pageGeneration) return
    detail.value = result
    contentMode.value = result.page.compiled ? 'compiled' : 'original'
    project.value = result.page.project
    if (updateLocation) await router.replace({ name: 'knowledge', query: { ...route.query, view: undefined, doc: id } })
  } catch (caught) {
    if (generation !== pageGeneration) return
    detail.value = null
    if (caught instanceof ApiError && caught.code === 'PRIVATE_ARTICLE') {
      privateNotice.value = caught.message
      restrictedId.value = id
      if (updateLocation) await router.replace({ name: 'knowledge', query: { ...route.query, view: undefined, doc: id } })
    } else error.value = describeApiError(caught, '这一页暂时无法读取。')
  } finally { if (generation === pageGeneration) loadingPage.value = false }
}

async function changeProject(value: string) {
  if (isEditing.value) return
  privateNotice.value = ''
  restrictedId.value = null
  project.value = value
  filter.value = 'ALL'
  matches.value = null
  searchGeneration++
  searching.value = false
  const first = projectPages.value[0]
  detail.value = null
  if (first) await selectPage(first.recordId)
}

function newPage(newProject = false) {
  pageGeneration++
  loadingPage.value = false
  creating.value = true
  editing.value = false
  confirmDelete.value = false
  error.value = ''
  if (newProject) project.value = ''
}
function cancelEdit() {
  creating.value = false
  editing.value = false
  if (!project.value) project.value = detail.value?.page.project ?? projects.value[0] ?? ''
}
async function saved(result: WikiDetail) {
  creating.value = false
  editing.value = false
  detail.value = result
  project.value = result.page.project
  filter.value = 'ALL'
  message.value = '这一页已保存到 Wiki。'
  await router.replace({ name: 'knowledge', query: { ...route.query, view: undefined, doc: result.page.recordId } })
  try {
    pages.value = await listWikiPages()
  } catch (caught) {
    error.value = describeApiError(caught, '文章已保存，目录刷新失败。')
  }
}
async function remove() {
  if (!detail.value || deleting.value) return
  deleting.value = true
  error.value = ''
  try {
    await deleteWikiPage(detail.value.page.recordId, detail.value.page.version)
    detail.value = null
    confirmDelete.value = false
    pages.value = await listWikiPages()
    if (!projectPages.value.length) project.value = projects.value[0] ?? ''
    const first = projectPages.value[0]
    if (first) await selectPage(first.recordId)
    else await router.replace({ name: 'knowledge' })
    message.value = '页面已移出 Wiki 和知识检索。'
  } catch (caught) { error.value = describeApiError(caught, '删除失败。') }
  finally { deleting.value = false }
}
async function search() {
  if (!query.value.trim() || searching.value) return
  const generation = ++searchGeneration
  searching.value = true
  error.value = ''
  try {
    if (auth.readOnly) {
      const results = await listWikiPages(project.value, query.value.trim())
      if (generation === searchGeneration) matches.value = results.filter(page =>
        page.compiled === (contentMode.value === 'compiled') &&
        (!recordType.value || page.recordType === recordType.value) &&
        (filter.value === 'ALL' || page.kind === filter.value))
      return
    }
    const result = await searchWiki(project.value || 'desktop-cat', query.value, recordType.value, contentMode.value === 'compiled')
    if (generation === searchGeneration) matches.value = result.matches
  } catch (caught) { if (generation === searchGeneration) error.value = describeApiError(caught, '知识检索失败。') }
  finally { if (generation === searchGeneration) searching.value = false }
}
</script>

<template>
  <section class="knowledge-articles-panel" aria-label="知识文章">
    <aside class="knowledge-directory" aria-label="文章目录">
      <nav class="knowledge-content-tabs" aria-label="内容类型"><button type="button" :aria-pressed="contentMode === 'compiled'" @click="contentMode = 'compiled'; matches = null">知识专题</button><button type="button" :aria-pressed="contentMode === 'original'" @click="contentMode = 'original'; matches = null">原文章</button></nav>
      <div class="directory-actions"><button v-if="!auth.readOnly" type="button" :disabled="isEditing || loading" @click="newPage()">＋ 新建文章</button><button type="button" class="secondary" :aria-expanded="filtersOpen" @click="filtersOpen = !filtersOpen">筛选</button></div>
      <form class="directory-search" @submit.prevent="search"><input v-model="query" aria-label="搜索知识" placeholder="搜索文章" maxlength="500"><button type="submit" aria-label="搜索" :disabled="searching || !query.trim()">⌕</button></form>
      <div v-if="filtersOpen" class="directory-filters"><select v-model="recordType" aria-label="文章分组"><option value="">全部分组</option><option v-for="item in recordTypes" :key="item" :value="item">{{ formatRecordType(item) }}</option></select><select :value="project" aria-label="项目" :disabled="isEditing" @change="changeProject(($event.target as HTMLSelectElement).value)"><option v-for="item in projects" :key="item" :value="item">{{ item === 'desktop-cat' ? '全部知识' : item }}</option></select><select v-model="filter" aria-label="页面用途"><option value="ALL">全部用途</option><option v-for="kind in wikiKinds" :key="kind" :value="kind">{{ wikiKindLabels[kind] }}</option></select></div>
      <p v-if="loading" class="knowledge-state" role="status">加载中…</p>
      <nav v-else class="knowledge-document-list" aria-label="文章列表"><button v-for="page in filteredPages" :key="page.recordId" type="button" :class="{ selected: (detail?.page.recordId === page.recordId || restrictedId === page.recordId) && !creating }" :disabled="isEditing" :title="page.title" @click="selectPage(page.recordId)"><strong>{{ page.title }}</strong><time v-if="page.compiled ? page.updatedAt : page.recordDate">{{ directoryDate(page) }}</time><span v-if="page.stale || page.blocked" class="document-warning" :title="status(page)">!</span></button><p v-if="!filteredPages.length" class="knowledge-state">暂无文章</p></nav>
    </aside>
    <div class="knowledge-reading" aria-live="polite">
      <p v-if="error" class="knowledge-error" role="alert">{{ error }} <button type="button" @click="load">重试</button></p>
      <p v-if="message" class="knowledge-feedback" role="status">{{ message }} <button type="button" aria-label="关闭提示" @click="message = ''">×</button></p>
      <WikiEditor v-if="isEditing" :key="creating ? 'new' : detail?.page.recordId" :detail="creating ? null : detail" :project="project || 'desktop-cat'" @saved="saved" @cancel="cancelEdit" />
      <section v-else-if="matches !== null" class="knowledge-search-results"><header><h2>搜索结果</h2><button type="button" class="knowledge-action" @click="matches = null">关闭</button></header><button v-for="(match, index) in matches" :key="`${match.recordId}-${index}`" type="button" class="knowledge-result" @click="selectPage(match.recordId)"><strong>{{ match.title }}</strong><p>{{ match.content }}</p></button><p v-if="!matches.length" class="knowledge-state">未找到相关内容</p></section>
      <p v-else-if="loadingPage" class="knowledge-state" role="status">加载中…</p>
      <p v-else-if="privateNotice" class="knowledge-state" role="status">{{ privateNotice }}</p>
      <article v-else-if="detail" class="knowledge-document">
        <header class="knowledge-document-heading"><div><h2>{{ detail.page.title }}</h2><time>{{ date(detail.page.updatedAt) }}</time></div><div v-if="!auth.readOnly" class="knowledge-document-actions"><button type="button" class="knowledge-action" @click="editing = true">编辑</button><button type="button" class="knowledge-action" @click="confirmDelete = !confirmDelete">删除</button></div></header>
        <div v-if="confirmDelete" class="knowledge-notice"><span>确认删除这篇文章？</span><button type="button" class="knowledge-action" :disabled="deleting" @click="remove">确认删除</button><button type="button" class="knowledge-action" @click="confirmDelete = false">取消</button></div>
        <p v-if="detail.page.stale || detail.page.blocked" class="knowledge-notice">{{ detail.page.blocked ? '来源已停用，请编辑并核对来源后保存。' : '来源已有更新，请核对后保存。' }}</p>
        <MarkdownContent :content="detail.page.content" />
        <details v-if="detail.sources.length" class="knowledge-document-sources"><summary>来源 {{ detail.sources.length }}</summary><button v-for="source in detail.sources" :key="source.recordId" type="button" class="knowledge-source-link" @click="selectPage(source.recordId)">{{ source.title || '未命名文章' }}<span v-if="!source.available"> · 已停用</span><span v-else-if="source.sourceVersion !== source.currentVersion"> · 已更新</span></button></details>
      </article>
      <div v-else class="knowledge-empty">{{ contentMode === 'compiled' && !auth.readOnly ? '还没有知识专题。点击“整理知识”，选择原文章开始整理。' : '暂无文章' }}</div>
    </div>
  </section>
</template>
