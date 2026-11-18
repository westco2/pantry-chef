package dev.seomyeongin.pantry.ingredient;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IngredientNamesTest {

    @Test
    void 공백_대소문자_전각문자를_무시한다() {
        assertThat(IngredientNames.normalize(" 대 파 ")).isEqualTo("대파");
        assertThat(IngredientNames.normalize("ＣＪ 스팸")).isEqualTo("cj스팸");
    }
}
