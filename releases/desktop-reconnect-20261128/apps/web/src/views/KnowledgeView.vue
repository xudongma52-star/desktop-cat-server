<script setup lang="ts">
import { useAuthStore } from '../stores/auth'
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import KnowledgeArticles from '../components/knowledge/KnowledgeArticles.vue'
import KnowledgeChat from '../components/knowledge/KnowledgeChat.vue'
import WikiConnection from '../components/wiki/WikiConnection.vue'
import WikiOrganization from '../components/wiki/WikiOrganization.vue'
import '../components/knowledge/knowledge-workspace.css'
const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const connecting = ref(false)
const organizing = ref(false)
const articlesVersion = ref(0)
const mode = computed(() => route.query.view === 'chat' ? 'chat' : 'articles')
function selectMode(view: 'articles' | 'chat') {
  void router.replace({ name: 'knowledge', query: { ...route.query, view: view === 'chat' ? 'chat' : undefined } })
}
function openDocument(id: number) {
  void router.replace({ name: 'knowledge', query: { ...route.query, view: undefined, doc: id } })
}
function organized(id: number) { articlesVersion.value++; openDocument(id) }
</script>

<template>
  <div class="knowledge-hub">
    <header class="knowledge-toolbar"><h1>知识库</h1><nav class="knowledge-modes" aria-label="知识库视图"><button type="button" :class="{ active: mode === 'articles' }" :aria-pressed="mode === 'articles'" @click="selectMode('articles')">文章</button><button type="button" :class="{ active: mode === 'chat' }" :aria-pressed="mode === 'chat'" @click="selectMode('chat')">{{ auth.readOnly ? '问答记录' : '问答' }}</button></nav><div v-if="!auth.readOnly" class="knowledge-tools"><button type="button" @click="organizing = true">整理知识</button><button type="button" class="secondary" @click="connecting = true">连接 Codex</button></div></header>
    <KnowledgeArticles :key="articlesVersion" v-show="mode === 'articles'" />
    <KnowledgeChat v-show="mode === 'chat'" @open-document="openDocument" />
    <WikiConnection v-if="connecting" project="desktop-cat" @close="connecting = false" />
    <WikiOrganization v-if="organizing" @close="organizing = false" @completed="organized" />
  </div>
</template>
