// 테스트가 함께 쓰는 작은 CSS 읽개. 새 의존성 없이 src/index.css를 규칙 목록으로 편다.
// (이 파일은 *.test.mjs가 아니라 `npm test`가 따로 돌리지 않는다.)

/**
 * CSS를 { selectors, decls, media } 규칙 목록으로 편다.
 * @media · @supports · @layer · @container 안도 펼치고, 감싼 머리말을 media에 바깥부터 차례로 담는다. @keyframes 등은 건너뛴다.
 */
export function parseRules(source) {
  const text = source.replace(/\/\*[\s\S]*?\*\//g, '');
  const rules = [];
  let i = 0;
  const walk = (end, media) => {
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
          walk(close, [...media, prelude.replace(/\s+/g, ' ')]);
        }
      } else {
        rules.push({ selectors: splitTopLevel(prelude, ','), decls: parseDecls(text.slice(open + 1, close)), media });
      }
      i = close + 1;
    }
  };
  walk(text.length, []);
  return rules;
}

/** 괄호 · 대괄호 · 따옴표 밖의 구분자로만 자른다 (url(...)의 ; · :is(a, b)의 , 보호). */
export function splitTopLevel(s, sep) {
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

export function parseDecls(body) {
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
