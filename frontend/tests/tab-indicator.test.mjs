// 하단 탭에서 고른 탭은 색만이 아니라 모양(윗막대)으로도 갈린다 (B6237).
// 고른 탭의 초록(--accent)과 안 고른 탭의 회색(--muted) 글자는 밝기가 거의 같아(밝은 1.02:1, 다크 1.15:1) 색약이면 어느 탭인지 모른다.
// src/index.css · AppLayout.tsx · router.tsx를 정적으로 읽고, 설치된 react-router의 NavLink를 서버 렌더로 돌려 aria-current를 확인한다.
// 새 의존성 없이 Node 내장 시험 도구만 쓴다: `npm test`
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createElement as h } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { MemoryRouter, NavLink } from 'react-router';
import { parseRules } from './css-rules.mjs';

const read = (path) => readFileSync(new URL(path, import.meta.url), 'utf8');
const layout = read('../src/components/AppLayout.tsx');
const routerSource = read('../src/router.tsx');
const rules = parseRules(read('../src/index.css'));

const norm = (s) => s.replace(/"/g, "'").replace(/\s+/g, ' ').trim();
const SELECTED = ".tab[aria-current='page']";

/** 선택자를 정확히 겨냥하는 규칙들의 선언을 순서대로 (모든 @media 포함). */
const declsOf = (selector) => rules.filter((r) => r.selectors.some((s) => norm(s) === selector)).flatMap((r) => r.decls);
const lastValue = (decls, prop) => decls.filter((d) => d.prop === prop).at(-1)?.value;

/** AppLayout의 TABS 목록: [{ to, label }] */
const tabs = [...layout.matchAll(/\{\s*to:\s*'([^']+)',\s*label:\s*'([^']+)'\s*\}/g)].map(([, to, label]) => ({ to, label }));

/** router.tsx에서 화면 없이 <Navigate>로 넘기기만 하는 경로: [{ path, to, replace }] */
const redirects = [...routerSource.matchAll(/\{\s*path:\s*'([^']+)',\s*element:\s*<Navigate\b([^>]*?)\/>\s*\}/g)].map(([, path, attrs]) => ({
  path,
  to: /\bto="([^"]+)"/.exec(attrs)?.[1],
  replace: /\breplace\b/.test(attrs),
}));

/** path에서 탭 다섯 개를 NavLink로 그려 각 탭의 { label, attrs, current }를 돌려준다. */
const renderTabs = (path) => {
  const html = renderToStaticMarkup(
    h(MemoryRouter, { initialEntries: [path] }, ...tabs.map((t) => h(NavLink, { key: t.to, to: t.to, className: 'tab' }, t.label))),
  );
  return [...html.matchAll(/<a\b([^>]*)>([^<]*)<\/a>/g)].map(([, attrs, label]) => ({ label, attrs, current: /aria-current="page"/.test(attrs) }));
};

test('고른 탭 위쪽에 강조색 막대(::before)가 있다', () => {
  const bar = declsOf(`${SELECTED}::before`);
  assert.ok(bar.length > 0, `${SELECTED}::before 규칙이 없다: 고른 탭이 색으로만 갈린다`);
  const content = lastValue(bar, 'content');
  assert.ok(content !== undefined && content !== 'none' && content !== 'normal', '막대에 content가 없어 그려지지 않는다');
  assert.equal(lastValue(bar, 'position'), 'absolute', '막대가 절대 위치가 아니라 탭 높이 · 글자 위치를 민다');
  assert.ok(parseFloat(lastValue(bar, 'top') ?? 'NaN') <= 0, '막대가 탭 위쪽 끝(top: 0 이하)에 붙어 있지 않다');
  assert.ok(parseFloat(lastValue(bar, 'height') ?? '0') >= 2, '막대 높이가 2px보다 낮아 잘 안 보인다');
  assert.ok(parseFloat(lastValue(bar, 'width') ?? '0') >= 24, '막대 폭이 24px보다 좁아 잘 안 보인다');
  const fill = lastValue(bar, 'background') ?? lastValue(bar, 'background-color');
  assert.equal(fill, 'var(--accent)', '막대 색이 강조색 변수(--accent)가 아니다');
  assert.equal(lastValue(declsOf('.tab'), 'position'), 'relative', '.tab이 position: relative가 아니라 막대가 탭이 아닌 곳에 붙는다');
});

test('막대 색(--accent)은 밝은 모드와 다크 모드 둘 다 정해져 있다', () => {
  const accentIn = (inDark) =>
    rules
      .filter((r) => r.selectors.some((s) => s.trim() === ':root'))
      .filter((r) => r.media.some((m) => /prefers-color-scheme:\s*dark/.test(m)) === inDark)
      .flatMap((r) => r.decls)
      .some((d) => d.prop === '--accent');
  assert.ok(accentIn(false), '밝은 모드 :root에 --accent가 없다');
  assert.ok(accentIn(true), '다크 모드 :root에 --accent가 없다');
});

test('고른 탭의 색과 막대는 aria-current에 건다 (.active가 아니라)', () => {
  assert.equal(lastValue(declsOf(SELECTED), 'color'), 'var(--accent)', `${SELECTED}에 강조 글자색이 없다`);
  const byClass = rules.flatMap((r) => r.selectors).filter((s) => /\.tab\.active\b|\.active\.tab\b/.test(s));
  assert.deepEqual(byClass, [], `고른 탭 모양이 .active 클래스에 걸려 있다(스크린리더의 현재 탭과 어긋날 수 있다):\n${byClass.join('\n')}`);
});

