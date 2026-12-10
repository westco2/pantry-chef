// 영수증 확인 화면의 줄 칸(.line-fields: 수량 · 단위 · 유통기한)이 날짜를 자르지 않는지 검사한다 (B6235).
// 세 칸 배치에서 390px 폰의 날짜 칸은 131px뿐이라 '2026. 12. 20.'이 '2026. 12. 2('까지만 보였다.
// src/index.css를 읽어 화면 폭마다 걸리는 규칙을 골라 본다. 새 의존성 없이 Node 내장 시험 도구만 쓴다: `npm test`
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseRules, splitTopLevel } from './css-rules.mjs';

const PHONE_WIDTHS = [320, 360, 375, 390, 393, 412, 414, 428, 430]; // 휴대폰 세로 폭
const DATE_MIN_PX = 180; // 세 칸 배치에서 날짜 열이 이보다 좁으면 날짜가 잘린다
const ALL_WIDTHS = Array.from({ length: 1280 - 320 + 1 }, (_, k) => 320 + k);

const css = readFileSync(new URL('../src/index.css', import.meta.url), 'utf8');
const rules = parseRules(css);

/** '(max-width: 480px)' · '(width <= 480px)' 같은 폭 조건 하나가 폭 w에서 맞는지. 폭 조건이 아니면 null. */
function widthFeature(feature, w) {
  const f = feature.trim().replace(/\s+/g, ' ');
  let m = /^\((min|max)-width: ?([\d.]+)px\)$/i.exec(f);
  if (m) return m[1].toLowerCase() === 'min' ? w >= Number(m[2]) : w <= Number(m[2]);
  m = /^\(width ?(<=|<|>=|>) ?([\d.]+)px\)$/i.exec(f);
  if (m) {
    const n = Number(m[2]);
    return { '<=': w <= n, '<': w < n, '>=': w >= n, '>': w > n }[m[1]];
  }
  return null;
}

/** 감싼 at-규칙 머리말 하나가 화면 폭 w에서 걸리는지. 폭과 상관없는 조건(prefers-* 등)이 있으면 걸리지 않는 것으로 본다. */
function atRuleApplies(prelude, w) {
  if (/^@(layer|supports)\b/i.test(prelude)) return true;
  const m = /^@media\s+(.*)$/i.exec(prelude);
  if (!m) return false;
  return splitTopLevel(m[1], ',').some((query) =>
    query
      .replace(/^only\s+/i, '')
      .split(/\s+and\s+/i)
      .every((part) => (/^(all|screen)$/i.test(part.trim()) ? true : widthFeature(part, w) === true)),
  );
}

const active = (w) => rules.filter((r) => r.media.every((p) => atRuleApplies(p, w)));
const lastValue = (list, prop) => list.flatMap((r) => r.decls.filter((d) => d.prop === prop)).at(-1)?.value;

/** 폭 w에서 .line-fields의 열 목록 (예: ['1fr', '88px', 'minmax(200px, 1.4fr)']). */
function columnsAt(w) {
  const own = active(w).filter((r) => r.selectors.some((s) => s.trim() === '.line-fields'));
  const value = lastValue(own, 'grid-template-columns');
  return value ? splitTopLevel(value, ' ') : [];
}

/** 폭 w에서 .line-fields 안의 칸을 한 줄 전체(1 / -1)로 펴는 선택자들. */
function fullRowSelectorsAt(w) {
  return active(w)
    .filter((r) => r.decls.some((d) => d.prop === 'grid-column' && d.value.replace(/\s+/g, '') === '1/-1'))
    .flatMap((r) => r.selectors.filter((s) => /^\.line-fields[\s>]/.test(s.trim())));
}

/** 열 하나의 최소 폭(px). '200px' → 200, 'minmax(200px, 1.4fr)' → 200, '1.4fr' · 'auto' → null. */
function trackMinPx(track) {
  const m = /^minmax\((.*)\)$/i.exec(track.trim());
  const min = m ? splitTopLevel(m[1], ',')[0] : track.trim();
  const px = /^([\d.]+)px$/.exec(min);
  return px ? Number(px[1]) : null;
}

test('휴대폰 폭(320~430px)에서는 두 줄 배치다: 수량 · 단위가 윗줄, 날짜가 아랫줄 전체', () => {
  const wrong = [];
  for (const w of PHONE_WIDTHS) {
    const cols = columnsAt(w);
    if (cols.length !== 2) wrong.push(`${w}px: 열 ${cols.length}개 (${cols.join(' ')})`);
    else if (fullRowSelectorsAt(w).length === 0) wrong.push(`${w}px: 날짜를 한 줄 전체로 펴는 규칙이 없다`);
  }
  assert.deepEqual(wrong, [], `휴대폰에서 날짜 칸이 좁아 잘린다:\n${wrong.join('\n')}`);
});

test(`세 칸 배치일 때 날짜 열은 ${DATE_MIN_PX}px보다 좁아지지 않는다`, () => {
  const wrong = new Set();
  for (const w of ALL_WIDTHS) {
    const cols = columnsAt(w);
    if (cols.length < 3) continue;
    const min = trackMinPx(cols[2]);
    if (min === null || min < DATE_MIN_PX) wrong.add(`날짜 열 '${cols[2]}' (최소 폭 ${min ?? '없음'})`);
  }
  assert.deepEqual([...wrong], [], `세 칸 배치의 날짜 열에 ${DATE_MIN_PX}px 이상 최소 폭이 없다`);
});

test('두 줄 배치에서 한 줄 전체로 펴는 칸은 날짜(셋째 칸)다', () => {
  // 새 줄을 더하는 양식은 수량 · 단위 두 칸뿐이다. :last-child로 펴면 그 양식에서 단위가 혼자 아랫줄로 내려간다.
  const bad = PHONE_WIDTHS.flatMap(fullRowSelectorsAt).filter((s) => /:last-child/.test(s));
  assert.deepEqual([...new Set(bad)], []);
});

test('검사 도구 자체: 폭 조건과 열 최소 폭을 읽는다', () => {
  assert.equal(atRuleApplies('@media (max-width: 480px)', 430), true);
  assert.equal(atRuleApplies('@media (max-width: 480px)', 481), false);
  assert.equal(atRuleApplies('@media screen and (width >= 481px)', 560), true);
  assert.equal(atRuleApplies('@media (prefers-color-scheme: dark)', 390), false);
  assert.equal(trackMinPx('minmax(200px, 1.4fr)'), 200);
  assert.equal(trackMinPx('1.4fr'), null);
  assert.deepEqual(splitTopLevel('1fr 88px minmax(200px, 1.4fr)', ' '), ['1fr', '88px', 'minmax(200px, 1.4fr)']);
});
