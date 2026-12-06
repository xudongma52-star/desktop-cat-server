<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { createRecord, getRecord, getRecords, updateRecord, type PersonalRecord } from '../api/records'
import { useAuthStore } from '../stores/auth'
import { ApiError, describeApiError } from '../api/http'
import { readingSections } from '../teachingArticle'

const group = '教改资料检索任务'
const searchBackground = [
  '用户给学校或主题时，寻找与该校本科教学改革有关、值得读的公开文章。查学校新闻网、院系、教师和课程团队、教务部门及原始发布媒体，扩展到课程实践、改革报道、访谈、教学研究、产教融合、项目申报及成果。具体年份、学科、文种按本次明确要求筛选。',
  '按相关性和原文的信息量选择文章。每篇读完再写：一句话概括核心事实，各重要部分用小标题和短段落讲清原文里的做法、例子、数字或作者观点。只写文章实际涉及的内容。每段给出原网页的连续定位短语或附件的实际页码，文末链接原始文章。',
  '相关报道和研究可归入教改文章，具体教学实践可归入改革案例。通知、名单、申报书也按实际类型返回。只有本次明确只找全文时才按全文筛选。'
].join('\n')
const states = { probing:'正在验证在线设备', ready:'设备已应答', queued:'已下发', running:'正在检索', completed:'已完成', failed:'未完成' }
interface Receipt {
  request: string; userRequest?: string; status: keyof typeof states; success: boolean | null; updatedCount: number; titles: string[]
  message?: string; challenge?: string; reply?: string; deviceId?: string; deviceName?: string; expiresAt?: string
  resultMode?: 'preview'; previewSupported?: boolean; results?: SearchResult[]
  noResultReason?: string; codexThreadId?: string
}
interface SearchResult { id:number; version:number; title:string; summary:string; source:string; saved:boolean; articleTitle:string; replacement?:string }
interface Task extends Receipt { id: number; version: number }
interface Draft { id:number; request:string }
const emit = defineEmits<{ updated: []; expanded: [open:boolean] }>()
const auth = useAuthStore()
const draftKey = 'teaching-task-drafts-' + auth.user?.userId
const drafts: Record<string,Draft> = JSON.parse(sessionStorage.getItem(draftKey) || '{}')
const expanded = ref(false)
const input = ref('')
const tasks = ref<Task[]>([])
const currentKey = 'teaching-search-current-' + auth.user?.userId
const currentId = ref(Number(sessionStorage.getItem(currentKey)) || 0)
const current = computed(() => tasks.value.find(t => t.id === currentId.value))
const chatLink = computed(() => {
  const id = current.value?.codexThreadId
  return id && /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i.test(id) ? 'codex://threads/' + id : ''
})
const noResultReason = computed(() => {
  const task = current.value
  if (task?.noResultReason) return task.noResultReason
  // Older workers kept the explanation and sometimes a Markdown source link in the message.
  if (task?.status === 'completed' && !task.results?.length && !task.titles?.length) {
    return task.message?.replace(/\[[^\]]*\]\(https?:\/\/[^\s)]+\)/g, '').trim().replace(/。\s*(?=\S)/g,'，')
  }
  return ''
})
const published = ref(new Set<number>())
const publishing = ref(false)
const saveError = ref('')
const pending = computed(() => (current.value?.results || []).filter(r => !r.saved && !published.value.has(r.id)))
const sectionsById = ref<Record<number, ReturnType<typeof readingSections>>>({})
const readingErrors = ref<Record<number,string>>({})
async function openArticle(event: Event, result: SearchResult) {
  if (!(event.currentTarget as HTMLDetailsElement).open || sectionsById.value[result.id]) return
  const taskId = currentId.value
  try {
    readingErrors.value[result.id] = ''
    const content = result.replacement || (await getRecord(result.id, true)).content
    if (taskId === currentId.value) sectionsById.value[result.id] = readingSections(content)
  } catch {
    if (taskId === currentId.value) readingErrors.value[result.id] = '分段摘要加载失败，请收起后重试。'
  }
}
function original(url:string) {
  try { const u = new URL(url); return ['https:', 'http:'].includes(u.protocol) ? u.href : undefined } catch { return undefined }
}
function resultContent(result: SearchResult, doc: PersonalRecord) {
  if (!result.replacement) return doc.content
  const marker = doc.content.split(/\r?\n/).find(line => /^资料编号：TR-[A-F0-9]{64}$/.test(line))
  if (!marker) throw Error('资料编号已变更，请重新检索。')
  return result.replacement + marker
}
function isPublished(result:SearchResult, doc:PersonalRecord) {
  return doc.visibility === 'PUBLIC' && (!result.replacement || (doc.title === result.articleTitle && doc.content === resultContent(result, doc)))
}
async function publishResult(result:SearchResult) {
  // A worker's final MCP calls and a browser save share the site's write rate limit.
  // Re-read before each retry so a concurrent or previously committed save is recognized.
  for (let attempt=0; ; attempt++) {
    try {
      const doc=await getRecord(result.id,true)
      if (doc.recordType !== '教学成果奖申报书') throw Error('资料类型已变更，请重新检索。')
      if (isPublished(result,doc)) return false
      if (doc.version !== result.version) throw Error('资料已被修改，请重新检索后保存。')
      const saved=await updateRecord(result.id,{...doc,title:result.articleTitle,content:resultContent(result,doc),visibility:'PUBLIC'})
      if (!isPublished(result,saved)) throw Error('未确认资料已存入网站，请重试。')
      return true
    } catch (e) {
      if (!(e instanceof ApiError) || e.status!==429 || attempt>=3) throw e
      await new Promise(resolve=>setTimeout(resolve,12000))
    }
  }
}
async function publish() {
  if (publishing.value || !pending.value.length) return
  publishing.value=true
  saveError.value=''
  let changed=false
  try {
    for (const result of pending.value) {
      if (await publishResult(result)) changed=true
      published.value.add(result.id)
    }
  } catch (e) { saveError.value=describeApiError(e,e instanceof Error ? e.message : '保存失败，请重试。') }
  finally { publishing.value=false; if(changed) emit('updated') }
}
const error = ref('')
const saving = ref(false)
let timer: ReturnType<typeof setTimeout>
let generation = 0
let stream: EventSource | undefined
let refreshing = false
let refreshAgain = false
function saveDrafts() { sessionStorage.setItem(draftKey,JSON.stringify(drafts)) }

