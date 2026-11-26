<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">我的工作节点</h2>
        <div class="page-subtitle">在指派给自己的节点下提交素材，提交后进入审批，不直接进正式素材库</div>
      </div>
      <el-button @click="load">刷新</el-button>
    </div>

    <div class="card-block">
      <el-table v-loading="loading" :data="nodes" empty-text="暂无指派给你的节点">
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

    <el-dialog v-model="dialogVisible" title="提交素材" width="640px" :close-on-click-modal="false">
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
            :auto-upload="false"
            :limit="1"
            :file-list="fileList"
            :on-change="onFileChange"
            :on-remove="onFileRemove"
            :on-exceed="onExceed"
            style="width: 100%"
          >
            <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
            <div class="el-upload__text">拖拽文件到此处，或<em>点击选择</em></div>
            <template #tip>
              <div class="muted">支持图片（jpg/png/…）、视频（mp4/mov/…）、文档（pdf/docx/txt/…），单文件不超过 100MB</div>
            </template>
          </el-upload>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">上传素材</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="aiVisible" title="AI 识别与标签建议" width="620px">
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
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { UploadFile, UploadFiles } from 'element-plus'
import { aiApi, materialApi, nodeApi } from '../api'
import type { AiTagSuggestion, NodeVO } from '../api/types'
import { modelLabel, nodeStatusText, nodeStatusType, nodeTypeText } from '../utils/labels'

const router = useRouter()

const nodes = ref<NodeVO[]>([])
const loading = ref(false)
const dialogVisible = ref(false)
const submitting = ref(false)
const submittingReview = ref(false)
const currentNode = ref<NodeVO | null>(null)
const selectedFile = ref<File | null>(null)
const fileList = ref<UploadFiles>([])

const form = reactive({ title: '', description: '' })

const aiVisible = ref(false)
const suggestion = ref<AiTagSuggestion | null>(null)
const currentMaterialId = ref<number | null>(null)
const newTag = ref('')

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
  selectedFile.value = null
  fileList.value = []
  dialogVisible.value = true
}

function onFileChange(file: UploadFile, files: UploadFiles) {
  selectedFile.value = (file.raw as File) || null
  fileList.value = files.slice(-1)
}

function onFileRemove() {
  selectedFile.value = null
  fileList.value = []
}

function onExceed() {
  ElMessage.warning('一次只能提交一个文件，请先移除已选文件')
}

async function submit() {
  if (!currentNode.value) return
  if (!form.title.trim()) {
    ElMessage.warning('请填写素材标题')
    return
  }
  if (!selectedFile.value) {
    ElMessage.warning('请选择要上传的文件')
    return
  }
  const data = new FormData()
  data.append('workNodeId', String(currentNode.value.id))
  data.append('title', form.title.trim())
  data.append('description', form.description || '')
  data.append('file', selectedFile.value)

  submitting.value = true
  try {
    const material = await materialApi.submit(data)
    dialogVisible.value = false
    currentMaterialId.value = material.id
    suggestion.value = null
    try {
      await runAi(material.id)
    } catch {
      ElMessage.warning('AI 识别暂不可用，可先提交审批，稍后在「我的提交」补标签')
      aiVisible.value = true
    }
    ElMessage.success('已上传为草稿，确认标签后提交审批')
    await load()
  } finally {
    submitting.value = false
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
