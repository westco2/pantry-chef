// 작은 단추 · 링크는 보이는 크기를 그대로 두고, 누르는 자리만 44×44px 이상으로 넓힌다 (B6238, B6694, B7934).
// 투명한 ::after를 가운데 기준으로 넓히는 방식: inset: min(0px, calc(50% - 22px))는 44px보다 작은 방향으로만 (44 - 크기) / 2씩 나간다.
// 나란히 놓인 것(묶음 줄의 사용 · 버리기, 버리는 이유 칩, 알레르기 칩의 ×, 전부 / 일부만, 영수증 펼치기 줄)과
// 글자 단추 옆의 목록 · 입력 칸, 요리 탭 모델 펼치기 줄 아래의 모델 고르기 칸은 넓힌 자리가 겹치지 않게 간격을 함께 검사한다.
// src/index.css와 화면 소스를 정적으로 읽는다. 새 의존성 없이 Node 내장 시험 도구만 쓴다: `npm test`
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseRules, splitTopLevel } from './css-rules.mjs';

const read = (path) => readFileSync(new URL(path, import.meta.url), 'utf8');
const rules = parseRules(read('../src/index.css'));
const pantryPage = read('../src/pages/PantryPage.tsx');
const settingsPage = read('../src/pages/SettingsPage.tsx');
const receiptPage = read('../src/pages/ReceiptPage.tsx');
const recipesPage = read('../src/pages/RecipesPage.tsx');
const picker = read('../src/components/IngredientPicker.tsx');

const MIN = 44;
const norm = (s) => s.replace(/\s+/g, ' ').trim();
/** 선택자를 정확히 겨냥하는 규칙들의 선언을 순서대로 (모든 @media 포함). */
const declsOf = (selector) => rules.filter((r) => r.selectors.some((s) => norm(s) === selector)).flatMap((r) => r.decls);
const lastValue = (decls, prop) => decls.filter((d) => d.prop === prop).at(-1)?.value;
const px = (value, what) => {
  const n = parseFloat(value ?? 'NaN');
  assert.ok(Number.isFinite(n), `${what} 값을 읽지 못했다: ${value}`);
  return n;
};
/** 보이는 크기가 h px인 것이 44px로 넓어질 때 위 · 아래로 각각 나가는 길이 */
const reach = (h) => Math.max(0, (MIN - h) / 2);
/** min-height 없이 글줄로 높이가 정해지는 것: 글줄 높이(:root의 글자 크기 × line-height) + 위아래 여백 */
const textHeight = (selector) => {
  const root = declsOf(':root');
  const line = px(lastValue(root, 'font-size'), ':root font-size') * Number(lastValue(root, 'line-height'));
  assert.ok(Number.isFinite(line), ':root line-height를 배수로 읽지 못했다');
  const padding = (lastValue(declsOf(selector), 'padding') ?? '').split(/\s+/);
  return line + 2 * px(padding[0], `${selector} padding`);
};
/** .small 글줄 높이(.small 글자 크기 × :root line-height) + 위아래 여백(없으면 0) */
const smallTextHeight = (selector) => {
  const root = declsOf(':root');
  const rootFont = px(lastValue(root, 'font-size'), ':root font-size');
  const small = lastValue(declsOf('.small'), 'font-size') ?? '';
  const font = small.endsWith('rem') ? px(small, '.small font-size') * rootFont : px(small, '.small font-size');
  const line = font * Number(lastValue(root, 'line-height'));
  assert.ok(Number.isFinite(line), ':root line-height를 배수로 읽지 못했다');
  const padding = (lastValue(declsOf(selector), 'padding') ?? '0').split(/\s+/);
  return line + 2 * px(padding[0], `${selector} padding`);
};

