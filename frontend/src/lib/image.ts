/**
 * 휴대폰 사진(수 MB, 4000px 이상)을 올리기 전에 줄인다. 영수증 글자를 읽기에는 긴 변 1600px이면 충분하고,
 * 업로드가 빨라지고 서버 한도(10MB)도 넘지 않는다. 결과는 항상 JPEG (서버는 JPEG · PNG만 받는다).
 */
const MAX_SIDE = 1600

export async function shrinkForUpload(file: File): Promise<Blob> {
  const bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' })
  const scale = Math.min(1, MAX_SIDE / Math.max(bitmap.width, bitmap.height))
  const canvas = document.createElement('canvas')
  canvas.width = Math.round(bitmap.width * scale)
  canvas.height = Math.round(bitmap.height * scale)
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('이미지를 처리할 수 없어요')
  ctx.fillStyle = '#fff' // 투명 PNG를 JPEG로 바꿀 때 검게 나오지 않게
  ctx.fillRect(0, 0, canvas.width, canvas.height)
  ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height)
  bitmap.close()
  return new Promise((resolve, reject) =>
    canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('이미지를 처리할 수 없어요'))), 'image/jpeg', 0.85),
  )
}
