function validExternalUrl(value) {
  try {
    const url = new URL(value)
    return url.origin === 'https://maxmeme.cn' && !url.username && !url.password &&
      (url.pathname === '/desktop/connect' || /^\/records\/[1-9]\d*$/.test(url.pathname))
  } catch { return false }
}
function workAreaFor(areas, point) {
  function distance(area) {
    const dx = Math.max(area.x - point.x, 0, point.x - (area.x + area.width))
    const dy = Math.max(area.y - point.y, 0, point.y - (area.y + area.height))
    return dx * dx + dy * dy
  }
  return areas.reduce((nearest, area) => distance(area) < distance(nearest) ? area : nearest)
}
module.exports = { validExternalUrl, workAreaFor }
