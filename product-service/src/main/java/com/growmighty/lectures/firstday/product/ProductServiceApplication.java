package com.growmighty.lectures.firstday.product;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

// ProductServiceApplication.java

@EnableAsync   // ★ 추가 — 없으면 @Async는 조용히 무시되고 동기로 실행됩니다
@SpringBootApplication(scanBasePackages = {
    "com.growmighty.lectures.firstday.product",
    "com.growmighty.lectures.firstday.common"   // 이게 없으면 GlobalExceptionHandler가 빈으로 안 뜬다
})

public class ProductServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(ProductServiceApplication.class, args);
    }
}
