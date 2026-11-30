<template>
  <div class="page editor-page" v-if="article">
    <div class="page-header">
      <div>
        <h2 class="page-title">宣传稿编辑</h2>
        <div class="page-subtitle">
          {{ article.activityTitle }} · 撰写人 {{ article.authorName }} · 第 {{ article.currentVersion }} 版
          <el-tag size="small" :type="articleStatusType[article.status] as any" style="margin-left: 8px">
            {{ articleStatusText[article.status] }}
          </el-tag>
        </div>
      </div>
      <div class="flex-gap">
        <el-button @click="router.back()">返回</el-button>
        <el-button :disabled="!editable" :loading="saving" @click="saveDraft">保存草稿</el-button>
        <el-button type="primary" :disabled="!editable" :loading="submitting" @click="submitReview">提交审核</el-button>
      </div>
    </div>

    <div v-if="article.lastReviewReason" class="ai-note" style="background: #fef0f0; border-color: #fbc4c4; color: #b25252">
      <el-icon><WarningFilled /></el-icon>
      <div>上次审批驳回理由：{{ article.lastReviewReason }}（修改后可重新提交）</div>
    </div>

    <div class="editor-body">
      <el-row :gutter="16" class="editor-row">
        <el-col :span="17" class="editor-col">
          <div class="card-block editor-main">
            <el-input v-model="title" :disabled="!editable" class="title-input" placeholder="稿件标题" />
            <el-input
              v-model="content"
              type="textarea"
              :rows="10"
              :disabled="!editable"
              class="editor-textarea"
              placeholder="正文（可直接使用右侧 AI 辅助生成初稿，再人工修改）"
            />
            <div class="muted" style="margin-top: 8px">字数：{{ content.length }}</div>
          </div>
        </el-col>

        <el-col :span="7" class="editor-col">
          <div class="editor-side">
            <div class="card-block">
              <div class="flex-between" style="margin-bottom: 10px">
                <b>AI 辅助（RAG）</b>
                <el-tag size="small" type="success">建议</el-tag>
              </div>
              <el-input v-model="keywords" placeholder="写作要点：舞台亮点、颁奖、观众反应" />
              <el-select v-model="tone" style="width: 100%; margin-top: 8px">
                <el-option label="正式、简洁" value="正式、简洁" />
                <el-option label="活泼、有现场感" value="活泼、有现场感" />
                <el-option label="新闻通稿风格" value="新闻通稿风格" />
              </el-select>
              <div class="flex-gap" style="margin-top: 10px">
                <el-button type="success" :loading="drafting" :disabled="!editable" @click="generateDraft">
                  生成初稿
                </el-button>
                <el-button :loading="polishing" :disabled="!editable || !content" @click="polish">润色</el-button>
              </div>
              <div v-if="aiNotice" class="muted" style="margin-top: 10px; line-height: 1.7">{{ aiNotice }}</div>
            </div>

            <div class="card-block ref-block">
              <div class="flex-between" style="margin-bottom: 10px">
                <b>可引用的已入库素材</b>
                <span class="muted">{{ references.length }} 份</span>
              </div>
              <div class="ref-list">
                <div v-if="references.length === 0" class="muted">该活动还没有审批通过的素材</div>
                <div v-for="item in references" :key="item.id" class="ref-item">
                  <div class="ref-title">{{ item.title }}</div>
                  <div class="muted ref-desc" :title="item.description || '（无说明）'">{{ item.description || '（无说明）' }}</div>
                  <div class="tag-list" style="margin-top: 4px">
                    <el-tag v-for="tag in item.tags" :key="tag" size="small">{{ tag }}</el-tag>
                  </div>
                </div>
              </div>
            </div>

            <div class="card-block versions-block">
              <div class="flex-between" style="margin-bottom: 10px">
                <b>版本记录</b>
                <el-button text size="small" @click="loadVersions">刷新</el-button>
              </div>
              <div class="version-list">
                <div v-for="version in versions" :key="version.versionNo" class="ref-item">
                  <div class="flex-between">
                    <span>第 {{ version.versionNo }} 版 · {{ version.submitterName }}</span>
                    <span class="muted">{{ version.submittedAt }}</span>
                  </div>
                  <div class="muted">{{ version.changeNote || '（无说明）' }}</div>
                </div>
              </div>
            </div>
          </div>
        </el-col>
      </el-row>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { activityApi, aiApi, articleApi } from '../api'
import type { ArticleVO, VersionVO } from '../api/types'
import { articleStatusText, articleStatusType, modelLabel } from '../utils/labels'
import { useUserStore } from '../store/user'

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const articleId = computed(() => Number(route.params.id))
const article = ref<ArticleVO | null>(null)
const title = ref('')
const content = ref('')
const versions = ref<VersionVO[]>([])
const references = ref<Array<{ id: number; title: string; fileType: string; description?: string; tags: string[] }>>([])

const keywords = ref('')
const tone = ref('正式、简洁')
const drafting = ref(false)
const polishing = ref(false)
const saving = ref(false)
const submitting = ref(false)
const aiNotice = ref('')

