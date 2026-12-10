// 레시피 화면의 요리하기 단추 이름은 '이 요리 만들었어요' 한 마디로 둔다 (B6976).
// 예전 이름 '이 요리 만들었어요 (냉장고에서 재료 빼기)'는 320px 폭에서 두 줄로 깨졌다.
// '냉장고에서 재료를 뺀다'는 설명은 단추를 누르면 열리는 요리하기 카드(CookPanel)의 맨 위 글이 맡는다.
// 화면 소스를 정적으로 읽어 검사한다. 새 의존성 없이 Node 내장 시험 도구만 쓴다: `npm test`
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const read = (path) => readFileSync(new URL(path, import.meta.url), 'utf8');
/** 주석을 지운 소스: {/* … *\/} · /* … *\/ · 줄 주석 (주석 속 글이 검사에 섞이지 않게) */
const code = (src) => src.replace(/\{\s*\/\*[\s\S]*?\*\/\s*\}/g, '').replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
const recipeSrc = code(read('../src/pages/RecipePage.tsx'));
const cookPanelSrc = code(read('../src/components/CookPanel.tsx'));

const LABEL = '이 요리 만들었어요';

/** 요리하기 카드를 여는 단추: 여는 태그와 단추 안의 글. */
function cookButton() {
  const m = /<button\b([^>]*onClick=\{\(\)\s*=>\s*setCooking\(true\)\}[^>]*)>([\s\S]*?)<\/button>/.exec(recipeSrc);
  assert.ok(m, '레시피 화면에서 요리하기 카드를 여는 단추(setCooking(true))를 찾지 못했다');
  return { attrs: m[1], text: m[2].replace(/\s+/g, ' ').trim() };
}

test(`레시피 화면: 요리하기 단추 이름은 '${LABEL}' 한 마디다 (320px에서 한 줄)`, () => {
  const { text } = cookButton();
  assert.equal(text, LABEL, `요리하기 단추 이름이 '${text}'다: 길어지면 320px에서 두 줄로 깨진다`);
  assert.doesNotMatch(text, /[()（）]/, '요리하기 단추 안에 괄호 설명이 있다: 설명은 요리하기 카드에 둔다');
});

test('레시피 화면: 요리하기 단추의 접근성 이름이 보이는 이름과 같다', () => {
  const { attrs } = cookButton();
  const aria = /aria-label=(?:"([^"]*)"|'([^']*)'|\{['"`]([^'"`]*)['"`]\})/.exec(attrs);
  if (aria) assert.equal(aria[1] ?? aria[2] ?? aria[3], LABEL, '요리하기 단추의 aria-label이 보이는 이름과 다르다');
  assert.doesNotMatch(attrs, /aria-labelledby/, '요리하기 단추가 다른 글을 이름으로 가져온다');
});

test('요리하기 카드: 재료 목록 위에 냉장고에서 재료를 뺀다는 설명이 있다', () => {
  // 완료 뒤 카드의 '냉장고에서 뺐어요'가 아니라, 확인하기 전 카드(제목 '요리하기' ~ 재료 목록) 안에 있어야 한다
  const start = cookPanelSrc.search(/<h2>\s*요리하기/);
  assert.ok(start >= 0, "요리하기 카드의 제목 '요리하기'를 찾지 못했다");
  const end = cookPanelSrc.indexOf('cook-steps', start);
  assert.ok(end > start, '요리하기 카드의 재료 목록(.cook-steps)을 찾지 못했다');
  const top = cookPanelSrc.slice(start, end);
  const notes = [...top.matchAll(/<p\b[^>]*>([^<]*)<\/p>/g)].map((m) => m[1]);
  assert.ok(
    notes.some((t) => /냉장고에서[^.]*빼/.test(t)),
    `요리하기 카드의 제목과 재료 목록 사이에 '냉장고에서 … 빼요' 설명이 없다: 단추 이름에서 뺀 설명이 사라진다 (글: ${JSON.stringify(notes)})`,
  );
});
