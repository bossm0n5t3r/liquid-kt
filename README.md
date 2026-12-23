# liquid-kt

liquid-kt는 Kotlin이나 Java 애플리케이션에서 Liquid 템플릿을 렌더링하는 JVM 라이브러리입니다.

- JDK 17을 대상으로 빌드
- 호환성 검사의 기준은 Ruby Liquid 5.14의 `strict2` 동작
  - [Shopify/liquid-spec](https://github.com/Shopify/liquid-spec)

## 시작하기

Maven Central에서 사용하려면 앱의 `build.gradle.kts`에 다음을 추가합니다.

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("com.m0n5t3r.boss:liquid-kt:0.1.0")
}
```

Gradle 앱에서 로컬 체크아웃을 사용하려면 앱의 `settings.gradle.kts`에 다음을 추가합니다.

경로는 앱의 설정 파일을 기준으로 지정합니다.

```kotlin
includeBuild("../liquid-kt")
```

위 의존성 선언과 함께 사용하면 Gradle이 로컬 체크아웃을 빌드합니다.

`./gradlew jar`로 직접 빌드하면 `build/libs/liquid-kt-0.1.0.jar`에 생성됩니다.

### Kotlin

```kotlin
import com.m0n5t3r.boss.liquid.LiquidTemplate

fun main() {
    val template = LiquidTemplate.compile("Hello, {{ name | capitalize }}!")
    println(template.render(mapOf("name" to "world")))
    // Hello, World!
}
```

### Java

```java
import com.m0n5t3r.boss.liquid.LiquidTemplate;

import java.util.Map;

class Main {
    public static void main(String[] args) {
        var template = LiquidTemplate.compile("Hello, {{ name | capitalize }}!");
        System.out.println(template.render(Map.of("name", "world")));
        // Hello, World!
    }
}
```

`compile`이 템플릿을 파싱하고 `render`가 전달받은 변수로 결과 문자열을 만듭니다.

파싱한 템플릿을 다른 변수 맵으로 다시 렌더링할 수 있습니다.

변수에는 문자열, 숫자, 불리언, 리스트, 배열, 맵, `LiquidDrop` 등을 넘길 수 있습니다.

## 템플릿 문법

| 용도           | 지원 문법                                                         |
|----------------|-------------------------------------------------------------------|
| 값 출력과 변환 | `{{ value }}`, `echo`, `value \| filter: argument`                |
| 변수와 캡처    | `assign`, `capture`, `increment`, `decrement`                     |
| 분기           | `if`, `elsif`, `else`, `unless`, `case`, `when`, `ifchanged`      |
| 반복           | `for`, `tablerow`, `break`, `continue`, `cycle`                   |
| 부분 템플릿    | `include`, `render`                                               |
| 텍스트와 주석  | `raw`, `comment`, `doc`, 인라인 주석 `#`, 여러 줄을 묶는 `liquid` |

- `false`와 `nil`만 거짓으로 평가합니다. `0`과 빈 문자열은 참이며, `null`은 `nil`과 같은 리터럴입니다.
- `if`·`elsif`·`unless` 조건에는 `==`, `!=`, `<>`, `<`, `>`, `<=`, `>=`, `contains`를 사용할 수 있습니다.
- `and`와 `or`는 오른쪽부터 묶으며, 왼쪽 값으로 결과가 정해지면 오른쪽 평가를 생략합니다.
- `for`는 범위 `(1..3)`와 `limit`, `offset`, `offset: continue`, `reversed`를 지원합니다.
- `tablerow`는 `cols` 기준으로 HTML 행과 셀을 출력합니다.
- `product.title`과 `product["title"]`로 값을 조회할 수 있습니다.
- 점 표기의 `.size`, `.first`, `.last`는 같은 이름의 키가 없을 때 값이 제공하는 명령으로도 동작합니다. 동적으로 정한 변수 이름은 `self[key]`로 조회합니다.
- `{{- value -}}`나 `{%- if value -%}`처럼 구분자 옆에 `-`를 붙이면 인접한 텍스트의 공백과 줄바꿈을 제거합니다.