const editable = computed(() => {
  if (!article.value) return false
  if (article.value.authorId !== store.user?.id) return false
  return article.value.status === 'DRAFT' || article.value.status === 'REJECTED'
})

async function load() {
  const detail = await articleApi.detail(articleId.value)
  article.value = detail
  title.value = detail.title
  content.value = detail.content || ''
  const refs = await activityApi.referenceMaterials(detail.activityId, 20)
  references.value = refs
  await loadVersions()
}

async function loadVersions() {
  if (!article.value) return
  versions.value = await articleApi.versions(article.value.id)
}

async function saveDraft() {
  if (!article.value) return
  if (!title.value.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  saving.value = true
  try {
    article.value = await articleApi.save(article.value.id, {
      title: title.value.trim(),
      content: content.value,
      changeNote: '保存草稿'
    })
    ElMessage.success('草稿已保存')
    await loadVersions()
  } finally {
    saving.value = false
  }
}

async function submitReview() {
  if (!article.value) return
  if (content.value.trim().length < 10) {
    ElMessage.warning('正文太短，请完善后再提交')
    return
  }
  let changeNote: string | undefined
  if (article.value.status === 'REJECTED') {
    try {
      const { value } = await ElMessageBox.prompt(
        '请简要说明本次修改内容；若正文没有改动，则必须填写修改说明。',
        '重新提交审核',
        { confirmButtonText: '提交', cancelButtonText: '取消', inputPlaceholder: '例如：补充了颁奖环节与观众反馈' })
      changeNote = value?.trim() || undefined
    } catch {
      return
    }
  }
  submitting.value = true
  try {
    article.value = await articleApi.submit(article.value.id, {
      title: title.value.trim(),
      content: content.value,
      changeNote
    })
    ElMessage.success('已提交审核，管理员会收到通知')
    await loadVersions()
  } finally {
    submitting.value = false
  }
}

async function generateDraft() {
  if (!article.value) return
  drafting.value = true
  try {
    const draft = await aiApi.draft({
      activityId: article.value.activityId,
      keywords: keywords.value || undefined,
      tone: tone.value
    })
    if (draft.content) {
      content.value = draft.content
    }
    if (draft.title && !title.value.trim()) {
      title.value = draft.title
    }
    aiNotice.value = `${draft.notice}（模型：${modelLabel(draft.model)}，引用素材 ${draft.referenceMaterialIds.length} 份）`
    ElMessage.success('已生成初稿，请人工核对修改')
  } finally {
    drafting.value = false
  }
}

async function polish() {
  if (!content.value.trim()) {
    ElMessage.warning('请先输入正文')
    return
  }
  polishing.value = true
  try {
    const result = await aiApi.polish(content.value, '保持校园宣传稿风格')
    if (result.aiGenerated) {
      content.value = result.content
    }
    aiNotice.value = `${result.notice}（模型：${modelLabel(result.model)}）`
    ElMessage.success(result.aiGenerated ? '已润色' : '已做本地格式整理')
  } finally {
    polishing.value = false
  }
}

onMounted(load)
</script>

<style scoped>
/* 编辑页撑满可视高度：正文框随窗口伸缩，不再固定 20 行 + 内部滚动条 */
.editor-page {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  box-sizing: border-box;
}

.editor-body {
  flex: 1;
  min-height: 0;
  display: flex;
}

.editor-row {
  flex: 1;
  width: 100%;
  min-height: 0;
}

.editor-row .editor-col {
  height: 100%;
}

.editor-main {
  height: 100%;
  display: flex;
  flex-direction: column;
  margin-bottom: 0;
  box-sizing: border-box;
}

.editor-textarea {
  flex: 1;
  min-height: 160px;
  display: flex;
  flex-direction: column;
  margin-top: 12px;
}

/* el-input 的 textarea 外层默认随 rows 定高，这里改成撑满父容器
   （百分比高度对 flex 项不生效，用 flex:1 拉伸才可靠） */
.editor-textarea :deep(.el-textarea__inner) {
  flex: 1;
  height: auto;
  resize: none;
}

/* 右栏：卡片保持自然高度，放不下时整栏滚动（内容够高时不会出现滚动条） */
.editor-side {
  height: 100%;
  min-height: 0;
  overflow-y: auto;
  box-sizing: border-box;
}

.editor-side .card-block {
  margin-bottom: 12px;
}

.editor-side .card-block:last-child {
  margin-bottom: 0;
}

/* 窄屏（手机/半屏）才退回自然高度并叠成单列 */
@media (max-width: 900px) {
  .editor-page {
    height: auto;
  }

  .editor-main,
  .editor-side {
    height: auto;
  }

  .ref-block,
  .versions-block {
    max-height: none;
  }

  .editor-textarea {
    min-height: 320px;
  }
}

.title-input :deep(.el-input__inner) {
  font-size: 18px;
  font-weight: 600;
}

.ref-item {
  padding: 6px 0;
  border-bottom: 1px dashed #ebeef5;
  font-size: 12px;
}

.ref-desc {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ref-title {
  font-weight: 600;
  font-size: 13px;
  margin-bottom: 2px;
}
</style>
