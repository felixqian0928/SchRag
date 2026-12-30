<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">{{ store.isOwner ? '全部工作节点' : '我的工作节点' }}</h2>
        <div class="page-subtitle">
          {{ store.isOwner
            ? '超级管理员可以给任何活动的任何节点代传素材；提交后进入审批，由你自审并留痕'
            : '在指派给自己的节点下提交素材，提交后进入审批，不直接进正式素材库' }}
        </div>
      </div>
      <el-button @click="load">刷新</el-button>
    </div>

    <div v-reveal class="card-block">
      <el-table v-loading="loading" :data="nodes" :empty-text="store.isOwner ? '暂无工作节点' : '暂无指派给你的节点'">
        <el-table-column prop="activityTitle" label="所属活动" min-width="180" />
        <el-table-column prop="name" label="节点" min-width="150" />
        <el-table-column label="类型" width="120">
          <template #default="{ row }">{{ nodeTypeText[row.type] || row.type }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="nodeStatusType[row.status] as any">{{ nodeStatusText[row.status] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="交付要求" min-width="160" show-overflow-tooltip />
        <el-table-column prop="materialCount" label="已提素材" width="100" />
        <el-table-column label="操作" width="220">
          <template #default="{ row }">
            <el-button type="primary" size="small" @click="openSubmit(row)">提交素材</el-button>
            <el-button text size="small" @click="router.push('/my-materials')">查看提交</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog append-to-body v-model="dialogVisible" title="提交素材" width="640px" :close-on-click-modal="false">
      <el-form :model="form" label-width="90px">
        <el-form-item label="所属节点">
          <el-input :model-value="currentNode?.activityTitle + ' / ' + currentNode?.name" disabled />
        </el-form-item>
        <el-form-item label="素材标题" required>
          <el-input v-model="form.title" placeholder="例如：十佳歌手大赛舞台实拍" />
        </el-form-item>
        <el-form-item label="素材说明">
          <el-input v-model="form.description" type="textarea" :rows="3"
            placeholder="拍摄/制作说明，AI 会结合说明与文件内容给出标签建议" />
        </el-form-item>
        <el-form-item label="文件" required>
          <el-upload
            drag
            multiple
            :auto-upload="false"
            :file-list="fileList"
            :on-change="onFileChange"
            :on-remove="onFileRemove"
            style="width: 100%"
          >
            <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
            <div class="el-upload__text">拖拽文件到此处，或<em>点击选择</em>（可多选）</div>
            <template #tip>
              <div class="muted">
                支持图片（jpg/png/…）、视频（mp4/mov/…）、文档（pdf/docx/txt/…），单文件不超过 500MB，
                一次最多 20 个文件，单次总大小不超过 2GB；多文件会用「标题 · 序号」自动编号
              </div>
            </template>
          </el-upload>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">上传素材</el-button>
      </template>
    </el-dialog>

    <el-dialog append-to-body v-model="aiVisible" title="AI 识别与标签建议" width="620px">
      <div class="ai-note">
        <el-icon><MagicStick /></el-icon>
        <div>
          {{ suggestion?.notice || 'AI 结果仅供参考，需人工确认' }}
          <div class="muted" style="margin-top: 4px">模型：{{ modelLabel(suggestion?.model) }}</div>
        </div>
      </div>
      <div style="margin-bottom: 10px">
        <b>识别结果：</b>
        <span>{{ suggestion?.recognition || '（无）' }}</span>
      </div>
      <div style="margin-bottom: 8px"><b>建议标签</b><span class="muted">（可删除，也可手动补充）</span></div>
      <div class="tag-list" style="margin-bottom: 14px">
        <el-tag v-for="tag in suggestion?.tags || []" :key="tag.name" closable
          :type="tag.source === 'AI' ? 'success' : 'info'" @close="removeTag(tag.name)">
          {{ tag.name }}<span v-if="tag.source === 'AI'" class="muted"> ·AI</span>
        </el-tag>
        <span v-if="(suggestion?.tags || []).length === 0" class="muted">暂无标签</span>
      </div>
      <div class="flex-gap">
        <el-input v-model="newTag" placeholder="补充标签，回车添加" style="width: 220px"
          @keyup.enter="addTag" />
        <el-button @click="addTag">添加</el-button>
        <el-button text @click="rerunAi">重新识别</el-button>
      </div>
      <div class="muted" style="margin-top: 12px">
        确认标签后点击「确认并提交审批」，标签会随本次提交一起进入审批；现在只保存为草稿，不进入审批队列。
      </div>
      <template #footer>
        <el-button text @click="aiVisible = false">稍后提交</el-button>
        <el-button text @click="router.push('/my-materials')">查看我的提交</el-button>
        <el-button type="primary" :loading="submittingReview" @click="confirmSubmitReview">
          确认并提交审批
        </el-button>
      </template>
    </el-dialog>

    <el-dialog append-to-body v-model="batchVisible" title="本次上传的素材" width="700px">
      <div v-loading="batchLoading">
        <div class="muted" style="margin-bottom: 10px">
          多文件已分别保存为草稿，AI 已逐个给出标签建议；确认无误可以一次性提交审批，也可以稍后在「我的提交」里逐个处理。
        </div>
        <div v-for="item in batchItems" :key="item.material.id" class="candidate-row">
          <div class="candidate-main">
            <div>
              <b>{{ item.material.title }}</b>
              <span class="muted" style="margin-left: 8px; font-size: 12px">
                {{ item.material.fileName }} · {{ fileTypeText[item.material.fileType] }}
              </span>
            </div>
            <div class="tag-list" style="margin-top: 4px">
              <el-tag v-for="tag in item.tags" :key="tag.name" size="small"
                :type="tag.source === 'AI' ? 'success' : 'info'">
                {{ tag.name }}<span v-if="tag.source === 'AI'" class="muted"> ·AI</span>
              </el-tag>
              <span v-if="!item.tags.length" class="muted">{{ item.notice || '暂无标签' }}</span>
            </div>
          </div>
          <el-tag size="small" :type="item.submitted ? 'success' : 'info'">
            {{ item.submitted ? '已提交审批' : '草稿' }}
          </el-tag>
          <el-button v-if="!item.submitted" size="small" @click="submitOne(item)">提交审批</el-button>
        </div>
      </div>
      <template #footer>
        <el-button text @click="batchVisible = false">稍后处理</el-button>
        <el-button text @click="router.push('/my-materials')">查看我的提交</el-button>
        <el-button type="primary" :loading="batchSubmitting" @click="submitAll">全部提交审批</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { UploadFile, UploadFiles } from 'element-plus'
