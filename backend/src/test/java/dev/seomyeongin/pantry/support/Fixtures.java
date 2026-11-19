package dev.seomyeongin.pantry.support;

import java.util.UUID;

/** 재료 사전 · 레시피는 가구끼리 함께 쓰므로 테스트마다 겹치지 않는 이름을 만든다. */
public final class Fixtures {
    private Fixtures() {}

    public static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    /** 가짜 모델이 돌려줄 레시피 JSON. items: "이름:양:단위[:optional]" */
    public static String recipeJson(String name, String... items) {
        StringBuilder sb = new StringBuilder();
        for (String item : items) {
            String[] p = item.split(":");
            if (sb.length() > 0) sb.append(',');
            String qty = p[1].isEmpty() ? "null" : p[1];
            sb.append("{\"name\":\"%s\",\"qty\":%s,\"unit\":\"%s\",\"optional\":%s}"
                    .formatted(p[0], qty, p[2], p.length > 3 && p[3].equals("optional")));
        }
        return """
                {"isDish":true,"name":"%s","servings":2,"cookTimeMin":20,"difficulty":"쉬움","ingredients":[%s],
                 "steps":["만든다"]}""".formatted(name, sb);
    }
}
