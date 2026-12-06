<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { describeApiError } from '../api/http'
import { getRecords, type RecordListItem } from '../api/records'
import { getWeeklyBoard, type WeeklyBoard } from '../api/recommendations'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const route = useRoute()
const board = ref<WeeklyBoard | null>(null)
const articles = ref<RecordListItem[]>([])
const loading = ref(false)
const error = ref('')
const articleError = ref('')
let active = true
let timer: ReturnType<typeof setTimeout> | undefined

async function loadPublicArticles() {
  const result: RecordListItem[] = []
  for (let page = 1; active; page++) {
    const batch = await getRecords(page, 20, '', true)
    result.push(...batch.items.filter(article => article.visibility === 'PUBLIC'))
    if (result.length >= 4 || page >= batch.totalPages || !batch.items.length) break
  }
  return result.slice(0, 4)
}

async function refresh() {
  if (loading.value) return
  loading.value = true
  error.value = ''
  articleError.value = ''
  articles.value = []
  board.value = null
  try {
    board.value = await getWeeklyBoard()
    if (active && !board.value.entries.length) {
      try {
        articles.value = await loadPublicArticles()
      } catch (cause) {
        articleError.value = describeApiError(cause, '公开文章暂时无法加载。')
      }
    }
  } catch (cause) {
    error.value = describeApiError(cause, '本周推荐榜暂时无法加载。')
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  await refresh()
  if (active && route.query.pending === '1') timer = setTimeout(refresh, 1600)
})
onBeforeUnmount(() => { active = false; clearTimeout(timer) })
</script>

<template>
  <div class="content-page narrow-page weekly-page">
    <RouterLink class="back-link" to="/records">← 我的记录</RouterLink>
    <header>
      <h1>本周文章推荐榜</h1>
      <button type="button" class="button secondary" :disabled="loading" @click="refresh">刷新榜单</button>
    </header>
    <p v-if="loading" role="status">正在读取榜单…</p>
    <p v-else-if="error" role="alert">{{ error }}</p>
    <template v-else-if="board">
      <ol v-if="board.entries.length" aria-label="本周排名">
        <li v-for="entry in board.entries" :key="entry.recordId">
          <RouterLink :to="{ name: 'record-detail', params: { recordId: entry.recordId } }">{{ entry.title }}</RouterLink>
          <small>本周 {{ entry.weekly }} 票 · 累计 {{ entry.total }} 票</small>
        </li>
      </ol>
      <template v-else>
        <p>本周还没有文章上榜。{{ auth.readOnly ? '你可以先浏览公开文章。' : '打开公开文章，点「推荐这篇」即可参与排名。' }}</p>
        <p v-if="articleError" role="alert">{{ articleError }}</p>
        <section v-else-if="articles.length">
          <h2>近期公开文章</h2>
          <ul>
            <li v-for="article in articles" :key="article.recordId">
              <RouterLink :to="{ name: 'record-detail', params: { recordId: article.recordId } }">
                {{ article.title || '没有标题的一天' }}
              </RouterLink>
            </li>
          </ul>
        </section>
        <p v-else>当前空间还没有公开文章。</p>
      </template>
    </template>
  </div>
</template>

<style scoped>
.weekly-page { padding-bottom: 4rem; }
.weekly-page header { display: flex; align-items: center; justify-content: space-between; gap: 1rem; flex-wrap: wrap; margin-block: 1.2rem; }
.weekly-page h1 { margin: 0; }
.weekly-page h2 { margin-top: 2rem; font-size: 1.3rem; }
.weekly-page li { padding-block: .7rem; line-height: 1.65; border-bottom: 1px solid #d9dccf; overflow-wrap: anywhere; }
.weekly-page li a, .back-link { color: #405635; text-underline-offset: .2em; }
.weekly-page small { display: block; }
</style>
