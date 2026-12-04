<script setup lang="ts">
import { nextTick, onMounted, onBeforeUnmount, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { describeApiError } from '../api/http'
import { getWeeklyBoard, hasRecommendations, recommendArticle, type WeeklyBoard } from '../api/recommendations'

const props = defineProps<{ recordId: number; readOnly: boolean }>()
const enabled = ref(false)
const open = ref(false)
const loading = ref(false)
const submitting = ref(false)
const notice = ref('')
const boardError = ref('')
const board = ref<WeeklyBoard | null>(null)
let refreshTimer: ReturnType<typeof setTimeout> | undefined
let active = true
const entrance = ref<HTMLElement | null>(null)

onMounted(async () => {
  enabled.value = await hasRecommendations()
  if (enabled.value && window.location.hash === '#weekly-recommendations') {
    await nextTick()
    entrance.value?.scrollIntoView({ block: 'start' })
  }
})
onBeforeUnmount(() => { active = false; clearTimeout(refreshTimer) })

async function refresh() {
  if (loading.value) return
  loading.value = true
  board.value = null
  boardError.value = ''
  try {
    board.value = await getWeeklyBoard()
  } catch (error) {
    boardError.value = describeApiError(error, '本周推荐榜暂时无法加载。')
  } finally {
    loading.value = false
  }
}

function toggleBoard() {
  open.value = !open.value
  if (open.value) void refresh()
}

async function recommend() {
  if (submitting.value) return
  submitting.value = true
  notice.value = ''
  try {
    await recommendArticle(props.recordId)
    notice.value = '推荐已受理，计入后会显示在本周榜单。'
    if (active && open.value) refreshTimer = setTimeout(() => { if (open.value) void refresh() }, 1500)
  } catch (error) {
    notice.value = describeApiError(error, '暂时无法提交推荐。')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <section v-if="enabled" id="weekly-recommendations" ref="entrance" class="recommendations" aria-label="文章推荐">
    <div class="actions">
      <button v-if="!readOnly" type="button" class="button secondary" :disabled="submitting" @click="recommend">
        {{ submitting ? '提交中…' : '推荐这篇' }}
      </button>
      <button class="board-toggle" type="button" :aria-expanded="open" @click="toggleBoard">
        {{ open ? '收起本周推荐榜' : '查看本周推荐榜' }}
      </button>
    </div>
    <p v-if="notice" role="status">{{ notice }}</p>
    <div v-if="open" class="board">
      <div class="actions">
        <h2>本周文章推荐榜</h2>
        <button type="button" class="board-toggle" :disabled="loading" @click="refresh">刷新</button>
      </div>
      <p v-if="loading" role="status">正在读取榜单…</p>
      <p v-else-if="boardError" role="alert">{{ boardError }}</p>
      <template v-else-if="board">
        <p v-if="!board.entries.length">本周还没有文章上榜。</p>
        <ol v-else>
          <li v-for="entry in board.entries" :key="entry.recordId">
            <RouterLink :to="`/records/${entry.recordId}`">{{ entry.title }}</RouterLink>
            <span>本周 {{ entry.weekly }} · 累计 {{ entry.total }}</span>
          </li>
        </ol>
      </template>
    </div>
  </section>
</template>

<style scoped>
.recommendations { margin-block: 1.5rem; scroll-margin-top: 7rem; }
.actions { display: flex; flex-wrap: wrap; align-items: center; gap: .8rem; }
.board-toggle { background: none; border: 0; color: inherit; cursor: pointer; text-decoration: underline; text-underline-offset: .2em; }
.board { margin-top: 1rem; padding-block: .75rem; border-top: 1px solid #eadfd2; }
.board h2 { font-size: 1.1rem; margin: 0; }
.board li { margin-block: .5rem; overflow-wrap: anywhere; }
.board li span { display: inline-block; margin-inline-start: .75rem; font-size: .85rem; }
</style>
