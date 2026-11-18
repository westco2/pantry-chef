package dev.seomyeongin.pantry.common;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    /** 날짜(구매일 · 유통기한)는 한국 시간 기준. 테스트에서는 고정 시계로 바꿔 끼운다. */
    @Bean
    Clock clock() {
        return Clock.system(ZoneId.of("Asia/Seoul"));
    }
}