```liquid
{% for product in products limit: 3 -%}
{{ product.title | escape }}
{% else -%}
상품이 없습니다.
{% endfor %}
```

### 필터

| 분류     | 필터                                                                                                                                                                                                                                                                  |
|----------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 문자열   | `upcase`, `downcase`, `capitalize`, `append`, `prepend`, `strip`, `lstrip`, `rstrip`, `squish`, `strip_newlines`, `newline_to_br`, `replace`, `replace_first`, `replace_last`, `remove`, `remove_first`, `remove_last`, `split`, `slice`, `truncate`, `truncatewords` |
| 숫자     | `plus`, `minus`, `times`, `divided_by`, `modulo`, `abs`, `round`, `ceil`, `floor`, `at_least`, `at_most`                                                                                                                                                              |
| 컬렉션   | `size`, `join`, `first`, `last`, `reverse`, `concat`, `compact`, `uniq`, `map`, `where`, `reject`, `has`, `find`, `find_index`, `sort`, `sort_natural`, `sum`, `default`                                                                                              |
| HTML·URL | `escape`와 별칭 `h`, `escape_once`, `strip_html`, `url_encode`, `url_decode`                                                                                                                                                                                          |
| Base64   | `base64_encode`, `base64_decode`, `base64_url_safe_encode`, `base64_url_safe_decode`                                                                                                                                                                                  |
| 날짜     | `date`                                                                                                                                                                                                                                                                |

```liquid
{{ products | where: "available" | map: "title" | join: ", " }}
{{ settings.enabled | default: true, allow_false: true }}
```

- 등록되지 않은 필터는 입력값을 그대로 통과시킵니다.
- `replace`와 `replace_first`는 치환 문자열의 `\&` 같은 Ruby 이스케이프를 해석합니다. `replace_last`는 치환 문자열을 그대로 삽입합니다.
- 소수 리터럴은 `BigDecimal` 정밀도를 유지하며 값의 크기에 따라 일반 십진 표기나 지수 표기로 출력합니다.
- 호스트가 전달한 `BigDecimal`과 `BigDecimal` 산술 결과는 일반 십진 표기를 사용합니다.
- `Float`과 `Double`은 최단 왕복 십진 숫자열을 Ruby의 출력 규칙에 맞춰 표시합니다.
- 정수 나눗셈은 몫을 내림하고, 0으로 나누면 렌더링 오류가 발생합니다.
- 소수 나눗셈에서는 `NaN`과 부호 있는 무한대가 나올 수 있으며, 몫이 0이면 `-0.0`의 부호도 보존합니다.

### 날짜와 시간대

`date` 필터는 `"now"`·`"today"`, Unix timestamp, 날짜 문자열, `Instant`·`ZonedDateTime` 등 JVM 날짜 값을 받습니다.

출력 형식은 Ruby의 `strftime` 지시자를 사용합니다.

```kotlin
import com.m0n5t3r.boss.liquid.LiquidTemplate
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

val clock = Clock.fixed(Instant.parse("2026-12-23T00:00:00Z"), ZoneId.of("Asia/Seoul"))
val template = LiquidTemplate.compile("""{{ "now" | date: "%Y-%m-%d %H:%M" }}""")
println(template.render(clock = clock))
// 2026-12-23 09:00
```

기본값은 시스템 시계와 JVM 기본 시간대입니다. 입력에 시간대가 빠져 있으면 `clock`의 시간대를 사용합니다.

## 부분 템플릿

`include`와 `render`는 `LiquidFileSystem`에서 부분 템플릿을 읽습니다.

```kotlin
import com.m0n5t3r.boss.liquid.LiquidFileSystem
import com.m0n5t3r.boss.liquid.LiquidTemplate

val files = LiquidFileSystem.of(mapOf("card.liquid" to "{{ item.title }}"))
val template = LiquidTemplate.compile("{% render 'card' with product as item %}")
val env = mapOf("product" to mapOf("title" to "Keyboard"))

println(template.render(env, fileSystem = files))
// Keyboard
```

