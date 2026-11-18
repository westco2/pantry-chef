-- 자주 쓰는 재료와 별칭. 별칭은 소문자 · 공백 제거 형태로 저장한다 (IngredientNames.normalize와 같은 규칙).
INSERT INTO ingredient (canonical_name, category, unit_type, default_shelf_life_days) VALUES
    ('대파',     '채소',   'COUNT',  7),
    ('양파',     '채소',   'COUNT',  30),
    ('마늘',     '채소',   'WEIGHT', 30),
    ('감자',     '채소',   'COUNT',  30),
    ('당근',     '채소',   'COUNT',  21),
    ('애호박',   '채소',   'COUNT',  7),
    ('양배추',   '채소',   'COUNT',  14),
    ('청양고추', '채소',   'COUNT',  10),
    ('두부',     '가공식품', 'COUNT', 5),
    ('계란',     '유제품', 'COUNT',  21),
    ('우유',     '유제품', 'VOLUME', 7),
    ('돼지고기', '육류',   'WEIGHT', 3),
    ('소고기',   '육류',   'WEIGHT', 3),
    ('닭고기',   '육류',   'WEIGHT', 2),
    ('김치',     '가공식품', 'WEIGHT', 30),
    ('스팸',     '가공식품', 'COUNT', 365),
    ('쌀',       '곡물',   'WEIGHT', 180),
    ('간장',     '조미료', 'VOLUME', 365),
    ('고추장',   '조미료', 'WEIGHT', 365),
    ('된장',     '조미료', 'WEIGHT', 365);

INSERT INTO ingredient_alias (ingredient_id, alias_normalized, source)
SELECT i.id, a.alias, 'SEED'
FROM (VALUES
    ('대파', '파'),
    ('계란', '달걀'),
    ('돼지고기', '돼지'),
    ('소고기', '쇠고기'),
    ('닭고기', '닭'),
    ('애호박', '호박')
) AS a (name, alias)
JOIN ingredient i ON i.canonical_name = a.name;
