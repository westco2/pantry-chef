// 하단 탭 글은 화면 좌우 끝에서 본문과 같은 여백(.page의 좌우 16px)만큼 떨어진다 (B7834).
// 여백이 없을 때 320px 폰에서 '냉장고 3'이 화면 왼쪽 끝에서 2px에 붙었다(탭 폭 64px, 글 약 60px).
// src/index.css와 AppLayout.tsx를 정적으로 읽는다. 새 의존성 없이 Node 내장 시험 도구만 쓴다: `npm test`
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseRules } from './css-rules.mjs';

const read = (path) => readFileSync(new URL(path, import.meta.url), 'utf8');
const layout = read('../src/components/AppLayout.tsx');
const rules = parseRules(read('../src/index.css'));

const norm = (s) => s.replace(/\s+/g, ' ').trim();
/** 선택자를 정확히 겨냥하는 규칙들의 선언을 순서대로 (모든 @media 포함). */
const declsOf = (selector) => rules.filter((r) => r.selectors.some((s) => norm(s) === selector)).flatMap((r) => r.decls);
const lastValue = (decls, prop) => decls.filter((d) => d.prop === prop).at(-1)?.value;
const words = (value) => (value ?? '').trim().split(/\s+(?![^(]*\))/).filter(Boolean);

/** padding 줄임 · padding-inline · 낱개 선언을 순서대로 적용한 좌우 여백 { left, right } (원래 글 그대로). */
const inlinePadding = (decls) => {
  const side = { left: undefined, right: undefined };
  for (const { prop, value } of decls) {
    const v = words(value);
    if (prop === 'padding') [side.left, side.right] = [v[3] ?? v[1] ?? v[0], v[1] ?? v[0]];
    else if (prop === 'padding-inline') [side.left, side.right] = [v[0], v[1] ?? v[0]];
    else if (prop === 'padding-left' || prop === 'padding-inline-start') side.left = value;
    else if (prop === 'padding-right' || prop === 'padding-inline-end') side.right = value;
  }
  return side;
};

/** px · rem · em 길이를 px로. 그 밖의 단위(var · env · calc 등)는 계산하지 않고 실패시킨다. */
const ROOT = parseFloat(lastValue(declsOf(':root'), 'font-size'));
const len = (value, em, what) => {
  const m = /^(-?[\d.]+)(px|rem|em)?$/.exec(value ?? '');
  assert.ok(m && (m[2] || Number(m[1]) === 0), `${what} 값을 px로 읽지 못했다: ${value ?? '정하지 않음(0)'}`);
  return Number(m[1]) * ({ px: 1, rem: ROOT, em }[m[2]] ?? 1);
};

/** 본문 좌우 여백: 하단 탭이 따라야 할 기준값 */
const gutter = () => {
  const page = inlinePadding(declsOf('.page'));
  const left = len(page.left, 0, '.page 왼쪽 여백');
  assert.equal(len(page.right, 0, '.page 오른쪽 여백'), left, '.page 좌우 여백이 서로 다르다');
  assert.ok(left >= 8, `.page 좌우 여백이 ${left}px다: 기준값으로 삼기에 너무 좁다`);
  return left;
};

test('하단 탭 좌우 여백은 본문 좌우 여백(.page)과 같다: 0 · 2px처럼 화면 끝에 붙지 않는다', () => {
  const g = gutter();
  const bar = inlinePadding(declsOf('.tabbar'));
  assert.equal(len(bar.left, 0, '.tabbar 왼쪽 여백'), g, `.tabbar 왼쪽 여백이 본문 여백 ${g}px와 다르다: 첫 탭 글이 화면 끝에 붙는다`);
  assert.equal(len(bar.right, 0, '.tabbar 오른쪽 여백'), g, `.tabbar 오른쪽 여백이 본문 여백 ${g}px와 다르다`);
  // @media 안에서 좁히는 규칙도 막는다: .tabbar를 겨냥한 규칙마다 좌우 여백을 정했다면 기준값이어야 한다
  for (const r of rules.filter((r) => r.selectors.some((s) => norm(s) === '.tabbar'))) {
    const own = inlinePadding(r.decls);
    for (const [name, v] of Object.entries(own)) {
      if (v !== undefined) assert.equal(len(v, 0, `.tabbar ${name}`), g, `${r.media.join(' ') || '기본'} 규칙의 .tabbar ${name} 여백이 ${v}다`);
    }
  }
});