import { aiApi, materialApi, nodeApi } from '../api'
import type { AiTagSuggestion, MaterialVO, NodeVO } from '../api/types'
import { useUserStore } from '../store/user'
import { fileTypeText, modelLabel, nodeStatusText, nodeStatusType, nodeTypeText } from '../utils/labels'

const router = useRouter()
const store = useUserStore()

const nodes = ref<NodeVO[]>([])
const loading = ref(false)
const dialogVisible = ref(false)
const submitting = ref(false)
const submittingReview = ref(false)
const currentNode = ref<NodeVO | null>(null)
const selectedFiles = ref<File[]>([])
const fileList = ref<UploadFiles>([])

const form = reactive({ title: '', description: '' })

const aiVisible = ref(false)
const suggestion = ref<AiTagSuggestion | null>(null)
const currentMaterialId = ref<number | null>(null)
const newTag = ref('')

const MAX_BATCH_FILES = 20
const MAX_FILE_SIZE = 500 * 1024 * 1024
const MAX_TOTAL_SIZE = 2 * 1024 * 1024 * 1024

interface BatchItem {
  material: MaterialVO
  tags: Array<{ name: string; source: string }>
  notice: string
  submitted: boolean
}

const batchVisible = ref(false)
const batchLoading = ref(false)
const batchSubmitting = ref(false)
const batchItems = ref<BatchItem[]>([])

async function load() {
  loading.value = true
  try {
    nodes.value = await nodeApi.mine()
  } finally {
    loading.value = false
  }
}

function openSubmit(node: NodeVO) {
  currentNode.value = node
  form.title = ''
  form.description = ''
  selectedFiles.value = []
  fileList.value = []
  dialogVisible.value = true
}

function onFileChange(_file: UploadFile, files: UploadFiles) {
  fileList.value = files
  selectedFiles.value = files.map((item) => item.raw as File).filter(Boolean)
  if (selectedFiles.value.length > MAX_BATCH_FILES) {
    ElMessage.warning(`一次最多上传 ${MAX_BATCH_FILES} 个文件`)
  }
}

function onFileRemove(_file: UploadFile, files: UploadFiles) {
  fileList.value = files
  selectedFiles.value = files.map((item) => item.raw as File).filter(Boolean)
}

