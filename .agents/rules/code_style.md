# Code Style & Import Rules

## Java Rules
- **Explicit Imports Required**: Always import annotations, classes, interfaces, and types at the top of the file.
- **No Inline FQCN (Fully Qualified Class Names)**:
  - Never write inline package prefixes like `@org.springframework.context.annotation.Primary`, `java.util.List`, or `T(org.apache.commons.lang3.StringUtils)` in SpEL expressions (`@Cacheable`, `@PreAuthorize`, `@Value`, etc.).
  - Add explicit imports (e.g. `import org.springframework.context.annotation.Primary;`) and write `@Primary`. For SpEL conditions, use pure SpEL property checks or delegate to a helper method on the target bean (`#root.target.methodName(...)`) instead of `T(package.ClassName)`.
- **No Redundant Annotations**:
  - Do not add `@Repository` on interfaces extending Spring Data `JpaRepository`, `CrudRepository`, or `PagingAndSortingRepository` (Spring Data automatically registers proxy beans and exception translation).
- **Code Readability & Cleanliness**:
  - Keep annotations readable on separate lines before methods/classes/fields.
  - Avoid wildcard imports.
- **No Abbreviated Variable Names**:
  - Never use abbreviated or single-letter variable/parameter names (e.g., `p`, `g`, `q`, `a`, `i`, `idx`, `para`, `pNum`, `qNum`, `wl`, `opts`, `mins`), including inside `for`/`while` loops and stream lambdas. Always use clear, descriptive names (e.g., `passage`, `questionGroup`, `answerSpec`, `groupIndex`).
- **Method Ordering**: Within a class, place `public` methods above package-private/protected methods, and place all `private` methods at the bottom of the class.
- **Null & Blank String Checks**: Always use Apache Commons `org.apache.commons.lang3.StringUtils` (`isBlank`, `isNotBlank`, `isEmpty`, `defaultString`, `defaultIfBlank`, `trimToNull`) instead of manual `str == null || str.isBlank()` or ternary null checks.
- **Constants Over Magic Literals**: Extract repeated strings, endpoints, JSON keys, SSE event names, and limits into named constants (or feature/error enums) rather than hardcoding inline literals.
- **Error Codes & English Messages**: Always define domain errors in `ErrorCode` with consistent English messages instead of hardcoding Vietnamese or raw error strings in Services/Controllers.
- **Javadoc Comments**: Add concise Javadoc comments on all new or refactored classes, constructors, and methods.
- **Inline Branch & Phase Comments**: In long or multi-branch methods, add concise `//` comments before `if`/`else` branches, loops, or logical phases to explain each case/intent for quick reading.

## Java Javadoc Rules
- **Class Javadoc**: Every Java class/interface/enum must have a class-level Javadoc with its name/summary and `@author MinhTuMTN`:
  ```java
  /**
   * ClassName.
   *
   * @author MinhTuMTN
   */
  ```
- **Property / Field Javadoc**: Every class field/property must have a single-line Javadoc comment:
  ```java
  /** Field description */
  ```
- **Method & Inner Type Javadoc**: Every method (**including `private` methods**) must have a Javadoc describing its purpose, `@param` for each parameter, and `@return` (when non-void). Nested classes, enums, and records must also include class-level Javadoc with `@author MinhTuMTN`.
  ```java
  /**
   * Method description.
   *
   * @param paramName parameter description
   * @return return value description
   */
  ```
