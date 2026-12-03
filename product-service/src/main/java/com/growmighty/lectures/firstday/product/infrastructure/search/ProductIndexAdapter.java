package com.growmighty.lectures.firstday.product.infrastructure.search;

import com.growmighty.lectures.firstday.product.application.port.ProductIndexPort;
import com.growmighty.lectures.firstday.product.domain.Product;
import com.growmighty.lectures.firstday.product.infrastructure.ai.ProductEnrichService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

// infrastructure/search/ProductIndexAdapter.java — 포트의 ES 구현체. 느린 enrich 루프는 여기로 왔습니다
@Slf4j
@Component
@RequiredArgsConstructor
public class ProductIndexAdapter implements ProductIndexPort {

    private final ProductSearchRepository searchRepository;
    private final ProductEnrichService enrichService;        // AI 호출도 인프라 — 인프라끼리는 직접 의존해도 됩니다

    @Override
    public void indexAll(List<Product> products) {
        long start = System.currentTimeMillis();

        List<ProductDocument> docs = new ArrayList<>();
        int done = 0;
        for (Product p : products) {
            var enriched = enrichService.enrich(p);          // ★ 건당 LLM+임베딩 — 느린 구간
            docs.add(ProductDocument.of(p, enriched.attributes(), enriched.embedding()));
            if (++done % 10 == 0) {
                log.info("백필 진행 {}/{} ({}초 경과)", done, products.size(),
                    (System.currentTimeMillis() - start) / 1000);
            }
        }

        searchRepository.saveAll(docs);        // bulk 색인 (ES 시간 7-2 — 모아서 한 번에)
        log.info("백필 색인 완료: {}건, 총 {}초", docs.size(), (System.currentTimeMillis() - start) / 1000);
    }
}