async function submit() {
  if (!currentNode.value) return
  if (!form.title.trim()) {
    ElMessage.warning('请填写素材标题')
    return
  }
  const files = selectedFiles.value.slice(0, MAX_BATCH_FILES)
  if (files.length === 0) {
    ElMessage.warning('请选择要上传的文件')
    return
  }
  if (files.some((file) => file.size === 0)) {
    ElMessage.warning('文件内容为空（或选择的是文件夹），请重新选择')
    return
  }
  const tooLarge = files.find((file) => file.size > MAX_FILE_SIZE)
  if (tooLarge) {
    ElMessage.warning(`文件《${tooLarge.name}》超过 500MB，请压缩或拆分后再上传`)
    return
  }
  const totalSize = files.reduce((sum, file) => sum + file.size, 0)
  if (totalSize > MAX_TOTAL_SIZE) {
    ElMessage.warning('本次选择的文件总大小超过 2GB，请减少文件数量后再上传')
    return
  }
  const data = new FormData()
  data.append('workNodeId', String(currentNode.value.id))
  data.append('title', form.title.trim())
  data.append('description', form.description || '')
  files.forEach((file) => data.append('files', file))

  submitting.value = true
  try {
    const uploaded = await materialApi.submit(data)
    dialogVisible.value = false
    await load()
    if (uploaded.length === 1) {
      currentMaterialId.value = uploaded[0].id
      suggestion.value = null
      try {
        await runAi(uploaded[0].id)
      } catch {
        ElMessage.warning('AI 识别暂不可用，可先提交审批，稍后在「我的提交」补标签')
        aiVisible.value = true
      }
      ElMessage.success('已上传为草稿，确认标签后提交审批')
      return
    }
    ElMessage.success(`已上传 ${uploaded.length} 份草稿，正在逐个生成标签建议`)
    await openBatch(uploaded)
  } finally {
    submitting.value = false
  }
}

async function openBatch(uploaded: MaterialVO[]) {
  batchItems.value = uploaded.map((material) => ({ material, tags: [], notice: '', submitted: false }))
  batchVisible.value = true
  batchLoading.value = true
  try {
    for (const item of batchItems.value) {
      try {
        const result = await aiApi.suggestTags(item.material.id)
        item.tags = result.tags || []
        item.notice = result.notice
      } catch {
        item.notice = 'AI 识别暂不可用，可稍后在「我的提交」补标签'
      }
    }
  } finally {
    batchLoading.value = false
  }
}

async function submitOne(item: BatchItem) {
  await materialApi.submitForReview(item.material.id)
  item.submitted = true
}

async function submitAll() {
  batchSubmitting.value = true
  try {
    for (const item of batchItems.value) {
      if (!item.submitted) {
        await materialApi.submitForReview(item.material.id)
        item.submitted = true
      }
    }
    ElMessage.success('已全部提交审批，等待老师处理')
    batchVisible.value = false
    await load()
  } finally {
    batchSubmitting.value = false
  }
}

async function confirmSubmitReview() {
  if (!currentMaterialId.value) return
  submittingReview.value = true
  try {
    await materialApi.submitForReview(currentMaterialId.value)
    ElMessage.success('已提交审批，等待老师处理')
    aiVisible.value = false
    currentMaterialId.value = null
    await load()
  } finally {
    submittingReview.value = false
  }
}

async function runAi(materialId: number) {
  suggestion.value = await aiApi.suggestTags(materialId)
  aiVisible.value = true
}

async function rerunAi() {
  if (currentMaterialId.value) {
    suggestion.value = await aiApi.suggestTags(currentMaterialId.value)
    ElMessage.success('已重新识别')
  }
}

async function addTag() {
  if (!currentMaterialId.value || !newTag.value.trim()) return
  await materialApi.addTag(currentMaterialId.value, newTag.value.trim())
  newTag.value = ''
  await rerunAiListOnly()
}

async function removeTag(tagName: string) {
  if (!currentMaterialId.value) return
  await materialApi.removeTag(currentMaterialId.value, tagName)
  await rerunAiListOnly()
}

async function rerunAiListOnly() {
  if (!currentMaterialId.value) return
  const detail = await materialApi.detail(currentMaterialId.value)
  if (suggestion.value) {
    suggestion.value = { ...suggestion.value, tags: detail.tags }
  }
}

onMounted(load)
</script>