|           | `include`                                                 | `render`                                                                  |
|-----------|-----------------------------------------------------------|---------------------------------------------------------------------------|
| 이름      | 문자열을 반환하는 표현식                                  | 따옴표로 감싼 문자열 리터럴                                               |
| 변수 범위 | 호출한 템플릿의 변수를 읽으며 `assign`도 호출한 쪽에 반영 | 렌더링 환경과 명시적으로 전달한 인자를 사용하며 내부 `assign`은 격리      |
| 반복      | 배열을 전달하면 원소마다 실행                             | `render 'card' for products as item`으로 원소마다 실행하고 `forloop` 제공 |

- `LiquidFileSystem.of`는 이름을 대소문자 구분 없이 조회하고, 이름에 빠진 `.liquid` 확장자를 보완합니다.
- `..` 같은 경로 구성요소는 그대로 비교합니다.
- 직접 구현할 때는 부분 템플릿이 없으면 `read`에서 `null`을 반환합니다.
- 정상적으로 읽고 파싱한 부분 템플릿은 렌더링 한 번 동안 이름별로 캐시합니다.

## 호스트 객체 노출

`LiquidDrop.get`을 구현하면 템플릿에서 접근할 속성을 애플리케이션이 직접 정할 수 있습니다.

```kotlin
import com.m0n5t3r.boss.liquid.LiquidDrop
import com.m0n5t3r.boss.liquid.LiquidTemplate

class ProductDrop(private val title: String, private val price: Int) : LiquidDrop {
    override fun get(key: Any?): Any? = when (key) {
        "title" -> title
        "price" -> price
        else -> null
    }
}

val template = LiquidTemplate.compile("{{ product.title }}: {{ product.price }}")
println(template.render(mapOf("product" to ProductDrop("Keyboard", 100))))
// Keyboard: 100
```

- `toLiquid()`는 속성 조회 전에 객체를 변환할 때, `toLiquidValue()`는 출력이나 필터에서 사용할 값을 제공할 때 구현합니다.
- 값 변환 후에도 Drop이 남으면 `toLiquidString()`으로 출력합니다.
- `Iterable`을 함께 구현하면 `for`에서 반복할 수 있습니다.

## Inline 렌더링 오류

- 기본 렌더링 호출은 오류가 발생하면 예외를 던집니다.
- `errors`에 변경 가능한 목록을 전달하면 오류 문구를 결과에 넣고 이후 노드를 계속 렌더링합니다.
- 예외는 발생 순서대로 목록에 추가됩니다.

```kotlin
import com.m0n5t3r.boss.liquid.LiquidException
import com.m0n5t3r.boss.liquid.LiquidTemplate

val template = LiquidTemplate.compile("A{{ 1 | divided_by: 0 }}B")
val errors = mutableListOf<LiquidException>()
println(template.render(errors = errors))
// ALiquid error (line 1): divided by 0B
```

- 부분 템플릿 내부의 inline 오류에는 파일 이름과 줄 번호가 표시됩니다.
- `compile(source, lineNumbers = false)`는 이 위치 표시를 끕니다.
- 최상위 템플릿의 문법 오류는 `compile`에서 `LiquidParseException`으로 전달됩니다.

## 리소스 한도

`LiquidResourceLimits`는 출력 크기와 렌더링 작업량을 제한합니다.

한도를 넘으면 기본 모드에서 `LiquidResourceLimitException`을 던집니다.

Inline 모드에서는 예외를 수집하고 전체 결과를 `Liquid error: Memory limits exceeded`로 반환합니다.

```kotlin
import com.m0n5t3r.boss.liquid.LiquidResourceLimits
import com.m0n5t3r.boss.liquid.LiquidTemplate

val template = LiquidTemplate.compile("{{ message }}")
val limits = LiquidResourceLimits(renderScoreLimit = 10_000, renderLengthLimit = 1_000_000)
println(template.render(mapOf("message" to "Hello"), resourceLimits = limits))
// Hello
```