// 누름 영역을 넓힌 것과, 그것이 쓰이는 화면 소스 (클래스 이름이 바뀌면 선택자가 닿지 않는다)
const TARGETS = [
  { selector: '.back', what: '뒤로가기 링크', files: ['ReceiptPage', 'RecipePage', 'RecipeMakingPage', 'SuggestPage', 'StatsPage'], mark: /className="back"/ },
  { selector: '.expiry-close', what: '유통기한 알림 닫기', files: ['PantryPage'], mark: /className="ghost expiry-close"/ },
  { selector: '.lot-action', what: '묶음 사용 · 버리기, 기록 취소', files: ['PantryPage'], mark: /className="ghost lot-action( use)?"/ },
  { selector: '.chip-button', what: '버리는 이유 칩', files: ['PantryPage'], mark: /"chip-button"/ },
  { selector: '.pref-chip button', what: '알레르기 · 기피 칩의 ×', files: ['SettingsPage'], mark: /className=\{'chip pref-chip '/ },
  // B6694
  { selector: '.segmented button', what: "버리기 · 사용의 '전부 / 일부만' 고르기", files: ['PantryPage', 'LoginPage'], mark: /className="segmented"/ },
  { selector: '.link', what: "글자 단추('새 재료로 등록', '다른 계정으로 로그인')", files: ['../components/IngredientPicker', 'HouseholdPage'], mark: /className="link"/ },
  { selector: 'details.excluded summary', what: "영수증 '냉장고에 넣지 않을 줄' 등 펼치기 줄", files: ['ReceiptPage', 'RecipePage', '../components/ComparePanel'], mark: /<details className="excluded">\s*<summary>/ },
  // B7934
  { selector: 'details.model-choice summary', what: "요리 탭 '레시피를 만들 모델' 펼치기 줄", files: ['RecipesPage'], mark: /<details className="model-choice">\s*<summary/ },
];

for (const { selector, what, files, mark } of TARGETS) {
  test(`${what}(${selector})는 누르는 자리가 ${MIN}×${MIN}px 이상이다`, () => {
    for (const file of files) assert.match(read(`../src/pages/${file}.tsx`), mark, `${file}에서 ${selector}를 찾지 못했다`);

    assert.equal(lastValue(declsOf(selector), 'position'), 'relative', `${selector}가 position: relative가 아니라 ::after가 다른 곳에 붙는다`);
    const after = declsOf(`${selector}::after`);
    const content = lastValue(after, 'content');
    assert.ok(content !== undefined && content !== 'none' && content !== 'normal', `${selector}::after에 content가 없어 누름 영역이 생기지 않는다`);
    assert.equal(lastValue(after, 'position'), 'absolute', `${selector}::after가 절대 위치가 아니라 보이는 배치를 민다`);

    // inset: min(0px, calc(50% - Npx)) → 크기 = max(자기 크기, 2N). 2N이 44 이상이어야 한다.
    const inset = lastValue(after, 'inset') ?? '';
    const m = /^min\(\s*0(?:px)?\s*,\s*calc\(\s*50%\s*-\s*([\d.]+)px\s*\)\s*\)$/.exec(inset);
    assert.ok(m, `${selector}::after의 inset이 '가운데 기준으로 ${MIN}px까지 넓히기' 모양이 아니다: ${inset}`);
    assert.ok(2 * Number(m[1]) >= MIN, `${selector}::after가 ${2 * Number(m[1])}px까지만 넓힌다`);
    const overridden = after.filter((d) => /^(top|right|bottom|left|width|height|max-width|max-height|transform)$/.test(d.prop));
    assert.deepEqual(overridden, [], `${selector}::after의 크기를 다른 선언이 덮는다`);

    // 누름 영역은 보이지 않아야 한다: 바탕 · 테두리 · 그림자가 생기면 보이는 크기가 바뀐다
    const painted = after.filter((d) => /^(background|border|box-shadow|outline)/.test(d.prop)).map((d) => `${d.prop}: ${d.value}`);
    assert.deepEqual(painted, [], `${selector}::after가 화면에 그려진다:\n${painted.join('\n')}`);
  });
}

test('냉장고 묶음 줄: 위아래 줄의 사용 · 버리기 누름 영역이 겹치지 않는다', () => {
  assert.match(pantryPage, /<ul className="lots">[\s\S]*className="lot-row"[\s\S]*className="ghost lot-action use"/, '묶음 줄 구조가 바뀌었다');
  const button = px(lastValue(declsOf('.lot-action'), 'min-height'), '.lot-action min-height');
  const gap = px(lastValue(declsOf('.lots'), 'gap'), '.lots gap');
  // 줄이 한 줄 글이면 줄 높이 = 단추 높이. 넘침은 위 · 아래 줄이 각각 reach만큼이다.
  assert.ok(gap >= 2 * reach(button), `.lots 간격 ${gap}px < ${2 * reach(button)}px: 옆 묶음의 단추를 잘못 누른다`);
});

test('버리는 이유 칩: 줄이 바뀌어도 위아래 칩의 누름 영역이 겹치지 않는다', () => {
  assert.match(pantryPage, /<div className="row">\s*\{\[\.\.\.REASONS, "기타"\]\.map/, '이유 칩이 .row 안에 바로 있지 않다');
  const chip = px(lastValue(declsOf('.chip-button'), 'min-height'), '.chip-button min-height');
  const gap = px(lastValue(declsOf('.row'), 'gap'), '.row gap');
  assert.ok(gap >= 2 * reach(chip), `.row 간격 ${gap}px < ${2 * reach(chip)}px: 위아래 이유 칩이 겹친다`);
});

test('알레르기 · 기피 칩: 줄이 바뀌어도 위아래 ×의 누름 영역이 겹치지 않는다', () => {
  assert.match(settingsPage, /className="stack pref-group">\s*<b[^>]*>[^<]*<\/b>\s*<div className="row">/, '알레르기 칩 줄이 .pref-group > .row가 아니다');
  const button = px(lastValue(declsOf('.pref-chip button'), 'min-height'), '.pref-chip button min-height');
  const padding = (lastValue(declsOf('.chip'), 'padding') ?? '').split(/\s+/);
  const chip = button + 2 * px(padding[0], '.chip padding'); // 칩 높이 = × 높이 + 위아래 여백
  const gap = px(lastValue(declsOf('.pref-group > .row'), 'row-gap'), '.pref-group > .row row-gap');
  assert.ok(gap >= 2 * reach(chip), `칩 줄 간격 ${gap}px < ${2 * reach(chip)}px: 위아래 줄의 ×가 겹친다`);
});

test("'전부 / 일부만': 넓힌 자리가 회색 틀 안에서만 위아래로 나가고, 옆 단추와 겹치지 않는다", () => {
  assert.match(pantryPage, /className="segmented" role="tablist">\s*<button[\s\S]*?<button[\s\S]*?<\/div>/, '고르기 구조가 바뀌었다');
  const button = px(lastValue(declsOf('.segmented button'), 'min-height'), '.segmented button min-height');
  const track = px((lastValue(declsOf('.segmented'), 'padding') ?? '').split(/\s+/)[0], '.segmented padding');
  assert.ok(track >= reach(button), `.segmented 여백 ${track}px < ${reach(button)}px: 넓힌 자리가 틀 밖의 칸 · 칩을 덮는다`);
  // 두 단추가 틀 폭을 나눠 가져 320px 화면에서도 110px(44px보다 넓다)라 좌우로는 나가지 않는다
  assert.equal(lastValue(declsOf('.segmented button'), 'flex'), '1', '.segmented 단추가 폭을 나눠 갖지 않으면 좌우로 넓어져 옆 단추와 겹칠 수 있다');
});

test("글자 단추 '새 재료로 등록': 위 검색 결과 · 아래 입력 칸과 누름 영역이 겹치지 않는다", () => {
  assert.match(picker, /<div className="picker">[\s\S]*className="link"/, "'새 재료로 등록'이 .picker 안에 있지 않다");
  assert.match(receiptPage, /className=\{'line[\s\S]*<IngredientPicker[\s\S]*className="line-fields"/, '영수증 줄의 재료 고르기 · 입력 칸 구조가 바뀌었다');
  const r = reach(textHeight('.link'));
  const pickerGap = px(lastValue(declsOf('.picker'), 'gap'), '.picker gap');
  const lineGap = px(lastValue(declsOf('.line'), 'gap'), '.line gap');
  assert.ok(pickerGap >= r, `.picker 간격 ${pickerGap}px < ${r}px: 검색 결과의 마지막 재료를 누르려다 새 재료로 등록한다`);
  assert.ok(lineGap >= r, `.line 간격 ${lineGap}px < ${r}px: 아래 수량 칸과 겹친다`);
});

test('영수증 펼치기 줄: 두 줄이 이어져도 위아래 누름 영역이 겹치지 않는다', () => {
  assert.match(receiptPage, /<details className="excluded">[\s\S]*<\/details>[\s\S]*<details className="excluded">/, '펼치기 줄 두 개의 구조가 바뀌었다');
  const r = reach(textHeight('details.excluded summary'));
  const margin = px((lastValue(declsOf('details.excluded'), 'margin') ?? '').split(/\s+/)[0], 'details.excluded margin');
  // 위아래 margin은 겹쳐 한 번만 들어간다
  assert.ok(margin >= 2 * r, `펼치기 줄 사이 ${margin}px < ${2 * r}px: 위아래 줄이 겹친다`);
});

test("요리 탭 '레시피를 만들 모델' 펼치기 줄: 접어도 펼쳐도 이웃의 누름 영역과 겹치지 않는다", () => {
  // .stack 안에 안내 글(누르는 곳 아님) → 펼치기 줄 → (펼치면) 모델 고르기 칸 → '레시피 찾기'가 차례로 놓인다
  assert.match(
    recipesPage,
    /<form\s+className="card stack"[\s\S]*<p className="muted small">[^<]*<\/p>\s*<details className="model-choice">\s*<summary className="small muted">[^<]*<\/summary>\s*<ModelSelect[^>]*\/>\s*<\/details>[\s\S]*type="submit"/,
    '요리 탭 모델 펼치기 줄의 구조가 바뀌었다',
  );
  const h = smallTextHeight('details.model-choice summary');
  const gap = px(lastValue(declsOf('.stack'), 'gap'), '.stack gap');

  // 접었을 때: 가운데 기준으로 위아래 reach씩. 위 안내 글 · 아래 '레시피 찾기'(또는 오류 글)와 .stack 간격만큼 떨어져 있다.
  assert.ok(gap >= reach(h), `.stack 간격 ${gap}px < ${reach(h)}px: 접힌 펼치기 줄이 '레시피 찾기'와 겹친다`);

  // 펼쳤을 때: 모델 고르기 칸이 간격 없이 바로 아래라 아래로는 나가지 않고, 위로만 (44 - 높이) 나간다
  const open = declsOf('details.model-choice[open] summary::after');
  const [top, side, bottom, ...rest] = splitTopLevel(lastValue(open, 'inset') ?? '', ' ');
  assert.deepEqual(rest, [], '펼친 뒤 inset은 위 · 좌우 · 아래 세 값이어야 한다');
  assert.match(bottom ?? '', /^0(px)?$/, `펼친 뒤 아래로 ${bottom} 나가 모델 고르기 칸을 덮는다`);
  const m = /^min\(\s*0(?:px)?\s*,\s*calc\(\s*100%\s*-\s*([\d.]+)px\s*\)\s*\)$/.exec(top ?? '');
  assert.ok(m, `펼친 뒤 위쪽 inset이 '${MIN}px에 모자라는 만큼 위로' 모양이 아니다: ${top}`);
  const target = Number(m[1]);
  assert.ok(target >= MIN, `펼친 뒤 누르는 자리가 ${target}px까지만 넓어진다`);
  assert.match(side ?? '', /^min\(\s*0(?:px)?\s*,\s*calc\(\s*50%\s*-\s*22px\s*\)\s*\)$/, `펼친 뒤 좌우 inset이 접었을 때와 다르다: ${side}`);
  const up = Math.max(0, target - h);
  // 위로는 간격 · 안내 글(한 줄 이상) · 간격을 지나야 입력 칸이다. 안내 글은 덮어도 되지만 입력 칸에는 닿지 않아야 한다.
  assert.ok(up <= 2 * gap + h, `펼친 뒤 위로 ${up}px 나가 '무엇을 만들까요?' 입력 칸까지 덮는다`);
});
