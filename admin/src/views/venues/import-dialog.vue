<template>
  <el-dialog
    v-model="visible"
    title="导入球馆"
    width="960px"
    :close-on-click-modal="false"
    :close-on-press-escape="!importing"
    :show-close="!importing"
    @closed="reset"
  >
    <el-upload
      v-if="rows.length === 0"
      drag
      accept=".xlsx"
      :auto-upload="false"
      :show-file-list="false"
      :on-change="handleFileChange"
    >
      <el-icon class="upload-icon"><UploadFilled /></el-icon>
      <div>拖入 .xlsx 文件，或点击选择</div>
    </el-upload>

    <template v-else>
      <div class="summary">
        <span v-if="importedCount > 0" class="summary-success">已录入 {{ importedCount }} 家</span>
        <span v-if="importableRows.length > 0">可导入 {{ importableRows.length }} 家</span>
        <span v-if="errorCount > 0" class="summary-danger">{{ errorCount }} 家{{ importedCount > 0 ? '未录入' : '有问题，不会导入' }}</span>
        <span v-if="unlocatedCount > 0" class="summary-warning">{{ unlocatedCount }} 家没有坐标，用户端不显示</span>
      </div>
      <el-table :data="sortedRows" border max-height="420">
        <el-table-column prop="rowNumber" label="行号" width="70" align="center" />
        <el-table-column prop="form.name" label="球馆名称" min-width="130" show-overflow-tooltip />
        <el-table-column prop="form.city" label="城市" width="90" show-overflow-tooltip />
        <el-table-column prop="form.district" label="区域" width="90" show-overflow-tooltip />
        <el-table-column prop="form.address" label="详细地址" min-width="150" show-overflow-tooltip />
        <el-table-column label="纬度, 经度" width="170">
          <template #default="{ row }">{{ row.form.latitude ? `${row.form.latitude}, ${row.form.longitude}` : '-' }}</template>
        </el-table-column>
        <el-table-column label="问题" min-width="200">
          <template #default="{ row }"><span class="summary-danger">{{ row.error }}</span></template>
        </el-table-column>
      </el-table>
    </template>

    <template #footer>
      <div class="footer">
        <el-link v-if="rows.length === 0" type="primary" :href="templateUrl" download="球馆导入模板.xlsx">下载模板</el-link>
        <el-button v-else link type="primary" :disabled="importing" @click="reset">重新选择文件</el-button>

        <div class="footer-actions">
          <el-radio-group v-if="importableRows.length > 0" v-model="status" :disabled="importing" aria-label="上架状态">
            <el-radio :value="1">已发布</el-radio>
            <el-radio :value="0">隐藏</el-radio>
          </el-radio-group>
          <el-button :disabled="importing" @click="visible = false">{{ importedCount > 0 ? '关闭' : '取消' }}</el-button>
          <el-button v-if="importableRows.length > 0" type="primary" :loading="importing" @click="submitImport">
            导入 {{ importableRows.length }} 家
          </el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, type UploadFile } from 'element-plus'
import { UploadFilled } from '@element-plus/icons-vue'
import { batchCreateVenues } from '@/api/venue'
import { buildVenueCreateItem } from '@/utils/venue-form'
import { parseVenueImportSheet, type VenueImportRow } from '@/utils/venue-import'
import templateUrl from '@/assets/venue-import-template.xlsx?url'

// 与后端单次上限一致；分批提交，避免请求体过大
const BATCH_SIZE = 100

const visible = defineModel<boolean>({ required: true })
const emit = defineEmits<{ imported: [status: number] }>()

const rows = ref<VenueImportRow[]>([])
const status = ref(1)
const importing = ref(false)
const importedCount = ref(0)

const importableRows = computed(() => rows.value.filter((row) => !row.error))
const errorCount = computed(() => rows.value.length - importableRows.value.length)
const unlocatedCount = computed(() => importableRows.value.filter((row) => !row.form.latitude).length)
const sortedRows = computed(() => [...rows.value.filter((row) => row.error), ...importableRows.value])

const reset = () => {
  rows.value = []
  status.value = 1
  importedCount.value = 0
}

const handleFileChange = async (file: UploadFile) => {
  if (!file.raw) return
  let sheet
  try {
    // 只在导入时才加载解析库；单线程版本不依赖 Web Worker
    const { readSheet } = await import('read-excel-file/universal-single-thread')
    sheet = await readSheet(file.raw)
  } catch {
    ElMessage.error('无法读取这个文件，请另存为 .xlsx 格式后重试')
    return
  }
  try {
    rows.value = parseVenueImportSheet(sheet)
  } catch (error: any) {
    ElMessage.error(error.message)
  }
}

const submitImport = async () => {
  if (importing.value) return
  importing.value = true
  const pending = importableRows.value
  let created = 0
  try {
    for (let start = 0; start < pending.length; start += BATCH_SIZE) {
      const batch = pending.slice(start, start + BATCH_SIZE)
      const result = await batchCreateVenues({
        status: status.value,
        venues: batch.map((row) => buildVenueCreateItem(row.form))
      })
      created += result.created_count
      const failures = new Map(result.failures.map((item) => [item.index, item.message]))
      const imported = new Set<VenueImportRow>()
      batch.forEach((row, index) => {
        const message = failures.get(index)
        if (message) row.error = message
        else imported.add(row)
      })
      rows.value = rows.value.filter((row) => !imported.has(row))
    }
  } catch {
    // 请求层已提示原因；没提交成功的球馆留在表里，可以直接再次导入
  } finally {
    importing.value = false
  }

  importedCount.value += created
  if (created > 0) emit('imported', status.value)
  if (rows.value.length === 0) {
    ElMessage.success(`已录入 ${importedCount.value} 家球馆`)
    visible.value = false
  }
}
</script>

<style scoped lang="scss">
.upload-icon {
  font-size: 40px;
  color: var(--el-text-color-secondary);
}

.summary {
  display: flex;
  gap: 20px;
  margin-bottom: 12px;
}

.summary-success {
  color: var(--el-color-success);
}

.summary-danger {
  color: var(--el-color-danger);
}

.summary-warning {
  color: var(--el-color-warning-dark-2);
}

.footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.footer-actions {
  display: flex;
  align-items: center;
  gap: 12px;

  .el-button + .el-button {
    margin-left: 0;
  }
}
</style>