// The first request contains only a challenge. Release the search text to the winning
// device after its authenticated versioned reply has made the round trip to this tab.
async function dispatch(full: PersonalRecord, receipt: Receipt) {
  const nonce = receipt.challenge
  if (!nonce || !Object.hasOwn(drafts, nonce)) return full
  if (receipt.status === 'ready' || receipt.status === 'probing') {
    const expired = Date.now() >= Date.parse(receipt.expiresAt || '')
    if (!expired && receipt.status === 'probing') return full
    if (!expired && (!receipt.deviceId || receipt.reply !== nonce)) throw Error('设备应答不匹配')
    const request = drafts[nonce].request
    const unsupported = !expired && receipt.resultMode === 'preview' && !receipt.previewSupported
    const next: Receipt = unsupported ? {...receipt,status:'failed',success:false,message:'请更新接单设备的连接包后重试。'} : expired
      ? {...receipt, request:'', status:'failed', success:false, message:'在线验证超时，需求未下发。'}
      : {...receipt, userRequest:request, request:request + '\n\n【栏目检索背景】\n' + searchBackground, status:'queued'}
    const title = next.status === 'failed' ? '教改检索失败' : '教改检索执行 ' + receipt.deviceId + ' · ' + Array.from(request).slice(0,32).join('')
    full = await updateRecord(full.recordId,{...full,title,content:JSON.stringify(next)})
  }
  delete drafts[nonce]
  saveDrafts()
  return full
}
async function refresh() {
  if (refreshing) { refreshAgain = true; return }
  refreshing = true
  clearTimeout(timer)
  const token = ++generation
  try {
    if (!currentId.value) {
      const latest = await getRecords(1,1,group,true)
      if (!currentId.value) currentId.value=latest.items[0]?.recordId || 0
    }
    const refs = currentId.value ? [{id:currentId.value}] : []
    for (const draft of Object.values(drafts)) if (!refs.some(r=>r.id===draft.id)) refs.push({id:draft.id})
    const rows: Task[] = []
    for (const row of refs) {
      if (token !== generation) return
      let full = await getRecord(row.id,true)
      if (full.recordType !== group) throw Error('检索任务不存在。')
      full = await dispatch(full,JSON.parse(full.content))
      const receipt: Receipt = JSON.parse(full.content)
      if (Object.hasOwn(states,receipt.status)) rows.push({...receipt,id:row.id,version:full.version})
    }
    if (token !== generation) return
    if (rows.some(t=>t.updatedCount>0 && tasks.value.some(old=>old.id===t.id && old.updatedCount!==t.updatedCount))) emit('updated')
    tasks.value=rows
    for (const result of current.value?.results || []) {
      if (result.saved || published.value.has(result.id)) continue
      const doc=await getRecord(result.id,true)
      if (token!==generation) return
      if (doc.recordType === '教学成果奖申报书' && isPublished(result,doc)) published.value.add(result.id)
    }
    error.value=''
    const deadlines = rows.filter(t => t.challenge && drafts[t.challenge] && t.expiresAt)
      .map(t => Date.parse(t.expiresAt!)).filter(Number.isFinite)
    if (deadlines.length) timer=setTimeout(refresh,Math.max(0,Math.min(...deadlines)-Date.now()+50))
  } catch (e) {
    if (token===generation) {
      error.value=describeApiError(e,'任务读取失败')
      if (expanded.value || Object.keys(drafts).length) timer=setTimeout(refresh,5000)
    }
  } finally {
    refreshing=false
    if (refreshAgain) { refreshAgain=false; if (stream) void refresh() }
    if (!expanded.value && !Object.keys(drafts).length) closeStream()
  }
}
function openStream() {
  if (stream) return
  stream=new EventSource('/api/events/teaching/tasks')
  stream.addEventListener('ready',refresh)
  stream.addEventListener('task',refresh)
}
function closeStream() {
  stream?.close()
  stream=undefined
  ++generation
  clearTimeout(timer)
}
function toggle() {
  expanded.value=!expanded.value
  emit('expanded', expanded.value)
  if (expanded.value) { openStream(); void refresh() }
  else if (!Object.keys(drafts).length) closeStream()
}
async function submit() {
  const request=input.value.trim()
  if (!request || saving.value) return
  saving.value=true
  try {
    const date=new Date()
    const day=new Date(date.getTime()-date.getTimezoneOffset()*60000).toISOString().slice(0,10)
    const challenge=crypto.randomUUID()
    const probe: Receipt={request:'',resultMode:'preview',status:'probing',success:null,updatedCount:0,titles:[],challenge,expiresAt:new Date(Date.now()+150000).toISOString()}
    const saved=await createRecord({recordType:group,title:'教改检索待办 · 在线验证',content:JSON.stringify(probe), recordDate:day,mood:null,visibility:'PRIVATE',ragEnabled:true,recallEnabled:false})
    drafts[challenge]={id:saved.recordId,request}
    currentId.value=saved.recordId
    sectionsById.value={}
    readingErrors.value={}
    sessionStorage.setItem(currentKey,String(saved.recordId))
    published.value=new Set()
    saveError.value=''
    saveDrafts()
    input.value=''
    await refresh()
  } catch (e) { error.value=describeApiError(e,'任务提交失败') }
  finally { saving.value=false }
}
onMounted(()=>{if(Object.keys(drafts).length){expanded.value=true;emit('expanded',true);openStream();void refresh()}})
onBeforeUnmount(closeStream)
</script>
<template>
  <section class="task-box">
    <button class="task-toggle" :aria-expanded="expanded" @click="toggle">本地 Codex 检索任务 {{ expanded ? '−' : '+' }}</button>
    <div v-if="expanded" class="task-body">
      <form @submit.prevent="submit"><label>检索需求<textarea v-model="input" required rows="2" placeholder="输入学校或主题，例如：北京大学的本科教学改革"></textarea></label>
        <button type="submit" :disabled="saving || publishing || !input.trim()">{{ saving ? '正在发起验证…' : '开始检索' }}</button>
      </form>
      <p v-if="error" role="alert">{{ error }}</p>
      <div v-if="current" class="result" aria-label="本次检索结果" aria-live="polite">
        <template v-if="current.results?.length">
          <header><strong>本次找到 {{ current.results.length }} 份资料</strong>
            <button type="button" :disabled="publishing || !pending.length" @click="publish">
              {{ publishing ? '正在保存…' : pending.length ? '存入网站（' + pending.length + '）' : '已存入网站' }}
            </button>
          </header>
          <ul><li v-for="result in current.results" :key="result.id">
            <small v-if="result.articleTitle?.startsWith('【')">{{ result.articleTitle.slice(1,result.articleTitle.indexOf('】')) }}</small>
            <strong>{{ result.title }}</strong><p>{{ result.summary }}</p>
            <details @toggle="openArticle($event, result)"><summary>阅读分段摘要</summary>
              <p v-if="readingErrors[result.id]" role="alert">{{ readingErrors[result.id] }}</p>
              <p v-else-if="!sectionsById[result.id]">正在读取…</p>
              <p v-else-if="!sectionsById[result.id].length">这篇资料尚无分段摘要。</p>
              <section v-for="section in sectionsById[result.id]" :key="section.href + section.heading">
                <h4>{{ section.heading }}</h4><p>{{ section.body }}</p>
                <a :href="section.href" target="_blank" rel="noopener noreferrer">{{ section.citation }} ↗</a>
              </section>
            </details>
            <a v-if="original(result.source)" :href="original(result.source)" target="_blank" rel="noopener noreferrer">阅读完整原文 ↗</a>
            <small v-if="result.saved || published.has(result.id)">已收录</small>
          </li></ul>
        </template>
        <template v-else-if="current.status === 'completed'">
          <template v-if="current.titles?.length">
            <strong>已存入网站 · {{ current.titles.length }} 份</strong>
            <ul><li v-for="title in current.titles" :key="title">{{ title }}</li></ul>
          </template>
          <p v-else-if="!noResultReason">本次没有新增资料。</p>
        </template>
        <p v-else-if="current.status !== 'failed'">{{ states[current.status] }}…</p>
        <p v-if="noResultReason && !current.results?.length">{{ noResultReason }}</p>
        <p v-if="current.status === 'failed' && !noResultReason" role="alert">{{ current.message?.includes('超时') ? '设备未应答，请重试。' : current.message || '本地 Codex 未返回错误详情。' }}
          <RouterLink v-if="current.status === 'failed' && (!current.deviceId || current.message?.includes('连接包'))" :to="{ name:'local-servers' }">管理连接</RouterLink>
        </p>
        <a v-if="chatLink" :href="chatLink">在 {{ current.deviceName || '本机' }} 的 Codex 查看检索过程</a>
        <p v-if="saveError" role="alert">{{ saveError }}</p>
      </div>
    </div>
  </section>
</template>
<style scoped>
.task-box{margin:0 0 16px;color:var(--fund-text)}
.task-toggle,.task-body button{cursor:pointer;font:inherit;border:1px solid var(--line);border-radius:7px;padding:7px 12px;background:#fffdf7;color:var(--green)}
.task-body{margin-top:10px;padding:14px;border:1px solid var(--line);border-radius:8px}
.task-body label{display:grid;gap:4px}.task-body textarea{font:inherit;color:inherit;padding:8px;border:1px solid var(--line);border-radius:5px;resize:vertical}
.task-body form button{margin-top:8px;background:var(--green);color:white}.task-body button:disabled{opacity:.55}
.task-body ul{padding:0;list-style:none}.task-body ul>li{border-top:1px solid var(--line);padding:10px 0;overflow-wrap:anywhere}.task-body p{margin:3px 0;color:var(--muted)}
.result{margin-top:16px}.result header{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap}.result small{margin-left:10px;color:var(--muted)}
.result details{margin:8px 0}.result summary{cursor:pointer;color:var(--green)}.result section{max-width:48em;margin:14px 0}.result h4{margin:0}.result section a{font-size:.85em}
</style>



