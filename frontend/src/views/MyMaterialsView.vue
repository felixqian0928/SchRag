<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">我的提交</h2>
        <div class="page-subtitle">草稿确认标签后提交审批；被驳回的素材可修改后重新提交</div>
      </div>
      <el-button @click="load">刷新</el-button>
    </div>

    <div v-reveal class="card-block">
      <el-table v-loading="loading" :data="materials" empty-text="你还没有提交过素材">
        <el-table-column prop="title" label="素材" min-width="180">
          <template #default="{ row }">
            <span v-if="row.status === 'DELETED'" class="deleted-title" :title="'已被删除：' + row.title">{{ row.title }}</span>
            <el-link v-else type="primary" @click="openPreview(row)">{{ row.title }}</el-link>
          </template>
        </el-table-column>
        <el-table-column prop="activityTitle" label="活动" min-width="150" />
        <el-table-column prop="nodeName" label="节点" width="130" />
        <el-table-column label="类型" width="80">
          <template #default="{ row }">{{ fileTypeText[row.fileType] }}</template>
        </el-table-column>
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-tag size="small" :type="materialStatusType[row.status] as any">{{ materialStatusText[row.status] }}</el-tag>
            <el-tag v-if="row.selfReviewed" size="small" type="info" style="margin-left: 4px">自审</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="currentVersion" label="版本" width="70" />
        <el-table-column label="驳回理由" min-width="160">
          <template #default="{ row }">
            <span v-if="row.lastReviewReason" style="color: #f56c6c">{{ row.lastReviewReason }}</span>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="170" />
        <el-table-column label="操作" width="300" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'DRAFT'" type="success" size="small" @click="submitDraft(row)">
              提交审批
            </el-button>
            <el-button v-if="row.status === 'REJECTED'" type="primary" size="small" @click="openResubmit(row)">
              修改重提
            </el-button>
            <el-button text size="small" @click="openHistory(row)">版本与审批</el-button>
            <el-button text size="small" @click="openTags(row)">标签</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog append-to-body v-model="resubmitVisible" title="修改后重新提交" width="600px">
      <div v-if="current" class="ai-note" style="background: #fef0f0; border-color: #fbc4c4; color: #b25252">
        <el-icon><WarningFilled /></el-icon>
        <div>驳回理由：{{ current.lastReviewReason || '（无）' }}</div>
      </div>
      <el-form label-width="100px">
        <el-form-item label="素材说明">
          <el-input v-model="resubmitForm.description" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item label="替换文件">
          <el-upload :auto-upload="false" :limit="1" :file-list="resubmitFiles" :on-change="onResubmitFile"
            :on-remove="() => { resubmitFile = null; resubmitFiles = [] }">
            <el-button>选择新文件（可选）</el-button>
            <template #tip>
              <div class="muted">不改文件时必须填写修改说明，系统会作为新版本记录</div>
            </template>
          </el-upload>
        </el-form-item>
        <el-form-item label="修改说明">
          <el-input v-model="resubmitForm.changeNote" type="textarea" :rows="2"
            placeholder="例如：已按要求补充颁奖环节照片，并调整了说明顺序" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resubmitVisible = false">取消</el-button>
        <el-button type="primary" :loading="resubmitting" @click="doResubmit">重新提交</el-button>
      </template>
    </el-dialog>

    <el-dialog append-to-body v-model="historyVisible" title="版本链与审批记录" width="720px">
      <div v-if="current">
        <div class="flex-between" style="margin-bottom: 8px"><div class="section-title">版本链</div><span class="muted">{{ current.title }}</span></div>
        <el-table :data="versions" size="small">
          <el-table-column prop="versionNo" label="版本" width="80" />
          <el-table-column prop="fileName" label="文件" min-width="160" />
          <el-table-column prop="changeNote" label="修改说明" min-width="160" />
          <el-table-column prop="submitterName" label="提交人" width="110" />
          <el-table-column prop="submittedAt" label="提交时间" width="170" />
          <el-table-column label="文件" width="90">
            <template #default="{ row }">
              <el-link :href="versionFileUrl(current!.id, row.versionNo)" target="_blank">下载</el-link>
            </template>
          </el-table-column>
        </el-table>

        <div class="section-head" style="margin: 18px 0 10px"><div class="section-title">审批记录</div></div>
        <el-table :data="reviews" size="small" empty-text="暂无审批记录">
          <el-table-column prop="versionNo" label="版本" width="70" />
          <el-table-column prop="submitterName" label="提交人" width="110" />
          <el-table-column prop="submittedAt" label="提交时间" width="170" />
          <el-table-column prop="reviewerName" label="审批人" width="110" />
          <el-table-column label="结果" width="110">
            <template #default="{ row }">
              <el-tag size="small" :type="row.result === 'APPROVED' ? 'success' : 'danger'">
                {{ row.result === 'APPROVED' ? '通过' : '驳回' }}
              </el-tag>
              <el-tag v-if="row.selfReview" size="small" type="info" style="margin-left: 4px">自审</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="reason" label="理由" min-width="180" />
          <el-table-column prop="reviewedAt" label="审批时间" width="170" />
        </el-table>
      </div>
    </el-dialog>

    <el-dialog append-to-body v-model="tagsVisible" title="素材标签" width="520px">
      <div class="ai-note">
        <el-icon><MagicStick /></el-icon>
        <div>标签由 AI 识别建议 + 人工确认组成，审批通过后进入向量库，供语义检索与宣传稿生成使用</div>
      </div>
      <div class="tag-list" style="margin-bottom: 14px">
        <el-tag v-for="tag in current?.tags || []" :key="tag.name" closable
          :type="tag.source === 'AI' ? 'success' : 'info'" @close="removeTag(tag.name)">
          {{ tag.name }}<span v-if="tag.source === 'AI'" class="muted"> ·AI</span>
        </el-tag>
        <span v-if="(current?.tags || []).length === 0" class="muted">暂无标签</span>
      </div>
      <div class="flex-gap">
        <el-input v-model="newTag" placeholder="补充标签" style="width: 200px" @keyup.enter="addTag" />
        <el-button @click="addTag">添加</el-button>
        <el-button type="success" :loading="recognizing" @click="runAi">AI 识别并建议标签</el-button>
      </div>
      <div v-if="recognition" class="muted" style="margin-top: 12px">识别结果：{{ recognition }}</div>
    </el-dialog>

    <FilePreview v-model="previewVisible" :material="current" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { UploadFile, UploadFiles } from 'element-plus'
