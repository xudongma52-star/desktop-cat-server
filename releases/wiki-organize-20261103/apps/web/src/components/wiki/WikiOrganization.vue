<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { describeApiError } from '../../api/http'
import { formatRecordType } from '../../api/records'
import { listWikiPages } from '../../api/wiki'
import type { WikiPage } from '../../api/wiki'
import { activeOrganization, cancelOrganization, createOrganization, listOrganizationSources, listOrganizationTasks, organizationStatus } from '../../api/wiki-organization'
import type { OrganizationDetail, OrganizationSource } from '../../api/wiki-organization'

const emit = defineEmits<{ close: []; completed: [id: number] }>()
const dialog = ref<HTMLDialogElement | null>(null)
const mode = ref<'LOCAL' | 'SERVER'>('LOCAL')
const sources = ref<OrganizationSource[]>([])
const pages = ref<WikiPage[]>([])
const tasks = ref<OrganizationDetail[]>([])
const group = ref('')
const targetId = ref('')
const topic = ref('')
const selected = ref<number[]>([])
const busy = ref(false)
const loading = ref(true)
const loadingSources = ref(false)
const error = ref('')
const copied = ref('')
const groups = computed(() => [...new Set(pages.value.filter(page => !page.compiled && page.shared).map(page => page.recordType))])
const choices = computed(() => sources.value.filter(source => source.recordType === group.value))
const targets = computed(() => pages.value.filter(page => page.compiled && page.shared && page.recordType === group.value))
const characters = computed(() => choices.value.filter(source => selected.value.includes(source.recordId)).reduce((sum, source) => sum + source.characters, 0))
const pending = computed(() => tasks.value.some(detail => activeOrganization(detail.task)))
const invalid = computed(() => loadingSources.value || !group.value || !topic.value.trim() || !selected.value.length || selected.value.length > 12 || characters.value > 30000)
let timer: ReturnType<typeof setTimeout> | undefined
let disposed = false
let refreshing = false
const completed = new Set<string>()
let sourceGeneration = 0

watch(group, async value => {
  const generation = ++sourceGeneration
  selected.value = []; sources.value = []; targetId.value = ''; topic.value = value ? `${formatRecordType(value)}知识整理` : ''
  if (!value) return
  loadingSources.value = true
  try { const result = await listOrganizationSources(value); if (!disposed && generation === sourceGeneration) sources.value = result }
  catch (caught) { if (!disposed && generation === sourceGeneration) error.value = describeApiError(caught, '来源加载失败。') }
  finally { if (generation === sourceGeneration) loadingSources.value = false }
})
watch(targetId, value => { const target = targets.value.find(page => page.recordId === Number(value)); if (target) topic.value = target.title })
onMounted(async () => {
  dialog.value?.showModal()
  try {
    const [wikiPages, recent] = await Promise.all([listWikiPages(), listOrganizationTasks()])
    pages.value = wikiPages; tasks.value = recent
    recent.filter(detail => detail.task.status === 'COMPLETED').forEach(detail => completed.add(detail.task.taskId))
    group.value = groups.value[0] ?? ''
  } catch (caught) { error.value = describeApiError(caught, '整理信息加载失败。') }
  finally { loading.value = false; schedule() }
})
onBeforeUnmount(() => { disposed = true; clearTimeout(timer) })
function schedule() { if (!disposed) timer = setTimeout(refresh, pending.value ? 3000 : 12000) }
function refreshNow() { clearTimeout(timer); void refresh() }
async function refresh() {
  if (refreshing || disposed) return
  refreshing = true
  try {
    const recent = await listOrganizationTasks()
    if (disposed) return
    tasks.value = recent
    for (const detail of recent) if (detail.task.status === 'COMPLETED' && !completed.has(detail.task.taskId)) {
      completed.add(detail.task.taskId)
      if (detail.resultIds[0]) emit('completed', detail.resultIds[0])
      const [originals, wikiPages] = await Promise.all([listOrganizationSources(group.value), listWikiPages()])
      sources.value = originals; pages.value = wikiPages
    }
  } catch (caught) { if (!disposed) error.value = describeApiError(caught, '任务状态刷新失败。') }
  finally { refreshing = false; schedule() }
}
async function create() {
  if (invalid.value || busy.value || pending.value) return
  busy.value = true; error.value = ''
  try {
    const detail = await createOrganization({ mode: mode.value, recordType: group.value, topic: topic.value,
      sourceIds: selected.value, targetId: targetId.value ? Number(targetId.value) : undefined })
    tasks.value = [detail, ...tasks.value].slice(0, 20)
    clearTimeout(timer); schedule()
  } catch (caught) { error.value = describeApiError(caught, '整理任务创建失败。') }
  finally { busy.value = false }
}
async function cancel(id: string) {
  busy.value = true; error.value = ''
  try { const detail = await cancelOrganization(id); tasks.value = tasks.value.map(task => task.task.taskId === id ? detail : task) }
  catch (caught) { error.value = describeApiError(caught, '取消失败。') }
  finally { busy.value = false }
}
async function copy(detail: OrganizationDetail) {
  try { await navigator.clipboard.writeText(detail.instruction); copied.value = detail.task.taskId }
  catch { error.value = '复制失败，请展开任务指令并手动复制。' }
}
</script>

