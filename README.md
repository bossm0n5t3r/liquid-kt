# liquid-kt

[Shopify/liquid-spec](https://github.com/Shopify/liquid-spec)의 인수 테스트를 사용하는 Kotlin/JVM 기반 Liquid 구현체입니다.

## liquid-spec 구현 현황

`conformance/Gemfile.lock`에 고정된 liquid-spec revision `84bf25e0edbca5f7e530574788b0f875ab331f50`을 기준으로,
모든 suite가 다루는 기능군과 등록된 capability를 정리합니다. 개별 spec 전체 목록이 아니라 구현·호환성 체크리스트입니다.
기본 Liquid, Ruby 전용 동작, Shopify 확장, 선택적인 benchmark 기능은 서로 다른 목표이며 모두 Kotlin 엔진의 필수 요구사항인 것은 아닙니다.

- ✅ 구현: 표에 적힌 기본 동작을 지원합니다. 관련 suite의 모든 경계 조건까지 통과했다는 뜻은 아닙니다.
- 🟡 부분 구현: 일부 동작만 지원하거나 전체 호환성 계약이 남아 있습니다.
- ❌ 미구현: 해당 동작을 지원하지 않습니다.
- ⚪ 미검증: suite 전체 결과를 아직 확인하지 않았습니다. 미구현 판정과는 다릅니다.

근거는
upstream의 [구현 가이드](https://github.com/Shopify/liquid-spec/tree/84bf25e0edbca5f7e530574788b0f875ab331f50/docs/implementers),
[specs](https://github.com/Shopify/liquid-spec/tree/84bf25e0edbca5f7e530574788b0f875ab331f50/specs),
[capability 정의](https://github.com/Shopify/liquid-spec/blob/84bf25e0edbca5f7e530574788b0f875ab331f50/lib/liquid/spec/cli/features.rb)
와
현재 `src/main`, `src/liquidSpec` 구현입니다.

### 현재 검증 범위

아래 수치는 이 표를 갱신할 때 실행한 결과입니다. 이후 결과는 `build/reports/liquid-spec/`의 보고서를 확인합니다.

| 검사               | 선택 범위                                               | Passed | Failed | Errors |
|--------------------|---------------------------------------------------------|-------:|-------:|-------:|
| `test`             | Kotlin 단위·회귀 테스트                                 |    574 |      0 |      0 |
| `liquidSpecTest`   | `required-specs.txt`의 필수 검사                        |    172 |      0 |      0 |
| `liquidSpecReport` | `basics`, `strict2`, `raise`, 현재 capability 제외 적용 |    407 |    249 |    237 |

`full.json`이라는 이름은 모든 suite·mode·capability를 검사했다는 뜻이 아닙니다.
Report task의 `BUILD SUCCESSFUL`도 호환성 전체 통과를 뜻하지 않습니다.
capture 회귀 테스트 42개·필수 Basics spec 5개와 unless 회귀 테스트 32개·관련 필수 Basics spec 9개를 포함합니다.
case 회귀 테스트 39개·관련 필수 Basics spec 6개도 포함합니다.
break·continue 회귀 테스트 68개·관련 필수 Basics spec 10개도 포함합니다.
cycle 회귀 테스트 71개·increment/decrement 회귀 테스트 40개와 관련 필수 Basics spec 15개도 포함합니다.
전체 리포트에는 미지원 필터·태그 등의 실패·오류가 남아 있지만, 필수 gate는 모두 통과합니다.

### 출력·값·표현식

| 기능                             | 상태 | 구현 범위 / 남은 계약                                                                             |
|----------------------------------|:----:|---------------------------------------------------------------------------------------------------|
| 텍스트 출력                      |  ✅  | 빈 템플릿, literal text, 공백·개행 보존                                                           |
| `{{ ... }}` 기본 출력            |  ✅  | 문자열, 정수·소수, 음수, boolean, nil, 큰 정수                                                    |
| 배열 출력                        |  ✅  | List·Array 원소를 재귀적으로 이어 출력                                                            |
| Hash·Range 출력                  |  ✅  | Map의 Ruby Hash 형태 문자열화, 중첩 값 표현, Range 문자열 출력과 반복 구분                        |
| 변수·속성·인덱스 조회            |  ✅  | 환경 변수, dotted/bracket 조회, 동적 키, 중첩 조회, 음수 배열 인덱스                              |
| 특수 조회 문법                   |  🟡  | identifier·hyphen·후행 `?` 이름 조회 지원; bare bracket 루트 조회·예약어 등 전체 문법 호환성 필요 |
| `.size`, 배열 `.first`·`.last`   |  ✅  | String·List·Array·Map 크기, List·Array 첫/마지막 원소. 동명의 필터와는 별개                       |
| 타입별 특수 속성                 |  🟡  | Hash `first`·`last`, 숫자·Range 등의 reference 특수 조회 동작은 미지원                            |
| Truthiness                       |  ✅  | `false`·nil만 falsy; 0·빈 문자열·빈 배열은 truthy                                                 |
| `==`, `!=`, `empty`, `blank`     |  🟡  | 기본 값·숫자·빈 컨테이너 비교 구현; host 객체와 전용 blank 계약까지 전체 호환성은 미완료          |
| `<`, `<=`, `>`, `>=`, `contains` |  ❌  | 관계 비교와 문자열·배열 포함 여부                                                                 |
| `and`, `or`                      |  ❌  | Liquid의 논리 체인 평가 순서와 단락 평가                                                          |
| `(start..end)`                   |  ✅  | literal·동적 경계, 음수·빈 범위, 양 끝을 포함하는 지연 반복                                       |
| 필터 체인                        |  ✅  | 구현된 필터를 순서대로 적용; `downcase` → `capitalize` 포함                                       |
| 필터 인자·타입 변환              |  🟡  | 기본 positional 인자와 숫자 변환 구현; named 인자, arity, 타입별 coercion·nil 경계 조건 필요      |
| 공백 제어                        |  ❌  | `{%-`, `-%}`, `{{-`, `-}}`의 인접 공백 제거                                                       |

Hash는 Map의 순서를 유지해 `{"key"=>"value", "items"=>[1, nil]}` 형태로 출력합니다.
Hash 안의 배열은 대괄호·구분자를 유지하며, 직접 출력하는 List·Array는 기존처럼 원소를 이어 붙입니다.
문자열의 따옴표·역슬래시·제어 문자 escaping은 Hash 문자열 표현용이며 HTML escaping이 아닙니다.
C1 제어 문자, 줄·문단 구분자, 미할당 문자와 noncharacter는 BMP에서 `\uXXXX`, 보조 평면에서 `\u{...}` 형태로 escape합니다.
문자 할당 여부는 실행 JDK의 Unicode DB에 의존하지 않고 Unicode 17 전체 할당 범위 테이블로 판정합니다.
Unicode 17의 emoji·문자를 보존하며, format 문자와 private-use 문자는 그대로 출력합니다.
짝이 없는 UTF-16 surrogate는 `\uXXXX`로 escape하고, 정상 surrogate pair는 하나의 코드 포인트로 처리합니다.
Map inspection은 Map·List·Array의 identity와 현재 재귀 경로를 추적해 순환 참조만 `{...}`·`[...]`로 표시합니다.
같은 객체를 다른 경로에서 다시 참조하는 공유 구조는 생략하지 않습니다.

Hash 형태의 문법을 사용하되, 내부 값은 Kotlin host-value 정책을 따릅니다.
일반 Map은 entry 구조를 출력하며, custom Map의 `toString()` override를 호출하지 않습니다.
사용자 정의 출력이 필요하면 명시적인 `LiquidDrop` 변환·출력 계약을 사용합니다.
Drop은 `toLiquid()`·`toLiquidValue()` 변환 후에도 Drop이면 `toLiquidString()` 결과를 따옴표로 감쌉니다.
이는 Ruby의 `Drop#inspect` 클래스명 출력과 다릅니다. List·Map을 함께 구현한 Drop도 출력에서는 이 계약을 우선하며, `for` 반복은 유지합니다.
`BigDecimal`은 엔진의 일반 소수 carrier이며 Ruby `BigDecimal` 객체를 재현하지 않습니다.
직접 출력과 Hash 내부 모두 정밀도를 유지한 평문 소수 표현을 사용하고, 끝의 0을 정규화하되 정수 형태에는 `.0`을 붙입니다.
예를 들어 `BigDecimal("1.50")`은 `1.5`, `BigDecimal("123")`은 `123.0`으로 출력하며 Ruby `BigDecimal#inspect`의 지수 표현을 사용하지 않습니다.

`{{ (1..3) }}`은 `1..3`을 출력하고, `{% for i in (1..3) %}{{ i }}{% endfor %}`는 `123`을 출력합니다.
`{{ (3..1) }}`은 `3..1`을 출력하지만 같은 범위의 반복은 비어 있어 `else` 분기를 실행합니다.
두 경계가 모두 정적 literal일 때만 소수 경계를 0 방향으로 절삭합니다. 한쪽이라도 동적이면 소수 literal·동적 소수 경계는 render 오류입니다.
일반 문자열은 정수 접두사를 읽지만, `toLiquid()` 변환 후 남은 Drop은 `toLiquidValue()`를 호출하지 않고
`toLiquidString()` 전체를 엄격하게 정수 변환합니다. 이때 부호·주변 공백·진법 접두사·유효한 underscore 구분자를 허용합니다.
`nil`·`empty`·`blank` 경계는 0입니다.
boolean literal은 일반 표현식에서 지원하지만 Range 경계 문법에서는 허용하지 않습니다.

Range 경계는 `BigInteger`를 사용합니다. `Int.MAX_VALUE` 이하 길이의 loop counter는 기존 Int 경로를 유지하고, 더 큰 Range의 counter·metadata만
`BigInteger`를 사용합니다.
출력 시 범위를 펼치지 않고 반복 시 원소를 지연 생성하지만, 반복 횟수·출력 크기·중첩 깊이의 자원 제한은 제공하지 않습니다.
Map inspection에 진입하지 않는 순환 List·Array의 직접 출력도 보호 범위가 아닙니다.
지연 Range와 순환 마커는 sandbox를 보장하지 않습니다. 신뢰 가능한 템플릿·입력을 전제로 사용하며, 비신뢰 입력의 자원 격리·사전 제한은 호출자의 책임입니다.

### 태그·제어 흐름

| 태그 / 기능                 | 상태 | 구현 범위 / 남은 계약                                                                    |
|-----------------------------|:----:|------------------------------------------------------------------------------------------|
| `if`·`elsif`·`else`·`endif` |  ✅  | 기본 분기와 중첩 블록; 논리·관계 연산 확장은 위 표현식 표 참고                           |
| `for`·`else`·`endfor`       |  ✅  | List·Array·Map·Iterable·Range·표준 SequenceDrop 반복, 빈 컬렉션·범위의 else              |
| `forloop`                   |  ✅  | `index`, `index0`, `rindex`, `rindex0`, `first`, `last`, `length`, `parentloop`          |
| `for` 옵션                  |  ✅  | `limit`, `offset`, `offset: continue`, `reversed`, 선택 구간 기준 metadata               |
| `assign`                    |  ✅  | 값·필터 결과 대입, 덮어쓰기, 분기·반복 안 대입 유지 및 loop scope 우선 조회              |
| `capture`·`endcapture`      |  ✅  | 본문 출력의 문자열 저장, 중첩 캡처, assign 공유·loop scope 우선 조회; 자원 제한은 미지원 |
| `unless`·`endunless`        |  ✅  | 첫 조건의 역분기, 일반 `elsif`·`else`, 중첩 블록; 조건식 확장은 위 표현식 표 참고        |
| `case`·`when`·`endcase`     |  ✅  | 값 비교, comma·`or` 다중 후보, 모든 일치 후보별 본문 실행, else·중첩·공유 scope          |
| `break`                     |  ✅  | 가장 안쪽 for 중단, 중첩 블록 전파, 반복 밖 렌더링 중단; partial·tablerow는 미지원       |
| `continue`                  |  ✅  | 현재 for iteration의 나머지 생략, 중첩 블록 전파; partial·tablerow는 미지원              |
| `cycle`                     |  ✅  | named 그룹 공유, literal unnamed 공유·변수 unnamed 독립, render별 순환 상태              |
| `increment`                 |  ✅  | 증가 전 값 출력, environment 초기값·일반 조회, assign·capture와 독립된 render별 카운터   |
| `decrement`                 |  ✅  | 감소 후 값 출력, increment와 같은 카운터 공유                                            |
| `tablerow`·`endtablerow`    |  ❌  | `cols`·`limit`·`offset`, HTML 행·셀 출력, `tablerowloop`, interrupt 처리                 |
| `raw`·`endraw`              |  ❌  | 내부 Liquid 소스를 해석하지 않고 출력                                                    |
| `comment`·`endcomment`      |  ❌  | 블록 주석과 delimiter·오류 처리                                                          |
| Inline comment `#`          |  ❌  | inline 주석 문법과 `liquid` 블록 안의 주석                                               |
| `doc`·`enddoc`              |  ❌  | 문서 블록 무출력, delimiter 및 중첩·미종료 오류                                          |
| `echo`                      |  ❌  | 태그 안의 표현식 출력                                                                    |
| `liquid`                    |  ❌  | 줄 단위 태그 프로그램과 중첩 제어 흐름                                                   |
| `include`                   |  ❌  | 공유 scope, 인자·`with`·`for`·alias, 동적 이름, 상태·interrupt 공유                      |
| `render`                    |  ❌  | 격리 scope, 인자·`with`·`for`·alias, 반복 metadata, 상태·interrupt 격리                  |

`cycle`은 선택한 값 하나만 평가·출력한 뒤 인덱스를 진행하고 목록 끝에서 0으로 돌아갑니다.
반복 밖에서도 사용할 수 있으며, 분기·capture·중첩 반복을 지나 같은 render 안에서 상태를 유지합니다.
named cycle은 그룹 표현식을 호출마다 평가하고 같은 값이면 후보 목록이 달라도 인덱스를 공유합니다.
named 그룹의 List·Array는 중첩 원소까지 구조적으로 비교하며, Map의 키·값도 같은 규칙으로 정규화합니다.
컬렉션 키는 불변 snapshot으로 저장하므로 원본 변경이 이미 저장한 그룹의 hash·동등성을 바꾸지 않습니다.
재귀 경로의 identity로 순환 참조를 검사하고, 발견하면 해당 cycle 태그 행의 `LiquidRenderException`을 발생시킵니다.
같은 하위 컬렉션을 여러 경로에서 참조하는 비순환 공유 구조는 허용합니다.
공유 그룹의 이전 인덱스가 현재 목록 범위 밖이면 아무 값도 출력하지 않고 인덱스를 0으로 초기화합니다.
unnamed cycle은 literal 목록의 inspection 문자열이 같으면 상태를 공유합니다. 문자열의 quote·토큰 공백은 구분하지 않습니다.
변수 조회 자체가 값 목록에 포함된 unnamed cycle은 태그별로 독립하며, 같은 태그의 반복 실행에서만 순환합니다.
동적 Range는 별도 규칙으로, 동일한 표현식과 나머지 literal 목록이면 태그 위치가 달라도 상태를 공유합니다.
Range 토큰 사이 공백은 무시하지만 `(s..3)`·`(s..03)`이나 서로 다른 변수 이름은 구분합니다.
그룹 키를 만들 때 동적 Range를 평가하지 않으며, 선택된 값이 Range일 때만 경계를 평가합니다.
명시적인 named 문자열이 implicit inspection 키와 같으면 같은 그룹입니다.
값·그룹은 단일 값 표현식만 허용하며 필터·비교·논리식은 parse 오류입니다. 마지막 comma는 허용합니다.
선택한 값의 출력은 기존 Kotlin host-value·Drop 출력 계약을 따릅니다.

`increment`는 현재 값을 출력하고 1을 더하며, `decrement`는 먼저 1을 뺀 값을 출력합니다.
두 태그는 같은 이름의 카운터를 공유하지만 assign·capture 저장소와는 독립입니다.
초기값은 호출자의 environment에서 읽으며 nil·false·미정의 값은 0입니다.
지원 정수·소수 값을 사용하고 문자열·true·Drop 등 숫자가 아닌 초기값은 태그 행의 render 오류입니다.
정수 카운터는 `BigInteger`, 소수 카운터는 `BigDecimal`로 계산하며 기존 소수 출력 계약을 유지합니다.
일반 조회 우선순위는 loop scope → assign·capture → 갱신된 카운터 → 원래 environment입니다.
카운터 갱신은 호출자의 Map을 변경하지 않으며, cycle과 카운터 상태는 각 render 호출에서 초기화됩니다.
카운터 태그의 대상은 strict2 단일 identifier이며 path·quoted 이름·후행 토큰은 parse 오류입니다.
cycle·increment·decrement의 include 공유·render 격리는 partial 태그 미구현으로 아직 검증 범위 밖입니다.
관련 Basics spec 15개를 리포트에서 확인해 `conformance/required-specs.txt`의 필수 gate에 추가했습니다.
`CycleTest` 45개·`CycleSyntaxTest` 14개·`CycleGroupTest` 12개·`CounterTest` 34개·`CounterSyntaxTest` 6개로
그룹 공유·충돌·동적 Range, 중첩 컬렉션 동등성·snapshot·순환 오류, 선택 값의 지연 평가,
목록 길이 변경, scope·capture·interrupt, 숫자 초기값·정밀도·Long 경계, 오류·문법·행 위치와 render 재사용을 검증합니다.

`break`·`continue`는 자체 출력 없이 interrupt를 남깁니다. 본문은 텍스트를 제외한 태그·출력 표현식 실행 뒤 pending interrupt를 확인해
나머지 출력·대입·표현식 평가를 생략하고, if·unless·capture 등의 바깥 블록으로 전파합니다.
`for`는 각 iteration의 metadata를 진행한 뒤 interrupt 하나를 소비합니다.
break는 가장 안쪽 반복을 종료하고, continue는 다음 원소로 진행하며 바깥 반복에는 전파하지 않습니다.
빈 `for`의 `else`에는 소비할 iteration이 없으므로 interrupt가 바깥 반복이나 root까지 전파됩니다.
반복 밖의 interrupt는 오류가 아니라 남은 템플릿 렌더링 중단이며, 각 render 호출에서 상태를 초기화합니다.
태그의 후행 내용은 reference와 같이 무시하되, 실행하지 않을 뒤쪽 본문의 문법도 compile 시 검사합니다.

capture 안에서 중단하면 그때까지의 문자열을 저장한 뒤 interrupt를 전파합니다.
case는 reference처럼 interrupt가 있어도 이후 후보를 계속 비교합니다. 일치한 본문의 선행 텍스트는 그대로 출력하고,
첫 태그·출력 표현식 실행 뒤 pending interrupt를 확인합니다. 예를 들어 이전 일치 분기가 break를 남긴 뒤
`A{{ 2 }}B`인 다음 일치 분기를 실행하면 `A2`까지 출력합니다.
여러 일치 본문이 남긴 interrupt는 stack에 쌓이며 반복에서 하나씩 소비합니다.
`offset: continue`의 위치는 실제 실행한 iteration 수가 아니라 원래 선택 구간 끝을 유지합니다.
관련 Basics spec 10개를 리포트에서 확인해 `conformance/required-specs.txt`의 필수 gate에 추가했습니다.
`InterruptTest` 59개·`InterruptSyntaxTest` 9개는 중첩 분기·반복·capture, case interrupt stack,
빈 반복 else 전파, 선택 구간 metadata·continuation, 큰 Range, scope 복원·render 재사용 및 문법 검사를 다룹니다.
`break_propagates_through_nested_if`·`break_propagates_through_unless`·`break_outer_loop_pattern`은
아직 미지원인 관계·논리 연산이 필요하므로 gate에서 제외합니다.
include/render의 partial 전파·격리, tablerow·liquid 결합 동작은 해당 태그 구현 전까지 검증 범위 밖입니다.

`case`는 각 `when` 후보를 순서대로 `==` semantics로 비교합니다. comma·`or`를 섞어 여러 후보를 지정할 수 있습니다.
첫 일치에서 멈추지 않으며, 같은 분기의 중복 후보도 일치할 때마다 본문을 다시 실행합니다.
앞선 본문의 assign·capture가 값을 바꿀 수 있으므로 case 대상과 후보는 비교마다 다시 평가합니다.
`else`는 그 위치까지 일치한 후보가 없을 때 실행하며, 이후 `when`도 계속 검사합니다.
여러 `else`도 허용하며, `else` 자체는 일치 여부를 변경하지 않습니다.
첫 `when`·`else` 앞의 본문은 compile 시 문법을 검사하지만 실행·출력하지 않습니다.
`when`이 없는 case는 대상 표현식도 평가하지 않습니다.

case 대상과 when 후보는 literal·변수·dotted/bracket 조회·Range를 지원하는 단일 값 표현식입니다.
필터·비교식·논리식은 허용하지 않으며, bracket 키 안의 비교식도 parse 오류입니다.
대상의 `empty`·`blank`는 빈 문자열 값이고, when의 최상위 `empty`·`blank`는 기존 비교용 sentinel입니다.
새 scope를 만들지 않으며, 선택한 본문의 assign·capture와 loop continuation 상태를 같은 render에서 공유합니다.
선택하지 않은 본문은 실행하지 않지만, 일치한 분기 뒤의 후보도 평가하므로 그 후보의 오류는 전파됩니다.
미종료·종료 태그 불일치·고아 when/endcase·빈 후보·잘못된 구분자·else 인자는 parse 오류입니다.
endcase의 후행 내용은 reference와 같이 무시하며, 표현식·본문 오류는 해당 소스 행을 유지합니다.
`CaseTest`, `CaseScopeTest`, `CaseSyntaxTest`의 39개 회귀 테스트를 검증합니다.
관련 Basics spec 6개를 `conformance/required-specs.txt`의 필수 gate에 포함합니다.
`liquid`·partial·공백 제어·자원 제한을 요구하는 결합 기능은 여전히 미지원입니다.

`unless`는 첫 조건이 falsy일 때 본문을 실행합니다. `false`·nil·미정의 변수만 falsy이며,
0·빈 문자열·빈 배열·빈 Hash는 truthy이므로 본문을 건너뜁니다.
첫 조건이 truthy이면 `elsif`를 순서대로 일반 조건으로 평가하며, 첫 truthy 분기 또는 `else`를 실행합니다.
선택한 분기 뒤의 조건과 선택하지 않은 본문은 평가하지 않습니다.

새 scope를 만들지 않으므로 분기의 assign·capture 결과와 loop continuation은 같은 render 안에 유지합니다.
중첩 if·unless·for·capture는 각자의 종료 태그로 닫으며, 잘못된 조건·미종료·종료 태그 불일치는 parse 오류입니다.
실행하지 않는 분기의 문법도 compile 시 검사하고, 실행 중 조건·본문 오류는 해당 소스 행 정보를 유지합니다.
if·unless·elsif의 다중 행 조건도 parse 오류의 실제 토큰 행을 보존합니다.
`UnlessTest`, `UnlessScopeTest`, `UnlessSyntaxTest`의 32개 테스트와 관련 Basics spec 9개를 검증하며,
해당 9개는 `conformance/required-specs.txt`의 필수 gate에 포함합니다.
조건식 지원 범위는 현재 if와 같습니다. 논리·관계 연산, partial·공백 제어·자원 제한은 별도 미지원 기능입니다.

`assign`은 RHS 표현식을 평가한 뒤 render별 대입 저장소에 값을 저장하며, 자체 출력은 없습니다.
값·dotted/bracket 조회·Range·지원 필터 체인을 사용할 수 있고, 빈 RHS는 nil 대입입니다.
RHS의 `empty`·`blank`는 비교용 sentinel이 아니라 빈 문자열 값으로 저장합니다.
RHS의 최상위와 중첩 bracket 키에서 비교식은 허용하지 않습니다.
필터의 마지막 comma와 인자 없는 colon은 EOF 또는 다음 필터 앞에서 허용하며,
인자가 필요한 필터의 빈 인자 목록은 parse 오류가 아니라 render 시 arity 오류입니다.

조회 우선순위는 안쪽 loop scope → 대입 저장소 → 갱신된 카운터 → 호출자의 environment입니다.
nil 대입도 기존 값을 가리고, 대입은 호출자의 Map을 변경하지 않습니다.
`if`·`unless`의 본문·`elsif`·`else` 및 중첩 `for` 안의 대입은 loop scope가 아닌 render 대입 저장소에 남습니다.
loop 변수와 같은 이름에 대입하면 본문에서는 loop 변수가 우선하고, loop 종료 뒤에는 대입한 값이 보입니다.
List·Array·Map·Range·Drop을 문자열로 바꾸거나 복사해서 저장하지 않으므로 이후 조회·반복 계약과 객체 공유를 유지합니다.
Drop RHS는 대입 시 `toLiquid()` 변환 결과를 저장합니다. 변환 후에도 Drop이면 객체를 유지하며,
대입 자체는 `toLiquidValue()`를 호출하지 않습니다. 변환 오류·순환 변환은 값이 사용되지 않아도 render 오류입니다.
필터 결과는 대입 시 평가하므로 원본 변수 이름을 다시 대입해도 저장된 결과를 다시 계산하지 않습니다.

각 Kotlin `render()` 호출은 새 컨텍스트를 만들므로 대입 상태가 호출 사이에 유지되지 않습니다.
이는 같은 Ruby `Liquid::Template` 객체를 재사용할 때 유지되는 assigns와 구분되는 Kotlin API 계약입니다.
partial 간 scope, 예약어 등 전체 변수 문법, assign score·자원 제한은 아직 지원 범위 밖입니다.
assign 회귀 테스트 66개와 관련 Basics spec 17개를 검증하며,
해당 17개는 `conformance/required-specs.txt`의 필수 gate에 포함합니다.

`capture`는 본문을 별도 버퍼에 즉시 렌더링한 뒤, 성공한 결과 문자열을 assign과 같은 render별 저장소에 저장합니다.
태그 자체는 출력하지 않으며, 중첩 capture는 독립적인 버퍼를 사용합니다.
빈 본문도 nil이 아닌 빈 문자열을 저장하고, 숫자·boolean·Drop 등은 일반 출력 semantics로 문자열화합니다.
공백·개행·Unicode·출력된 Liquid 형태의 텍스트를 보존하며, 결과 문자열을 다시 파싱하지 않습니다.
캡처 결과가 사용되지 않아도 본문을 실행하며, 오류는 본문의 행 정보와 함께 전파됩니다.

capture는 새 scope를 만들지 않습니다. 본문의 assign·중첩 capture 및 loop continuation 상태는 같은 컨텍스트를 공유합니다.
대상 값은 본문 렌더가 완료된 뒤에 덮어쓰므로 본문에서 기존 값을 읽거나 같은 이름으로 누적할 수 있습니다.
loop 변수와 같은 이름에 캡처하면 loop 안에서는 scoped 변수가 우선하고, 종료 뒤에는 캡처한 문자열이 보입니다.
호출자의 environment Map은 변경하지 않으며, 캡처와 본문 대입 상태는 render 호출 사이에 유지되지 않습니다.

strict2 대상은 단일 identifier이며, hyphen·후행 `?`·예약어 이름도 허용합니다.
예약어 이름에 저장하더라도 `{{ true }}`·`{{ nil }}` 등의 literal 표현식 의미는 바뀌지 않습니다.
대상 path·대입식·필터·후행 토큰, 블록 미종료·종료 태그 불일치·고아 `endcapture`는 parse 오류입니다.
`CaptureTest`, `CaptureScopeTest`, `CaptureSyntaxTest`의 42개 테스트와 관련 Basics spec 5개를 검증하며,
해당 5개는 `required-specs.txt`의 필수 gate에 포함합니다.
별도 미지원 기능인 `strip_newlines`·`newline_to_br`·`liquid`·`tablerow`·자원 제한이 필요한 결합 spec은 추가하지 않습니다.
partial scope·공백 제어·자원 제한은 여전히 미지원이며, 캡처 버퍼의 크기나 중첩 깊이를 제한하지 않습니다.

`for`는 0-based `offset`부터 `limit`개를 선택한 뒤, `reversed`이면 선택 구간만 역순으로 반복합니다.
`reversed`는 컬렉션 표현식 바로 뒤에 둡니다. `limit:`·`offset:`의 순서는 자유이며 comma 구분도 허용합니다.
중복된 named 옵션은 마지막 값이 적용됩니다. 옵션 값은 literal과 dotted/bracket 변수를 지원합니다.
`forloop`의 길이·정방향/역방향 인덱스·first/last는 원본 컬렉션이 아닌 선택 구간 기준이며, 선택 구간이 비면 `else`를 실행합니다.

`offset: continue`는 같은 반복 변수와 컬렉션 표현식의 이전 선택 구간 끝에서 이어 갑니다.
표현식의 토큰 사이 공백은 무시하지만 변수 이름·접근 문법·literal 표기는 구분하며, 같은 컬렉션 객체를 참조하는 다른 표현식은 상태를 공유하지 않습니다.
처음 사용하면 offset 0이고, 역순 반복도 원본에서 선택한 구간의 길이만큼 진행합니다.
상태는 scope 밖에서도 같은 render 안에 유지하며, 각 render 호출에서 초기화됩니다.
`include`·`render` 태그의 partial 간 상태 공유·격리는 해당 태그 미구현으로 아직 검증 범위 밖입니다.

nil 옵션은 `limit` 무제한·`offset` 0으로 처리합니다. 정수와 엄격한 정수 문자열을 허용하고 소수·boolean·잘못된 정수 문자열은 render 오류입니다.
문자열은 부호·주변 공백·진법 접두사·유효한 underscore 구분자를 허용합니다.
음수 offset은 실제 시작을 0으로 보정하지만 종료점은 원래 offset + limit로 계산합니다.
예를 들어 `offset:-2 limit:4`는 처음 두 원소를 선택합니다. 종료점이 시작 이하이면 빈 구간입니다.
continue 위치도 보정 전 offset + 선택 구간 길이로 저장하므로, `offset:-2 limit:4` 다음의 `offset:continue limit:2`는 처음 두 원소를 다시 반복합니다.
Range의 옵션 계산도 `BigInteger`를 사용하며, 큰 offset을 순회하거나 선택 구간을 배열로 펼치지 않습니다.
일반 Iterable은 metadata 계산을 위해 선택 구간만 버퍼링하며, 건너뛸 offset만큼은 iterator를 진행합니다.

옵션 회귀 테스트 78개와 Basics의 관련 spec 19개를 추가로 검증합니다.
해당 19개는 `conformance/required-specs.txt`의 필수 gate에 포함하며,
전체 Basics 리포트에는 여전히 미지원 태그·필터·partial 등의 실패·오류가 남아 있습니다.

### 필터

아래는 고정된 upstream spec에서 다루는 필터를 기능군별로 묶은 목록입니다.
알 수 없는 필터가 입력을 그대로 반환해 우연히 통과하는 경우는 해당 필터의 구현으로 표시하지 않습니다.

| 필터 / 기능군                                                                        | 상태 | 구현 범위 / 남은 계약                                                                         |
|--------------------------------------------------------------------------------------|:----:|-----------------------------------------------------------------------------------------------|
| `upcase`                                                                             |  ✅  | 문자열 대문자 변환과 기본 값의 문자열화                                                       |
| `downcase`                                                                           |  ✅  | 문자열 소문자 변환, 빈 문자열·nil                                                             |
| `capitalize`                                                                         |  ✅  | 전체 소문자화 후 첫 글자 titlecase, 빈 문자열·nil                                             |
| `plus`                                                                               |  ✅  | 정수·소수 덧셈, 큰 정수, 기본 문자열 숫자 변환                                                |
| `minus`                                                                              |  ✅  | 정수·소수 뺄셈, 큰 정수, nil을 0으로 처리, 양쪽 문자열 숫자 변환                              |
| `times`                                                                              |  ✅  | 정수·소수 곱셈, 큰 정수·소수 정밀도 유지, nil·문자열 숫자 변환                                |
| `divided_by`                                                                         |  ✅  | 정수 floor 나눗셈, 소수 피연산자의 floating-point 결과, 0 나눗셈 render 오류                  |
| `modulo`                                                                             |  ✅  | 정수·소수 나머지, divisor와 같은 부호, 0 나머지 연산 render 오류                              |
| `abs`                                                                                |  ✅  | 정수·소수 절댓값, 큰 음수·0·nil·문자열 숫자 변환                                              |
| `size`                                                                               |  ❌  | 문자열·배열·Hash·nil 등 타입별 크기 필터                                                      |
| `default`                                                                            |  ❌  | nil·false·빈 값 대체, `allow_false` named 인자                                                |
| `ceil`, `floor`, `round`, `at_least`, `at_most`                                      |  ❌  | 반올림·정밀도·상하한                                                                          |
| `strip`, `lstrip`, `rstrip`, `squish`                                                |  ❌  | 앞뒤 공백 제거 및 연속 공백 정규화                                                            |
| `strip_newlines`, `newline_to_br`, `strip_html`                                      |  ❌  | 개행·HTML 변환 및 제거                                                                        |
| `append`, `prepend`                                                                  |  ❌  | 문자열 연결과 타입 변환                                                                       |
| `replace`, `replace_first`, `replace_last`                                           |  ❌  | 전체·첫·마지막 문자열 치환                                                                    |
| `remove`, `remove_first`, `remove_last`                                              |  ❌  | 전체·첫·마지막 문자열 제거                                                                    |
| `slice`, `split`, `truncate`, `truncatewords`                                        |  ❌  | 부분 문자열·배열, 분할, 문자·단어 단위 잘라내기와 경계 조건                                   |
| `escape`, `escape_once`, `h`                                                         |  ❌  | HTML escaping, 중복 escape 방지, alias                                                        |
| `url_encode`, `url_decode`                                                           |  ❌  | URL 문자열 인코딩·디코딩                                                                      |
| `join`, `first`, `last`, `reverse`                                                   |  ❌  | 배열 결합·원소 선택·역순                                                                      |
| `sort`, `sort_natural`, `uniq`                                                       |  ❌  | 기본·속성·자연 정렬, 중복 제거                                                                |
| `map`, `where`, `reject`, `find`, `find_index`, `has`                                |  ❌  | 속성 투영·조건 선택·검색·존재 판정                                                            |
| `compact`, `concat`, `sum`                                                           |  ❌  | nil 제거·속성 선택, 배열 연결·합계                                                            |
| 배열 필터 입력 정규화                                                                |  ❌  | 중첩 배열의 재귀 평탄화, Hash는 단일 원소, nil은 빈 sequence; 일반 for 반복과 구분            |
| `date`                                                                               |  ❌  | timestamp·날짜 문자열·포맷·시간대, `now`·`today`, 고정 `current_time`                         |
| `base64_encode`, `base64_decode`, `base64_url_safe_encode`, `base64_url_safe_decode` |  ❌  | Base64 변환. binary/non-UTF8 데이터 transport는 별도 capability                               |
| 미등록 필터 처리                                                                     |  ✅  | 입력 유지, 사용하지 않는 인자 미평가; `eval`·`send`·private `to_number`를 실행하지 않음       |
| 필터별 오류·coercion 전체 계약                                                       |  🟡  | 인자 개수·named 인자, nil·Hash·Drop·혼합 타입, Unicode·수치 경계 조건의 reference 호환성 필요 |
| Shopify 필터                                                                         |  ❌  | `json`, `asset_url`, `image_url` 등은 아래 확장 capability와 분리하여 관리                    |

`flatten`은 spec의 체인에 등장하지만 reference의 공개 필터가 아닙니다.
해당 중첩 배열 검사는 배열 필터의 입력 정규화만으로 기대값을 만족하므로, 별도 built-in 필터 구현 대상으로 분류하지 않습니다.

`minus`, `times`, `divided_by`, `modulo`, `abs`의 관련 Basics 검사와 `chain_math_filters`를 필수 gate에 포함합니다.
덧셈·뺄셈·곱셈·나머지는 두 피연산자가 정수이면 `BigInteger`, 소수가 포함되면 `BigDecimal`로 계산합니다.
`divided_by`는 정수끼리 계산할 때 음수도 floor 처리합니다. 소수가 포함되면 `DECIMAL128`로 계산한 뒤 `Double`로 변환하며,
reference의 일반 소수 출력에 맞추는 대신 소수 나눗셈 결과의 임의 정밀도는 유지하지 않습니다.
`modulo`의 0이 아닌 결과는 divisor의 부호를 따릅니다. 나눗셈·나머지의 0 divisor는 render 오류이며, 비유한 숫자 입력·출력도 거부합니다.
이항 산술 필터는 positional 인자 1개, `abs`는 0개만 허용하며, 개수가 다르면 해당 템플릿 행의 render 오류입니다.
숫자 문자열과 nil 변환은 지원하지만, 문자열의 숫자 접두사·주변 공백 등 Ruby coercion과 named 인자의 전체 호환성은 아직 미완료입니다.

Shopify 필터의 세부 범위는 다음과 같습니다. 기록에 등장하는 host 커스텀 필터는 표준 built-in 필터로 취급하지 않습니다.

| Shopify 필터군   | 상태 | 대상                                                                                    |
|------------------|:----:|-----------------------------------------------------------------------------------------|
| 금액             |  ❌  | `money`, `money_with_currency`                                                          |
| 중량             |  ❌  | `weight_with_unit`                                                                      |
| 이미지 URL       |  ❌  | `product_img_url`, `img_url`, `image_url`                                               |
| Asset URL        |  ❌  | `asset_url`                                                                             |
| HTML helper      |  ❌  | `script_tag`, `stylesheet_tag`                                                          |
| 문자열 helper    |  ❌  | `handle`, `pluralize`                                                                   |
| 직렬화·번역      |  ❌  | `json`, `t`                                                                             |
| Pagination       |  ❌  | `default_pagination`과 `paginate` 객체                                                  |
| 기록용 host 필터 |  ❌  | `read_current_tags`, `read_template`, `fakey`, `raisy`, `modify_case` 등 fixture별 동작 |

### 실행 컨텍스트·Drop·bridge

| 기능                             | 상태 | 구현 범위 / 남은 계약                                                                                    |
|----------------------------------|:----:|----------------------------------------------------------------------------------------------------------|
| 환경과 반복 scope                |  ✅  | render 환경 조회, 반복 변수·`forloop`의 push/pop, 바깥 변수 복원                                         |
| 전체 scope 모델                  |  🟡  | render별 assign·capture·카운터·cycle 유지; static environments, partial scope·전체 registers 필요        |
| 템플릿 filesystem                |  ❌  | bridge의 nonempty `filesystem`, partial 조회·이름·경로·없는 템플릿 오류                                  |
| Partial 재귀                     |  ❌  | 중첩 include/render, 재귀 깊이 제한과 오류 전파                                                          |
| 자원 제한                        |  ❌  | render/assign/output 제한, partial 간 누적 score, range iteration accounting                             |
| 공개 `LiquidDrop`                |  ✅  | 명시적인 속성 공개, `toLiquid`, `toLiquidValue`, `toLiquidString`, Iterable 반복                         |
| 표준 테스트 Drop 10종            |  ✅  | Boolean·Number·String·Method·Index·Sequence·Nil·Opaque·Error·NestedDrop; 필수 gate에 35개 Drop 검사      |
| Host 소유 Drop callback          |  ❌  | `_rpc_drop`, `drop_get`, `drop_call`, `drop_iterate`; 표준 `_instantiate` Drop 지원과 별개               |
| JSON-RPC 기본 bridge             |  ✅  | initialize·compile·render·quit, template ID 저장, JSON 값 변환, 표준 Drop 생성                           |
| Bridge 옵션 전체 지원            |  🟡  | 현재 `strict2`·raise만 허용; filesystem·limits는 거부, `current_time`은 검증만 하고 렌더에 반영하지 않음 |
| 오류 처리                        |  🟡  | 기본 parse/render 오류와 행 정보; 타입·메시지·partial 위치·회복·mode별 경계 조건은 미완료                |
| 안전한 속성 노출                 |  ✅  | 임의 메서드 reflection 호출 없이 공개 Drop 조회와 미등록 필터 passthrough                                |
| 전체 security·adversarial 호환성 |  🟡  | 경로·재귀·문법 경계·Ruby security Drop 등 더 넓은 검사 범위 필요                                         |
| Compiled artifact dump/load      |  ❌  | 선택적인 benchmark hook; 일반 conformance 검사의 필수 언어 기능은 아님                                   |

### Capability·파서 모드·전용 확장

upstream에 등록된 capability 전체입니다. `missing_features`는 작업 목록이 아니라 검사 제외 선언입니다.
파서 mode와 inline errors의 제외는 `adapter.rb`의 `error_modes`·`render_error_modes` 설정에서도 자동으로 파생됩니다.
상태와 검사 선택은 다릅니다. 부분 구현이라도 아직 지원을 선언하지 않은 capability의 검사는 제외될 수 있습니다.

| Capability                   | 범위                     | 상태 | 구현 범위 / 남은 계약                                                                      |
|------------------------------|--------------------------|:----:|--------------------------------------------------------------------------------------------|
| `core`                       | 기본 Liquid              |  🟡  | 전체 태그·필터·Drop·inline errors를 포함하는 계약                                          |
| `strict2_parsing`            | 기본 parser              |  🟡  | 선택 가능한 현재 mode; 전체 문법·parser-error 계약과 후행 comma/colon 호환성은 미완료      |
| `strict_parsing`             | historical strict parser |  ❌  | `strict2`와 구분되는 `strict` mode                                                         |
| `lax_parsing`                | 선택적인 legacy parser   |  ❌  | lax 문법 허용·복구 및 legacy 호환성                                                        |
| `inline_errors`              | 기본 렌더 오류 처리      |  ❌  | `strict_errors: false`, inline 오류 출력·수집·주변 출력 보존; 현재는 raise만 선택          |
| `drops`                      | 표준 테스트 Drop         |  ✅  | 표준 10종의 기본 계약 지원; host 소유 callback transport는 별도 bridge 항목 참고           |
| `randomness`                 | 검사 데이터 생성         |  ✅  | runner가 생성한 값을 입력으로 수용; 엔진에 RNG 기능을 요구하는 항목이 아님                 |
| `ruby_types`                 | Ruby 전용 transport·값   |  ❌  | Symbol·Range·비문자열 Hash 키 등 `_ruby_type` 및 Ruby 출력 계약                            |
| `ruby_drops`                 | Ruby 전용 테스트 객체    |  ❌  | TestDrop·ToSDrop·IntegerDrop·ValueDrop·CountingDrop 등; 표준 Drop과 구분                   |
| `drop_class_output`          | Ruby 전용 출력           |  ❌  | Ruby Drop 클래스 이름을 기대하는 출력                                                      |
| `template_factory`           | Ruby 전용 partial 조회   |  ❌  | 사용자 정의 template factory; 현재 JSON-RPC 계약에서 미지원                                |
| `binary_data`                | 비표준 JSON transport    |  ❌  | binary/non-UTF8 입력·출력과 별도 인코딩                                                    |
| `self_environment_shadowing` | 선택적 lookup 호환성     |  ❌  | 환경의 `self`와 synthetic SelfDrop fallback의 조회 우선순위                                |
| `strict2_blank_body_errors`  | 선택적 strict2 확장      |  ❌  | 빈 블록에서도 inline 오류를 표면화하는 별도 계약                                           |
| `shopify_tags`               | Shopify theme            |  ❌  | `schema`, `style`, `section`, `paginate`, `form` 등 확장 태그                              |
| `shopify_objects`            | Shopify theme            |  ❌  | section·block·product 등 host 객체와 content_for_header·paginate metadata                  |
| `shopify_filters`            | Shopify theme·recordings |  ❌  | asset/image URL, `json`, `t`, money·weight·HTML helper·pagination·host 커스텀 필터 fixture |
| `shopify_includes`           | Shopify partial          |  ❌  | Shopify 특유의 include/render 조회·실행 동작                                               |
| `shopify_blank`              | Shopify 값 semantics     |  🟡  | 기본 blank 비교는 구현; Shopify 전용 계약은 검사 제외 상태                                 |
| `shopify_string_access`      | Shopify 속성 조회        |  ❌  | 문자열 `.first`·`.last` 문자 조회                                                          |
| `shopify_error_handling`     | Shopify production       |  ❌  | 전용 오류 복구·처리                                                                        |
| `shopify_error_format`       | Shopify production       |  ❌  | 전용 오류 메시지 형식                                                                      |
| `shopify_resource_limits`    | 선택적 score 제한        |  ❌  | render score 및 partial 간 누적 제한; 일반 재귀 깊이 제한과는 별개                         |
| `range_resource_limits`      | 선택적 range 회계        |  ❌  | range 반복의 item별 자원 소비 accounting                                                   |

Ruby 전용·Shopify 전용·선택적 확장을 미지원으로 표시한 것은 모두 기본 Kotlin Liquid의 필수 구현이라는 뜻이 아닙니다.
목표 capability를 구현·검증한 뒤 해당 제외를 해제합니다. 기본 `include`·`render`·`blank` 지원과 Shopify 전용 capability도 구분합니다.

### Suite별 범위

기능 구현 상태와 suite 전체 검증 상태를 구분합니다. `all`은 default suite만 선택하며 capability 제외도 유지합니다.
`parser_errors`와 benchmark suite는 별도 선택해야 합니다.

| Suite                           | Default | 주요 범위                                                     | 현재 검증 상태                                        |
|---------------------------------|:-------:|---------------------------------------------------------------|-------------------------------------------------------|
| `basics`                        |   예    | 기본 문법·필터·Drop·scope·partial·오류·제한                   | 🟡 전체 선택 범위 실패·오류; 필수 gate 172개 통과     |
| `liquid_ruby`                   |   예    | reference 구현의 세부 동작; Ruby 전용 조건은 개별 spec에 지정 | ⚪ suite 전체 미검증                                  |
| `liquid_ruby_lax`               |   예    | lax 문법·legacy 동작                                          | ⚪ `lax_parsing` 미지원으로 suite 제외                |
| `parser_errors`                 | 아니오  | `strict2`의 잘못된 문법·오류 메시지·행 위치                   | ⚪ 별도 suite 전체 미검증                             |
| `shopify_production_recordings` |   예    | production 기록과 inline errors                               | ⚪ `inline_errors` 미지원으로 suite 제외              |
| `shopify_theme_dawn`            |   예    | Dawn theme 통합                                               | ⚪ Shopify tags·objects·filters 미지원으로 suite 제외 |
| `partials`                      | 아니오  | partial-heavy cold artifact/load benchmark matrix             | ⚪ benchmark suite 미검증                             |
| `benchmarks`                    | 아니오  | storefront·theme·dynamic partial·liquid 프로그램 성능         | ⚪ benchmark suite 미검증                             |

### 기능 추가 시 갱신 순서

1. 실패·오류 spec의 입력·기대값·hint를 확인하고 일반적인 동작 규칙을 구현합니다.
2. 관련 suite의 보고서를 재생성합니다. 기존 검사가 놓치는 경계 조건은 직접 실행하거나 동작 회귀 테스트로 확인합니다.
3. 현재 gate의 `basics`에서 통과한 관련 대표 spec을 `conformance/required-specs.txt`에 추가합니다.
   다른 suite를 필수화할 때는 현재 `basics`로 고정된 gate의 suite 선택도 확장해야 합니다.
   구현 전 acceptance 검사를 준비하는 경우 실패·오류 spec도 목표로 추가하고, 현재 실패 이유를 명시합니다.
4. `check liquidSpecTest`로 회귀를 확인합니다. 새 capability·mode를 지원하면 `conformance/adapter.rb`의 제외·mode 선언도 갱신합니다.
5. 이 표의 상태·검증 수치와 지원 설명을 갱신합니다. 표의 ✅나 통과 숫자만으로 전체 계약의 완료를 판단하지 않습니다.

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
숫자 필터와 비교는 `BigInteger`·`BigDecimal`을 사용합니다. 소수 나눗셈 결과만 위 필터 계약에 따라 `Double`로 변환합니다.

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
  의존하지
  않습니다.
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
지원 구문은 아래와 같습니다.

- dotted/bracket 조회
- `(start..end)` 범위
- `if`/`unless`와 `elsif`/`else`, `for`/`else`와 `limit`/`offset`/`offset: continue`/`reversed`, `==`/`!=`, `empty`/
  `blank` 비교
- `assign` 값·필터 결과 대입
- `capture`/`endcapture` 본문 출력의 문자열 저장과 중첩 캡처
- `case`/`when`/`else`/`endcase`, comma·`or` 후보와 모든 일치 후보별 본문 실행
- `upcase`/`downcase`/`capitalize`/`plus`/`minus`/`times`/`divided_by`/`modulo`/`abs` 필터

이 목록은 Liquid 전체 문법을 지원한다는 의미가 아닙니다.

호환성 bridge는 `_instantiate` marker를 Kotlin 표준 테스트 Drop으로 변환합니다.
`BooleanDrop`, `NumberDrop`, `StringDrop`, `MethodDrop`, `IndexDrop`, `SequenceDrop`, `NilDrop`, `OpaqueDrop`,
`ErrorDrop`, `NestedDrop`을 구현합니다.
테스트용 구현은 `liquidSpec` source set에만 있고, 라이브러리에 포함되지 않습니다.
Ruby 전용 Drop과 host 객체의 RPC callback 지원은 이 범위에 포함되지 않습니다.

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
- `liquidSpec`: upstream 호환성 검사용 JVM bridge. `main`의 출력을 참조하며, JSON 의존성은 이 source set에만 추가됩니다.

`liquidSpec`의 코드와 JSON 의존성은 라이브러리 JAR과 단위 테스트 runtime에 포함되지 않습니다.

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
