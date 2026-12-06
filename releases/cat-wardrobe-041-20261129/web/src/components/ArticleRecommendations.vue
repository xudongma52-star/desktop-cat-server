<script setup lang="ts">
import { nextTick, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { describeApiError } from '../api/http'
import { hasRecommendations, recommendArticle } from '../api/recommendations'

const props = defineProps<{ recordId?: number; anchor?: boolean }>()
const enabled = ref(false)
const busy = ref(false)
const accepted = ref(false)
const notice = ref('')
const entrance = ref<HTMLElement | null>(null)

onMounted(async () => {
  enabled.value = await hasRecommendations()
  if (enabled.value && props.anchor && location.hash === '#weekly-recommendations') {
    await nextTick()
    entrance.value?.scrollIntoView({ block: 'start' })
  }
})

async function recommend() {
  if (!props.recordId || busy.value) return
  busy.value = true
  notice.value = ''
  try {
    await recommendArticle(props.recordId)
    accepted.value = true
    notice.value = '推荐已受理，计入后可在本周榜单查看。'
  } catch (error) {
    notice.value = describeApiError(error, '暂时无法提交推荐。')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div v-if="enabled" ref="entrance" :id="anchor ? 'weekly-recommendations' : undefined" class="weekly-actions">
    <RouterLink class="weekly-link" :to="{ name: 'weekly-recommendations', query: accepted ? { pending: '1' } : {} }">
      本周推荐榜 <span aria-hidden="true">→</span>
    </RouterLink>
    <button v-if="recordId" type="button" class="button secondary" :disabled="busy" @click="recommend">
      {{ busy ? '提交中…' : '推荐这篇' }}
    </button>
    <span v-if="notice" role="status">{{ notice }}</span>
  </div>
</template>

<style scoped>
.weekly-actions { display: flex; align-items: center; gap: .8rem; flex-wrap: wrap; margin-block: .65rem; scroll-margin-top: 7rem; }
.weekly-link { display: inline-flex; align-items: center; gap: .45rem; padding: .4rem .8rem; border: 1px solid #abb29e; border-radius: .3rem; color: #37472e; text-decoration: none; font-size: .95rem; line-height: 1.5; }
.weekly-link:hover, .weekly-link:focus-visible { background: #e5eadf; }
</style>
