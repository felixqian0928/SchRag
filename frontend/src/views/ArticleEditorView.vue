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
                <div class="section-title">问问AI</div>
                <el-tag size="small" type="success">🤖 AI 建议</el-tag>
              </div>
              <el-input v-model="keywords" placeholder="写作要点：舞台亮点、颁奖、观众反应" />
              <el-select v-model="tone" clearable style="width: 100%; margin-top: 8px"
                placeholder="写作风格，如：新闻通稿风格">
                <el-option v-for="item in toneOptions" :key="item" :label="item" :value="item" />
              </el-select>
              <div class="flex-gap ai-actions" style="margin-top: 10px">
                <span class="ai-btn">
                  <el-button type="success" :loading="drafting" :disabled="!editable" @click="generateDraft">
                    生成初稿
                  </el-button>
                  <i class="ai-flag">AI</i>
                </span>
                <span class="ai-btn">
                  <el-button class="btn-polish" :loading="polishing" :disabled="!editable || !content"
                    @click="polish">润色</el-button>
                  <i class="ai-flag">AI</i>
                </span>
              </div>
              <div v-if="aiNotice" class="muted" style="margin-top: 10px; line-height: 1.7">{{ aiNotice }}</div>
            </div>

            <div class="card-block ref-block">
              <div class="flex-between" style="margin-bottom: 10px">
                <div class="section-title">可引用的已入库素材</div>
                <span class="muted">{{ references.length }} 份</span>
              </div>
              <div class="ref-list">
                <div v-if="references.length === 0" class="muted">该活动还没有审批通过的素材</div>
                <div v-for="item in references" :key="item.id" class="ref-item">
                  <el-link type="primary" :underline="false" class="ref-title" @click="openReference(item)">
                    {{ item.title }}
                  </el-link>
                  <div v-if="item.description" class="muted ref-desc" :title="item.description">
                    {{ item.description }}
                  </div>
                  <div class="tag-list" style="margin-top: 4px">
                    <el-tag v-for="tag in item.tags" :key="tag" size="small">{{ tag }}</el-tag>
                  </div>
                </div>
              </div>
            </div>

            <div class="card-block versions-block">
              <div class="flex-between" style="margin-bottom: 10px">
                <div class="section-title">版本记录</div>
                <el-button text size="small" @click="loadVersions">刷新</el-button>
              </div>
              <div class="version-list">
                <div v-for="version in versions" :key="version.versionNo" class="ref-item version-item"
                  :class="{ current: version.current }" @click="showVersion(version)">
                  <div class="flex-between">
                    <span>
                      第 {{ version.versionNo }} 版 · {{ version.submitterName }}
                      <el-tag v-if="version.current" size="small" type="success" style="margin-left: 4px">当前</el-tag>
                      <el-tag v-if="viewingVersionNo === version.versionNo" size="small" type="warning"
                        style="margin-left: 4px">正在查看</el-tag>
                    </span>
                    <span class="version-right">
                      <span class="muted">{{ version.submittedAt }}</span>
                      <el-button v-if="version.deletable" text type="danger" size="small" class="version-del"
                        @click.stop="removeVersion(version)">✕</el-button>
                    </span>
                  </div>
                  <div class="muted">{{ version.changeNote || '（无说明）' }}</div>
                </div>
              </div>
            </div>
          </div>
        </el-col>
      </el-row>
    </div>
    <el-dialog append-to-body v-model="referenceVisible" title="素材详情" width="520px">
      <template v-if="activeReference">
        <div class="ref-dialog-title">{{ activeReference.title }}</div>
        <div class="ref-dialog-row">
          <span class="muted">类型</span>
          <span>{{ fileTypeText[activeReference.fileType] || activeReference.fileType }}</span>
        </div>
        <div v-if="activeReference.description" class="ref-dialog-row">
          <span class="muted">说明</span>
          <span>{{ activeReference.description }}</span>
        </div>
        <div v-if="activeReference.tags.length" class="ref-dialog-row">
          <span class="muted">标签</span>
          <span class="tag-list">
            <el-tag v-for="tag in activeReference.tags" :key="tag" size="small">{{ tag }}</el-tag>
          </span>
        </div>
        <div v-if="!activeReference.description" class="muted" style="margin-top: 8px">
          该素材没有填写说明，标签由 AI 识别 + 人工确认生成。
        </div>
      </template>
      <template #footer>
        <el-button @click="referenceVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { activityApi, aiApi, articleApi } from '../api'
import type { ArticleVersionVO, ArticleVO } from '../api/types'
import { articleStatusText, articleStatusType, fileTypeText, modelLabel } from '../utils/labels'
import { useUserStore } from '../store/user'

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const articleId = computed(() => Number(route.params.id))
const article = ref<ArticleVO | null>(null)
const title = ref('')
const content = ref('')
const versions = ref<ArticleVersionVO[]>([])
type ReferenceItem = { id: number; title: string; fileType: string; description?: string; tags: string[] }
const references = ref<ReferenceItem[]>([])
const referenceVisible = ref(false)
const activeReference = ref<ReferenceItem | null>(null)
const viewingVersionNo = ref<number | null>(null)

