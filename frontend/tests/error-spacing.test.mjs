// 오류 글은 목록 · 이웃 묶음과 같은 .stack 안에 두어 묶음 간격 12px로 떨어지게 한다 (B6871, 규칙은 B6239).
// 예전에는 장보기 · AI 추천 화면의 오류 글(<p className="error">)이 .stack 밖에 맨몸으로 놓여 목록 바로 위 · 아래에 0px로 붙었고,
// 장보기 '살 것 추가'의 오류 글은 줄바꿈 없는 입력 줄(.row) 안에 있어 추가 단추 옆으로 끼어들었다.
// 기록 화면의 'AI 모델' 묶음은 모델 기록(/api/ai/stats)을 못 불러와도 오류 글 없이 처리 시간 설명만 보였다 (B7453).
// 오류가 없을 때 배치는 그대로여야 한다: 빈 목록(<ul>)이 .stack 안에 남으면 보이지 않는 12px가 생기고,
// .stack 안의 묶음이 자기 위 · 아래 margin을 가지면 간격이 24px(두 배)가 된다.
// 화면 소스와 src/index.css를 정적으로 읽어 검사한다. 새 의존성 없이 Node 내장 시험 도구만 쓴다: `npm test`
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseRules, splitTopLevel } from './css-rules.mjs';

const read = (path) => readFileSync(new URL(path, import.meta.url), 'utf8');
/** 주석을 지운 소스: {/* … *\/} · /* … *\/ · 줄 주석 (주석 속 글이 태그로 읽히지 않게) */
const code = (src) => src.replace(/\{\s*\/\*[\s\S]*?\*\/\s*\}/g, '').replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
const shoppingSrc = code(read('../src/pages/ShoppingPage.tsx'));
const suggestSrc = code(read('../src/pages/SuggestPage.tsx'));
const jobProgressSrc = code(read('../src/components/JobProgress.tsx'));
const statsSrc = code(read('../src/pages/StatsPage.tsx'));
const rules = parseRules(read('../src/index.css'));

const GAP = '12px'; // 묶음 사이 간격 (.stack의 gap)

const norm = (s) => s.replace(/\s+/g, ' ').trim();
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
const isError = (tag) => tag.name === 'p' && classesOf(tag).includes('error');

/** src 안에서 className에 stack이 있는 모든 요소 (div · form · section 무엇이든). */
const stacksIn = (src) =>
  [...src.matchAll(/<[a-z]+\b/g)]
    .map((m) => readTag(src, m.index))
    .filter((t) => !t.closing && classesOf(t).includes('stack'))
    .map((t) => elementAt(src, t.start));

const childHas = (text) => (child) => child.raw.includes(text) || child.inner.includes(text);

const shoppingBody = functionBody(shoppingSrc, 'ShoppingPage');
const addItemBody = functionBody(shoppingSrc, 'AddItem');
const suggestBody = functionBody(suggestSrc, 'SuggestPage');
const statsBody = functionBody(statsSrc, 'StatsPage');

/** 장보기: 오류 글 · 살 것 목록이 함께 놓인 .stack */
const shoppingStack = () => stacksIn(shoppingBody).find((s) => s.children.some(childHas('toBuy.map')));
/** 장보기: '살 것 추가' 오류 글이 바로 아래 자식인 .stack */
const addItemStack = () => stacksIn(addItemBody).find((s) => s.children.some(isError));
/** AI 추천: 오류 글 · 기다림 카드 · 요리 목록이 함께 놓인 .stack */
const suggestStack = () => stacksIn(suggestBody).find((s) => s.children.some(isError));
/** 기록: 처리 시간 설명 · 모델 표가 함께 놓인 .stack ('AI 모델' 묶음) */
const isLatencyNote = childHas('처리 시간은');
const statsModelStack = () => stacksIn(statsBody).find((s) => s.children.some(isLatencyNote));

test('장보기: 목록 오류 · 체크/삭제 오류 글이 살 것 목록과 같은 .stack의 바로 아래 자식이다', () => {
  const stack = shoppingStack();
  assert.ok(stack, '살 것 목록(toBuy)이 .stack의 바로 아래 자식이 아니다: 오류 글이 목록에 0px로 붙는다');
  assert.ok(stack.children.some((c) => isError(c) && childHas('list.error')(c)), '목록을 못 불러온 오류 글(list.error)이 목록과 같은 .stack 안에 없다');
  assert.ok(
    stack.children.some((c) => isError(c) && childHas('toggle.error')(c) && childHas('remove.error')(c)),
    '체크 · 삭제 오류 글(toggle.error · remove.error)이 목록과 같은 .stack 안에 없다',
  );
  // 산 것 머리줄은 h2의 위 여백(20px)으로 떨어진다. .stack 안에 넣으면 12px가 더해져 오류가 없을 때 배치가 바뀐다
  assert.ok(!stack.inner.includes('산 것'), "'산 것' 묶음이 .stack 안에 있다: 오류가 없을 때도 머리줄이 12px 내려간다");
});

