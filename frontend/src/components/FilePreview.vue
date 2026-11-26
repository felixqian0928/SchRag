<template>
  <el-dialog
    :model-value="modelValue"
    :title="material?.title || '素材预览'"
    width="760px"
    destroy-on-close
    @update:model-value="(value: boolean) => emit('update:modelValue', value)"
  >
    <div v-if="material">
      <div class="flex-gap" style="margin-bottom: 12px">
        <el-tag size="small">{{ fileTypeText[material.fileType] }}</el-tag>
        <span class="muted">{{ material.activityTitle }} / {{ material.nodeName }}</span>
        <span class="muted">第 {{ material.currentVersion }} 版</span>
      </div>

      <img v-if="material.fileType === 'IMAGE'" :src="fileUrl(material.id)" class="preview-media" alt="素材预览" />
      <video v-else-if="material.fileType === 'VIDEO'" :src="fileUrl(material.id)" controls class="preview-media" />
      <el-alert v-else type="info" :closable="false" show-icon
        title="文档类素材不支持在线预览，请下载后查看（AI 已对文档内容做文本抽取用于打标与检索）" />

      <el-descriptions :column="2" border size="small" style="margin-top: 14px">
        <el-descriptions-item label="上传人">{{ material.uploaderName }}</el-descriptions-item>
        <el-descriptions-item label="文件名">{{ material.fileName }}</el-descriptions-item>
        <el-descriptions-item label="大小">{{ formatSize(material.fileSize) }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ materialStatusText[material.status] }}</el-descriptions-item>
        <el-descriptions-item label="标签" :span="2">
          <div class="tag-list">
            <el-tag v-for="tag in material.tags" :key="tag.name" size="small"
              :type="tag.source === 'AI' ? 'success' : 'info'">
              {{ tag.name }}<span v-if="tag.source === 'AI'" class="muted"> ·AI</span>
            </el-tag>
            <span v-if="material.tags.length === 0" class="muted">暂无标签</span>
          </div>
        </el-descriptions-item>
        <el-descriptions-item label="素材说明" :span="2">
          {{ material.description || '（无）' }}
        </el-descriptions-item>
        <el-descriptions-item v-if="material.lastReviewReason" label="驳回理由" :span="2">
          <span style="color: #f56c6c">{{ material.lastReviewReason }}</span>
        </el-descriptions-item>
      </el-descriptions>
    </div>

    <template #footer>
      <el-button v-if="material" tag="a" :href="downloadUrl(material.id)" target="_blank">下载原文件</el-button>
      <el-button type="primary" @click="emit('update:modelValue', false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { downloadUrl, fileUrl } from '../api/http'
import type { MaterialVO } from '../api/types'
import { fileTypeText, formatSize, materialStatusText } from '../utils/labels'

defineProps<{ modelValue: boolean; material: MaterialVO | null }>()
const emit = defineEmits<{ (e: 'update:modelValue', value: boolean): void }>()
</script>

<style scoped>
.preview-media {
  width: 100%;
  max-height: 460px;
  object-fit: contain;
  background: #f5f7fa;
  border-radius: 6px;
}
</style>
