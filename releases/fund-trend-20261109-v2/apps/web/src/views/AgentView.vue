<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { cancelAgentRun, createAgentRun, getAgentRun, listAgentRuns, sendAgentInput } from '../api/agent'
import type { AgentEvent, AgentRun } from '../api/agent'
import { describeApiError } from '../api/http'
import { invalidateContentReads } from '../api/read-cache'
import MarkdownContent from '../components/MarkdownContent.vue'

const route = useRoute()
const router = useRouter()
const history = ref<AgentRun[]>([])
const selected = ref<AgentRun | null>(null)
const events = ref<AgentEvent[]>([])
const instruction = ref('')
const input = ref('')
const busy = ref(false)
const loading = ref(true)
const error = ref('')
const reconnecting = ref(false)
let source: EventSource | undefined
let generation = 0
let refreshGeneration = 0

const active = computed(() => selected.value && ['QUEUED', 'RUNNING'].includes(selected.value.status))
const labels: Record<string, string> = {
  QUEUED: '等待开始', RUNNING: '正在处理', WAITING_USER: '等待你补充',
  SUCCEEDED: '已经完成', FAILED: '执行遇到问题', CANCELLED: '已停止',
}
const tools: Record<string, string> = {
  list_captures: '读取碎片', classify_captures: '整理碎片分类',
  draft_capture_article: '生成文章草稿', save_capture_article: '保存文章与原始来源', create_reminder: '创建检查提醒',
}

function eventText(event: AgentEvent): string {
  if (event.type === 'tool.started') return `正在${tools[event.payload.tool || ''] || '处理'}…`
  if (event.type === 'tool.completed') return `已${tools[event.payload.tool || ''] || '完成处理'}`
  if (event.type === 'tool.failed') return `${tools[event.payload.tool || ''] || '处理'}未成功：${event.payload.result?.message || '请查看任务结果'}`
  if (event.type === 'run.finished') return labels[event.payload.status || ''] || '处理结束'
  return event.type === 'run.started' ? '开始处理你的任务' : '任务已接收'
}

function remember(run: AgentRun): void {
  history.value = [run, ...history.value.filter(item => item.runId !== run.runId)]
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
}

async function refresh(id: string): Promise<void> {
  const current = ++refreshGeneration
  const run = await getAgentRun(id)
  if (current !== refreshGeneration || selected.value?.runId !== id) return
  remember(run)
  if (selected.value?.runId === id) selected.value = run
}

function subscribe(id: string): void {
  source?.close()
  const connection = new EventSource(`/api/agent/runs/${encodeURIComponent(id)}/events`)
  source = connection
  connection.onopen = () => { if (source === connection) reconnecting.value = false }
  connection.addEventListener('agent.event', (raw) => {
    if (source !== connection || selected.value?.runId !== id) return
    const event = JSON.parse((raw as MessageEvent<string>).data) as AgentEvent
    if (events.value.some(item => item.eventId === event.eventId)) return
    events.value.push(event)
    if (event.type === 'tool.completed') {
      invalidateContentReads()
      void refresh(id).catch(caught => { error.value = describeApiError(caught, '暂时无法刷新成果。') })
    }
    if (event.type === 'run.finished') {
      void refresh(id).then(() => {
        if (source === connection && !active.value) { connection.close(); reconnecting.value = false }
      }).catch(caught => { error.value = describeApiError(caught, '暂时无法读取任务结果。') })
    }
  })
  connection.onerror = () => {
    if (source === connection) reconnecting.value = true
  }
}

async function select(id: string): Promise<void> {
  const current = ++generation
  refreshGeneration++
  source?.close()
  events.value = []
  reconnecting.value = false
  error.value = ''
  try {
    const run = await getAgentRun(id)
    if (current !== generation) return
    selected.value = run
    remember(run)
    await router.replace({ query: { run: id } })
    if (current === generation) subscribe(id)
  } catch (caught) {
    if (current === generation) error.value = describeApiError(caught, '任务暂时无法加载。')
  }
}

async function start(): Promise<void> {
  if (busy.value || !instruction.value.trim()) return
  busy.value = true
  error.value = ''
  try {
    const run = await createAgentRun(instruction.value.trim())
    instruction.value = ''
    await select(run.runId)
  } catch (caught) { error.value = describeApiError(caught, '任务没有创建成功。') }
  finally { busy.value = false }
}