<template>
  <dialog ref="dialog" class="organization-dialog" aria-labelledby="organization-title" @cancel.prevent="emit('close')">
    <header><div><h2 id="organization-title">整理知识</h2><p>把选定原文提炼成专题，保留来源；原文章保持原样。</p></div><button class="close" type="button" aria-label="关闭整理知识" @click="emit('close')">×</button></header>
    <p v-if="loading" role="status">正在加载…</p>
    <form v-else @submit.prevent="create">
      <fieldset class="executor"><legend>整理方式</legend>
        <label :class="{ chosen: mode === 'LOCAL' }"><input v-model="mode" type="radio" value="LOCAL" name="executor"><span><strong>本机 Codex</strong><small>复制任务指令给已连接知识库的 Codex，由它整理并回传。</small></span></label>
        <label :class="{ chosen: mode === 'SERVER' }"><input v-model="mode" type="radio" value="SERVER" name="executor"><span><strong>服务器豆包</strong><small>本批调用一次豆包，最多输出 3000 token；失败后由你决定是否重试。</small></span></label>
      </fieldset>
      <div class="organization-fields"><label>文章分组<select v-model="group" aria-label="文章分组" :disabled="busy"><option v-for="item in groups" :key="item" :value="item">{{ formatRecordType(item) }}</option></select></label>
        <label>整理目标<select v-model="targetId" aria-label="整理目标" :disabled="busy"><option value="">新建知识专题</option><option v-for="page in targets" :key="page.recordId" :value="String(page.recordId)">更新：{{ page.title }}</option></select></label></div>
      <label class="topic">专题名称<input v-model="topic" aria-label="专题名称" maxlength="120" required :disabled="busy" placeholder="例如：登录鉴权机制"></label>
      <fieldset class="sources"><legend>选择原文章 · {{ selected.length }}/12 篇 · {{ characters.toLocaleString() }}/30,000 字符</legend>
        <p v-if="loadingSources" role="status">正在加载来源…</p>
        <p v-else-if="!choices.length">该分组没有允许知识检索的原文章。</p>
        <label v-for="source in choices" :key="source.recordId"><input v-model="selected" type="checkbox" :value="source.recordId" :disabled="busy || (!selected.includes(source.recordId) && selected.length >= 12)"><span>{{ source.title }}<small>{{ source.characters.toLocaleString() }} 字符 · {{ source.needsOrganization ? '新增或有变化' : '已有整理' }}</small></span></label>
      </fieldset>
      <p v-if="targetId" class="note">更新时会同时读取该专题已有的原文来源，合计仍需满足本批上限。</p>
      <p v-if="characters > 30000" class="error" role="alert">原文超过本批 30,000 字符上限，请减少所选文章。</p>
      <p v-if="pending" class="note">已有进行中的任务，请先完成或取消。</p>
      <footer><span>{{ mode === 'LOCAL' ? '创建后复制指令给 Codex；网页不会直接启动本机应用。' : '只处理本批来源，关闭窗口后仍继续执行。' }}</span><button type="submit" :disabled="busy || invalid || pending">{{ busy ? '处理中…' : mode === 'LOCAL' ? '创建 Codex 任务' : '开始豆包整理' }}</button></footer>
    </form>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <section v-if="tasks.length" class="task-history"><header><h3>最近任务</h3><button type="button" class="text-button" @click="refreshNow">刷新</button></header>
      <article v-for="detail in tasks" :key="detail.task.taskId"><header><strong>{{ detail.task.topic }}</strong><span>{{ organizationStatus[detail.task.status] }}</span></header>
        <small>{{ detail.task.mode === 'LOCAL' ? '本机 Codex' : '服务器豆包' }} · {{ formatRecordType(detail.task.recordType) }} · {{ detail.sources.length }} 篇来源</small>
        <p v-if="detail.task.error" class="error" role="alert">{{ detail.task.error }}</p>
        <template v-if="detail.task.status === 'WAITING_LOCAL'"><button type="button" @click="copy(detail)">{{ copied === detail.task.taskId ? '已复制任务指令' : '复制给 Codex' }}</button><details><summary>查看任务指令</summary><textarea :value="detail.instruction" readonly aria-label="Codex 整理任务指令" /></details><p class="note">Codex 需连接 corner_wiki 并具有写入权限；新工具未显示时重新连接 MCP。</p></template>
        <p v-if="detail.task.status === 'RUNNING'" class="note">取消后不会保存结果；已经发出的模型请求可能仍产生费用。</p>
        <p v-if="detail.usage.model" class="note">{{ detail.usage.model }} · 输入 {{ detail.usage.inputTokens }} / 输出 {{ detail.usage.outputTokens }} token</p>
        <div class="task-actions"><button v-for="id in detail.resultIds" :key="id" type="button" class="text-button" @click="emit('completed', id); emit('close')">查看知识页面</button><button v-if="activeOrganization(detail.task)" type="button" class="text-button" :disabled="busy" @click="cancel(detail.task.taskId)">取消任务</button></div>
      </article>
    </section>
  </dialog>
