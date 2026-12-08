# [AI ③] RAG 쇼핑 컨시어지와 SSE 스트리밍

| 항목 | 내용 |
| --- | --- |
| 브랜치 | `lectures/ai/step3` (출발 코드에 Concierge API·SSE 구현 추가) |
| 강의일 | Day 14 · 12/08 (화) 14:00~19:00 |
| 이동 | 이전: `lectures/ai/step2-done` (하이브리드 검색 완성) · 다음: `lectures/ai/step3-done` |

> **브랜치 규칙** — `stepN` = 구현 **전** 출발 코드, `stepN-done` = 구현 **후** 완성 코드.
> 수업은 `stepN`에서 시작하고, 막히면 언제든 `stepN-done`으로 체크아웃해 다음 단계에 합류하세요.
> ```bash
> git fetch origin && git checkout lectures/ai/step3
> ```

## 이 브랜치는?

하이브리드 검색을 바탕으로 **질문에 답하는 컨시어지**를 구현했습니다. 상품 검색 결과를 프롬프트에 넣고, Ollama의 답변을 JSON 또는 SSE로 반환합니다.

> 동기 LLM 호출은 수십 초가 걸려 Gateway 타임아웃(504)에 걸리고 스레드를 붙잡습니다. 그래서 새 서비스는 **WebFlux + SSE** 로 만듭니다.

## 오늘 수업에서 하는 것

| 시간 | 내용 |
| --- | --- |
| 14:00~15:30 | (개념) RAG 구조 (검색 → 컨텍스트 구성 → 생성), 환각과 근거 제시, 컨텍스트 길이와 비용, 504 재현 데모 |
| 15:40~16:00 | Step 0 — 환경 기동 + Before 기록 (검색 없이 LLM 에게 직접 물어본 답변 3개 저장) |
| 16:00~17:10 | Step 1 — `concierge-service`(:8087, WebFlux) 신설 — WebClient 로 하이브리드 검색 호출(R) → 상품 목록 프롬프트 조립(A) → ChatClient 생성(G) → `POST /concierge/ask` |
| 17:20~18:10 | Step 2 — SSE 스트리밍 `GET /concierge/stream` (`token` … `done`), Gateway 경유 비교 |
| 18:10~18:45 | Step 3 — 같은 질문 3개를 "검색 없이 LLM" vs "RAG" 로 비교해 환각 표 작성 |
| 18:45~19:00 | Step 4 — 팀별 공유 + 정리 + 과제 안내 |

### Concierge 구현 파일

```
settings.gradle                                   [수정] include 'concierge-service'
concierge-service/build.gradle                    [신규] webflux + Spring AI Ollama
concierge-service/src/main/resources/application.yml   [신규] 포트 8087, 챗 모델, product-base-url, top-k
concierge/ConciergeServiceApplication.java        [신규]
concierge/client/CandidateProduct.java            [신규] 근거로 쓸 필드 + toContextLine()
concierge/client/ProductSearchClient.java         [신규] R — WebClient 로 하이브리드 검색 호출
concierge/application/ConciergeAnswer.java        [신규] 응답 record
concierge/application/ConciergeService.java       [신규] A·G — 시스템 프롬프트, userPrompt(), ask(), stream()
concierge/presentation/ConciergeController.java   [신규] ask, stream, health API
concierge-service/src/main/resources/static/index.html [신규] SSE 답변 화면
```

## 구현된 API와 화면

Concierge는 `8087` 포트에서 실행하며, 상품 검색은 `http://localhost:8081`, AI 호출은 `http://localhost:11434`를 사용합니다. 검색 상위 5개 상품을 `exaone3.5:2.4b` 모델에 전달합니다.

| 요청 | 동작 |
| --- | --- |
| `POST /concierge/ask` | JSON 본문 `{"question":"질문"}`을 받아 완성된 `{"question":"질문","answer":"답변"}` 반환 |
| `GET /concierge/stream?question=질문` | `text/event-stream`으로 답변 조각을 `token` 이벤트로 전송하고 정상 완료 시 `done` 이벤트 전송 |
| `GET /concierge/health` | `200 OK`, 본문 `OK` 반환. 상품 서비스·AI 연결 상태까지 검사하지는 않음 |
| `GET /` | `EventSource`로 스트리밍 답변을 표시하는 질문 화면 |

`ask`의 동기 AI 호출은 `boundedElastic`에서 실행합니다. `stream`도 상품 검색이 완료된 뒤 AI 생성을 시작하므로 첫 이벤트까지 검색·모델 응답 시간이 걸릴 수 있습니다. 검색 또는 AI 호출 실패에 대한 별도 복구 처리는 없습니다.

```bash
./gradlew :concierge-service:bootRun

# 별도 터미널에서 실행. JSON의 키도 큰따옴표로 감쌉니다.
curl -i 'http://localhost:8087/concierge/ask' \
  -H 'Content-Type: application/json' \
  -d '{"question":"결혼식 하객으로 입을 원피스 추천해줘"}'

curl -N -G 'http://localhost:8087/concierge/stream' \
  --data-urlencode 'question=결혼식 하객으로 입을 원피스 추천해줘'
```

Gateway(`8000`)를 경유하려면 별도 설정 저장소의 라우트에 `Path=/concierge/**`, `uri: http://localhost:8087`을 등록해야 합니다. Concierge 모듈 추가만으로 Gateway 라우트가 등록되지는 않습니다.

## 사전 준비

Config Server는 `file://${user.home}/msa-config-repo`의 `main` 브랜치를 설정 원본으로 사용합니다. 실행 전에 `~/msa-config-repo`에 별도 Git 설정 저장소가 있어야 합니다. 해당 저장소의 서비스 설정과 Gateway 라우트는 이 저장소에 포함되지 않습니다.

Product Service의 로컬 AI 설정은 Ollama(`http://localhost:11434`)의 채팅 모델 `exaone3.5:2.4b`와 임베딩 모델 `bge-m3`를 사용합니다. LM Studio의 `1234` 포트와 OpenAI 호환 모델을 지정하던 설정은 제거했습니다. Config Server에서 가져오는 설정도 함께 확인하세요.

```bash
ollama list                                   # exaone3.5:2.4b, bge-m3
cd infrastructure && docker compose up -d     # ES (검색 수업 때 그대로 — 인덱스를 지우지 않았다면 start 만)
./gradlew :config-server:bootRun              # :8888
./gradlew :discovery-server:bootRun           # :8761
./gradlew :product-service:bootRun            # :8081 — 하이브리드 검색 API 제공

# 오늘의 R(검색)이 살아 있는지 확인
curl -G "localhost:8081/products/search/hybrid" --data-urlencode "keyword=결혼식 하객룩" --data-urlencode "size=5"
```

> 어제(12/07) HW15 에서 준비한 **질문 10개**를 오늘 그대로 씁니다.

## 📝 오늘의 과제 (내일 오전)

| 과제 | 마감 | 시작 브랜치 | 검증 |
| --- | --- | --- | --- |
| **HW17** RAG 답변에 근거 상품 붙이기 + 환각 비교 | 12/10 (목) 13:30 | `homework/ai-2` | 브랜치 README 의 완료 기준 |

과제 내용 · 완료 기준 · 제출 방법은 **시작 브랜치의 README** 에 있습니다.
```bash
git fetch origin && git checkout homework/ai-2
```

> 12/09 (수) 오전은 평가 2회차 대비일입니다 (HW16, 선택: SearchIntent 연결).
