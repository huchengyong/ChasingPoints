import { createEmptyVenueForm, validateVenueEditForm, type VenueEditForm } from './venue-form.ts'

export type SheetCell = string | number | boolean | Date | null

export interface VenueImportRow {
  rowNumber: number // Excel 中的行号
  form: VenueEditForm
  error: string
}

type TextField = 'name' | 'city' | 'district' | 'address' | 'phone' | 'business_hours' | 'price_range' | 'description'
type NumberField = 'latitude' | 'longitude' | 'table_count'

// 列名与 src/assets/venue-import-template.xlsx 的表头一致；表头里的 * 表示必填，匹配时忽略。
const TEXT_COLUMNS: Record<string, TextField> = {
  球馆名称: 'name',
  城市: 'city',
  区域: 'district',
  详细地址: 'address',
  联系电话: 'phone',
  营业时间: 'business_hours',
  价格区间: 'price_range',
  球馆简介: 'description'
}
const NUMBER_COLUMNS: Record<string, NumberField> = {
  纬度: 'latitude',
  经度: 'longitude',
  球桌数量: 'table_count'
}
const REQUIRED_COLUMNS = ['球馆名称', '城市', '详细地址']

export const VENUE_IMPORT_COLUMNS = [...Object.keys(TEXT_COLUMNS), ...Object.keys(NUMBER_COLUMNS)]
export const VENUE_IMPORT_MAX_ROWS = 500

const cellText = (cell: SheetCell | undefined): string => (cell === null || cell === undefined ? '' : String(cell).trim())

const normalizeTitle = (cell: SheetCell | undefined): string => cellText(cell).replace(/[*＊\s]/g, '')

/** 把工作表解析成待录入的球馆，单行问题写在该行的 error 里；整张表无法使用时抛错。 */
export const parseVenueImportSheet = (sheet: SheetCell[][]): VenueImportRow[] => {
  const titles = (sheet[0] || []).map(normalizeTitle)
  const missing = REQUIRED_COLUMNS.filter((title) => !titles.includes(title))
  if (missing.length > 0) {
    throw new Error(`第一行缺少「${missing.join('」「')}」列，请使用模板填写`)
  }

  const rows: VenueImportRow[] = []
  sheet.slice(1).forEach((cells, index) => {
    if (cells.every((cell) => cellText(cell) === '')) return

    const form = createEmptyVenueForm()
    let dateColumn = ''
    titles.forEach((title, column) => {
      const cell = cells[column]
      const textField = TEXT_COLUMNS[title]
      const numberField = NUMBER_COLUMNS[title]
      if (!textField && !numberField) return
      if (cell instanceof Date) {
        // 「3-8」「10:00」这类内容会被 Excel 自动转成日期，原文已经丢失，只能请填表人改格式。
        dateColumn = dateColumn || title
      } else if (textField) {
        form[textField] = cellText(cell)
      } else {
        form[numberField] = Number(cellText(cell))
      }
    })

    rows.push({
      rowNumber: index + 2,
      form,
      error: dateColumn ? `${dateColumn}被 Excel 识别成了日期，请把单元格改为文本格式后重填` : validateVenueEditForm(form)
    })
  })

  if (rows.length === 0) {
    throw new Error('表格里没有球馆数据')
  }
  if (rows.length > VENUE_IMPORT_MAX_ROWS) {
    throw new Error(`一次最多导入 ${VENUE_IMPORT_MAX_ROWS} 家，当前有 ${rows.length} 家，请拆成多个文件`)
  }
  return rows
}
