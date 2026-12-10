// 화면의 묶음(카드 · 단추) 사이 간격은 .stack 하나(gap 12px)로 준다 (B6239).
// 예전에는 설정 화면의 카드들이 .stack 밖에 맨몸으로 놓여 카드끼리 0px로 붙었고, 레시피 화면의 '이 요리 만들었어요' 단추는
// 장보기 단추의 .stack 밖에 있어 두 단추가 0px로 붙었다. 알레르기 경고 카드는 margin-bottom 12px를 따로 가져
// .stack 안에 넣으면 간격이 24px(두 배)가 된다.
// 기록 화면도 기간 글과 타일, 처리 시간 설명과 모델 표가 .stack 밖에 맨몸으로 놓여 0px로 붙었다 (B6870).
// 화면 소스와 src/index.css를 정적으로 읽어 검사한다. 새 의존성 없이 Node 내장 시험 도구만 쓴다: `npm test`
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseRules, splitTopLevel } from './css-rules.mjs';

const read = (path) => readFileSync(new URL(path, import.meta.url), 'utf8');
/** 주석을 지운 소스: {/* … *\/} · /* … *\/ · 줄 주석 (주석 속 글이 태그로 읽히지 않게) */
const code = (src) => src.replace(/\{\s*\/\*[\s\S]*?\*\/\s*\}/g, '').replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
const settingsSrc = code(read('../src/pages/SettingsPage.tsx'));
const recipeSrc = code(read('../src/pages/RecipePage.tsx'));
const cookPanelSrc = code(read('../src/components/CookPanel.tsx'));
const statsSrc = code(read('../src/pages/StatsPage.tsx'));
const rules = parseRules(read('../src/index.css'));

const GAP = '12px'; // 묶음 사이 간격 (.stack의 gap)

const norm = (s) => s.replace(/\s+/g, ' ').trim();
/** 선택자를 정확히 겨냥하는 규칙들의 선언을 순서대로 (모든 @media 포함). */
const declsOf = (selector) => rules.filter((r) => r.selectors.some((s) => norm(s) === selector)).flatMap((r) => r.decls);
const lastValue = (decls, prop) => decls.filter((d) => d.prop === prop).at(-1)?.value;

/** 함수 하나의 본문 (다음 최상위 function 앞까지). */
function functionBody(src, name) {
  const start = src.search(new RegExp(`function ${name}\\b`));
  assert.ok(start >= 0, `function ${name}을 찾지 못했다`);
  const next = src.indexOf('\nfunction ', start + 1);
  return src.slice(start, next < 0 ? src.length : next);
}

// ---- 아주 작은 JSX 읽개: 태그를 차례로 읽어 요소 하나의 바로 아래 자식만 고른다 ----

/** src[i]의 '<'에서 시작하는 태그 하나. 속성의 {…} · 따옴표 안의 '>'(=> 등)는 건너뛴다. */
function readTag(src, i) {
  let brace = 0;
  let quote = null;
  let j = i + 1;
  for (; j < src.length; j++) {
    const c = src[j];
    if (quote) {
      if (c === quote) quote = null;
    } else if (c === '"' || c === "'" || c === '`') quote = c;
    else if (c === '{') brace++;
    else if (c === '}') brace--;
    else if (c === '>' && brace === 0) break;
  }
  const raw = src.slice(i, j + 1);
  return {
    raw,
    start: i,
    end: j + 1,
    name: /^<\/?\s*([A-Za-z][\w.]*)?/.exec(raw)[1] ?? '', // '' = 조각(<>)
    closing: raw.startsWith('</'),
    selfClosing: /\/\s*>$/.test(raw),
  };
}

/** start의 여는 태그부터 짝이 맞는 닫는 태그까지. 바로 아래 자식(조각 <>는 투명하게 본다)과 안쪽 글을 함께 준다. */
function elementAt(src, start) {
  const open = readTag(src, start);
  const el = { ...open, children: [], inner: '' };
  if (open.selfClosing) return el;
  let depth = 1;
  let i = open.end;
  while (i < src.length) {
    const lt = src.slice(i).search(/<[A-Za-z/>]/);
    assert.ok(lt >= 0, `${open.raw}의 닫는 태그를 찾지 못했다`);
    const tag = readTag(src, i + lt);
    i = tag.end;
    if (tag.name === '') continue; // <> · </>
    if (tag.closing) {
      depth--;
      if (depth === 0) {
        el.inner = src.slice(open.end, tag.start);
        el.end = tag.end;
        return el;
      }
    } else {
      if (depth === 1) el.children.push(tag.selfClosing ? { ...tag, inner: '' } : elementAt(src, tag.start));
      if (!tag.selfClosing) depth++;
    }
  }
  assert.fail(`${open.raw}의 닫는 태그를 찾지 못했다`);
}

