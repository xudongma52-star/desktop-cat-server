const labels = ['同步栏目','发布单位','主题','摘要','原文','附件','发布日期','修订日期','项目级别','项目状态','负责人','申报截止','研究方案','预期成果','实际成效','导读段落','更新任务','资料编号']

// The paginated API returns a single-line excerpt. Only the detail endpoint returns the complete source URLs.
export function field(content: string, key: string) {
  return content.match(new RegExp('(?:^|\\s)' + key + '：([\\s\\S]*?)(?=\\s(?:' + labels.join('|') + ')：|$)'))?.[1].trim() || ''
}

export function articleSource(content: string, key: string) {
  try {
    const url = new URL(field(content, key))
    return ['https:', 'http:'].includes(url.protocol) ? url.href : ''
  } catch { return '' }
}

interface ReadingSection { heading: string; body: string; page?: number; text?: string; target?: string }
export function readingSections(content: string) {
  const raw = content.split(/\r?\n/).find(line => line.startsWith('导读段落：'))
  if (!raw) return []
  try {
    const entries: ReadingSection[] = JSON.parse(raw.slice('导读段落：'.length))
    if (!Array.isArray(entries)) return []
    return entries.flatMap(section => {
      if (!section?.heading || !section.body) return []
      const base = articleSource(content, section.target === '附件' ? '附件' : '原文')
      if (!base) return []
      const url = new URL(base)
      if (typeof section.page === 'number' && Number.isSafeInteger(section.page) && section.page > 0) {
        url.hash = 'page=' + section.page
        return [{ ...section, href: url.href, citation: '原文第 ' + section.page + ' 页' }]
      }
      if (!section.text) return []
      // Preserve an existing element anchor; escape directive punctuation inside the exact quote.
      url.hash = url.hash.split(':~:')[0] + ':~:text=' + encodeURIComponent(section.text).replace(/-/g,'%2D')
      return [{ ...section, href: url.href, citation: '定位原文段落' }]
    })
  } catch { return [] }
}
