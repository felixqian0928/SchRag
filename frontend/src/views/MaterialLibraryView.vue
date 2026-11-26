<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">正式素材库</h2>
        <div class="page-subtitle">只有审批通过的素材才能入库；支持结构化筛选与 AI 语义检索</div>
      </div>
      <el-button @click="loadMaterials">刷新</el-button>
    </div>

    <div class="card-block">
      <div class="filter-bar">
        <el-select v-model="filters.activityId" placeholder="按活动筛选" clearable style="width: 200px">
          <el-option v-for="item in activities" :key="item.id" :label="item.title" :value="item.id" />
        </el-select>
        <el-select v-model="filters.fileType" placeholder="素材类型" clearable style="width: 130px">
          <el-option label="图片" value="IMAGE" />
          <el-option label="视频" value="VIDEO" />
          <el-option label="文档" value="DOC" />
        </el-select>
        <el-input v-model="filters.tag" placeholder="按标签筛选" clearable style="width: 150px" />
        <el-input v-model="filters.keyword" placeholder="标题/说明关键词" clearable style="width: 200px"
          @keyup.enter="loadMaterials" />
        <el-button type="primary" @click="loadMaterials">查询</el-button>
      </div>

      <el-divider content-position="left">AI 语义检索（RAG 检索段）</el-divider>
      <div class="flex-gap">
        <el-input v-model="semanticQuery" placeholder="用一句话描述你要找的素材，例如：颁奖合影" style="width: 380px"
          @keyup.enter="doSemanticSearch" />
        <el-button type="success" :loading="searching" @click="doSemanticSearch">语义检索</el-button>
        <span class="muted">检索范围：已入库素材 + 已通过稿件 + 活动信息</span>
      </div>
      <div v-if="hits.length > 0" style="margin-top: 12px">
        <div v-for="hit in hits" :key="`${hit.bizType}-${hit.bizId}`" class="hit-row">
          <el-tag size="small" :type="hit.bizType === 'MATERIAL' ? 'success' : 'info'">
            {{ hit.bizType === 'MATERIAL' ? '素材' : hit.bizType === 'ARTICLE' ? '稿件' : '活动' }}
          </el-tag>
          <b>{{ hit.title }}</b>
          <span class="hit-score">相似度 {{ hit.score }}</span>
          <div class="muted hit-content">{{ hit.content }}</div>
        </div>
      </div>
      <div v-else-if="searched" class="muted" style="margin-top: 10px">没有检索到相关内容</div>
    </div>

    <div v-loading="loading" class="material-grid">
      <div v-for="item in materials" :key="item.id" class="material-card">
        <div class="material-thumb" @click="openPreview(item)">
          <img v-if="item.fileType === 'IMAGE'" :src="fileUrl(item.id)" :alt="item.title" />
          <el-icon v-else-if="item.fileType === 'VIDEO'" :size="34"><VideoCamera /></el-icon>
          <el-icon v-else :size="34"><Document /></el-icon>
        </div>
        <div class="material-body">
          <div class="material-title" :title="item.title">{{ item.title }}</div>
          <div class="material-meta">
            {{ item.activityTitle }} · {{ item.nodeName }}<br />
            {{ item.uploaderName }} · {{ item.createdAt }}
          </div>
          <div class="tag-list" style="margin-top: 8px">
            <el-tag v-for="tag in item.tags" :key="tag.name" size="small"
              :type="tag.source === 'AI' ? 'success' : 'info'">{{ tag.name }}</el-tag>
          </div>
          <div class="flex-gap" style="margin-top: 10px">
            <el-button size="small" @click="openPreview(item)">预览</el-button>
            <el-button size="small" text tag="a" :href="downloadUrl(item.id)" target="_blank">下载</el-button>
          </div>
        </div>
      </div>
      <el-empty v-if="!loading && materials.length === 0" description="暂无已入库素材" style="grid-column: 1/-1" />
    </div>

    <FilePreview v-model="previewVisible" :material="previewMaterial" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { aiApi, activityApi, materialApi } from '../api'
import { downloadUrl, fileUrl } from '../api/http'
import type { ActivityVO, AiSearchHit, MaterialVO } from '../api/types'
import FilePreview from '../components/FilePreview.vue'

const activities = ref<ActivityVO[]>([])
const materials = ref<MaterialVO[]>([])
const loading = ref(false)

const filters = reactive({
  activityId: undefined as number | undefined,
  fileType: '',
  tag: '',
  keyword: ''
})

const semanticQuery = ref('')
const searching = ref(false)
const searched = ref(false)
const hits = ref<AiSearchHit[]>([])

const previewVisible = ref(false)
const previewMaterial = ref<MaterialVO | null>(null)

async function loadActivities() {
  activities.value = await activityApi.list()
}

async function loadMaterials() {
  loading.value = true
  try {
    materials.value = await materialApi.library({
      activityId: filters.activityId || undefined,
      fileType: filters.fileType || undefined,
      tag: filters.tag || undefined,
      keyword: filters.keyword || undefined
    })
  } finally {
    loading.value = false
  }
}

async function doSemanticSearch() {
  if (!semanticQuery.value.trim()) return
  searching.value = true
  try {
    hits.value = await aiApi.search(semanticQuery.value.trim(), filters.activityId, 8)
    searched.value = true
  } finally {
    searching.value = false
  }
}

function openPreview(item: MaterialVO) {
  previewMaterial.value = item
  previewVisible.value = true
}

onMounted(async () => {
  await Promise.all([loadActivities(), loadMaterials()])
})
</script>

<style scoped>
.hit-row {
  padding: 10px 12px;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  margin-bottom: 8px;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.hit-score {
  color: #67c23a;
  font-size: 12px;
}

.hit-content {
  width: 100%;
}
</style>
