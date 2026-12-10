// 유통기한 알림은 냉장고 탭 제목 아래 한 줄 요약으로만 보인다 (B6236).
// 예전에는 AppLayout이 모든 탭 맨 위(<Outlet /> 위, 페이지 제목보다 위)에 큰 상자를 그려 390px에서 약 100px를 차지했다.
// 소스와 src/index.css를 정적으로 읽어 검사한다. 새 의존성 없이 Node 내장 시험 도구만 쓴다: `npm test`
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseRules } from './css-rules.mjs';

const read = (path) => readFileSync(new URL(path, import.meta.url), 'utf8');
const layout = read('../src/components/AppLayout.tsx');
const pantryPage = read('../src/pages/PantryPage.tsx');
const rules = parseRules(read('../src/index.css'));

/** 선택자를 정확히 겨냥하는 규칙들의 선언을 순서대로 (모든 @media 포함). */
const declsOf = (selector) =>
  rules.filter((r) => r.selectors.some((s) => s.trim() === selector)).flatMap((r) => r.decls);
const lastValue = (decls, prop) => decls.filter((d) => d.prop === prop).at(-1)?.value;

test('AppLayout의 모든 탭 공통 자리(<Outlet /> 위)에는 아무것도 그리지 않는다', () => {
  const main = /<main\b[^>]*>([\s\S]*?)<\/main>/.exec(layout);
  assert.ok(main, 'AppLayout에서 <main>을 찾지 못했다');
  const beforeOutlet = main[1].split(/<Outlet\b/)[0];
  assert.ok(main[1].includes('<Outlet'), '<main> 안에 <Outlet />이 없다');
  assert.equal(beforeOutlet.trim(), '', `<Outlet /> 위에 그리는 것이 있다:\n${beforeOutlet.trim()}`);
});

test('AppLayout은 유통기한 알림 상자를 그리지 않고, 냉장고 탭 배지는 남긴다', () => {
  assert.doesNotMatch(layout, /expiry-|ExpiryBanner|ExpirySummary|DISMISS_KEY/, 'AppLayout에 알림 상자 코드가 남아 있다');
  assert.match(layout, /className="tab-badge"/, '냉장고 탭 배지(tab-badge)가 사라졌다');
});

test('냉장고 화면은 페이지 제목 바로 아래에 한 줄 요약을 그린다', () => {
  const h1 = pantryPage.indexOf('<h1>');
  const summary = pantryPage.indexOf('<ExpirySummary');
  const list = pantryPage.indexOf('<ul className="list">', h1); // 제목 뒤의 재료 목록 (위쪽 '최근 기록'의 목록 말고)
  assert.ok(h1 >= 0 && summary >= 0, '냉장고 화면에 제목 또는 <ExpirySummary가 없다');
  assert.ok(h1 < summary, '한 줄 요약이 페이지 제목보다 위에 있다');
  assert.ok(list < 0 || summary < list, '한 줄 요약이 재료 목록보다 아래에 있다');
  assert.match(pantryPage, /className="expiry-summary"/);
  assert.match(pantryPage, /className="expiry-counts"/);
});

test('한 줄 요약은 줄바꿈 없이 한 줄이고, 넘치면 말줄임한다', () => {
  const row = declsOf('.expiry-summary');
  assert.equal(lastValue(row, 'display'), 'flex', '.expiry-summary가 가로 한 줄(flex)이 아니다');
  assert.notEqual(lastValue(row, 'flex-wrap'), 'wrap', '.expiry-summary가 줄을 바꾼다');

  const text = declsOf('.expiry-counts');
  assert.equal(lastValue(text, 'white-space'), 'nowrap', '요약 글이 줄바꿈된다');
  assert.equal(lastValue(text, 'overflow'), 'hidden', '요약 글이 넘치면 가로 넘침이 생긴다');
  assert.equal(lastValue(text, 'text-overflow'), 'ellipsis', '요약 글이 넘칠 때 말줄임(…)이 없다');
  assert.equal(lastValue(text, 'min-width'), '0', '요약 글이 flex 안에서 줄어들지 못한다(min-width: 0 없음)');
  assert.equal(lastValue(declsOf('.expiry-close'), 'flex-shrink'), '0', '닫기 단추가 눌려 두 줄이 된다');
});

test('한 줄 요약은 진한 바탕 · 강조 테두리로 화면에서 가장 진한 요소가 되지 않는다', () => {
  const own = rules.filter((r) => r.selectors.some((s) => /\.expiry-(summary|counts)\b/.test(s)));
  assert.ok(own.length > 0, '.expiry-summary 규칙이 없다');
  const bad = own
    .flatMap((r) => r.decls)
    .filter((d) => /^(background|background-color|border|border-color|box-shadow)$/.test(d.prop))
    .filter((d) => /var\(--(warn|bad|accent)\)/.test(d.value))
    .map((d) => `${d.prop}: ${d.value}`);
  assert.deepEqual(bad, [], `요약에 진한 상태색 바탕 · 테두리가 있다:\n${bad.join('\n')}`);
});
