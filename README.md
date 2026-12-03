# [AI ②] ES 검색에 임베딩과 로컬 ChatClient 통합

| 항목 | 내용 |
| --- | --- |
| 브랜치 | `lectures/ai/step1` (로컬 AI 검색 실습 반영) |
| 강의일 | Day 13 · 12/07 (월) 14:00~19:00 |
| 이동 | 이전: `lectures/elasticsearch/step1-done` · 다음: `lectures/ai/step1-done` |

> 원본 강의는 `stepN`을 출발 코드, `stepN-done`을 완성 코드로 구분합니다.
> 이 저장소의 `lectures/ai/step1`에는 ES·임베딩·로컬 ChatClient 실습 변경을 반영했습니다.
> ```bash
> git fetch origin && git checkout lectures/ai/step1
> ```

## 이 브랜치는?

기존 ES 키워드 검색에 상품 속성 추출, 1,024차원 임베딩, kNN 의미 검색과 RRF 하이브리드 검색을 추가했습니다. 로컬 LM Studio의 OpenAI 호환 API를 Spring AI `ChatClient`와 `EmbeddingModel`로 호출합니다.

> 오늘의 핵심은 AI 기능이 아니라 **"느리고, 비싸고, 실패할 수 있는 외부 시스템(LLM)을 파이프라인에 안전하게 통합하는 방법"** 입니다.

## 로컬 실행 준비

- Java 21, Elasticsearch와 Config Server 등 기존 서비스 실행 환경을 사용합니다.
- LM Studio에서 로컬 서버와 채팅·임베딩 모델을 준비합니다. `application.yml`에 적힌 주소는 `http://127.0.0.1:1234/v1`, 채팅 모델은 `exaone-3.5-2.4b-instruct-mlx`, 임베딩 모델은 `text-embedding-bge-m3`입니다.
- `lm-studio` API 키는 인증이 꺼진 로컬 서버용 더미 값입니다. 모델 이름과 실제 요청 주소는 실행 환경에서 확인해야 합니다.
- ES `products` 인덱스의 `embedding` 매핑은 1,024차원입니다. 기존 인덱스를 사용하는 경우 매핑을 확인한 뒤 재색인으로 AI 데이터를 채워야 합니다.

```bash
cd infrastructure && docker compose up -d   # ES는 검색 수업 때 그대로
```

## 반영한 구현

| 기능 | 구현 |
| --- | --- |
| 로컬 AI 연동 | Spring AI BOM과 OpenAI 모델 스타터, LM Studio 연결 설정 |
| 상품 속성 추출 | `ProductEnrichService`가 `ChatClient`의 Structured Output으로 상황·스타일·계절·소재·우천 적합 여부 추출 |
| 임베딩 | 상품명·설명·추출 속성을 `EmbeddingModel`로 변환해 ES 문서에 저장 |
| 비동기 색인 | 상품 변경 트랜잭션 커밋 후 `ProductIndexer` 실행. 추출·임베딩 예외는 각각 빈 속성·벡터 생략으로 처리 |
| 전체 재색인 | `ProductIndexPort` → `ProductIndexAdapter`에서 AI 데이터를 생성하고 bulk 저장 |
| 검색 계층 분리 | `ProductSearchPort` → ES 어댑터, 응답은 벡터를 제외한 `ProductSearchResult` 사용 |
| 검색 비교 데이터 | 패션 상품과 유사한 마우스 모델 추가, 상품명 기준 삭제 보조 메서드 추가 |

## 검색 API

공통 경로는 `/products/search`이며 응답은 `ApiResponse`로 감쌉니다.

| 메서드·경로 | 입력 | 동작 |
| --- | --- | --- |
| `GET /products/search` | `keyword`, 선택 `minPrice`·`maxPrice`, `page=0`, `size=10` | 기존 키워드 검색과 판매량 가중치 |
| `GET /products/search/autocomplete` | `prefix` | 상품명 자동완성 |
| `GET /products/search/semantic` | `keyword`, `size=10` | 검색어 임베딩으로 kNN 검색 |
| `GET /products/search/hybrid` | `keyword`, `size=10` | 키워드·벡터 검색 결과를 RRF로 결합 |
| `POST /products/search/internal/reindex` | 없음 | 전체 상품 AI 데이터 생성·재색인, 처리 상품 수 반환 |

현재 하이브리드 검색의 `ON_SALE` 필터는 키워드 검색 축에만 적용됩니다. 벡터 검색 축에는 별도 필터가 없습니다. 또한 `ProductService`의 미존재 상품 예외가 Jakarta Persistence 예외로 변경되어 기존 공통 404 처리 대신 일반 500 처리 대상으로 분류됩니다.

## 검증

저장소 루트에서 실행합니다.

```bash
./gradlew :product-service:test :product-service:bootJar --offline --console=plain
```

기존 상품 도메인 테스트 7개와 실행 JAR 빌드가 통과했습니다. 이 검증에는 ES·LM Studio 실제 연동, 검색 품질, 비동기 색인 실패 복구는 포함되지 않습니다.
