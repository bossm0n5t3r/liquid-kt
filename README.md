# liquid-kt

[Shopify/liquid-spec](https://github.com/Shopify/liquid-spec)의 인수 테스트를 사용하는 Kotlin/JVM 기반 Liquid 구현체입니다.

## 패키지 구조

공개 API인 `LiquidTemplate.kt`, `LiquidException.kt`, `LiquidDrop.kt`는 `com.m0n5t3r.liquid` 루트에 유지합니다.
구현은 다음 책임에 따라 분리합니다.

| 패키지                    | 파일                                                                                             | 책임                                               |
|---------------------------|--------------------------------------------------------------------------------------------------|----------------------------------------------------|
| `internal.syntax`         | `Ast`, `Segment`, `Token`, `Scanner`, `TemplateParser`, `ExpressionParser`                       | Liquid 소스를 스캔·파싱해 AST 생성                 |
| `internal.runtime`        | `Renderer`, `Evaluator`, `RenderContext`, `Lookup`, `ValueSemantics`, `LiquidRange`, `Unicode17` | AST 실행, 환경·스코프 관리, 값 조회·비교·출력·범위 |
| `internal.runtime.filter` | `BuiltinFilters`                                                                                 | built-in filter 구현                               |
| `internal.runtime.drop`   | `DropConversion`, `ForLoopDrop`                                                                  | Drop 변환과 반복 메타데이터 semantics              |

`TemplateParser`는 템플릿 블록을, `ExpressionParser`는 표현식을 파싱합니다.
`Renderer`는 노드를 순회하고, `Evaluator`는 표현식 평가와 필터 호출을 담당합니다.
`Lookup`은 속성·인덱스 조회를, `ValueSemantics`는 truthiness·비교·숫자 변환·출력을 처리합니다.
`DropConversion`은 조회용 변환과 최종 값 변환을 구분합니다. 공개 `LiquidDrop` 자체는 내부 패키지로 옮기지 않습니다.
필터는 runtime의 값 변환·출력 semantics를 사용하므로 `runtime.filter`에 둡니다.

변수 AST는 루트 이름인 `name: String`과 이후 접근 경로인 `path: List<ExpressionNode>`를 분리합니다.
빈 `path`는 단순 변수 접근을 의미하며, runtime은 경로의 첫 원소나 그 타입에 의존하지 않고 `name`에서 조회를 시작합니다.

### Unicode 테이블 재생성

`Unicode17.kt`는 `scripts/generate_unicode.py`가 생성합니다. 저장소 루트에서 uv로 실행하며,
`.python-version`에 고정된 Python을 사용합니다. 표준 라이브러리만 사용하므로 `pyproject.toml`이나 `uv.lock`은 필요하지 않습니다.
uv는 재생성 시에만 필요하며, 지정된 Python이 없으면 다운로드합니다. 일반 빌드나 라이브러리 런타임에는 uv·Python·네트워크 의존성을 추가하지 않습니다.

```sh
./gradlew generateUnicode
uv run --no-project python scripts/generate_unicode.py --check
```

`generateUnicode`는 저장소 루트에서 `uv run --no-project python scripts/generate_unicode.py`를 실행하는 수동 task입니다.
`build`나 `check`에는 연결하지 않습니다.

생성기는 Unicode 버전과 버전별 공식 source URL을 고정하고, 원본 파일의 SHA-256을 검증한 후
`Cn`을 제외한 모든 category의 First/Last 범위를 확장·병합합니다.
생성 파일에도 버전·URL·원본 SHA-256·재생성 명령을 기록합니다.
checksum이 다르면 출력 파일을 변경하지 않고 실패하며, `--check`는 재생성 결과와 저장된 파일의 byte 일치를 확인할 뿐 파일을 쓰지 않습니다.

오프라인에서는 `--input /path/to/UnicodeData.txt`를 추가합니다. 로컬 원본도 동일한 SHA-256 검증을 거칩니다.
Unicode 버전을 올릴 때는 생성기의 `UNICODE_VERSION`과 `SOURCE_SHA256`을 함께 갱신합니다. URL은 버전에서 파생됩니다.
major 버전 변경 시 새 `UnicodeXX.kt`가 생성되므로 runtime의 `isAssignedInUnicodeXX` 참조를 이행하고 이전 버전 파일을 제거합니다.
생성된 Kotlin 파일을 직접 고치지 말고 생성기의 템플릿·생성 규칙을 수정합니다.

### liquid-spec bridge

호환성 검사용 bridge는 `src/liquidSpec` 안에서 다음 책임으로 분리하며, 배포 라이브러리에 포함하지 않습니다.

| 파일                   | 책임                                                                   |
|------------------------|------------------------------------------------------------------------|
| `LiquidSpecServer.kt`  | 표준 입출력 루프, 응답 출력, notification 무응답·종료 처리             |
| `JsonRpc.kt`           | JSON·JSON-RPC 요청 검증, 요청 전달, 오류 코드와 응답 생성              |
| `LiquidSpecSession.kt` | 템플릿 ID·저장소, initialize·compile·render, 파라미터 검증과 오류 매핑 |
| `LiquidSpecValues.kt`  | JSON 값의 재귀 변환, `_instantiate` 해석, 파라미터 값 조회             |
| `StandardDrops.kt`     | upstream 검사가 사용하는 표준 Drop 구현                                |

서버가 유지하는 하나의 session에서 템플릿을 저장하고 조회합니다. 실행 진입점은 `LiquidSpecServerKt`로 유지합니다.

### 구조 유지 원칙

- `syntax`는 문법과 AST 생성만 담당하며, 렌더링 환경이나 Drop에 의존하지 않습니다.
- `runtime`은 AST 실행과 값 사용을 담당합니다. 노드 순회, 표현식 평가, 조회, 값 semantics의 책임을 구분합니다.
- 새 built-in filter의 연산은 `internal.runtime.filter`에 구현합니다. `Evaluator`는 입력·인자 평가와 호출을 담당하며, 필터 구현은 AST나 `RenderContext`에
  의존하지 않습니다.
- Drop 변환과 runtime 내부 Drop은 `internal.runtime.drop`에 둡니다. 사용자가 구현하는 공개 계약인 `LiquidDrop`은 루트에 유지합니다.
- `StandardDrops` 같은 호환성 검사용 객체는 `liquidSpec`에만 둡니다. 테스트 Drop 이름이나 `_instantiate` 처리는 spec bridge의 책임이며, runtime에 넣지
  않습니다.
- 현재 책임 경계를 유지하면서 기능을 확장합니다. 추가 추상화나 세분화는 구체적인 필요가 생겼을 때 도입합니다.

## Drop 사용

`LiquidDrop`은 템플릿에 공개할 속성을 명시하는 객체입니다. 임의 메서드를 reflection으로 호출하지 않습니다.

```kotlin
import com.m0n5t3r.liquid.LiquidDrop
import com.m0n5t3r.liquid.LiquidTemplate

class ProductDrop(private val price: Int) : LiquidDrop {
    override fun get(key: Any?): Any? = when (key) {
        "title" -> "Keyboard"
        "price" -> price
        "discounted" -> ProductDrop(price / 2)
        else -> null
    }
}

val output = LiquidTemplate.compile(
    "{{ product.title }}: {{ product.discounted.price | plus: 1 }}"
).render(mapOf("product" to ProductDrop(100)))
// Keyboard: 51
```

- `get(key)`: 속성·bracket 조회. 정수 bracket literal은 `BigInteger`, 문자열은 `String`, 동적 키는 환경 값의 타입을 유지합니다.
- `toLiquid()`: 조회와 값 사용 전에 객체를 변환합니다. 기본값은 객체 자신이며, `null`을 반환하면 nil처럼 처리합니다.
- `toLiquidValue()`: 출력·필터·조건에서 사용할 값을 제공합니다. 속성 탐색과 Range 경계 변환 중에는 호출하지 않으므로 자기 자신이나 새 Drop을 반환하는 중첩 조회가 가능합니다.
- `toLiquidString()`: 값 변환 후에도 Drop인 경우의 출력입니다. 기본값은 빈 문자열이며, 이런 Drop은 truthy입니다.
- `Iterable`을 함께 구현하면 `for`에서 반복할 수 있습니다. 반복 변수와 `forloop`는 블록 안에서만 유효합니다.

Drop 값의 truthiness는 Liquid 규칙을 따릅니다. `false`와 `null`만 falsy이고, `0`과 빈 문자열은 truthy입니다.

## Gradle 구성

Gradle 명령은 프로젝트의 wrapper인 `./gradlew`로 실행합니다. Java toolchain은 JDK 17을 사용합니다.

| 파일                                              | 역할                                                                       |
|---------------------------------------------------|----------------------------------------------------------------------------|
| `build.gradle.kts`                                | Kotlin/JVM, `java-library`, ktfmt 플러그인 적용 및 기본 빌드·테스트 설정   |
| `gradle/libs.versions.toml`                       | 플러그인·라이브러리 버전과 Java toolchain 버전 관리                        |
| `buildSrc/build.gradle.kts`                       | `kotlin-dsl`을 사용하는 빌드 로직 모듈 설정                                |
| `buildSrc/src/main/kotlin/liquid-spec.gradle.kts` | `liquid-spec` convention plugin: 호환성 검사 source set, 의존성, task 정의 |

루트 빌드는 `id("liquid-spec")`으로 convention plugin을 적용합니다.
Gradle 스크립트 포맷 검사·적용 대상에는 루트와 `buildSrc`의 Kotlin DSL 파일이 포함됩니다.

### Source set

- `main`: 라이브러리 구현
- `test`: JUnit Platform으로 실행하는 Kotlin 단위 테스트
- `liquidSpec`: upstream 호환성 검사용 JVM bridge. `main`의 출력을 참조하며, 코드와 JSON 의존성은 라이브러리 JAR과 단위 테스트 runtime에 포함되지 않습니다.

### CI

`.github/workflows/ci.yaml`은 push와 pull request에서 JDK 17·Ruby 4.0으로 기본 검증과 Liquid 호환성 검사를 실행합니다.
액션은 최신 안정 major 참조를 사용합니다. Gradle 액션은 별도 상용 캐시 약관을 적용하지 않도록
`cache-provider: basic`으로 오픈소스 캐시를 사용합니다.

## 주요 task

| 명령                           | 역할                                                                |
|--------------------------------|---------------------------------------------------------------------|
| `./gradlew build`              | 라이브러리 빌드 및 기본 검증(`check`)                               |
| `./gradlew test`               | Kotlin 단위 테스트                                                  |
| `./gradlew check`              | 포맷 검사 및 Kotlin 단위 테스트. Ruby 불필요                        |
| `./gradlew ktfmtCheck`         | Kotlin 소스 포맷 검사                                               |
| `./gradlew ktfmtFormat`        | Kotlin 소스 포맷 적용                                               |
| `./gradlew ktfmtCheckScripts`  | Gradle Kotlin DSL 파일 포맷 검사                                    |
| `./gradlew ktfmtFormatScripts` | Gradle Kotlin DSL 파일 포맷 적용                                    |
| `./gradlew clean`              | `build/` 디렉터리 삭제                                              |
| `./gradlew liquidSpecInstall`  | 로컬 Bundler 저장 경로 설정 및 lockfile에 고정된 runner 의존성 설치 |
| `./gradlew liquidSpecTest`     | `conformance/required-specs.txt`의 필수 upstream 검사(Drop 포함)    |
| `./gradlew liquidSpecReport`   | 기본 `basics` suite의 호환성 보고서 생성                            |

`check`와 `liquidSpecTest`는 독립적입니다. 기본 검증에는 Ruby가 필요하지 않습니다.
호환성 검사에는 Ruby 4.0과 Bundler가 필요하며, Bundler 버전은 `conformance/Gemfile.lock`에 명시되어 있습니다.
`liquidSpecInstall`은 검증 task의 의존 작업이 아니므로 최초 호환성 검사 전에 직접 실행해야 합니다.
설치 작업은 `PATH`에서 Ruby와 Bundler를 찾을 수 있어야 합니다.
설치된 의존성은 `conformance/vendor/bundle`에 저장되며, `clean`으로 삭제되지 않습니다.

`liquidSpecTest`는 `conformance/required-specs.txt`에 지정한 모든 필수 검사를 실행하며, 실패하거나 누락된 검사가 있으면 실패합니다.
새 기능의 호환성을 필수 검사에 추가할 때는 이 목록에 spec 이름을 추가합니다. 기능별 Gradle task를 만들 필요는 없습니다.
`liquidSpecReport`는 호환성 실패 자체로는 실패하지 않지만, runner 비정상 종료나 잘못된 보고서 등 실행 오류는 실패로 처리합니다.

### 실행 예시

```sh
# 기본 검증
./gradlew check

# 최초 호환성 검사 전 의존성 설치
./gradlew liquidSpecInstall

# 기본 검증과 필수 호환성 검사를 함께 실행
./gradlew check liquidSpecTest

# basics suite의 호환성 보고서 생성
./gradlew liquidSpecReport

# default suite 전체의 보고서 생성 (제외한 capability는 계속 제외)
./gradlew liquidSpecReport -PliquidSpecSuite=all

# 별도 선택이 필요한 strict2 parser-error suite
./gradlew liquidSpecReport -PliquidSpecSuite=parser_errors
```

호환성 보고서는 `build/reports/liquid-spec/required.json`과 `full.json`에 저장됩니다.
Kotlin 단위 테스트 보고서는 `build/reports/tests/test/`에 저장됩니다.