import { aiApi, materialApi } from '../api'
import { versionFileUrl } from '../api/http'
import type { MaterialVO, ReviewVO, VersionVO } from '../api/types'
import { fileTypeText, materialStatusText, materialStatusType } from '../utils/labels'
import FilePreview from '../components/FilePreview.vue'

const materials = ref<MaterialVO[]>([])
const loading = ref(false)
const current = ref<MaterialVO | null>(null)

const previewVisible = ref(false)
const resubmitVisible = ref(false)
const resubmitting = ref(false)
const resubmitFile = ref<File | null>(null)
const resubmitFiles = ref<UploadFiles>([])
const resubmitForm = reactive({ description: '', changeNote: '' })

const historyVisible = ref(false)
const versions = ref<VersionVO[]>([])
const reviews = ref<ReviewVO[]>([])

const tagsVisible = ref(false)
const newTag = ref('')
const recognizing = ref(false)
const recognition = ref('')

async function load() {
  loading.value = true
  try {
    materials.value = await materialApi.mine()
  } finally {
    loading.value = false
  }
}

function openPreview(row: MaterialVO) {
  current.value = row
  previewVisible.value = true
}

async function submitDraft(row: MaterialVO) {
  try {
    await ElMessageBox.confirm(
      `确认提交素材《${row.title}》进入审批？提交后进入待审批队列，不能直接修改。`,
      '提交审批', { type: 'warning' })
  } catch {
    return
  }
  await materialApi.submitForReview(row.id)
  ElMessage.success('已提交审批，等待老师处理')
  await load()
}

function openResubmit(row: MaterialVO) {
  current.value = row
  resubmitForm.description = row.description || ''
  resubmitForm.changeNote = ''
  resubmitFile.value = null
  resubmitFiles.value = []
  resubmitVisible.value = true
}

function onResubmitFile(file: UploadFile, files: UploadFiles) {
  resubmitFile.value = (file.raw as File) || null
  resubmitFiles.value = files.slice(-1)
}

async function doResubmit() {
  if (!current.value) return
  if (!resubmitFile.value && !resubmitForm.changeNote.trim() && resubmitForm.description === current.value.description) {
    ElMessage.warning('请修改素材内容/说明，或填写修改说明后再提交')
    return
  }
  const data = new FormData()
  data.append('description', resubmitForm.description || '')
  data.append('changeNote', resubmitForm.changeNote || '')
  if (resubmitFile.value) {
    data.append('file', resubmitFile.value)
  }
  resubmitting.value = true
  try {
    await materialApi.resubmit(current.value.id, data)
    ElMessage.success('已重新提交，等待审批')
    resubmitVisible.value = false
    await load()
  } finally {
    resubmitting.value = false
  }
}

async function openHistory(row: MaterialVO) {
  current.value = row
  const [versionList, reviewList] = await Promise.all([
    materialApi.versions(row.id),
    materialApi.reviews(row.id)
  ])
  versions.value = versionList
  reviews.value = reviewList
  historyVisible.value = true
}

function openTags(row: MaterialVO) {
  current.value = row
  recognition.value = ''
  newTag.value = ''
  tagsVisible.value = true
}

async function addTag() {
  if (!current.value || !newTag.value.trim()) return
  await materialApi.addTag(current.value.id, newTag.value.trim())
  newTag.value = ''
  await refreshCurrent()
}

async function removeTag(tagName: string) {
  if (!current.value) return
  await materialApi.removeTag(current.value.id, tagName)
  await refreshCurrent()
}

async function refreshCurrent() {
  if (!current.value) return
  current.value = await materialApi.detail(current.value.id)
  const index = materials.value.findIndex((item) => item.id === current.value?.id)
  if (index >= 0) materials.value[index] = current.value
}

async function runAi() {
  if (!current.value) return
  recognizing.value = true
  try {
    const result = await aiApi.suggestTags(current.value.id)
    recognition.value = result.recognition || ''
    ElMessage.success('已生成标签建议')
    await refreshCurrent()
  } finally {
    recognizing.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.deleted-title {
  color: #a8abb2;
  text-decoration: line-through;
  cursor: not-allowed;
  user-select: none;
}
</style>
