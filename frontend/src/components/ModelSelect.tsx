import { useModels } from '../api/queries'

interface Props {
  value: number | null
  onChange: (id: number | null) => void
  needsVision: boolean
  /** 고르지 않았을 때 쓰이는 모델 설명 (예: "가구 설정 · gemma4:26b") */
  defaultLabel: string
  id?: string
}

/** 쓸 수 있는 모델만 보여 준다. 영수증처럼 이미지를 읽어야 하면 비전 모델만. */
export function ModelSelect({ value, onChange, needsVision, defaultLabel, id }: Props) {
  const models = useModels()
  const usable = (models.data ?? []).filter((m) => m.enabled && (!needsVision || m.supportsVision))
  return (
    <select id={id} value={value ?? ''} onChange={(e) => onChange(e.target.value ? Number(e.target.value) : null)}>
      <option value="">{defaultLabel}</option>
      {usable.map((m) => (
        <option key={m.id} value={m.id}>
          {m.displayName}
        </option>
      ))}
    </select>
  )
}
