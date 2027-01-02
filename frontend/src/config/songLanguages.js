// 上传请求使用 code，曲库查询返回 name，界面按 labelKey 翻译。
export const songLanguages = [
  { code: 'zh', name: '中文', labelKey: 'upload.langChinese' },
  { code: 'yue', name: '粤语', labelKey: 'upload.langCantonese' },
  { code: 'wuu', name: '上海语', labelKey: 'upload.langShanghainese' },
  { code: 'nan', name: '闽南语', labelKey: 'upload.langHokkien' },
  { code: 'en', name: '英文', labelKey: 'upload.langEnglish' },
  { code: 'ja', name: '日语', labelKey: 'upload.langJapanese' },
  { code: 'ko', name: '韩语', labelKey: 'upload.langKorean' },
  { code: 'fr', name: '法语', labelKey: 'upload.langFrench' },
  { code: 'de', name: '德语', labelKey: 'upload.langGerman' },
  { code: 'ru', name: '俄语', labelKey: 'upload.langRussian' },
  { code: 'es', name: '西班牙语', labelKey: 'upload.langSpanish' },
  { code: 'pt', name: '葡萄牙语', labelKey: 'upload.langPortuguese' },
  { code: 'it', name: '意大利语', labelKey: 'upload.langItalian' },
  { code: 'zxx', name: '纯音乐', labelKey: 'upload.langInstrumental' },
]

export function songLanguageCode(name) {
  return songLanguages.find(option => option.name === name)?.code ?? ''
}
