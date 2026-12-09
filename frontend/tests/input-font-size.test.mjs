// iOS Safari는 글자가 16px보다 작은 입력칸에 초점이 가면 화면을 자동 확대한다 (B5983).
// src/index.css를 읽어 입력칸(input · select · textarea)의 글자가 16px 이상인지 정적으로 검사한다.
// 새 의존성 없이 Node 내장 시험 도구만 쓴다: `npm test`
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const MIN_PX = 16;
const ROOT_PX = 16; // :root { font-size: 16px }
const FIELDS = ['input', 'select', 'textarea'];
// 글자가 없는 입력칸은 확대와 상관없다
const NO_TEXT_TYPES = ['checkbox', 'radio', 'range', 'color'];

const css = readFileSync(new URL('../src/index.css', import.meta.url), 'utf8');

/** CSS를 { selectors, decls } 규칙 목록으로 편다. @media · @supports 안도 펼치고, @keyframes 등은 건너뛴다. */
function parseRules(source) {
  const text = source.replace(/\/\*[\s\S]*?\*\//g, '');
  const rules = [];
  let i = 0;
  const walk = (end) => {
    while (i < end) {
      const open = text.indexOf('{', i);
      if (open < 0 || open >= end) return;
      const prelude = text.slice(i, open).trim();
      let depth = 1;
      let j = open + 1;
      while (j < end && depth > 0) {
        if (text[j] === '{') depth++;
        else if (text[j] === '}') depth--;
        j++;
      }
      const close = j - 1;
      if (prelude.startsWith('@')) {
        if (/^@(media|supports|layer|container)\b/.test(prelude)) {
          i = open + 1;
          walk(close);
        }
      } else {
        rules.push({ selectors: splitTopLevel(prelude, ','), decls: parseDecls(text.slice(open + 1, close)) });
      }
      i = close + 1;
    }
  };
  walk(text.length);
  return rules;
}

/** 괄호 · 대괄호 · 따옴표 밖의 구분자로만 자른다 (url(...)의 ; · :is(a, b)의 , 보호). */
function splitTopLevel(s, sep) {
  const parts = [];
  let depth = 0;
  let quote = null;
  let start = 0;
  for (let k = 0; k < s.length; k++) {
    const c = s[k];
    if (quote) {
      if (c === quote) quote = null;
    } else if (c === '"' || c === "'") quote = c;
    else if (c === '(' || c === '[') depth++;
    else if (c === ')' || c === ']') depth--;
    else if (c === sep && depth === 0) {
      parts.push(s.slice(start, k).trim());
      start = k + 1;
    }
  }
  parts.push(s.slice(start).trim());
  return parts.filter(Boolean);
}

function parseDecls(body) {
  return splitTopLevel(body, ';')
    .map((d) => {
      const colon = d.indexOf(':');
      if (colon < 0) return null;
      return {
        prop: d.slice(0, colon).trim().toLowerCase(),
        value: d.slice(colon + 1).replace(/!important/i, '').trim(),
      };
    })
    .filter(Boolean);
}

/** 선택자의 대상(마지막 복합 선택자)이 입력칸이면 그 요소 이름을, 아니면 null. */
function targetField(selector) {
  const compounds = selector.split(/\s*[>+~]\s*|\s+/).filter(Boolean);
  const subject = compounds[compounds.length - 1] ?? '';
  const m = /^(input|select|textarea)(?![\w-])/i.exec(subject);
  if (!m) return null;
  const type = /\[type\s*=\s*['"]?([\w-]+)/i.exec(subject)?.[1]?.toLowerCase();
  if (type && NO_TEXT_TYPES.includes(type)) return null;
  return m[1].toLowerCase();
}

/** 글자 크기 값을 px로. 계산할 수 없거나 부모에 기대는 값(inherit 등)은 null. em · %는 부모 16px로 본다. */
function toPx(value) {
  const v = value.trim().toLowerCase();
  const fn = /^(max|min|clamp)\((.*)\)$/.exec(v);
  if (fn) {
    const args = splitTopLevel(fn[2], ',').map(toPx);
    if (args.some((a) => a === null)) return null;
    if (fn[1] === 'max') return Math.max(...args);
    if (fn[1] === 'min') return Math.min(...args);
    return Math.max(args[0], Math.min(args[1], args[2]));
  }
  const n = /^(-?[\d.]+)(px|rem|em|%)$/.exec(v);
  if (n) {
    const num = Number(n[1]);
    return { px: num, rem: num * ROOT_PX, em: num * ROOT_PX, '%': (num / 100) * ROOT_PX }[n[2]];
  }
  if (v === 'medium') return ROOT_PX;
  return null; // inherit · unset · revert · smaller · small · var(...) 등
}

/** font 단축 속성에서 글자 크기 부분을 찾는다. 'inherit' 같은 전역 값이면 null (부모 label의 14px를 물려받는다). */
function fontShorthandPx(value) {
  for (const token of splitTopLevel(value.replace(/\s*\/\s*/g, '/'), ' ')) {
    const size = token.split('/')[0];
    if (/^(max|min|clamp)\(|^-?[\d.]+(px|rem|em|%)$|^medium$/i.test(size)) return toPx(size);
  }
  return null;
}

/** 규칙이 글자 크기를 정하면 마지막 선언 기준의 px(정할 수 없으면 null), 정하지 않으면 undefined. */
function ruleFontPx(rule) {
  let result;
  for (const { prop, value } of rule.decls) {
    if (prop === 'font-size') result = toPx(value);
    else if (prop === 'font') result = fontShorthandPx(value);
  }
  return result;
}

const rules = parseRules(css);

test('index.css를 규칙으로 읽는다', () => {
  assert.ok(rules.length > 20, `규칙이 너무 적게 읽혔다: ${rules.length}`);
});

for (const field of FIELDS) {
  test(`${field} 기본 규칙이 ${MIN_PX}px 이상 글자를 준다 (iOS 자동 확대 방지)`, () => {
    const base = rules.filter((r) => r.selectors.some((s) => s.trim().toLowerCase() === field));
    assert.ok(base.length > 0, `${field}만 겨냥하는 기본 규칙이 없다`);
    const sizes = base.map(ruleFontPx).filter((px) => px !== undefined);
    const last = sizes[sizes.length - 1];
    assert.ok(
      typeof last === 'number' && last >= MIN_PX,
      `${field}의 글자 크기가 ${MIN_PX}px 이상으로 정해지지 않았다 (계산값: ${last ?? '부모에서 물려받음'})`,
    );
  });
}

test(`입력칸을 겨냥하는 어떤 규칙도 ${MIN_PX}px보다 작거나 부모에 기대는 글자 크기를 주지 않는다`, () => {
  const bad = [];
  for (const rule of rules) {
    const hits = rule.selectors.filter((s) => targetField(s));
    if (hits.length === 0) continue;
    const px = ruleFontPx(rule);
    if (px === undefined) continue;
    if (px === null || px < MIN_PX) bad.push(`${hits.join(', ')} → ${px === null ? '계산 불가 · 물려받음' : `${px}px`}`);
  }
  assert.deepEqual(bad, [], `16px보다 작은 입력칸 글자:\n${bad.join('\n')}`);
});

test('검사 도구 자체: 작은 글자 · inherit를 잡아낸다', () => {
  const sample = parseRules(`
    label { font-size: 0.875rem; }
    input, select { font: inherit; }
    @media (max-width: 380px) { .row input[type='text'] { font-size: 14px; } }
    .check input[type='checkbox'] { font-size: 10px; }
    textarea { font: 600 0.875rem/1.4 sans-serif; font-size: max(16px, 1rem); }
  `);
  const fieldRules = sample.filter((r) => r.selectors.some((s) => targetField(s)));
  assert.deepEqual(fieldRules.map(ruleFontPx), [null, 14, 16]);
  assert.equal(targetField('.select-box'), null);
  assert.equal(targetField('input:focus'), 'input');
  assert.equal(toPx('0.95em'), 15.2);
});
