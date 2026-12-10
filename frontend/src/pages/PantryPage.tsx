import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router";
import { api, errorMessage } from "../api/client";
import type { HistoryEntry, Lot, PantryItem, Unit } from "../api/types";
import { amount, dateTime, daysLeftLabel, daysLeftTone, shortDate } from "../lib/format";

const REASONS = ["유통기한 지남", "상했어요", "남아서", "맛이 없어요"];

/** 같은 종류의 단위만 고르게 (무게 · 부피 · 개수) */
function unitsFor(u: Unit): Unit[] {
  if (u === "g" || u === "kg") return ["g", "kg"];
  if (u === "ml" || u === "l") return ["ml", "l"];
  return ["개"];
}

type Mode = "use" | "discard";

/** 구매 묶음(lot) 하나를 사용하거나 버리기. 기본은 남은 것 전부, 일부만도 가능.
 * 사용: 요리 없이 그냥 먹은 양 (다 쓰면 '다 씀'으로 닫힘). 버리기: 이유가 통계(버린 재료)에 남는다. */
function LotForm({
  lot,
  name,
  mode,
  onDone,
}: {
  lot: Lot;
  name: string;
  mode: Mode;
  onDone: () => void;
}) {
  const use = mode === "use";
  const queryClient = useQueryClient();
  const [all, setAll] = useState(true);
  const [qty, setQty] = useState("");
  const [unit, setUnit] = useState<Unit>(lot.unit);
  const [reason, setReason] = useState(
    mode === "discard" && lot.daysLeft != null && lot.daysLeft < 0
      ? REASONS[0]
      : "",
  );
  const [custom, setCustom] = useState("");

  const save = useMutation({
    mutationFn: () =>
      use
        ? // 사용은 서버가 양을 꼭 받는다 → '전부'면 남은 양을 그대로 보낸다
          api.post(
            `/api/pantry/lots/${lot.id}/consume`,
            all
              ? { qty: lot.qtyRemaining, unit: lot.unit }
              : { qty: Number(qty), unit },
          )
        : api.post(`/api/pantry/lots/${lot.id}/discard`, {
            ...(all ? {} : { qty: Number(qty), unit }),
            reason: (reason === "기타" ? custom.trim() : reason) || null,
          }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["pantry"] });
      void queryClient.invalidateQueries({ queryKey: ["stats"] });
      // 방금 한 일이 '최근 기록'에 바로 보여야 취소할 수 있다
      void queryClient.invalidateQueries({ queryKey: ["history"] });
      onDone();
    },
  });
  const partOk = all || (Number(qty) > 0 && Number.isFinite(Number(qty)));

  return (
    <form
      className="card stack discard"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      <b>
        {name} {use ? "사용" : "버리기"}
      </b>
      <div className="segmented" role="tablist">
        <button
          type="button"
          role="tab"
          aria-selected={all}
          onClick={() => setAll(true)}
        >
          전부 ({amount(lot.qtyRemaining, lot.unit)})
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={!all}
          onClick={() => setAll(false)}
        >
          일부만
        </button>
      </div>
      {!all && (
        <div className="row tight">
          <input
            className="grow"
            type="number"
            inputMode="decimal"
            min="0"
            step="any"
            placeholder={use ? "쓴 양" : "버릴 양"}
            value={qty}
            onChange={(e) => setQty(e.target.value)}
            aria-label={use ? "쓴 양" : "버릴 양"}
          />
          <select
            value={unit}
            onChange={(e) => setUnit(e.target.value as Unit)}
            aria-label="단위"
            style={{ width: 88 }}
          >
            {unitsFor(lot.unit).map((u) => (
              <option key={u} value={u}>
                {u === "l" ? "L" : u}
              </option>
            ))}
          </select>
        </div>
      )}
      {!use && (
        <div className="row">
          {[...REASONS, "기타"].map((r) => (
            <button
              key={r}
              type="button"
              className={"chip-button" + (reason === r ? " on" : "")}
              aria-pressed={reason === r}
              onClick={() => setReason(reason === r ? "" : r)}
            >
              {r}
            </button>
          ))}
        </div>
      )}
      {!use && reason === "기타" && (
        <input
          maxLength={200}
          placeholder="이유 (선택)"
          value={custom}
          onChange={(e) => setCustom(e.target.value)}
        />
      )}
      {save.error && (
        <p className="error small">{errorMessage(save.error)}</p>
      )}
      <div className="row tight">
        <button type="button" className="grow" onClick={onDone}>
          취소
        </button>
        <button
          type="submit"
          className={(use ? "primary" : "danger") + " grow"}
          disabled={!partOk || save.isPending}
        >
          {save.isPending ? "저장하는 중…" : use ? "사용" : "버리기"}
        </button>
      </div>
    </form>
  );
}