const keywords = ref('')
const tone = ref('')
/** 可选文风：后端会把它拼进提示词，新增风格模型同样能写 */
const toneOptions = ['正式、简洁', '活泼、有现场感', '温情叙事', '新闻特写', '简明快讯', '严谨客观']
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
  viewingVersionNo.value = detail.currentVersion
  const refs = await activityApi.referenceMaterials(detail.activityId, 20)
  references.value = refs
  await loadVersions()
}

async function loadVersions() {
  if (!article.value) return
  versions.value = await articleApi.versions(article.value.id)
}

/** 点版本记录：左侧正文立刻换成该版本的内容 */
function showVersion(version: ArticleVersionVO) {
  content.value = version.content || ''
  viewingVersionNo.value = version.versionNo
  ElMessage.info(`正在查看第 ${version.versionNo} 版，可直接编辑后另存为新版本`)
}

async function removeVersion(version: ArticleVersionVO) {
  if (!article.value) return
  try {
    await ElMessageBox.confirm(
      `确认删除第 ${version.versionNo} 版（${version.changeNote || '无说明'}）？删除后不可恢复。`,
      '删除版本记录', { type: 'warning', confirmButtonText: '确认删除', confirmButtonClass: 'el-button--danger' })
  } catch {
    return
  }
  await articleApi.deleteVersion(article.value.id, version.versionNo)
  if (viewingVersionNo.value === version.versionNo) viewingVersionNo.value = null
  const detail = await articleApi.detail(article.value.id)
  article.value = detail
  content.value = detail.content || ''
  await loadVersions()
  ElMessage.success('版本记录已删除')
}

function openReference(item: ReferenceItem) {
  activeReference.value = item
  referenceVisible.value = true
}

async function saveDraft() {
  if (!article.value) return
  if (!title.value.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  const beforeVersion = article.value.currentVersion
  saving.value = true
  try {
    article.value = await articleApi.save(article.value.id, {
      title: title.value.trim(),
      content: content.value,
      changeNote: '保存草稿'
    })
    if (article.value.currentVersion === beforeVersion) {
      ElMessage.info('内容没有变化，未生成新版本')
    } else {
      viewingVersionNo.value = article.value.currentVersion
      ElMessage.success(`已保存为第 ${article.value.currentVersion} 版`)
    }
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
    const before = content.value
    const result = await aiApi.polish(content.value, '保持校园宣传稿风格')
    if (result.aiGenerated) {
      content.value = result.content
    }
    aiNotice.value = `${result.notice}（模型：${modelLabel(result.model)}）`
    if (article.value && content.value !== before) {
      // 润色结果直接落库成一个新版本，版本记录里能看到「AI 润色」
      article.value = await articleApi.save(article.value.id, {
        title: title.value.trim(),
        content: content.value,
        changeNote: result.aiGenerated ? 'AI 润色' : '本地格式整理'
      })
      viewingVersionNo.value = article.value.currentVersion
      await loadVersions()
      ElMessage.success(result.aiGenerated ? '已润色，并生成新版本记录' : '已做本地格式整理，并生成新版本记录')
    } else {
      ElMessage.success(result.aiGenerated ? '已润色' : '已做本地格式整理')
    }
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
  /* 正文是长时间阅读的“稿纸”，不跟随页面背景做通透处理 */
  background: #fff;
  backdrop-filter: none;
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
  padding: 9px 0;
  border-bottom: 1px dashed var(--line-2);
  font-size: 12.5px;
}

.ref-item:last-child {
  padding-bottom: 2px;
  border-bottom: none;
}

.version-list {
  margin: 0 -4px;
}

.version-item {
  cursor: pointer;
  padding: 9px 10px;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  transition: background 0.15s ease, border-color 0.15s ease;
}

.version-item + .version-item {
  margin-top: 4px;
}

.version-item:hover {
  background: var(--surface-sunken);
  border-color: var(--line-1);
}

.version-item.current {
  background: var(--brand-50);
  border-color: var(--brand-100);
}

.version-item .muted {
  font-size: 11.5px;
  line-height: 1.6;
}

.version-right {
  display: flex;
  align-items: center;
  gap: 4px;
}

.version-del {
  padding: 0 4px;
  height: 20px;
  min-height: 20px;
}

.ref-dialog-title {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 10px;
}

.ref-dialog-row {
  display: flex;
  gap: 10px;
  margin-bottom: 8px;
  font-size: 13px;
  line-height: 1.7;
}

.ref-dialog-row > .muted {
  flex: 0 0 36px;
}

.ref-title {
  font-size: 13px;
  font-weight: 600;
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
