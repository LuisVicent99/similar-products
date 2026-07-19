# Similar Products API

Solution for the [backendDevTest](https://github.com/dalogax/backendDevTest) technical challenge:
a reactive Spring Boot service that exposes `GET /product/{productId}/similar` on port **5000**,
returning the full detail of the products similar to a given one, ordered by similarity.
It composes the two existing APIs (`/product/{id}/similarids` and `/product/{id}`) served by the
`simulado` mock on `http://localhost:3001`.

## Requirements

- Java 25 (JDK)
- Maven 3.9+
- Docker + Docker Compose (for the mocks, the containerized run and the k6 self-evaluation)

## Running locally

Start the mocks from a clone of the original repo:

```bash
docker compose up -d simulado
```

Then run the application:

```bash
mvn spring-boot:run
```

Smoke test:

```bash
curl http://localhost:5000/product/1/similar
```

The base URL of the existing APIs is configurable through the `EXISTING_APIS_BASE_URL`
environment variable (default `http://localhost:3001`).

## Running with Docker

Build and run standalone (reaching the mocks published on the host):

```bash
docker build -t similar-products .
docker run --rm -p 5000:5000 -e EXISTING_APIS_BASE_URL=http://host.docker.internal:3001 similar-products
```

Or alongside the original repo's infrastructure: copy `docker-compose.override.yaml` next to the
repo's `docker-compose.yaml` (see the comment inside the file for the build-context variable) and run:

```bash
docker compose up -d --build similar-products
```

Inside the compose network the service talks to the mock directly at `http://simulado:80`.
Port 5000 is published on the host because the k6 script targets `http://host.docker.internal:5000`.

## Tests

```bash
mvn test        # unit tests (service) + HTTP adapter integration tests (WireMock)
mvn verify      # everything above plus the end-to-end tests (failsafe runs *IT / @Tag("e2e"))
```

- **Unit** — `GetSimilarProductsServiceTest`: use-case behavior with mocked ports (StepVerifier).
- **Integration** — `ExistingApisAdapterTest`: response mapping, 404 propagation, retry,
  circuit breaker and cache behavior against WireMock.
- **End-to-end** — `SimilarProductsE2EIT`: the full app on a random port exercised with
  REST Assured against WireMock (success, root 404, missing/slow/failing similar omitted, empty list).

## k6 self-evaluation

From a clone of the original repo, with this app running on port 5000:

```bash
docker compose up -d simulado influxdb grafana
docker compose run --rm k6 run scripts/test.js
```

Results dashboard: <http://localhost:3000/d/Le2Ku9NMk/k6-performance-test>.
Expect no failed requests and stable latency: the cache absorbs repeated ids and the
timeouts/circuit breaker cap the cost of the slow and failing scenarios.

## API documentation

Swagger UI is available at <http://localhost:5000/swagger-ui.html>, backed by the official
`similarProducts.yaml` contract (`src/main/resources/api/similarProducts.yaml`).

## Design decisions

- **Spring WebFlux / reactive stack.** Each incoming request fans out into N+1 upstream calls and
  the load test runs 200 concurrent VUs against deliberately slow endpoints. A non-blocking model
  keeps that fan-out from exhausting a thread pool: slow upstreams cost memory, not threads.
- **Hexagonal architecture.** The domain (`ProductDetail`, ports, exceptions) is framework-free;
  the application service only orchestrates ports; Spring, WebClient, Resilience4j and Caffeine
  live exclusively in the infrastructure layer. Upstream APIs or the web layer can be swapped
  without touching the use case, and the use case is tested with plain mocks.
- **API first.** `similarProducts.yaml` is the single source of truth: `openapi-generator`
  produces the API interface and DTOs (`interfaceOnly`, reactive) and the controller implements
  it, so the implementation cannot drift from the contract.
- **Caching (Caffeine, TTL 30 s, max 10 000 entries per cache).** Both the similar-ids lists and
  the product details are cached in the outbound adapter, decorating the HTTP call. The async
  cache also deduplicates concurrent misses for the same id — under k6 load most requests are
  served without touching the upstream. Errors are **not** cached (a failed future is evicted),
  including 404s: the mock data set is small and keeping "not found" out of the cache avoids
  serving stale negatives if a product appears later; the retry/circuit-breaker layer already
  keeps repeated failures cheap.
- **Timeouts, retry, circuit breaker.** WebClient enforces connect 1 s / response 2 s so a slow
  upstream can never drag a request beyond budget. A single retry (100 ms backoff) applies only
  to 5xx and connectivity errors — never to 404s, which are a valid business answer. The circuit
  breaker on detail calls (window 20, 50 % failure threshold, 10 s open, 5 half-open probes)
  stops hammering a broken upstream and fails fast instead; its state transitions are logged at
  INFO. The time limiter is aligned with the response timeout.
- **Graceful degradation on partial failures.** If the detail of one similar product fails
  (404, 5xx, timeout or open circuit) that product is simply omitted and the rest are returned;
  a single bad id never turns the whole response into an error. Details are fetched in parallel
  with bounded concurrency (`app.detail-concurrency`, default 8) using `flatMapSequential`,
  which preserves the similarity order of the ids API.