function historyTitle(h: HistoryEntry): string {
  if (h.kind === "COOK") return `${h.recipeName} 요리`;
  return `${h.ingredientName} ${amount(h.qty, h.unit)} ${h.kind === "CONSUME" ? "사용" : "버림"}`;
}

/** 최근 사용 · 버림 · 요리. 잘못 눌렀다면 24시간 안에는 바로 취소한다 (기록은 지워지지 않고 '취소됨'으로 남는다).
 * 요리에서 나온 사용은 요리 한 줄로만 보이고, 취소도 요리 단위로 한다. */
function HistorySection() {
  const queryClient = useQueryClient();
  const history = useQuery({
    queryKey: ["history"],
    queryFn: () => api.get<HistoryEntry[]>("/api/pantry/history"),
  });
  const cancel = useMutation({
    mutationFn: (h: HistoryEntry) =>
      api.post(
        h.kind === "COOK"
          ? `/api/cook-logs/${h.id}/cancel`
          : `/api/pantry/events/${h.id}/cancel`,
      ),
    onSettled: () => {
      for (const key of ["pantry", "history", "stats", "recommendations", "recipe"]) {
        void queryClient.invalidateQueries({ queryKey: [key] });
      }
    },
  });

  return (
    <section className="stack">
      <h2>최근 기록</h2>
      {history.error && <p className="error">{errorMessage(history.error)}</p>}
      {cancel.error && <p className="error small">{errorMessage(cancel.error)}</p>}
      {history.data?.length === 0 && (
        <p className="muted small">아직 기록이 없어요.</p>
      )}
      <ul className="list">
        {history.data?.map((h) => (
          <li
            key={`${h.kind}-${h.id}`}
            className={"history-row" + (h.canceledAt ? " canceled" : "")}
          >
            <div className="grow">
              <b>{historyTitle(h)}</b>
              {h.reason && h.kind === "DISCARD" && (
                <span className="muted small"> ({h.reason})</span>
              )}
              <div className="muted small">
                {h.userName} · {dateTime(h.at)}
              </div>
            </div>
            {h.canceledAt ? (
              <span className="chip">취소됨</span>
            ) : h.cancelable ? (
              <button
                type="button"
                className="ghost lot-action"
                aria-label={`${historyTitle(h)} 취소`}
                disabled={cancel.isPending}
                onClick={() => cancel.mutate(h)}
              >
                취소
              </button>
            ) : (
              <span className="muted history-expired">24시간 지남</span>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}

const DISMISS_KEY = "expiry-alert-dismissed";

/** 로컬 날짜 (YYYY-MM-DD). toISOString은 UTC라 한국 새벽에 어제 날짜가 된다. */
function localDate(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

function dismissedToday(): boolean {
  try {
    return localStorage.getItem(DISMISS_KEY) === localDate();
  } catch {
    return false; // 저장소를 못 쓰면 닫은 기억만 없는 것
  }
}

/** 유통기한 한 줄 요약. 목록 칩과 같은 기준 · 색(지남 = bad, 0~3일 = warn)으로 센다.
 * 재료 이름은 바로 아래 목록이 기한 순으로 보여 주니 수만 적는다.
 * 닫으면 그날(로컬 날짜)은 다시 뜨지 않는다. 냉장고 탭 배지는 닫아도 남는다(AppLayout). */
function ExpirySummary({
  expired,
  soon,
  onClose,
}: {
  expired: number;
  soon: number;
  onClose: () => void;
}) {
  return (
    <div className="expiry-summary" role="status" aria-label="유통기한 알림">
      <p className="expiry-counts">
        {expired > 0 && <span className="chip bad">기한 지남 {expired}개</span>}
        {soon > 0 && <span className="chip warn">3일 안에 끝남 {soon}개</span>}
      </p>
      <button
        type="button"
        className="ghost expiry-close"
        aria-label="유통기한 알림 닫기"
        onClick={onClose}
      >
        알림 닫기
      </button>
    </div>
  );
}

/** 재료별 합계. 서버가 유통기한이 가까운 순으로 준다. 펼치면 구매 묶음별로 사용 · 버리기. */
export function PantryPage() {
  const pantry = useQuery({
    queryKey: ["pantry"],
    queryFn: () => api.get<PantryItem[]>("/api/pantry"),
  });
  const [open, setOpen] = useState<number | null>(null);
  const [acting, setActing] = useState<{ lotId: number; mode: Mode } | null>(
    null,
  );
  const [dismissed, setDismissed] = useState(dismissedToday);
  const tones = pantry.data?.map((i) => daysLeftTone(i.daysLeft)) ?? [];
  const expired = tones.filter((t) => t === "bad").length;
  const soon = tones.filter((t) => t === "warn").length;

  return (
    <>
      <h1>냉장고</h1>
      {expired + soon > 0 && !dismissed && (
        <ExpirySummary
          expired={expired}
          soon={soon}
          onClose={() => {
            try {
              localStorage.setItem(DISMISS_KEY, localDate());
            } catch {
              /* 저장하지 못해도 이번 화면에서는 닫는다 */
            }
            setDismissed(true);
          }}
        />
      )}
      {pantry.isPending && <p className="muted">불러오는 중…</p>}
      {pantry.error && <p className="error">{errorMessage(pantry.error)}</p>}
      {pantry.data?.length === 0 && (
        <section className="card stack center">
          <p>냉장고가 비어 있어요.</p>
          <Link to="/receipts" className="button primary">
            영수증 올리기
          </Link>
        </section>
      )}
      <ul className="list">
        {pantry.data?.map((item) => (
          <li key={item.ingredientId}>
            <button
              type="button"
              className="list-row"
              aria-expanded={open === item.ingredientId}
              onClick={() => {
                setOpen(open === item.ingredientId ? null : item.ingredientId);
                setActing(null);
              }}
            >
              <span>
                <b>{item.ingredientName}</b>
                <span className="muted small"> {item.category}</span>
              </span>
              <span className="row tight">
                <span>{amount(item.totalQty, item.unit)}</span>
                <span className={"chip " + daysLeftTone(item.daysLeft)}>
                  {daysLeftLabel(item.daysLeft)}
                </span>
              </span>
            </button>
            {open === item.ingredientId && (
              <ul className="lots">
                {item.lots.map((lot) => (
                  <li key={lot.id} className="small">
                    <div className="lot-row">
                      <span className="grow">
                        {shortDate(lot.purchasedAt)} 구매 ·{" "}
                        {amount(lot.qtyRemaining, lot.unit)} 남음 ·{" "}
                        {lot.expiresAt
                          ? shortDate(lot.expiresAt) + "까지"
                          : "기한 없음"}
                        {lot.source === "RECEIPT" && (
                          <span className="muted"> · 영수증</span>
                        )}
                      </span>
                      {acting?.lotId !== lot.id && (
                        <span className="row tight">
                          <button
                            type="button"
                            className="ghost lot-action use"
                            onClick={() =>
                              setActing({ lotId: lot.id, mode: "use" })
                            }
                          >
                            사용
                          </button>
                          <button
                            type="button"
                            className="ghost lot-action"
                            onClick={() =>
                              setActing({ lotId: lot.id, mode: "discard" })
                            }
                          >
                            버리기
                          </button>
                        </span>
                      )}
                    </div>
                    {acting?.lotId === lot.id && (
                      <LotForm
                        key={acting.mode}
                        lot={lot}
                        name={item.ingredientName}
                        mode={acting.mode}
                        onDone={() => setActing(null)}
                      />
                    )}
                  </li>
                ))}
              </ul>
            )}
          </li>
        ))}
      </ul>
      <HistorySection />
    </>
  );
}