async function continueTask(): Promise<void> {
  const run = selected.value
  if (!run || busy.value || !input.value.trim()) return
  busy.value = true
  error.value = ''
  try {
    selected.value = await sendAgentInput(run.runId, input.value.trim())
    input.value = ''
    subscribe(run.runId)
  } catch (caught) { error.value = describeApiError(caught, '补充要求暂时没有发送成功。') }
  finally { busy.value = false }
}

async function stop(): Promise<void> {
  if (!selected.value || busy.value) return
  busy.value = true
  try { selected.value = await cancelAgentRun(selected.value.runId); remember(selected.value) }
  catch (caught) { error.value = describeApiError(caught, '暂时无法停止任务。') }
  finally { busy.value = false }
}

onMounted(async () => {
  try {
    history.value = await listAgentRuns()
    const id = typeof route.query.run === 'string' ? route.query.run : history.value[0]?.runId
    if (id) await select(id)
  } catch (caught) { error.value = describeApiError(caught, '任务列表暂时无法加载。') }
  finally { loading.value = false }
})
onBeforeUnmount(() => { generation++; source?.close() })
</script>

<template>
  <div class="agent-page">
    <header class="page-heading">
      <p class="eyebrow">A LITTLE HELP</p>
      <h1>交给小猫</h1>
      <p>把碎片整理成有来源的文章，再为未来的自己留一个提醒。</p>
    </header>

    <form class="agent-composer" @submit.prevent="start">
      <label for="agent-instruction">想让小猫帮你做什么？</label>
      <textarea id="agent-instruction" v-model="instruction" rows="3" placeholder="整理昨天的碎片，保存成文章，明晚八点提醒我检查。" />
      <div class="agent-actions"><span>提醒时间按北京时间理解。</span><button :disabled="busy || !instruction.trim()">{{ busy ? '正在提交…' : '开始处理' }}</button></div>
    </form>

    <p v-if="error" class="agent-error" role="alert">{{ error }}</p>
    <p v-if="loading" role="status">正在查看之前的任务…</p>

    <div v-else class="agent-layout">
      <aside class="agent-history" aria-label="最近任务">
        <h2>最近交代的事</h2>
        <p v-if="!history.length">还没有任务，写下第一件想做的事吧。</p>
        <button v-for="run in history" :key="run.runId" class="agent-history-item" :class="{ selected: selected?.runId === run.runId }" :aria-pressed="selected?.runId === run.runId" @click="select(run.runId)">
          <span>{{ run.instruction }}</span><small>{{ labels[run.status] }}</small>
        </button>
      </aside>

      <section v-if="selected" class="agent-task" aria-label="任务详情">
        <div class="agent-task-heading"><h2>{{ labels[selected.status] }}</h2><button v-if="active || selected.status === 'WAITING_USER'" class="secondary" :disabled="busy" @click="stop">停止任务</button></div>
        <p class="agent-request">{{ selected.instruction }}</p>
        <p v-if="reconnecting" role="status">连接暂时中断，正在重新连接，任务会继续处理。</p>
        <details class="agent-progress-details" :open="!!active">
          <summary>查看处理记录</summary>
          <ol class="agent-progress" aria-label="处理进度" aria-live="polite">
            <li v-for="event in events.filter(item => item.type !== 'model.completed')" :key="event.eventId" :class="{ failed: event.type === 'tool.failed' }">{{ eventText(event) }}</li>
          </ol>
        </details>
        <p v-if="selected.error" class="agent-error" role="alert">{{ selected.error }}</p>
        <MarkdownContent v-if="selected.result.message" :content="selected.result.message" />

        <div v-if="selected.result.article" class="agent-artifact">
          <span>已保存文章</span><RouterLink :to="`/records/${selected.result.article.recordId}`">{{ selected.result.article.title || '查看文章' }} ↗</RouterLink>
          <small>原始碎片已关联，可在文章详情中追溯。</small>
        </div>
        <div v-if="selected.result.reminder" class="agent-artifact">
          <span>已创建提醒</span><RouterLink to="/reminders">{{ selected.result.reminder.content }} ↗</RouterLink>
          <small>{{ new Date(selected.result.reminder.remindAt).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai' }) }} · 北京时间</small>
        </div>
        <details v-if="selected.result.draft && !selected.result.article" class="agent-artifact">
          <summary>查看文章草稿：{{ selected.result.draft.title }}</summary>
          <MarkdownContent :content="selected.result.draft.content" />
        </details>
        <form v-if="selected.status === 'WAITING_USER'" class="agent-followup" @submit.prevent="continueTask">
          <label for="agent-input">补充这件事的要求</label>
          <textarea id="agent-input" v-model="input" rows="2" placeholder="例如：明晚八点提醒我。" />
          <button :disabled="busy || !input.trim()">继续处理</button>
        </form>
        <p v-if="selected.status === 'CANCELLED'" class="agent-note">后续操作已停止，上方已保存的文章和提醒仍然保留。</p>
      </section>
      <section v-else class="agent-task agent-empty"><p>写下一句话，小猫会把每一步的进展放在这里。</p></section>
    </div>
  </div>
</template>

<style scoped>
.agent-page { max-width: 1120px; margin: 0 auto; padding: 50px 0 60px; }
.agent-composer, .agent-task { background: rgba(255, 253, 248, .48); border: 1px solid rgba(106, 112, 91, .19); border-radius: 14px; padding: 24px; }
.agent-composer { margin: 28px 0; }
label { display: block; margin-bottom: 10px; color: #424e3d; }
.agent-page textarea { box-sizing: border-box; width: 100%; min-height: 100px; padding: 13px; border: 1px solid #b6beaa; border-radius: 8px; background: rgba(255,255,255,.45); color: inherit; font: inherit; line-height: 1.7; resize: vertical; }
button { cursor: pointer; border: 1px solid #6e7b60; border-radius: 8px; background: #59694d; color: #fffdf8; padding: 10px 18px; font: inherit; }
button:disabled { opacity: .5; cursor: default; }
.agent-actions, .agent-task-heading { display: flex; justify-content: space-between; align-items: center; gap: 16px; }
.agent-actions { margin-top: 12px; }
.agent-actions span, small, .agent-note { color: #6b725f; font-size: 13px; }
.agent-layout { display: grid; grid-template-columns: 230px minmax(0, 1fr); gap: 26px; }
h2 { font-size: 20px; font-weight: 500; margin: 0 0 16px; }
.agent-task-heading h2 { margin: 0; }
.agent-history-item { display: block; width: 100%; text-align: left; padding: 14px; margin-bottom: 10px; color: #48543f; background: transparent; border-color: transparent; }
.agent-history-item.selected { background: rgba(218,224,207,.55); border-color: #a6b096; }
.agent-history-item span { display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; line-height: 1.6; }
.agent-history-item small { display: block; margin-top: 6px; }
.secondary { background: transparent; color: #59694d; }
.agent-request { line-height: 1.9; padding-bottom: 16px; border-bottom: 1px solid #d2d7c8; }
.agent-progress { padding-left: 22px; color: #647358; line-height: 2; font-size: 14px; }
.agent-progress-details { margin: 16px 0; color: #647358; font-size: 14px; }
.agent-progress-details summary { cursor: pointer; }
.agent-error, .failed { color: #9b483d; overflow-wrap: anywhere; }
.agent-artifact { margin-top: 20px; border-left: 2px solid #8f9c7d; padding: 12px 16px; background: rgba(220,226,211,.35); }
.agent-artifact > span, .agent-artifact > a, .agent-artifact > small { display: block; }
.agent-artifact a { color: #435e35; margin: 7px 0; }
.agent-artifact > span { font-size: 12px; color: #6b725f; }
.agent-followup { margin-top: 24px; padding-top: 20px; border-top: 1px solid #d2d7c8; }
.agent-followup button { margin-top: 12px; }
.agent-empty { display: grid; place-items: center; min-height: 180px; color: #6b725f; }
@media (max-width: 720px) {
  .agent-page { padding-top: 30px; }
  .agent-layout { grid-template-columns: 1fr; }
  .agent-history { max-height: 220px; overflow: auto; }
  .agent-composer, .agent-task { padding: 18px; }
  .agent-actions { flex-wrap: wrap; }
}
</style>
