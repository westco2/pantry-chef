// 작은 단추 · 링크는 보이는 크기를 그대로 두고, 누르는 자리만 44×44px 이상으로 넓힌다 (B6238).
// 투명한 ::after를 가운데 기준으로 넓히는 방식: inset: min(0px, calc(50% - 22px))는 44px보다 작은 방향으로만 (44 - 크기) / 2씩 나간다.
// 나란히 놓인 것(묶음 줄의 사용 · 버리기, 버리는 이유 칩, 알레르기 칩의 ×)은 넓힌 자리가 겹치지 않게 줄 사이 간격을 함께 검사한다.
// src/index.css와 화면 소스를 정적으로 읽는다. 새 의존성 없이 Node 내장 시험 도구만 쓴다: `npm test`
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseRules } from './css-rules.mjs';

const read = (path) => readFileSync(new URL(path, import.meta.url), 'utf8');
const rules = parseRules(read('../src/index.css'));
const pantryPage = read('../src/pages/PantryPage.tsx');
const settingsPage = read('../src/pages/SettingsPage.tsx');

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

// 누름 영역을 넓힌 것과, 그것이 쓰이는 화면 소스 (클래스 이름이 바뀌면 선택자가 닿지 않는다)
const TARGETS = [
  { selector: '.back', what: '뒤로가기 링크', files: ['ReceiptPage', 'RecipePage', 'RecipeMakingPage', 'SuggestPage', 'StatsPage'], mark: /className="back"/ },
  { selector: '.expiry-close', what: '유통기한 알림 닫기', files: ['PantryPage'], mark: /className="ghost expiry-close"/ },
  { selector: '.lot-action', what: '묶음 사용 · 버리기, 기록 취소', files: ['PantryPage'], mark: /className="ghost lot-action( use)?"/ },
  { selector: '.chip-button', what: '버리는 이유 칩', files: ['PantryPage'], mark: /"chip-button"/ },
  { selector: '.pref-chip button', what: '알레르기 · 기피 칩의 ×', files: ['SettingsPage'], mark: /className=\{'chip pref-chip '/ },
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