test('장보기: 살 것 목록은 살 것이 있을 때만 그린다 (빈 목록이 .stack에 12px 자리를 남기지 않게)', () => {
  const stack = shoppingStack();
  assert.ok(stack, '살 것 목록(toBuy)이 .stack의 바로 아래 자식이 아니다');
  assert.match(
    stack.inner,
    /\{\s*toBuy\.length\s*>\s*0\s*&&\s*\(?\s*<ul\b/,
    '살 것 목록(<ul>)을 늘 그린다: 불러오는 중 · 빈 목록 글 아래에 보이지 않는 12px가 생긴다',
  );
});

test("장보기: '살 것 추가' 오류 글은 입력 줄 옆이 아니라 아래에, 입력 줄과 같은 .stack 안에 있다", () => {
  const stack = addItemStack();
  assert.ok(stack, "'살 것 추가' 오류 글(add.error)이 .stack의 바로 아래 자식이 아니다: 줄바꿈 없는 입력 줄 안에서 추가 단추 옆으로 끼어든다");
  const row = stack.children.find(childHas('<input'));
  assert.ok(row && classesOf(row).includes('row'), '입력칸 · 추가 단추가 오류 글과 같은 .stack 안의 한 줄(.row)이 아니다');
  assert.ok(!stack.children.some((c) => c.name === 'input' || c.name === 'button'), '입력칸 · 추가 단추가 .stack에 따로 놓여 세로로 쌓인다');
});

test('AI 추천: 오류 글 셋이 기다림 카드 · 요리 목록과 같은 .stack의 바로 아래 자식이다', () => {
  const stack = suggestStack();
  assert.ok(stack, 'AI 추천 화면의 오류 글이 .stack의 바로 아래 자식이 아니다: 기다림 카드 · 요리 목록에 0px로 붙는다');
  const expected = [
    ['작업을 못 불러온 오류(job.error)', (c) => isError(c) && childHas('errorMessage(job.error)')(c)],
    ["추천 실패 글('추천을 받지 못했어요')", (c) => isError(c) && childHas('추천을 받지 못했어요')(c)],
    ['레시피 찾기 오류(lookup.error)', (c) => isError(c) && childHas('lookup.error')(c)],
    ['기다림 카드(JobProgress)', (c) => c.name === 'JobProgress'],
    ['요리 목록(ul.list)', (c) => c.name === 'ul' && classesOf(c).includes('list')],
  ];
  for (const [what, has] of expected) assert.ok(stack.children.some(has), `${what}이(가) AI 추천 화면 .stack의 바로 아래 자식이 아니다`);
});

test('AI 추천: .stack 안의 묶음은 모두 조건부라 오류가 없을 때 빈 자리가 생기지 않는다', () => {
  const stack = suggestStack();
  assert.ok(stack, 'AI 추천 화면의 .stack을 찾지 못했다');
  let prevEnd = readTag(suggestBody, stack.start).end;
  for (const child of stack.children) {
    const before = suggestBody.slice(prevEnd, child.start);
    assert.match(before, /&&\s*\(?\s*$/, `${child.raw}는 늘 그려져 다른 묶음이 없을 때도 12px 자리를 차지한다`);
    prevEnd = child.end;
  }
});

test('기록: AI 모델 기록 오류 글(ai.error)이 처리 시간 설명과 같은 .stack 안, 설명 바로 뒤에 있다', () => {
  const stack = statsModelStack();
  assert.ok(stack, "처리 시간 설명이 .stack의 바로 아래 자식이 아니다: 'AI 모델' 묶음을 찾지 못했다");
  const note = stack.children.findIndex(isLatencyNote);
  const error = stack.children.findIndex((c) => isError(c) && childHas('errorMessage(ai.error)')(c));
  assert.ok(error >= 0, '모델 기록을 못 불러온 오류 글(ai.error)이 처리 시간 설명과 같은 .stack 안에 없다: 오류가 나도 설명만 보인다');
  assert.equal(error, note + 1, `오류 글이 처리 시간 설명 바로 뒤가 아니라 .stack의 ${error + 1}번째 자식이다 (설명은 ${note + 1}번째)`);
  // 오류가 없을 때(설명 → 표)는 전과 같아야 한다: 늘 그리는 오류 글은 빈 <p>로 12px 자리를 하나 더 차지한다
  const before = statsBody.slice(stack.children[note].end, stack.children[error].start);
  assert.match(before, /\{\s*ai\.error\s*&&\s*\(?\s*$/, '오류 글을 ai.error가 있을 때만 그리지 않는다: 오류가 없을 때도 설명 아래에 12px 자리가 생긴다');
});

test('.stack은 세로 flex이고 묶음 사이를 gap 12px로 준다', () => {
  const stack = declsOf('.stack');
  assert.equal(lastValue(stack, 'display'), 'flex', '.stack이 flex가 아니라 gap이 먹지 않는다');
  assert.equal(lastValue(stack, 'flex-direction'), 'column', '.stack이 세로로 쌓지 않는다');
  const gap = lastValue(stack, 'row-gap') ?? lastValue(stack, 'gap');
  assert.equal(gap && splitTopLevel(gap, ' ')[0], GAP, `.stack의 세로 간격이 ${GAP}가 아니다: ${gap}`);
});

// ---- 위 · 아래 margin: .stack 안이면 gap과 겹쳐 두 배, .stack 밖의 이웃과는 같은 12px여야 한다 ----

/** 컴포넌트 이름 → 그 컴포넌트가 그리는 맨 바깥 태그들 (return 이 여럿이면 모두). */
function rootTagsOf(src, name) {
  const body = functionBody(src, name);
  return [...body.matchAll(/return \(\s*</g)].map((m) => readTag(body, m.index + m[0].length - 1));
}
const COMPONENTS = {
  JobProgress: () => rootTagsOf(jobProgressSrc, 'JobProgress'),
  AddItem: () => rootTagsOf(shoppingSrc, 'AddItem'),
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
/** 선언 하나가 주는 [위, 아래] margin. 위 · 아래를 건드리지 않는 선언이면 null. */
function verticalMargins({ prop, value }) {
  const t = splitTopLevel(value, ' ');
  if (prop === 'margin') return [t[0], t[2] ?? t[0]];
  if (prop === 'margin-block') return [t[0], t[1] ?? t[0]];
  if (prop === 'margin-top' || prop === 'margin-block-start') return [value, undefined];
  if (prop === 'margin-bottom' || prop === 'margin-block-end') return [undefined, value];
  return null;
}
/** 태그 · 클래스에 걸리는 규칙들을 차례로 적용한 아래 margin (없으면 0). */
function bottomMargin(el) {
  let bottom = '0';
  for (const rule of rules) {
    if (!rule.selectors.some((s) => compoundMatches(s, el))) continue;
    for (const d of rule.decls) bottom = verticalMargins(d)?.[1] ?? bottom;
  }
  return bottom;
}

test('오류 글이 놓인 .stack 바로 아래 묶음에는 위 · 아래 margin이 없다 (gap과 겹쳐 간격이 두 배가 되지 않는다)', () => {
  const groups = [
    ['장보기 목록', shoppingStack()],
    ['장보기 살 것 추가', addItemStack()],
    ['AI 추천', suggestStack()],
    ['기록 AI 모델', statsModelStack()],
  ];
  const bad = [];
  for (const [where, stack] of groups) {
    assert.ok(stack, `${where}의 .stack을 찾지 못했다`);
    if (/\bstyle=/.test(stack.raw)) bad.push(`${where} ${stack.raw}: .stack에 인라인 style (새 간격 값)`);
    for (const el of stack.children.flatMap(rendered)) {
      if (/\bmargin(Top|Bottom|Block)?\b\s*:/.test(el.style)) bad.push(`${where} ${el.raw}: 인라인 style에 margin`);
      for (const rule of rules) {
        const hit = rule.selectors.find((s) => compoundMatches(s, el));
        if (!hit) continue;
        for (const d of rule.decls) {
          if ((verticalMargins(d) ?? []).some((v) => v !== undefined && !isZero(v))) {
            bad.push(`${where} <${el.tag} class="${el.classes.join(' ')}">: ${hit} { ${d.prop}: ${d.value} }`);
          }
        }
      }
    }
  }
  assert.deepEqual(bad, [], `.stack 안의 묶음이 자기 margin을 가져 간격이 ${GAP}보다 커진다:\n${bad.join('\n')}`);
});

test("장보기: '살 것 추가' 묶음과 아래 목록 · 오류 글 사이도 .stack 간격과 같은 12px다", () => {
  const roots = COMPONENTS.AddItem().flatMap(rendered);
  assert.equal(roots.length, 1, 'AddItem의 맨 바깥 태그가 하나가 아니다');
  const [form] = roots;
  assert.ok(form.classes.includes('stack'), `AddItem의 맨 바깥(${form.raw})이 .stack이 아니라 오류 글이 입력 줄 옆으로 끼어든다`);
  assert.equal(bottomMargin(form), GAP, `'살 것 추가' 묶음의 아래 간격이 ${GAP}가 아니다: ${bottomMargin(form)}`);
  // AddItem이 목록의 .stack 안에 들어가면 자기 아래 margin과 gap이 겹쳐 24px가 된다 (위 margin 검사가 잡는다)
  assert.ok(!shoppingStack()?.children.some((c) => c.name === 'AddItem'), "'살 것 추가'가 목록의 .stack 안에 있어 간격이 두 배가 된다");
});
