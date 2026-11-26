<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">用户与角色</h2>
        <div class="page-subtitle">
          只有拥有者可以授予/撤销管理员；角色变更只影响之后的操作，历史审批记录保持原样
        </div>
      </div>
      <el-button @click="load">刷新</el-button>
    </div>

    <div class="card-block">
      <div class="filter-bar">
        <el-input v-model="keyword" placeholder="账号/姓名搜索" clearable style="width: 220px" @keyup.enter="load" />
        <el-select v-model="role" clearable placeholder="角色" style="width: 150px" @change="load">
          <el-option label="拥有者" value="OWNER" />
          <el-option label="管理员" value="ADMIN" />
          <el-option label="普通学生" value="STUDENT" />
        </el-select>
        <el-button @click="load">查询</el-button>
      </div>

      <el-table v-loading="loading" :data="users">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="realName" label="姓名" min-width="150" />
        <el-table-column prop="username" label="账号" min-width="140" />
        <el-table-column label="角色" width="130">
          <template #default="{ row }">
            <el-tag size="small" :type="roleType[row.role] as any">{{ roleText[row.role] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="注册时间" width="180" />
        <el-table-column label="操作" width="200">
          <template #default="{ row }">
            <template v-if="row.role !== 'OWNER'">
              <el-button v-if="row.role === 'STUDENT'" text type="primary" size="small"
                @click="changeRole(row, 'ADMIN')">设为管理员</el-button>
              <el-button v-else text type="warning" size="small" @click="changeRole(row, 'STUDENT')">
                撤销管理员
              </el-button>
            </template>
            <span v-else class="muted">拥有者不可变更</span>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { userApi } from '../api'
import type { UserVO } from '../api/types'
import { roleText, roleType } from '../utils/labels'
import { useUserStore } from '../store/user'

const store = useUserStore()

const users = ref<UserVO[]>([])
const keyword = ref('')
const role = ref('')
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    users.value = await userApi.list({ keyword: keyword.value || undefined, role: role.value || undefined })
  } finally {
    loading.value = false
  }
}

async function changeRole(row: UserVO, target: 'ADMIN' | 'STUDENT') {
  const action = target === 'ADMIN' ? '授予管理员' : '撤销管理员'
  try {
    await ElMessageBox.confirm(`确认对「${row.realName}」${action}？`, action, { type: 'warning' })
    await userApi.changeRole(row.id, target)
    ElMessage.success('角色已更新，对方会收到通知')
    await load()
  } catch {
    // 取消
  }
}

onMounted(() => {
  if (!store.isOwner) {
    ElMessage.warning('仅拥有者可以访问本页')
  }
  load()
})
</script>