| 한도                                                       | 측정 대상                                            |
|------------------------------------------------------------|------------------------------------------------------|
| `renderLengthLimit`                                        | 출력의 UTF-8 바이트 수                               |
| `renderScoreLimit`                                         | 렌더링한 블록의 노드 수와 범위 반복 작업량           |
| `assignScoreLimit`                                         | 대입한 값의 크기와 `capture`가 모은 UTF-8 바이트 수  |
| `cumulativeRenderScoreLimit`, `cumulativeAssignScoreLimit` | 같은 `LiquidResourceUsage`를 공유한 호출의 누적 점수 |

`null`인 한도는 검사에서 제외합니다. 부분 템플릿에 진입하면 렌더링 점수와 대입 점수를 새로 세기 시작하며, 누적 점수는 유지합니다.

## 빌드와 호환성 검사

기본 빌드와 단위 테스트에는 JDK 17 toolchain과 저장소의 Gradle Wrapper를 사용합니다.

```sh
./gradlew build
```

Liquid 호환성 검사에는 Ruby 4.0과 Bundler가 필요합니다. 최초 실행 전에 고정된 의존성을 설치합니다. [Gemfile.lock](conformance/Gemfile.lock)

```sh
./gradlew liquidSpecInstall
./gradlew check liquidSpecTest
./gradlew liquidSpecReport -PliquidSpecSuite=all
```

| 검사                      |           최신 로컬 결과 |
|---------------------------|-------------------------:|
| Kotlin 단위 테스트        |               784건 통과 |
| 필수 `all` spec           |             2,510건 통과 |
| 필수 `parser_errors` spec |             1,905건 통과 |
| 전체 `all` 호환성 보고서  | 4,318건 통과, 4건 불일치 |

- `liquidSpecTest`는 [필수 동작 검사](conformance/required-specs.txt)와 [필수 파서 오류 검사](conformance/required-parser-errors.txt)를
  실행합니다.
- 지정한 검사가 실패하거나 누락되면 빌드가 실패합니다.
- `liquidSpecReport`는 기본적으로 `basics` suite를 실행하고, `-PliquidSpecSuite=all`로 전체 보고서를 생성합니다.
- 보고서의 호환성 불일치는 JSON에 기록됩니다. 보고서는 `build/reports/liquid-spec/`에 저장됩니다.

### 호환성 범위

- 파싱 모드는 `strict2`를 지원합니다. Shopify 전용 태그, 객체, 필터는 현재 검증 범위 밖입니다. [호환성 검사 설정](conformance/adapter.rb)
- 전체 보고서에 남은 spec 4건은 빈 블록 3건과 `assign` 1건입니다.
  - 해당 spec은 오류 문구가 숨겨지기를 기대합니다.
  - Ruby Liquid 5.14의 `strict2`와 liquid-kt는 문구를 출력합니다.
- 부분 템플릿 중첩 한도는 100단계이며 부분 템플릿 호출만 셉니다. 역사적 시간대 오프셋은 JVM의 시간대 데이터에 따라 Ruby 결과와 달라질 수 있습니다.

## 저장소 구조

| 경로                             | 역할                                                   |
|----------------------------------|--------------------------------------------------------|
| [src/main](src/main)             | 공개 API와 파서, 렌더러, 필터 구현                     |
| [src/test](src/test)             | Kotlin 단위 테스트                                     |
| [src/liquidSpec](src/liquidSpec) | 호환성 검사를 위한 JSON-RPC 브리지                     |
| [conformance](conformance)       | liquid-spec 어댑터, 고정된 Ruby 의존성, 필수 검사 목록 |

라이브러리 JAR은 `src/main`에서 빌드합니다. JSON-RPC 브리지와 Ruby 의존성은 별도의 호환성 검사에 사용합니다.

### Unicode 데이터 갱신

[Unicode 생성기](scripts/generate_unicode.py)는 고정한 Unicode 원본을 검증한 뒤 테이블을 생성합니다.

저장소 루트에서 `uv`로 재생성하거나 일치 여부를 확인합니다.

```sh
./gradlew generateUnicode
uv run --no-project python scripts/generate_unicode.py --check
```

로컬 Unicode 원본을 사용할 때는 생성기에 `--input /path/to/UnicodeData.txt`를 전달합니다.

## 라이선스

[MIT 라이선스](LICENSE)를 사용합니다. 외부 구성요소의 고지는 [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES)에 있습니다.