test('탭 글은 줄바꿈 · 잘림 없이 글 폭을 지킨다', () => {
  const tab = declsOf('.tab');
  assert.equal(lastValue(tab, 'white-space'), 'nowrap', '.tab이 nowrap이 아니라 좁은 폭에서 배지가 다음 줄로 떨어진다');
  // flex 항목의 최소 폭 auto가 냉장고 탭을 글 폭보다 줄지 않게 한다. 0이나 overflow: hidden이면 글이 잘리거나 옆 탭에 겹친다.
  assert.ok([undefined, 'auto'].includes(lastValue(tab, 'min-width')), `.tab의 min-width가 ${lastValue(tab, 'min-width')}라 글보다 좁아질 수 있다`);
  for (const p of ['overflow', 'overflow-x']) {
    assert.ok([undefined, 'visible'].includes(lastValue(tab, p)), `.tab의 ${p}가 ${lastValue(tab, p)}라 탭 글이 잘린다`);
  }
});

test('320px 폭에서 탭 다섯 개의 글이 여백 안에 들어가고, 탭마다 누르는 폭이 44px 이상이다', () => {
  const tabs = [...layout.matchAll(/\{\s*to:\s*'([^']+)',\s*label:\s*'([^']+)'\s*\}/g)].map(([, to, label]) => ({ to, label }));
  assert.equal(tabs.length, 5, `AppLayout의 TABS를 읽지 못했다(${tabs.length}개)`);
  assert.match(layout, /t\.to === '\/pantry' && count > 0 && \(\s*<span className="tab-badge"/, '배지가 냉장고 탭에 붙는 구조가 바뀌었다');

  // 넉넉한 위쪽 어림: 한글은 한 글자 1em(실제 Apple SD Gothic Neo 약 0.87em), 숫자는 0.6em, 배지는 두 자리(99)까지.
  const tab = declsOf('.tab');
  const font = len(lastValue(tab, 'font-size'), ROOT, '.tab font-size');
  const tabPad = words(lastValue(tab, 'padding'));
  const tabSide = 2 * len(tabPad[1] ?? tabPad[0], font, '.tab 좌우 여백');
  const badge = declsOf('.tab-badge');
  const bFont = len(lastValue(badge, 'font-size'), ROOT, '.tab-badge font-size');
  const bPad = words(lastValue(badge, 'padding'));
  const badgeWidth =
    len(lastValue(badge, 'margin-left'), bFont, '.tab-badge margin-left') +
    Math.max(len(lastValue(badge, 'min-width'), bFont, '.tab-badge min-width'), 2 * len(bPad[1] ?? bPad[0], bFont, '.tab-badge 좌우 여백') + 2 * 0.6 * bFont);
  const width = (t) => tabSide + [...t.label].length * font + (t.to === '/pantry' ? badgeWidth : 0);

  const room = 320 - 2 * gutter();
  const total = tabs.reduce((sum, t) => sum + width(t), 0);
  assert.ok(total <= room, `탭 글 폭 합 ${total.toFixed(1)}px > ${room}px: 320px에서 탭 막대가 넘친다`);
  const widest = Math.max(...tabs.map(width));
  const rest = (room - widest) / (tabs.length - 1);
  assert.ok(rest >= 44, `가장 넓은 탭(${widest.toFixed(1)}px)을 빼면 나머지 탭이 ${rest.toFixed(1)}px라 누르는 폭이 44px보다 좁다`);
});
