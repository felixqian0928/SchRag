<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">审批中心</h2>
        <div class="page-subtitle">
          通过即入库（并写入向量库），驳回必须填理由；管理员不能审批超级管理员提交的内容
        </div>
      </div>
      <el-button @click="loadAll">刷新</el-button>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane :label="`素材待审批（${materials.length}）`" name="material">
        <div class="card-block">
          <el-table v-loading="loading" :data="materials" empty-text="暂无待审批素材（已处理的不再显示，可到素材库查看结果）">
            <el-table-column prop="title" label="素材" min-width="170" />
            <el-table-column prop="activityTitle" label="活动" min-width="150" />
            <el-table-column prop="nodeName" label="节点" width="130" />
            <el-table-column prop="uploaderName" label="提交人" width="140">
              <template #default="{ row }">
                {{ row.uploaderName }}
                <el-tag v-if="row.uploaderRole === 'OWNER'" size="small" type="danger">超级管理员</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="类型" width="80">
              <template #default="{ row }">{{ fileTypeText[row.fileType] }}</template>
            </el-table-column>
            <el-table-column prop="currentVersion" label="版本" width="70" />
            <el-table-column label="标签" min-width="180">
              <template #default="{ row }">
                <div class="tag-list">
                  <el-tag v-for="tag in row.tags" :key="tag.name" size="small"
                    :type="tag.source === 'AI' ? 'success' : 'info'">{{ tag.name }}</el-tag>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="createdAt" label="提交时间" width="170" />
            <el-table-column label="操作" width="200" fixed="right">
              <template #default="{ row }">
                <el-button text type="primary" size="small" @click="openMaterial(row)">详情/审批</el-button>
                <el-button text size="small" :disabled="reviewing" @click="quickApprove(row)">快速通过</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <el-tab-pane :label="`稿件待审核（${articles.length}）`" name="article">
        <div class="card-block">
          <el-table v-loading="loading" :data="articles" empty-text="暂无待审核稿件（已处理的不再显示，可到稿件列表查看结果）">
            <el-table-column prop="title" label="标题" min-width="200" />
            <el-table-column prop="activityTitle" label="活动" min-width="150" />
            <el-table-column prop="authorName" label="撰写人" width="140">
              <template #default="{ row }">
                {{ row.authorName }}
                <el-tag v-if="row.authorRole === 'OWNER'" size="small" type="danger">超级管理员</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="currentVersion" label="版本" width="70" />
            <el-table-column prop="updatedAt" label="提交时间" width="170" />
            <el-table-column label="操作" width="160" fixed="right">
              <template #default="{ row }">
                <el-button text type="primary" size="small" @click="openArticle(row)">审阅/审批</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog append-to-body v-model="materialDialog" title="素材审批" width="760px">
      <div v-if="currentMaterial">
        <div class="flex-gap" style="margin-bottom: 10px">
          <el-tag size="small">{{ fileTypeText[currentMaterial.fileType] }}</el-tag>
          <span class="muted">{{ currentMaterial.activityTitle }} / {{ currentMaterial.nodeName }}</span>
          <span class="muted">第 {{ currentMaterial.currentVersion }} 版</span>
          <el-tag v-if="isSelfReview(currentMaterial.uploaderId)" size="small" type="warning">
            你正在审批自己提交的内容，将记录为"自审"
          </el-tag>
        </div>

        <img v-if="currentMaterial.fileType === 'IMAGE'" :src="fileUrl(currentMaterial.id)" class="preview-media" />
        <video v-else-if="currentMaterial.fileType === 'VIDEO'" :src="fileUrl(currentMaterial.id)" controls class="preview-media" />
        <el-alert v-else type="info" :closable="false" show-icon title="文档类素材请下载查看" />

        <el-descriptions :column="2" border size="small" style="margin-top: 12px">
          <el-descriptions-item label="标题">{{ currentMaterial.title }}</el-descriptions-item>
          <el-descriptions-item label="提交人">{{ currentMaterial.uploaderName }}</el-descriptions-item>
          <el-descriptions-item label="文件">{{ currentMaterial.fileName }}</el-descriptions-item>
          <el-descriptions-item label="大小">{{ formatSize(currentMaterial.fileSize) }}</el-descriptions-item>
          <el-descriptions-item label="说明" :span="2">{{ currentMaterial.description || '（无）' }}</el-descriptions-item>
          <el-descriptions-item label="标签" :span="2">
            <div class="tag-list">
              <el-tag v-for="tag in currentMaterial.tags" :key="tag.name" size="small"
                :type="tag.source === 'AI' ? 'success' : 'info'">{{ tag.name }}<span v-if="tag.source === 'AI'"> ·AI</span></el-tag>
              <span v-if="currentMaterial.tags.length === 0" class="muted">暂无标签</span>
            </div>
          </el-descriptions-item>
        </el-descriptions>

        <div v-if="!canReviewMaterial" class="ai-note" style="background: #fdf6ec; border-color: #faecd8; color: #a1731f; margin-top: 12px">
          <el-icon><InfoFilled /></el-icon>
          <div>当前账号无权审批该素材（管理员不能审批超级管理员提交的内容，需超级管理员自审）</div>
        </div>

        <el-input v-model="reason" type="textarea" :rows="3" placeholder="驳回理由（驳回必填，通过可不填）"
          style="margin-top: 12px" />
        <div class="flex-gap" style="margin-top: 10px">
          <el-button tag="a" :href="downloadUrl(currentMaterial.id)" target="_blank" size="small">下载原文件</el-button>
          <el-button size="small" @click="openHistory(currentMaterial)">版本与审批记录</el-button>
        </div>
      </div>
      <template #footer>
        <el-button @click="materialDialog = false">关闭</el-button>
        <el-button type="danger" :disabled="!canReviewMaterial" :loading="reviewing" @click="doReview('REJECTED')">
          驳回
        </el-button>
        <el-button type="primary" :disabled="!canReviewMaterial" :loading="reviewing" @click="doReview('APPROVED')">
          通过并入库
        </el-button>
      </template>
    </el-dialog>

    <el-dialog append-to-body v-model="articleDialog" title="稿件审核" width="760px">
      <div v-if="currentArticle">
        <div class="flex-gap" style="margin-bottom: 8px">
          <span class="muted">{{ currentArticle.activityTitle }} · {{ currentArticle.authorName }} · 第
            {{ currentArticle.currentVersion }} 版</span>
          <el-tag v-if="isSelfReview(currentArticle.authorId)" size="small" type="warning">自审</el-tag>
        </div>
        <h3 style="margin: 6px 0 12px">{{ currentArticle.title }}</h3>
        <div class="article-content">{{ currentArticle.content }}</div>
        <div v-if="!canReviewArticle" class="ai-note" style="background: #fdf6ec; border-color: #faecd8; color: #a1731f; margin-top: 12px">
          <el-icon><InfoFilled /></el-icon>
          <div>当前账号无权审核该稿件（管理员不能审核超级管理员提交的稿件）</div>
        </div>
        <el-input v-model="reason" type="textarea" :rows="3" placeholder="驳回理由（驳回必填）" style="margin-top: 12px" />
      </div>
      <template #footer>
        <el-button @click="articleDialog = false">关闭</el-button>
        <el-button type="danger" :disabled="!canReviewArticle" :loading="reviewing" @click="doReviewArticle('REJECTED')">
          驳回
        </el-button>
        <el-button type="primary" :disabled="!canReviewArticle" :loading="reviewing" @click="doReviewArticle('APPROVED')">
          通过
        </el-button>
      </template>
    </el-dialog>

    <el-dialog append-to-body v-model="historyDialog" title="版本链与审批记录" width="700px">
      <div v-if="currentMaterial">
        <el-table :data="versions" size="small">
          <el-table-column prop="versionNo" label="版本" width="70" />
          <el-table-column prop="fileName" label="文件" min-width="160" />
          <el-table-column prop="changeNote" label="修改说明" min-width="150" />
          <el-table-column prop="submitterName" label="提交人" width="100" />
          <el-table-column prop="submittedAt" label="提交时间" width="165" />
        </el-table>
        <div style="height: 12px" />
        <el-table :data="reviews" size="small" empty-text="暂无审批记录">
          <el-table-column prop="versionNo" label="版本" width="70" />
          <el-table-column prop="submitterName" label="提交人" width="110" />
          <el-table-column prop="submittedAt" label="提交时间" width="165" />
          <el-table-column prop="reviewerName" label="审批人" width="110" />
          <el-table-column label="结果" width="100">
            <template #default="{ row }">
              <el-tag size="small" :type="row.result === 'APPROVED' ? 'success' : 'danger'">
                {{ row.result === 'APPROVED' ? '通过' : '驳回' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="reason" label="理由" min-width="160" />
          <el-table-column prop="reviewedAt" label="审批时间" width="165" />
        </el-table>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { articleApi, materialApi } from '../api'
import { downloadUrl, fileUrl } from '../api/http'
import type { ArticleVO, MaterialVO, ReviewVO, VersionVO } from '../api/types'
import { fileTypeText, formatSize } from '../utils/labels'
import { useUserStore } from '../store/user'

const store = useUserStore()

const tab = ref('material')
const loading = ref(false)
const reviewing = ref(false)
const materials = ref<MaterialVO[]>([])
const articles = ref<ArticleVO[]>([])

const materialDialog = ref(false)
const articleDialog = ref(false)
const historyDialog = ref(false)
const currentMaterial = ref<MaterialVO | null>(null)
const currentArticle = ref<ArticleVO | null>(null)
const reason = ref('')
const versions = ref<VersionVO[]>([])
const reviews = ref<ReviewVO[]>([])

const canReviewMaterial = computed(() => {
  if (!currentMaterial.value) return false
  if (store.isOwner) return true
  return currentMaterial.value.uploaderRole !== 'OWNER'
})

const canReviewArticle = computed(() => {
  if (!currentArticle.value) return false
  if (store.isOwner) return true
  return currentArticle.value.authorRole !== 'OWNER'
})

function isSelfReview(submitterId: number) {
  return store.user?.id === submitterId
}

async function loadAll() {
  loading.value = true
  try {
    const [materialList, articleList] = await Promise.all([materialApi.pending(), articleApi.pending()])
    materials.value = materialList
    articles.value = articleList
  } finally {
    loading.value = false
  }
}

function openMaterial(row: MaterialVO) {
  currentMaterial.value = row
  reason.value = ''
  materialDialog.value = true
}

function openArticle(row: ArticleVO) {
  currentArticle.value = row
  reason.value = ''
  articleDialog.value = true
}

async function openHistory(row: MaterialVO) {
  const [versionList, reviewList] = await Promise.all([
    materialApi.versions(row.id),
    materialApi.reviews(row.id)
  ])
  versions.value = versionList
  reviews.value = reviewList
  historyDialog.value = true
}

async function doReview(result: 'APPROVED' | 'REJECTED') {
  if (!currentMaterial.value || reviewing.value) return
  if (result === 'REJECTED' && !reason.value.trim()) {
    ElMessage.warning('驳回必须填写理由')
    return
  }
  reviewing.value = true
  try {
    await materialApi.review(currentMaterial.value.id, result, reason.value.trim() || undefined)
    ElMessage.success(result === 'APPROVED' ? '已通过，素材已入库' : '已驳回，已通知提交人修改')
    materialDialog.value = false
    await loadAll()
  } finally {
    reviewing.value = false
  }
}

async function quickApprove(row: MaterialVO) {
  if (reviewing.value) return
  if (row.uploaderRole === 'OWNER' && !store.isOwner) {
    ElMessage.warning('管理员不能审批超级管理员提交的素材')
    return
  }
  reviewing.value = true
  try {
    await ElMessageBox.confirm(`确认通过素材《${row.title}》并入库？`, '快速通过', { type: 'warning' })
    await materialApi.review(row.id, 'APPROVED')
    ElMessage.success('已通过并入库')
    await loadAll()
  } catch {
    // 取消
  } finally {
    reviewing.value = false
  }
}

async function doReviewArticle(result: 'APPROVED' | 'REJECTED') {
  if (!currentArticle.value || reviewing.value) return
  if (result === 'REJECTED' && !reason.value.trim()) {
    ElMessage.warning('驳回必须填写理由')
    return
  }
  reviewing.value = true
  try {
    await articleApi.review(currentArticle.value.id, result, reason.value.trim() || undefined)
    ElMessage.success(result === 'APPROVED' ? '稿件已通过' : '稿件已驳回')
    articleDialog.value = false
    await loadAll()
  } finally {
    reviewing.value = false
  }
}

onMounted(loadAll)
</script>

<style scoped>
.preview-media {
  width: 100%;
  max-height: 380px;
  object-fit: contain;
  background: #f5f7fa;
  border-radius: 6px;
}
</style>
