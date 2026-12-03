# Backend Java Standards

## Clean Imports & Annotations
- **No Inline Fully Qualified Names (FQCN)**:
  - Do NOT write `@org.springframework...`, `java.util...`, or any inline fully-qualified package path in annotations, variable types, return types, or method parameters.
  - Always add the proper `import` statement at the top of the Java file.
  - Example: Use `@Primary` with `import org.springframework.context.annotation.Primary;`.
- **Import Hygiene**:
  - Keep imports explicit, organized, and free of unnecessary wildcard (`*`) imports.
  - Remove unused imports.

## Spring Boot 4 & Null Safety
- **Use JSpecify `@Nullable`**: Always import `org.jspecify.annotations.Nullable`. Never use the deprecated `org.springframework.lang.Nullable`.

## Dependency Injection & Constructors
- **Single Constructor / `@RequiredArgsConstructor`**: Prefer Lombok `@RequiredArgsConstructor` over multiple manual constructors. Avoid marking standard Spring `@Service` / `@Component` beans as `@Nullable` unless truly optional.
- **Property Injection with `@Value`**: Place `@Value` directly on class fields and initialize derived clients (e.g., `RestClient`) in a `@PostConstruct` method instead of overloading constructors.

## Controller Boundary Security & Validation
- **Auth at Controller Boundary**: Enforce endpoint authentication/authorization with `@PreAuthorize` at the controller class or method level rather than checking `user == null` inside services.
- **Parameter Validation with `@Validated`**: Validate `@RequestParam` / `@PathVariable` inputs at the controller using `@Validated` + Jakarta Bean Validation annotations (`@NotBlank`, `@Size`, `@Pattern`) and handle `HandlerMethodValidationException` / `ConstraintViolationException` in `GlobalExceptionHandler`.

## DTOs, Error Messages & Transactions
- **Feature-Scoped DTOs (Never Inside Services)**: Never define DTOs or data-transfer records (e.g., `ResolvedDbMatch`, `CrawlResponse`) inside service classes; always place them in `com.parrotalk.backend.dto.<feature>` (e.g., `dto.lookup`) instead of nesting them in services or dumping them into the root `dto` package.
- **Readable Construction for Large DTOs**: Use Lombok `@Builder` (or MapStruct mappers) instead of large positional constructors when mapping entities into DTOs with many fields.
- **English Error Constants**: Define user-facing error messages in English inside `ErrorCode` instead of hardcoding inline strings in services.
- **Prefer Spring Data JPA `@Transactional`**: Use `@Transactional` / `@Transactional(readOnly = true)` on Spring beans instead of manual `TransactionTemplate` wrappers (`runReadOnly`/`runWrite`). Keep external HTTP/LLM calls outside transaction boundaries by delegating DB reads/writes to dedicated transactional methods/services.

## Mandatory Spring Boot 4 Skill Routing
Before writing, refactoring, or reviewing Spring Boot 4 backend code in `parro-talk-backend/`, **ALWAYS read the matching `SKILL.md`** under `C:\Users\Admin\.gemini\config\plugins\spring-boot-4-skills\skills\<skill>\SKILL.md`:
- **Entities, Repositories, Queries, Projections**: `spring-data-jpa`
- **Transactions, Rollback, Propagation**: `transactional-patterns`
- **Nullability (`@Nullable`, `@NullMarked`)**: `null-safety`
- **REST Controllers, DTOs, Pagination**: `rest-api-conventions`
- **Security, `@PreAuthorize`, JWT**: `spring-security-review`, `spring-security-jwt`
- **Spring AI (`ChatClient`, Prompts, Structured Output)**: `spring-ai-integration`
- **Unit, Slice (`@WebMvcTest`/`@DataJpaTest`), Integration Tests**: `testing-pyramid`
- **Async / `@Async` / Executors**: `async-execution`
- **Redis Caching / Rate Limiting**: `spring-data-redis`
- **RabbitMQ / Messaging**: `event-driven-messaging`
- **Outbound HTTP (`RestClient` / `@HttpExchange`)**: `http-interface-clients`
- **Database Migrations**: `flyway-migrations`
- **Verification / Pre-PR Checks**: `spring-boot-verification`
