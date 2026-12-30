<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">活动管理</h2>
        <div class="page-subtitle">活动建项 → 工作节点派工 → 素材审批入库 → 归档检索</div>
      </div>
      <el-button v-if="store.canManage" type="primary" @click="openCreate">新建活动</el-button>
    </div>

    <div v-reveal class="card-block">
      <div class="filter-bar">
        <el-input v-model="keyword" placeholder="按活动名称搜索" clearable style="width: 240px" @keyup.enter="load" />
        <el-select v-model="status" style="width: 150px" @change="load">
          <el-option label="全部状态" value="" />
          <el-option label="进行中" value="ONGOING" />
          <el-option label="已归档" value="ARCHIVED" />
        </el-select>
        <el-button @click="load">查询</el-button>
      </div>

      <el-table v-loading="loading" :data="activities" empty-text="暂无活动">
        <el-table-column prop="title" label="活动名称" min-width="180">
          <template #default="{ row }">
            <el-link type="primary" @click="router.push(`/activities/${row.id}`)">{{ row.title }}</el-link>
          </template>
        </el-table-column>
        <el-table-column prop="startTime" label="活动时间" width="170" />
        <el-table-column prop="location" label="地点" width="150" />
        <el-table-column prop="creatorName" label="创建人" width="160" />
        <el-table-column label="节点/素材/稿件" width="150">
          <template #default="{ row }">{{ row.nodeCount }} / {{ row.materialCount }} / {{ row.articleCount }}</template>
        </el-table-column>
        <el-table-column label="待审批" width="100">
          <template #default="{ row }">
            <el-tag v-if="row.pendingCount > 0" type="warning" size="small">{{ row.pendingCount }}</el-tag>
            <span v-else class="muted">0</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ARCHIVED' ? 'info' : 'success'">
              {{ row.status === 'ARCHIVED' ? '已归档' : '进行中' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="router.push(`/activities/${row.id}`)">详情</el-button>
            <el-button v-if="store.canManage && row.status !== 'ARCHIVED'" text type="warning" size="small"
              @click="archive(row)">归档</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog append-to-body v-model="dialogVisible" title="新建活动" width="560px">
      <el-form :model="form" label-width="90px">
        <el-form-item label="活动名称" required>
          <el-input v-model="form.title" placeholder="例如：十佳歌手大赛" />
        </el-form-item>
        <el-form-item label="活动时间">
          <el-date-picker
            v-model="form.startTime"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="选择活动时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="活动地点">
          <el-input v-model="form.location" placeholder="例如：大学生活动中心" />
        </el-form-item>
        <el-form-item label="活动简介">
          <el-input v-model="form.description" type="textarea" :rows="4" placeholder="活动背景、环节、宣传要求" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { activityApi } from '../api'
import type { ActivityVO } from '../api/types'
import { useUserStore } from '../store/user'

const router = useRouter()
const store = useUserStore()

const activities = ref<ActivityVO[]>([])
const keyword = ref('')
const status = ref('')
const loading = ref(false)
const dialogVisible = ref(false)
const saving = ref(false)

const form = reactive({
  title: '',
  startTime: '',
  location: '',
  description: ''
})

async function load() {
  loading.value = true
  try {
    activities.value = await activityApi.list({ status: status.value || undefined, keyword: keyword.value || undefined })
  } finally {
    loading.value = false
  }
}

function openCreate() {
  form.title = ''
  form.startTime = ''
  form.location = ''
  form.description = ''
  dialogVisible.value = true
}

async function submit() {
  if (!form.title.trim()) {
    ElMessage.warning('请填写活动名称')
    return
  }
  saving.value = true
  try {
    await activityApi.create({
      title: form.title.trim(),
      startTime: form.startTime || undefined,
      location: form.location || undefined,
      description: form.description || undefined
    })
    ElMessage.success('活动创建成功，接下来可以创建工作节点并指派学生')
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function archive(row: ActivityVO) {
  try {
    await ElMessageBox.confirm(
      `归档后《${row.title}》不能再新增节点、提交或审批，素材库仍可检索。确定归档？`,
      '归档活动',
      { type: 'warning' }
    )
    await activityApi.archive(row.id)
    ElMessage.success('已归档')
    await load()
  } catch {
    // 用户取消或后端返回待审批提示
  }
}

onMounted(load)
</script>