const classesOf = (tag) => (/className="([^"]*)"/.exec(tag.raw)?.[1] ?? '').split(/\s+/).filter(Boolean);
const isStack = (tag) => tag.name === 'div' && classesOf(tag).includes('stack');

/** src 안의 모든 <div className="… stack …"> 요소. */
const stacksIn = (src) =>
  [...src.matchAll(/<div\b/g)].map((m) => readTag(src, m.index)).filter(isStack).map((t) => elementAt(src, t.start));

/** 글(또는 태그 이름)을 품은 바로 아래 자식을 가진 .stack 하나. */
function stackWithChild(stacks, has) {
  return stacks.find((s) => s.children.some(has));
}
const childHas = (text) => (child) => child.raw.includes(text) || child.inner.includes(text);

// 화면마다 묶음이 놓여야 할 .stack과 그 바로 아래 자식
const settingsBody = functionBody(settingsSrc, 'SettingsPage');
const recipeBody = functionBody(recipeSrc, 'RecipePage');
const statsBody = functionBody(statsSrc, 'StatsPage');

// 기록 화면의 두 묶음: 기간 글 + 타일, 처리 시간 설명 + (빈 글 또는) 모델 표
const isPeriod = childHas('stats.data.from');
const isTiles = (c) => classesOf(c).includes('tiles');
const isLatencyNote = childHas('처리 시간은');
const isModelEmpty = childHas('아직 기록이 없어요');
const isModelTable = (c) => classesOf(c).includes('table-wrap');

test('설정 화면: 제목 아래 카드 5개가 모두 한 .stack의 바로 아래 자식이다', () => {
  const title = settingsBody.indexOf('<h1>설정</h1>');
  assert.ok(title >= 0, '설정 화면에서 <h1>설정</h1>을 찾지 못했다');
  const after = settingsBody.slice(title + '<h1>설정</h1>'.length);
  const first = after.search(/<[A-Za-z]/);
  assert.ok(first >= 0, '설정 제목 아래에 아무것도 없다');
  const top = readTag(after, first);
  assert.ok(isStack(top), `설정 제목 바로 아래가 .stack이 아니라 ${top.raw}다: 카드끼리 간격 없이 붙는다`);
  const stack = elementAt(after, first);
  assert.match(after.slice(stack.end), /^\s*<\/>/, '설정 화면의 .stack 뒤에 .stack 밖의 묶음이 더 있다');

  const expected = [
    ['가구 카드(초대 코드)', childHas('초대 코드')],
    ['기록 줄(/settings/stats)', (c) => c.name === 'Link' && /to="\/settings\/stats"/.test(c.raw)],
    ['알레르기 · 기피 카드', (c) => c.name === 'PreferencesCard'],
    ['AI 모델 카드', (c) => c.name === 'AiSettingsCard'],
    ['로그아웃 카드', childHas('로그아웃')],
  ];
  for (const [what, has] of expected) assert.ok(stack.children.some(has), `${what}이(가) 설정 화면 .stack의 바로 아래 자식이 아니다`);
  assert.equal(stack.children.length, expected.length, `설정 화면 .stack의 자식이 ${stack.children.length}개다: ${stack.children.map((c) => c.name).join(', ')}`);
});

test('레시피 화면: 장보기 단추와 요리하기 단추가 같은 .stack의 바로 아래 자식이다', () => {
  const stacks = stacksIn(recipeBody);
  const stack = stackWithChild(stacks, childHas('사야 할 재료가 없어요'));
  assert.ok(stack, "'사야 할 재료가 없어요' 단추가 .stack의 바로 아래 자식이 아니다");
  assert.ok(
    stack.children.some(childHas('이 요리 만들었어요')),
    "'이 요리 만들었어요' 단추가 장보기 단추와 같은 .stack 안에 없다: 두 단추가 간격 없이 붙는다",
  );
  // 단추를 누르면 그 자리에 열리는 카드(장보기 담음 · 요리하기)도 같은 .stack 안에 있어야 간격이 같다
  assert.ok(stack.children.some(childHas('장보기 목록 보기')), '장보기에 담은 뒤의 카드가 같은 .stack 안에 없다');
  assert.ok(stack.children.some((c) => c.name === 'CookPanel'), '요리하기 카드(CookPanel)가 같은 .stack 안에 없다');
});