test('탭을 고르고 바꿔도 탭 높이 · 글자 · 배지가 흔들리지 않는다', () => {
  // 고른 탭 자신(가상 요소 말고)에 크기 · 배치를 바꾸는 선언이 있으면 고를 때마다 탭이 움직인다.
  const LAYOUT = /^(padding|margin|border|outline-offset|width|min-width|max-width|height|min-height|max-height|font|font-size|font-weight|font-family|letter-spacing|line-height|display|position|flex|flex-basis|flex-grow|flex-shrink|top|bottom|left|right|inset|transform)(-|$)/;
  const own = rules.filter((r) =>
    r.selectors.some((s) => /aria-current|\.active\b/.test(s) && /\.tab\b/.test(s) && !/::?(before|after)/.test(s)),
  );
  const bad = own.flatMap((r) => r.decls).filter((d) => LAYOUT.test(d.prop)).map((d) => `${d.prop}: ${d.value}`);
  assert.deepEqual(bad, [], `고른 탭에 크기 · 배치를 바꾸는 선언이 있다:\n${bad.join('\n')}`);
});

test('탭 링크는 NavLink이고 end · aria-current를 덮어쓰지 않는다', () => {
  const nav = /<nav className="tabbar"[^>]*>([\s\S]*?)<\/nav>/.exec(layout);
  assert.ok(nav, 'AppLayout에서 <nav className="tabbar">를 찾지 못했다');
  const open = /<NavLink\b([^>]*)>/.exec(nav[1]);
  assert.ok(open, '탭이 NavLink가 아니다: aria-current="page"가 자동으로 붙지 않는다');
  assert.doesNotMatch(open[1], /\bend\b/, 'NavLink에 end가 있어 하위 경로(/recipes/12 등)에서 탭이 꺼진다');
  assert.doesNotMatch(open[1], /aria-current/, 'NavLink의 aria-current를 덮어쓴다');
  assert.match(open[1], /className=(?:"tab"|\{)/, 'NavLink에 tab 클래스가 없다');
  assert.ok(tabs.length === 5, `AppLayout의 TABS를 읽지 못했다(${tabs.length}개)`);
});

test('하위 경로에서도 그 탭 하나만 aria-current="page"를 받는다', () => {
  // router.tsx의 화면 경로(:id는 1로) + 아직 없는 냉장고 하위 경로. 첫 마디가 탭과 같은 경로만 본다(/household · /login 등은 탭이 없다).
  // <Navigate>로 넘기기만 하는 경로(/ · /stats · *)는 화면이 없어 뺀다: 넘긴 뒤의 주소는 아래 넘김 시험이 본다.
  const redirectPaths = new Set(redirects.map((r) => r.path));
  const paths = [...routerSource.matchAll(/path:\s*'([^']+)'/g)]
    .map(([, p]) => p)
    .filter((p) => !redirectPaths.has(p))
    .map((p) => p.replace(/:\w+/g, '1'));
  paths.push('/pantry/1');
  const first = (p) => '/' + p.split('/')[1];
  const checked = [];
  for (const path of paths) {
    const owner = tabs.find((t) => t.to === first(path));
    if (!owner) continue;
    const current = renderTabs(path).filter((a) => a.current);
    assert.equal(current.length, 1, `${path}: aria-current="page"인 탭이 ${current.length}개다`);
    assert.equal(current[0].label, owner.label, `${path}: ${owner.label} 탭이 아니라 ${current[0].label} 탭이 골라졌다`);
    assert.match(current[0].attrs, /class="tab\b/, `${path}: 고른 탭에 tab 클래스가 없어 ${SELECTED} 선택자가 닿지 않는다`);
    checked.push(path);
  }
  assert.ok(checked.length >= 8, `확인한 경로가 너무 적다: ${checked.join(', ')}`);
});

test("통계 화면(/settings/stats)에서는 '설정' 탭만 고른 상태다 (B6594)", () => {
  // 통계는 설정에서 들어가는 화면이다. 경로를 설정 아래에 두어 NavLink 기본 동작(하위 경로 포함)으로 '설정' 탭이 켜진다.
  assert.match(routerSource, /path:\s*'\/settings\/stats',\s*element:\s*<StatsPage\s*\/>/, 'router.tsx에서 /settings/stats가 통계 화면(StatsPage)을 띄우지 않는다');
  assert.doesNotMatch(routerSource, /path:\s*'\/stats',\s*element:\s*<StatsPage\b/, '통계 화면이 아직 /stats에 있다: 어느 탭도 고른 상태가 되지 않는다');
  const settings = tabs.find((t) => t.to === '/settings');
  assert.ok(settings, "AppLayout의 TABS에 '/settings' 탭이 없다");
  const rendered = renderTabs('/settings/stats');
  assert.equal(rendered.length, tabs.length, `/settings/stats: 탭이 ${rendered.length}개만 그려졌다`);
  for (const tab of rendered) {
    if (tab.label === settings.label) assert.ok(tab.current, `/settings/stats: ${settings.label} 탭에 aria-current="page"가 없다`);
    else assert.ok(!tab.current, `/settings/stats: ${tab.label} 탭도 aria-current="page"다`);
  }
});

test('옛 주소 /stats는 /settings/stats로 넘기고 뒤로 가기 기록에 남기지 않는다', () => {
  const old = redirects.find((r) => r.path === '/stats');
  assert.ok(old, 'router.tsx에 /stats를 <Navigate>로 넘기는 경로가 없다: 옛 주소(책갈피 등)가 첫 화면으로 떨어진다');
  assert.equal(old.to, '/settings/stats', `/stats가 /settings/stats가 아니라 ${old.to}로 넘어간다`);
  assert.ok(old.replace, '/stats 넘김에 replace가 없다: 뒤로 가기를 누르면 /stats로 돌아가 다시 넘어온다');
});