</template>

<style scoped>
.organization-dialog input[type=radio],.organization-dialog input[type=checkbox]{width:15px;height:15px;min-height:0;max-height:15px;padding:0;margin:3px 0;align-self:flex-start;accent-color:#627e4d;box-shadow:none}
.organization-dialog{width:min(760px,calc(100% - 28px));max-height:90dvh;overflow:auto;padding:26px;border:1px solid var(--line,#d5dbc9);border-radius:12px;background:#fffef8;color:#344535}.organization-dialog::backdrop{background:#273a2d85}.organization-dialog header{display:flex;align-items:flex-start;justify-content:space-between;gap:12px}.organization-dialog h2{margin:0;font-size:23px;font-weight:500}.organization-dialog p,.note{font-size:12px;line-height:1.7;color:#76816c}.close{background:transparent;color:inherit;font-size:26px;padding:0 5px}.executor{display:grid;grid-template-columns:1fr 1fr;gap:10px;margin:18px 0;border:0;padding:0}.executor legend,.sources legend{font-size:13px;margin-bottom:10px}.executor>label{display:flex;gap:10px;border:1px solid #dce1d1;padding:14px;border-radius:6px;cursor:pointer}.executor>label.chosen{border-color:#78925e;background:#f0f4e8}.executor strong{display:block;font-size:13px}.organization-dialog input[type=radio],.organization-dialog input[type=checkbox]{width:auto;flex-shrink:0}.organization-dialog small{display:block;font-size:11px;line-height:1.7;color:#818b76;margin-top:5px}.organization-fields{display:grid;grid-template-columns:1fr 1fr;gap:12px}.organization-fields label,.topic{display:block;font-size:12px}.organization-fields select,.topic input{display:block;width:100%;padding:9px;border:1px solid #d0d6c4;background:transparent;margin:6px 0 14px;border-radius:4px;color:inherit}.sources{max-height:240px;overflow:auto;border:1px solid #dde2d3;border-radius:5px;padding:12px}.sources>label{display:flex;gap:10px;align-items:flex-start;font-size:12px;padding:8px 0;border-bottom:1px solid #ecefe4}.sources>label:last-child{border-bottom:0}.sources input{margin-top:4px}.organization-dialog footer{display:flex;align-items:center;justify-content:space-between;gap:15px;margin-top:18px}.organization-dialog footer span{font-size:11px;color:#818b76}.organization-dialog footer button{flex-shrink:0}.error{padding:10px;background:#fff0e8;color:#925238!important;border:1px solid #e9c7b3;font-size:12px;overflow-wrap:anywhere}.task-history{margin-top:26px;padding-top:18px;border-top:1px solid #dce1d2}.task-history h3{margin:0;font-size:15px}.task-history article{padding:16px 0;border-bottom:1px solid #e3e6d9}.task-history article header{font-size:12px}.task-history article>button{margin-top:12px;font-size:12px}.task-history details{font-size:12px;margin-top:12px}.task-history textarea{width:100%;height:140px;margin-top:10px;font-size:12px;line-height:1.7}.task-actions{display:flex;gap:16px;margin-top:10px}.text-button{padding:2px 0;background:transparent;color:#627e4d;font-size:12px}.task-history header>span{white-space:nowrap;color:#6f825d}@media(max-width:600px){.organization-dialog{padding:18px}.executor,.organization-fields{grid-template-columns:1fr}.organization-dialog footer{align-items:flex-start;flex-direction:column}.organization-dialog footer button{align-self:flex-end}}
</style>