test('레시피 화면: 시간 줄 · 알레르기 경고 · 인분 카드가 한 .stack의 바로 아래 자식이다', () => {
  const stack = stackWithChild(stacksIn(recipeBody), (c) => classesOf(c).includes('alert-bad'));
  assert.ok(stack, '알레르기 경고 카드(.alert-bad)가 .stack의 바로 아래 자식이 아니다');
  assert.ok(stack.children.some((c) => classesOf(c).includes('summary-row')), '인분 카드(.summary-row)가 경고 카드와 같은 .stack 안에 없다');
  assert.ok(stack.children.some((c) => /r\.cookTimeMin/.test(c.inner)), '시간 · 난이도 줄이 경고 카드와 같은 .stack 안에 없다');
});

test('기록 화면: 기간 글과 타일이 한 .stack의 바로 아래 자식이다', () => {
  const stack = stackWithChild(stacksIn(statsBody), isTiles);
  assert.ok(stack, '타일(.tiles)이 .stack의 바로 아래 자식이 아니다');
  assert.ok(stack.children.some(isPeriod), '기간 글이 타일과 같은 .stack 안에 없다: 기간 글과 타일이 간격 없이 붙는다');
  // 두 묶음만 감싼다: 아래의 '버린 재료' 제목 · 목록까지 넣으면 제목 margin이 gap과 겹친다
  assert.equal(stack.children.length, 2, `기간 글 · 타일 .stack의 자식이 ${stack.children.length}개다: ${stack.children.map((c) => c.name).join(', ')}`);
});

test('기록 화면: 처리 시간 설명과 모델 표(또는 빈 글)가 한 .stack의 바로 아래 자식이다', () => {
  const stack = stackWithChild(stacksIn(statsBody), isModelTable);
  assert.ok(stack, '모델 표(.table-wrap)가 .stack의 바로 아래 자식이 아니다');
  assert.ok(stack.children.some(isLatencyNote), '처리 시간 설명이 모델 표와 같은 .stack 안에 없다: 설명과 표가 간격 없이 붙는다');
  assert.ok(stack.children.some(isModelEmpty), "기록이 없을 때의 '아직 기록이 없어요' 글이 표와 같은 .stack 안에 없다");
  // 넷째 자식은 모델 기록을 못 불러왔을 때의 오류 글(ai.error, B7453). 자리 · 조건은 error-spacing.test.mjs가 본다
  assert.equal(stack.children.length, 4, `처리 시간 .stack의 자식이 ${stack.children.length}개다: ${stack.children.map((c) => c.name).join(', ')}`);
});

test('기록 화면: .stack을 .stack으로 또 감싸지 않는다', () => {
  const nested = stacksIn(statsBody).filter((s) => s.children.some(isStack));
  assert.deepEqual(nested.map((s) => s.raw), [], '기록 화면에 .stack 바로 아래 .stack이 있다');
});

test('.stack은 세로 flex이고 묶음 사이를 gap 12px로 준다', () => {
  const stack = declsOf('.stack');
  assert.equal(lastValue(stack, 'display'), 'flex', '.stack이 flex가 아니라 gap이 먹지 않는다');
  assert.equal(lastValue(stack, 'flex-direction'), 'column', '.stack이 세로로 쌓지 않는다');
  const gap = lastValue(stack, 'row-gap') ?? lastValue(stack, 'gap');
  assert.equal(gap && splitTopLevel(gap, ' ')[0], GAP, `.stack의 세로 간격이 ${GAP}가 아니다: ${gap}`);
});

// ---- .stack 바로 아래 자식에 위 · 아래 margin이 있으면 gap과 겹쳐 간격이 두 배가 된다 ----

/** 컴포넌트 이름 → 그 컴포넌트가 그리는 맨 바깥 태그들 (return 이 여럿이면 모두). */
function rootTagsOf(src, name) {
  const body = functionBody(src, name);
  return [...body.matchAll(/return \(\s*</g)].map((m) => readTag(body, m.index + m[0].length - 1));
}
const COMPONENTS = {
  PreferencesCard: () => rootTagsOf(settingsSrc, 'PreferencesCard'),
  AiSettingsCard: () => rootTagsOf(settingsSrc, 'AiSettingsCard'),
  CookPanel: () => rootTagsOf(cookPanelSrc, 'CookPanel'),
};
const HTML_TAG = { Link: 'a' };

/** 자식이 실제로 그리는 { tag, classes, style } 목록. */
function rendered(child) {
  if (COMPONENTS[child.name]) {
    const roots = COMPONENTS[child.name]();
    assert.ok(roots.length > 0, `${child.name}의 맨 바깥 태그를 찾지 못했다`);
    return roots.flatMap(rendered);
  }
  assert.ok(/^[a-z]/.test(child.name) || HTML_TAG[child.name], `${child.name}이 무엇을 그리는지 모른다: COMPONENTS에 더한다`);
  return [{ tag: HTML_TAG[child.name] ?? child.name, classes: classesOf(child), style: /style=\{\{([^}]*)\}\}/.exec(child.raw)?.[1] ?? '', raw: child.raw }];
}

/** 조합 선택자(자손 · 자식 결합자 없음) 하나가 이 태그 · 클래스에 걸리는지. :hover 같은 상태는 걸리는 것으로 본다. */
function compoundMatches(selector, { tag, classes }) {
  const s = norm(selector);
  if (/[\s>+~]/.test(s) || s.includes('::')) return false;
  const bare = s.replace(/:[\w-]+(\([^)]*\))?/g, '').replace(/\[[^\]]*\]/g, '');
  const m = /^([a-z][\w-]*|\*)?((?:\.[\w-]+)*)$/i.exec(bare);
  if (!m || (!m[1] && !m[2])) return false;
  if (m[1] && m[1] !== '*' && m[1].toLowerCase() !== tag) return false;
  return m[2].split('.').filter(Boolean).every((c) => classes.includes(c));
}

const isZero = (v) => parseFloat(v) === 0;
/** 선언 하나가 주는 위 · 아래 margin 값들. */
function verticalMargins({ prop, value }) {
  const t = splitTopLevel(value, ' ');
  if (prop === 'margin') return [t[0], t[2] ?? t[0]];
  if (prop === 'margin-block') return [t[0], t[1] ?? t[0]];
  if (/^margin-(top|bottom|block-start|block-end)$/.test(prop)) return [value];
  return [];
}

test('.stack 바로 아래 묶음에는 위 · 아래 margin이 없다 (gap과 겹쳐 간격이 두 배가 되지 않는다)', () => {
  const recipeStacks = stacksIn(recipeBody);
  const groups = [
    ['설정 화면', stackWithChild(stacksIn(settingsBody), (c) => c.name === 'PreferencesCard')],
    ['레시피 화면 위쪽', stackWithChild(recipeStacks, (c) => classesOf(c).includes('alert-bad'))],
    ['레시피 화면 단추', stackWithChild(recipeStacks, childHas('사야 할 재료가 없어요'))],
    ['기록 화면 기간 · 타일', stackWithChild(stacksIn(statsBody), isTiles)],
    ['기록 화면 처리 시간 · 표', stackWithChild(stacksIn(statsBody), isModelTable)],
  ];
  const bad = [];
  for (const [where, stack] of groups) {
    assert.ok(stack, `${where}의 .stack을 찾지 못했다`);
    for (const el of stack.children.flatMap(rendered)) {
      if (/\bmargin(Top|Bottom|Block)?\b\s*:/.test(el.style)) bad.push(`${where} ${el.raw}: 인라인 style에 margin`);
      for (const rule of rules) {
        const hit = rule.selectors.find((s) => compoundMatches(s, el));
        if (!hit) continue;
        for (const d of rule.decls) {
          if (verticalMargins(d).some((v) => !isZero(v))) {
            bad.push(`${where} <${el.tag} class="${el.classes.join(' ')}">: ${hit} { ${d.prop}: ${d.value} }`);
          }
        }
      }
    }
  }
  assert.deepEqual(bad, [], `.stack 안의 묶음이 자기 margin을 가져 간격이 ${GAP}보다 커진다:\n${bad.join('\n')}`);
});

test('경고 카드(.alert-bad)는 아래 여백을 따로 갖지 않는다', () => {
  const own = rules.filter((r) => r.selectors.some((s) => /^\.(card\.)?alert-bad$|^\.alert-bad\.card$/.test(norm(s))));
  assert.ok(own.length > 0, '.alert-bad 규칙이 없다');
  const margins = own.flatMap((r) => r.decls).filter((d) => verticalMargins(d).some((v) => !isZero(v)));
  assert.deepEqual(margins.map((d) => `${d.prop}: ${d.value}`), [], '경고 카드에 위 · 아래 margin이 있어 .stack의 gap과 겹친다');
});
